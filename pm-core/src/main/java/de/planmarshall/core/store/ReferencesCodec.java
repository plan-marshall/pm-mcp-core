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
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableInstant;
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
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ReferencesRecord.CapturedChanges;
import de.planmarshall.core.store.ReferencesRecord.CapturedPath;
import de.planmarshall.core.store.ReferencesRecord.Cause;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;

/**
 * Reads and writes {@code references.json} strictly, in the schema's member order
 * ({@code de/planmarshall/core/store/references.schema.json}).
 * <p>
 * The reader is closed and strict through {@link StrictJson}: only the declared members, each at most once, the
 * required members present, each in its schema type and with the record's rules. The writer writes every schema
 * member in schema order, nullable members as {@code null} when absent, so the same record always gives the same
 * bytes. The read-side refusal of a size that is not whole or contradicts the state is the record's
 * {@link RealizedState} rule, enforced by the reader.
 *
 * @since 0.1
 */
@UtilityClass
public class ReferencesCodec {

    private static final String RECORD = "references record";
    private static final String DETAIL_FORMAT = "%s: %s";

    private static final String FIELD_DECLARED_FILES = "declared_files";
    private static final String FIELD_DERIVED_FILES = "derived_files";
    private static final String FIELD_UNPLANNED_CHANGES = "unplanned_changes";
    private static final String FIELD_REALIZED_FILES = "realized_files";
    private static final String FIELD_REALIZED_RENAMES = "realized_renames";
    private static final String FIELD_REALIZED_STATE = "realized_state";
    private static final String FIELD_CAPTURED_CHANGES = "captured_changes";

    private static final String FIELD_EXPECTED_MODIFICATIONS = "expected_modifications";
    private static final String FIELD_CONDITIONAL_MODIFICATIONS = "conditional_modifications";
    private static final String FIELD_READ_ONLY_REFERENCES = "read_only_references";

    private static final String FIELD_PATH = "path";
    private static final String FIELD_PROVENANCE = "provenance";
    private static final String FIELD_TASK_ID = "task_id";
    private static final String FIELD_LOOP_BACK_ITERATION = "loop_back_iteration";
    private static final String FIELD_REMEDIATION = "remediation";
    private static final String FIELD_PHASE = "phase";
    private static final String FIELD_RECORDED_AT = "recorded_at";

    private static final String FIELD_FROM = "from";
    private static final String FIELD_TO = "to";

    private static final String FIELD_STATE = "state";
    private static final String FIELD_CAUSE = "cause";
    private static final String FIELD_BASE_REF = "base_ref";
    private static final String FIELD_BASE_COMMITS_BEHIND = "base_commits_behind";
    private static final String FIELD_CAPTURED_AT = "captured_at";
    private static final String FIELD_HEAD = "head";
    private static final String FIELD_FILES_TOTAL = "files_total";
    private static final String FIELD_INSERTIONS_TOTAL = "insertions_total";
    private static final String FIELD_DELETIONS_TOTAL = "deletions_total";

    private static final String FIELD_SNAPSHOT_SHA = "snapshot_sha";
    private static final String FIELD_PATHS = "paths";
    private static final String FIELD_PORCELAIN = "porcelain";
    private static final String FIELD_DIGEST = "digest";
    private static final String FIELD_COMMITS_AHEAD = "commits_ahead";

