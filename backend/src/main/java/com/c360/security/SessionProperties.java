package com.c360.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param secret        shared HMAC secret; must equal the CRM org variable c360_session_secret
 * @param adminProfiles CRM profile names allowed to run setup (scan and approve)
 * @param maxTtlSeconds longest token lifetime accepted, so a leaked long-lived token is refused
 */
@ConfigurationProperties(prefix = "c360.session")
public record SessionProperties(String secret, List<String> adminProfiles, int maxTtlSeconds) {}
