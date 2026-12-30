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

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One deterministic detector of a surfacer. Its {@link #name()} is also the name of the defect class it finds, by which
 * the outline of a plan can name the class the plan removes.
 *
 * @since 0.1
 */
public interface Detector {

    /** What kind of statement a detector checks. */
    enum Family {
        /** The structure of the code. */
        STRUCTURAL("structural"),
        /** What a text says about the thing it describes. */
        PROSE_CONTRACT("prose_contract");

        private final String wireName;

        Family(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the family */
        public String wireName() {
            return wireName;
        }
    }

    /** @return the name of the detector and of the defect class it finds */
    String name();

    /** @return the family of the detector */
    Family family();

    /** @return the content classes whose files the detector examines */
    Set<String> contentClasses();

    /**
     * Finds what the change brought: a place that was the same at the base is no candidate.
     *
     * @param surface the files of the round
     * @return the candidates, ordered by path and line
     */
    List<SurfaceCandidate> detect(ReviewSurface surface);

    /**
     * Finds every place of the defect class at the head, also one that was there at the base: a plan that removes a
     * class has to see the places it left.
     *
     * @param surface the files of the round
     * @return the candidates, ordered by path and line; for a class that only a change can bring, those of
     *         {@link #detect(ReviewSurface)}
     */
    default List<SurfaceCandidate> seed(ReviewSurface surface) {
        return detect(surface);
    }

    /**
     * What the head no longer has, one by one for each candidate: one can stand for several, and a line can hold
     * several. A round learns from it whose change was the last to remove a part of a candidate.
     *
     * @param surface the files of the round
     * @return the removals by the candidates of {@link #detect(ReviewSurface)}; none for a detector that finds what the
     *         head has
     */
    default Map<SurfaceCandidate, List<Removal>> removals(ReviewSurface surface) {
        return Map.of();
    }

    /**
     * One thing the head no longer has.
     *
     * @param path the path of its file at the head
     * @param what what it was, the same for others that are equal to it
     * @param at   its place at the base, which tells equal ones apart
     */
    record Removal(String path, String what, int at) {

        /** @throws NullPointerException if a component is {@code null} */
        public Removal {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(what, "what");
        }

        /**
         * @param other another removal
         * @return whether the two are equal but for their place
         */
        boolean isLike(Removal other) {
            return path.equals(other.path) && what.equals(other.what);
        }
    }
}