    /**
     * @param references the references record
     * @return the record as one JSON object, UTF-8 encoded
     */
    public static byte[] write(ReferencesRecord references) {
        Objects.requireNonNull(references, "references");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, references);
        } catch (IOException e) {
            throw new IllegalStateException("The references record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the record was read from, named by a refusal
     * @param document one record, UTF-8 encoded
     * @return the references record
     * @throws StoreRefusal if the document declares another format version or is not the one shape of a references
     *                      record
     */
    public static ReferencesRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, ReferencesRecord.FORMAT_VERSION, ReferencesCodec::readObject);
    }

    private static void write(JsonGenerator generator, ReferencesRecord references) throws IOException {
        generator.writeStartObject();
        generator.writeNumberField(FIELD_FORMAT_VERSION, ReferencesRecord.FORMAT_VERSION);
        writeStringArray(generator, FIELD_DECLARED_FILES, references.declaredFiles());
        writeDerived(generator, references.derivedFiles());
        writeUnplannedChanges(generator, references.unplannedChanges());
        writeStringArray(generator, FIELD_REALIZED_FILES, references.realizedFiles());
        writeRenames(generator, references.realizedRenames());
        writeRealizedState(generator, references.realizedState());
        writeCapturedChanges(generator, references.capturedChanges());
        generator.writeEndObject();
    }

    private static void writeStringArray(JsonGenerator generator, String field, List<String> values)
            throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }

    private static void writeDerived(JsonGenerator generator, Derived derived) throws IOException {
        generator.writeObjectFieldStart(FIELD_DERIVED_FILES);
        writeStringArray(generator, FIELD_EXPECTED_MODIFICATIONS, derived.expectedModifications());
        writeStringArray(generator, FIELD_CONDITIONAL_MODIFICATIONS, derived.conditionalModifications());
        writeStringArray(generator, FIELD_READ_ONLY_REFERENCES, derived.readOnlyReferences());
        generator.writeEndObject();
    }

    private static void writeUnplannedChanges(JsonGenerator generator, List<UnplannedChange> changes)
            throws IOException {
        generator.writeArrayFieldStart(FIELD_UNPLANNED_CHANGES);
        for (var change : changes) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_PATH, change.path());
            generator.writeStringField(FIELD_PROVENANCE, change.provenance().wireName());
            if (change.taskId() == null) {
                generator.writeNullField(FIELD_TASK_ID);
            } else {
                generator.writeStringField(FIELD_TASK_ID, change.taskId());
            }
            if (change.loopBackIteration() == null) {
                generator.writeNullField(FIELD_LOOP_BACK_ITERATION);
            } else {
                generator.writeNumberField(FIELD_LOOP_BACK_ITERATION, change.loopBackIteration());
            }
            ChangeLedgerCodec.writeRemediation(generator, change.remediation());
            generator.writeStringField(FIELD_PHASE, change.phase().wireName());
            writeInstant(generator, FIELD_RECORDED_AT, change.recordedAt());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeRenames(JsonGenerator generator, List<RealizedRename> renames) throws IOException {
        generator.writeArrayFieldStart(FIELD_REALIZED_RENAMES);
        for (var rename : renames) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_FROM, rename.from());
            generator.writeStringField(FIELD_TO, rename.to());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeRealizedState(JsonGenerator generator, RealizedState state) throws IOException {
        generator.writeObjectFieldStart(FIELD_REALIZED_STATE);
        generator.writeStringField(FIELD_STATE, state.state().wireName());
        if (state.cause() == null) {
            generator.writeNullField(FIELD_CAUSE);
        } else {
            generator.writeStringField(FIELD_CAUSE, state.cause().wireName());
        }
        generator.writeStringField(FIELD_BASE_REF, state.baseRef());
        if (state.baseCommitsBehind() == null) {
            generator.writeNullField(FIELD_BASE_COMMITS_BEHIND);
        } else {
            generator.writeNumberField(FIELD_BASE_COMMITS_BEHIND, state.baseCommitsBehind());
        }
        writeInstant(generator, FIELD_CAPTURED_AT, state.capturedAt());
        generator.writeStringField(FIELD_HEAD, state.head());
        writeNullableInteger(generator, FIELD_FILES_TOTAL, state.filesTotal());
        writeNullableInteger(generator, FIELD_INSERTIONS_TOTAL, state.insertionsTotal());
        writeNullableInteger(generator, FIELD_DELETIONS_TOTAL, state.deletionsTotal());
        generator.writeEndObject();
    }

    private static void writeNullableInteger(JsonGenerator generator, String field, @Nullable Integer value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeNumberField(field, value);
        }
    }

    private static void writeCapturedChanges(JsonGenerator generator, @Nullable CapturedChanges captured)
            throws IOException {
        if (captured == null) {
            generator.writeNullField(FIELD_CAPTURED_CHANGES);
            return;
        }
        generator.writeObjectFieldStart(FIELD_CAPTURED_CHANGES);
        writeInstant(generator, FIELD_CAPTURED_AT, captured.capturedAt());
        generator.writeStringField(FIELD_SNAPSHOT_SHA, captured.snapshotSha());
        generator.writeStringField(FIELD_BASE_REF, captured.baseRef());
        generator.writeArrayFieldStart(FIELD_PATHS);
        for (var path : captured.paths()) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_PATH, path.path());
            generator.writeStringField(FIELD_PORCELAIN, path.porcelain());
            generator.writeStringField(FIELD_DIGEST, path.digest());
            generator.writeEndObject();
        }
        generator.writeEndArray();
        writeStringArray(generator, FIELD_COMMITS_AHEAD, captured.commitsAhead());
        generator.writeEndObject();
    }

    private static ReferencesRecord readObject(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        List<String> declaredFiles = null;
        Derived derivedFiles = null;
        var unplannedChanges = new ArrayList<UnplannedChange>();
        List<String> realizedFiles = null;
        var realizedRenames = new ArrayList<RealizedRename>();
        RealizedState realizedState = null;
        CapturedChanges capturedChanges = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> integer(parser, field);
                case FIELD_DECLARED_FILES -> declaredFiles = stringList(parser, field);
                case FIELD_DERIVED_FILES -> derivedFiles = readDerived(parser);
                case FIELD_UNPLANNED_CHANGES -> unplannedChanges.addAll(
                        array(parser, field, ReferencesCodec::readUnplannedChange));
                case FIELD_REALIZED_FILES -> realizedFiles = stringList(parser, field);
                case FIELD_REALIZED_RENAMES -> realizedRenames.addAll(
                        array(parser, field, ReferencesCodec::readRename));
                case FIELD_REALIZED_STATE -> realizedState = readRealizedState(parser);
                case FIELD_CAPTURED_CHANGES -> capturedChanges = parser.currentToken() == JsonToken.VALUE_NULL
                        ? null : readCapturedChanges(parser);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, FIELD_FORMAT_VERSION, FIELD_DECLARED_FILES, FIELD_DERIVED_FILES,
                FIELD_REALIZED_FILES, FIELD_REALIZED_STATE);
        if (declaredFiles == null || derivedFiles == null || realizedFiles == null || realizedState == null) {
            throw unreadable("The references record is missing a required member");
        }
        try {
            return ReferencesRecord.builder()
                    .declaredFiles(declaredFiles)
                    .derivedFiles(derivedFiles)
                    .unplannedChanges(unplannedChanges)
                    .realizedFiles(realizedFiles)
                    .realizedRenames(realizedRenames)
                    .realizedState(realizedState)
                    .capturedChanges(capturedChanges)
                    .build();
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(RECORD, e.getMessage()), e);
        }
    }

    private static Derived readDerived(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_DERIVED_FILES);
        List<String> expected = null;
        var conditional = List.<String>of();
        List<String> readOnly = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_EXPECTED_MODIFICATIONS -> expected = stringList(parser, field);
                case FIELD_CONDITIONAL_MODIFICATIONS -> conditional = stringList(parser, field);
                case FIELD_READ_ONLY_REFERENCES -> readOnly = stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_DERIVED_FILES, FIELD_EXPECTED_MODIFICATIONS, FIELD_READ_ONLY_REFERENCES);
        if (expected == null || readOnly == null) {
            throw unreadable("The derived files are missing a required key");
        }
        try {
            return new Derived(expected, conditional, readOnly);
        } catch (IllegalArgumentException e) {
            throw unreadable(DETAIL_FORMAT.formatted(FIELD_DERIVED_FILES, e.getMessage()), e);
        }
    }

    private static UnplannedChange readUnplannedChange(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String path = null;
        @Nullable Provenance provenance = null;
        @Nullable String taskId = null;
        @Nullable Integer loopBackIteration = null;
        @Nullable RemediationRound remediation = null;
        @Nullable Phase phase = null;
        @Nullable Instant recordedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PATH -> path = string(parser, field);
                case FIELD_PROVENANCE -> provenance = enumValue(string(parser, field), Provenance::fromWireName, field);
                case FIELD_TASK_ID -> taskId = nullableString(parser, field).orElse(null);
                case FIELD_LOOP_BACK_ITERATION -> loopBackIteration = nullableInt(parser, field).orElse(null);
                case FIELD_REMEDIATION -> remediation = ChangeLedgerCodec.nullableRemediation(parser, field)
                        .orElse(null);
                case FIELD_PHASE -> phase = enumValue(string(parser, field), Phase::fromWireName, field);
                case FIELD_RECORDED_AT -> recordedAt = StrictJson.instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_PATH, FIELD_PROVENANCE, FIELD_PHASE, FIELD_RECORDED_AT);
        try {
            return new UnplannedChange(path, provenance, taskId, loopBackIteration, remediation, phase, recordedAt);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private static RealizedRename readRename(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String from = null;
        @Nullable String to = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FROM -> from = string(parser, field);
                case FIELD_TO -> to = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_FROM, FIELD_TO);
        try {
            return new RealizedRename(from, to);
        } catch (NullPointerException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private static RealizedState readRealizedState(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_REALIZED_STATE);
        @Nullable State state = null;
        @Nullable Cause cause = null;
        @Nullable String baseRef = null;
        @Nullable Integer baseCommitsBehind = null;
        @Nullable Instant capturedAt = null;
        @Nullable String head = null;
        @Nullable Integer filesTotal = null;
        @Nullable Integer insertionsTotal = null;
        @Nullable Integer deletionsTotal = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_STATE -> state = enumValue(string(parser, field), State::fromWireName, field);
                case FIELD_CAUSE -> cause = parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : enumValue(string(parser, field), Cause::fromWireName, field);
                case FIELD_BASE_REF -> baseRef = nullableString(parser, field).orElse(null);
                case FIELD_BASE_COMMITS_BEHIND -> baseCommitsBehind = nullableInt(parser, field).orElse(null);
                case FIELD_CAPTURED_AT -> capturedAt = nullableInstant(parser, field).orElse(null);
                case FIELD_HEAD -> head = nullableString(parser, field).orElse(null);
                case FIELD_FILES_TOTAL -> filesTotal = nullableInt(parser, field).orElse(null);
                case FIELD_INSERTIONS_TOTAL -> insertionsTotal = nullableInt(parser, field).orElse(null);
                case FIELD_DELETIONS_TOTAL -> deletionsTotal = nullableInt(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_REALIZED_STATE, FIELD_STATE);
        try {
            return new RealizedState(state, cause, baseRef, baseCommitsBehind, capturedAt, head, filesTotal,
                    insertionsTotal, deletionsTotal);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw unreadable(DETAIL_FORMAT.formatted(FIELD_REALIZED_STATE, e.getMessage()), e);
        }
    }

    private static CapturedChanges readCapturedChanges(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_CAPTURED_CHANGES);
        @Nullable Instant capturedAt = null;
        @Nullable String snapshotSha = null;
        @Nullable String baseRef = null;
        List<CapturedPath> paths = null;
        List<String> commitsAhead = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_CAPTURED_AT -> capturedAt = StrictJson.instant(parser, field);
                case FIELD_SNAPSHOT_SHA -> snapshotSha = string(parser, field);
                case FIELD_BASE_REF -> baseRef = string(parser, field);
                case FIELD_PATHS -> paths = array(parser, field, ReferencesCodec::readCapturedPath);
                case FIELD_COMMITS_AHEAD -> commitsAhead = stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_CAPTURED_CHANGES, FIELD_CAPTURED_AT, FIELD_SNAPSHOT_SHA, FIELD_BASE_REF,
                FIELD_PATHS, FIELD_COMMITS_AHEAD);
        try {
            return new CapturedChanges(capturedAt, snapshotSha, baseRef, paths, commitsAhead);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw unreadable(DETAIL_FORMAT.formatted(FIELD_CAPTURED_CHANGES, e.getMessage()), e);
        }
    }

    private static CapturedPath readCapturedPath(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String path = null;
        @Nullable String porcelain = null;
        @Nullable String digest = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PATH -> path = string(parser, field);
                case FIELD_PORCELAIN -> porcelain = string(parser, field);
                case FIELD_DIGEST -> digest = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_PATH, FIELD_PORCELAIN, FIELD_DIGEST);
        try {
            return new CapturedPath(path, porcelain, digest);
        } catch (NullPointerException e) {
            throw unreadable(DETAIL_FORMAT.formatted(name, e.getMessage()), e);
        }
    }

    private static Optional<Integer> nullableInt(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        var value = integer(parser, field);
        try {
            return Optional.of(Math.toIntExact(value));
        } catch (ArithmeticException e) {
            throw unreadable("'%s' lies outside the int range: %d".formatted(field, value), e);
        }
    }

    private static <T> T enumValue(String text, Function<String, Optional<T>> of,
            String field) {
        return of.apply(text).orElseThrow(() -> unreadable("'%s' has the undeclared value '%s'".formatted(field, text)));
    }
}
