package com.c360.pack;

import java.time.Instant;

/** One line of the append-only audit trail. detail never holds record data or tokens. */
public record AuditEntry(Instant at, String actor, String action, String detail) {}
