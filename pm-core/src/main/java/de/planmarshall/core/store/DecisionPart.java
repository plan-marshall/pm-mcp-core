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

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One part of a decision as the store's question envelope holds it (Model Work Specification, The Decision Structure;
 * Store Schemas Specification, Question Record): its identity, its question, its answer type, its options, its optional
 * dependency, and whether the operator's own words, a note and a delegation are allowed.
 * <p>
 * The part is the store's reading of the envelope text a question record keeps verbatim ({@link DecisionPartReader}).
 * The identity is the server's {@code questionId} of a persisted part, or the model's {@code partKey} of a part a worker
 * supplied — a schema-valid model part carries no {@code part_key} and so neither, which the server assigns when it
 * persists it. The support per option is derived beside it ({@link DecisionSupport}) and is no member here.
 *
 * @param questionId   the server's question id of a persisted part; {@code null} for a model-supplied part
 * @param partKey      the model's {@code part_key} of a model-supplied part; {@code null} for a persisted part
 * @param questionText the question, 10 to 500 characters
 * @param decisionKind the kind of the part's decision
 * @param answerType   what the part's answer is
 * @param options      the options of the answer types {@code one} and {@code several}; empty for {@code value}
 * @param valueSchema  the schema of the answer type {@code value}; {@code null} for the other types
 * @param dependsOn    the dependency on options of another part; {@code null} if the part has none
 * @param recommendation the recommendation of the part; {@code null} if it carries none
 * @param ownWords     whether the operator's own words are allowed
 * @param note         whether a note is allowed
 * @param delegation   whether a delegation ("you decide") is allowed
 * @since 0.1
 */
