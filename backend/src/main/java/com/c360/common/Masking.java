package com.c360.common;

/** Masking happens on the server, so unmasked values never reach the browser. */
public final class Masking {
    private Masking() {}

    public static String last4(String v) {
        if (v == null || v.isBlank()) return v;
        var digits = v.replaceAll("\\s", "");
        return digits.length() <= 4 ? "****" : "****" + digits.substring(digits.length() - 4);
    }

    public static String email(String v) {
        if (v == null || !v.contains("@")) return v;
        int at = v.indexOf('@');
        return (at <= 1 ? "*" : v.charAt(0) + "***") + v.substring(at);
    }

    private static final java.util.regex.Pattern PAN = java.util.regex.Pattern.compile("\\b[A-Z]{5}[0-9]{4}[A-Z]\\b");
    private static final java.util.regex.Pattern EMAIL = java.util.regex.Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    // Phone numbers written with separators ("98765 43210", "+91 98765-43210"); dates like 2026-12-01 have no 3+ digit group after a dash.
    private static final java.util.regex.Pattern PHONE =
            java.util.regex.Pattern.compile("(?<![\\d])(?:\\+?\\d{1,3}[\\s-])?\\d{3,5}[\\s-]\\d{3,5}(?:[\\s-]\\d{2,5})?(?![\\d])");
    private static final java.util.regex.Pattern DIGITS = java.util.regex.Pattern.compile("\\d{6,}");

    /** Hides identifiers inside free text: PAN, emails, phone numbers, and any run of 6+ digits (last 4 kept). */
    public static String scrub(String text) {
        if (text == null || text.isBlank()) return text;
        var out = PAN.matcher(text).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(last4(m.group())));
        out = EMAIL.matcher(out).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(email(m.group())));
        out = PHONE.matcher(out).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(last4(m.group().replaceAll("[^0-9]", ""))));
        return DIGITS.matcher(out).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(last4(m.group())));
    }
}
