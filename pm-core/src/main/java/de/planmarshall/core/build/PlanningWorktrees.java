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

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.build.PlanningWorktreePlan.Need;
import de.planmarshall.core.build.PlanningWorktreePlan.Observed;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.DetachedWorktree;
import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * Observes the planning tree of a plan through {@link PlanWorktrees} and carries the decision of
 * {@link PlanningWorktreePlan} out (PM-ARCH-5; Filesystem Layout § Planning Tree). The caller holds what keeps two
 * planning jobs of one plan apart.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanningWorktrees {

    private static final CuiLogger LOGGER = new CuiLogger(PlanningWorktrees.class);

    /** The reason when the worktree of another plan stands where the planning tree would be. */
    public static final String WORKTREE_OF_A_PLAN = "worktree_of_a_plan";

    /**
     * Makes the planning tree agree with where the plan stands, before each planning job and each planning read. It
     * never touches the worktree of another plan (see {@link #isWorktreeOfAPlan}): a plan that reads the planning tree
     * ends with {@value #WORKTREE_OF_A_PLAN} then, and every other one has none.
     *
     * @param plan      the scope of the plan
     * @param mainSha   the commit its base stamp recorded
     * @param need      where the plan stands
     * @param worktrees the worktrees of the project
     * @return the canonical path of the tree to read; empty for a plan that reads no planning tree
     */
    public static Outcome<Optional<String>> ready(JournalScope plan, String mainSha, Need need,
            PlanWorktrees worktrees) {
        Objects.requireNonNull(worktrees, "worktrees");
        var planId = Objects.requireNonNull(plan.scopeId(), "scopeId");
        var name = PlanningWorktreePlan.name(planId);
        if (isWorktreeOfAPlan(plan, name)) {
            return need == Need.PLANNING ? new Outcome.Failed<>(WORKTREE_OF_A_PLAN)
                    : new Outcome.Done<>(Optional.empty());
        }
        return switch (worktrees.detached(name)) {
            case Outcome.Failed<?>(var reason) -> new Outcome.Failed<>(reason);
            case Outcome.Done<Optional<DetachedWorktree>>(var found) -> {
                var observed = found.map(tree -> new Observed(tree.commit(), tree.clean())).orElse(null);
                var decision = PlanningWorktreePlan.decide(planId, mainSha, need, observed);
                yield switch (decision.action()) {
                    case NONE -> new Outcome.Done<>(Optional.empty());
                    case REUSE -> new Outcome.Done<>(found.map(DetachedWorktree::path));
                    case CREATE -> created(worktrees, name, mainSha);
                    case REMOVE -> worktrees.discardDetached(name) instanceof Outcome.Failed<?>(var reason)
                            ? new Outcome.Failed<>(reason) : new Outcome.Done<>(Optional.empty());
                    case REPLACE -> worktrees.discardDetached(name) instanceof Outcome.Failed<?>(var reason)
                            ? new Outcome.Failed<>(reason) : created(worktrees, name, mainSha);
                };
            }
        };
    }

    /**
     * The id of a plan may begin with {@value PlanningWorktreePlan#PREFIX}, and its worktree then has the name of
     * another plan's planning tree. In the middle of a rebase it has no branch either, so only its record tells the two
     * apart.
     *
     * @param plan the scope of the plan whose planning tree is asked for
     * @param name the directory name of that planning tree
     * @return whether the plan of that whole name recorded the directory as its worktree; also when its record cannot
     *         be read
     */
    public static boolean isWorktreeOfAPlan(JournalScope plan, String name) {
        if (!PlanningWorktreePlan.isPlanId(name)) {
            return false;
        }
        try {
            return new WorkflowStatusStore(plan.ofPlan(name)).read()
                    .flatMap(status -> Optional.ofNullable(status.worktreePath()))
                    .filter(path -> Path.of(path).endsWith(Path.of(BaselineWorktreePlan.ROOT, name))).isPresent();
        } catch (StoreRefusal | UncheckedIOException | InvalidPathException e) {
            LOGGER.debug(e, "The plan %s cannot be read, so %s may be its worktree", name, name);
            return true;
        }
    }

    private static Outcome<Optional<String>> created(PlanWorktrees worktrees, String name, String mainSha) {
        return switch (worktrees.detachedAt(name, mainSha)) {
            case Outcome.Failed<?>(var reason) -> new Outcome.Failed<>(reason);
            case Outcome.Done<String>(var path) -> new Outcome.Done<>(Optional.of(path));
        };
    }
}
