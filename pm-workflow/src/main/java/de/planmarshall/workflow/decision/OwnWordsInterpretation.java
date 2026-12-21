/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.store.DecisionPart.Recommendation;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;

/**
 * The interpretation of the operator's own words and the clarification bound (Model Work § Answers in the Operator's
 * Own Words; State Catalogue § {@code decision.interpret}, § {@code decision.clarify}). The interpreting task receives
 * the question, the options and the words, never the recommendation or the votes; its closed result is an option, an
 * option with a condition, a new option in the operator's words, a delegation where the decision allows one, or
 * unclear, each with the passages of the words it rests on and a one-sentence reading. The runtime checks that the
 * option exists, that a delegation is allowed and that every quoted passage occurs verbatim in the words; a result that
 * fails the check counts as unclear. Unclear within the bound goes to one question of the role; the bound reached, an
 * infeasible or a lost task leaves the part unanswered with the reason shown. Every checked result becomes one
 * {@code decided} line of the decision point {@code decision.interpret}.
 *
 * @since 0.1
 */
@UtilityClass
public class OwnWordsInterpretation {

    /** The state that serves the interpreting task. */
    public static final String INTERPRET_STATE = "decision.interpret";

    /** The state that shows the read-back. */
    public static final String READ_BACK_STATE = "decision.read-back";

    /** The state that asks one question of the interpreting role. */
    public static final String CLARIFY_STATE = "decision.clarify";

    /** The state the part returns to when it is left unanswered. */
    public static final String ANSWER_STATE = "decision.answer";

    /** The decision point of the interpretation's decided line. */
    public static final String DECISION_POINT = "decision.interpret";

    /** The default role of the interpreting task. */
    public static final String INTERPRET_ROLE = "interpret";

    /** The shipped clarification bound of the unit. */
    public static final int CLARIFY_MAX = 2;

    /** The highest clarification bound the unit admits. */
    public static final int CLARIFY_MAX_BOUND = 3;

    private static final int MAX_PASSAGE = 500;
    private static final int MAX_READING = 2000;
    private static final String WORDS = "words";
    private static final String RESULT = "result";

    /**
     * The closed result of the interpreting task.
     *
     * @since 0.1
     */
    public enum ResultKind {

        /** An offered option. */
        OPTION("option"),
        /** An offered option with a condition in the operator's words. */
        OPTION_WITH_CONDITION("option_with_condition"),
        /** A new option in the operator's words. */
        OWN_OPTION("own_option"),
        /** The operator left the decision to the asking role. */
        DELEGATION("delegation"),
        /** The words could not be read. */
        UNCLEAR("unclear");

        private final String wireName;

        ResultKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a kind in a record
         * @return the kind of that name; empty if no kind has it
         */
        public static Optional<ResultKind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The facts the interpreting task receives: the question, its options with their labels, descriptions and
     * consequences, and the operator's words. The recommendation and the votes are no member of it.
     *
     * @param question the part's question
     * @param options  the options of the part with their descriptions and consequences
     * @param words    the operator's words, verbatim
     * @since 0.1
     */
    public record TaskFacts(String question, List<PartOption> options, String words) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the words are blank
         */
        public TaskFacts {
            Objects.requireNonNull(question, "question");
            options = List.copyOf(options);
            Objects.requireNonNull(words, WORDS);
            if (words.isBlank()) {
                throw new IllegalArgumentException("The operator's words are not blank");
            }
        }

        /**
         * Refuses a recommendation that leaked into the facts: its rationale is no part of the question or of the
         * options the interpreting task receives.
         *
         * @param recommendation the recommendation of the part
         * @throws IllegalArgumentException if the recommendation's rationale occurs in the facts
         */
        public void refuseRecommendation(Recommendation recommendation) {
            Objects.requireNonNull(recommendation, "recommendation");
            var rationale = recommendation.rationale();
            var leaks = question.contains(rationale)
                    || options.stream().anyMatch(option -> option.label().contains(rationale)
                    || option.description().contains(rationale)
                    || option.consequences().contains(rationale));
            if (leaks) {
                throw new IllegalArgumentException("a recommendation leaks into the task facts");
            }
        }
    }

