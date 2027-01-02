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

import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Expect;
import de.planmarshall.core.store.ChangeLedgerRecord.ExpectResult;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord.TestFile;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;

/**
 * Reads and writes one line of a {@code change-ledger.jsonl} (Store Schemas § Change Ledger Record).
 * <p>
 * One record is one JSON object; the codec reads exactly the declared fields, each at most once, and writes every one
 * of them, {@code null} where the kind does not use it, so a line this codec wrote is read back to the same record.
 * The file format version is checked by the append-only store before the record is read.
 *
 * @since 0.1
 */
@UtilityClass
public class ChangeLedgerCodec {

    private static final String FIELD_KIND = "kind";
    private static final String FIELD_WORKTREE_SHA = "worktree_sha";
    private static final String FIELD_WORKTREE_SHA_VERSION = "worktree_sha_version";
    private static final String FIELD_WORKTREE_SHA_FAILURE = "worktree_sha_failure";
    private static final String FIELD_GATE_KIND = "gate_kind";
    private static final String FIELD_BUILD_SYSTEM = "build_system";
    private static final String FIELD_OUTCOME = "outcome";
    private static final String FIELD_DURATION_MS = "duration_ms";
    private static final String FIELD_JOB_ID = "job_id";
    private static final String FIELD_COMMIT_SHA = "commit_sha";
    private static final String FIELD_CHANGED_PATHS = "changed_paths";
    private static final String FIELD_CHANGE_ORIGIN = "change_origin";
    private static final String FIELD_REMEDIATION = "remediation";
    private static final String FIELD_REMEDIATION_CLASS = "remediation_class";
    private static final String FIELD_ROUND = "round";

    /** The members the remediation of a fix must declare, in the schema's order. */
    static final List<String> REMEDIATION_REQUIRED = List.of(FIELD_REMEDIATION_CLASS, FIELD_ROUND);
    private static final String FIELD_EXPECT = "expect";
    private static final String FIELD_EXPECT_RESULT = "expect_result";
    private static final String FIELD_HEAD = "head";
    private static final String FIELD_DIRTY_PATHS = "dirty_paths";
    private static final String FIELD_TEST_FILES = "test_files";
    private static final String FIELD_FAILED_TESTS = "failed_tests";
    private static final String FIELD_MODULES = "modules";
    private static final String FIELD_PATH = "path";
    private static final String FIELD_DIFF_DIGEST = "diff_digest";

    /** The members a test file of a build row must declare, in the schema's order. */
    static final List<String> TEST_FILE_REQUIRED = List.of(FIELD_PATH, FIELD_DIFF_DIGEST);
    private static final String FIELD_BASELINE = "baseline";
    private static final String FIELD_DELIVERABLE_ID = "deliverable_id";
    private static final String FIELD_TASK_ID = "task_id";
    private static final String FIELD_RECORDED_AT = "recorded_at";
    private static final String FIELD_COMMAND = "command";
    private static final String FIELD_FAILURE = "failure";
    private static final String FIELD_EXIT_CODE = "exit_code";
    private static final String FIELD_SIGNAL = "signal";
    private static final String FIELD_MERGE_BASE = "merge_base";
    private static final String FIELD_BASE_COMMIT = "base_commit";
    private static final String FIELD_PROOF_SOURCE = "proof_source";
    private static final String FIELD_DIAGNOSTICS_DIGEST = "diagnostics_digest";
    private static final String FIELD_FINGERPRINTS = "fingerprints";

