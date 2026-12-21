package com.c360.pack;

import com.c360.setup.OrgSchema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Keeps configuration in memory (lost on restart), with a cap on the number of orgs. */
public class InMemoryConfigStore implements ConfigStore {
    private final int maxTenants;
    private final Set<String> tenants = ConcurrentHashMap.newKeySet();
    private final Map<String, DraftState> drafts = new ConcurrentHashMap<>();
    private final Map<String, Long> lastDraftRevision = new ConcurrentHashMap<>();
    private final Map<String, OrgSchema> snapshots = new ConcurrentHashMap<>();
    private final Map<String, ConfigHead> heads = new ConcurrentHashMap<>();
    private final Map<String, Map<Long, ConfigVersion>> versions = new ConcurrentHashMap<>();
    private final Map<String, ConcurrentSkipListMap<String, AuditEntry>> audits = new ConcurrentHashMap<>();

    public InMemoryConfigStore(int maxTenants) { this.maxTenants = maxTenants; }

    /** Counts a tenant against the cap; an org already known can always carry on. */
    public synchronized void register(String tenant) {
        if (!tenants.contains(tenant) && tenants.size() >= maxTenants) throw new IllegalStateException("Pack store is full.");
        tenants.add(tenant);
    }

    @Override public Optional<DraftState> findDraft(String tenant) { return Optional.ofNullable(drafts.get(tenant)); }

    @Override public DraftState saveGenerated(String tenant, DomainPack generated, OrgSchema schema) {
        register(tenant);
        snapshots.put(tenant, schema);
        return drafts.compute(tenant, (t, cur) -> {
            long rev = Math.max(lastDraftRevision.getOrDefault(t, 0L), cur == null ? 0 : cur.revision()) + 1;
            lastDraftRevision.put(t, rev);
            return new DraftState(rev, generated, cur == null ? List.of() : cur.ops(), schema);
        });
    }

    @Override public DraftState replaceOps(String tenant, long expectedRevision, List<ConfigOp> ops) {
        return drafts.compute(tenant, (t, cur) -> {
            if (cur == null || cur.revision() != expectedRevision) throw new StaleRevisionException("The draft changed since you read it.");
            long rev = cur.revision() + 1;
            lastDraftRevision.put(t, rev);
            return new DraftState(rev, cur.generated(), List.copyOf(ops), cur.schema());
        });
    }

    @Override public void discardDraft(String tenant) { drafts.remove(tenant); }
    @Override public Optional<OrgSchema> latestSnapshot(String tenant) { return Optional.ofNullable(snapshots.get(tenant)); }
    @Override public Optional<ConfigHead> head(String tenant) { return Optional.ofNullable(heads.get(tenant)); }

    @Override public boolean createVersion(String tenant, ConfigVersion version) {
        register(tenant);
        return versions.computeIfAbsent(tenant, t -> new ConcurrentHashMap<>()).putIfAbsent(version.version(), version) == null;
    }

    @Override public Optional<ConfigVersion> version(String tenant, long number) {
        return Optional.ofNullable(versions.getOrDefault(tenant, Map.of()).get(number));
    }

    @Override public boolean casHead(String tenant, long expectedRevision, ConfigHead next) {
        register(tenant);
        var won = new AtomicBoolean();
        heads.compute(tenant, (t, cur) -> {
            long rev = cur == null ? 0 : cur.revision();
            if (rev != expectedRevision) return cur;
            won.set(true);
            return next;
        });
        return won.get();
    }

    @Override public String appendAudit(String tenant, AuditEntry entry) {
        // Time first so keys sort by time; the uuid keeps two entries of the same instant apart.
        var key = String.format("%015d%09d-%s", entry.at().getEpochSecond(), entry.at().getNano(), UUID.randomUUID());
        audits.computeIfAbsent(tenant, t -> new ConcurrentSkipListMap<>()).put(key, entry);
        return key;
    }

    @Override public List<AuditEntry> audit(String tenant, int limit) {
        var out = new ArrayList<AuditEntry>();
        for (var e : audits.getOrDefault(tenant, new ConcurrentSkipListMap<>()).descendingMap().values()) {
            if (out.size() >= limit) break;
            out.add(e);
        }
        return out;
    }
}
