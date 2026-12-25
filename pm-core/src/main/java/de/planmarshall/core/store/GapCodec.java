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
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.HashSet;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes one gap record of a plan's status document.
 * <p>
 * The reader is strict: an undeclared member, a member twice, a missing required member and a value outside a closed
 * set are refused, naming the member. The writer writes every member in the order the schema declares it, an unset one
 * as {@code null}, so a record in that form round-trips byte for byte.
 *
 * @since 0.1
 */
@UtilityClass
class GapCodec {

    private static final String CAUSE = "cause";
    private static final String GATE = "gate";
    private static final String POLICY = "policy";
    private static final String BUDGET = "budget";
    private static final String REPLAN_ID = "replan_id";
    private static final String FOLLOW_UP_ID = "follow_up_id";
    private static final String QUEUE_TASK_ID = "queue_task_id";
    private static final String TASK_REASON = "task_reason";
    private static final String CONDITION = "condition";
    private static final String STEP_OUT_CAUSE = "step_out_cause";
    private static final String QUESTION_ID = "question_id";
    private static final String DELIVERABLE_ID = "deliverable_id";
    private static final String REQUEST_ID = "request_id";
    private static final String EVIDENCE_URI = "evidence_uri";
    private static final String PHASE = "phase";
    private static final String STATE_ID = "state_id";
    private static final String RECORDED_AT = "recorded_at";

    /** Writes one gap record as an element of the current array. */
    static void write(JsonGenerator generator, GapRecord gap) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(CAUSE, gap.cause().wireName());
        writeNullableString(generator, GATE, gap.gate());
        writeNullableString(generator, POLICY, gap.policy());
        writeNullableString(generator, BUDGET, gap.budget());
        writeNullableString(generator, REPLAN_ID, gap.replanId());
        writeNullableString(generator, FOLLOW_UP_ID, gap.followUpId());
        writeNullableString(generator, QUEUE_TASK_ID, gap.queueTaskId());
        var reason = gap.taskReason();
        writeNullableString(generator, TASK_REASON, reason == null ? null : reason.wireName());
        writeNullableString(generator, CONDITION, gap.condition());
        writeNullableString(generator, STEP_OUT_CAUSE, gap.stepOutCause());
        writeNullableString(generator, QUESTION_ID, gap.questionId());
        writeNullableString(generator, DELIVERABLE_ID, gap.deliverableId());
        writeNullableString(generator, REQUEST_ID, gap.requestId());
        writeNullableString(generator, EVIDENCE_URI, gap.evidenceUri());
        generator.writeStringField(PHASE, gap.phase());
        generator.writeStringField(STATE_ID, gap.stateId());
        writeInstant(generator, RECORDED_AT, gap.recordedAt());
        generator.writeEndObject();
    }

    /** Reads one gap record from the object the parser stands on. */
    static GapRecord read(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var gap = GapRecord.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case CAUSE -> gap.cause(cause(string(parser, field)));
                case GATE -> gap.gate(nullableString(parser, field).orElse(null));
                case POLICY -> gap.policy(nullableString(parser, field).orElse(null));
                case BUDGET -> gap.budget(nullableString(parser, field).orElse(null));
                case REPLAN_ID -> gap.replanId(nullableString(parser, field).orElse(null));
                case FOLLOW_UP_ID -> gap.followUpId(nullableString(parser, field).orElse(null));
                case QUEUE_TASK_ID -> gap.queueTaskId(nullableString(parser, field).orElse(null));
                case TASK_REASON -> gap.taskReason(nullableString(parser, field).map(GapCodec::taskReason).orElse(null));
                case CONDITION -> gap.condition(nullableString(parser, field).orElse(null));
                case STEP_OUT_CAUSE -> gap.stepOutCause(nullableString(parser, field).orElse(null));
                case QUESTION_ID -> gap.questionId(nullableString(parser, field).orElse(null));
                case DELIVERABLE_ID -> gap.deliverableId(nullableString(parser, field).orElse(null));
                case REQUEST_ID -> gap.requestId(nullableString(parser, field).orElse(null));
                case EVIDENCE_URI -> gap.evidenceUri(nullableString(parser, field).orElse(null));
                case PHASE -> gap.phase(string(parser, field));
                case STATE_ID -> gap.stateId(string(parser, field));
                case RECORDED_AT -> gap.recordedAt(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, CAUSE, PHASE, STATE_ID, RECORDED_AT);
        return gap.build();
    }

    private static GapRecord.Cause cause(String wireName) {
        return GapRecord.Cause.ofWireName(wireName).orElseThrow(() -> undeclaredValue(CAUSE, wireName));
    }

    private static GapRecord.TaskReason taskReason(String wireName) {
        return GapRecord.TaskReason.ofWireName(wireName).orElseThrow(() -> undeclaredValue(TASK_REASON, wireName));
    }

    private static StrictJson.Malformed undeclaredValue(String field, String value) {
        return unreadable("'%s' has the undeclared value '%s'".formatted(field, value));
    }

    private static void writeNullableString(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }
}
