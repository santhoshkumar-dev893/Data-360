package com.c360;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.c360.common.CustomerNotFoundException;
import com.c360.config.C360Properties;
import com.c360.engine.Customer360Engine;
import com.c360.model.Customer360;
import com.c360.model.SourceState;
import com.c360.pack.DomainPack;
import com.c360.pack.DomainPack.CustomerSource;
import com.c360.pack.DomainPack.HoldingSource;
import com.c360.pack.DomainPack.TimelineSource;
import com.c360.pack.InMemoryPackStore;
import com.c360.zoho.CrmUpstreamException;
import com.c360.zoho.CrmUpstreamException.Kind;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** Runtime hardening: per-source parallel reads, states, deadline, limiter, one masking choke point. */
class RuntimeStatesTest {
    static final HoldingSource LOANS = new HoldingSource("Loans", "Loans", "Loans", "Name", "Outstanding", "Status", "Type", "Account_No");
    static final HoldingSource POLICIES = new HoldingSource("Policies", "lookup:Holder", "Policies", "Name", "Premium", "Status", null, null);
    static final TimelineSource CALLS = new TimelineSource("Calls", "Calls", "CALL", "Start", "Subject", "Kind");
    static final TimelineSource EVENTS = new TimelineSource("Events", "lookup:Who_Id", "MEETING", "Start", "Title", null);

    static DomainPack pack(List<HoldingSource> holdings, List<TimelineSource> timeline, Set<String> masked) {
        return new DomainPack("t1", "banking", 1.0, DomainPack.Status.PROPOSED,
                new CustomerSource("Contacts", Map.of("displayName", "Full_Name", "email", "Email", "phone", "Phone")),
                holdings, timeline, masked, Map.of(), List.of());
    }

    static FakeCrm crm() {
        var crm = new FakeCrm();
        crm.records.put("Contacts/C1", Map.of("Full_Name", "Asha Rao", "Email", "asha@example.com", "Phone", "9876543210"));
        crm.related.put("Contacts/C1/Loans", List.of(Map.of("id", "L1", "Name", "Home Loan", "Outstanding", 100, "Status", "Active", "Type", "HOME", "Account_No", "HL4400023101")));
        crm.related.put("Policies?Holder=C1", List.of(Map.of("id", "P1", "Name", "Term", "Premium", 5, "Status", "In force")));
        crm.related.put("Contacts/C1/Calls", List.of(Map.of("Start", "2026-12-01T10:00:00+05:30", "Subject", "hello")));
        crm.related.put("Events?Who_Id=C1", List.of(Map.of("Start", "2026-12-02T10:00:00+05:30", "Title", "visit")));
        return crm;
    }

    static Customer360Engine engine(C360Properties props) {
        return new Customer360Engine(new InMemoryPackStore(), props);
    }

    static C360Properties props(int maxCalls, int deadlineMs) {
        return new C360Properties(List.of("*"), "generic", 3, false, null, 60, 1000, maxCalls, deadlineMs);
    }

    static SourceState stateOf(Customer360 c, String id) {
        return c.sources().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow().state();
    }

