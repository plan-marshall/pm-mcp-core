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
import java.util.Objects;
import java.util.Set;

import de.planmarshall.workflow.finalize.LineRange;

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
     * What the head no longer has, one by one: a candidate can stand for several, and a line can hold several. A round
     * learns from it whose change was the last to remove a part of a candidate.
     *
     * @param surface the files of the round
     * @return the removals; none for a detector that finds what the head has
     */
    default List<Removal> removals(ReviewSurface surface) {
        return List.of();
    }

    /**
     * One thing the head no longer has.
     *
     * @param path  the path of its file at the head
     * @param lines its lines at the base
     * @param what  what it was, apart from others on the same lines
     */
    record Removal(String path, LineRange lines, String what) {

        /** @throws NullPointerException if a component is {@code null} */
        public Removal {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(lines, "lines");
            Objects.requireNonNull(what, "what");
        }
    }
}
