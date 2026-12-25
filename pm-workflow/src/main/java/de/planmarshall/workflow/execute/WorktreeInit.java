/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.Objects;
import java.util.Optional;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.PlanWorktree;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * The worktree initialisation of {@code execute.worktree-init}: the plan's feature branch and its worktree at
 * {@code .marshall/local/worktrees/<plan_id>/} exist and the status member {@code worktree_path} names the worktree
 * when the state ends.
 * <p>
 * The run reconciles what git holds with what the status records, so the two never disagree after a stop at either
 * point. It reads the worktree first and acts on what it finds:
 * <ul>
 * <li>A worktree of the plan's branch that the status records is kept and nothing is written ({@link Action#KEPT}):
 * the re-entry after a {@code loop_back_outline} and the retry after a stop behind the record.</li>
 * <li>A worktree of the plan's branch that the status does not record, or records at another path, is adopted and
 * recorded ({@link Action#ADOPTED}): the retry after a stop between the creation and the record.</li>
 * <li>No worktree and the plan's branch exists: the worktree is created again on that branch
 * ({@link Action#RECREATED}), never on a second one.</li>
 * <li>No worktree and no branch, and nothing recorded: the branch is created off the base with its worktree
 * ({@link Action#CREATED}).</li>
 * </ul>
 * The record is written in the caller's scope transaction, which the caller commits under the plan lock; a git
 * operation that succeeded before a transaction that never commits is what the next run adopts. A worktree of
 * another branch, a recorded worktree whose branch is gone and a failure of the port are returned as
 * {@link Failed}, and then nothing is recorded.
 *
 * @since 0.1
 */
@UtilityClass
public class WorktreeInit {

    private static final CuiLogger LOGGER = new CuiLogger(WorktreeInit.class);

    /** The reason of a worktree at the plan's directory that has another branch checked out. */
    public static final String BRANCH_MISMATCH = "worktree_branch_mismatch";

    /** The reason of a recorded worktree that is gone together with the plan's branch. */
    public static final String BRANCH_MISSING = "plan_branch_missing";

    /**
     * What the state is entered with.
     *
     * @param planId the plan id
     * @param branch the plan's feature branch
     * @param base   the revision a new branch starts at
     * @since 0.1
     */
    public record Input(String planId, String branch, String base) {

        /** @throws NullPointerException if a component is {@code null} */
        public Input {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(branch, "branch");
            Objects.requireNonNull(base, "base");
        }
    }

    /** What the run did to make the worktree and its record agree. */
    public enum Action {
        /** The branch and the worktree were created and recorded. */
        CREATED,
        /** An existing worktree of the plan's branch was recorded. */
        ADOPTED,
        /** The worktree was created again on the plan's existing branch and recorded. */
        RECREATED,
        /** The recorded worktree exists; nothing was written. */
        KEPT
    }

    /** The end of the state. */
    public sealed interface Outcome permits Ready, Failed {
    }

    /**
     * The worktree exists and the status names it.
     *
     * @param worktreePath the recorded path of the worktree root
     * @param action       what the run did
     * @since 0.1
     */
    public record Ready(String worktreePath, Action action) implements Outcome {
    }

    /**
     * The worktree could not be made to agree with its record; the status is as it was.
     *
     * @param reason {@value #BRANCH_MISMATCH}, {@value #BRANCH_MISSING} or the failure of the port
     * @since 0.1
     */
    public record Failed(String reason) implements Outcome {
    }

    /**
     * @param scope       the plan scope
     * @param transaction the scope transaction the record is written in; the caller commits it
     * @param input       the plan, its branch and its base
     * @param worktrees   the worktree port
     * @return the end of the state
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if the plan has no status
     */
    public static Outcome run(JournalScope scope, ScopeTransaction transaction, Input input,
            PlanWorktrees worktrees) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(worktrees, "worktrees");
        var store = new WorkflowStatusStore(scope);
        var recorded = store.read(transaction)
                .orElseThrow(() -> new IllegalStateException("The plan has no status: " + input.planId()))
                .worktreePath();
        return switch (worktrees.find(input.planId())) {
            case PlanWorktrees.Outcome.Failed<?>(var reason) -> new Failed(reason);
            case PlanWorktrees.Outcome.Done<Optional<PlanWorktree>>(var found) -> {
                if (found.isEmpty()) {
                    yield made(store, transaction, input, worktrees, recorded);
                }
                var worktree = found.get();
                if (!worktree.branch().equals(input.branch())) {
                    yield new Failed(BRANCH_MISMATCH);
                }
                if (worktree.path().equals(recorded)) {
                    yield new Ready(worktree.path(), Action.KEPT);
                }
                yield recorded(store, transaction, worktree, Action.ADOPTED);
            }
        };
    }

    private static Outcome made(WorkflowStatusStore store, ScopeTransaction transaction, Input input,
            PlanWorktrees worktrees, @Nullable String recorded) {
        return switch (worktrees.branchExists(input.branch())) {
            case PlanWorktrees.Outcome.Failed<?>(var reason) -> new Failed(reason);
            case PlanWorktrees.Outcome.Done<Boolean>(var exists) -> {
                if (Boolean.TRUE.equals(exists)) {
                    var restored = created(store, transaction, worktrees.restore(input.planId(), input.branch()),
                            Action.RECREATED);
                    if (recorded != null && restored instanceof Ready) {
                        LOGGER.warn(WorkflowLogMessages.WARN.WORKTREE_RECREATED, input.planId(), recorded,
                                input.branch());
                    }
                    yield restored;
                }
                if (recorded != null) {
                    yield new Failed(BRANCH_MISSING);
                }
                yield created(store, transaction,
                        worktrees.create(input.planId(), input.branch(), input.base()), Action.CREATED);
            }
        };
    }

    private static Outcome created(WorkflowStatusStore store, ScopeTransaction transaction,
            PlanWorktrees.Outcome<PlanWorktree> made, Action action) {
        return switch (made) {
            case PlanWorktrees.Outcome.Failed<?>(var reason) -> new Failed(reason);
            case PlanWorktrees.Outcome.Done<PlanWorktree>(var worktree) ->
                recorded(store, transaction, worktree, action);
        };
    }

    private static Outcome recorded(WorkflowStatusStore store, ScopeTransaction transaction, PlanWorktree worktree,
            Action action) {
        store.update(transaction, status -> status.withWorktreePath(worktree.path()));
        return new Ready(worktree.path(), action);
    }
}
