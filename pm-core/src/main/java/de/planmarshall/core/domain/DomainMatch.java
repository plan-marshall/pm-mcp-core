/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;

/**
 * One leg by which a domain reached a detection, with the number of matches it carried (Phase Workflows § Widen-Only
 * Domain Re-Merge, Match Provenance).
 * <p>
 * The record is the {@code facts} line of the specification as a value: per domain, its {@code source} and its
 * {@code matches: N}. A domain can contribute several rows — a domain that is on the floor and matched paths carries
 * both — so the provenance of a result is never flattened into one number per domain.
 * <p>
 * The sources are the three inclusion legs of the specification and one value the detection itself never produces:
 * {@link Source#ALWAYS_ON} is the descriptor's (or the project override's) floor and always carries {@code 0}, because
 * it is a flag and no count; {@link Source#GLOB} is the number of the plan's file paths that match the domain's
 * detection globs, each path counted once however many globs match it; {@link Source#NARRATIVE} is the count the caller
 * supplies; and {@link Source#RECORDED} appears only on a widened result, for a domain the plan had already recorded and
 * that no leg produced.
 *
 * @param domainId the domain the leg belongs to
 * @param source   the inclusion leg
 * @param matches  the number of matches the leg carried; {@code 0} for the floor
 * @since 0.1
 */
public record DomainMatch(String domainId, DomainMatch.Source source, int matches) {

    /** The inclusion legs of a detection. The set is closed. */
    public enum Source {

        /** The floor: the domain is offered without evidence. */
        ALWAYS_ON("always_on"),
        /** The plan's file paths matched against the domain's detection globs. */
        GLOB("glob"),
        /** The matches the caller supplies for the domain. */
        NARRATIVE("narrative"),
        /** A domain the plan had already recorded; it appears only on a widened detection. */
        RECORDED("recorded");

        private final String wire;

        Source(String wire) {
            this.wire = wire;
        }

        /** @return the source as the specification and a representation spell it */
        public String wire() {
            return wire;
        }
    }

    /**
     * @throws NullPointerException     if a member is {@code null}
     * @throws IllegalArgumentException if the domain id is blank or the match count is negative
     */
    public DomainMatch {
        if (Objects.requireNonNull(domainId, "domainId").isBlank()) {
            throw new IllegalArgumentException("A match names a domain");
        }
        Objects.requireNonNull(source, "source");
        if (matches < 0) {
            throw new IllegalArgumentException("A match count is never negative: " + matches);
        }
    }

    /** @return whether the leg carried at least one match */
    public boolean matched() {
        return matches > 0;
    }
}
