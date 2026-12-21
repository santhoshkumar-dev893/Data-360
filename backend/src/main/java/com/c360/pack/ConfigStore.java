package com.c360.pack;

import com.c360.setup.OrgSchema;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Versioned configuration per tenant. The primitives are each atomic on their own so a database adapter
 * (Catalyst NoSQL next) can map them to a conditional put (create-only) and a conditional update (HEAD).
 * Versions are immutable. HEAD moves only by compare-and-set on its revision. Audit entries are append-only.
 */
public interface ConfigStore {
    /**
     * What to publish; the store assigns the version number. sourceDraftRevision is the draft revision the pack
     * was composed from (null for a publish that has no draft, such as a direct save).
     */
    record Publication(Instant at, String by, String note, DomainPack pack, OrgSchema schema, Long sourceDraftRevision) {
        public Publication(Instant at, String by, String note, DomainPack pack, OrgSchema schema) {
            this(at, by, note, pack, schema, null);
        }
    }

    // ---- draft (one per tenant)
    Optional<DraftState> findDraft(String tenant);
    /** Stores a scan's output: revision moves up, overrides are kept, the schema becomes the latest snapshot. */
    DraftState saveGenerated(String tenant, DomainPack generated, OrgSchema schema);
    /** Replaces the overrides if the draft is still at expectedRevision; the revision moves up. */
    DraftState replaceOps(String tenant, long expectedRevision, List<ConfigOp> ops);
    void discardDraft(String tenant);
    /** The schema of the most recent scan; survives discarding the draft. */
    Optional<OrgSchema> latestSnapshot(String tenant);

    // ---- versions and HEAD
    Optional<ConfigHead> head(String tenant);
    /** Create-only: false (and nothing written) when that version number already exists. */
    boolean createVersion(String tenant, ConfigVersion version);
    Optional<ConfigVersion> version(String tenant, long number);
    /** Moves HEAD to next only if its revision is still expectedRevision (0 when there is no HEAD yet). */
    boolean casHead(String tenant, long expectedRevision, ConfigHead next);

    // ---- audit
    /** Appends and returns the entry's unique key (time + uuid). There is no update or delete. */
    String appendAudit(String tenant, AuditEntry entry);
    /** Newest first. */
    List<AuditEntry> audit(String tenant, int limit);

    /**
     * Publish = write a new version (create-only), then compare-and-set HEAD on the revision the caller read.
     * Of two publishers of the same revision exactly one wins; the other gets StaleRevisionException and
     * nothing it wrote can overwrite the winner's version. A draft revision already published (recorded on
     * HEAD) is refused the same way, so one draft cannot go live twice even if the publishers read HEAD at
     * different moments.
     */
    default ConfigVersion publish(String tenant, long expectedRevision, Publication p) {
        var head = head(tenant).orElse(ConfigHead.empty());
        if (head.revision() != expectedRevision) throw new StaleRevisionException("Configuration changed since you read it.");
        if (p.sourceDraftRevision() != null && head.sourceDraftRevision() != null
                && p.sourceDraftRevision() <= head.sourceDraftRevision()) {
            throw new StaleRevisionException("That draft revision was already published.");
        }
        long candidate = head.nextVersion();
        ConfigVersion created = null;
        for (int attempt = 0; attempt < 8 && created == null; attempt++, candidate++) {
            var v = new ConfigVersion(candidate, p.at(), p.by(), p.note(), p.pack(), p.schema());
            if (createVersion(tenant, v)) created = v;
            else if (head.published().contains(candidate)) throw new StaleRevisionException("Version already published.");
            // else: a stray version from a publisher that lost its race, or one still in flight; try the next number.
        }
        if (created == null) throw new StaleRevisionException("Could not allocate a version number.");
        var published = new ArrayList<>(head.published());
        published.add(created.version());
        var source = p.sourceDraftRevision() != null ? p.sourceDraftRevision() : head.sourceDraftRevision();
        var next = new ConfigHead(head.revision() + 1, created.version() + 1, created.version(), List.copyOf(published), source);
        if (!casHead(tenant, expectedRevision, next)) throw new StaleRevisionException("Configuration changed since you read it.");
        return created;
    }
}
