/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Decision;

/**
 * The submission of the builder check, {@code submit:builder-check} (Phase Workflows § Builder Check): every question
 * a builder of the plan would still need answered, each sorted.
 * <p>
 * The server checks what it can decide: a question that names a constraint {@code CN-<n>} or two criteria is always the
 * operator's, because whether the two items can both hold and whether a default the operator accepted permits what the
 * constraint rules out are the operator's judgment, never the builder's. A {@code minor} answer is the builder's own
 * call and becomes a choice of decider {@code role}, marked as the builder check's, in a new revision.
 * <p>
 * The facts of the check carry the intent record only: no member of {@code request.md}'s original input or
 * clarifications and no earlier submission reaches the task ({@link #facts}). The operator questions the check
 * returns follow the check's routing: while the refine relaunch is unused the first four in submission order open the
 * plan's clarification round ({@link Routing.AwaitingAnswers}); the operator questions beyond those four, and every
 * operator question once the relaunch is spent, are kept as {@code facts.builder_open_questions} and the check
 * continues ({@link Routing.Continue}).
 *
 * @since 0.1
 */
@UtilityClass
public final class BuilderCheck {

    /** How the builder sorted one question. */
    public enum Sort {
        /** The record answers it, and the entry names the item. */
        ANSWERED("answered"),
        /** The builder's own call, with the decision it would take. */
        MINOR("minor"),
        /** Only the operator can answer it. */
        OPERATOR("operator");

        private final String wireName;

        Sort(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the sort in the submission */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One question of the check.
     *
     * @param sort     how the builder sorted it
     * @param text     the question, 5 to 2000 characters
     * @param items    the identifiers of the record the question names
     * @param decision for {@code minor}, the decision the builder would take; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Question(Sort sort, String text, List<String> items, String decision) {

        /**
         * @throws IllegalArgumentException if a member is out of its bounds
         * @throws NullPointerException     if a value is {@code null}
         */
        public Question {
            Objects.requireNonNull(sort, "sort");
            Objects.requireNonNull(text, "text");
            if (text.length() < 5 || text.length() > 2000) {
                throw new IllegalArgumentException("a question is 5 to 2000 characters: " + text.length());
            }
            Objects.requireNonNull(items, "items");
            items = List.copyOf(items);
            if (items.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("a question holds a null item");
            }
            if (sort == Sort.MINOR && (decision == null || decision.length() < 5 || decision.length() > 1000)) {
                throw new IllegalArgumentException("a minor question carries its decision, 5 to 1000 characters");
            }
            if (sort != Sort.MINOR && decision != null) {
                throw new IllegalArgumentException("only a minor question carries a decision");
            }
        }
    }

    /**
     * The check's one submission.
     *
     * @param questions the questions, in the order the builder sorts them
     * @since 0.1
     */
    public record Submission(List<Question> questions) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Submission {
            Objects.requireNonNull(questions, "questions");
            questions = List.copyOf(questions);
        }
    }

    /** The outcome of a check. */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The submission is consistent with the record.
     *
     * @param intentRecord      the record with the builder's own calls added; the same instance when it made none
     * @param operatorQuestions the questions only the operator can answer, in order
     * @since 0.1
     */
    public record Accepted(IntentRecord intentRecord, List<Question> operatorQuestions) implements Outcome {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Accepted {
            Objects.requireNonNull(intentRecord, INTENT_RECORD);
            operatorQuestions = List.copyOf(operatorQuestions);
        }
    }

    /**
     * The submission cannot be read against the record.
     *
     * @param detail the reason, naming the item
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

    /** The longest minor decision the record's decision text holds beside the marker: the record's 500-character text
     * bound less the 24 characters of "from the builder check: " and a margin. */
    private static final int MAX_MINOR_DECISION = 400;

    /** The most decisions an intent record holds. */
    private static final int MAX_DECISIONS = 30;

    /** The highest decision identifier the schema admits. */
    private static final int MAX_DECISION_NUMBER = 9999;

    /** Where the builder check continues once the submission was accepted (Phase Workflows § Builder Check, Routing). */
    public sealed interface Routing permits AwaitingAnswers, Continue {

        /**
         * @return the facts this routing contributes to the pass; empty when it contributes none
         */
        Map<String, Object> facts();
    }

