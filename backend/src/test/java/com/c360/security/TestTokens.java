package com.c360.security;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Mints tokens the same way the c360_session Deluge function does: Base64(JSON) + "." + HMAC-SHA256. */
public final class TestTokens {
    private TestTokens() {}

    public static String deluge(String secret, String org, String profile, String rid, long expMs) {
        return sign(secret, payload(org, profile, rid, expMs), false);
    }

    public static String payload(String org, String profile, String rid, long expMs) {
        return "{\"org\":\"" + org + "\",\"uid\":\"u1\",\"email\":\"rm@example.com\",\"profile\":\"" + profile
                + "\",\"role\":\"RM\",\"rid\":\"" + rid + "\",\"exp_ms\":" + expMs + "}";
    }

    public static String sign(String secret, String json, boolean hex) {
        String payloadB64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] sig = mac.doFinal(payloadB64.getBytes(StandardCharsets.UTF_8));
            return payloadB64 + "." + (hex ? HexFormat.of().formatHex(sig) : Base64.getEncoder().encodeToString(sig));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
