package com.c360;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.c360.config.C360Properties;
import com.c360.pack.AuditEntry;
import com.c360.pack.ConfigHead;
import com.c360.pack.ConfigStore.Publication;
import com.c360.pack.ConfigVersion;
import com.c360.pack.DomainPack;
import com.c360.pack.InMemoryConfigStore;
import com.c360.pack.InMemoryPackStore;
import com.c360.pack.StaleRevisionException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/** The versioned configuration store: immutable versions, compare-and-set HEAD, append-only audit. */
class ConfigStoreTest {
    private static DomainPack pack(String tenant, String domain) {
        return new DomainPack(tenant, domain, 0.5, DomainPack.Status.APPROVED, null, List.of(), List.of(), Set.of(), null, List.of());
    }

    private static Publication publication(String by, String domain) {
        return new Publication(Instant.now(), by, "note " + by, pack("t1", domain), null);
    }

    @Test
    void versionsAreCreateOnly() {
        var store = new InMemoryConfigStore(1000);
        var first = new ConfigVersion(1, Instant.now(), "a", "first", pack("t1", "banking"), null);
        var second = new ConfigVersion(1, Instant.now(), "b", "second", pack("t1", "insurance"), null);
        assertThat(store.createVersion("t1", first)).isTrue();
        assertThat(store.createVersion("t1", second)).isFalse();
        assertThat(store.version("t1", 1).orElseThrow().pack().domain()).isEqualTo("banking");
    }

    @Test
    void headMovesOnlyWhenTheRevisionMatches() {
        var store = new InMemoryConfigStore(1000);
        assertThat(store.head("t1")).isEmpty();
        var next = new ConfigHead(1, 2, 1L, List.of(1L));
        assertThat(store.casHead("t1", 5, next)).isFalse();
        assertThat(store.casHead("t1", 0, next)).isTrue();
        assertThat(store.casHead("t1", 0, next)).isFalse();
        assertThat(store.head("t1").orElseThrow().activeVersion()).isEqualTo(1L);
    }

    @Test
    void twoPublishersOfTheSameRevisionExactlyOneWins() throws Exception {
        for (int round = 0; round < 50; round++) {
            var store = new InMemoryConfigStore(1000);
            var barrier = new CyclicBarrier(2);
            var pool = Executors.newFixedThreadPool(2);
            try {
                var futures = new ArrayList<Future<ConfigVersion>>();
                for (var who : List.of("alice", "bob")) {
                    futures.add(pool.submit(() -> {
                        barrier.await();
                        return store.publish("t1", 0, publication(who, "banking-" + who));
                    }));
                }
                int wins = 0, stale = 0;
                ConfigVersion winner = null;
                for (var f : futures) {
                    try { winner = f.get(); wins++; }
                    catch (java.util.concurrent.ExecutionException e) {
                        assertThat(e.getCause()).isInstanceOf(StaleRevisionException.class);
                        stale++;
                    }
                }
                assertThat(wins).isEqualTo(1);
                assertThat(stale).isEqualTo(1);
                var head = store.head("t1").orElseThrow();
                assertThat(head.published()).containsExactly(winner.version());
                assertThat(head.activeVersion()).isEqualTo(winner.version());
                // The winner's content is intact: nothing overwrote it.
                var stored = store.version("t1", winner.version()).orElseThrow();
                assertThat(stored.publishedBy()).isEqualTo(winner.publishedBy());
                assertThat(stored.pack().domain()).isEqualTo("banking-" + winner.publishedBy());
            } finally { pool.shutdownNow(); }
        }
    }

    @Test
    void publishingAStaleHeadRevisionIsRefused() {
        var store = new InMemoryConfigStore(1000);
        store.publish("t1", 0, publication("a", "banking"));
        assertThatThrownBy(() -> store.publish("t1", 0, publication("b", "insurance")))
                .isInstanceOf(StaleRevisionException.class);
        assertThat(store.publish("t1", 1, publication("b", "insurance")).version()).isEqualTo(2);
        assertThat(store.version("t1", 1).orElseThrow().pack().domain()).isEqualTo("banking");
    }

    @Test
    void auditKeysAreUniqueAndEntriesAreKept() {
        var store = new InMemoryConfigStore(1000);
        var same = Instant.parse("2026-12-01T10:00:00Z");
        var k1 = store.appendAudit("t1", new AuditEntry(same, "u1", "SCAN", "one"));
        var k2 = store.appendAudit("t1", new AuditEntry(same, "u1", "SCAN", "two"));
        assertThat(k1).isNotEqualTo(k2);
        assertThat(store.audit("t1", 50)).extracting(AuditEntry::detail).containsExactlyInAnyOrder("one", "two");
        assertThat(store.audit("t1", 1)).hasSize(1);
    }

    @Test
    void packStoreFindReturnsTheActiveVersionsPack() {
        var packs = new InMemoryPackStore();
        assertThat(packs.find("t1")).isEmpty();
        packs.config().publish("t1", 0, publication("a", "banking"));
        packs.config().publish("t1", 1, publication("a", "insurance"));
        assertThat(packs.find("t1").orElseThrow().domain()).isEqualTo("insurance");
        var head = packs.config().head("t1").orElseThrow();
        assertThat(packs.config().casHead("t1", head.revision(),
                new ConfigHead(head.revision() + 1, head.nextVersion(), 1L, head.published()))).isTrue();
        assertThat(packs.find("t1").orElseThrow().domain()).isEqualTo("banking");
    }

    @Test
    void configStoreKeepsTheTenantCap() {
        var packs = new InMemoryPackStore(new C360Properties(List.of("*"), "generic", 3, false, null, 60, 1));
        packs.save(pack("a", "generic"));
        assertThatThrownBy(() -> packs.save(pack("b", "generic"))).isInstanceOf(IllegalStateException.class);
        assertThat(packs.find("a")).isPresent();
    }
}
