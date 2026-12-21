/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.ReviewParticipationRecord.Evidence;
import de.planmarshall.core.findings.ReviewParticipationRecord.Refusal;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterClass;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterProvenance;
import de.planmarshall.core.findings.ReviewParticipationRecord.ShaSource;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;

/**
 * Writes and reads the canonical JSON document of a {@link ReviewParticipationRecord} (PM-IMPL-2, Store Schemas §
 * Review Participation Record).
 * <p>
 * The writer produces one JSON object, UTF-8 encoded, with every member of the schema {@code ReviewParticipationRecord}
 * present and in schema order; an absent value is written as a JSON {@code null}. The reader accepts one JSON object
 * and nothing else: only the declared members, each at most once, the members the schema requires, each with its one
 * JSON type, every enumeration's declared wire names and an RFC 3339 instant with an offset (normalized to an
 * {@link Instant}). The nested {@code evidence} and {@code refusal} objects carry their members as the record type
 * requires them, which is stricter than the schema's optional nested properties. Whatever does not parse is refused
 * as an {@link IllegalArgumentException} naming what is wrong.
 * <p>
 * No schema validator is consulted at run time: this class is the strict codec, and the test-scope schema check pins it
 * to {@code review-participation.schema.json}.
 *
 * @since 0.1
 */
@UtilityClass
public class ReviewParticipationCodec {

    private static final JsonFactory JSON = new JsonFactory();

    private static final Pattern DATE_TIME = Pattern.compile(
            "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?(Z|[+-]\\d{2}:\\d{2})$");

    private static final String FIELD_FORMAT_VERSION = "format_version";
    private static final String FIELD_PR_NUMBER = "pr_number";
    private static final String FIELD_ROUND = "round";
    private static final String FIELD_BOT_KIND = "bot_kind";
    private static final String FIELD_STATE = "state";
    private static final String FIELD_ROSTER_CLASS = "roster_class";
    private static final String FIELD_ROSTER_PROVENANCE = "roster_provenance";
    private static final String FIELD_HEAD_AT_OBSERVATION = "head_at_observation";
    private static final String FIELD_COVERED_COMMIT_SHA = "covered_commit_sha";
    private static final String FIELD_SHA_SOURCE = "sha_source";
    private static final String FIELD_REVIEWER_LOGIN = "reviewer_login";
    private static final String FIELD_EVIDENCE = "evidence";
    private static final String FIELD_REFUSAL = "refusal";
    private static final String FIELD_OBSERVED_AT = "observed_at";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_OBJECT_ID = "object_id";
    private static final String FIELD_CREATED_AT = "created_at";
    private static final String FIELD_UPDATED_AT = "updated_at";
    private static final String FIELD_MODE = "mode";
    private static final String FIELD_BODY = "body";
    private static final String FIELD_ETA = "eta";
    private static final String FIELD_ETA_STATE = "eta_state";
    private static final String FIELD_CAP = "cap";
    private static final String FIELD_TIER = "tier";
    private static final String FIELD_ANSWERS_TRIGGER_ID = "answers_trigger_id";

