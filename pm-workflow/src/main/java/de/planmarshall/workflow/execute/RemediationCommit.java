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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.LoopBackBudget;
import de.planmarshall.workflow.envelope.UnplannedChanges;
import de.planmarshall.workflow.execute.ChainTailCommit.CommitCall;
import de.planmarshall.workflow.execute.ChainTailCommit.Decision;
import de.planmarshall.workflow.execute.ChainTailCommit.EarlierCommit;
import de.planmarshall.workflow.execute.ChainTailCommit.Exit;
import de.planmarshall.workflow.execute.ChainTailCommit.FixRound;
import de.planmarshall.workflow.execute.ChainTailCommit.MessageMode;

/**
 * The state {@code execute.remediation-commit}: the commit of a remediation's fix, entered at the end of the
 * remediation's task chain, and of the changes a dirty tree holds at {@code execute.exit-barrier}. Both entries take
 * the decision of {@link ChainTailCommit} in the mode {@code interactive}, without a push, with a message handed in
 * from the {@code commit-message} task.
 * <p>
 * The entry is read from the persisted {@code remediation_cause}, which {@link ExitBarrier#settle} set to
 * {@code exit_barrier} for a dirty tree. Only a commit of the cause {@code deliverable} names its deliverable: a fix of
 * the sweep, one of finalize and the changes of a dirty tree belong to none, and a row that named one would add foreign
 * paths to that deliverable's build. The paths of a fix that the plan did not declare are recorded as unplanned changes
 * with the class and round of the fix. The cause stays set; {@link RouteCommitCause} reads and clears it. A tree that
 * holds only leftovers the artifact review kept is committed by nobody and ends the phase at its exit
 * {@code hand_back} ({@link #settleLeftovers}).
 * <p>
 * An attempt that committed and stopped before its transition is resumed from the tree it finds. A tree with a real
 * change makes the call again and a clean one has nothing to call for; both end with {@link #settle}. A tree with a
 * kept leftover alone ends with {@link #settleLeftovers}. Each of the two takes the commit of the earlier attempt and
 * writes what the ledger lacks of it.
 *
 * @since 0.1
 */
@UtilityClass
public class RemediationCommit {

    /** The id of the state. */
    public static final String STATE_ID = "execute.remediation-commit";

    /** The cause of the step-out of a tree that holds only leftovers the artifact review kept. */
    public static final String CAUSE_LEFTOVERS_KEPT = "leftovers_kept";

    private static final String MESSAGE_ARGUMENT = "message";

    private static final Supplier<IllegalStateException> NO_STATUS = () -> new IllegalStateException(
            "The state %s has no status to read".formatted(STATE_ID));

