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

import static de.planmarshall.core.store.StrictJson.instant;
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

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.FollowUpRecord.MovedDeliverable;
import de.planmarshall.core.store.ReplanRecord.Chat;
import de.planmarshall.core.store.ReplanRecord.DeliverableChange;
import de.planmarshall.core.store.ReplanRecord.Prerequisite;

/**
 * Reads and writes the re-planning members of a plan's status document (PM-WF-17): the pending trigger, the
 * re-planning records and the follow-up records.
 * <p>
 * The reader is strict: a member the schema of the record does not declare, a member twice, a missing required member
 * and a value outside a closed set are refused, naming the member. The writer writes every member of a record in the
 * order its schema declares it, an unset one as {@code null}, so a record in that form round-trips byte for byte.
 *
 * @since 0.1
 */
@UtilityClass
class ReplanCodec {

    private static final String REPLAN_ID = "replan_id";
    private static final String TRIGGER = "trigger";
    private static final String DECIDED_BY = "decided_by";
    private static final String CHAT = "chat";
    private static final String QUEUE_TASK_ID = "queue_task_id";
    private static final String CHANNEL = "channel";
    private static final String DEVICE_ID = "device_id";
    private static final String CHAT_ID = "chat_id";
    private static final String TURN_ID = "turn_id";
    private static final String FALLBACK_REASON = "fallback_reason";
    private static final String ACTION = "action";
    private static final String REENTRY = "reentry";
    private static final String RATIONALE = "rationale";
    private static final String DELIVERABLES = "deliverables";
    private static final String DELIVERABLE_ID = "deliverable_id";
    private static final String CHANGE = "change";
    private static final String NEW_TASK_IDS = "new_task_ids";
    private static final String FOLLOW_UP_IDS = "follow_up_ids";
    private static final String PREREQUISITE = "prerequisite";
    private static final String KIND = "kind";
    private static final String REF = "ref";
    private static final String WAIT_STARTED_AT = "wait_started_at";
    private static final String DEADLINE_AT = "deadline_at";
    private static final String OUTCOME = "outcome";
    private static final String SPLIT_REF = "split_ref";
    private static final String INSTANCE_VERSION = "instance_version";
    private static final String RECORDED_AT = "recorded_at";
    private static final String EVIDENCE_KEY = "evidence_key";
    private static final String CHECKPOINT = "checkpoint";
    private static final String PHASE = "phase";
    private static final String BASE_SHA = "base_sha";
    private static final String HEAD_SHA = "head_sha";
    private static final String MEASUREMENT = "measurement";
    private static final String EVIDENCE_URI = "evidence_uri";
    private static final String RAISED_AT = "raised_at";
    private static final String FOLLOW_UP_ID = "follow_up_id";
    private static final String TITLE = "title";
    private static final String SCOPE = "scope";
    private static final String EPIC_ROW = "epic_row";