    /**
     * The operator questions open the plan's clarification round while the refine relaunch is unused.
     *
     * @param batch         the parts of the round's batch: the first
     *                      {@value RefineSubmission#MAX_PROMPT_PARTS} operator questions, in the order the task submitted
     *                      them
     * @param openQuestions the operator questions beyond the batch, kept as {@code facts.builder_open_questions}
     * @since 0.1
     */
    public record AwaitingAnswers(List<Question> batch, List<Question> openQuestions) implements Routing {

        /**
         * @throws NullPointerException     if a list, a question or an item is {@code null}
         * @throws IllegalArgumentException if the batch is empty or holds more than
         *                                  {@value RefineSubmission#MAX_PROMPT_PARTS} parts
         */
        public AwaitingAnswers {
            batch = List.copyOf(Objects.requireNonNull(batch, "batch"));
            openQuestions = List.copyOf(Objects.requireNonNull(openQuestions, "openQuestions"));
            if (batch.isEmpty() || batch.size() > RefineSubmission.MAX_PROMPT_PARTS) {
                throw new IllegalArgumentException("a clarification batch holds one to %d questions"
                        .formatted(RefineSubmission.MAX_PROMPT_PARTS));
            }
        }

        @Override
        public Map<String, Object> facts() {
            if (openQuestions.isEmpty()) {
                return Map.of();
            }
            return Map.of(RefineSubmission.BUILDER_OPEN_QUESTIONS, openQuestions);
        }
    }

    /**
     * The check continues without a clarification round; the operator questions are kept as
     * {@code facts.builder_open_questions}.
     *
     * @param openQuestions the operator questions kept in the facts, in submission order; empty when none
     * @since 0.1
     */
    public record Continue(List<Question> openQuestions) implements Routing {

        /**
         * @throws NullPointerException if the list or a question is {@code null}
         */
        public Continue {
            openQuestions = List.copyOf(Objects.requireNonNull(openQuestions, "openQuestions"));
        }

        @Override
        public Map<String, Object> facts() {
            if (openQuestions.isEmpty()) {
                return Map.of();
            }
            return Map.of(RefineSubmission.BUILDER_OPEN_QUESTIONS, openQuestions);
        }
    }

    /**
     * Routes the accepted check's operator questions (Phase Workflows § Builder Check, Routing): while the refine
     * relaunch is unused, the first {@value RefineSubmission#MAX_PROMPT_PARTS} operator questions open the plan's
     * clarification round
     * and the questions beyond them are kept as {@code facts.builder_open_questions}; once the relaunch is used every
     * operator question is kept in the facts and the check continues.
     *
     * @param accepted            the accepted submission's outcome
     * @param refineRelaunchCount the plan's {@code refine_relaunch_count}: 0 while the relaunch is unused, 1 once the
     *                            round was used
     * @return where the check routes
     * @throws NullPointerException     if the accepted outcome is {@code null}
     * @throws IllegalArgumentException if the relaunch count lies outside 0 to 1
     */
    public static Routing route(Accepted accepted, int refineRelaunchCount) {
        Objects.requireNonNull(accepted, "accepted");
        if (refineRelaunchCount < 0 || refineRelaunchCount > RefineSubmission.MAX_RELAUNCH_COUNT) {
            throw new IllegalArgumentException("'refine_relaunch_count' lies between 0 and %d: %d"
                    .formatted(RefineSubmission.MAX_RELAUNCH_COUNT, refineRelaunchCount));
        }
        var questions = accepted.operatorQuestions();
        if (refineRelaunchCount == 0 && !questions.isEmpty()) {
            var batchSize = Math.min(RefineSubmission.MAX_PROMPT_PARTS, questions.size());
            return new AwaitingAnswers(List.copyOf(questions.subList(0, batchSize)),
                    List.copyOf(questions.subList(batchSize, questions.size())));
        }
        return new Continue(questions);
    }

    /** The name of the record parameter, as a null refusal names it. */
    private static final String INTENT_RECORD = "intentRecord";