    /** The members of the participation record, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_PR_NUMBER, FIELD_ROUND,
            FIELD_BOT_KIND, FIELD_STATE, FIELD_ROSTER_CLASS, FIELD_ROSTER_PROVENANCE, FIELD_HEAD_AT_OBSERVATION,
            FIELD_COVERED_COMMIT_SHA, FIELD_SHA_SOURCE, FIELD_REVIEWER_LOGIN, FIELD_EVIDENCE, FIELD_REFUSAL,
            FIELD_OBSERVED_AT);

    /** The members the schema requires at the top level. */
    public static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, FIELD_PR_NUMBER, FIELD_ROUND,
            FIELD_BOT_KIND, FIELD_STATE, FIELD_ROSTER_CLASS, FIELD_ROSTER_PROVENANCE, FIELD_HEAD_AT_OBSERVATION,
            FIELD_OBSERVED_AT);

    /**
     * @param participation the participation record to write
     * @return its canonical JSON document, UTF-8 encoded, without a trailing line break
     */
    public static byte[] write(ReviewParticipationRecord participation) {
        Objects.requireNonNull(participation, "participation");
        var out = new ByteArrayOutputStream();
        try (var generator = JSON.createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, participation.formatVersion());
            generator.writeNumberField(FIELD_PR_NUMBER, participation.prNumber());
            generator.writeNumberField(FIELD_ROUND, participation.round());
            generator.writeStringField(FIELD_BOT_KIND, participation.botKind());
            generator.writeStringField(FIELD_STATE, participation.state().wireName());
            generator.writeStringField(FIELD_ROSTER_CLASS, participation.rosterClass().wireName());
            generator.writeStringField(FIELD_ROSTER_PROVENANCE, participation.rosterProvenance().wireName());
            generator.writeStringField(FIELD_HEAD_AT_OBSERVATION, participation.headAtObservation());
            FindingCodec.writeNullableString(generator, FIELD_COVERED_COMMIT_SHA, participation.coveredCommitSha());
            writeNullableWire(generator, FIELD_SHA_SOURCE, participation.shaSource(), ShaSource::wireName);
            FindingCodec.writeNullableString(generator, FIELD_REVIEWER_LOGIN, participation.reviewerLogin());
            writeEvidence(generator, participation.evidence());
            writeRefusal(generator, participation.refusal());
            FindingCodec.writeInstant(generator, FIELD_OBSERVED_AT, participation.observedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Review participation record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param document a participation record, UTF-8 encoded
     * @return the record of the document
     * @throws IllegalArgumentException if the document does not have the one shape of a participation record or breaks
     *                                  one of its rules; the message names what is wrong
     */
    public static ReviewParticipationRecord read(byte[] document) {
        Objects.requireNonNull(document, "document");
        try (var parser = JSON.createParser(document)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw refused("the document must be a JSON object");
            }
            var participation = readRecord(parser);
            if (parser.nextToken() != null) {
                throw refused("content after the review participation record");
            }
            return participation;
        } catch (IOException e) {
            throw refused("the document is not JSON: " + describe(e), e);
        }
    }

    private static ReviewParticipationRecord readRecord(JsonParser parser) throws IOException {
        @Nullable Integer formatVersion = null;
        @Nullable Integer prNumber = null;
        @Nullable Integer round = null;
        @Nullable String botKind = null;
        @Nullable State state = null;
        @Nullable RosterClass rosterClass = null;
        @Nullable RosterProvenance rosterProvenance = null;
        @Nullable String headAtObservation = null;
        @Nullable String coveredCommitSha = null;
        @Nullable ShaSource shaSource = null;
        @Nullable String reviewerLogin = null;
        @Nullable Evidence evidence = null;
        @Nullable Refusal refusal = null;
        @Nullable Instant observedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = FindingCodec.nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> formatVersion = FindingCodec.integer(parser, field);
                case FIELD_PR_NUMBER -> prNumber = FindingCodec.integer(parser, field);
                case FIELD_ROUND -> round = FindingCodec.integer(parser, field);
                case FIELD_BOT_KIND -> botKind = FindingCodec.string(parser, field);
                case FIELD_STATE -> state = FindingCodec.wireValue(parser, field, State::fromWireName);
                case FIELD_ROSTER_CLASS -> rosterClass = FindingCodec.wireValue(parser, field,
                        RosterClass::fromWireName);
                case FIELD_ROSTER_PROVENANCE -> rosterProvenance = FindingCodec.wireValue(parser, field,
                        RosterProvenance::fromWireName);
                case FIELD_HEAD_AT_OBSERVATION -> headAtObservation = FindingCodec.string(parser, field);
                case FIELD_COVERED_COMMIT_SHA -> coveredCommitSha = FindingCodec.nullableString(parser, field)
                        .orElse(null);
                case FIELD_SHA_SOURCE -> shaSource = nullableWireValue(parser, field, ShaSource::fromWireName)
                        .orElse(null);
                case FIELD_REVIEWER_LOGIN -> reviewerLogin = FindingCodec.nullableString(parser, field).orElse(null);
                case FIELD_EVIDENCE -> evidence = nullable(parser, field, ReviewParticipationCodec::readEvidence)
                        .orElse(null);
                case FIELD_REFUSAL -> refusal = nullable(parser, field, ReviewParticipationCodec::readRefusal)
                        .orElse(null);
                case FIELD_OBSERVED_AT -> observedAt = FindingCodec.instant(parser, field);
                default -> throw FindingCodec.undeclared(field);
            }
        }
        FindingCodec.requireFields(seen, "review participation record", REQUIRED.toArray(String[]::new));
        if (formatVersion == null || formatVersion != ReviewParticipationRecord.FORMAT_VERSION) {
            throw refused("'format_version' must be %d, not %s"
                    .formatted(ReviewParticipationRecord.FORMAT_VERSION, formatVersion));
        }
        try {
            return ReviewParticipationRecord.builder().formatVersion(formatVersion).prNumber(prNumber).round(round)
                    .botKind(botKind).state(state).rosterClass(rosterClass).rosterProvenance(rosterProvenance)
                    .headAtObservation(headAtObservation).coveredCommitSha(coveredCommitSha).shaSource(shaSource)
                    .reviewerLogin(reviewerLogin).evidence(evidence).refusal(refusal).observedAt(observedAt).build();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw refused("the review participation record breaks a rule: " + e.getMessage(), e);
        }
    }

    private static Evidence readEvidence(JsonParser parser, String name) throws IOException {
        FindingCodec.requireObject(parser, name);
        Evidence.@Nullable Kind kind = null;
        @Nullable String objectId = null;
        @Nullable Instant createdAt = null;
        @Nullable Instant updatedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = FindingCodec.nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = FindingCodec.wireValue(parser, field, Evidence.Kind::fromWireName);
                case FIELD_OBJECT_ID -> objectId = FindingCodec.string(parser, field);
                case FIELD_CREATED_AT -> createdAt = FindingCodec.instant(parser, field);
                case FIELD_UPDATED_AT -> updatedAt = instantOrNull(parser, field).orElse(null);
                default -> throw FindingCodec.undeclared(field);
            }
        }
        FindingCodec.requireFields(seen, name, FIELD_KIND, FIELD_OBJECT_ID, FIELD_CREATED_AT);
        return new Evidence(kind, objectId, createdAt, updatedAt);
    }

    private static Refusal readRefusal(JsonParser parser, String name) throws IOException {
        FindingCodec.requireObject(parser, name);
        Refusal.@Nullable Mode mode = null;
        @Nullable String body = null;
        @Nullable Instant observedAt = null;
        @Nullable Instant eta = null;
        Refusal.@Nullable EtaState etaState = null;
        @Nullable String cap = null;
        @Nullable String tier = null;
        @Nullable String answersTriggerId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = FindingCodec.nextField(parser, seen);
            switch (field) {
                case FIELD_MODE -> mode = FindingCodec.wireValue(parser, field, Refusal.Mode::fromWireName);
                case FIELD_BODY -> body = FindingCodec.string(parser, field);
                case FIELD_OBSERVED_AT -> observedAt = FindingCodec.instant(parser, field);
                case FIELD_ETA -> eta = instantOrNull(parser, field).orElse(null);
                case FIELD_ETA_STATE -> etaState = FindingCodec.wireValue(parser, field,
                        Refusal.EtaState::fromWireName);
                case FIELD_CAP -> cap = FindingCodec.nullableString(parser, field).orElse(null);
                case FIELD_TIER -> tier = FindingCodec.nullableString(parser, field).orElse(null);
                case FIELD_ANSWERS_TRIGGER_ID -> answersTriggerId = FindingCodec.nullableString(parser, field)
                        .orElse(null);
                default -> throw FindingCodec.undeclared(field);
            }
        }
        FindingCodec.requireFields(seen, name, FIELD_MODE, FIELD_BODY, FIELD_OBSERVED_AT, FIELD_ETA_STATE);
        return new Refusal(mode, body, observedAt, eta, etaState, cap, tier, answersTriggerId);
    }

    private static void writeEvidence(JsonGenerator generator, @Nullable Evidence evidence) throws IOException {
        if (evidence == null) {
            generator.writeNullField(FIELD_EVIDENCE);
            return;
        }
        generator.writeObjectFieldStart(FIELD_EVIDENCE);
        generator.writeStringField(FIELD_KIND, evidence.kind().wireName());
        generator.writeStringField(FIELD_OBJECT_ID, evidence.objectId());
        FindingCodec.writeInstant(generator, FIELD_CREATED_AT, evidence.createdAt());
        writeNullableInstant(generator, FIELD_UPDATED_AT, evidence.updatedAt());
        generator.writeEndObject();
    }

    private static void writeRefusal(JsonGenerator generator, @Nullable Refusal refusal) throws IOException {
        if (refusal == null) {
            generator.writeNullField(FIELD_REFUSAL);
            return;
        }
        generator.writeObjectFieldStart(FIELD_REFUSAL);
        generator.writeStringField(FIELD_MODE, refusal.mode().wireName());
        generator.writeStringField(FIELD_BODY, refusal.body());
        FindingCodec.writeInstant(generator, FIELD_OBSERVED_AT, refusal.observedAt());
        writeNullableInstant(generator, FIELD_ETA, refusal.eta());
        generator.writeStringField(FIELD_ETA_STATE, refusal.etaState().wireName());
        FindingCodec.writeNullableString(generator, FIELD_CAP, refusal.cap());
        FindingCodec.writeNullableString(generator, FIELD_TIER, refusal.tier());
        FindingCodec.writeNullableString(generator, FIELD_ANSWERS_TRIGGER_ID, refusal.answersTriggerId());
        generator.writeEndObject();
    }

    private static void writeNullableInstant(JsonGenerator generator, String field, @Nullable Instant value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            FindingCodec.writeInstant(generator, field, value);
        }
    }

    private static <E> void writeNullableWire(JsonGenerator generator, String field, @Nullable E value,
            Function<E, String> wireName) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, wireName.apply(value));
        }
    }

    private static <E> Optional<E> nullableWireValue(JsonParser parser, String field,
            Function<String, Optional<E>> lookup) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        return Optional.of(FindingCodec.wireValue(parser, field, lookup));
    }

    private static Optional<Instant> instantOrNull(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        var text = FindingCodec.string(parser, field);
        if (!DATE_TIME.matcher(text).matches()) {
            throw refused("'%s' is not in the schema's date-time shape: %s".formatted(field, text));
        }
        try {
            return Optional.of(OffsetDateTime.parse(text).toInstant());
        } catch (DateTimeException e) {
            throw refused("'%s' is not an instant: %s".formatted(field, text), e);
        }
    }

    private static <T> Optional<T> nullable(JsonParser parser, String name, Reader<T> reader) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        return Optional.of(reader.read(parser, name));
    }

    private static IllegalArgumentException refused(String detail) {
        return new IllegalArgumentException("Review participation record refused: " + detail);
    }

    private static IllegalArgumentException refused(String detail, Throwable cause) {
        return new IllegalArgumentException("Review participation record refused: " + detail, cause);
    }

    private static String describe(IOException e) {
        if (e instanceof JsonProcessingException malformed && malformed.getLocation() != null) {
            return malformed.getOriginalMessage() + " (line " + malformed.getLocation().getLineNr() + ", column "
                    + malformed.getLocation().getColumnNr() + ")";
        }
        return String.valueOf(e.getMessage());
    }

    /** Reads one nested object of the record. */
    @FunctionalInterface
    private interface Reader<T> {

        /**
         * @param parser the parser, positioned on the value
         * @param name   the name of the member in a refusal
         * @return the value
         * @throws IOException if the document does not parse as JSON
         */
        T read(JsonParser parser, String name) throws IOException;
    }
}
