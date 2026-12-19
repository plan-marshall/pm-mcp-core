/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.IntentRecord.Decision;
import de.planmarshall.core.store.IntentStore.Revision;

/**
 * The transaction that accepts a submitted intent record (Phase Workflows § The Intent Record, server checks; PM-WATCH
 * PHASE-107): it checks the rules that need the plan — a decision's true decider and the epic's required claims — and
 * the rule that needs the entry point — a record submitted through {@code submit:refine} carries at least one non-goal
 * (server check 7, non-goals on the deep lane) — and moves the current record into the history in the same acceptance.
 * <p>
 * A refusal is the {@code invalid_link_args} of the submission, its detail naming the member; the state is never
 * mutated then. The checks that need only the record are those of {@link IntentRecord}, which the submitted record
 * already passed. Check 7 lives here and not in the record's bounds: a record without non-goals is a valid record, which
 * the light envelope's {@code submit:outline} and a re-planning may submit.
 *
 * @since 0.1
 */
@UtilityClass
public final class IntentAcceptance {

    /** The channel a question part was answered through. */
    public enum AnswerChannel {
        /** The operator answered through the web client. */
        WEB,
        /** The operator answered through the command line. */
        CLI,
        /** A quorum answered. */
        QUORUM
    }

    /**
     * The evidence class of the refine score (Phase Workflows § Six Quality Dimensions, Evidence Class): derived on
     * read from the plan's own records, never stored and never taken from the submission.
     *
     * @since 0.1
     */
    public enum EvidenceClass {

        /** The plan's clarification round holds at least one answer the operator gave in channel {@code web} or
         * {@code cli}. */
        OPERATOR_ANSWERED("operator_answered"),

        /** No operator answer the round holds in {@code web} or {@code cli} (an unanswered round or a quorum answer
         * alone). */
        SELF_ASSESSMENT("self_assessment");

        private final String wireName;

        EvidenceClass(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the class in the facts */
        public String wireName() {
            return wireName;
        }
    }

    private static final String PLAN_ID_ARGUMENT = "planId";

    /** The key under which the derived evidence class is shown in the refine task's facts. */
    public static final String EVIDENCE_CLASS_FACT = "evidence_class";

    /**
     * Derives the refine score's evidence class on read from the plan's clarification round: {@code operator_answered}
     * when the round holds at least one answer the operator gave in channel {@code web} or {@code cli}; a quorum
     * answer never counts; {@code self_assessment} otherwise. The class is read from the records on every call and
     * nothing is written.
     *
     * @param planId       the plan the clarification round belongs to
     * @param roundAnswers the answered parts of the plan's clarification round, as the question log records them
     * @return the derived class
     * @throws NullPointerException if the plan id, the list or an answer is {@code null}
     */
    public static EvidenceClass evidenceClass(String planId, List<AnsweredPart> roundAnswers) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(roundAnswers, "roundAnswers");
        for (var answer : roundAnswers) {
            Objects.requireNonNull(answer, "answer");
        }
        for (var answer : roundAnswers) {
            if (planId.equals(answer.planId())
                    && (answer.channel() == AnswerChannel.WEB || answer.channel() == AnswerChannel.CLI)) {
                return EvidenceClass.OPERATOR_ANSWERED;
            }
        }
        return EvidenceClass.SELF_ASSESSMENT;
    }

    /**
     * The facts entry that shows the derived evidence class beside the score ({@code evidence_class}).
     *
     * @param planId       the plan the clarification round belongs to
     * @param roundAnswers the answered parts of the plan's clarification round
     * @return the facts map with the one entry {@code evidence_class}
     * @throws NullPointerException if the plan id, the list or an answer is {@code null}
     */
    public static Map<String, Object> evidenceClassFact(String planId, List<AnsweredPart> roundAnswers) {
        return Map.of(EVIDENCE_CLASS_FACT, evidenceClass(planId, roundAnswers).wireName());
    }

