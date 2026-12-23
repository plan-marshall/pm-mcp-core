/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * When a placed unit is in force for a plan (PM-WF-22, PM-WF-16): a pure verdict over facts the caller passes. It
 * reads no git and raises nothing.
 * <p>
 * A project unit is a file of the repository and reaches a plan through git. A new plan starts from the base branch,
 * so it takes the unit only once the base branch's commit holds it; until then the next level answers. A running plan
 * works in its own worktree and is due to adopt the unit once that worktree holds it, which is after its next sync
 * with the base branch. Under {@code landing.files} the placing leaves the file uncommitted in the primary checkout,
 * where no plan reads it, so no plan takes it until a commit holds it. A machine unit is a file of the runtime and
 * is in force from its placing; a compiled unit always is.
 * <p>
 * The caller supplies the facts and acts on the verdict: raising {@code config_drift} at the phase handshake is the
 * assembly's, and the adoption itself is the path of {@code PlanInstanceComposer}.
 *
 * @since 0.1
 */
@UtilityClass
public class UnitInForce {

    /** The landing variant that leaves a change uncommitted in the primary checkout. */
    public static final String LANDING_FILES = "landing.files";

    /**
     * What a unit that is not yet in force waits for.
     *
     * @since 0.1
     */
    public enum Awaits {
        /** Under {@code landing.files}: no commit holds the unit yet. */
        COMMIT("awaits_commit"),
        /** The unit's landing has not reached the base branch. */
        LANDING("awaits_landing"),
        /** The base branch holds the unit, the running plan's worktree not yet: its next sync brings it. */
        SYNC("awaits_sync");

        private final String wireName;

        Awaits(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the name the reason is shown and recorded by
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The facts of one placed unit.
     *
     * @param level             the level the unit was placed at
     * @param landing           the project's landing in force, one of the three landing variants
     * @param baseHoldsUnit     whether the commit of the base branch holds the unit as placed
     * @param worktreeHoldsUnit whether the running plan's worktree holds the unit as placed; unused for a new plan
     * @since 0.1
     */
    @Builder
    public record Facts(UnitResolver.Level level, String landing, boolean baseHoldsUnit, boolean worktreeHoldsUnit) {

        /** @throws NullPointerException if the level or the landing is {@code null} */
        public Facts {
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(landing, "landing");
        }
    }

    /**
     * The verdict: the unit is in force for the plan, or the next level answers and the verdict says what the unit
     * waits for.
     *
     * @param inForce whether the plan takes the unit; for a running plan, whether it is due to adopt it
     * @param awaits  what the unit waits for; {@code null} exactly when it is in force
     * @since 0.1
     */
    public record Verdict(boolean inForce, @Nullable Awaits awaits) {

        /** @throws IllegalArgumentException unless exactly a unit not in force names what it waits for */
        public Verdict {
            if (inForce == (awaits != null)) {
                throw new IllegalArgumentException("A unit is in force or names what it waits for, never both");
            }
        }

        /**
         * @return what the unit waits for, empty when it is in force
         */
        public Optional<Awaits> waitsFor() {
            return Optional.ofNullable(awaits);
        }
    }

    /**
     * The verdict for a new plan, which starts from the base branch.
     *
     * @param facts the facts of the unit
     * @return in force for a machine or compiled unit and for a project unit the base branch holds; otherwise what
     *         the unit waits for, while the next level answers
     */
    public static Verdict forNewPlan(Facts facts) {
        Objects.requireNonNull(facts, "facts");
        if (facts.level() != UnitResolver.Level.PROJECT || facts.baseHoldsUnit()) {
            return new Verdict(true, null);
        }
        return new Verdict(false, beforeTheBase(facts));
    }

    /**
     * The verdict for a running plan, which works in its own worktree.
     *
     * @param facts the facts of the unit
     * @return due for a machine or compiled unit and for a project unit that the base branch and the plan's worktree
     *         both hold; otherwise what the unit waits for: the commit, the landing, or the plan's next sync with
     *         the base branch. A file in the worktree that the base branch does not hold makes no unit due
     */
    public static Verdict forRunningPlan(Facts facts) {
        Objects.requireNonNull(facts, "facts");
        if (facts.level() != UnitResolver.Level.PROJECT) {
            return new Verdict(true, null);
        }
        if (!facts.baseHoldsUnit()) {
            return new Verdict(false, beforeTheBase(facts));
        }
        return facts.worktreeHoldsUnit() ? new Verdict(true, null) : new Verdict(false, Awaits.SYNC);
    }

    private static Awaits beforeTheBase(Facts facts) {
        return LANDING_FILES.equals(facts.landing()) ? Awaits.COMMIT : Awaits.LANDING;
    }
}
