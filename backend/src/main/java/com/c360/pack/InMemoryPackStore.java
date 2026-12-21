package com.c360.pack;

import com.c360.config.C360Properties;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Keeps packs in memory (lost on restart), with a cap on the number of orgs so memory cannot be filled.
 * The live pack is the active version of the underlying InMemoryConfigStore.
 */
@Component
public class InMemoryPackStore implements PackStore {
    private final Map<String, DomainPack> proposals = new ConcurrentHashMap<>();
    private final InMemoryConfigStore config;

    @Autowired
    public InMemoryPackStore(C360Properties props) { this.config = new InMemoryConfigStore(props.maxTenants()); }

    public InMemoryPackStore() { this.config = new InMemoryConfigStore(1000); }

    /** Lets a test wrap the config store, for example to pause a reader at a chosen point. */
    public InMemoryPackStore(InMemoryConfigStore config) { this.config = config; }

    @Override public ConfigStore config() { return config; }

    @Override public Optional<DomainPack> find(String tenantId) {
        return config.head(tenantId).map(ConfigHead::activeVersion).flatMap(v -> config.version(tenantId, v)).map(ConfigVersion::pack);
    }

    @Override public Optional<DomainPack> findProposal(String tenantId) {
        return config.findDraft(tenantId).map(DraftState::generated).or(() -> Optional.ofNullable(proposals.get(tenantId)));
    }

    @Override public void clearProposal(String tenantId) { proposals.remove(tenantId); }

    /** Publishes the pack as a new active version, with no snapshot. */
    @Override public void save(DomainPack pack) {
        var tenant = pack.tenantId();
        config.register(tenant);
        var revision = config.head(tenant).map(ConfigHead::revision).orElse(0L);
        config.publish(tenant, revision, new ConfigStore.Publication(Instant.now(), "system", "saved directly", pack, null));
    }

    @Override public void saveProposal(DomainPack pack) {
        config.register(pack.tenantId());
        proposals.put(pack.tenantId(), pack);
    }
}
