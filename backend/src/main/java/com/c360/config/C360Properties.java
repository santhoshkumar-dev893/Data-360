package com.c360.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "c360")
public record C360Properties(
        List<String> allowedOrigins,   // widget origins allowed by CORS
        String defaultDomain,          // used when the scan finds no domain
        int timeoutSeconds,            // longest wait for holdings / timeline
        boolean devMode,               // local development only, see DevAccess
        String devOrg,                 // the org id dev mode acts for
        int scanCooldownSeconds,       // minimum gap between two scans of one org
        int maxTenants,                // how many orgs' packs the store keeps
        int maxConcurrentCalls,        // simultaneous Zoho calls per tenant
        int deadlineMs) {              // overall time to build one 360 (also capped by timeoutSeconds)

    @ConstructorBinding
    public C360Properties {
        if (scanCooldownSeconds <= 0) scanCooldownSeconds = 60;
        if (maxTenants <= 0) maxTenants = 1000;
        if (maxConcurrentCalls <= 0) maxConcurrentCalls = 5;
        if (deadlineMs <= 0) deadlineMs = 2800;
    }

    /** The earlier shape, kept so existing callers keep compiling. */
    public C360Properties(List<String> allowedOrigins, String defaultDomain, int timeoutSeconds, boolean devMode,
                          String devOrg, int scanCooldownSeconds, int maxTenants) {
        this(allowedOrigins, defaultDomain, timeoutSeconds, devMode, devOrg, scanCooldownSeconds, maxTenants, 0, 0);
    }

    /** Wait for the whole 360: the deadline, or timeoutSeconds when that is shorter. */
    public long effectiveDeadlineMs() {
        return timeoutSeconds > 0 ? Math.min(deadlineMs, timeoutSeconds * 1000L) : deadlineMs;
    }

    /** Defaults with dev mode off, for tests. */
    public static C360Properties of(List<String> allowedOrigins, String defaultDomain, int timeoutSeconds) {
        return new C360Properties(allowedOrigins, defaultDomain, timeoutSeconds, false, null, 60, 1000, 0, 0);
    }
}
