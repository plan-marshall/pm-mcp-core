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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The commit decision at the end of a task chain: {@code execute.chain-tail-commit} with the message mode
 * {@code auto_deliverable} and {@code execute.remediation-commit} with {@code interactive}, whose message is handed in
 * from the {@code commit-message} task.
 * <p>
 * The decision is pure. It calls no commit and no push: the result of the call of {@code git.commit_and_push} is
 * handed in as a value ({@link CommitCall}), and the decision says how the state ends and which rows of the change
 * ledger the commit owes. A commit owes two rows, one {@code kind=change} with the changed paths and one
 * {@code kind=commit}, both with the commit and the deliverable; a chain that changed nothing owes none and leaves the
 * tree as it found it ({@code clean}). A push that was refused and a head that moved arrive as the server step-out of
 * the call: its cause and reason are returned with the exit {@code stepped_out}, never thrown. {@link #writeRows} writes
 * the rows of a decision in the caller's transaction.
 * <p>
 * {@link Input} is a builder record, so a later member of a commit, as the origin of a remediation fix, is an
 * addition to it and to the rows built here.
 *
 * @since 0.1
 */
@UtilityClass
public class ChainTailCommit {

    /** The link argument that names the message mode of the call. */
    public static final String ARGUMENT_MESSAGE_MODE = "message_mode";

    /** The link argument that names the push mode of the call. */
    public static final String ARGUMENT_PUSH_MODE = "push_mode";

    /** The link argument that carries the handed-in message of an interactive commit. */
    public static final String ARGUMENT_MESSAGE = "message";

    /** The push mode of both call sites: the commit is not pushed by the call. */
    public static final String PUSH_MODE_NEVER = "never";

    /** The message mode of the call. */
    public enum MessageMode {
        /** The deterministic message of a deliverable, resolved by the call. */
        AUTO_DELIVERABLE("auto_deliverable"),
        /** The message handed in from the {@code commit-message} task. */
        INTERACTIVE("interactive");

        private final String wireName;

        MessageMode(String wireName) {
            this.wireName = wireName;
        }

        /** @return the mode as the link argument spells it */
        public String wireName() {
            return wireName;
        }
    }

    /** How the state ends. */
    public enum Exit {
        /** The call ended {@code done}: the route continues to the deliverable build. */
        DONE("done"),
        /** A server step-out of the call: the commit is deferred to the outer chain. */
        STEPPED_OUT("stepped_out");

        private final String wireName;

        Exit(String wireName) {
            this.wireName = wireName;
        }

        /** @return the exit as the state catalogue spells it */
        public String wireName() {
            return wireName;
        }
    }

    /** The handed-in end of the call of {@code git.commit_and_push}. */
    public sealed interface CommitCall permits CommitCall.Done, CommitCall.SteppedOut {

        /**
         * The result record of the outcome {@code done}.
         *
         * @param commit the commit the call made; {@code null} when it made none
         * @param pushed whether the remote branch holds {@code HEAD} after the call
         * @param clean  whether the call found nothing to commit
         * @param landed whether the remote branch is gone because its pull request merged
         */
        @Builder
        record Done(@Nullable String commit, boolean pushed, boolean clean, boolean landed) implements CommitCall {
        }

        /**
         * The control outcome {@code stepped_out} of the call.
         *
         * @param cause  the cause of the step-out, for example {@code push_failed}
         * @param reason its reason
         */
        record SteppedOut(String cause, String reason) implements CommitCall {

            /** @throws NullPointerException if a component is {@code null} */
            public SteppedOut {
                Objects.requireNonNull(cause, "cause");
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    /**
     * What the decision reads.
     *
     * @param deliverableId      the deliverable whose chain ended
     * @param mode               the message mode of the call
     * @param message            the handed-in message; set exactly for {@link MessageMode#INTERACTIVE}
     * @param call               the end of the call of {@code git.commit_and_push}
     * @param changedPaths       the paths the commit changed, read from git by the caller; empty without a commit
     * @param worktreeSha        the hash of the tree the commit was made on, taken before the call, or
     *                           {@code unavailable}; a commit moves {@code HEAD}, so a hash taken after it names
     *                           another tree
     * @param worktreeShaFailure why the hash is unavailable; {@code null} when it was measured
     * @param at                 the instant of the transition
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(String deliverableId, MessageMode mode, @Nullable String message, CommitCall call,
    List<String> changedPaths, String worktreeSha, @Nullable WorktreeShaFailure worktreeShaFailure, Instant at) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the message does not follow the mode
         */
        public Input {
            Objects.requireNonNull(deliverableId, "deliverableId");
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(call, "call");
            changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(at, "at");
            requireMessage(mode, message);
        }
    }

    /**
     * The decision: the result {@code {commit?, pushed, clean, landed}} of the state with its exit and the ledger
     * rows the commit owes.
     *
     * @param exit   how the state ends
     * @param commit the commit; {@code null} when none was made
     * @param pushed whether the remote branch holds {@code HEAD}
     * @param clean  whether nothing was committed
     * @param landed whether the remote branch is gone because its pull request merged
     * @param cause  the cause of a step-out; {@code null} for {@link Exit#DONE}
     * @param reason the reason of a step-out; {@code null} for {@link Exit#DONE}
     * @param rows   the rows of the change ledger the commit owes, in the order they are written; empty without a
     *               commit
     * @since 0.1
     */
    @Builder
    public record Decision(Exit exit, @Nullable String commit, boolean pushed, boolean clean, boolean landed,
    @Nullable String cause, @Nullable String reason, List<ChangeLedgerRecord> rows) {

        /** @throws NullPointerException if the exit or the rows are {@code null} */
        public Decision {
            Objects.requireNonNull(exit, "exit");
            rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
        }
    }

    /**
     * The link arguments of the call of {@code git.commit_and_push} of a mode.
     *
     * @param mode    the message mode
     * @param message the handed-in message; set exactly for {@link MessageMode#INTERACTIVE}
     * @return the arguments, in the order the call names them
     * @throws NullPointerException     if the mode is {@code null}
     * @throws IllegalArgumentException if the message does not follow the mode
     */
    public static Map<String, String> callArguments(MessageMode mode, @Nullable String message) {
        Objects.requireNonNull(mode, "mode");
        requireMessage(mode, message);
        var arguments = new LinkedHashMap<String, String>();
        arguments.put(ARGUMENT_MESSAGE_MODE, mode.wireName());
        arguments.put(ARGUMENT_PUSH_MODE, PUSH_MODE_NEVER);
        if (message != null) {
            arguments.put(ARGUMENT_MESSAGE, message);
        }
        return Collections.unmodifiableMap(arguments);
    }

    /**
     * @param input the end of the call and what the commit changed
     * @return the decision
     * @throws NullPointerException if the input is {@code null}
     */
    public static Decision decide(Input input) {
        Objects.requireNonNull(input, "input");
        return switch (input.call()) {
            case CommitCall.SteppedOut(var cause, var reason) -> Decision.builder().exit(Exit.STEPPED_OUT)
                    .cause(cause).reason(reason).rows(List.of()).build();
            case CommitCall.Done(var commit, var pushed, var clean, var landed) -> Decision.builder().exit(Exit.DONE)
                    .commit(commit).pushed(pushed).clean(clean).landed(landed)
                    .rows(commit == null ? List.of() : rows(input, commit)).build();
        };
    }

    /**
     * Writes the rows a decision owes, in their order.
     *
     * @param ledger      the change ledger of the plan
     * @param transaction the scope transaction of the transition
     * @param decision    the decision
     * @throws NullPointerException if an argument is {@code null}
     */
    public static void writeRows(ChangeLedger ledger, ScopeTransaction transaction, Decision decision) {
        Objects.requireNonNull(ledger, "ledger");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(decision, "decision");
        if (!decision.rows().isEmpty()) {
            ledger.appendAll(transaction, decision.rows());
        }
    }

    private static List<ChangeLedgerRecord> rows(Input input, String commit) {
        var row = ChangeLedgerRecord.builder().worktreeSha(input.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .worktreeShaFailure(input.worktreeShaFailure()).commitSha(commit)
                .deliverableId(input.deliverableId()).recordedAt(input.at());
        var change = row.kind(Kind.CHANGE).changedPaths(input.changedPaths()).changeOrigin(ChangeOrigin.PLAN_CHANGE)
                .build();
        var committed = row.kind(Kind.COMMIT).build();
        return List.of(change, committed);
    }

    private static void requireMessage(MessageMode mode, @Nullable String message) {
        if (mode == MessageMode.INTERACTIVE && (message == null || message.isBlank())) {
            throw new IllegalArgumentException("An interactive commit carries its handed-in message");
        }
        if (mode == MessageMode.AUTO_DELIVERABLE && message != null) {
            throw new IllegalArgumentException("The mode auto_deliverable resolves its own message");
        }
    }
}
