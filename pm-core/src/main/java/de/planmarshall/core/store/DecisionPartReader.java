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

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionPart.Dependency;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.store.DecisionPart.Recommendation;
import de.planmarshall.core.store.DecisionPart.ValueSchema;

/**
 * Reads one part of a decision from the envelope text a question record keeps verbatim (Model Work Specification, The
 * Decision Structure; the schema {@code question-envelope-v1.schema.json} of {@code pm-workflow}).
 * <p>
 * The question record stores the envelope as the JSON text of one object and writes it back unchanged, so the part is
 * read here whenever the engine needs its shape: the answer endpoint validates an answer against it, and the support per
 * option uses its option keys. A text that is not the object of a part is a {@link Refused} value, never an exception:
 * the store accepted the text as one JSON object, and a part that does not parse is reported to the caller that read it.
 * The recommendation is a required member of the part of the answer types {@code one} and {@code several} and is read
 * with the part; a {@code value} part carries none. The option bound of two to five options of those answer types is
 * enforced while the options array is read, so a sixth option is refused before the rest of the array is parsed.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionPartReader {

    private static final String PART = "question envelope";

    private static final String FIELD_PART_KEY = "part_key";
    private static final String FIELD_QUESTION_TEXT = "question_text";
    private static final String FIELD_DECISION_KIND = "decision_kind";
    private static final String FIELD_ANSWER_TYPE = "answer_type";
    private static final String FIELD_VALUE_SCHEMA = "value_schema";
    private static final String FIELD_OPTIONS = "options";
    private static final String FIELD_DEPENDS_ON = "depends_on";
    private static final String FIELD_OWN_WORDS = "own_words";
    private static final String FIELD_NOTE = "note";
    private static final String FIELD_DELEGATION = "delegation";
    private static final String FIELD_RECOMMENDATION = "recommendation";
    private static final String FIELD_BRANCH_KEY = "branch_key";
    private static final String FIELD_LABEL = "label";
    private static final String FIELD_CONFIDENCE = "confidence";
    private static final String FIELD_RATIONALE = "rationale";
    private static final String FIELD_DESCRIPTION = "description";
    private static final String FIELD_CONSEQUENCES = "consequences";
    private static final String FIELD_PREVIEW = "preview";
    private static final String FIELD_TYPE = "type";
    private static final String FIELD_MAX_LENGTH = "max_length";
    private static final String FIELD_MINIMUM = "minimum";
    private static final String FIELD_MAXIMUM = "maximum";
    private static final String FIELD_KEYS = "keys";

    private static final Pattern PART_KEY = Pattern.compile("[a-z][a-z0-9_]{1,31}");

    /**
     * What a read of a part found.
     *
     * @since 0.1
     */
    public sealed interface PartRead permits Read, Refused {

        /** @return the part, when it was read */
        Optional<DecisionPart> part();

        /** @return why the text is no part, when it was refused */
        Optional<String> reason();
    }

    /**
     * @param value the part
     * @since 0.1
     */
    public record Read(DecisionPart value) implements PartRead {

        /** @throws NullPointerException if the part is {@code null} */
        public Read {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public Optional<DecisionPart> part() {
            return Optional.of(value);
        }

        @Override
        public Optional<String> reason() {
            return Optional.empty();
        }
    }

    /**
     * @param message why the text is no part
     * @since 0.1
     */
    public record Refused(String message) implements PartRead {

        /** @throws NullPointerException if the message is {@code null} */
        public Refused {
            Objects.requireNonNull(message, "message");
        }

        @Override
        public Optional<DecisionPart> part() {
            return Optional.empty();
        }

        @Override
        public Optional<String> reason() {
            return Optional.of(message);
        }
    }

    /**
     * @param questionId the server's question id of a persisted part; {@code null} to read a model-supplied part, whose
     *                   {@code part_key} is its identity
     * @param envelope   the envelope text of the part, one JSON object
     * @return the part, or why the text is none
     */
    public static PartRead read(@Nullable String questionId, String envelope) {
        Objects.requireNonNull(envelope, "envelope");
        try (var parser = StrictJson.factory().createParser(envelope)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return new Refused(PART + " is one JSON object");
            }
            var part = read(questionId, parser);
            if (parser.nextToken() != null) {
                return new Refused(PART + " is one JSON object, nothing after it");
            }
            return new Read(part);
        } catch (IOException | StrictJson.Malformed | IllegalArgumentException e) {
            return new Refused(e.getMessage() == null ? PART + " cannot be read" : e.getMessage());
        }
    }

    /**
     * @param questionId the server's question id of a persisted part; {@code null} to read a model-supplied part
     * @param parser     a parser positioned on the {@code START_OBJECT} of the part
     * @return the part
     * @throws IOException              if the document does not parse as JSON
     * @throws StrictJson.Malformed     if the object is not one part
     * @throws IllegalArgumentException if a member breaks the part's rules
     */
    public static DecisionPart read(@Nullable String questionId, JsonParser parser) throws IOException {
        try {
            return readPart(questionId, parser);
        } catch (StrictJson.Malformed e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    private static DecisionPart readPart(@Nullable String questionId, JsonParser parser) throws IOException {
        var fields = new PartFields();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            fields.read(parser, StrictJson.nextField(parser, fields.seen));
        }
        StrictJson.requireFields(fields.seen, PART, FIELD_QUESTION_TEXT, FIELD_DECISION_KIND, FIELD_ANSWER_TYPE,
                FIELD_OPTIONS, FIELD_RECOMMENDATION, FIELD_OWN_WORDS, FIELD_NOTE, FIELD_DELEGATION);
        return fields.toPart(questionId);
    }

    /** The members of a part as the envelope supplies them. */
    private static final class PartFields {

        private final Set<String> seen = new HashSet<>();
        private @Nullable String partKey;
        private @Nullable String questionText;
        private @Nullable DecisionKind decisionKind;
        private @Nullable AnswerType answerType;
        private List<PartOption> options = List.of();
        private @Nullable ValueSchema valueSchema;
        private @Nullable Dependency dependsOn;
        private @Nullable Recommendation recommendation;
        private boolean ownWords;
        private boolean note;
        private boolean delegation;

        private void read(JsonParser parser, String field) throws IOException {
            switch (field) {
                case FIELD_PART_KEY -> partKey = StrictJson.string(parser, field);
                case FIELD_QUESTION_TEXT -> questionText = StrictJson.string(parser, field);
                case FIELD_DECISION_KIND -> decisionKind = decisionKind(StrictJson.string(parser, field));
                case FIELD_ANSWER_TYPE -> answerType = answerType(StrictJson.string(parser, field));
                case FIELD_OPTIONS -> options = readOptions(parser);
                case FIELD_VALUE_SCHEMA -> valueSchema = skipNull(parser) ? null : readValueSchema(parser);
                case FIELD_DEPENDS_ON -> dependsOn = skipNull(parser) ? null : readDependency(parser);
                case FIELD_RECOMMENDATION -> recommendation = skipNull(parser) ? null : readRecommendation(parser);
                case FIELD_OWN_WORDS -> ownWords = StrictJson.bool(parser, field);
                case FIELD_NOTE -> note = StrictJson.bool(parser, field);
                case FIELD_DELEGATION -> delegation = StrictJson.bool(parser, field);
                default -> throw StrictJson.undeclared(field);
            }
        }

        private DecisionPart toPart(@Nullable String questionId) {
            if (partKey != null && !PART_KEY.matcher(partKey).matches()) {
                throw StrictJson.unreadable("Not a part key: " + partKey);
            }
            var type = required(answerType, FIELD_ANSWER_TYPE);
            if (type == AnswerType.VALUE) {
                if (!options.isEmpty()) {
                    throw StrictJson.unreadable("A part of the answer type value offers no options");
                }
                if (recommendation != null) {
                    throw StrictJson.unreadable("A part of the answer type value carries no recommendation");
                }
            } else {
                if (options.size() < 2 || options.size() > 5) {
                    throw StrictJson.unreadable("A part of the answer type %s offers 2 to 5 options, not %d".formatted(
                            type.wireName(), options.size()));
                }
                if (recommendation == null) {
                    throw StrictJson.unreadable("A part of the answer type %s carries its recommendation".formatted(
                            type.wireName()));
                }
            }
            if (recommendation != null && options.stream().noneMatch(option -> option.branchKey()
                    .equals(recommendation.branchKey()))) {
                throw StrictJson.unreadable("the recommendation names an option the part does not offer");
            }
            return DecisionPart.builder()
                    .questionId(questionId)
                    .partKey(partKey)
                    .questionText(required(questionText, FIELD_QUESTION_TEXT))
                    .decisionKind(required(decisionKind, FIELD_DECISION_KIND))
                    .answerType(type)
                    .options(options)
                    .valueSchema(valueSchema)
                    .dependsOn(dependsOn)
                    .recommendation(recommendation)
                    .ownWords(ownWords)
                    .note(note)
                    .delegation(delegation)
                    .build();
        }

        private static DecisionKind decisionKind(String wireName) {
            return DecisionKind.fromWireName(wireName)
                    .orElseThrow(() -> StrictJson.unreadable("not a decision kind: " + wireName));
        }

        private static AnswerType answerType(String wireName) {
            return AnswerType.fromWireName(wireName)
                    .orElseThrow(() -> StrictJson.unreadable("not an answer type: " + wireName));
        }

        private static <T> T required(@Nullable T value, String name) {
            if (value == null) {
                throw StrictJson.unreadable("the part lacks '%s'".formatted(name));
            }
            return value;
        }

        private static boolean skipNull(JsonParser parser) {
            return parser.currentToken() == JsonToken.VALUE_NULL;
        }

        /** Reads the options array, refusing a sixth option before the rest of the array is parsed. */
        private static List<PartOption> readOptions(JsonParser parser) throws IOException {
            StrictJson.requireArray(parser, FIELD_OPTIONS);
            var options = new ArrayList<PartOption>();
            while (parser.nextToken() != JsonToken.END_ARRAY) {
                if (options.size() >= 5) {
                    throw StrictJson.unreadable("A part offers 2 to 5 options, not more than 5");
                }
                options.add(readOption(parser, FIELD_OPTIONS));
            }
            return List.copyOf(options);
        }

        private static PartOption readOption(JsonParser parser, String name) throws IOException {
            StrictJson.requireObject(parser, name);
            String branchKey = null;
            String label = null;
            String description = null;
            String consequences = null;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                switch (field) {
                    case FIELD_BRANCH_KEY -> branchKey = StrictJson.string(parser, field);
                    case FIELD_LABEL -> label = StrictJson.string(parser, field);
                    case FIELD_DESCRIPTION -> description = text(parser, field, 5, 240);
                    case FIELD_CONSEQUENCES -> consequences = text(parser, field, 5, 500);
                    case FIELD_PREVIEW -> preview(parser, field);
                    default -> throw StrictJson.undeclared(field);
                }
            }
            StrictJson.requireFields(seen, name, FIELD_BRANCH_KEY, FIELD_LABEL, FIELD_DESCRIPTION, FIELD_CONSEQUENCES);
            return new PartOption(Objects.requireNonNull(branchKey, FIELD_BRANCH_KEY),
                    Objects.requireNonNull(label, FIELD_LABEL), Objects.requireNonNull(description, FIELD_DESCRIPTION),
                    Objects.requireNonNull(consequences, FIELD_CONSEQUENCES));
        }

        /** A preview is a diff, a text or a {@code pm://} URI, at most 4000 characters, or {@code null}. */
        private static void preview(JsonParser parser, String field) throws IOException {
            if (parser.currentToken() == JsonToken.VALUE_NULL) {
                return;
            }
            text(parser, field, 0, 4000);
        }

        private static String text(JsonParser parser, String field, int min, int max) throws IOException {
            var value = StrictJson.string(parser, field);
            var length = value.codePointCount(0, value.length());
            if (length < min || length > max) {
                throw StrictJson.unreadable("'%s' has %d to %d characters, not %d".formatted(field, min, max, length));
            }
            return value;
        }

        private static ValueSchema readValueSchema(JsonParser parser) throws IOException {
            StrictJson.requireObject(parser, FIELD_VALUE_SCHEMA);
            String type = null;
            Long maxLength = null;
            Long minimum = null;
            Long maximum = null;
            List<String> keys = null;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                switch (field) {
                    case FIELD_TYPE -> type = StrictJson.string(parser, field);
                    case FIELD_MAX_LENGTH -> maxLength = StrictJson.integer(parser, field);
                    case FIELD_MINIMUM -> minimum = StrictJson.integer(parser, field);
                    case FIELD_MAXIMUM -> maximum = StrictJson.integer(parser, field);
                    case FIELD_KEYS -> keys = StrictJson.stringList(parser, field);
                    default -> throw StrictJson.undeclared(field);
                }
            }
            StrictJson.requireFields(seen, FIELD_VALUE_SCHEMA, FIELD_TYPE);
            return switch (required(type, FIELD_TYPE)) {
                case "text" -> new ValueSchema.Text(intOf(required(maxLength, FIELD_MAX_LENGTH), FIELD_MAX_LENGTH));
                case "integer" -> new ValueSchema.IntegerRange(
                        intOf(required(minimum, FIELD_MINIMUM), FIELD_MINIMUM),
                        intOf(required(maximum, FIELD_MAXIMUM), FIELD_MAXIMUM));
                case "key" -> new ValueSchema.ClosedKeys(required(keys, FIELD_KEYS));
                default -> throw StrictJson.unreadable("not a value schema type: " + type);
            };
        }

        /** A schema value is narrowed only when it is an integer of the Java range; anything else is refused. */
        private static int intOf(Long value, String field) {
            if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
                throw StrictJson.unreadable("'%s' lies outside the integer range: %d".formatted(field, value));
            }
            return value.intValue();
        }

        private static Recommendation readRecommendation(JsonParser parser) throws IOException {
            StrictJson.requireObject(parser, FIELD_RECOMMENDATION);
            String branchKey = null;
            Long confidence = null;
            String rationale = null;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                switch (field) {
                    case FIELD_BRANCH_KEY -> branchKey = StrictJson.string(parser, field);
                    case FIELD_CONFIDENCE -> confidence = StrictJson.integer(parser, field);
                    case FIELD_RATIONALE -> rationale = StrictJson.string(parser, field);
                    default -> throw StrictJson.undeclared(field);
                }
            }
            StrictJson.requireFields(seen, FIELD_RECOMMENDATION, FIELD_BRANCH_KEY, FIELD_CONFIDENCE, FIELD_RATIONALE);
            var value = required(confidence, FIELD_CONFIDENCE);
            if (value < 0 || value > 100) {
                throw StrictJson.unreadable("'%s' lies between 0 and 100: %d".formatted(FIELD_CONFIDENCE, value));
            }
            return new Recommendation(branchKey, value.intValue(), rationale);
        }

        private static Dependency readDependency(JsonParser parser) throws IOException {
            StrictJson.requireObject(parser, FIELD_DEPENDS_ON);
            String partKey = null;
            List<String> options = null;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                switch (field) {
                    case FIELD_PART_KEY -> partKey = StrictJson.string(parser, field);
                    case FIELD_OPTIONS -> options = StrictJson.stringList(parser, field);
                    default -> throw StrictJson.undeclared(field);
                }
            }
            StrictJson.requireFields(seen, FIELD_DEPENDS_ON, FIELD_PART_KEY, FIELD_OPTIONS);
            return new Dependency(Objects.requireNonNull(partKey, FIELD_PART_KEY),
                    Objects.requireNonNull(options, FIELD_OPTIONS));
        }
    }
}
