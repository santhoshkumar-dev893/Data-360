package com.c360.pack;

import com.c360.setup.OrgSchema;
import java.time.Instant;

/** An immutable published configuration. schema is the snapshot it was validated against (null for legacy saves). */
public record ConfigVersion(long version, Instant publishedAt, String publishedBy, String note,
                            DomainPack pack, OrgSchema schema) {}