    /**
     * What the call commits.
     *
     * @param arguments the link arguments of {@code git.commit_and_push}
     * @param paths     the real changes in the order handed in, never empty; the caller binds them as the input
     *                  {@code files}, because the call without that input commits the whole staging set, the leftovers
     *                  included
     * @since 0.1
     */
    public record Call(Map<String, String> arguments, List<String> paths) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if there is no path
         */
        public Call {
            arguments = Map.copyOf(Objects.requireNonNull(arguments, "arguments"));
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
            if (paths.isEmpty()) {
                throw new IllegalArgumentException("A commit names the paths it commits");
            }
        }
    }

    /**
     * The end of the call.
     *
     * @param deliverableId      the deliverable the remediation belongs to; read for the cause {@code deliverable}
     *                           alone, where it is required
     * @param message            the handed-in message, stored before the commit so that a repeated state hands in the
     *                           same one
     * @param call               the end of the call of {@code git.commit_and_push}
     * @param changedPaths       the paths the commit changed, read from git by the caller; empty without a commit
     * @param earlier            the commit of an attempt that stopped before its transition; {@code null} for none
     * @param fix                the class and round of the fix; {@code null} for a dirty tree, which is no fix
     * @param worktreeSha        the hash of the tree the commit was made on, taken before the call, or
     *                           {@code unavailable}
     * @param worktreeShaFailure why the hash is unavailable; {@code null} when it was measured
     * @param at                 the instant of the transition
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(@Nullable String deliverableId, String message, CommitCall call, List<String> changedPaths,
    @Nullable EarlierCommit earlier, @Nullable FixRound fix, String worktreeSha,
    @Nullable WorktreeShaFailure worktreeShaFailure, Instant at) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Input {
            Objects.requireNonNull(message, MESSAGE_ARGUMENT);
            Objects.requireNonNull(call, "call");
            changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * A tree that holds only leftovers the artifact review kept, and what an attempt of the state that stopped before
     * its transition left to record.
     *
     * @param changes            the changed paths of the tree, as {@link #call} was given them
     * @param kept               the leftovers the artifact review kept, never empty
     * @param deliverableId      the deliverable the remediation belongs to; read for the cause {@code deliverable}
     *                           alone, where it is required
     * @param message            the handed-in message, as {@link #call} was given it
     * @param earlier            the commit of an attempt that stopped before its transition; {@code null} for none
     * @param fix                the class and round of the fix; {@code null} for a dirty tree, which is no fix
     * @param worktreeSha        the hash of the tree, or {@code unavailable}
     * @param worktreeShaFailure why the hash is unavailable; {@code null} when it was measured
     * @param at                 the instant of the transition
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record KeptLeftovers(List<String> changes, List<String> kept, @Nullable String deliverableId,
    String message, @Nullable EarlierCommit earlier, @Nullable FixRound fix, String worktreeSha,
    @Nullable WorktreeShaFailure worktreeShaFailure, Instant at) {

        /** @throws NullPointerException if a required component is {@code null} */
        public KeptLeftovers {
            changes = List.copyOf(Objects.requireNonNull(changes, "changes"));
            kept = List.copyOf(Objects.requireNonNull(kept, "kept"));
            Objects.requireNonNull(message, MESSAGE_ARGUMENT);
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * How the state ends.
     *
     * @param decision  the commit decision, its rows staged
     * @param target    {@value RouteCommitCause#STATE_ID} for {@code done}, else the phase's exit
     *                  {@value RemediateBuildExit#HAND_BACK}
     * @param leftovers the leftovers the artifact review kept, when the tree held them alone and the state ended
     *                  without a call; empty for every other end
     * @since 0.1
     */
    public record Settled(Decision decision, String target, List<String> leftovers) {

        /** @throws NullPointerException if a component is {@code null} */
        public Settled {
            Objects.requireNonNull(decision, "decision");
            Objects.requireNonNull(target, "target");
            leftovers = List.copyOf(Objects.requireNonNull(leftovers, "leftovers"));
        }

        /**
         * The end of a call.
         *
         * @param decision the commit decision
         * @param target   where the plan continues
         */
        public Settled(Decision decision, String target) {
            this(decision, target, List.of());
        }
    }

    /**
     * What the state hands to {@code git.commit_and_push}: the interactive mode without a push, and the changes
     * without the leftovers the artifact review named.
     *
     * @param message   the handed-in message
     * @param changes   the changed paths of the tree
     * @param leftovers the paths of them the artifact review found to be build leftovers; empty without a review
     * @return the call; empty when no path is left to commit. Where the tree still holds leftovers the review kept,
     *         the caller ends the state with {@link #settleLeftovers}. Where the review deleted every leftover the
     *         tree is clean: the caller ends the state with {@link #settle} and the clean end of a call
     *         ({@code CommitCall.Done} with {@code clean}), which goes on to {@link RouteCommitCause}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the message is blank
     */
    public static Optional<Call> call(String message, List<String> changes, List<String> leftovers) {
        Objects.requireNonNull(message, MESSAGE_ARGUMENT);
        Objects.requireNonNull(changes, "changes");
        Objects.requireNonNull(leftovers, "leftovers");
        var arguments = ChainTailCommit.callArguments(MessageMode.INTERACTIVE, message);
        var paths = changes.stream().filter(path -> !leftovers.contains(path)).toList();
        return paths.isEmpty() ? Optional.empty() : Optional.of(new Call(arguments, paths));
    }

    /**
     * Writes the commit of a fix into the record of its round. Of a recovered and a new commit of one round the new one
     * is the round's, as in the change ledger, whose latest row counts.
     */
    private static WorkflowStatus withFixCommit(WorkflowStatus status, @Nullable FixRound fix, Decision decision) {
        var commits = decision.rows().stream().filter(row -> row.kind() == ChangeLedgerRecord.Kind.COMMIT)
                .map(ChangeLedgerRecord::commitSha).filter(Objects::nonNull).toList();
        return fix == null || commits.isEmpty() ? status
                : LoopBackBudget.attachFixCommit(status, fix.remediation(), commits.getLast());
    }

    /**
     * Decides how the state ends and stages the rows of the commit, with the unplanned changes of a fix and the commit
     * in the record of its round, in the transaction of its transition.
     *
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param input       the end of the call
     * @return the decision and where the plan continues
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if a commit for a deliverable names none, a dirty tree carries a fix round, or
     *                                  the message is blank
     * @throws IllegalStateException    if the plan has no status, or its remediation cause is absent or none of this
     *                                  state, so nothing says whether the commit belongs to the deliverable; also if
     *                                  the record of the fix's round names another commit already
     */
    public static Settled settle(JournalScope scope, ScopeTransaction transaction, Input input) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        var decision = decideAndStage(scope, transaction, input);
        return new Settled(decision,
                decision.exit() == Exit.DONE ? RouteCommitCause.STATE_ID : RemediateBuildExit.HAND_BACK);
    }

    /**
     * Decides the end of the state and stages what the decision owes: the rows of the ledger, the unplanned changes of
     * a fix and the commit in the record of its round.
     */
    private static Decision decideAndStage(JournalScope scope, ScopeTransaction transaction, Input input) {
        var statuses = new WorkflowStatusStore(scope);
        var status = statuses.read(transaction).orElseThrow(NO_STATUS);
        var cause = enteredCause(status);
        if (cause == RemediationCause.DELIVERABLE && input.deliverableId() == null) {
            throw new IllegalArgumentException("The commit of a deliverable's remediation names the deliverable");
        }
        if (cause == RemediationCause.EXIT_BARRIER && input.fix() != null) {
            throw new IllegalArgumentException("The commit of a dirty tree is no fix of a remediation round");
        }
        var ledger = new ChangeLedger(scope);
        var decision = ChainTailCommit.decide(ChainTailCommit.Input.builder()
                .deliverableId(cause == RemediationCause.DELIVERABLE ? input.deliverableId() : null)
                .mode(MessageMode.INTERACTIVE).message(input.message()).call(input.call())
                .changedPaths(input.changedPaths()).earlier(input.earlier()).fix(input.fix())
                .ledger(GateRows.readable(ledger)).worktreeSha(input.worktreeSha())
                .worktreeShaFailure(input.worktreeShaFailure()).at(input.at()).build());
        ChainTailCommit.writeRows(ledger, transaction, decision);
        UnplannedChanges.stageFixes(transaction, new ReferencesStore(scope), decision.rows(), Phase.PHASE_5_EXECUTE,
                input.at());
        var attached = withFixCommit(status, input.fix(), decision);
        if (attached != status) {
            statuses.update(transaction, _ -> attached);
        }
        return decision;
    }

    /**
     * Ends the state for a tree that holds leftovers alone, which {@link #call} answers with no call: the leftovers the
     * artifact review kept. Nothing is committed, and the phase ends at its exit
     * {@value RemediateBuildExit#HAND_BACK} with the paths named. The commit of an attempt that stopped before its
     * transition is recorded as {@link #settle} records it: where the ledger lacks its rows they are written with the
     * hand-back, with the unplanned changes and the commit in the record of its round; where it has them, and without
     * such a commit, no row is written. The state never continues to
     * {@link RouteCommitCause} for such a tree: the sweep after it would find the same tree at the exit barrier,
     * which would enter this state again, without an end. A leftover the review deleted is no case of this, because
     * the tree is clean then. Nothing here removes a kept leftover; the operator does, after the hand-back. The
     * cause stays set.
     *
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param tree        the tree, and the commit an earlier attempt left to record
     * @return the step-out with the cause {@value #CAUSE_LEFTOVERS_KEPT}, the kept paths and the phase's exit
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if no path is named, the tree is clean, or it holds a change that is no kept
     *                                  leftover: that change is committed, never handed back; also as for
     *                                  {@link #settle}, if a remediation of a deliverable names none, a dirty tree
     *                                  carries a fix round, or the message is blank
     * @throws IllegalStateException    if the plan has no status, or its remediation cause is absent or none of this
     *                                  state; also if the record of the fix's round names another commit already
     */
    public static Settled settleLeftovers(JournalScope scope, ScopeTransaction transaction, KeptLeftovers tree) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(tree, "tree");
        var changes = tree.changes();
        var paths = tree.kept();
        if (paths.isEmpty()) {
            throw new IllegalArgumentException("A tree of kept leftovers names its paths");
        }
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("A clean tree holds no kept leftover and ends with the clean commit");
        }
        var others = changes.stream().filter(path -> !paths.contains(path)).toList();
        if (!others.isEmpty()) {
            throw new IllegalArgumentException("A tree with changes that are no kept leftovers is committed: " + others);
        }
        var reason = "The tree holds only leftovers the artifact review kept: " + String.join(", ", paths);
        var decision = decideAndStage(scope, transaction, Input.builder().deliverableId(tree.deliverableId())
                .message(tree.message()).call(new CommitCall.SteppedOut(CAUSE_LEFTOVERS_KEPT, reason))
                .changedPaths(List.of()).earlier(tree.earlier()).fix(tree.fix()).worktreeSha(tree.worktreeSha())
                .worktreeShaFailure(tree.worktreeShaFailure()).at(tree.at()).build());
        return new Settled(decision.toBuilder().clean(tree.earlier() == null).build(),
                RemediateBuildExit.HAND_BACK, paths);
    }

    /** The cause of the plan's entry into the state, refused when it is absent or none of this state. */
    private static RemediationCause enteredCause(WorkflowStatus status) {
        var cause = status.remediationCause();
        if (cause == null || cause == RemediationCause.LAND_EXIT) {
            throw new IllegalStateException("The state %s is entered with a cause of its row, not with %s"
                    .formatted(STATE_ID, cause));
        }
        return cause;
    }
}
