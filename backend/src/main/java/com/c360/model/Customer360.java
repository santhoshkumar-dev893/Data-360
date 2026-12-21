package com.c360.model;

import java.util.List;
import java.util.Map;

public record Customer360(
        String domain,
        CustomerProfile profile,
        List<Holding> holdings,
        List<TimelineEvent> timeline,
        Map<String, Object> insights,
        List<SourceStatus> sources) {   // additive: one entry per holdings / timeline source

    public Customer360(String domain, CustomerProfile profile, List<Holding> holdings,
                       List<TimelineEvent> timeline, Map<String, Object> insights) {
        this(domain, profile, holdings, timeline, insights, List.of());
    }
}
