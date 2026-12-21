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
import java.util.List;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.toon.ToonEncoder;
import de.planmarshall.core.toon.ToonValue;
import de.planmarshall.core.toon.ToonValue.ToonArray;
import de.planmarshall.core.toon.ToonValue.ToonObject;

/**
 * The blind facts a vote task carries (Model Work § Blind Input; {@code PM-WATCH-DISP-45},
 * {@code PM-WATCH-DISP-52}): per question the {@code question_id}, {@code question_text}, {@code decision_kind}, the
 * answer type and the options ({@code branch_key}, {@code label}, {@code description}, {@code consequences}) sorted by
 * {@code branch_key}, never in the recorded order. The recorded order is the asker's, whose recommendation leads it;
 * sorting the options therefore keeps the recommendation out of the voter's facts. The facts of the asking state with
 * its evidence are composed as for the asking task beside the questions.
 * <p>
 * A vote task's facts never carry the question's recommendation (its option, confidence and rationale), another
 * listed role's vote, the declaration's score or the asking task's submission beyond what the asking state's facts
 * show. {@link #facts} builds only the named fields; the serialised representation is the whole document the worker
 * sees.
 *
 * @since 0.1
 */
@UtilityClass
public class BlindVoteInput {

    private static final String FIELD_QUESTIONS = "questions";
    private static final Set<String> WITHHELD_STATE_FIELDS = Set.of(FIELD_QUESTIONS, "recommendation", "confidence",
            "score", "rationale", "vote", "votes", "answers", "submission");

    /**
     * One option as the voter sees it.
     *
     * @param branchKey    the stable key of the option
     * @param label        the option's label
     * @param description  the option's trade-off
     * @param consequences what follows from choosing the option
     * @since 0.1
     */
    @Builder
    public record Option(String branchKey, String label, String description, String consequences) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Option {
            Objects.requireNonNull(branchKey, "branchKey");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(consequences, "consequences");
        }

        private static Option of(PartOption option) {
            return new Option(option.branchKey(), option.label(), option.description(), option.consequences());
        }
    }

    /**
     * One question as the voter sees it: its identity, text, decision kind, answer type and options sorted by
     * {@code branch_key}.
     *
     * @param questionId   the question id
     * @param questionText the question text
     * @param decisionKind the decision kind
     * @param answerType   the answer type, {@code one}, {@code several} or {@code value}
     * @param options      the options sorted by {@code branch_key}; empty for a value part
     * @since 0.1
     */
    @Builder
    public record Question(String questionId, String questionText, String decisionKind, String answerType,
    List<Option> options) {

        private static final Comparator<Option> BY_BRANCH_KEY = Comparator.comparing(Option::branchKey);

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Question {
            Objects.requireNonNull(questionId, "questionId");
            Objects.requireNonNull(questionText, "questionText");
            Objects.requireNonNull(decisionKind, "decisionKind");
            Objects.requireNonNull(answerType, "answerType");
            var sorted = new ArrayList<>(Objects.requireNonNull(options, "options"));
            sorted.sort(BY_BRANCH_KEY);
            options = List.copyOf(sorted);
        }
    }

    /**
     * The complete facts of a vote task: the questions the role votes on and the facts of the asking state (with its
     * evidence, composed as for the asking task). The document never holds the recommendation, another role's vote or
     * the declared score.
     *
     * @param questions  the questions the role votes on, in the order of the set
     * @param stateFacts the facts of the asking state with the evidence, composed as for the asking task
     * @since 0.1
     */
    public record Facts(List<Question> questions, ToonObject stateFacts) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Facts {
            questions = List.copyOf(Objects.requireNonNull(questions, FIELD_QUESTIONS));
            Objects.requireNonNull(stateFacts, "stateFacts");
        }

        /**
         * @return the serialised facts document, canonical TOON text
         */
        public String serialised() {
            return ToonEncoder.encode(toToon());
        }

        /**
         * @return the facts as the TOON value the task representation serves
         * @throws IllegalArgumentException if the asking state's facts carry a withheld field, top-level or nested
         */
        public ToonValue toToon() {
            requireBlind(stateFacts);
            var root = ToonObject.builder();
            root.add(FIELD_QUESTIONS, new ToonArray(questions.stream().map(Facts::questionToToon).toList()));
            for (var field : stateFacts.fields()) {
                root.add(field.key(), field.value());
            }
            return root.build();
        }

        private static void requireBlind(ToonValue value) {
            switch (value) {
                case ToonObject(var fields) -> fields.forEach(field -> {
                    if (WITHHELD_STATE_FIELDS.contains(field.key())) {
                        throw withheld(field.key());
                    }
                    requireBlind(field.value());
                });
                case ToonArray(var elements) -> elements.forEach(Facts::requireBlind);
                default -> {
                    // primitives carry no field names
                }
            }
        }

        private static IllegalArgumentException withheld(String key) {
            return new IllegalArgumentException("the asking state's facts carry '%s', which the vote facts withhold"
                    .formatted(key));
        }

        private static ToonValue questionToToon(Question question) {
            var options = question.options().stream().map(Facts::optionToToon).toList();
            return ToonObject.builder()
                    .add("question_id", question.questionId())
                    .add("question_text", question.questionText())
                    .add("decision_kind", question.decisionKind())
                    .add("answer_type", question.answerType())
                    .add("options", new ToonArray(options))
                    .build();
        }

        private static ToonValue optionToToon(Option option) {
            return ToonObject.builder()
                    .add("branch_key", option.branchKey())
                    .add("label", option.label())
                    .add("description", option.description())
                    .add("consequences", option.consequences())
                    .build();
        }
    }

    /**
     * Builds the facts of one vote task.
     *
     * @param parts      the parts the role votes on, each carrying its question id
     * @param stateFacts the facts of the asking state with the evidence, composed as for the asking task
     * @return the facts, options sorted by {@code branch_key} and the withheld values absent
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a part names no question id or two parts name one question
     */
    public static Facts facts(List<DecisionPart> parts, ToonObject stateFacts) {
        Objects.requireNonNull(parts, "parts");
        Objects.requireNonNull(stateFacts, "stateFacts");
        var questions = new ArrayList<Question>(parts.size());
        var seen = new HashSet<String>();
        for (var part : parts) {
            Objects.requireNonNull(part, "part");
            var questionId = Objects.requireNonNull(part.questionId(), "questionId");
            if (!seen.add(questionId)) {
                throw new IllegalArgumentException("The question " + questionId + " occurs twice");
            }
            var options = part.options().stream().map(Option::of).toList();
            questions.add(new Question(questionId, part.questionText(), part.decisionKind().wireName(),
                    part.answerType().wireName(), options));
        }
        return new Facts(questions, stateFacts);
    }
}