@Builder
public record DecisionPart(@Nullable String questionId, @Nullable String partKey, String questionText,
DecisionKind decisionKind, AnswerType answerType, List<PartOption> options, @Nullable ValueSchema valueSchema,
@Nullable Dependency dependsOn, @Nullable Recommendation recommendation, boolean ownWords, boolean note,
boolean delegation) {

    private static final int MIN_QUESTION = 10;
    private static final int MAX_QUESTION = 500;

    /**
     * @throws NullPointerException     if the question, the kind or the options are {@code null}
     * @throws IllegalArgumentException if the question breaks its length, or the options and the answer type disagree
     */
    public DecisionPart {
        if (questionId != null && partKey != null && questionId.equals(partKey)) {
            throw new IllegalArgumentException("A part's question id and part key name one value");
        }
        Objects.requireNonNull(questionText, "questionText");
        var length = questionText.codePointCount(0, questionText.length());
        if (length < MIN_QUESTION || length > MAX_QUESTION) {
            throw new IllegalArgumentException("A question has %d to %d characters, not %d".formatted(MIN_QUESTION,
                    MAX_QUESTION, length));
        }
        Objects.requireNonNull(answerType, "answerType");
        Objects.requireNonNull(decisionKind, "decisionKind");
        options = List.copyOf(options);
        if (answerType == AnswerType.VALUE && !options.isEmpty()) {
            throw new IllegalArgumentException("A part of the answer type value offers no options");
        }
        if (answerType != AnswerType.VALUE && options.isEmpty()) {
            throw new IllegalArgumentException("A part of the answer type %s offers its options".formatted(
                    answerType.wireName()));
        }
        if ((valueSchema != null) != (answerType == AnswerType.VALUE)) {
            throw new IllegalArgumentException("Only a part of the answer type value carries a value schema");
        }
    }

    /**
     * The kind of a part's decision (Model Work Specification, Decision Kinds): the closed set the envelope names.
     *
     * @since 0.1
     */
    public enum DecisionKind {

        /** A reading of the operator's own words. */
        INTERPRETATION("interpretation"),
        /** An approach. */
        APPROACH("approach"),
        /** A granularity. */
        GRANULARITY("granularity"),
        /** A placement. */
        PLACEMENT("placement"),
        /** A test strategy. */
        TEST_STRATEGY("test_strategy"),
        /** A scope. */
        SCOPE("scope"),
        /** A product behaviour. */
        PRODUCT_BEHAVIOUR("product_behaviour"),
        /** An assurance. */
        ASSURANCE("assurance"),
        /** A fact only the operator holds. */
        EXTERNAL_FACT("external_fact");

        private final String wireName;

        DecisionKind(String wireName) {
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
        public static Optional<DecisionKind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The answer type of a part.
     *
     * @since 0.1
     */
    public enum AnswerType {

        /** One option. */
        ONE("one"),
        /** One or more options. */
        SEVERAL("several"),
        /** A value of the part's {@link ValueSchema}. */
        VALUE("value");

        private final String wireName;

        AnswerType(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the type in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a type in a record
         * @return the type of that name; empty if no type has it
         */
        public static Optional<AnswerType> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One option of a part with the description of its trade-off and its consequences, as the interpreting task and
     * the operator's clients receive them.
     *
     * @param branchKey    the stable key of the option
     * @param label        the option's label
     * @param description  the option's trade-off, 5 to 240 characters
     * @param consequences what follows from choosing the option, 5 to 500 characters
     * @since 0.1
     */
    @Builder
    public record PartOption(String branchKey, String label, String description, String consequences) {

        private static final Pattern BRANCH_KEY = Pattern.compile("[a-z][a-z0-9_]{1,31}");

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the key breaks its form or a text its length
         */
        public PartOption {
            Objects.requireNonNull(branchKey, "branchKey");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(consequences, "consequences");
            if (!BRANCH_KEY.matcher(branchKey).matches()) {
                throw new IllegalArgumentException("Not a branch key: " + branchKey);
            }
            requireLength(label, "label", 2, 80);
            requireLength(description, "description", 5, 240);
            requireLength(consequences, "consequences", 5, 500);
        }

        private static void requireLength(String value, String name, int min, int max) {
            var length = value.codePointCount(0, value.length());
            if (length < min || length > max) {
                throw new IllegalArgumentException(
                        "A %s has %d to %d characters, not %d".formatted(name, min, max, length));
            }
        }
    }

    /**
     * The schema of a part's value (Model Work Specification, The Decision Structure: a text of at most 500 characters,
     * an integer with bounds, or a key of a closed list).
     *
     * @since 0.1
     */
    public sealed interface ValueSchema
            permits ValueSchema.Text, ValueSchema.IntegerRange, ValueSchema.ClosedKeys {

        /**
         * A text value.
         *
         * @param maxLength the most characters the text has
         * @since 0.1
         */
        record Text(int maxLength) implements ValueSchema {

            /** The most characters a value of a text schema has. */
            public static final int MAX = 500;

            /**
             * @throws IllegalArgumentException if the length is negative or above the schema's bound
             */
            public Text {
                if (maxLength < 0 || maxLength > MAX) {
                    throw new IllegalArgumentException("A text has 0 to %d characters, not %d".formatted(MAX,
                            maxLength));
                }
            }
        }

        /**
         * An integer value with bounds.
         *
         * @param minimum the lowest value
         * @param maximum the highest value
         * @since 0.1
         */
        record IntegerRange(int minimum, int maximum) implements ValueSchema {

            /** @throws IllegalArgumentException if the bounds are inverted */
            public IntegerRange {
                if (minimum > maximum) {
                    throw new IllegalArgumentException("The bounds are inverted: %d to %d".formatted(minimum, maximum));
                }
            }
        }

        /**
         * A key of a closed list.
         *
         * @param keys the allowed keys
         * @since 0.1
         */
        record ClosedKeys(List<String> keys) implements ValueSchema {

            /**
             * @throws NullPointerException     if the keys are {@code null}
             * @throws IllegalArgumentException if the list is empty
             */
            public ClosedKeys {
                keys = List.copyOf(keys);
                if (keys.isEmpty()) {
                    throw new IllegalArgumentException("A closed list names its keys");
                }
            }
        }
    }

    /**
     * A part's dependency on options of another part: the part is answered only when that part was answered with one of
     * the named options (Model Work Specification, The Decision Structure).
     *
     * @param part    the question id or the part key of the part it depends on
     * @param options the option keys of that part that open this part
     * @since 0.1
     */
    public record Dependency(String part, List<String> options) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the dependency names no option
         */
        public Dependency {
            Objects.requireNonNull(part, "part");
            options = List.copyOf(options);
            if (options.isEmpty()) {
                throw new IllegalArgumentException("A dependency names at least one option: " + part);
            }
        }
    }

    /**
     * The recommendation of a part (Model Work Specification, The Decision Structure): a field of the part and never
     * part of an option's label — the recommended option, the confidence and the rationale, and who recommends it.
     *
     * @param branchKey  the recommended option
     * @param confidence the recommender's confidence, 0 to 100
     * @param rationale  why it recommends it, 10 to 500 characters
     * @since 0.1
     */
    public record Recommendation(String branchKey, int confidence, String rationale) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the confidence lies outside 0 to 100 or the rationale its length
         */
        public Recommendation {
            Objects.requireNonNull(branchKey, "branchKey");
            Objects.requireNonNull(rationale, "rationale");
            if (confidence < 0 || confidence > 100) {
                throw new IllegalArgumentException("A confidence lies between 0 and 100: " + confidence);
            }
            var length = rationale.codePointCount(0, rationale.length());
            if (length < 10 || length > 500) {
                throw new IllegalArgumentException("A rationale has 10 to 500 characters, not " + length);
            }
        }
    }

    /** @return the option keys of the part, in the order it lists them */
    public List<String> optionKeys() {
        return options.stream().map(PartOption::branchKey).toList();
    }

    /**
     * @param key an option key
     * @return whether the part offers that option
     */
    public boolean offers(String key) {
        return options.stream().anyMatch(option -> option.branchKey().equals(key));
    }
}
