package com.c360.security;

/** Why a session token was refused. The code is returned to the widget; the token itself is never logged. */
public class TokenException extends RuntimeException {
    private final String code;

    public TokenException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() { return code; }
}