    /**
     * One closed result of the interpreting task.
     *
     * @param kind       what the words were read as
     * @param branchKey  the option of an option or an option with a condition; {@code null} otherwise
     * @param condition  the condition of an option with a condition; {@code null} otherwise
     * @param passages   the passages of the words the result rests on
     * @param reading    the one-sentence reading of the result
     * @param confidence the deciding confidence, 0 to 100
     * @since 0.1
     */
    @Builder
    public record Result(ResultKind kind, @Nullable String branchKey, @Nullable String condition,
    List<String> passages, String reading, int confidence) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a value lies outside the schema bounds
         */
        public Result {
            Objects.requireNonNull(kind, "kind");
            passages = List.copyOf(passages);
            validateConfidence(confidence);
            validateReading(reading);
            validatePassages(passages);
            validateBranchKey(kind, branchKey);
            validateCondition(kind, condition);
        }

        private static void validateConfidence(int confidence) {
            if (confidence < 0 || confidence > 100) {
                throw new IllegalArgumentException("A confidence lies between 0 and 100: " + confidence);
            }
        }

        private static void validateReading(String reading) {
            if (reading.isBlank() || reading.codePointCount(0, reading.length()) > MAX_READING) {
                throw new IllegalArgumentException("A reading has 1 to %d characters".formatted(MAX_READING));
            }
        }

        private static void validatePassages(List<String> passages) {
            for (var passage : passages) {
                var length = passage.codePointCount(0, passage.length());
                if (length < 1 || length > MAX_PASSAGE) {
                    throw new IllegalArgumentException("A passage has 1 to %d characters, not %d".formatted(MAX_PASSAGE,
                            length));
                }
            }
        }

        private static void validateBranchKey(ResultKind kind, @Nullable String branchKey) {
            if (kind == ResultKind.OPTION || kind == ResultKind.OPTION_WITH_CONDITION) {
                if (branchKey == null) {
                    throw new IllegalArgumentException("An option result names its option");
                }
            } else if (branchKey != null) {
                throw new IllegalArgumentException("A result of the kind %s names no option".formatted(kind.wireName()));
            }
        }

