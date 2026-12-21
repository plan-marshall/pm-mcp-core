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
import java.util.ArrayList;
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
import de.planmarshall.core.store.DecisionPart.ValueSchema;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.QuestionRecord.AnswerValue.Text;
import de.planmarshall.core.toon.ToonValue.ToonObject;

/**
 * A vote task of the adjudication unit (Model Work § Blind Input; State Catalogue § {@code adjudicate.vote}): its
 * entity {@code vote-<question_set>-<role>}, the blind facts {@link BlindVoteInput} composes, the one closing link
 * {@value #VOTE_LINK_ID} and the validation of the voter's submission.
 * <p>
 * A vote task is created through the task entity for one listed role of the set's declarations other than the asking
 * role. Its entity offers one closing link {@code submit:vote} with relation {@code submit} and the answer schema
 * {@code vote-answer}, one item per question of the entity; it offers no {@code ask} and no {@code consult} (the
 * implicit {@code infeasible} link belongs to the task protocol and ends the task without a vote). A vote that names
 * an option the question lacks, a confidence outside 0 to 100, a value outside the part's value schema, an unknown or
 * missing item or a second vote of the same task is refused with its reason.
 *
 * @since 0.1
 */
@UtilityClass
public class VoteTask {

    /** The identifier of the one closing link of a vote task entity. */
    public static final String VOTE_LINK_ID = "submit:vote";

    /** The relation of the closing link of a vote task entity. */
    public static final String VOTE_LINK_REL = "submit";

    /** The named answer schema of the closing link. */
    public static final String ANSWER_SCHEMA = "vote-answer";

    /** The reason of a submission whose item does not fit its part or the entity. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The reason of a second vote of the same task. */
    public static final String ALREADY_VOTED = "already_voted";

    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final String FIELD_QUESTION_ID = "questionId";

    /**
     * An offered link of a task entity.
     *
     * @param id  the link identifier
     * @param rel the relation of the link
     * @since 0.1
     */
    public record Link(String id, String rel) {

        /** @throws NullPointerException if a component is {@code null} */
        public Link {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(rel, "rel");
        }
    }

    /**
     * The one closing link of the vote task entity, offered once.
     *
     * @since 0.1
     */
    public static final Link VOTE_LINK = new Link(VOTE_LINK_ID, VOTE_LINK_REL);

