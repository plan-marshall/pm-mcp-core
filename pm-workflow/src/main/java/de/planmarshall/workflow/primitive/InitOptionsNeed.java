/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.util.Objects;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.workflow.plan.PlanAxisLevels;

/**
 * The decision of what {@code init.options} asks when the plan starts (State Catalogue § Asked When Needed; Workflow
 * DSL § Posture and Base Branch): the posture only where neither the plan's {@code overrides.json}, the project's
 * {@code plan_defaults.posture} nor the machine sets it (through the shipped {@link PlanAxisLevels}), with
 * {@code standard} preselected; and the base branch only where neither the plan's overrides, the project nor the
 * machine sets it, and never for a {@code pr} start, whose base branch the pull request supplies and the start writes
 * into {@code overrides.json}.
 *
 * @since 0.1
 */
@UtilityClass
public class InitOptionsNeed {

    /** The shipped posture preselected in the offer. */
    public static final String STANDARD_POSTURE = "standard";

    /**
     * The options {@code init.options} asks.
     *
     * @param posture    whether the posture is asked
     * @param baseBranch whether the base branch is asked
     * @since 0.1
     */
    public record Options(boolean posture, boolean baseBranch) {

        /** @return whether no option is asked */
        public boolean none() {
            return !posture && !baseBranch;
        }
    }

    /**
     * Decides the options to ask.
     *
     * @param levels           the posture levels of the plan, project and machine
     * @param planBaseBranch   the plan's own base branch; {@code null} when unset
     * @param projectBaseBranch the project's base branch; {@code null} when unset
     * @param machineBaseBranch the machine's base branch; {@code null} when unset
     * @param source           the plan's source; a {@code pr} start never asks the base branch
     * @return which options are asked
     * @throws NullPointerException if the levels or the source are {@code null}
     */
    public static Options options(PlanAxisLevels levels, @Nullable String planBaseBranch,
            @Nullable String projectBaseBranch, @Nullable String machineBaseBranch, Kind source) {
        Objects.requireNonNull(levels, "levels");
        Objects.requireNonNull(source, "source");
        var postureAsked = asksPosture(levels);
        var baseAsked = source != Kind.PR && planBaseBranch == null && projectBaseBranch == null
                && machineBaseBranch == null;
        return new Options(postureAsked, baseAsked);
    }

    /**
     * @param levels the posture levels
     * @return whether no level sets the posture, so {@code init.options} asks it
     */
    public static boolean asksPosture(PlanAxisLevels levels) {
        return Objects.requireNonNull(levels, "levels").posture().isEmpty();
    }

    /**
     * @return the posture preselected in the offer
     */
    public static String defaultPosture() {
        return STANDARD_POSTURE;
    }
}
