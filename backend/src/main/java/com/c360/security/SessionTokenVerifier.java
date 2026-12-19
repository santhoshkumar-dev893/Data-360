package com.c360.security;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies the token minted by the c360_session Deluge function.
 *
 * <p>Format: {@code <payloadB64>.<signature>}, where payloadB64 is standard Base64 of a flat JSON object
 * and signature is HMAC-SHA256(secret, payloadB64) in Base64 or hex. Both encodings are accepted so the
 * Deluge side can use either output type of zoho.encryption.hmacsha256.
 */
public class SessionTokenVerifier {
    private final String secret;
    private final Duration maxTtl;
    private final Clock clock;

    public SessionTokenVerifier(String secret, Duration maxTtl, Clock clock) {
        this.secret = secret;
        this.maxTtl = maxTtl;
        this.clock = clock;
    }

    public SessionToken verify(String token) {
        if (secret == null || secret.isBlank()) {
            throw new TokenException("NOT_CONFIGURED", "The server has no session secret configured.");
        }
        if (token == null || token.isBlank()) {
            throw new TokenException("MISSING", "No session token was sent.");
        }
        int dot = token.lastIndexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            throw new TokenException("MALFORMED", "The session token is not in the expected format.");
        }
        String payloadB64 = token.substring(0, dot);
        String signature = token.substring(dot + 1);

        byte[] mac = hmac(payloadB64);
        boolean hexOk = equal(signature.toLowerCase(Locale.ROOT), HexFormat.of().formatHex(mac));
        boolean b64Ok = equal(signature, Base64.getEncoder().encodeToString(mac));
        if (!hexOk && !b64Ok) {
            throw new TokenException("BAD_SIGNATURE", "The session token signature is not valid.");
        }

        Map<String, Object> claims;
        try {
            String json = new String(Base64.getMimeDecoder().decode(payloadB64), StandardCharsets.UTF_8);
            claims = FlatJson.parse(json);
        } catch (RuntimeException e) {
            throw new TokenException("MALFORMED", "The session token payload could not be read.");
        }

        long exp = toLong(claims.get("exp_ms"));
        long now = clock.millis();
        if (now >= exp) {
            throw new TokenException("EXPIRED", "The session token has expired.");
        }
        if (exp - now > maxTtl.toMillis()) {
            throw new TokenException("TTL_TOO_LONG", "The session token lives longer than allowed.");
        }
        String org = str(claims.get("org"));
        String uid = str(claims.get("uid"));
        String email = str(claims.get("email"));
        if (org.isEmpty() || uid.isEmpty() || email.isEmpty()) {
            throw new TokenException("MALFORMED", "The session token is missing the org, user or email.");
        }
        return new SessionToken(org, uid, email, str(claims.get("profile")), str(claims.get("role")),
                str(claims.get("rid")), exp);
    }

    private byte[] hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }

    private static boolean equal(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static long toLong(Object v) {
        if (v instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(str(v));
        } catch (NumberFormatException e) {
            throw new TokenException("MALFORMED", "The session token has no valid expiry.");
        }
    }
}