    /**
     * A vote task entity: its entity key, its role, the question set and revision, the parts it votes on and the blind
     * facts it serves.
     *
     * @param entityKey   {@code vote-<question_set>-<role>}
     * @param role        the voting role
     * @param questionSet the first question of the set
     * @param revision    the revision the votes are taken on
     * @param parts       the parts the role votes on, in the order of the set
     * @param facts       the blind facts of the task
     * @since 0.1
     */
    @Builder
    public record Task(String entityKey, String role, String questionSet, int revision, List<DecisionPart> parts,
    BlindVoteInput.Facts facts) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the key, role, set or revision breaks its form, or the parts are empty or
         *                                  repeat a question
         */
        public Task {
            Objects.requireNonNull(entityKey, "entityKey");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(questionSet, "questionSet");
            Objects.requireNonNull(facts, "facts");
            if (!RoleName.matches(role)) {
                throw new IllegalArgumentException("Not a role name: " + role);
            }
            if (!QUESTION_ID.matcher(questionSet).matches()) {
                throw new IllegalArgumentException("Not a question set: " + questionSet);
            }
            if (revision < 1) {
                throw new IllegalArgumentException("A revision counts from 1: " + revision);
            }
            parts = List.copyOf(Objects.requireNonNull(parts, "parts"));
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("A vote task covers at least one question");
            }
            var seen = new HashSet<String>();
            for (var part : parts) {
                Objects.requireNonNull(part, "part");
                var questionId = Objects.requireNonNull(part.questionId(), FIELD_QUESTION_ID);
                if (!seen.add(questionId)) {
                    throw new IllegalArgumentException("The question " + questionId + " occurs twice");
                }
            }
        }

        /**
         * @return the closing links the entity offers: exactly {@link #VOTE_LINK}, once, and no {@code ask} or
         *         {@code consult}
         */
        public List<Link> offeredLinks() {
            return List.of(VOTE_LINK);
        }
    }

    /**
     * Creates a vote task entity with its blind facts.
     *
     * @param questionSet the first question of the set
     * @param revision    the revision the votes are taken on
     * @param role        the voting role
     * @param parts       the parts the role votes on, in the order of the set
     * @param stateFacts  the facts of the asking state with the evidence, composed as for the asking task
     * @return the vote task entity
     */
    public static Task task(String questionSet, int revision, String role, List<DecisionPart> parts,
            ToonObject stateFacts) {
        Objects.requireNonNull(parts, "parts");
        var facts = BlindVoteInput.facts(parts, stateFacts);
        return Task.builder().entityKey(AdjudicationUnit.entityKey(questionSet, role)).role(role)
                .questionSet(questionSet).revision(revision).parts(parts).facts(facts).build();
    }

    /**
     * One answer of the closing link for one question.
     *
     * @param questionId the question answered
     * @param branchKeys the option keys chosen; empty for a value part
     * @param value      the value chosen for a value part; {@code null} otherwise
     * @param confidence the voter's confidence, 0 to 100
     * @param rationale  the voter's rationale; {@code null} when none was given
     * @since 0.1
     */
    @Builder
    public record Item(String questionId, List<String> branchKeys, @Nullable AnswerValue value, int confidence,
    @Nullable String rationale) {

        /**
         * @throws NullPointerException if the question id or the branch keys are {@code null}
         */
        public Item {
            Objects.requireNonNull(questionId, FIELD_QUESTION_ID);
            branchKeys = List.copyOf(Objects.requireNonNull(branchKeys, "branchKeys"));
        }
    }

    /**
     * The submission of the closing link: one item per question of the entity.
     *
     * @param items the items
     * @since 0.1
     */
    public record Submission(List<Item> items) {

        /** @throws NullPointerException if the list is {@code null} */
        public Submission {
            items = List.copyOf(Objects.requireNonNull(items, "items"));
        }
    }

    /**
     * The result of validating a submission.
     *
     * @since 0.1
     */
    public sealed interface SubmitResult permits Accepted, Refused {

        /** @return whether the submission was accepted */
        boolean accepted();
    }

    /**
     * The submission was accepted.
     *
     * @param items the validated items, in the order of the entity's parts
     * @since 0.1
     */
    public record Accepted(List<Item> items) implements SubmitResult {

        /** @throws NullPointerException if the list is {@code null} */
        public Accepted {
            items = List.copyOf(Objects.requireNonNull(items, "items"));
        }

        @Override
        public boolean accepted() {
            return true;
        }
    }

    /**
     * The submission was refused; nothing was recorded.
     *
     * @param reason one of {@link #INVALID_LINK_ARGS} or {@link #ALREADY_VOTED}
     * @param detail what was wrong
     * @since 0.1
     */
    public record Refused(String reason, String detail) implements SubmitResult {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }

        @Override
        public boolean accepted() {
            return false;
        }
    }

    /**
     * Validates and accepts a submission of the closing link. A second vote of the same task is refused before the
     * items are checked.
     *
     * @param task        the vote task entity
     * @param submission  the submitted items
     * @param alreadyVoted whether the task has voted already
     * @return the accepted items or the refusal
     */
    public static SubmitResult submit(Task task, Submission submission, boolean alreadyVoted) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(submission, "submission");
        if (alreadyVoted) {
            return new Refused(ALREADY_VOTED, "the vote task %s has voted already".formatted(task.entityKey()));
        }
        var byQuestion = new LinkedHashMap<String, Item>();
        for (var item : submission.items()) {
            Objects.requireNonNull(item, "item");
            if (!byQuestion.containsKey(item.questionId())) {
                byQuestion.put(item.questionId(), item);
            } else {
                return invalid("the question %s occurs twice in the submission".formatted(item.questionId()));
            }
        }
        var partsById = new LinkedHashMap<String, DecisionPart>();
        for (var part : task.parts()) {
            partsById.put(Objects.requireNonNull(part.questionId(), FIELD_QUESTION_ID), part);
        }
        var unknown = byQuestion.keySet().stream().filter(id -> !partsById.containsKey(id)).findFirst();
        if (unknown.isPresent()) {
            return invalid("the vote task has no question %s".formatted(unknown.get()));
        }
        var accepted = new ArrayList<Item>(partsById.size());
        for (var entry : partsById.entrySet()) {
            var item = byQuestion.get(entry.getKey());
            if (item == null) {
                return invalid("the submission leaves the question %s unanswered".formatted(entry.getKey()));
            }
            var violation = validate(entry.getValue(), item);
            if (violation.isPresent()) {
                return invalid(violation.get());
            }
            accepted.add(item);
        }
        return new Accepted(accepted);
    }

    private static SubmitResult invalid(String detail) {
        return new Refused(INVALID_LINK_ARGS, detail);
    }

    private static Optional<String> validate(DecisionPart part, Item item) {
        if (item.confidence() < 0 || item.confidence() > 100) {
            return Optional.of("the confidence of %s lies outside 0 to 100: %d"
                    .formatted(item.questionId(), item.confidence()));
        }
        if (item.rationale() == null) {
            return Optional.of("the rationale of %s is required".formatted(item.questionId()));
        }
        var length = item.rationale().codePointCount(0, item.rationale().length());
        if (length < 10 || length > 500) {
            return Optional.of("the rationale of %s has 10 to 500 characters, not %d"
                    .formatted(item.questionId(), length));
        }
        return switch (part.answerType()) {
            case ONE -> {
                if (item.value() != null) {
                    yield Optional.of("the part %s takes no value".formatted(item.questionId()));
                }
                if (item.branchKeys().size() != 1) {
                    yield Optional.of("the part %s takes exactly one option".formatted(item.questionId()));
                }
                var key = item.branchKeys().getFirst();
                yield part.offers(key) ? Optional.empty()
                        : Optional.of("the question %s does not offer the option %s"
                        .formatted(item.questionId(), key));
            }
            case SEVERAL -> {
                if (item.value() != null) {
                    yield Optional.of("the part %s takes no value".formatted(item.questionId()));
                }
                if (item.branchKeys().isEmpty()) {
                    yield Optional.of("the part %s takes one or more options".formatted(item.questionId()));
                }
                if (new HashSet<>(item.branchKeys()).size() != item.branchKeys().size()) {
                    yield Optional.of("the options of %s are distinct".formatted(item.questionId()));
                }
                var unknown = item.branchKeys().stream().filter(key -> !part.offers(key)).findFirst();
                yield unknown.map(key -> "the question %s does not offer the option %s"
                        .formatted(item.questionId(), key));
            }
            case VALUE -> {
                if (!item.branchKeys().isEmpty()) {
                    yield Optional.of("the part %s takes no branch keys".formatted(item.questionId()));
                }
                if (item.value() == null) {
                    yield Optional.of("the part %s takes a value".formatted(item.questionId()));
                }
                yield validateValue(part, item.questionId(), item.value());
            }
        };
    }

    private static Optional<String> validateValue(DecisionPart part, String questionId, AnswerValue value) {
        var schema = part.valueSchema();
        if (schema == null) {
            return Optional.of("the part %s carries no value schema".formatted(questionId));
        }
        return switch (schema) {
            case ValueSchema.Text(int maxLength) -> value instanceof Text(var text)
                    && text.codePointCount(0, text.length()) <= maxLength ? Optional.empty()
                    : Optional.of("the value of %s is a text of at most %d characters"
                    .formatted(questionId, maxLength));
            case ValueSchema.IntegerRange(int minimum, int maximum) -> integer(value, minimum, maximum)
                    ? Optional.empty()
                    : Optional.of("the value of %s is an integer between %d and %d"
                    .formatted(questionId, minimum, maximum));
            case ValueSchema.ClosedKeys(var keys) -> value instanceof Text(var text) && keys.contains(text)
                    ? Optional.empty()
                    : Optional.of("the value of %s is one of the closed keys".formatted(questionId));
        };
    }

    private static boolean integer(AnswerValue value, int minimum, int maximum) {
        if (!(value instanceof AnswerValue.Numeric(BigDecimal number))) {
            return false;
        }
        try {
            var exact = number.intValueExact();
            return exact >= minimum && exact <= maximum;
        } catch (ArithmeticException _) {
            return false;
        }
    }

    /**
     * @param part a part
     * @param item a validated item of the part
     * @return the choice of the item
     */
    public static QuorumRule.Choice choice(DecisionPart part, Item item) {
        return switch (part.answerType()) {
            case ONE -> new QuorumRule.Option(item.branchKeys().getFirst());
            case SEVERAL -> new QuorumRule.Options(item.branchKeys());
            case VALUE -> new QuorumRule.Value(Objects.requireNonNull(item.value(), "value"));
        };
    }
}
