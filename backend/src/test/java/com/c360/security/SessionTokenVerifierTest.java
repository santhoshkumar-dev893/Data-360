package com.c360.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SessionTokenVerifierTest {
    static final String SECRET = "test-secret";
    static final long NOW = 1_800_000_000_000L;
    final SessionTokenVerifier verifier = new SessionTokenVerifier(SECRET, Duration.ofMinutes(10),
            Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC));

    @Test
    void acceptsDelugeStyleBase64Signature() {
        var t = verifier.verify(TestTokens.deluge(SECRET, "org1", "Administrator", "C1", NOW + 300_000));
        assertThat(t.org()).isEqualTo("org1");
        assertThat(t.profile()).isEqualTo("Administrator");
        assertThat(t.rid()).isEqualTo("C1");
        assertThat(t.expMs()).isEqualTo(NOW + 300_000);
    }

    @Test
    void acceptsHexSignature() {
        var token = TestTokens.sign(SECRET, TestTokens.payload("org1", "Standard", "", NOW + 60_000), true);
        assertThat(verifier.verify(token).rid()).isEmpty();
    }

    @Test
    void rejectsWrongSecret() {
        assertCode(TestTokens.deluge("other-secret", "org1", "Standard", "C1", NOW + 60_000), "BAD_SIGNATURE");
    }

    @Test
    void rejectsTamperedPayload() {
        var good = TestTokens.deluge(SECRET, "org1", "Standard", "C1", NOW + 60_000);
        var forged = TestTokens.deluge(SECRET, "org2", "Administrator", "C1", NOW + 60_000);
        var mixed = forged.substring(0, forged.lastIndexOf('.')) + good.substring(good.lastIndexOf('.'));
        assertCode(mixed, "BAD_SIGNATURE");
    }

    @Test
    void rejectsExpired() {
        assertCode(TestTokens.deluge(SECRET, "org1", "Standard", "C1", NOW - 1), "EXPIRED");
    }

    @Test
    void rejectsLifetimeLongerThanAllowed() {
        assertCode(TestTokens.deluge(SECRET, "org1", "Standard", "C1", NOW + Duration.ofHours(2).toMillis()), "TTL_TOO_LONG");
    }

    @Test
    void rejectsMalformed() {
        assertCode("no-dot-here", "MALFORMED");
        assertCode(TestTokens.sign(SECRET, "not json", false), "MALFORMED");
        assertCode(TestTokens.sign(SECRET, "{\"org\":\"org1\",\"exp_ms\":" + (NOW + 60_000) + "}", false), "MALFORMED");
    }

    @Test
    void refusesEverythingWhenNoSecretIsConfigured() {
        var unconfigured = new SessionTokenVerifier("", Duration.ofMinutes(10), Clock.systemUTC());
        assertThatThrownBy(() -> unconfigured.verify("a.b"))
                .isInstanceOf(TokenException.class)
                .extracting(e -> ((TokenException) e).code()).isEqualTo("NOT_CONFIGURED");
    }

    private void assertCode(String token, String code) {
        assertThatThrownBy(() -> verifier.verify(token))
                .isInstanceOf(TokenException.class)
                .extracting(e -> ((TokenException) e).code()).isEqualTo(code);
    }
}
