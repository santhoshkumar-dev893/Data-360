package com.c360.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/** Server-side Zoho OAuth settings. Values come from environment variables / Catalyst secrets. */
@ConfigurationProperties(prefix = "zoho")
public record ZohoProperties(
        String accountsUrl,   // https://accounts.zoho.in  (India DC)
        String apiBase,       // https://www.zohoapis.in/crm/v8
        String clientId,
        String clientSecret,
        String refreshToken,
        int connectTimeoutMs, // give up connecting to Zoho after this (default 2000)
        int readTimeoutMs) {  // give up waiting for Zoho's answer after this (default 5000)

    @ConstructorBinding
    public ZohoProperties {
        if (connectTimeoutMs <= 0) connectTimeoutMs = 2000;
        if (readTimeoutMs <= 0) readTimeoutMs = 5000;
    }

    /** The earlier shape, kept so existing callers keep compiling. */
    public ZohoProperties(String accountsUrl, String apiBase, String clientId, String clientSecret, String refreshToken) {
        this(accountsUrl, apiBase, clientId, clientSecret, refreshToken, 0, 0);
    }
}
