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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * The commit decision at the end of a task chain: {@code execute.chain-tail-commit} with the message mode
 * {@code auto_deliverable} and {@code execute.remediation-commit} with {@code interactive}, whose message is handed in
 * from the {@code commit-message} task.
 * <p>
 * The decision is pure. It calls no commit and no push: the result of the call of {@code git.commit_and_push} is
 * handed in as a value ({@link CommitCall}), and the decision says how the state ends and which rows of the change
 * ledger the commit owes. A commit owes two rows, one {@code kind=change} with the changed paths and one
 * {@code kind=commit}, both with the commit and, when the commit is made for one, the deliverable. A chain tail always
 * names its deliverable; an interactive commit names one only when it fixes that deliverable, because a row that names
 * a deliverable adds its paths to that deliverable's build scope. The {@code commit} row of a remediation fix names the
 * class and round it was handed in with and carries the origin {@code remediation_fix}, also when it is the row of an
 * earlier attempt's commit; the {@code change} row stays a plan change, because it records a footprint and no fix. A
 * chain that changed nothing owes no row and leaves
 * the tree as it found it ({@code clean}). A push that was refused and a head that moved arrive as the server step-out
 * of the call: its cause and reason are returned with the exit {@code stepped_out}, never thrown.
 * <p>
 * The commit is made before the transition that records it. After a stop between the two the repeated call finds
 * nothing to commit, as a chain without a change does. The caller tells them apart by {@link EarlierCommit}, and the
 * decision then owes the rows of that commit, unless the ledger holds them already.
 * <p>
 * {@link #writeRows} writes the rows of a decision in the caller's transaction. It is the only writer of the rows of
 * these two states: the called sub-workflow writes none for them.
 *
 * @since 0.1
 */
@UtilityClass
public class ChainTailCommit {

    private static final CuiLogger LOGGER = new CuiLogger(ChainTailCommit.class);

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
     * The commit an earlier attempt of the same state made before it stopped: the commit {@code HEAD} names
     * before the call, when its message is the one this state's call gives. The caller of an interactive commit
     * therefore stores the message before the commit: a repeated state that asks for a new message recognises nothing.
     *
     * @param commit       the commit
     * @param changedPaths the paths it changed, read from git
     * @since 0.1
     */
    public record EarlierCommit(String commit, List<String> changedPaths) {

        /** @throws NullPointerException if a component is {@code null} */
        public EarlierCommit {
            Objects.requireNonNull(commit, "commit");
            changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
        }
    }

    /**
     * The fix round a remediation commit belongs to. The caller counts it: a policy class in its policy counter, a
     * self-review round and a loop-back iteration in the counter of its own. A {@code loop_back} that a policy charged
     * is a round of that policy's class; the class {@code loop-back} is for an iteration no policy charged, and no
     * round record takes its commit.
     *
     * @param remediationClass the remediation class, for example {@code build-failure}
     * @param round            the round of the fix, from 1
     * @since 0.1
     */
    public record FixRound(String remediationClass, int round) {

        /**
         * @throws NullPointerException     if the class is {@code null}
         * @throws IllegalArgumentException if the class is no remediation class or the round is below 1
         */
        public FixRound {
            Objects.requireNonNull(remediationClass, "remediationClass");
            if (RemediationClass.fromWireName(remediationClass).isEmpty()) {
                throw new IllegalArgumentException("No remediation class: " + remediationClass);
            }
            if (round < 1) {
                throw new IllegalArgumentException("A fix round counts from 1: " + round);
            }
        }

        /** @return the class and round as the {@code commit} row of the fix carries them */
        RemediationRound remediation() {
            return new RemediationRound(RemediationClass.fromWireName(remediationClass).orElseThrow(), round);
        }
    }

    /**
     * What the decision reads.
     *
     * @param deliverableId      the deliverable the commit is made for; required for
     *                           {@link MessageMode#AUTO_DELIVERABLE}, {@code null} for an interactive commit that
     *                           belongs to none
     * @param mode               the message mode of the call
     * @param message            the handed-in message; set exactly for {@link MessageMode#INTERACTIVE}
     * @param call               the end of the call of {@code git.commit_and_push}
     * @param changedPaths       the paths the commit changed, read from git by the caller; empty without a commit
     * @param earlier            the commit of an earlier attempt; its rows are owed also when the call made another
     *                           commit or stepped out, {@code null} when there is none
     * @param fix                the fix round of a remediation commit; {@code null} for a commit that is no fix, and
     *                           always for {@link MessageMode#AUTO_DELIVERABLE}
     * @param ledger             the rows of the change ledger, read under the lock of the transition
     * @param worktreeSha        the hash of the tree the commit was made on, taken before the call, or
     *                           {@code unavailable}; a commit moves {@code HEAD}, so a hash taken after it names
     *                           another tree. For an earlier commit that hash is lost with the attempt, and its rows
     *                           carry the hash of the tree the repeated call found
     * @param worktreeShaFailure why the hash is unavailable; {@code null} when it was measured
     * @param at                 the instant of the transition
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(@Nullable String deliverableId, MessageMode mode, @Nullable String message, CommitCall call,
    List<String> changedPaths, @Nullable EarlierCommit earlier, @Nullable FixRound fix,
    List<ChangeLedgerRecord> ledger, String worktreeSha, @Nullable WorktreeShaFailure worktreeShaFailure,
    Instant at) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the message does not follow the mode, or a chain tail names no
         *                                  deliverable or carries a fix round
         */
        public Input {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(call, "call");
            changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
            ledger = List.copyOf(Objects.requireNonNull(ledger, "ledger"));
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(at, "at");
            requireMessage(mode, message);
            if (mode == MessageMode.AUTO_DELIVERABLE && deliverableId == null) {
                throw new IllegalArgumentException("The commit of a chain tail names its deliverable");
            }
            if (mode == MessageMode.AUTO_DELIVERABLE && fix != null) {
                throw new IllegalArgumentException("The commit of a chain tail is no remediation fix");
            }
        }
    }

    /**
     * The decision: the result {@code {commit?, pushed, clean, landed}} of the state with its exit and the ledger
     * rows the commit owes.
     *
     * @param exit   how the state ends
     * @param commit the commit, also one an earlier attempt made; {@code null} when none was made and for a step-out
     * @param pushed whether the remote branch holds {@code HEAD}
     * @param clean  whether nothing was committed
     * @param landed whether the remote branch is gone because its pull request merged
     * @param cause  the cause of a step-out; {@code null} for {@link Exit#DONE}
     * @param reason the reason of a step-out; {@code null} for {@link Exit#DONE}
     * @param recovered the commit of an earlier attempt whose rows are among the owed ones; {@code null} for none
     * @param fix    the handed-in fix round of the commit, for a step-out the one of the recovered commit;
     *               {@code null} for a commit that is no fix and for a step-out without one
     * @param rows   the rows of the change ledger the commit owes, in the order they are written; empty without a
     *               commit, also an earlier one, and when the ledger holds them already
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Decision(Exit exit, @Nullable String commit, boolean pushed, boolean clean, boolean landed,
    @Nullable String cause, @Nullable String reason, @Nullable String recovered, @Nullable FixRound fix,
    List<ChangeLedgerRecord> rows) {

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
            case CommitCall.SteppedOut(var cause, var reason) -> {
                var unrecorded = unrecordedEarlier(input, null);
                yield Decision.builder().exit(Exit.STEPPED_OUT).cause(cause).reason(reason)
                        .recovered(unrecorded.map(EarlierCommit::commit).orElse(null))
                        .fix(unrecorded.isPresent() ? input.fix() : null)
                        .rows(unrecorded.map(earlier -> rows(input, earlier)).orElse(List.of())).build();
            }
            case CommitCall.Done done -> done(input, done);
        };
    }

    private static Decision done(Input input, CommitCall.Done done) {
        var made = done.commit();
        var earlier = input.earlier();
        if (made == null && earlier == null) {
            return Decision.builder().exit(Exit.DONE).pushed(done.pushed()).clean(done.clean()).landed(done.landed())
                    .rows(List.of()).build();
        }
        var unrecorded = unrecordedEarlier(input, made);
        var owed = new ArrayList<ChangeLedgerRecord>();
        unrecorded.ifPresent(commit -> owed.addAll(rows(input, commit)));
        if (made != null && !recorded(input, made)) {
            owed.addAll(rows(input, new EarlierCommit(made, input.changedPaths())));
        }
        return Decision.builder().exit(Exit.DONE).commit(made != null ? made : earlier.commit()).pushed(done.pushed())
                .clean(false).landed(done.landed())
                .recovered(unrecorded.map(EarlierCommit::commit).orElse(null)).fix(input.fix()).rows(owed).build();
    }

    /** The commit of an earlier attempt the ledger has no row of, whatever the repeated call ended with. */
    private static Optional<EarlierCommit> unrecordedEarlier(Input input, @Nullable String made) {
        return Optional.ofNullable(input.earlier()).filter(earlier -> !earlier.commit().equals(made))
                .filter(earlier -> !recorded(input, earlier.commit()));
    }

    private static boolean recorded(Input input, String commit) {
        return input.ledger().stream().anyMatch(row -> row.kind() == Kind.COMMIT && commit.equals(row.commitSha()));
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
            var recovered = decision.recovered();
            if (recovered != null) {
                LOGGER.warn(WorkflowLogMessages.WARN.COMMIT_ROWS_RECOVERED, recovered);
            }
            ledger.appendAll(transaction, decision.rows());
        }
    }

    private static List<ChangeLedgerRecord> rows(Input input, EarlierCommit commit) {
        var row = ChangeLedgerRecord.builder().worktreeSha(input.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .worktreeShaFailure(input.worktreeShaFailure()).commitSha(commit.commit())
                .deliverableId(input.deliverableId()).recordedAt(input.at());
        var change = row.kind(Kind.CHANGE).changedPaths(commit.changedPaths()).changeOrigin(ChangeOrigin.PLAN_CHANGE)
                .build();
        var fix = input.fix();
        var committed = row.kind(Kind.COMMIT).changeOrigin(fix == null ? ChangeOrigin.PLAN_CHANGE
                : ChangeOrigin.REMEDIATION_FIX).remediation(fix == null ? null : fix.remediation()).build();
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
