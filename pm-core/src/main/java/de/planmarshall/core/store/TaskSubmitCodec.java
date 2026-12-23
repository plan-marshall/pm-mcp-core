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
import static de.planmarshall.core.store.StrictJson.instant;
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
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;

/**
 * Reads and writes the members of the plan-task record that a submit leaves: the held submit {@code submit} of a task
 * in progress and the recorded {@code own_calls} of a completed task (Store Schemas § Task Record).
 * <p>
 * {@link PlanTaskCodec} calls it for the two members; it is strict in the same way. An own call is written with every
 * member of the schema {@code own-call}, the three members of a shortcut as {@code null} on a design call, so one item
 * always gives the same bytes.
 *
 * @since 0.1
 */
@UtilityClass
class TaskSubmitCodec {

    private static final String DETAIL_FORMAT = "%s: %s";

    private static final String FIELD_JOB_ID = "job_id";
    private static final String FIELD_END = "end";
    private static final String FIELD_BOUNDARY = "boundary";
    private static final String FIELD_WORKTREE_SHA = "worktree_sha";
    private static final String FIELD_WORKTREE_SHA_FAILURE = "worktree_sha_failure";
    private static final String FIELD_OWN_CALLS = "own_calls";
    private static final String FIELD_SUBMITTED_AT = "submitted_at";

    private static final String FIELD_DECISION_ID = "decision_id";
    private static final String FIELD_CALL = "call";
    private static final String FIELD_OPTIONS = "options";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_TOUCHES = "touches";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_SITE = "site";
    private static final String FIELD_LIMIT = "limit";
    private static final String FIELD_ENDS_WHEN = "ends_when";

    static void writeSubmit(JsonGenerator generator, String field, TaskSubmit submit) throws IOException {
        generator.writeObjectFieldStart(field);
        writeNullableString(generator, FIELD_JOB_ID, submit.jobId());
        PlanTaskCodec.writeSnapshot(generator, FIELD_END, submit.end());
        generator.writeStringField(FIELD_BOUNDARY, TaskSubmit.BOUNDARY_WITHIN);
        generator.writeStringField(FIELD_WORKTREE_SHA, submit.worktreeSha());
        ChangeLedgerCodec.writeWorktreeShaFailure(generator, submit.worktreeShaFailure());
        generator.writeArrayFieldStart(FIELD_OWN_CALLS);
        for (var call : submit.ownCalls()) {
            generator.writeStartObject();
            writeOwnCallMembers(generator, call);
            generator.writeEndObject();
        }
        generator.writeEndArray();
        writeInstant(generator, FIELD_SUBMITTED_AT, submit.submittedAt());
        generator.writeEndObject();
    }

    static void writeRecorded(JsonGenerator generator, String field, List<OwnCall.Recorded> recorded)
            throws IOException {
        generator.writeArrayFieldStart(field);
        for (var item : recorded) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_DECISION_ID, item.decisionId());
            writeOwnCallMembers(generator, item.call());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeOwnCallMembers(JsonGenerator generator, OwnCall call) throws IOException {
        generator.writeStringField(FIELD_CALL, call.call());
        writeStrings(generator, FIELD_OPTIONS, call.options());
        generator.writeStringField(FIELD_REASON, call.reason());
        writeStrings(generator, FIELD_TOUCHES, call.touches());
        generator.writeStringField(FIELD_KIND, call.kind().wireName());
        writeNullableString(generator, FIELD_SITE, call.site());
        writeNullableString(generator, FIELD_LIMIT, call.limit());
        writeNullableString(generator, FIELD_ENDS_WHEN, call.endsWhen());
    }

    private static void writeStrings(JsonGenerator generator, String field, List<String> values) throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }

    private static void writeNullableString(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    static TaskSubmit readSubmit(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String jobId = null;
        @Nullable TaskSnapshot end = null;
        @Nullable String boundary = null;
        @Nullable String worktreeSha = null;
        @Nullable WorktreeShaFailure failure = null;
        List<OwnCall> ownCalls = List.of();
        @Nullable Instant submittedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_JOB_ID -> jobId = nullableString(parser, field).orElse(null);
                case FIELD_END -> end = PlanTaskCodec.readOptionalSnapshot(parser, name + "." + field).orElse(null);
                case FIELD_BOUNDARY -> boundary = string(parser, field);
                case FIELD_WORKTREE_SHA -> worktreeSha = string(parser, field);
                case FIELD_WORKTREE_SHA_FAILURE -> failure = worktreeShaFailure(parser, name + "." + field);
                case FIELD_OWN_CALLS -> ownCalls = array(parser, field,
                        (item, itemName) -> readOwnCall(item, itemName, false).call());
                case FIELD_SUBMITTED_AT -> submittedAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_JOB_ID, FIELD_END, FIELD_BOUNDARY, FIELD_WORKTREE_SHA,
                FIELD_WORKTREE_SHA_FAILURE, FIELD_OWN_CALLS, FIELD_SUBMITTED_AT);
        if (!TaskSubmit.BOUNDARY_WITHIN.equals(boundary)) {
            throw unreadable("'%s.boundary' has the undeclared value '%s'".formatted(name, boundary));
        }
        if (end == null || worktreeSha == null || submittedAt == null) {
            throw unreadable("A held submit requires 'end', 'worktree_sha' and 'submitted_at'");
        }
        try {
            return new TaskSubmit(jobId, end, worktreeSha, failure, ownCalls, submittedAt);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private static @Nullable WorktreeShaFailure worktreeShaFailure(JsonParser parser, String name)
            throws IOException {
        try {
            return ChangeLedgerCodec.nullableWorktreeShaFailure(parser, FIELD_WORKTREE_SHA_FAILURE).orElse(null);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    static OwnCall.Recorded readRecorded(JsonParser parser, String name) throws IOException {
        var read = readOwnCall(parser, name, true);
        if (read.decisionId() == null) {
            throw unreadable("A recorded own call requires 'decision_id'");
        }
        try {
            return new OwnCall.Recorded(read.decisionId(), read.call());
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private record ReadCall(@Nullable String decisionId, OwnCall call) {
    }

    private static ReadCall readOwnCall(JsonParser parser, String name, boolean recorded) throws IOException {
        requireObject(parser, name);
        @Nullable String decisionId = null;
        var call = OwnCall.builder();
        @Nullable String kind = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_DECISION_ID -> {
                    if (!recorded) {
                        throw undeclared(field);
                    }
                    decisionId = string(parser, field);
                }
                case FIELD_CALL -> call.call(string(parser, field));
                case FIELD_OPTIONS -> call.options(stringList(parser, field));
                case FIELD_REASON -> call.reason(string(parser, field));
                case FIELD_TOUCHES -> call.touches(stringList(parser, field));
                case FIELD_KIND -> kind = string(parser, field);
                case FIELD_SITE -> call.site(nullableString(parser, field).orElse(null));
                case FIELD_LIMIT -> call.limit(nullableString(parser, field).orElse(null));
                case FIELD_ENDS_WHEN -> call.endsWhen(nullableString(parser, field).orElse(null));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_CALL, FIELD_OPTIONS, FIELD_REASON, FIELD_TOUCHES, FIELD_KIND, FIELD_SITE,
                FIELD_LIMIT, FIELD_ENDS_WHEN);
        var kindName = kind == null ? "" : kind;
        call.kind(OwnCall.Kind.fromWireName(kindName).orElseThrow(
                () -> unreadable("'%s.kind' has the undeclared value '%s'".formatted(name, kindName))));
        try {
            return new ReadCall(decisionId, call.build());
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }
}
