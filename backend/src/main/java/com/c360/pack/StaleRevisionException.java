package com.c360.pack;

/** A compare-and-set failed: someone changed the draft or HEAD since the caller read it. */
public class StaleRevisionException extends RuntimeException {
    public StaleRevisionException(String message) { super(message); }
}
