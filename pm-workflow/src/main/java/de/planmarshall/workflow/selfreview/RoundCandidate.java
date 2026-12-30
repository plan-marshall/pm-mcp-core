/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * A candidate of a round and how it came into it.
 *
 * @param candidate the place to look at
 * @param origin    what brought it into the round
 * @param removedBy the step or task whose change removed a guard; {@code null} for every other candidate, and where
 *                  the handed texts do not show it
 * @since 0.1
 */
public record RoundCandidate(SurfaceCandidate candidate, Origin origin, @Nullable String removedBy) {

    private static final String LINES_AT = "lines_at";

    /** What brought a candidate into a round. */
    public enum Origin {
        /** A detector compared the head with the base of the plan. */
        DETECTED("detected"),
        /** The outline names the class as the one the plan removes. */
        SEEDED("seeded"),
        /** The change since the last reviewed round, with the passage around it. */
        PASSAGE("passage"),
        /** A file of the footprint names what changed since the last reviewed round. */
        REFERENCE("reference"),
        /** A run of the plan emitted a diagnostic about the footprint. */
        DIAGNOSTIC("diagnostic");

        private final String wireName;

        Origin(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the origin in the facts of a round */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @throws NullPointerException if the candidate or the origin is {@code null}
     */
    public RoundCandidate {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(origin, "origin");
    }

    /** @return the candidate as the facts of the review task carry it */
    Map<String, Object> asFact() {
        var fact = new LinkedHashMap<String, Object>();
        fact.put("origin", origin.wireName());
        fact.put("detector", candidate.detector());
        fact.put("path", candidate.path());
        fact.put("first_line", candidate.lines().first());
        fact.put("last_line", candidate.lines().last());
        fact.put("cause", candidate.cause());
        fact.put("reason", candidate.reason());
        if (origin == Origin.PASSAGE && !candidate.removed().isEmpty()) {
            fact.put(LINES_AT, "anchor");
        } else if (!candidate.removed().isEmpty()) {
            fact.put(LINES_AT, "base");
            if (candidate.basePath() != null) {
                fact.put("base_path", candidate.basePath());
            }
            fact.put("removed_by", removedBy == null ? "not_derived" : removedBy);
        }
        return fact;
    }
}
