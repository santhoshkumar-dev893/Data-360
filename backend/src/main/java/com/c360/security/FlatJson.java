package com.c360.security;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parses one flat JSON object: string, number, boolean and null values only. Enough for the session token
 * payload, with no dependency on a JSON library. Nested objects or arrays are rejected.
 */
final class FlatJson {
    private final String s;
    private int i;

    private FlatJson(String s) { this.s = s; }

    static Map<String, Object> parse(String json) {
        var p = new FlatJson(json);
        var map = p.object();
        p.ws();
        if (p.i != p.s.length()) throw new IllegalArgumentException("Trailing characters");
        return map;
    }

    private Map<String, Object> object() {
        ws();
        expect('{');
        var map = new LinkedHashMap<String, Object>();
        ws();
        if (peek() == '}') { i++; return map; }
        while (true) {
            ws();
            String key = string();
            ws();
            expect(':');
            ws();
            map.put(key, value());
            ws();
            char c = next();
            if (c == '}') return map;
            if (c != ',') throw new IllegalArgumentException("Expected , or } at " + (i - 1));
        }
    }

    private Object value() {
        char c = peek();
        if (c == '"') return string();
        if (c == '-' || Character.isDigit(c)) return number();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        throw new IllegalArgumentException("Unsupported value at " + i);
    }

    private String string() {
        expect('"');
        var sb = new StringBuilder();
        while (true) {
            char c = next();
            if (c == '"') return sb.toString();
            if (c != '\\') { sb.append(c); continue; }
            char e = next();
            switch (e) {
                case '"', '\\', '/' -> sb.append(e);
                case 'b' -> sb.append('\b');
                case 'f' -> sb.append('\f');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                case 't' -> sb.append('\t');
                case 'u' -> {
                    if (i + 4 > s.length()) throw new IllegalArgumentException("Bad unicode escape");
                    sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                }
                default -> throw new IllegalArgumentException("Bad escape at " + (i - 1));
            }
        }
    }

    private Number number() {
        int start = i;
        if (peek() == '-') i++;
        while (i < s.length() && "0123456789.eE+-".indexOf(s.charAt(i)) >= 0) i++;
        String n = s.substring(start, i);
        if (n.contains(".") || n.contains("e") || n.contains("E")) return Double.parseDouble(n);
        return Long.parseLong(n);
    }

    private void ws() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
    }

    private char peek() {
        if (i >= s.length()) throw new IllegalArgumentException("Unexpected end");
        return s.charAt(i);
    }

    private char next() {
        char c = peek();
        i++;
        return c;
    }

    private void expect(char c) {
        if (next() != c) throw new IllegalArgumentException("Expected " + c + " at " + (i - 1));
    }
}