    @Test
    void previewBuildNeedsNoApprovalAndListsEverySource() {
        var c = engine(props(5, 2800)).build(pack(List.of(LOANS, POLICIES), List.of(CALLS, EVENTS), Set.of()), "C1", crm());
        assertThat(c.sources()).extracting("id", "panel", "label", "state", "count", "truncated").containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("Loans|Loans", "holdings", "Loans", SourceState.OK, 1, false),
                org.assertj.core.groups.Tuple.tuple("Policies|lookup:Holder", "holdings", "Policies", SourceState.OK, 1, false),
                org.assertj.core.groups.Tuple.tuple("Calls|Calls", "timeline", "CALL", SourceState.OK, 1, false),
                org.assertj.core.groups.Tuple.tuple("Events|lookup:Who_Id", "timeline", "MEETING", SourceState.OK, 1, false));
    }

    @Test
    void oneFailingSourceKeepsTheOthersAndEachFailureHasItsState() {
        var crm = crm();
        crm.failing.put("Contacts/C1/Loans", new CrmUpstreamException(Kind.RATE_LIMITED));
        crm.failing.put("Policies?Holder=C1", new CrmUpstreamException(Kind.NO_PERMISSION));
        crm.failing.put("Contacts/C1/Calls", new IllegalStateException("boom"));
        crm.related.put("Events?Who_Id=C1", List.of());
        var c = engine(props(5, 2800)).build(pack(List.of(LOANS, POLICIES), List.of(CALLS, EVENTS), Set.of()), "C1", crm);
        assertThat(stateOf(c, "Loans|Loans")).isEqualTo(SourceState.RATE_LIMITED);
        assertThat(stateOf(c, "Policies|lookup:Holder")).isEqualTo(SourceState.NO_PERMISSION);
        assertThat(stateOf(c, "Calls|Calls")).isEqualTo(SourceState.SOURCE_ERROR);
        assertThat(stateOf(c, "Events|lookup:Who_Id")).isEqualTo(SourceState.EMPTY);
        assertThat(c.profile().displayName()).isEqualTo("Asha Rao");
    }

    @Test
    void slowSourceTimesOutAtTheDeadlineWithoutLosingTheRest() {
        var crm = crm();
        crm.delays.put("Contacts/C1/Loans", 5000L);
        long start = System.nanoTime();
        var c = engine(props(5, 400)).build(pack(List.of(LOANS, POLICIES), List.of(CALLS), Set.of()), "C1", crm);
        long ms = (System.nanoTime() - start) / 1_000_000;
        assertThat(ms).isLessThan(2000);
        assertThat(stateOf(c, "Loans|Loans")).isEqualTo(SourceState.TIMEOUT);
        assertThat(stateOf(c, "Policies|lookup:Holder")).isEqualTo(SourceState.OK);
        assertThat(c.holdings()).extracting("label").containsExactly("Term");
        assertThat(c.timeline()).hasSize(1);
    }

    @Test
    void timeoutSecondsStillCapsTheDeadlineAndTheTimeoutIsLoggedOnce() throws InterruptedException {
        assertThat(C360Properties.of(List.of("*"), "generic", 1).effectiveDeadlineMs()).isEqualTo(1000);
        assertThat(C360Properties.of(List.of("*"), "generic", 3).effectiveDeadlineMs()).isEqualTo(2800);
        var logger = (Logger) LoggerFactory.getLogger(Customer360Engine.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            var crm = crm();
            crm.delays.put("Contacts/C1/Loans", 5000L);
            engine(props(5, 300)).build(pack(List.of(LOANS), List.of(), Set.of()), "C1", crm);
            Thread.sleep(200);   // let the cancelled task finish unwinding
            assertThat(appender.list.stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.WARN)).toList()).hasSize(1);
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void zohoCallsPerTenantStayUnderTheLimit() {
        var crm = crm();
        for (var k : List.of("Contacts/C1/Loans", "Policies?Holder=C1", "Contacts/C1/Calls", "Events?Who_Id=C1")) crm.delays.put(k, 150L);
        engine(props(2, 2800)).build(pack(List.of(LOANS, POLICIES), List.of(CALLS, EVENTS), Set.of()), "C1", crm);
        assertThat(crm.maxInFlight.get()).isEqualTo(2);
    }

    @Test
    void truncatedFlagIsReportedPerSource() {
        var crm = crm();
        crm.truncated.add("Contacts/C1/Loans");
        var c = engine(props(5, 2800)).build(pack(List.of(LOANS), List.of(), Set.of()), "C1", crm);
        assertThat(c.sources()).singleElement().satisfies(s -> {
            assertThat(s.truncated()).isTrue();
            assertThat(s.state()).isEqualTo(SourceState.OK);
        });
    }

    @Test
    void lookupTimelineSourcesAskForNewestFirstAndRelatedOnesAreSortedHere() {
        var crm = crm();
        crm.related.put("Contacts/C1/Calls", List.of(Map.of("Start", "2026-01-01T00:00:00Z", "Subject", "old"),
                Map.of("Start", "2026-03-01T00:00:00Z", "Subject", "new")));
        var c = engine(props(5, 2800)).build(pack(List.of(), List.of(CALLS, EVENTS), Set.of()), "C1", crm);
        assertThat(crm.orderBys).containsExactly("Events:Start");
        assertThat(c.timeline()).extracting("summary").containsExactly("visit", "new", "old");
    }

    @Test
    void nonOkStateIsLoggedOnceWithTenantAndModuleOnly() {
        var logger = (Logger) LoggerFactory.getLogger(Customer360Engine.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            var crm = crm();
            crm.failing.put("Contacts/C1/Loans", new IllegalStateException("secret-token-123 body={\"x\":1}"));
            engine(props(5, 2800)).build(pack(List.of(LOANS), List.of(), Set.of()), "C1", crm);
            var warns = appender.list.stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.WARN)).toList();
            assertThat(warns).singleElement().satisfies(e -> {
                var text = e.getFormattedMessage();
                assertThat(text).contains("t1").contains("Loans").contains("SOURCE_ERROR");
                assertThat(text).doesNotContain("secret-token-123").doesNotContain("body=");
                assertThat(e.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void everyEmittedValueGoesThroughMaskingAndSummaryIsScrubbed() {
        var crm = crm();
        crm.related.put("Contacts/C1/Calls", List.of(Map.of("Start", "2026-12-01T10:00:00+05:30", "Kind", "Call 9876543210",
                "Subject", "Mail a@b.com ref 123456789 PAN ABCDE1234F on 2026-12-01")));
        var masked = Set.of("Loans.Name", "Loans.Type", "Loans.Status", "Calls.Kind", "Loans.Account_No", "Contacts.Full_Name");
        var c = engine(props(5, 2800)).build(pack(List.of(LOANS), List.of(CALLS), masked), "C1", crm);
        assertThat(c.profile().displayName()).isEqualTo("****aRao");
        assertThat(c.holdings()).singleElement().satisfies(h -> {
            assertThat(h.label()).isEqualTo("****Loan ****3101");
            assertThat(h.type()).isEqualTo("****");
            assertThat(h.status()).isEqualTo("****tive");
        });
        assertThat(c.timeline()).singleElement().satisfies(t -> {
            assertThat(t.kind()).isEqualTo("****3210");
            assertThat(t.summary()).isEqualTo("Mail *@b.com ref ****6789 PAN ****234F on 2026-12-01");
        });
    }

    @Test
    void holdingLabelNeverShowsTheWordNull() {
        var crm = crm();
        crm.related.put("Contacts/C1/Loans", List.of(Map.of("id", "L1", "Outstanding", 1, "Account_No", "HL4400023101")));
        var c = engine(props(5, 2800)).build(pack(List.of(LOANS), List.of(), Set.of()), "C1", crm);
        assertThat(c.holdings()).singleElement().satisfies(h -> assertThat(h.label()).isEqualTo("HL4400023101"));
    }

    @Test
    void missingCustomerIsStillNotFound() {
        assertThatThrownBy(() -> engine(props(5, 2800)).build(pack(List.of(LOANS), List.of(), Set.of()), "NOPE", crm()))
                .isInstanceOf(CustomerNotFoundException.class);
    }
}