    /**
     * A question part the record's decision cites, as the question log holds it.
     *
     * @param planId  the plan the question belongs to
     * @param channel the channel it was answered through
     * @since 0.1
     */
    public record AnsweredPart(String planId, AnswerChannel channel) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public AnsweredPart {
            Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
            Objects.requireNonNull(channel, "channel");
        }
    }

    /**
     * The answered question parts of the plan, read from its question log.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface QuestionAnswers {

        /**
         * @param questionId the identifier the decision cites
         * @return the answered part; empty when the question is unknown, unanswered, or a part of another plan
         */
        Optional<AnsweredPart> answered(String questionId);
    }

    /**
     * The epic a plan started from, with the {@code done_when} of its plan row.
     *
     * @param intent      the epic's intent
     * @param rowDoneWhen the {@code done_when} of the plan's row
     * @since 0.1
     */
    public record EpicSeed(EpicIntent intent, String rowDoneWhen) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public EpicSeed {
            Objects.requireNonNull(intent, "intent");
            Objects.requireNonNull(rowDoneWhen, "rowDoneWhen");
        }
    }

    /**
     * What the acceptance needs to know beyond the record.
     *
     * @param planId    the plan the record belongs to
     * @param questions the answered question parts of the plan
     * @param epic      the epic the plan started from; {@code null} for a plan it did not start
     * @param treeRoot  the root a {@code fact} decision's evidence path is resolved against
     * @since 0.1
     */
    @Builder
    public record Context(String planId, QuestionAnswers questions, @Nullable EpicSeed epic, Path treeRoot) {

        /**
         * @throws NullPointerException if a value other than {@code epic} is {@code null}
         */
        public Context {
            Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
            Objects.requireNonNull(questions, "questions");
            Objects.requireNonNull(treeRoot, "treeRoot");
        }
    }

    /** The outcome of an acceptance. */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The record was accepted.
     *
     * @param store the store after the acceptance
     * @since 0.1
     */
    public record Accepted(IntentStore store) implements Outcome {

        /**
         * @throws NullPointerException if the store is {@code null}
         */
        public Accepted {
            Objects.requireNonNull(store, "store");
        }
    }

    /**
     * The record was refused and nothing was written.
     *
     * @param detail the reason, naming the member
     * @since 0.1
     */
    public record Refused(String detail) implements Outcome {

        /**
         * @throws NullPointerException if the detail is {@code null}
         */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Accepts a submission of the next revision.
     *
     * @param before     the store before the submission; {@code null} for the first revision of a plan
     * @param submission the entry point the record arrived through
     * @param next       the revision the task submitted
     * @param context    what the checks need beyond the record
     * @return the accepted store, or the refusal with its detail
     */
    public static Outcome accept(@Nullable IntentStore before, IntentSubmission submission, Revision next,
            Context context) {
        Objects.requireNonNull(submission, "submission");
        Objects.requireNonNull(next, "next");
        Objects.requireNonNull(context, "context");
        var deciders = deciderRefusal(next.intentRecord(), context);
        if (deciders.isPresent()) {
            return new Refused(deciders.get());
        }
        var claims = claimRefusal(next.intentRecord(), context);
        if (claims.isPresent()) {
            return new Refused(claims.get());
        }
        var nonGoals = nonGoalRefusal(next.intentRecord(), submission);
        if (nonGoals.isPresent()) {
            return new Refused(nonGoals.get());
        }
        IntentStore base;
        try {
            base = before == null ? IntentStore.first(next) : before.accept(next);
        } catch (IllegalArgumentException e) {
            return new Refused(e.getMessage());
        }
        return new Accepted(base);
    }

    private static Optional<String> deciderRefusal(IntentRecord intentRecord, Context context) {
        for (var decision : intentRecord.choices()) {
            var refusal = switch (decision.decider()) {
                case OPERATOR -> answeredRefusal(decision, context, AnswerChannel.WEB, AnswerChannel.CLI);
                case QUORUM -> answeredRefusal(decision, context, AnswerChannel.QUORUM);
                case FACT -> evidenceRefusal(decision, context);
                case ROLE -> Optional.<String>empty();
                case SERVER_RULE -> throw new IllegalStateException(
                        "the decision '%s' carries the server_rule decider outside the intent subset"
                                .formatted(decision.id()));
            };
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> answeredRefusal(Decision decision, Context context, AnswerChannel... channels) {
        var answered = context.questions().answered(decision.questionId());
        if (answered.isEmpty()) {
            return Optional.of("the %s decision '%s' cites the question part '%s', which this plan holds no answer for"
                    .formatted(decision.decider().wireName(), decision.id(), decision.questionId()));
        }
        if (!context.planId().equals(answered.get().planId())) {
            return Optional.of("the %s decision '%s' cites a question part of another plan ('%s')".formatted(
                    decision.decider().wireName(), decision.id(), answered.get().planId()));
        }
        var channel = answered.get().channel();
        var admitted = false;
        for (var candidate : channels) {
            admitted = admitted || candidate == channel;
        }
        if (!admitted) {
            return Optional.of("the %s decision '%s' cites a part answered through '%s'".formatted(
                    decision.decider().wireName(), decision.id(), channel));
        }
        return Optional.empty();
    }

    private static Optional<String> evidenceRefusal(Decision decision, Context context) {
        var evidence = decision.evidence();
        if (evidence == null || evidence.startsWith("pm://")) {
            return Optional.empty();
        }
        try {
            var root = context.treeRoot().toAbsolutePath().normalize();
            var resolved = root.resolve(evidence).normalize();
            if (Path.of(evidence).isAbsolute() || !resolved.startsWith(root)) {
                return outside(decision, evidence);
            }
            if (!Files.exists(resolved)) {
                return Optional.of("the fact decision '%s' names the evidence '%s', which does not exist in the tree"
                        .formatted(decision.id(), evidence));
            }
            if (!resolved.toRealPath().startsWith(root.toRealPath())) {
                return outside(decision, evidence);
            }
            return Optional.empty();
        } catch (InvalidPathException _) {
            return Optional.of("the fact decision '%s' names the evidence '%s', which is no path"
                    .formatted(decision.id(), evidence));
        } catch (IOException _) {
            return Optional.of("the fact decision '%s' names the evidence '%s', which cannot be resolved in the tree"
                    .formatted(decision.id(), evidence));
        }
    }

    private static Optional<String> outside(Decision decision, String evidence) {
        return Optional.of("the fact decision '%s' names the evidence '%s', which lies outside the tree"
                .formatted(decision.id(), evidence));
    }

    private static Optional<String> claimRefusal(IntentRecord intentRecord, Context context) {
        var seed = context.epic();
        if (seed == null) {
            return Optional.empty();
        }
        for (var required : seed.intent().requiredClaims(seed.rowDoneWhen())) {
            if (!intentRecord.holdsClaim(required)) {
                return Optional.of(
                        "the source_claims omit the required claim '%s' the epic seeds".formatted(required));
            }
        }
        return Optional.empty();
    }

    private static Optional<String> nonGoalRefusal(IntentRecord intentRecord, IntentSubmission submission) {
        if (submission != IntentSubmission.REFINE || !intentRecord.nonGoals().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("the non_goals of a record submitted through %s hold at least one item"
                .formatted(submission.wireName()));
    }
}