    /**
     * @param row the record
     * @return the record as one JSON object, UTF-8 encoded, without a newline
     */
    public static byte[] write(ChangeLedgerRecord row) {
        Objects.requireNonNull(row, "row");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, ChangeLedgerRecord.FORMAT_VERSION);
            generator.writeStringField(FIELD_KIND, row.kind().wireName());
            generator.writeStringField(FIELD_WORKTREE_SHA, row.worktreeSha());
            generator.writeNumberField(FIELD_WORKTREE_SHA_VERSION, row.worktreeShaVersion());
            writeWorktreeShaFailure(generator, row.worktreeShaFailure());
            writeNullableString(generator, FIELD_GATE_KIND, row.gateKind());
            writeNullableString(generator, FIELD_BUILD_SYSTEM, row.buildSystem());
            writeNullableString(generator, FIELD_OUTCOME, row.outcome() == null ? null
                    : row.outcome().wireName());
            writeNullableLong(generator, FIELD_DURATION_MS, row.durationMs());
            writeNullableString(generator, FIELD_JOB_ID, row.jobId());
            writeNullableString(generator, FIELD_COMMIT_SHA, row.commitSha());
            generator.writeArrayFieldStart(FIELD_CHANGED_PATHS);
            for (var path : row.changedPaths()) {
                generator.writeString(path);
            }
            generator.writeEndArray();
            writeNullableString(generator, FIELD_CHANGE_ORIGIN, row.changeOrigin() == null ? null
                    : row.changeOrigin().wireName());
            writeRemediation(generator, row.remediation());
            writeNullableString(generator, FIELD_EXPECT, row.expect() == null ? null : row.expect().wireName());
            writeNullableString(generator, FIELD_EXPECT_RESULT,
                    row.expectResult() == null ? null : row.expectResult().wireName());
            writeNullableString(generator, FIELD_HEAD, row.head());
            generator.writeArrayFieldStart(FIELD_DIRTY_PATHS);
            for (var path : row.dirtyPaths()) {
                generator.writeString(path);
            }
            generator.writeEndArray();
            generator.writeArrayFieldStart(FIELD_TEST_FILES);
            for (var testFile : row.testFiles()) {
                generator.writeStartObject();
                generator.writeStringField(FIELD_PATH, testFile.path());
                generator.writeStringField(FIELD_DIFF_DIGEST, testFile.diffDigest());
                generator.writeEndObject();
            }
            generator.writeEndArray();
            generator.writeArrayFieldStart(FIELD_FAILED_TESTS);
            for (var identity : row.failedTests()) {
                generator.writeString(identity);
            }
            generator.writeEndArray();
            generator.writeArrayFieldStart(FIELD_MODULES);
            for (var module : row.modules()) {
                generator.writeString(module);
            }
            generator.writeEndArray();
            writeBaseline(generator, row.baseline());
            writeNullableString(generator, FIELD_DELIVERABLE_ID, row.deliverableId());
            writeNullableString(generator, FIELD_TASK_ID, row.taskId());
            writeInstant(generator, FIELD_RECORDED_AT, row.recordedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Change-ledger record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the ledger file the record was read from, named by a refusal
     * @param document the bytes of one line, UTF-8 encoded
     * @return the record
     * @throws StoreRefusal if the line is unreadable
     */
    public static ChangeLedgerRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, ChangeLedgerRecord.FORMAT_VERSION, ChangeLedgerCodec::readRecord);
    }

    /**
     * Writes the member {@code worktree_sha_failure}, {@code null} when the digest was read. The task record's codec
     * writes the same member of a held submit through it.
     */
    static void writeWorktreeShaFailure(JsonGenerator generator, @Nullable WorktreeShaFailure failure)
            throws IOException {
        if (failure == null) {
            generator.writeNullField(FIELD_WORKTREE_SHA_FAILURE);
            return;
        }
        generator.writeObjectFieldStart(FIELD_WORKTREE_SHA_FAILURE);
        generator.writeArrayFieldStart(FIELD_COMMAND);
        for (var argument : failure.command()) {
            generator.writeString(argument);
        }
        generator.writeEndArray();
        generator.writeStringField(FIELD_FAILURE, failure.failure().wireName());
        writeNullableInteger(generator, FIELD_EXIT_CODE, failure.exitCode());
        writeNullableInteger(generator, FIELD_SIGNAL, failure.signal());
        generator.writeEndObject();
    }

    /**
     * Writes the member {@code remediation}, {@code null} when the record belongs to no remediation fix. The references
     * record's codec writes the same member of an unplanned change through it.
     */
    static void writeRemediation(JsonGenerator generator, @Nullable RemediationRound remediation) throws IOException {
        if (remediation == null) {
            generator.writeNullField(FIELD_REMEDIATION);
            return;
        }
        generator.writeObjectFieldStart(FIELD_REMEDIATION);
        generator.writeStringField(FIELD_REMEDIATION_CLASS, remediation.remediationClass().wireName());
        generator.writeNumberField(FIELD_ROUND, remediation.round());
        generator.writeEndObject();
    }

    private static void writeBaseline(JsonGenerator generator, @Nullable Baseline baseline) throws IOException {
        if (baseline == null) {
            generator.writeNullField(FIELD_BASELINE);
            return;
        }
        generator.writeObjectFieldStart(FIELD_BASELINE);
        generator.writeStringField(FIELD_GATE_KIND, baseline.gateKind());
        generator.writeStringField(FIELD_MERGE_BASE, baseline.mergeBase());
        generator.writeStringField(FIELD_BASE_COMMIT, baseline.baseCommit());
        generator.writeStringField(FIELD_PROOF_SOURCE, baseline.proofSource().wireName());
        generator.writeStringField(FIELD_DIAGNOSTICS_DIGEST, baseline.diagnosticsDigest());
        generator.writeArrayFieldStart(FIELD_FINGERPRINTS);
        for (var fingerprint : baseline.fingerprints()) {
            generator.writeString(fingerprint);
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeNullableString(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    private static void writeNullableLong(JsonGenerator generator, String field, @Nullable Long value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeNumberField(field, value);
        }
    }

    private static void writeNullableInteger(JsonGenerator generator, String field, @Nullable Integer value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeNumberField(field, value);
        }
    }

    private static ChangeLedgerRecord readRecord(JsonParser parser) throws IOException {
        @Nullable Kind kind = null;
        @Nullable String worktreeSha = null;
        @Nullable Integer worktreeShaVersion = null;
        @Nullable WorktreeShaFailure failure = null;
        @Nullable String gateKind = null;
        @Nullable String buildSystem = null;
        @Nullable Outcome outcome = null;
        @Nullable Long durationMs = null;
        @Nullable String jobId = null;
        @Nullable String commitSha = null;
        List<String> changedPaths = List.of();
        @Nullable ChangeOrigin changeOrigin = null;
        @Nullable RemediationRound remediation = null;
        @Nullable Expect expect = null;
        @Nullable ExpectResult expectResult = null;
        @Nullable String head = null;
        List<String> dirtyPaths = List.of();
        List<TestFile> testFiles = List.of();
        List<String> failedTests = List.of();
        List<String> modules = List.of();
        @Nullable Baseline baseline = null;
        @Nullable String deliverableId = null;
        @Nullable String taskId = null;
        @Nullable Instant recordedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> parser.skipChildren();
                case FIELD_KIND -> kind = enumValue(parser, field, Kind::fromWireName);
                case FIELD_WORKTREE_SHA -> worktreeSha = string(parser, field);
                case FIELD_WORKTREE_SHA_VERSION -> worktreeShaVersion = intValue(parser, field);
                case FIELD_WORKTREE_SHA_FAILURE -> failure = nullableWorktreeShaFailure(parser, field).orElse(null);
                case FIELD_GATE_KIND -> gateKind = nullableString(parser, field).orElse(null);
                case FIELD_BUILD_SYSTEM -> buildSystem = nullableString(parser, field).orElse(null);
                case FIELD_OUTCOME -> outcome = nullableEnum(parser, field, Outcome::fromWireName).orElse(null);
                case FIELD_DURATION_MS -> durationMs = nullableLong(parser, field).orElse(null);
                case FIELD_JOB_ID -> jobId = nullableString(parser, field).orElse(null);
                case FIELD_COMMIT_SHA -> commitSha = nullableString(parser, field).orElse(null);
                case FIELD_CHANGED_PATHS -> changedPaths = stringList(parser, field);
                case FIELD_CHANGE_ORIGIN -> changeOrigin = nullableEnum(parser, field, ChangeOrigin::fromWireName)
                        .orElse(null);
                case FIELD_REMEDIATION -> remediation = nullableRemediation(parser, field).orElse(null);
                case FIELD_EXPECT -> expect = nullableEnum(parser, field, Expect::fromWireName).orElse(null);
                case FIELD_EXPECT_RESULT -> expectResult = nullableEnum(parser, field, ExpectResult::fromWireName)
                        .orElse(null);
                case FIELD_HEAD -> head = nullableString(parser, field).orElse(null);
                case FIELD_DIRTY_PATHS -> dirtyPaths = stringList(parser, field);
                case FIELD_TEST_FILES -> testFiles = StrictJson.array(parser, field, ChangeLedgerCodec::readTestFile);
                case FIELD_FAILED_TESTS -> failedTests = stringList(parser, field);
                case FIELD_MODULES -> modules = stringList(parser, field);
                case FIELD_BASELINE -> baseline = nullableBaseline(parser, field).orElse(null);
                case FIELD_DELIVERABLE_ID -> deliverableId = nullableString(parser, field).orElse(null);
                case FIELD_TASK_ID -> taskId = nullableString(parser, field).orElse(null);
                case FIELD_RECORDED_AT -> recordedAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "change-ledger record", FIELD_KIND, FIELD_WORKTREE_SHA, FIELD_WORKTREE_SHA_VERSION,
                FIELD_RECORDED_AT);
        try {
            return ChangeLedgerRecord.builder().kind(kind).worktreeSha(worktreeSha)
                    .worktreeShaVersion(worktreeShaVersion).worktreeShaFailure(failure).gateKind(gateKind)
                    .buildSystem(buildSystem).outcome(outcome).durationMs(durationMs).jobId(jobId)
                    .commitSha(commitSha)
                    .changedPaths(changedPaths).changeOrigin(changeOrigin).remediation(remediation)
                    .expect(expect).expectResult(expectResult).head(head).dirtyPaths(dirtyPaths).testFiles(testFiles).failedTests(failedTests)
                    .modules(modules).baseline(baseline).deliverableId(deliverableId).taskId(taskId)
                    .recordedAt(recordedAt).build();
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    /**
     * Reads the member {@code worktree_sha_failure}; the task record's codec reads the same member of a held submit
     * through it.
     */
    static Optional<WorktreeShaFailure> nullableWorktreeShaFailure(JsonParser parser, String field)
            throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        requireObject(parser, field);
        @Nullable List<String> command = null;
        WorktreeShaFailure.@Nullable FailureKind failure = null;
        @Nullable Integer exitCode = null;
        @Nullable Integer signal = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = nextField(parser, seen);
            switch (name) {
                case FIELD_COMMAND -> command = stringList(parser, name);
                case FIELD_FAILURE -> failure = enumValue(parser, name,
                        WorktreeShaFailure.FailureKind::fromWireName);
                case FIELD_EXIT_CODE -> exitCode = nullableInteger(parser, name).orElse(null);
                case FIELD_SIGNAL -> signal = nullableInteger(parser, name).orElse(null);
                default -> throw undeclared(name);
            }
        }
        requireFields(seen, field, FIELD_COMMAND, FIELD_FAILURE);
        return Optional.of(new WorktreeShaFailure(command, failure, exitCode, signal));
    }

    /**
     * Reads the member {@code remediation}; the references record's codec reads the same member of an unplanned change
     * through it.
     */
    static Optional<RemediationRound> nullableRemediation(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        requireObject(parser, field);
        @Nullable RemediationClass remediationClass = null;
        var round = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = nextField(parser, seen);
            switch (name) {
                case FIELD_REMEDIATION_CLASS -> remediationClass = enumValue(parser, name,
                        RemediationClass::fromWireName);
                case FIELD_ROUND -> round = intValue(parser, name);
                default -> throw undeclared(name);
            }
        }
        requireFields(seen, field, REMEDIATION_REQUIRED.toArray(String[]::new));
        try {
            return Optional.of(new RemediationRound(remediationClass, round));
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static Optional<Baseline> nullableBaseline(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        requireObject(parser, field);
        @Nullable String gateKind = null;
        @Nullable String mergeBase = null;
        @Nullable String baseCommit = null;
        Baseline.@Nullable ProofSource proofSource = null;
        @Nullable String diagnosticsDigest = null;
        @Nullable List<String> fingerprints = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = nextField(parser, seen);
            switch (name) {
                case FIELD_GATE_KIND -> gateKind = string(parser, name);
                case FIELD_MERGE_BASE -> mergeBase = string(parser, name);
                case FIELD_BASE_COMMIT -> baseCommit = string(parser, name);
                case FIELD_PROOF_SOURCE -> proofSource = enumValue(parser, name, Baseline.ProofSource::fromWireName);
                case FIELD_DIAGNOSTICS_DIGEST -> diagnosticsDigest = string(parser, name);
                case FIELD_FINGERPRINTS -> fingerprints = stringList(parser, name);
                default -> throw undeclared(name);
            }
        }
        requireFields(seen, field, FIELD_GATE_KIND, FIELD_MERGE_BASE, FIELD_BASE_COMMIT, FIELD_PROOF_SOURCE,
                FIELD_DIAGNOSTICS_DIGEST, FIELD_FINGERPRINTS);
        return Optional.of(new Baseline(gateKind, mergeBase, baseCommit, proofSource, diagnosticsDigest, fingerprints));
    }

    private static TestFile readTestFile(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String path = null;
        @Nullable String diffDigest = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PATH -> path = string(parser, field);
                case FIELD_DIFF_DIGEST -> diffDigest = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, TEST_FILE_REQUIRED.toArray(String[]::new));
        try {
            return new TestFile(path, diffDigest);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static Optional<Integer> nullableInteger(JsonParser parser, String field) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty() : Optional.of(intValue(parser, field));
    }

    /** Reads an integer that must fit an {@code int}; an out-of-range value is a refusal, never an overflow. */
    private static int intValue(JsonParser parser, String field) throws IOException {
        var value = integer(parser, field);
        try {
            return Math.toIntExact(value);
        } catch (ArithmeticException e) {
            throw unreadable("'%s' lies outside the int range: %d".formatted(field, value), e);
        }
    }

    private static Optional<Long> nullableLong(JsonParser parser, String field) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty() : Optional.of(integer(parser, field));
    }

    private static <T> T enumValue(JsonParser parser, String field, Function<String, Optional<T>> of)
            throws IOException {
        var name = string(parser, field);
        return of.apply(name)
                .orElseThrow(() -> unreadable("'%s' has the undeclared value '%s'".formatted(field, name)));
    }

    private static <T> Optional<T> nullableEnum(JsonParser parser, String field,
            Function<String, Optional<T>> of) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty() : Optional.of(enumValue(parser, field, of));
    }
}