    /** Writes a trigger as the value of the current member. */
    static void writeTrigger(JsonGenerator generator, ReplanTrigger trigger) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(KIND, trigger.kind().wireName());
        generator.writeStringField(EVIDENCE_KEY, trigger.evidenceKey());
        generator.writeStringField(CHECKPOINT, trigger.checkpoint());
        generator.writeStringField(PHASE, trigger.phase());
        writeNullable(generator, BASE_SHA, trigger.baseSha());
        writeNullable(generator, HEAD_SHA, trigger.headSha());
        generator.writeFieldName(MEASUREMENT);
        if (trigger.measurement() == null) {
            generator.writeNull();
        } else {
            generator.writeRawValue(trigger.measurement());
        }
        writeNullable(generator, EVIDENCE_URI, trigger.evidenceUri());
        writeInstant(generator, RAISED_AT, trigger.raisedAt());
        generator.writeEndObject();
    }

    /** Reads a trigger from the object the parser stands on. */
    static ReplanTrigger readTrigger(JsonParser parser, String name, byte[] document) throws IOException {
        requireObject(parser, name);
        var trigger = ReplanTrigger.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> trigger.kind(closed(ReplanTrigger.Kind.values(), parser, field));
                case EVIDENCE_KEY -> trigger.evidenceKey(string(parser, field));
                case CHECKPOINT -> trigger.checkpoint(string(parser, field));
                case PHASE -> trigger.phase(string(parser, field));
                case BASE_SHA -> trigger.baseSha(nullableString(parser, field).orElse(null));
                case HEAD_SHA -> trigger.headSha(nullableString(parser, field).orElse(null));
                case MEASUREMENT -> trigger.measurement(measurement(parser, document).orElse(null));
                case EVIDENCE_URI -> trigger.evidenceUri(nullableString(parser, field).orElse(null));
                case RAISED_AT -> trigger.raisedAt(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, KIND, EVIDENCE_KEY, CHECKPOINT, PHASE, RAISED_AT);
        return trigger.build();
    }

    private static Optional<String> measurement(JsonParser parser, byte[] document) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        requireObject(parser, MEASUREMENT);
        return Optional.of(WorkflowStatusCodec.raw(parser, document));
    }

    /** Writes one re-planning record as an element of the current array. */
    static void writeRecord(JsonGenerator generator, ReplanRecord replan) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(REPLAN_ID, replan.replanId());
        generator.writeFieldName(TRIGGER);
        if (replan.trigger() == null) {
            generator.writeNull();
        } else {
            writeTrigger(generator, replan.trigger());
        }
        generator.writeStringField(DECIDED_BY, replan.decidedBy().wireName());
        writeChat(generator, replan.chat());
        writeNullable(generator, QUEUE_TASK_ID, replan.queueTaskId());
        writeNullable(generator, FALLBACK_REASON, wireName(replan.fallbackReason()).orElse(null));
        generator.writeStringField(ACTION, replan.action().wireName());
        writeNullable(generator, REENTRY, wireName(replan.reentry()).orElse(null));
        writeNullable(generator, RATIONALE, replan.rationale());
        generator.writeArrayFieldStart(DELIVERABLES);
        for (var deliverable : replan.deliverables()) {
            generator.writeStartObject();
            generator.writeStringField(DELIVERABLE_ID, deliverable.deliverableId());
            generator.writeStringField(CHANGE, deliverable.change().wireName());
            generator.writeEndObject();
        }
        generator.writeEndArray();
        writeStrings(generator, NEW_TASK_IDS, replan.newTaskIds());
        writeStrings(generator, FOLLOW_UP_IDS, replan.followUpIds());
        writePrerequisite(generator, replan.prerequisite());
        writeNullable(generator, SPLIT_REF, replan.splitRef());
        if (replan.instanceVersion() == null) {
            generator.writeNullField(INSTANCE_VERSION);
        } else {
            generator.writeNumberField(INSTANCE_VERSION, replan.instanceVersion());
        }
        writeNullable(generator, OUTCOME, wireName(replan.outcome()).orElse(null));
        writeInstant(generator, RECORDED_AT, replan.recordedAt());
        generator.writeEndObject();
    }

    /** The members of {@code chat}, in the order of the schema; all are required. */
    static final List<String> CHAT_MEMBERS = List.of(QUEUE_TASK_ID, CHANNEL, DEVICE_ID, CHAT_ID, TURN_ID);

    private static void writeChat(JsonGenerator generator, @Nullable Chat chat) throws IOException {
        if (chat == null) {
            generator.writeNullField(CHAT);
            return;
        }
        generator.writeObjectFieldStart(CHAT);
        generator.writeStringField(QUEUE_TASK_ID, chat.queueTaskId());
        generator.writeStringField(CHANNEL, chat.channel().wireName());
        writeNullable(generator, DEVICE_ID, chat.deviceId());
        generator.writeStringField(CHAT_ID, chat.chatId().value());
        generator.writeStringField(TURN_ID, chat.turnId().value());
        generator.writeEndObject();
    }

    private static void writePrerequisite(JsonGenerator generator, @Nullable Prerequisite prerequisite)
            throws IOException {
        if (prerequisite == null) {
            generator.writeNullField(PREREQUISITE);
            return;
        }
        generator.writeObjectFieldStart(PREREQUISITE);
        generator.writeStringField(KIND, prerequisite.kind().wireName());
        generator.writeStringField(REF, prerequisite.ref());
        writeInstant(generator, WAIT_STARTED_AT, prerequisite.waitStartedAt());
        writeInstant(generator, DEADLINE_AT, prerequisite.deadlineAt());
        writeNullable(generator, OUTCOME, wireName(prerequisite.outcome()).orElse(null));
        generator.writeEndObject();
    }

    /** Reads one re-planning record from the object the parser stands on. */
    // one case per schema member, in schema order, by design (the pattern of the sibling codecs)
    @SuppressWarnings("java:S1479")
    static ReplanRecord readRecord(JsonParser parser, String name, byte[] document) throws IOException {
        requireObject(parser, name);
        var replan = ReplanRecord.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case REPLAN_ID -> replan.replanId(string(parser, field));
                case TRIGGER -> replan.trigger(parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : readTrigger(parser, field, document));
                case DECIDED_BY -> replan.decidedBy(closed(ReplanRecord.DecidedBy.values(), parser, field));
                case CHAT -> replan.chat(parser.currentToken() == JsonToken.VALUE_NULL ? null : readChat(parser));
                case QUEUE_TASK_ID -> replan.queueTaskId(nullableString(parser, field).orElse(null));
                case FALLBACK_REASON -> replan
                        .fallbackReason(nullableClosed(ReplanRecord.FallbackReason.values(), parser, field)
                                .orElse(null));
                case ACTION -> replan.action(closed(ReplanRecord.Action.values(), parser, field));
                case REENTRY -> replan.reentry(nullableClosed(ReplanRecord.Reentry.values(), parser, field)
                        .orElse(null));
                case RATIONALE -> replan.rationale(nullableString(parser, field).orElse(null));
                case DELIVERABLES -> replan
                        .deliverables(StrictJson.array(parser, field, ReplanCodec::readDeliverableChange));
                case NEW_TASK_IDS -> replan.newTaskIds(stringList(parser, field));
                case FOLLOW_UP_IDS -> replan.followUpIds(stringList(parser, field));
                case PREREQUISITE -> replan.prerequisite(parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : readPrerequisite(parser));
                case SPLIT_REF -> replan.splitRef(nullableString(parser, field).orElse(null));
                case INSTANCE_VERSION -> replan.instanceVersion(parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : intOf(integer(parser, field), field));
                case OUTCOME -> replan.outcome(nullableClosed(ReplanRecord.Outcome.values(), parser, field)
                        .orElse(null));
                case RECORDED_AT -> replan.recordedAt(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, REPLAN_ID, TRIGGER, DECIDED_BY, ACTION, RECORDED_AT);
        return replan.build();
    }

    private static Chat readChat(JsonParser parser) throws IOException {
        requireObject(parser, CHAT);
        @Nullable String queueTaskId = null;
        Chat.@Nullable Channel channel = null;
        @Nullable String deviceId = null;
        @Nullable ChatId chatId = null;
        @Nullable TurnId turnId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case QUEUE_TASK_ID -> queueTaskId = string(parser, field);
                case CHANNEL -> channel = closed(Chat.Channel.values(), parser, field);
                case DEVICE_ID -> deviceId = nullableString(parser, field).orElse(null);
                case CHAT_ID -> chatId = chatId(string(parser, field));
                case TURN_ID -> turnId = turnId(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, CHAT, CHAT_MEMBERS.toArray(String[]::new));
        return new Chat(queueTaskId, channel, deviceId, chatId, turnId);
    }

    private static ChatId chatId(String value) {
        return ChatId.parse(value)
                .orElseThrow(() -> unreadable("'%s.%s' is not a chat id: %s".formatted(CHAT, CHAT_ID, value)));
    }

    private static TurnId turnId(String value) {
        return TurnId.parse(value)
                .orElseThrow(() -> unreadable("'%s.%s' is not a turn id: %s".formatted(CHAT, TURN_ID, value)));
    }

    private static DeliverableChange readDeliverableChange(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String deliverableId = null;
        ReplanRecord.@Nullable Change change = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case DELIVERABLE_ID -> deliverableId = string(parser, field);
                case CHANGE -> change = closed(ReplanRecord.Change.values(), parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, DELIVERABLE_ID, CHANGE);
        return new DeliverableChange(deliverableId, change);
    }

    private static Prerequisite readPrerequisite(JsonParser parser) throws IOException {
        requireObject(parser, PREREQUISITE);
        var prerequisite = Prerequisite.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> prerequisite.kind(closed(Prerequisite.Kind.values(), parser, field));
                case REF -> prerequisite.ref(string(parser, field));
                case WAIT_STARTED_AT -> prerequisite.waitStartedAt(instant(parser, field));
                case DEADLINE_AT -> prerequisite.deadlineAt(instant(parser, field));
                case OUTCOME -> prerequisite.outcome(nullableClosed(Prerequisite.WaitOutcome.values(), parser, field)
                        .orElse(null));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, PREREQUISITE, KIND, REF, WAIT_STARTED_AT, DEADLINE_AT, OUTCOME);
        return prerequisite.build();
    }

    /** Writes one follow-up record as an element of the current array. */
    static void writeFollowUp(JsonGenerator generator, FollowUpRecord followUp) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FOLLOW_UP_ID, followUp.followUpId());
        generator.writeStringField(REPLAN_ID, followUp.replanId());
        generator.writeStringField(KIND, followUp.kind().wireName());
        generator.writeStringField(TITLE, followUp.title());
        generator.writeStringField(SCOPE, followUp.scope());
        generator.writeArrayFieldStart(DELIVERABLES);
        for (var deliverable : followUp.deliverables()) {
            generator.writeStartObject();
            generator.writeStringField(DELIVERABLE_ID, deliverable.deliverableId());
            generator.writeStringField(TITLE, deliverable.title());
            generator.writeEndObject();
        }
        generator.writeEndArray();
        writeNullable(generator, SPLIT_REF, followUp.splitRef());
        writeNullable(generator, EPIC_ROW, followUp.epicRow());
        writeInstant(generator, RECORDED_AT, followUp.recordedAt());
        generator.writeEndObject();
    }

    /** Reads one follow-up record from the object the parser stands on. */
    static FollowUpRecord readFollowUp(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var followUp = FollowUpRecord.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FOLLOW_UP_ID -> followUp.followUpId(string(parser, field));
                case REPLAN_ID -> followUp.replanId(string(parser, field));
                case KIND -> followUp.kind(closed(FollowUpRecord.Kind.values(), parser, field));
                case TITLE -> followUp.title(string(parser, field));
                case SCOPE -> followUp.scope(string(parser, field));
                case DELIVERABLES -> followUp
                        .deliverables(StrictJson.array(parser, field, ReplanCodec::readMovedDeliverable));
                case SPLIT_REF -> followUp.splitRef(nullableString(parser, field).orElse(null));
                case EPIC_ROW -> followUp.epicRow(nullableString(parser, field).orElse(null));
                case RECORDED_AT -> followUp.recordedAt(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FOLLOW_UP_ID, REPLAN_ID, KIND, TITLE, SCOPE, DELIVERABLES, RECORDED_AT);
        return followUp.build();
    }

    private static MovedDeliverable readMovedDeliverable(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String deliverableId = null;
        @Nullable String title = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case DELIVERABLE_ID -> deliverableId = string(parser, field);
                case TITLE -> title = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, DELIVERABLE_ID, TITLE);
        return new MovedDeliverable(deliverableId, title);
    }

    private static <E extends WireNamed> E closed(E[] values, JsonParser parser, String field) throws IOException {
        var text = string(parser, field);
        return WireNamed.of(values, text)
                .orElseThrow(() -> unreadable("'%s' has the undeclared value '%s'".formatted(field, text)));
    }

    private static <E extends WireNamed> Optional<E> nullableClosed(E[] values, JsonParser parser, String field)
            throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty()
                : Optional.of(closed(values, parser, field));
    }

    private static Optional<String> wireName(@Nullable WireNamed value) {
        return Optional.ofNullable(value).map(WireNamed::wireName);
    }

    private static int intOf(long value, String field) {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' is out of range: %d".formatted(field, value));
        }
        return (int) value;
    }

    private static void writeNullable(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    private static void writeStrings(JsonGenerator generator, String field, List<String> values) throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }
}
