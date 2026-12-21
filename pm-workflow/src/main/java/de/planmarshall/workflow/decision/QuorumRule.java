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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The decision rule of a quorum (Model Work § Decision Rule; {@code PM-WATCH-DISP-45}): for each question the votes
 * are those of the declaration's listed roles — the asking role's recommended option with its recommendation
 * confidence where that role is listed, and the answer of every other listed role whose task ended {@code submitted}
 * with a valid answer. A question is decided when every listed role voted for the same choice (the same option, the
 * same set of options or the same value), each with a confidence of at least the declared score; the set is decided
 * when every question is.
 * <p>
 * Otherwise the set escalates with the first reason that holds, in the specification's order: {@link #ROLE_UNAVAILABLE}
 * when a listed role has no vote (its task ended {@code lost} or {@code infeasible}, its re-offers were spent, or the
 * vote wait expired), {@link #DISAGREEMENT} when the votes of a question name different choices, and
 * {@link #BELOW_SCORE} when they agree and a confidence is below the score. A missing vote never counts as agreement.
 *
 * @since 0.1
 */
@UtilityClass
public class QuorumRule {

    /** The reason of a decided set. */
    public static final String AGREEMENT = "agreement";

    /** The reason of a set with a listed role without a vote. */
    public static final String ROLE_UNAVAILABLE = "role_unavailable";

    /** The reason of a set whose votes of a question name different choices. */
    public static final String DISAGREEMENT = "disagreement";

    /** The reason of a set whose agreeing votes carry a confidence below the score. */
    public static final String BELOW_SCORE = "below_score";

    private static final String FIELD_QUESTIONS = "questions";
    private static final Pattern BRANCH_KEY = Pattern.compile("[a-z][a-z0-9_]{1,31}");
    private static final Pattern QUEUE_TASK_ID = Pattern.compile("qt-[0-9a-f]{16}");

    /**
     * A vote's choice: one option, a set of options, or a value.
     *
     * @since 0.1
     */
    public sealed interface Choice permits Option, Options, Value {

        /**
         * @return the choice as the decision record's choice text
         */
        String text();

        /**
         * @return the one branch key of a choice that names one option; empty for a set of more than one key or a
         *         value
         */
        default Optional<String> singleBranchKey() {
            return Optional.empty();
        }
    }

    /**
     * One option of a part of the answer type {@code one}.
     *
     * @param branchKey the option key
     * @since 0.1
     */
    public record Option(String branchKey) implements Choice {

        /**
         * @throws NullPointerException     if the key is {@code null}
         * @throws IllegalArgumentException if the key breaks its form
         */
        public Option {
            Objects.requireNonNull(branchKey, "branchKey");
            if (!BRANCH_KEY.matcher(branchKey).matches()) {
                throw new IllegalArgumentException("Not a branch key: " + branchKey);
            }
        }

        @Override
        public String text() {
            return branchKey;
        }

        @Override
        public Optional<String> singleBranchKey() {
            return Optional.of(branchKey);
        }
    }

    /**
     * A set of options of a part of the answer type {@code several}, kept sorted and distinct so two votes for the same
     * set compare equal.
     *
     * @param branchKeys the option keys, sorted
     * @since 0.1
     */
    public record Options(List<String> branchKeys) implements Choice {

        /**
         * @throws NullPointerException     if the list is {@code null}
         * @throws IllegalArgumentException if the list is empty, repeats a key or a key breaks its form
         */
        public Options {
            var sorted = new ArrayList<>(Objects.requireNonNull(branchKeys, "branchKeys"));
            var seen = new HashSet<String>();
            for (var key : sorted) {
                Objects.requireNonNull(key, "branchKey");
                if (!BRANCH_KEY.matcher(key).matches()) {
                    throw new IllegalArgumentException("Not a branch key: " + key);
                }
                if (!seen.add(key)) {
                    throw new IllegalArgumentException("The option " + key + " occurs twice");
                }
            }
            sorted.sort(Comparator.naturalOrder());
            branchKeys = List.copyOf(sorted);
        }

        @Override
        public String text() {
            return String.join("+", branchKeys);
        }

        @Override
        public Optional<String> singleBranchKey() {
            return branchKeys.size() == 1 ? Optional.of(branchKeys.getFirst()) : Optional.empty();
        }
    }

    /**
     * A value of a part of the answer type {@code value}.
     *
     * @param value the value
     * @since 0.1
     */
    public record Value(AnswerValue value) implements Choice {

        /** @throws NullPointerException if the value is {@code null} */
        public Value {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public String text() {
            return switch (value) {
                case AnswerValue.Text(var text) -> text;
                case AnswerValue.Numeric(var number) -> number.toString();
            };
        }
    }

    /**
     * @param first  a choice
     * @param second another choice
     * @return whether both name the same option, the same set of options or the same value
     */
    public static boolean same(@Nullable Choice first, @Nullable Choice second) {
        if (first == null || second == null) {
            return false;
        }
        return switch (first) {
            case Option(var key) -> second instanceof Option(var other) && key.equals(other);
            case Options(var keys) -> second instanceof Options(var other) && keys.equals(other);
            case Value(var value) -> second instanceof Value(var other) && sameValue(value, other);
        };
    }

    private static boolean sameValue(AnswerValue first, AnswerValue second) {
        return switch (first) {
            case AnswerValue.Text(var text) -> second instanceof AnswerValue.Text(var other) && text.equals(other);
            case AnswerValue.Numeric(var number) -> second instanceof AnswerValue.Numeric(var other)
                    && number.compareTo(other) == 0;
        };
    }

    /**
     * One vote of a listed role on one question, or its task's end without a valid answer.
     *
     * @param role        the listed role
     * @param asker       whether the vote is the asking role's recommendation rather than a vote task's answer
     * @param harness     the harness of a vote task; {@code null} for the asking role
     * @param model       the model of a vote task; {@code null} for the asking role
     * @param queueTaskId the vote task, {@code qt-} and 16 hex digits; {@code null} for the asking role
     * @param taskOutcome the task outcome; {@code null} for the asking role
     * @param revision    the revision of the vote task, from 1
     * @param choice      the chosen option, set or value; {@code null} when the vote carries no valid answer
     * @param confidence  the confidence, 0 to 100; {@code null} when the vote carries none
     * @param rationale   the voter's rationale; {@code null} when it gave none
     * @since 0.1
     */
    @Builder
    public record Ballot(String role, boolean asker, @Nullable String harness, @Nullable String model,
    @Nullable String queueTaskId, DecisionVote.@Nullable Outcome taskOutcome, int revision, @Nullable Choice choice,
    @Nullable Integer confidence, @Nullable String rationale) {

        /**
         * @throws NullPointerException     if the role is {@code null}
         * @throws IllegalArgumentException if a value breaks its form, the confidence its bounds, the revision its
         *                                  bound, or the asker and task fields disagree
         */
        public Ballot {
            Objects.requireNonNull(role, "role");
            if (!RoleName.matches(role)) {
                throw new IllegalArgumentException("Not a role name: " + role);
            }
            if (queueTaskId != null && !QUEUE_TASK_ID.matcher(queueTaskId).matches()) {
                throw new IllegalArgumentException("Not a queue task id: " + queueTaskId);
            }
            if (revision < 1) {
                throw new IllegalArgumentException("A vote task revision counts from 1: " + revision);
            }
            if (confidence != null && (confidence < 0 || confidence > 100)) {
                throw new IllegalArgumentException("A confidence lies between 0 and 100: " + confidence);
            }
            if (rationale != null && rationale.codePointCount(0, rationale.length()) > 500) {
                throw new IllegalArgumentException("A rationale has at most 500 characters");
            }
            if (asker && (queueTaskId != null || taskOutcome != null)) {
                throw new IllegalArgumentException("The asking role's vote names no vote task and no outcome: " + role);
            }
            if (!asker && queueTaskId == null) {
                throw new IllegalArgumentException("A vote task's vote names its queue task: " + role);
            }
        }

        /**
         * @return the vote in the store's record form for a decision-log vote
         */
        public DecisionVote toDecisionVote() {
            return DecisionVote.builder().role(role).asker(asker).harness(harness).model(model)
                    .queueTaskId(queueTaskId).taskOutcome(taskOutcome)
                    .branchKey(choice == null ? null : choice.singleBranchKey().orElse(null))
                    .confidence(confidence).rationale(rationale).build();
        }
    }

    /**
     * The votes of one question of the set and its declaration's bounds.
     *
     * @param questionId   the question id
     * @param part         the part of the decision
     * @param score        the declared score
     * @param revision     the revision of the adjudication, from 1
     * @param listedRoles  the declaration's listed roles, in declared order
     * @param ballots      the ballots of the vote tasks, one per role that ended with an outcome when known; the asking
     *                     role's ballot is derived from the part's recommendation and not supplied here
     * @since 0.1
     */
    @Builder
    public record QuestionVote(String questionId, DecisionPart part, int score, int revision, List<String> listedRoles,
    List<Ballot> ballots) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the roles, score or revision lie outside the compiled bounds, a role
         *                                  repeats, or a ballot names a role twice
         */
        public QuestionVote {
            Objects.requireNonNull(questionId, "questionId");
            Objects.requireNonNull(part, "part");
            if (revision < 1) {
                throw new IllegalArgumentException("A revision counts from 1: " + revision);
            }
            listedRoles = List.copyOf(Objects.requireNonNull(listedRoles, "listedRoles"));
            if (listedRoles.isEmpty() || listedRoles.size() > DeclarationBounds.MAX_QUORUM_ROLES) {
                throw new IllegalArgumentException("A quorum lists one to three roles: " + listedRoles);
            }
            if (new HashSet<>(listedRoles).size() != listedRoles.size()) {
                throw new IllegalArgumentException("A quorum lists a role twice: " + listedRoles);
            }
            listedRoles.forEach(role -> {
                if (!RoleName.matches(role)) {
                    throw new IllegalArgumentException("Not a role name: " + role);
                }
            });
            if (score < DeclarationBounds.MIN_QUORUM_SCORE || score > DeclarationBounds.MAX_QUORUM_SCORE) {
                throw new IllegalArgumentException("The score lies between 50 and 100: " + score);
            }
            ballots = List.copyOf(Objects.requireNonNull(ballots, "ballots"));
            var seen = new HashSet<String>();
            for (var ballot : ballots) {
                Objects.requireNonNull(ballot, "ballot");
                if (!seen.add(ballot.role())) {
                    throw new IllegalArgumentException("The role " + ballot.role() + " has two ballots");
                }
            }
        }
    }

    /**
     * One question's votes and, when the set is decided, the agreed choice.
     *
     * @param questionId    the question id
     * @param ballots       the votes of the listed roles, in declared order
     * @param agreedChoice  the agreed choice; {@code null} for an escalated set
     * @since 0.1
     */
    public record QuestionResult(String questionId, List<Ballot> ballots, @Nullable Choice agreedChoice) {

        /** @throws NullPointerException if a required component is {@code null} */
        public QuestionResult {
            Objects.requireNonNull(questionId, "questionId");
            ballots = List.copyOf(Objects.requireNonNull(ballots, "ballots"));
        }
    }

    /**
     * The result of the decision rule for a question set.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Decided, Escalated {

        /** @return one result per question of the set, in the order of the set */
        List<QuestionResult> questions();
    }

    /**
     * Every question of the set is decided with the reason {@link #AGREEMENT}.
     *
     * @param questions the results of the questions
     * @since 0.1
     */
    public record Decided(List<QuestionResult> questions) implements Outcome {

        /** @throws NullPointerException if the list is {@code null} */
        public Decided {
            questions = List.copyOf(Objects.requireNonNull(questions, FIELD_QUESTIONS));
        }
    }

    /**
     * The set is escalated with the first reason that holds; every question carries the set's reason.
     *
     * @param reason     {@link #ROLE_UNAVAILABLE}, {@link #DISAGREEMENT} or {@link #BELOW_SCORE}
     * @param questions  the results of the questions
     * @param questionId the first question at which the reason held; {@code null} when no particular one
     * @param detail     what held, naming the roles or the score
     * @since 0.1
     */
    @Builder
    public record Escalated(String reason, List<QuestionResult> questions, @Nullable String questionId,
    @Nullable String detail) implements Outcome {

        /** @throws NullPointerException if a required component is {@code null} */
        public Escalated {
            Objects.requireNonNull(reason, "reason");
            questions = List.copyOf(Objects.requireNonNull(questions, FIELD_QUESTIONS));
        }
    }

    /**
     * Applies the decision rule to one question set.
     *
     * @param questions  the questions with their declarations and vote-task ballots
     * @param askingRole the role of the asking task; {@code null} for a server-raised set
     * @return the decided or escalated outcome
     * @throws NullPointerException if the list is {@code null}
     */
    public static Outcome decide(List<QuestionVote> questions, @Nullable String askingRole) {
        Objects.requireNonNull(questions, FIELD_QUESTIONS);
        var evaluated = new ArrayList<Evaluated>(questions.size());
        var allDecided = true;
        for (var question : questions) {
            var result = evaluate(question, askingRole);
            evaluated.add(result);
            allDecided &= result.decided();
        }
        if (allDecided) {
            var results = evaluated.stream()
                    .map(value -> new QuestionResult(value.questionId(), value.ballots(), value.agreed()))
                    .toList();
            return new Decided(results);
        }
        for (var value : evaluated) {
            if (ROLE_UNAVAILABLE.equals(value.reason())) {
                return new Escalated(ROLE_UNAVAILABLE, results(evaluated), value.questionId(), value.detail());
            }
        }
        for (var value : evaluated) {
            if (DISAGREEMENT.equals(value.reason())) {
                return new Escalated(DISAGREEMENT, results(evaluated), value.questionId(), value.detail());
            }
        }
        for (var value : evaluated) {
            if (BELOW_SCORE.equals(value.reason())) {
                return new Escalated(BELOW_SCORE, results(evaluated), value.questionId(), value.detail());
            }
        }
        // defensive: a question that is not decided always carries a reason
        return new Escalated(ROLE_UNAVAILABLE, results(evaluated), null, "a listed role has no vote");
    }

    private static List<QuestionResult> results(List<Evaluated> evaluated) {
        return evaluated.stream()
                .map(value -> new QuestionResult(value.questionId(), value.ballots(), null)).toList();
    }

    @Builder
    private record Evaluated(String questionId, List<Ballot> ballots, @Nullable Choice agreed,
    @Nullable String reason, @Nullable String detail) {

        private boolean decided() {
            return reason == null;
        }
    }

    private static Evaluated evaluate(QuestionVote question, @Nullable String askingRole) {
        var byRole = new LinkedHashMap<String, Ballot>();
        for (var ballot : question.ballots()) {
            byRole.put(ballot.role(), ballot);
        }
        var ordered = new ArrayList<Ballot>(question.listedRoles().size());
        var missing = new ArrayList<String>();
        for (var role : question.listedRoles()) {
            var ballot = role.equals(askingRole) ? askerBallot(question.part(), role, question.revision()) : byRole.get(role);
            if (counts(ballot, question.revision())) {
                ordered.add(ballot);
            } else {
                missing.add(role);
                if (ballot != null) {
                    ordered.add(withoutChoice(ballot));
                }
            }
        }
        if (!missing.isEmpty()) {
            return new Evaluated(question.questionId(), List.copyOf(ordered), null, ROLE_UNAVAILABLE,
                    "the listed role(s) %s have no vote on %s".formatted(missing, question.questionId()));
        }
        return compare(question, ordered);
    }

    private static boolean counts(@Nullable Ballot ballot, int revision) {
        if (ballot == null || ballot.choice() == null || ballot.confidence() == null) {
            return false;
        }
        return ballot.asker() || (ballot.revision() == revision
                && ballot.taskOutcome() == DecisionVote.Outcome.SUBMITTED);
    }

    private static Ballot withoutChoice(Ballot ballot) {
        return new Ballot(ballot.role(), ballot.asker(), ballot.harness(), ballot.model(), ballot.queueTaskId(),
                ballot.taskOutcome(), ballot.revision(), null, ballot.confidence(), ballot.rationale());
    }

    private static Evaluated compare(QuestionVote question, List<Ballot> ordered) {
        var first = ordered.getFirst().choice();
        for (var index = 1; index < ordered.size(); index++) {
            if (!same(first, ordered.get(index).choice())) {
                return new Evaluated(question.questionId(), List.copyOf(ordered), null, DISAGREEMENT,
                        "the votes on %s name different choices: %s, %s".formatted(question.questionId(),
                                first.text(), ordered.get(index).choice().text()));
            }
        }
        for (var ballot : ordered) {
            if (Objects.requireNonNull(ballot.confidence()) < question.score()) {
                return new Evaluated(question.questionId(), List.copyOf(ordered), null, BELOW_SCORE,
                        "the role '%s' has confidence %d below the declared score %d on %s".formatted(ballot.role(),
                                ballot.confidence(), question.score(), question.questionId()));
            }
        }
        return new Evaluated(question.questionId(), List.copyOf(ordered), first, null, null);
    }

    private static Ballot askerBallot(DecisionPart part, String role, int revision) {
        var recommendation = part.recommendation();
        if (recommendation == null) {
            return Ballot.builder().role(role).asker(true).revision(revision).choice(null).confidence(0).build();
        }
        Choice choice = switch (part.answerType()) {
            case ONE -> new Option(recommendation.branchKey());
            case SEVERAL -> new Options(List.of(recommendation.branchKey()));
            case VALUE -> new Option(recommendation.branchKey());
        };
        return Ballot.builder().role(role).asker(true).revision(revision).choice(choice)
                .confidence(recommendation.confidence()).rationale(recommendation.rationale()).build();
    }
}
