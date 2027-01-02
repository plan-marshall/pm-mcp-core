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
import de.planmarshall.core.build.PlanningWorktreePlan;
import de.planmarshall.core.build.PlanningWorktrees;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.PlanWorktree;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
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
 * <li>No worktree and no branch, and nothing recorded: the branch is created with its worktree
 * ({@link Action#CREATED}). It starts at the commit the plan was made on, its {@code main_sha}, however far the base has
 * moved since; the branch of a {@code land} plan starts at its captured snapshot.</li>
 * </ul>
 * With its worktree the plan no longer reads its planning tree, which the run lets go. A tree that cannot be removed
 * fails nothing: it is logged and left to the periodic sweep.
 * <p>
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

    /** The reason of a plan without {@code main_sha}: its branch has no commit to start at. */
    public static final String BASE_NOT_STAMPED = "base_not_stamped";

    /** The reason of a plan whose preserved ref is gone: at any other commit its branch would lack the change. */
    public static final String PRESERVED_REF_MISSING = "preserved_ref_missing";

    /** Where the branch of a plan starts. */
    public sealed interface Start permits AtBase, AtSnapshot, AtPreservedRef {
    }

    /**
     * The branch starts at the {@code main_sha} of the plan. This is every plan whose change does not exist yet: all but
     * one of the lane {@code land} ({@link AtSnapshot}) and the follow-up plan of a split ({@link AtPreservedRef}). A plan
     * of the lane {@code adopt} creates no branch: {@code finalize.adopt-pr} makes its worktree on the head branch of
     * the pull request, and this state is not entered.
     *
     * @since 0.1
     */
    public record AtBase() implements Start {
    }

    /**
     * The branch of a {@code land} plan starts at the captured snapshot. A plan whose snapshot is missing has no start:
     * at its {@code main_sha} the branch would silently lack the change.
     *
     * @param commit the snapshot
     * @since 0.1
     */
    public record AtSnapshot(String commit) implements Start {

        /** @throws NullPointerException if the commit is {@code null} */
        public AtSnapshot {
            Objects.requireNonNull(commit, "commit");
        }
    }

    /**
     * The branch of the follow-up plan of a split starts at the commit its preserved ref names, which holds the moved
     * deliverables. At the {@code main_sha} of the plan those commits would be missing, so a ref that is gone is a failure
     * ({@value #PRESERVED_REF_MISSING}). The plan was made on its base like every other one, so its planning tree goes.
     * <p>
     * The branch is created where the ref stands and not rebased here. The rebase onto the base that the queue row
     * promises is a job of git in the new worktree, which the caller runs after this step and before the first task.
     *
     * @param ref the full name of the ref, {@code refs/pm-mcp/splits/<plan_id>/<n>}
     * @since 0.1
     */
    public record AtPreservedRef(String ref) implements Start {

        /** @throws NullPointerException if the ref is {@code null} */
        public AtPreservedRef {
            Objects.requireNonNull(ref, "ref");
        }
    }

    /**
     * What the state is entered with.
     *
     * @param planId the plan id
     * @param branch the plan's feature branch
     * @param start  where the branch starts when it does not exist
     * @since 0.1
     */
    public record Input(String planId, String branch, Start start) {

        /** @throws NullPointerException if a component is {@code null} */
        public Input {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(branch, "branch");
            Objects.requireNonNull(start, "start");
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
     * @param reason {@value #BRANCH_MISMATCH}, {@value #BRANCH_MISSING}, {@value #BASE_NOT_STAMPED},
     *               {@value #PRESERVED_REF_MISSING} or the failure of the port
     * @since 0.1
     */
    public record Failed(String reason) implements Outcome {
    }

    /**
     * @param scope       the plan scope
     * @param transaction the scope transaction the record is written in; the caller commits it
     * @param input       the plan, its branch and where that starts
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
        var status = store.read(transaction)
                .orElseThrow(() -> new IllegalStateException("The plan has no status: " + input.planId()));
        var outcome = reconciled(store, transaction, input, worktrees, status);
        if (outcome instanceof Ready && !(input.start() instanceof AtSnapshot)) {
            letPlanningTreeGo(scope, input.planId(), worktrees);
        }
        return outcome;
    }

    private static void letPlanningTreeGo(JournalScope scope, String planId, PlanWorktrees worktrees) {
        var name = PlanningWorktreePlan.name(planId);
        if (PlanningWorktrees.isWorktreeOfAPlan(scope, name)) {
            return;
        }
        if (worktrees.discardDetached(name) instanceof PlanWorktrees.Outcome.Failed<?>(var reason)) {
            LOGGER.warn(WorkflowLogMessages.WARN.PLANNING_TREE_KEPT, name, planId, reason);
        }
    }

    private static Outcome reconciled(WorkflowStatusStore store, ScopeTransaction transaction, Input input,
            PlanWorktrees worktrees, WorkflowStatus status) {
        var recorded = status.worktreePath();
        return switch (worktrees.find(input.planId())) {
            case PlanWorktrees.Outcome.Failed<?>(var reason) -> new Failed(reason);
            case PlanWorktrees.Outcome.Done<Optional<PlanWorktree>>(var found) -> {
                if (found.isEmpty()) {
                    yield made(store, transaction, input, worktrees, status);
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
            PlanWorktrees worktrees, WorkflowStatus status) {
        var recorded = status.worktreePath();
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
                yield switch (input.start()) {
                    case AtBase _ -> branched(store, transaction, input, worktrees, status.mainSha().orElse(null),
                            BASE_NOT_STAMPED);
                    case AtSnapshot(var commit) ->
                        branched(store, transaction, input, worktrees, commit, BASE_NOT_STAMPED);
                    case AtPreservedRef(var ref) -> switch (worktrees.commitOf(ref)) {
                        case PlanWorktrees.Outcome.Failed<?>(var reason) -> new Failed(reason);
                        case PlanWorktrees.Outcome.Done<Optional<String>>(var commit) ->
                            branched(store, transaction, input, worktrees, commit.orElse(null), PRESERVED_REF_MISSING);
                    };
                };
            }
        };
    }

    private static Outcome branched(WorkflowStatusStore store, ScopeTransaction transaction, Input input,
            PlanWorktrees worktrees, @Nullable String start, String missing) {
        return start == null ? new Failed(missing) : created(store, transaction,
                worktrees.create(input.planId(), input.branch(), start), Action.CREATED);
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
