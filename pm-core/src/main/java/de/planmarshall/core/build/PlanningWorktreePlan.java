/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The decision about the planning tree of a plan (PM-ARCH-5; Filesystem Layout § Planning Tree). Until its own worktree
 * exists, a plan reads the project in a detached worktree at its {@code main_sha}, at
 * {@code .marshall/local/worktrees/planning-<plan_id>}, and never in the checkout of the operator, which can be behind,
 * on another branch or half edited.
 * <p>
 * The decision reads nothing of the checkout, so it names the tree whatever the checkout holds, and nobody has a reason
 * to touch the checkout for it. {@link PlanningWorktrees} observes and applies.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanningWorktreePlan {

    /** The name prefix of a planning tree. */
    public static final String PREFIX = "planning-";

    private static final Pattern PLAN_ID = Pattern.compile("[a-z0-9][a-z0-9-]{1,62}[a-z0-9]");
    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}");

    /** What the lifecycle of the tree does next. */
    public enum Action {
        /** Create the tree at the base. */
        CREATE,
        /** Read the tree that is there. */
        REUSE,
        /** Remove the tree and create it again: it is dirty or stands elsewhere. */
        REPLACE,
        /** Remove the tree: the plan reads another one, or has ended. */
        REMOVE,
        /** The plan has no planning tree and none is there. */
        NONE
    }

    /** Where the plan stands. */
    public enum Need {
        /** It plans and has no worktree: it reads the planning tree. */
        PLANNING,
        /** Its change exists already, in the lanes {@code land} and {@code adopt}. */
        CHANGE_EXISTS,
        /** It has its own worktree and reads that, also when it returns to planning. */
        HAS_WORKTREE,
        /** It has ended. */
        ENDED
    }

    /**
     * A planning tree as it was found.
     *
     * @param commit the commit it stands at; {@code null} when that cannot be read
     * @param clean  whether git reports no difference from that commit
     * @since 0.1
     */
    public record Observed(@Nullable String commit, boolean clean) {
    }

    /**
     * What to do, and with which tree.
     *
     * @param action the act
     * @param path   the repository-relative path of the planning tree
     * @since 0.1
     */
    public record Decision(Action action, String path) {

        /** @throws NullPointerException if a component is {@code null} */
        public Decision {
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * @param text a text
     * @return whether it has the form of a plan id
     */
    public static boolean isPlanId(String text) {
        return PLAN_ID.matcher(Objects.requireNonNull(text, "text")).matches();
    }

    /**
     * @param planId a plan id
     * @return the directory name of its planning tree
     * @throws IllegalArgumentException if the id is none
     */
    public static String name(String planId) {
        if (!isPlanId(planId)) {
            throw new IllegalArgumentException("not a plan id: " + planId);
        }
        return PREFIX + planId;
    }

    /**
     * @param planId a plan id
     * @return the repository-relative path of its planning tree
     * @throws IllegalArgumentException if the id is none
     */
    public static String path(String planId) {
        return BaselineWorktreePlan.ROOT + "/" + name(planId);
    }

    /**
     * @param directoryName the name of a directory below the worktrees
     * @return the plan whose planning tree has this name; empty for every other name. A plan whose own id begins with
     *         {@value #PREFIX} has a worktree of such a name too: only its record tells the two apart.
     */
    public static Optional<String> planOf(String directoryName) {
        return Optional.of(directoryName).filter(name -> name.startsWith(PREFIX))
                .map(name -> name.substring(PREFIX.length())).filter(PlanningWorktreePlan::isPlanId);
    }

    /**
     * Decides about the planning tree of a plan.
     *
     * @param planId   the plan id
     * @param mainSha  the commit its base stamp recorded
     * @param need     where the plan stands
     * @param observed the tree that is there; {@code null} for none
     * @return the decision
     * @throws IllegalArgumentException if the id is no plan id or the commit no commit
     */
    public static Decision decide(String planId, String mainSha, Need need, @Nullable Observed observed) {
        Objects.requireNonNull(need, "need");
        if (!COMMIT.matcher(Objects.requireNonNull(mainSha, "mainSha")).matches()) {
            throw new IllegalArgumentException("not a commit: " + mainSha);
        }
        return new Decision(action(mainSha, need, observed), path(planId));
    }

    private static Action action(String mainSha, Need need, @Nullable Observed observed) {
        if (need != Need.PLANNING) {
            return observed == null ? Action.NONE : Action.REMOVE;
        }
        if (observed == null) {
            return Action.CREATE;
        }
        return observed.clean() && mainSha.equals(observed.commit()) ? Action.REUSE : Action.REPLACE;
    }
}
