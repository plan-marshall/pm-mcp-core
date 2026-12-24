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

import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.bool;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionRecord.AnswerKind;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Channel;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Event;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Measurement.Comparator;
import de.planmarshall.core.store.DecisionRecord.Measurement.Source;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.DecisionVote.Outcome;

/**
 * Reads and writes one decision record line of {@code decision-log.jsonl} (Store Schemas § Decision Log).
 * <p>
 * The reader is strict: the current format version first, then only the declared members, each at most once, with the
 * schema's JSON type and closed values. A member of the other form is refused, a missing required member is refused
 * naming it, and a value outside a closed set or a grammar is refused naming the value. The writer writes the members
 * of the record's form in schema order.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionRecordCodec {

    private static final String FIELD_EVENT = "event";
    private static final String FIELD_DECISION_ID = "decision_id";
    private static final String FIELD_DECLARATION_DIGEST = "declaration_digest";
    private static final String FIELD_DECISION_POINT = "decision_point";
    private static final String FIELD_STATE_ID = "state_id";
    private static final String FIELD_SUBJECT = "subject";
    private static final String FIELD_DECISION_KIND = "decision_kind";
    private static final String FIELD_DECIDER = "decider";
    private static final String FIELD_EVIDENCE = "evidence";
    private static final String FIELD_OPTIONS = "options";
    private static final String FIELD_CONFIDENCE = "confidence";
    private static final String FIELD_MEASUREMENTS = "measurements";
    private static final String FIELD_CHOICE = "choice";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_RATIONALE = "rationale";
    private static final String FIELD_HEAD_SHA = "head_sha";
    private static final String FIELD_FOLLOWS = "follows";
    private static final String FIELD_CAUSE = "cause";
    private static final String FIELD_REF = "ref";
    private static final String FIELD_AT = "at";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_REF_SUBJECT = "ref";
    private static final String FIELD_FACTS_DIGEST = "facts_digest";
    private static final String FIELD_URIS = "uris";
    private static final String FIELD_NAME = "name";
    private static final String FIELD_VALUE = "value";
    private static final String FIELD_COMPARATOR = "comparator";
    private static final String FIELD_THRESHOLD = "threshold";
    private static final String FIELD_SOURCE = "source";
    private static final String FIELD_KEY = "key";
    private static final String FIELD_UNIT_DIGEST = "unit_digest";
    private static final String FIELD_RULE = "rule";
    private static final String FIELD_ROLE = "role";
    private static final String FIELD_HARNESS = "harness";
    private static final String FIELD_MODEL = "model";
    private static final String FIELD_EFFORT = "effort";
    private static final String FIELD_QUEUE_TASK_ID = "queue_task_id";
    private static final String FIELD_VOTES = "votes";
    private static final String FIELD_CHANNEL = "channel";
    private static final String FIELD_DEVICE_ID = "device_id";
    private static final String FIELD_ANSWER = "answer";
    private static final String FIELD_AFTER_CHAT = "after_chat";
    private static final String FIELD_CHAT_ID = "chat_id";
    private static final String FIELD_TURN_ID = "turn_id";

    /** The members of a set {@code after_chat}, in the order of the schema; both are required. */
    public static final List<String> AFTER_CHAT_MEMBERS = List.of(FIELD_CHAT_ID, FIELD_TURN_ID);
    private static final String FIELD_WAIVER_ID = "waiver_id";
    private static final String FIELD_ASKER = "asker";
    private static final String FIELD_TASK_OUTCOME = "task_outcome";
    private static final String FIELD_BRANCH_KEY = "branch_key";

    /**
     * @param decisionRecord the decision record
     * @return the line, UTF-8 encoded, without a trailing newline
     */
    public static byte[] write(DecisionRecord decisionRecord) {
        Objects.requireNonNull(decisionRecord, "decisionRecord");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(StrictJson.FIELD_FORMAT_VERSION, DecisionRecord.FORMAT_VERSION);
            generator.writeStringField(FIELD_EVENT, decisionRecord.event().wireName());
            generator.writeStringField(FIELD_DECISION_ID, decisionRecord.decisionId());
            writeNullableString(generator, FIELD_DECLARATION_DIGEST, decisionRecord.declarationDigest());
            if (decisionRecord.event() == Event.DECIDED) {
                generator.writeStringField(FIELD_DECISION_POINT, decisionRecord.decisionPoint());
                generator.writeStringField(FIELD_STATE_ID, decisionRecord.stateId());
                writeSubject(generator, decisionRecord.subject());
                generator.writeStringField(FIELD_DECISION_KIND, decisionRecord.decisionKind().wireName());
                writeDecider(generator, decisionRecord.decider());
                writeEvidence(generator, decisionRecord.evidence());
                if (decisionRecord.options() == null) {
                    generator.writeNullField(FIELD_OPTIONS);
                } else {
                    generator.writeArrayFieldStart(FIELD_OPTIONS);
                    for (var option : decisionRecord.options()) {
                        generator.writeString(option);
                    }
                    generator.writeEndArray();
                }
                writeNullableNumber(generator, FIELD_CONFIDENCE,
                        decisionRecord.confidence() == null ? null
                                : BigDecimal.valueOf(decisionRecord.confidence()));
                writeMeasurements(generator, decisionRecord.measurements());
                writeNullableString(generator, FIELD_CHOICE, decisionRecord.choice());
                writeNullableString(generator, FIELD_REASON, decisionRecord.reason());
                writeNullableString(generator, FIELD_RATIONALE, decisionRecord.rationale());
                writeNullableString(generator, FIELD_HEAD_SHA, decisionRecord.headSha());
                writeNullableString(generator, FIELD_FOLLOWS, decisionRecord.follows());
            } else {
                writeDecider(generator, decisionRecord.decider());
                writeNullableString(generator, FIELD_CHOICE, decisionRecord.choice());
                writeNullableString(generator, FIELD_REASON, decisionRecord.reason());
                writeNullableString(generator, FIELD_RATIONALE, decisionRecord.rationale());
                generator.writeStringField(FIELD_CAUSE, decisionRecord.cause().wireName());
                writeNullableString(generator, FIELD_REF, decisionRecord.ref());
            }
            writeInstant(generator, FIELD_AT, decisionRecord.at());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Decision record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the store file the line was read from, named by a refusal
     * @param document one decision record line, UTF-8 encoded
     * @return the record the line holds
     * @throws StoreRefusal if the line declares another format version, a member outside the schema or another
     *                      violation of the record's contract
     */
    public static DecisionRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, DecisionRecord.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(e.getMessage(), e);
            }
        });
    }

    private static void writeSubject(JsonGenerator generator, Subject subject) throws IOException {
        generator.writeObjectFieldStart(FIELD_SUBJECT);
        generator.writeStringField(FIELD_KIND, subject.kind().wireName());
        writeNullableString(generator, FIELD_REF_SUBJECT, subject.ref());
        generator.writeEndObject();
    }

    private static void writeEvidence(JsonGenerator generator, Evidence evidence) throws IOException {
        generator.writeObjectFieldStart(FIELD_EVIDENCE);
        writeNullableString(generator, FIELD_FACTS_DIGEST, evidence.factsDigest());
        generator.writeArrayFieldStart(FIELD_URIS);
        for (var uri : evidence.uris()) {
            generator.writeString(uri);
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeMeasurements(JsonGenerator generator, List<Measurement> measurements)
            throws IOException {
        generator.writeArrayFieldStart(FIELD_MEASUREMENTS);
        for (var measurement : measurements) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_NAME, measurement.name());
            generator.writeNumberField(FIELD_VALUE, measurement.value());
            writeNullableEnum(generator, FIELD_COMPARATOR,
                    measurement.comparator() == null ? null : measurement.comparator().wireName());
            writeNullableNumber(generator, FIELD_THRESHOLD, measurement.threshold());
            writeNullableEnum(generator, FIELD_SOURCE,
                    measurement.source() == null ? null : measurement.source().wireName());
            writeNullableString(generator, FIELD_KEY, measurement.key());
            writeNullableString(generator, FIELD_UNIT_DIGEST, measurement.unitDigest());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeDecider(JsonGenerator generator, Decider decider) throws IOException {
        generator.writeObjectFieldStart(FIELD_DECIDER);
        generator.writeStringField(FIELD_KIND, decider.kind().wireName());
        writeNullableString(generator, FIELD_RULE, decider.rule());
        writeNullableString(generator, FIELD_ROLE, decider.role());
        writeNullableString(generator, FIELD_HARNESS, decider.harness());
        writeNullableString(generator, FIELD_MODEL, decider.model());
        writeNullableString(generator, FIELD_EFFORT, decider.effort());
        writeNullableString(generator, FIELD_QUEUE_TASK_ID, decider.queueTaskId());
        if (decider.votes() != null) {
            generator.writeArrayFieldStart(FIELD_VOTES);
            for (var vote : decider.votes()) {
                writeVote(generator, vote);
            }
            generator.writeEndArray();
        }
        writeNullableEnum(generator, FIELD_CHANNEL,
                decider.channel() == null ? null : decider.channel().wireName());
        writeNullableString(generator, FIELD_DEVICE_ID, decider.deviceId());
        writeNullableEnum(generator, FIELD_ANSWER,
                decider.answer() == null ? null : decider.answer().wireName());
        writeAfterChat(generator, decider.afterChat());
        writeNullableString(generator, FIELD_WAIVER_ID, decider.waiverId());
        generator.writeEndObject();
    }

    private static void writeVote(JsonGenerator generator, DecisionVote vote) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FIELD_ROLE, vote.role());
        generator.writeBooleanField(FIELD_ASKER, vote.asker());
        writeNullableString(generator, FIELD_HARNESS, vote.harness());
        writeNullableString(generator, FIELD_MODEL, vote.model());
        writeNullableString(generator, FIELD_QUEUE_TASK_ID, vote.queueTaskId());
        writeNullableEnum(generator, FIELD_TASK_OUTCOME,
                vote.taskOutcome() == null ? null : vote.taskOutcome().wireName());
        writeNullableString(generator, FIELD_BRANCH_KEY, vote.branchKey());
        writeNullableNumber(generator, FIELD_CONFIDENCE,
                vote.confidence() == null ? null : BigDecimal.valueOf(vote.confidence()));
        writeNullableString(generator, FIELD_RATIONALE, vote.rationale());
        generator.writeEndObject();
    }

    private static void writeNullableString(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    private static void writeNullableEnum(JsonGenerator generator, String field, @Nullable String wireName)
            throws IOException {
        writeNullableString(generator, field, wireName);
    }

    private static void writeNullableNumber(JsonGenerator generator, String field, @Nullable BigDecimal value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeNumberField(field, value);
        }
    }

    private static void writeAfterChat(JsonGenerator generator, QuestionRecord.@Nullable ChatReference chat)
            throws IOException {
        if (chat == null) {
            generator.writeNullField(FIELD_AFTER_CHAT);
            return;
        }
        generator.writeObjectFieldStart(FIELD_AFTER_CHAT);
        generator.writeStringField(FIELD_CHAT_ID, chat.chatId());
        writeNullableString(generator, FIELD_TURN_ID, chat.turnId());
        generator.writeEndObject();
    }

    /**
     * Reads {@code after_chat}: {@code null}, or the closed object of the chat and the turn. The member's former
     * boolean form is refused, as every other value is (PM-WF-24; the format version stays 1 and there is no shim).
     */
    private static Optional<QuestionRecord.ChatReference> readAfterChat(JsonParser parser) throws IOException {
        if (isNull(parser)) {
            return Optional.empty();
        }
        requireObject(parser, FIELD_AFTER_CHAT);
        String chatId = null;
        String turnId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_CHAT_ID -> chatId = string(parser, field);
                case FIELD_TURN_ID -> turnId = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_AFTER_CHAT, FIELD_CHAT_ID, FIELD_TURN_ID);
        try {
            return Optional.of(
                    new QuestionRecord.ChatReference(Objects.requireNonNull(chatId, FIELD_CHAT_ID), turnId));
        } catch (IllegalArgumentException e) {
            throw unreadable("'after_chat' names no chat and turn: " + e.getMessage(), e);
        }
    }

    @SuppressWarnings("java:S3776") // one case per schema member, in schema order, by design
    private static DecisionRecord readDocument(JsonParser parser) throws IOException {
        @Nullable Event event = null;
        @Nullable String decisionId = null;
        @Nullable String declarationDigest = null;
        @Nullable String decisionPoint = null;
        @Nullable String stateId = null;
        @Nullable Subject subject = null;
        @Nullable DecisionKind decisionKind = null;
        @Nullable Decider decider = null;
        @Nullable Evidence evidence = null;
        @Nullable List<String> options = null;
        @Nullable Integer confidence = null;
        @Nullable List<Measurement> measurements = null;
        @Nullable String choice = null;
        @Nullable String reason = null;
        @Nullable String rationale = null;
        @Nullable String headSha = null;
        @Nullable String follows = null;
        @Nullable Cause cause = null;
        @Nullable String ref = null;
        @Nullable Instant at = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case StrictJson.FIELD_FORMAT_VERSION -> parser.skipChildren();
                case FIELD_EVENT -> event = enumValue(field, string(parser, field), Event::fromWireName);
                case FIELD_DECISION_ID -> decisionId = string(parser, field);
                case FIELD_DECLARATION_DIGEST -> declarationDigest = nullableString(parser, field).orElse(null);
                case FIELD_DECISION_POINT -> decisionPoint = string(parser, field);
                case FIELD_STATE_ID -> stateId = string(parser, field);
                case FIELD_SUBJECT -> subject = readSubject(parser, field);
                case FIELD_DECISION_KIND -> {
                    var raw = string(parser, field);
                    decisionKind = enumValue(field, raw, DecisionKind::fromWireName);
                }
                case FIELD_DECIDER -> decider = readDecider(parser, field);
                case FIELD_EVIDENCE -> evidence = readEvidence(parser, field);
                case FIELD_OPTIONS -> options = isNull(parser) ? null : stringList(parser, field);
                case FIELD_CONFIDENCE -> confidence = isNull(parser) ? null : intOf(integer(parser, field), field);
                case FIELD_MEASUREMENTS -> measurements = array(parser, field, DecisionRecordCodec::readMeasurement);
                case FIELD_CHOICE -> choice = nullableString(parser, field).orElse(null);
                case FIELD_REASON -> reason = nullableString(parser, field).orElse(null);
                case FIELD_RATIONALE -> rationale = nullableString(parser, field).orElse(null);
                case FIELD_HEAD_SHA -> headSha = nullableString(parser, field).orElse(null);
                case FIELD_FOLLOWS -> follows = nullableString(parser, field).orElse(null);
                case FIELD_CAUSE -> {
                    var raw = string(parser, field);
                    cause = enumValue(field, raw, Cause::fromWireName);
                }
                case FIELD_REF -> ref = nullableString(parser, field).orElse(null);
                case FIELD_AT -> at = StrictJson.instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "document", FIELD_EVENT, FIELD_DECISION_ID, FIELD_AT);
        if (event == Event.DECIDED) {
            for (var member : List.of(FIELD_CAUSE, FIELD_REF)) {
                if (seen.contains(member)) {
                    throw unreadable("'%s' is a member of a corrected record".formatted(member));
                }
            }
            requireFields(seen, "decided record", FIELD_DECIDER, FIELD_DECISION_POINT, FIELD_STATE_ID,
                    FIELD_SUBJECT, FIELD_DECISION_KIND, FIELD_EVIDENCE, FIELD_OPTIONS, FIELD_CONFIDENCE,
                    FIELD_MEASUREMENTS, FIELD_CHOICE, FIELD_REASON, FIELD_RATIONALE, FIELD_HEAD_SHA, FIELD_FOLLOWS);
        } else {
            for (var member : DecisionRecord.DECIDED_ONLY) {
                if (seen.contains(member)) {
                    throw unreadable("'%s' is a member of a decided record".formatted(member));
                }
            }
            requireFields(seen, "corrected record", FIELD_CAUSE, FIELD_DECIDER, FIELD_CHOICE, FIELD_REF,
                    FIELD_RATIONALE);
        }
        return new DecisionRecord(event, decisionId, declarationDigest, decisionPoint, stateId, subject,
                decisionKind, decider, evidence, options, confidence, measurements, choice, reason, rationale,
                headSha, follows, cause, ref, at);
    }

    private static Subject readSubject(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable SubjectKind kind = null;
        @Nullable String ref = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = enumValue(field, string(parser, field), SubjectKind::fromWireName);
                case FIELD_REF_SUBJECT -> ref = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_SUBJECT, FIELD_KIND, FIELD_REF_SUBJECT);
        return new Subject(kind, ref);
    }

    private static Evidence readEvidence(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String factsDigest = null;
        @Nullable List<String> uris = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FACTS_DIGEST -> factsDigest = nullableString(parser, field).orElse(null);
                case FIELD_URIS -> uris = stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_EVIDENCE, FIELD_FACTS_DIGEST, FIELD_URIS);
        return new Evidence(factsDigest, uris);
    }

    private static DecisionRecord.Measurement readMeasurement(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String measurementName = null;
        @Nullable BigDecimal value = null;
        @Nullable Comparator comparator = null;
        @Nullable BigDecimal threshold = null;
        @Nullable Source source = null;
        @Nullable String key = null;
        @Nullable String unitDigest = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_NAME -> measurementName = string(parser, field);
                case FIELD_VALUE -> value = decimal(parser, field);
                case FIELD_COMPARATOR -> comparator = nullableEnumValue(field, parser, Comparator::fromWireName);
                case FIELD_THRESHOLD -> threshold = nullableDecimal(parser, field).orElse(null);
                case FIELD_SOURCE -> source = nullableEnumValue(field, parser, Source::fromWireName);
                case FIELD_KEY -> key = nullableString(parser, field).orElse(null);
                case FIELD_UNIT_DIGEST -> unitDigest = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "measurement '%s'".formatted(name), FIELD_NAME, FIELD_VALUE, FIELD_COMPARATOR,
                FIELD_THRESHOLD, FIELD_SOURCE);
        return Measurement.builder().name(measurementName).value(value).comparator(comparator)
                .threshold(threshold).source(source).key(key).unitDigest(unitDigest).build();
    }

    private static Decider readDecider(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable DeciderKind kind = null;
        @Nullable String rule = null;
        @Nullable String role = null;
        @Nullable String harness = null;
        @Nullable String model = null;
        @Nullable String effort = null;
        @Nullable String queueTaskId = null;
        @Nullable List<DecisionVote> votes = null;
        @Nullable Channel channel = null;
        @Nullable String deviceId = null;
        @Nullable AnswerKind answer = null;
        QuestionRecord.@Nullable ChatReference afterChat = null;
        @Nullable String waiverId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> {
                    var raw = string(parser, field);
                    kind = DeciderKind.fromWireName(raw).orElseThrow(
                            () -> unreadable("'%s' has the undeclared value '%s'".formatted(field, raw)));
                }
                case FIELD_RULE -> rule = nullableString(parser, field).orElse(null);
                case FIELD_ROLE -> role = nullableString(parser, field).orElse(null);
                case FIELD_HARNESS -> harness = nullableString(parser, field).orElse(null);
                case FIELD_MODEL -> model = nullableString(parser, field).orElse(null);
                case FIELD_EFFORT -> effort = nullableString(parser, field).orElse(null);
                case FIELD_QUEUE_TASK_ID -> queueTaskId = nullableString(parser, field).orElse(null);
                case FIELD_VOTES -> {
                    if (isNull(parser)) {
                        throw unreadable("'votes' must be an array, not null");
                    }
                    votes = array(parser, field, DecisionRecordCodec::readVote);
                }
                case FIELD_CHANNEL -> channel = nullableEnumValue(field, parser, Channel::fromWireName);
                case FIELD_DEVICE_ID -> deviceId = nullableString(parser, field).orElse(null);
                case FIELD_ANSWER -> answer = nullableEnumValue(field, parser, AnswerKind::fromWireName);
                case FIELD_AFTER_CHAT -> afterChat = readAfterChat(parser).orElse(null);
                case FIELD_WAIVER_ID -> waiverId = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_DECIDER, FIELD_KIND);
        return Decider.builder().kind(kind).rule(rule).role(role).harness(harness).model(model).effort(effort)
                .queueTaskId(queueTaskId).votes(votes).channel(channel).deviceId(deviceId).answer(answer)
                .afterChat(afterChat).waiverId(waiverId).build();
    }

    private static DecisionVote readVote(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String role = null;
        @Nullable Boolean asker = null;
        @Nullable String harness = null;
        @Nullable String model = null;
        @Nullable String queueTaskId = null;
        @Nullable Outcome taskOutcome = null;
        @Nullable String branchKey = null;
        @Nullable Integer confidence = null;
        @Nullable String rationale = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_ROLE -> role = string(parser, field);
                case FIELD_ASKER -> asker = bool(parser, field);
                case FIELD_HARNESS -> harness = nullableString(parser, field).orElse(null);
                case FIELD_MODEL -> model = nullableString(parser, field).orElse(null);
                case FIELD_QUEUE_TASK_ID -> queueTaskId = nullableString(parser, field).orElse(null);
                case FIELD_TASK_OUTCOME -> taskOutcome = nullableEnumValue(field, parser, Outcome::fromWireName);
                case FIELD_BRANCH_KEY -> branchKey = nullableString(parser, field).orElse(null);
                case FIELD_CONFIDENCE -> confidence = isNull(parser) ? null : intOf(integer(parser, field), field);
                case FIELD_RATIONALE -> rationale = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "vote '%s'".formatted(name), FIELD_ROLE, FIELD_ASKER, FIELD_HARNESS, FIELD_MODEL,
                FIELD_QUEUE_TASK_ID, FIELD_TASK_OUTCOME, FIELD_BRANCH_KEY, FIELD_CONFIDENCE, FIELD_RATIONALE);
        return new DecisionVote(role, Boolean.TRUE.equals(asker), harness, model, queueTaskId, taskOutcome,
                branchKey, confidence, rationale);
    }

    private static <E> E enumValue(String field, String raw, Function<String, Optional<E>> parser) {
        return parser.apply(raw).orElseThrow(
                () -> unreadable("'%s' has the undeclared value '%s'".formatted(field, raw)));
    }

    private static <E> @Nullable E nullableEnumValue(String field, JsonParser parser,
            Function<String, Optional<E>> values) throws IOException {
        var optional = nullableString(parser, field);
        return optional.isPresent() ? enumValue(field, optional.get(), values) : null;
    }

    private static BigDecimal decimal(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT && parser.currentToken() != JsonToken.VALUE_NUMBER_FLOAT) {
            throw unreadable("'%s' must be a number".formatted(field));
        }
        return parser.getDecimalValue();
    }

    private static Optional<BigDecimal> nullableDecimal(JsonParser parser, String field) throws IOException {
        return isNull(parser) ? Optional.empty() : Optional.of(decimal(parser, field));
    }

    private static boolean isNull(JsonParser parser) {
        return parser.currentToken() == JsonToken.VALUE_NULL;
    }

    private static int intOf(long value, String field) {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' is out of range: %d".formatted(field, value));
        }
        return (int) value;
    }
}