        private static void validateCondition(ResultKind kind, @Nullable String condition) {
            if (kind == ResultKind.OPTION_WITH_CONDITION && (condition == null || condition.isBlank())) {
                throw new IllegalArgumentException("An option with a condition states the condition");
            }
        }
    }

    /**
     * The server's check of one result against the part and the operator's words. A value is produced by
     * {@link OwnWordsInterpretation#check(DecisionPart, String, Result)} alone.
     *
     * @since 0.1
     */
    public static final class Checked {

        private final Result result;
        private final @Nullable String refusal;
        private final List<Measurement> measurements;

        private Checked(Result result, @Nullable String refusal, List<Measurement> measurements) {
            this.result = Objects.requireNonNull(result, RESULT);
            this.refusal = refusal;
            this.measurements = List.copyOf(measurements);
        }

        /** @return the result as submitted; an effective unclear result when the check failed */
        public Result result() {
            return result;
        }

        /** @return the reason the result counts as unclear; {@code null} when the check passed */
        public @Nullable String refusal() {
            return refusal;
        }

        /** @return the server's checks as decision-log measurements */
        public List<Measurement> measurements() {
            return measurements;
        }

        /** @return whether the check passed */
        public boolean passed() {
            return refusal == null;
        }

        /**
         * @return the result the engine works with: the submitted result when the check passed, an unclear result
         *         otherwise
         */
        public Result effective() {
            if (refusal == null) {
                return result;
            }
            return new Result(ResultKind.UNCLEAR, null, null, result.passages(), result.reading(), result.confidence());
        }
    }

    /**
     * The next state after a checked result.
     *
     * @since 0.1
     */
    public sealed interface Step permits ReadBack, Clarify, Unanswered {

        /** @return the state id the step enters */
        String stateId();
    }

    /**
     * The result was understood: the read-back follows.
     *
     * @param result the effective result
     * @since 0.1
     */
    public record ReadBack(Result result) implements Step {

        /** @throws NullPointerException if the result is {@code null} */
        public ReadBack {
            Objects.requireNonNull(result, RESULT);
        }

        @Override
        public String stateId() {
            return READ_BACK_STATE;
        }
    }

    /**
     * The result is unclear within the bound: one question of the role about the words follows. The question's wording
     * is the role's content and is owed outside this module.
     *
     * @since 0.1
     */
    public record Clarify() implements Step {

        @Override
        public String stateId() {
            return CLARIFY_STATE;
        }
    }

    /**
     * The part stays unanswered and returns to the answer state with the reason shown.
     *
     * @param reason the reason shown, {@code unclear_bound}, {@code infeasible} or {@code lost}
     * @since 0.1
     */
    public record Unanswered(String reason) implements Step {

        /** @throws NullPointerException if the reason is {@code null} */
        public Unanswered {
            Objects.requireNonNull(reason, "reason");
        }

        @Override
        public String stateId() {
            return ANSWER_STATE;
        }
    }

    /**
     * A task that ended without a result.
     *
     * @since 0.1
     */
    public enum TaskEnd {

        /** The task reported the question infeasible. */
        INFEASIBLE("infeasible"),
        /** The task was lost. */
        LOST("lost");

        private final String wireName;

        TaskEnd(String wireName) {
            this.wireName = wireName;
        }

        /** @return the reason shown to the operator */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The facts the interpreting task receives for one part and the operator's words; the recommendation and the votes
     * of the part are left out.
     *
     * @param part  the part the words answer
     * @param words the operator's words, verbatim
     * @return the task's facts
     */
    public static TaskFacts taskFacts(DecisionPart part, String words) {
        Objects.requireNonNull(part, "part");
        var facts = new TaskFacts(part.questionText(), part.options(), words);
        if (part.recommendation() != null) {
            facts.refuseRecommendation(part.recommendation());
        }
        return facts;
    }

    /**
     * Checks one result against the part and the operator's words. A result that names an option the part does not
     * offer, a delegation where the part allows none, an own option where the part allows no own words or is of the
     * answer type value, or a passage that does not occur verbatim in the words counts as unclear.
     *
     * @param part   the part the words answer
     * @param words  the operator's words, verbatim
     * @param result the result of the interpreting task
     * @return the check with its measurements
     */
    public static Checked check(DecisionPart part, String words, Result result) {
        Objects.requireNonNull(part, "part");
        Objects.requireNonNull(words, WORDS);
        Objects.requireNonNull(result, RESULT);
        var passagesChecked = result.kind() != ResultKind.UNCLEAR || !result.passages().isEmpty();
        var passagesOccur = passagesChecked && !result.passages().isEmpty()
                && result.passages().stream().allMatch(words::contains);
        var measurements = new ArrayList<Measurement>();
        String refusal = null;
        switch (result.kind()) {
            case OPTION, OPTION_WITH_CONDITION -> {
                var optionExists = part.offers(result.branchKey());
                measurements.add(measurement("option_exists", optionExists));
                if (!optionExists) {
                    refusal = "option_not_in_part";
                }
            }
            case OWN_OPTION -> {
                if (!part.ownWords()) {
                    measurements.add(measurement("own_words_allowed", false));
                    refusal = "own_words_not_allowed";
                } else if (part.answerType() == AnswerType.VALUE) {
                    measurements.add(measurement("own_option_allowed", false));
                    refusal = "own_option_not_allowed_for_value";
                } else {
                    measurements.add(measurement("own_words_allowed", true));
                }
            }
            case DELEGATION -> {
                var delegation = part.delegation();
                measurements.add(measurement("delegation_allowed", delegation));
                if (!delegation) {
                    refusal = "delegation_not_allowed";
                }
            }
            case UNCLEAR -> measurements.add(measurement("result_unclear", true));
        }
        if (passagesChecked) {
            measurements.add(measurement("passages_occur", passagesOccur));
            if (refusal == null && !passagesOccur) {
                refusal = "passage_not_in_words";
            }
        }
        return new Checked(result, refusal, measurements);
    }

    /**
     * Decides the next state after a checked result: the read-back for an understood result, one clarification question
     * while the bound allows one, and the part unanswered with {@code unclear_bound} once the bound is reached.
     *
     * @param checked            the check of the role's result
     * @param clarificationsUsed how many clarification questions this part already asked
     * @param clarifyMax         the clarification bound of the unit, 0 to {@value #CLARIFY_MAX_BOUND}
     * @return the next state
     * @throws IllegalArgumentException if the used count is negative or the bound lies outside the unit's bounds
     */
    public static Step next(Checked checked, int clarificationsUsed, int clarifyMax) {
        Objects.requireNonNull(checked, "checked");
        if (clarificationsUsed < 0) {
            throw new IllegalArgumentException("The clarifications used count from 0: " + clarificationsUsed);
        }
        if (clarifyMax < 0 || clarifyMax > CLARIFY_MAX_BOUND) {
            throw new IllegalArgumentException(
                    "The clarification bound lies between 0 and %d: %d".formatted(CLARIFY_MAX_BOUND, clarifyMax));
        }
        var effective = checked.effective();
        if (effective.kind() != ResultKind.UNCLEAR) {
            return new ReadBack(effective);
        }
        if (clarificationsUsed < clarifyMax) {
            return new Clarify();
        }
        return new Unanswered("unclear_bound");
    }

    /**
     * @param end the end of a task without a result
     * @return the step that leaves the part unanswered with the reason shown
     */
    public static Unanswered taskEnded(TaskEnd end) {
        return new Unanswered(Objects.requireNonNull(end, "end").wireName());
    }

    /**
     * Adds the operator's clarification reply to the words, as one text with a line break between the two.
     *
     * @param words the operator's words
     * @param reply the reply to the clarification question
     * @return the words with the reply added
     */
    public static String addReply(String words, String reply) {
        Objects.requireNonNull(words, WORDS);
        Objects.requireNonNull(reply, "reply");
        if (reply.isBlank()) {
            throw new IllegalArgumentException("A clarification reply is not blank");
        }
        return words + System.lineSeparator() + reply;
    }

    /**
     * The decision and evidence target of an interpretation's decided line.
     *
     * @param decisionId  the allocated decision id
     * @param questionId  the question id of the part
     * @param partKind    the decision kind of the part the words answer
     * @param factsDigest the facts snapshot digest, 64 hex digits
     * @param uris        the evidence URIs, each starting with {@code pm://}
     * @since 0.1
     */
    @Builder
    public record Target(String decisionId, String questionId, DecisionPart.DecisionKind partKind, String factsDigest,
    List<String> uris) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Target {
            Objects.requireNonNull(decisionId, "decisionId");
            Objects.requireNonNull(questionId, "questionId");
            Objects.requireNonNull(partKind, "partKind");
            Objects.requireNonNull(factsDigest, "factsDigest");
            uris = List.copyOf(uris);
        }
    }

    /**
     * The execution identity of the interpreting task.
     *
     * @param queueTaskId the interpreting task, {@code qt-} and 16 hex digits
     * @param harness     the harness of the interpreting task
     * @param model       the model of the interpreting task
     * @param effort      the effort of the interpreting task, or {@code null} where the default effort applies
     * @since 0.1
     */
    @Builder
    public record TaskIdentity(String queueTaskId, String harness, String model, @Nullable String effort) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public TaskIdentity {
            Objects.requireNonNull(queueTaskId, "queueTaskId");
            Objects.requireNonNull(harness, "harness");
            Objects.requireNonNull(model, "model");
        }
    }

    /**
     * Builds the one {@code decided} line of the decision point {@code decision.interpret} for a checked result. The
     * line is the same whether or not the operator confirms the result at the read-back; a result that failed its
     * check is recorded as {@code unclear}. The decision kind is the question's kind, and the decider names the
     * interpreting task's harness, model and effort beside its queue task.
     *
     * @param target  the decision and evidence target of the line
     * @param checked the check of the role's result
     * @param task    the execution identity of the interpreting task
     * @param at      when the decision was taken
     * @return the decided record
     */
    public static DecisionRecord decidedLine(Target target, Checked checked, TaskIdentity task, Instant at) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(checked, "checked");
        Objects.requireNonNull(task, "task");
        var effective = checked.effective();
        var decisionKind = DecisionRecord.DecisionKind.fromWireName(target.partKind().wireName())
                .orElseThrow(() -> new IllegalArgumentException("not a decision kind: " + target.partKind().wireName()));
        var decider = Decider.builder().kind(DeciderKind.ROLE).role(INTERPRET_ROLE)
                .harness(task.harness()).model(task.model()).effort(task.effort())
                .queueTaskId(task.queueTaskId()).build();
        return DecisionRecord.builder()
                .event(DecisionRecord.Event.DECIDED)
                .decisionId(target.decisionId())
                .decisionPoint(DECISION_POINT)
                .stateId(INTERPRET_STATE)
                .subject(new Subject(SubjectKind.QUESTION, target.questionId()))
                .decisionKind(decisionKind)
                .decider(decider)
                .evidence(new Evidence(target.factsDigest(), target.uris()))
                .measurements(checked.measurements())
                .choice(effective.kind().wireName())
                .confidence(effective.confidence())
                .rationale(effective.reading())
                .at(at)
                .build();
    }

    private static Measurement measurement(String name, boolean holds) {
        return Measurement.builder().name(name).value(holds ? BigDecimal.ONE : BigDecimal.ZERO).build();
    }
}
