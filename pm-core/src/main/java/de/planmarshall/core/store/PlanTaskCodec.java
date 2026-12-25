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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.bool;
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

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.PlanTaskRecord.CostSize;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskRecord.PredictedCostBasis;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Snapshots;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.Verification;

/**
 * Reads and writes the plan-task record {@code tasks/TASK-NNN.json} (Store Schemas § Task Record).
 * <p>
 * The reader is strict through {@link StrictJson}: {@code format_version} 1, only the declared members, each at most
 * once, every required member present, each with its one JSON type and the schema's value rules, and the disposition
 * rule of the record. The writer writes every member in the order of the schema, a nullable member as {@code null}
 * when absent and every other optional member only when the record holds it, so the same record always gives the same
 * bytes. The {@code snapshot} member is written after the steps, when the record holds it, with both halves present,
 * a half that was not taken as {@code null} and {@code end_order} when the end has one; a snapshot whose entries are
 * not sorted by path is refused. The members a submit leaves follow, each when the record holds it: the held
 * {@code submit}, the {@code verification_state} and the recorded {@code own_calls} ({@link TaskSubmitCodec}). The name
 * {@code PlanTaskCodec} belongs to the plan's task record, never to the queue entry of
 * {@code core.queue}.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanTaskCodec {

    private static final String RECORD = "plan-task record";
    private static final String DETAIL_FORMAT = "%s: %s";

    private static final String FIELD_TASK_ID = "task_id";
    private static final String FIELD_DELIVERABLE_ID = "deliverable_id";
    private static final String FIELD_TITLE = "title";
    private static final String FIELD_PROFILE = "profile";
    private static final String FIELD_STATUS = "status";
    private static final String FIELD_DEPENDS_ON = "depends_on";
    private static final String FIELD_DERIVATION_DEPENDS_ON = "derivation_depends_on";
    private static final String FIELD_DISPOSITION = "disposition";
    private static final String FIELD_COST_SIZE = "cost_size";
    private static final String FIELD_PREDICTED_COST_TOKENS = "predicted_cost_tokens";
    private static final String FIELD_PREDICTED_COST_BASIS = "predicted_cost_basis";
    private static final String FIELD_ENVELOPE_ID = "envelope_id";
    private static final String FIELD_SKILLS = "skills";
    private static final String FIELD_TARGET_FILES = "target_files";
    private static final String FIELD_DECLARED_PATHS = "declared_paths";
    private static final String FIELD_REPLACES = "replaces";
    private static final String FIELD_VERIFICATION = "verification";
    private static final String FIELD_STEPS = "steps";

    private static final String FIELD_BY = "by";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_EVIDENCE = "evidence";
    private static final String FIELD_RECORDED_AT = "recorded_at";

    private static final String FIELD_COMMANDS = "commands";
    private static final String FIELD_CRITERIA = "criteria";
    private static final String FIELD_MANUAL = "manual";

    private static final String FIELD_SNAPSHOT = "snapshot";
    private static final String FIELD_START = "start";
    private static final String FIELD_END = "end";
    private static final String FIELD_STATE = "state";
    private static final String FIELD_ENTRIES = "entries";
    private static final String FIELD_TAKEN_AT = "taken_at";
    private static final String FIELD_PATH = "path";
    private static final String FIELD_DIGEST = "digest";

    private static final String FIELD_END_ORDER = "end_order";
    private static final String FIELD_SUBMIT = "submit";
    private static final String FIELD_VERIFICATION_STATE = "verification_state";
    private static final String FIELD_OWN_CALLS = "own_calls";

    private static final String FIELD_STEP_NUMBER = "step_number";
    private static final String FIELD_DESCRIPTION = "description";
    private static final String FIELD_STEP_STATUS = "status";

    /**
     * @param task the plan-task record
     * @return the record as one JSON object, UTF-8 encoded
     */
    public static byte[] write(PlanTaskRecord task) {
        Objects.requireNonNull(task, "task");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, task);
        } catch (IOException e) {
            throw new UncheckedIOException("Plan-task record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the record was read from, named by a refusal
     * @param document one record, UTF-8 encoded
     * @return the plan-task record
     * @throws StoreRefusal if the record declares another format version or does not have the one shape of a plan-task
     *                      record
     */
    public static PlanTaskRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, PlanTaskRecord.FORMAT_VERSION, PlanTaskCodec::readObject);
    }

    private static void write(JsonGenerator generator, PlanTaskRecord task) throws IOException {
        generator.writeStartObject();
        generator.writeNumberField(FIELD_FORMAT_VERSION, PlanTaskRecord.FORMAT_VERSION);
        generator.writeStringField(FIELD_TASK_ID, task.taskId());
        generator.writeStringField(FIELD_DELIVERABLE_ID, task.deliverableId());
        generator.writeStringField(FIELD_TITLE, task.title());
        generator.writeStringField(FIELD_PROFILE, task.profile().wireName());
        generator.writeStringField(FIELD_STATUS, task.status().wireName());
        writeStringArray(generator, FIELD_DEPENDS_ON, task.dependsOn());
        writeStringArray(generator, FIELD_DERIVATION_DEPENDS_ON, task.derivationDependsOn());
        if (task.disposition() == null) {
            generator.writeNullField(FIELD_DISPOSITION);
        } else {
            writeDisposition(generator, task.disposition());
        }
        if (task.costSize() != null) {
            generator.writeStringField(FIELD_COST_SIZE, task.costSize().name());
        }
        if (task.predictedCostTokens() != null) {
            generator.writeNumberField(FIELD_PREDICTED_COST_TOKENS, task.predictedCostTokens());
        }
        if (task.predictedCostBasis() != null) {
            generator.writeStringField(FIELD_PREDICTED_COST_BASIS, task.predictedCostBasis().wireName());
        }
        if (task.envelopeId() == null) {
            generator.writeNullField(FIELD_ENVELOPE_ID);
        } else {
            generator.writeStringField(FIELD_ENVELOPE_ID, task.envelopeId());
        }
        writeStringArray(generator, FIELD_SKILLS, task.skills());
        writeStringArray(generator, FIELD_TARGET_FILES, task.targetFiles());
        writeDeclaredPaths(generator, task.declaredPaths());
        if (task.replaces() != null) {
            generator.writeStringField(FIELD_REPLACES, task.replaces());
        }
        if (task.verification() != null) {
            writeVerification(generator, task.verification());
        }
        generator.writeArrayFieldStart(FIELD_STEPS);
        for (var step : task.steps()) {
            writeStep(generator, step);
        }
        generator.writeEndArray();
        if (task.snapshot() != null) {
            writeSnapshots(generator, task.snapshot());
        }
        if (task.submit() != null) {
            TaskSubmitCodec.writeSubmit(generator, FIELD_SUBMIT, task.submit());
        }
        if (task.verificationState() != null) {
            generator.writeStringField(FIELD_VERIFICATION_STATE, task.verificationState().wireName());
        }
        if (task.ownCalls() != null) {
            TaskSubmitCodec.writeRecorded(generator, FIELD_OWN_CALLS, task.ownCalls());
        }
        generator.writeEndObject();
    }

    private static void writeSnapshots(JsonGenerator generator, PlanTaskRecord.Snapshots snapshot) throws IOException {
        generator.writeObjectFieldStart(FIELD_SNAPSHOT);
        writeSnapshot(generator, FIELD_START, snapshot.start());
        writeSnapshot(generator, FIELD_END, snapshot.end());
        if (snapshot.endOrder() != null) {
            generator.writeNumberField(FIELD_END_ORDER, snapshot.endOrder());
        }
        generator.writeEndObject();
    }

    static void writeSnapshot(JsonGenerator generator, String field, @Nullable TaskSnapshot snapshot)
            throws IOException {
        if (snapshot == null) {
            generator.writeNullField(field);
            return;
        }
        generator.writeObjectFieldStart(field);
        generator.writeStringField(FIELD_STATE, snapshot.state().wireName());
        if (snapshot.reason() == null) {
            generator.writeNullField(FIELD_REASON);
        } else {
            generator.writeStringField(FIELD_REASON, snapshot.reason());
        }
        generator.writeArrayFieldStart(FIELD_ENTRIES);
        for (var entry : snapshot.entries()) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_PATH, entry.path());
            if (entry.digest() == null) {
                generator.writeNullField(FIELD_DIGEST);
            } else {
                generator.writeStringField(FIELD_DIGEST, entry.digest());
            }
            generator.writeEndObject();
        }
        generator.writeEndArray();
        writeInstant(generator, FIELD_TAKEN_AT, snapshot.takenAt());
        generator.writeEndObject();
    }

    /** Writes the member only when the record carries it: a record written before the member has none. */
    private static void writeDeclaredPaths(JsonGenerator generator, @Nullable List<String> declaredPaths)
            throws IOException {
        if (declaredPaths != null) {
            writeStringArray(generator, FIELD_DECLARED_PATHS, declaredPaths);
        }
    }

    private static void writeStringArray(JsonGenerator generator, String field, List<String> values)
            throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }

    private static void writeDisposition(JsonGenerator generator, Disposition disposition) throws IOException {
        generator.writeObjectFieldStart(FIELD_DISPOSITION);
        generator.writeStringField(FIELD_BY, disposition.by().wireName());
        generator.writeStringField(FIELD_REASON, disposition.reason());
        if (disposition.evidence() == null) {
            generator.writeNullField(FIELD_EVIDENCE);
        } else {
            generator.writeStringField(FIELD_EVIDENCE, disposition.evidence());
        }
        writeInstant(generator, FIELD_RECORDED_AT, disposition.recordedAt());
        generator.writeEndObject();
    }

    private static void writeVerification(JsonGenerator generator, Verification verification) throws IOException {
        generator.writeObjectFieldStart(FIELD_VERIFICATION);
        writeStringArray(generator, FIELD_COMMANDS, verification.commands());
        writeStringArray(generator, FIELD_CRITERIA, verification.criteria());
        generator.writeBooleanField(FIELD_MANUAL, verification.manual());
        generator.writeEndObject();
    }

    private static void writeStep(JsonGenerator generator, Step step) throws IOException {
        generator.writeStartObject();
        generator.writeNumberField(FIELD_STEP_NUMBER, step.stepNumber());
        generator.writeStringField(FIELD_DESCRIPTION, step.description());
        generator.writeStringField(FIELD_STEP_STATUS, step.status().wireName());
        generator.writeEndObject();
    }

    private static PlanTaskRecord readObject(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var task = PlanTaskRecord.builder();
        var seen = new HashSet<String>();
        var dependsOn = List.<String>of();
        var derivationDependsOn = List.<String>of();
        List<Step> steps = List.of();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> integer(parser, field);
                case FIELD_TASK_ID -> task.taskId(string(parser, field));
                case FIELD_DELIVERABLE_ID -> task.deliverableId(string(parser, field));
                case FIELD_TITLE -> task.title(string(parser, field));
                case FIELD_PROFILE -> task.profile(enumValue(string(parser, field), Profile::fromWireName, field));
                case FIELD_STATUS -> task.status(enumValue(string(parser, field), Status::fromWireName, field));
                case FIELD_DEPENDS_ON -> dependsOn = stringList(parser, field);
                case FIELD_DERIVATION_DEPENDS_ON -> derivationDependsOn = stringList(parser, field);
                case FIELD_DISPOSITION -> task.disposition(
                        parser.currentToken() == JsonToken.VALUE_NULL ? null : readDisposition(parser));
                case FIELD_COST_SIZE -> task.costSize(
                        enumValue(string(parser, field), CostSize::fromWireName, field));
                case FIELD_PREDICTED_COST_TOKENS -> task.predictedCostTokens(integer(parser, field));
                case FIELD_PREDICTED_COST_BASIS -> task.predictedCostBasis(
                        enumValue(string(parser, field), PredictedCostBasis::fromWireName, field));
                case FIELD_ENVELOPE_ID -> task.envelopeId(nullableString(parser, field).orElse(null));
                case FIELD_SKILLS -> task.skills(stringList(parser, field));
                case FIELD_TARGET_FILES -> task.targetFiles(stringList(parser, field));
                case FIELD_DECLARED_PATHS -> task.declaredPaths(stringList(parser, field));
                case FIELD_REPLACES -> task.replaces(string(parser, field));
                case FIELD_VERIFICATION -> task.verification(readVerification(parser));
                case FIELD_STEPS -> steps = array(parser, field, PlanTaskCodec::readStep);
                case FIELD_SNAPSHOT -> task.snapshot(readSnapshots(parser));
                case FIELD_SUBMIT -> task.submit(TaskSubmitCodec.readSubmit(parser, field));
                case FIELD_VERIFICATION_STATE -> task.verificationState(
                        enumValue(string(parser, field), PlanTaskRecord.VerificationState::fromWireName, field));
                case FIELD_OWN_CALLS -> task.ownCalls(array(parser, field, TaskSubmitCodec::readRecorded));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, FIELD_FORMAT_VERSION, FIELD_TASK_ID, FIELD_DELIVERABLE_ID, FIELD_TITLE,
                FIELD_PROFILE, FIELD_STATUS, FIELD_SKILLS, FIELD_TARGET_FILES, FIELD_STEPS);
        task.dependsOn(dependsOn);
        task.derivationDependsOn(derivationDependsOn);
        task.steps(steps);
        try {
            return task.build();
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(RECORD, e.getMessage()), e);
        }
    }

    private static Disposition readDisposition(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_DISPOSITION);
        @Nullable DispositionBy by = null;
        @Nullable String reason = null;
        @Nullable String evidence = null;
        @Nullable Instant recordedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_BY -> by = enumValue(string(parser, field), DispositionBy::fromWireName, field);
                case FIELD_REASON -> reason = string(parser, field);
                case FIELD_EVIDENCE -> evidence = nullableString(parser, field).orElse(null);
                case FIELD_RECORDED_AT -> recordedAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_DISPOSITION, FIELD_BY, FIELD_REASON, FIELD_RECORDED_AT);
        if (by == null || recordedAt == null) {
            throw unreadable("The disposition requires 'by' and 'recorded_at'");
        }
        try {
            return new Disposition(by, reason, evidence, recordedAt);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(FIELD_DISPOSITION, e.getMessage()), e);
        }
    }

    private static Verification readVerification(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_VERIFICATION);
        List<String> commands = null;
        List<String> criteria = null;
        var manual = false;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_COMMANDS -> commands = stringList(parser, field);
                case FIELD_CRITERIA -> criteria = stringList(parser, field);
                case FIELD_MANUAL -> manual = bool(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_VERIFICATION, FIELD_COMMANDS, FIELD_CRITERIA);
        try {
            return new Verification(commands, criteria, manual);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(FIELD_VERIFICATION, e.getMessage()), e);
        }
    }

    private static Step readStep(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable Integer stepNumber = null;
        @Nullable String description = null;
        @Nullable StepStatus status = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_STEP_NUMBER -> stepNumber = intValue(parser, field);
                case FIELD_DESCRIPTION -> description = string(parser, field);
                case FIELD_STEP_STATUS -> status = enumValue(string(parser, field), StepStatus::fromWireName, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_STEP_NUMBER, FIELD_DESCRIPTION, FIELD_STEP_STATUS);
        if (stepNumber == null || status == null) {
            throw unreadable("A step requires 'step_number' and 'status'");
        }
        try {
            return new Step(stepNumber, description, status);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private static Snapshots readSnapshots(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_SNAPSHOT);
        @Nullable TaskSnapshot start = null;
        @Nullable TaskSnapshot end = null;
        @Nullable Integer endOrder = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_START -> start = readOptionalSnapshot(parser, field).orElse(null);
                case FIELD_END -> end = readOptionalSnapshot(parser, field).orElse(null);
                case FIELD_END_ORDER -> endOrder = intValue(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_SNAPSHOT, FIELD_START, FIELD_END);
        try {
            return new Snapshots(start, end, endOrder);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(FIELD_SNAPSHOT, e.getMessage()), e);
        }
    }

    static Optional<TaskSnapshot> readOptionalSnapshot(JsonParser parser, String name) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        requireObject(parser, name);
        TaskSnapshot.@Nullable State state = null;
        @Nullable String reason = null;
        List<TaskSnapshot.Entry> entries = List.of();
        @Nullable Instant takenAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_STATE -> state = enumValue(string(parser, field), TaskSnapshot.State::fromWireName, field);
                case FIELD_REASON -> reason = nullableString(parser, field).orElse(null);
                case FIELD_ENTRIES -> entries = array(parser, field, PlanTaskCodec::readSnapshotEntry);
                case FIELD_TAKEN_AT -> takenAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_STATE, FIELD_REASON, FIELD_ENTRIES, FIELD_TAKEN_AT);
        if (state == null || takenAt == null) {
            throw unreadable("A snapshot requires 'state' and 'taken_at'");
        }
        if (!sortedByPath(entries)) {
            throw unreadable("'%s.entries' is not sorted by path".formatted(name));
        }
        try {
            return Optional.of(new TaskSnapshot(state, reason, entries, takenAt));
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private static boolean sortedByPath(List<TaskSnapshot.Entry> entries) {
        for (var index = 1; index < entries.size(); index++) {
            if (entries.get(index - 1).path().compareTo(entries.get(index).path()) > 0) {
                return false;
            }
        }
        return true;
    }

    private static TaskSnapshot.Entry readSnapshotEntry(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String path = null;
        @Nullable String digest = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PATH -> path = string(parser, field);
                case FIELD_DIGEST -> digest = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_PATH, FIELD_DIGEST);
        try {
            return new TaskSnapshot.Entry(path, digest);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private static int intValue(JsonParser parser, String field) throws IOException {
        var value = integer(parser, field);
        try {
            return Math.toIntExact(value);
        } catch (ArithmeticException e) {
            throw unreadable("'%s' lies outside the int range: %d".formatted(field, value), e);
        }
    }

    private static <T> T enumValue(String text, Function<String, Optional<T>> of, String field) {
        return of.apply(text).orElseThrow(() -> unreadable("'%s' has the undeclared value '%s'".formatted(field, text)));
    }
}
