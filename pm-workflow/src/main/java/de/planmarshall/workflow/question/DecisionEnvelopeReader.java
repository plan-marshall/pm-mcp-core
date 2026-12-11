/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.question;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPartReader;
import de.planmarshall.core.store.QuestionRecord.Reversibility;

/**
 * Reads the decision envelope a worker supplies (Model Work Specification, The Decision Structure; the schema
 * {@code decision-envelope-v1.schema.json} of this package) and refuses a payload that carries a server-owned field.
 * <p>
 * The server owns the question id, the class, the origin, the source entity, the asking role and the phase, the
 * question set, the plan task, the revision and the decision id — and what the decision blocks, which is no stored field
 * at all but derived on every read. A payload that carries one of them is refused with {@code invalid_link_args}, the
 * code the model's submit is refused with. The refusal of {@code blocks} is therefore a refusal of the payload, not a
 * member of the envelope: the envelope has no such member, and the value is derived from the scope's runnable work.
 * <p>
 * The parts are read through {@link DecisionPartReader}, so a part the worker supplied is the same shape the store reads
 * once the server persisted it.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionEnvelopeReader {

    /** The error code of a payload the server refuses: an argument of the worker's submit. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    private static final String ENVELOPE = "decision envelope";

    /** The most evidence entries a decision carries. */
    private static final int MAX_EVIDENCE = 20;
    /** The most characters of one evidence URI. */
    private static final int MAX_EVIDENCE_LENGTH = 512;
    /** The most parts a decision carries. */
    private static final int MAX_PARTS = 6;

    /** The message of an envelope that lacks a member the schema requires. */
    private static final String LACKS_FIELD = "the payload lacks the field '%s'";

    private static final String FIELD_TITLE = "title";
    private static final String FIELD_HEADER = "header";
    private static final String FIELD_DESCRIPTION = "description";
    private static final String FIELD_EVIDENCE = "evidence";
    private static final String FIELD_REVERSIBILITY = "reversibility";
    private static final String FIELD_REVISITS = "revisits";
    private static final String FIELD_PARTS = "parts";

    /** The fields the server assigns, and what the decision blocks, which is derived and never supplied. */
    private static final Set<String> SERVER_OWNED = Set.of("question_id", "class", "origin", "source_entity",
            "asking_role", "phase", "question_set", "plan_task_id", "revision", "decision_id", "at", "blocks");

    /**
     * What a read of the envelope found.
     *
     * @since 0.1
     */
    public sealed interface EnvelopeRead permits Read, Refused {

        /** @return the envelope, when it was read */
        java.util.Optional<DecisionEnvelope> envelope();

        /** @return the refusal code, when the payload was refused */
        java.util.Optional<String> code();

        /** @return what the refusal says, when the payload was refused */
        java.util.Optional<String> detail();
    }

    /**
     * @param value the envelope
     * @since 0.1
     */
    public record Read(DecisionEnvelope value) implements EnvelopeRead {

        /** @throws NullPointerException if the envelope is {@code null} */
        public Read {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public java.util.Optional<DecisionEnvelope> envelope() {
            return java.util.Optional.of(value);
        }

        @Override
        public java.util.Optional<String> code() {
            return java.util.Optional.empty();
        }

        @Override
        public java.util.Optional<String> detail() {
            return java.util.Optional.empty();
        }
    }

    /**
     * @param message what the refusal says
     * @since 0.1
     */
    public record Refused(String message) implements EnvelopeRead {

        /** @throws NullPointerException if the message is {@code null} */
        public Refused {
            Objects.requireNonNull(message, "message");
        }

        @Override
        public java.util.Optional<DecisionEnvelope> envelope() {
            return java.util.Optional.empty();
        }

        @Override
        public java.util.Optional<String> code() {
            return java.util.Optional.of(INVALID_LINK_ARGS);
        }

        @Override
        public java.util.Optional<String> detail() {
            return java.util.Optional.of(message);
        }
    }

    /**
     * The decision envelope a worker supplies: what the decision is, and its parts.
     *
     * @param title         the title, 3 to 80 characters
     * @param header        the header, at most 200 characters
     * @param description   why the decision is needed now, 10 to 4000 characters
     * @param evidence      the {@code pm://} URIs the decision rests on
     * @param reversibility how reversible the decision is
     * @param revisits      the standing decision the decision reopens; {@code null} if it reopens none
     * @param parts         the parts, at least one
     * @since 0.1
     */
    @Builder
    public record DecisionEnvelope(String title, String header, String description, List<String> evidence,
    Reversibility reversibility, @Nullable String revisits, List<DecisionPart> parts) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public DecisionEnvelope {
            Objects.requireNonNull(title, FIELD_TITLE);
            Objects.requireNonNull(header, FIELD_HEADER);
            Objects.requireNonNull(description, FIELD_DESCRIPTION);
            evidence = List.copyOf(evidence);
            Objects.requireNonNull(reversibility, FIELD_REVERSIBILITY);
            parts = List.copyOf(parts);
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("A decision has at least one part");
            }
        }
    }

    /**
     * @param document the model-supplied decision envelope, one JSON object
     * @return the envelope, or the refusal of the payload
     */
    public static EnvelopeRead read(String document) {
        Objects.requireNonNull(document, "document");
        try (var parser = new JsonFactory().createParser(document)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return refused(ENVELOPE + " is one JSON object");
            }
            var members = new Members();
            var refusal = readMembers(parser, members);
            if (refusal.isPresent()) {
                return refusal.get();
            }
            members.require();
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException(ENVELOPE + " is one JSON object, nothing after it");
            }
            return new Read(members.envelope());
        } catch (IOException | IllegalArgumentException | NullPointerException e) {
            return refused(e.getMessage() == null ? ENVELOPE + " cannot be read" : e.getMessage());
        }
    }

    /** Reads the members of the envelope, or the refusal of the first the payload may not carry. */
    private static Optional<Refused> readMembers(JsonParser parser, Members members) throws IOException {
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = Objects.requireNonNull(parser.currentName(), "field");
            var refusal = refuseField(field, seen);
            if (refusal.isPresent()) {
                return refusal;
            }
            parser.nextToken();
            members.read(parser, field);
        }
        return Optional.empty();
    }

    private static Optional<Refused> refuseField(String field, Set<String> seen) {
        if (!seen.add(field)) {
            return Optional.of(refused("the field '%s' occurs twice".formatted(field)));
        }
        if (SERVER_OWNED.contains(field)) {
            return Optional.of(refused("the payload carries the server-owned field '%s'".formatted(field)));
        }
        return Optional.empty();
    }

    /** The members of the envelope as the payload supplies them, and their shape. */
    private static final class Members {

        private @Nullable String title;
        private @Nullable String header;
        private @Nullable String description;
        private List<String> evidence = new ArrayList<>();
        private boolean evidenceSupplied;
        private @Nullable Reversibility reversibility;
        private @Nullable String revisits;
        private final List<DecisionPart> parts = new ArrayList<>();

        private void read(JsonParser parser, String field) throws IOException {
            switch (field) {
                case FIELD_TITLE -> title = text(parser, field, 3, 80);
                case FIELD_HEADER -> header = text(parser, field, 3, 200);
                case FIELD_DESCRIPTION -> description = text(parser, field, 10, 4000);
                case FIELD_EVIDENCE -> evidence = evidence(parser, field);
                case FIELD_REVERSIBILITY -> reversibility = reversibility(text(parser, field, 1,
                        Integer.MAX_VALUE));
                case FIELD_REVISITS -> revisits = parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : revisits(text(parser, field, 6, 11));
                case FIELD_PARTS -> parts.addAll(readParts(parser));
                default -> throw new IllegalArgumentException("the payload carries no field '%s'".formatted(field));
            }
        }

        private List<String> evidence(JsonParser parser, String field) throws IOException {
            var supplied = stringList(parser, field);
            if (supplied.size() > MAX_EVIDENCE) {
                throw new IllegalArgumentException("'%s' has at most %d entries, not %d".formatted(field, MAX_EVIDENCE,
                        supplied.size()));
            }
            for (var uri : supplied) {
                if (!uri.startsWith("pm://")) {
                    throw new IllegalArgumentException("evidence is a pm:// URI, not " + uri);
                }
                if (uri.length() > MAX_EVIDENCE_LENGTH) {
                    throw new IllegalArgumentException("evidence has at most %d characters".formatted(
                            MAX_EVIDENCE_LENGTH));
                }
            }
            evidenceSupplied = true;
            return supplied;
        }

        private void require() {
            requireMember(title, FIELD_TITLE);
            requireMember(header, FIELD_HEADER);
            requireMember(description, FIELD_DESCRIPTION);
            requireMember(reversibility, FIELD_REVERSIBILITY);
            if (!evidenceSupplied) {
                throw new IllegalArgumentException(LACKS_FIELD.formatted(FIELD_EVIDENCE));
            }
            if (parts.isEmpty() || parts.size() > MAX_PARTS) {
                throw new IllegalArgumentException(LACKS_FIELD.formatted(FIELD_PARTS));
            }
        }

        private DecisionEnvelope envelope() {
            return new DecisionEnvelope(title, header, description, evidence, reversibility, revisits, parts);
        }

        private static List<DecisionPart> readParts(JsonParser parser) throws IOException {
            if (parser.currentToken() != JsonToken.START_ARRAY) {
                throw new IllegalArgumentException("'parts' is an array of question envelopes");
            }
            var parts = new ArrayList<DecisionPart>();
            while (parser.nextToken() != JsonToken.END_ARRAY) {
                if (parser.currentToken() != JsonToken.START_OBJECT) {
                    throw new IllegalArgumentException("a part of a decision is one JSON object");
                }
                parts.add(DecisionPartReader.read(null, parser));
            }
            return parts;
        }

        private static List<String> stringList(JsonParser parser, String field) throws IOException {
            if (parser.currentToken() != JsonToken.START_ARRAY) {
                throw new IllegalArgumentException("'%s' is an array of texts".formatted(field));
            }
            var values = new ArrayList<String>();
            while (parser.nextToken() != JsonToken.END_ARRAY) {
                if (parser.currentToken() != JsonToken.VALUE_STRING) {
                    throw new IllegalArgumentException("'%s' holds texts".formatted(field));
                }
                values.add(parser.getText());
            }
            return values;
        }

        private static String text(JsonParser parser, String field, int min, int max) throws IOException {
            if (parser.currentToken() != JsonToken.VALUE_STRING) {
                throw new IllegalArgumentException("'%s' is a text".formatted(field));
            }
            var value = parser.getText();
            var length = value.codePointCount(0, value.length());
            if (length < min || length > max) {
                throw new IllegalArgumentException(
                        "'%s' has %d to %d characters, not %d".formatted(field, min, max, length));
            }
            return value;
        }

        /** The standing decision a decision reopens is named by its decision id, {@code D-} and 4 to 7 digits. */
        private static String revisits(String value) {
            if (!value.matches("D-\\d{4,7}")) {
                throw new IllegalArgumentException("Not a decision id (D- and 4 to 7 digits): " + value);
            }
            return value;
        }

        private static Reversibility reversibility(String wireName) {
            return switch (wireName) {
                case "reversible" -> Reversibility.REVERSIBLE;
                case "costly" -> Reversibility.COSTLY;
                case "irreversible" -> Reversibility.IRREVERSIBLE;
                default -> throw new IllegalArgumentException("not a reversibility: " + wireName);
            };
        }

        private static void requireMember(@Nullable Object value, String field) {
            if (value == null) {
                throw new IllegalArgumentException(LACKS_FIELD.formatted(field));
            }
        }
    }

    private static Refused refused(String detail) {
        return new Refused(detail);
    }
}