    /**
     * Checks a submission against the record, adding the builder's own calls as choices of decider {@code role}.
     *
     * @param submission   the check's submission
     * @param intentRecord the record the plan will carry
     * @return the accepted record with the builder's own calls, or the refusal naming the item
     */
    public static Outcome validate(Submission submission, IntentRecord intentRecord) {
        Objects.requireNonNull(submission, "submission");
        Objects.requireNonNull(intentRecord, INTENT_RECORD);
        for (var question : submission.questions()) {
            var refusal = refusal(question, intentRecord);
            if (refusal.isPresent()) {
                return new Refused(refusal.get());
            }
        }
        var minor = submission.questions().stream().filter(question -> question.sort() == Sort.MINOR).count();
        var highest = intentRecord.choices().stream()
                .filter(decision -> decision.id().startsWith("DC-"))
                .mapToInt(decision -> Integer.parseInt(decision.id().substring(3)))
                .max()
                .orElse(0);
        if (intentRecord.choices().size() + minor > MAX_DECISIONS) {
            return new Refused("the record holds %d decisions and the builder adds %d, more than the %d a record may hold"
                    .formatted(intentRecord.choices().size(), minor, MAX_DECISIONS));
        }
        if (highest + minor > MAX_DECISION_NUMBER) {
            return new Refused("the builder's %d decisions would exceed the highest decision identifier DC-%d"
                    .formatted(minor, MAX_DECISION_NUMBER));
        }
        var operatorQuestions = submission.questions().stream().filter(question -> question.sort() == Sort.OPERATOR)
                .toList();
        return new Accepted(withMinorCalls(intentRecord, submission), operatorQuestions);
    }

    /**
     * The facts the check's task receives: the intent record, and nothing of the conversation that produced it.
     *
     * @param intentRecord the record
     * @return the facts, by their names
     */
    public static Map<String, Object> facts(IntentRecord intentRecord) {
        Objects.requireNonNull(intentRecord, INTENT_RECORD);
        return Map.of("intent_record", intentRecord);
    }

    private static Optional<String> refusal(Question question, IntentRecord intentRecord) {
        for (var item : question.items()) {
            if (!intentRecord.holds(item)) {
                return Optional.of("the question names '%s', which the record does not hold"
                        .formatted(item));
            }
        }
        if (question.sort() == Sort.ANSWERED && question.items().size() != 1) {
            return Optional.of("an answered question names exactly one item of the record");
        }
        if (question.sort() == Sort.MINOR && question.decision().length() > MAX_MINOR_DECISION) {
            return Optional.of(("the minor decision is longer than %d characters, so the decision marked as the "
                    + "builder check's would exceed the record's decision text").formatted(MAX_MINOR_DECISION));
        }
        var constraints = question.items().stream().filter(item -> item.startsWith("CN-")).count();
        var criteria = question.items().stream().filter(item -> item.startsWith("AC-")).count();
        if (question.sort() == Sort.MINOR && (constraints > 0 || criteria > 1)) {
            return Optional.of(
                    "the question names a constraint or more than one criterion and is the operator's, never a minor "
                            + "call: %s".formatted(question.items()));
        }
        return Optional.empty();
    }

    private static IntentRecord withMinorCalls(IntentRecord intentRecord, Submission submission) {
        var minor = submission.questions().stream().filter(question -> question.sort() == Sort.MINOR).toList();
        if (minor.isEmpty()) {
            return intentRecord;
        }
        var next = intentRecord.choices().stream()
                .filter(decision -> decision.id().startsWith("DC-"))
                .mapToInt(decision -> Integer.parseInt(decision.id().substring(3)))
                .max()
                .orElse(0) + 1;
        var decisions = new ArrayList<>(intentRecord.choices());
        for (var question : minor) {
            decisions.add(Decision.builder()
                    .id("DC-" + next++)
                    .text("from the builder check: " + question.decision())
                    .optionsWeighed(List.of())
                    .decider(DeciderKind.ROLE)
                    .questionId(null)
                    .evidence(null)
                    .adr(null)
                    .build());
        }
        return IntentRecord.builder()
                .why(intentRecord.why())
                .goal(intentRecord.goal())
                .criteria(intentRecord.criteria())
                .currentBehaviour(intentRecord.currentBehaviour())
                .repairs(intentRecord.repairs())
                .nonGoals(intentRecord.nonGoals())
                .constraints(intentRecord.constraints())
                .choices(decisions)
                .assumptions(intentRecord.assumptions())
                .openQuestions(intentRecord.openQuestions())
                .deferred(intentRecord.deferred())
                .sourceClaims(intentRecord.sourceClaims())
                .build();
    }
}
