package com.c360.pack;

import java.util.List;

/**
 * The per-tenant HEAD pointer. revision moves on every publish or activate and is what compare-and-set checks.
 * published lists the versions that really went live; a version written by a publisher that then lost the
 * race stays in the store untouched but is never listed here. sourceDraftRevision is the highest draft revision
 * published so far (null before any draft was published): a draft revision at or below it is already live, so
 * it is refused in the same compare-and-set that moves HEAD.
 */
public record ConfigHead(long revision, long nextVersion, Long activeVersion, List<Long> published, Long sourceDraftRevision) {
    public ConfigHead(long revision, long nextVersion, Long activeVersion, List<Long> published) {
        this(revision, nextVersion, activeVersion, published, null);
    }

    public static ConfigHead empty() { return new ConfigHead(0, 1, null, List.of()); }
}
