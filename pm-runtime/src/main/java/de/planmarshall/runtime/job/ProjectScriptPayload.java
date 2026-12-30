/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ProjectEnrolment.WorkerKind;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;

/**
 * What a project script reads on its standard input and answers on its standard output (PM-EXT-5): the payloads of
 * {@code project-script-input-v1.schema.json} and {@code project-script-output-v1.schema.json}.
 * <p>
 * A job log holds both streams of a script. Its answer is therefore the last line of either that starts a JSON object, on
 * one line; whatever the script prints before it stays in the log.
 *
 * @since 0.1
 */
@UtilityClass
class ProjectScriptPayload {

    private static final String VERSION_MEMBER = "format_version";
    private static final String STATUS = "status";
    private static final String SUMMARY = "summary";
    private static final String FACTS = "facts";
    private static final String FINDINGS = "findings";
    private static final String SEVERITY = "severity";
    private static final String MESSAGE = "message";
    private static final String CATEGORY = "category";

    /** The format version of both payloads. */
    static final int FORMAT_VERSION = 1;

    /** The members of the answer, in the order of the schema. */
    static final List<String> OUTPUT_MEMBERS =
            List.of(VERSION_MEMBER, STATUS, SUMMARY, FACTS, FINDINGS, "diagnostics");

    /** The members of a finding, in the order of the schema. */
    static final List<String> FINDING_MEMBERS =
            List.of("file", "line", "column", CATEGORY, "rule_id", SEVERITY, MESSAGE);

    /** The severities of a finding, in the order of the schema. */
    static final List<String> SEVERITIES = List.of("blocker", "critical", "major", "minor", "info");

    /** The longest summary of an answer. */
    static final int MAX_SUMMARY = 160;

    /** The longest message of a finding. */
    static final int MAX_MESSAGE = 1000;

    /** What a script says about its own run. It is evidence and never the outcome of the job. */
    enum Status {
        SUCCEEDED("succeeded"), FAILED("failed"), INDETERMINATE("indeterminate");

        private final String wireName;

        Status(String wireName) {
            this.wireName = wireName;
        }

        String wireName() {
            return wireName;
        }

        private static Status of(String text) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(text)).findFirst()
                    .orElseThrow(() -> StrictJson.unreadable("'status' is not a status: " + text));
        }
    }

    /**
     * The run a script is told of.
     *
     * @param jobId         the job
     * @param planId        its plan; {@code null} for a job of another scope
     * @param workerKind    what the script serves
     * @param workspaceRoot the root of the project's checkout
     * @param worktree      the working tree of the run
     * @param worktreeSha   the digest of that tree
     */
    @Builder
    record Input(JobId jobId, @Nullable String planId, WorkerKind workerKind, Path workspaceRoot, Path worktree,
    String worktreeSha) {
    }

    /**
     * What a script answered.
     *
     * @param status   its status
     * @param summary  its summary
     * @param findings how many findings it reports
     */
    record Output(Status status, String summary, int findings) {
    }

    /** @return the payload of a run without parameters */
    static byte[] write(Input input) {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            generator.writeStartObject();
            generator.writeNumberField(VERSION_MEMBER, FORMAT_VERSION);
            generator.writeStringField("job_id", input.jobId().value());
            generator.writeStringField("plan_id", input.planId());
            generator.writeStringField("worker_kind", input.workerKind().wireName());
            generator.writeStringField("workspace_root", input.workspaceRoot().toString());
            generator.writeStringField("worktree_path", input.worktree().toString());
            generator.writeStringField("worktree_sha", input.worktreeSha());
            generator.writeNullField("base_commit_sha");
            generator.writeObjectFieldStart("parameters");
            generator.writeEndObject();
            generator.writeArrayFieldStart("changed_files");
            generator.writeEndArray();
            generator.writeNullField("log_file_path");
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The input of " + input.jobId() + " cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param log    the log of the job, named by a refusal
     * @param output the output of the script
     * @return its answer; empty when it gave none or one that does not keep to the schema
     */
    static Optional<Output> read(Path log, String output) {
        var answer = output.lines().filter(line -> line.startsWith("{")).reduce((_, last) -> last);
        try {
            return answer.map(line -> StrictJson.read(log, line.getBytes(StandardCharsets.UTF_8), FORMAT_VERSION,
                    ProjectScriptPayload::document));
        } catch (StoreRefusal _) {
            return Optional.empty();
        }
    }

    private static Output document(JsonParser parser) throws IOException {
        @Nullable Status status = null;
        @Nullable String summary = null;
        var findings = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case VERSION_MEMBER -> parser.skipChildren();
                case STATUS -> status = Status.of(StrictJson.string(parser, field));
                case SUMMARY -> summary = text(parser, field, MAX_SUMMARY);
                case FACTS -> {
                    StrictJson.requireObject(parser, field);
                    parser.skipChildren();
                }
                case FINDINGS -> findings = StrictJson.array(parser, field, ProjectScriptPayload::finding).size();
                case "diagnostics" -> StrictJson.stringList(parser, field);
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, "script output", VERSION_MEMBER, STATUS, SUMMARY, FACTS, FINDINGS);
        if (status == null || summary == null) {
            throw StrictJson.unreadable("the script output has no status or summary");
        }
        return new Output(status, summary, findings);
    }

    /** Checks a finding; how many there are is all the settlement of the job asks for. */
    private static String finding(JsonParser parser, String name) throws IOException {
        StrictJson.requireObject(parser, name);
        Set<String> seen = new HashSet<>();
        var message = "";
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case "file", "rule_id" -> StrictJson.nullableString(parser, field);
                case "line", "column" -> position(parser, field);
                case CATEGORY -> StrictJson.string(parser, field);
                case SEVERITY -> severity(parser, field);
                case MESSAGE -> message = text(parser, field, MAX_MESSAGE);
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, "finding", CATEGORY, SEVERITY, MESSAGE);
        return message;
    }

    private static void severity(JsonParser parser, String field) throws IOException {
        var severity = StrictJson.string(parser, field);
        if (!SEVERITIES.contains(severity)) {
            throw StrictJson.unreadable("'%s' is not a severity: %s".formatted(field, severity));
        }
    }

    private static void position(JsonParser parser, String field) throws IOException {
        var token = parser.currentToken();
        // the schema takes 1.0 for an integer as well, and sets no upper bound
        if (token != JsonToken.VALUE_NULL && !(token.isNumeric() && isPositiveInteger(parser.getDecimalValue()))) {
            throw StrictJson.unreadable("'%s' is an integer from 1".formatted(field));
        }
    }

    private static boolean isPositiveInteger(BigDecimal number) {
        return number.signum() > 0 && number.stripTrailingZeros().scale() <= 0;
    }

    private static String text(JsonParser parser, String field, int longest) throws IOException {
        var text = StrictJson.string(parser, field);
        // the schema counts characters, of which some take two units of a string
        if (text.isEmpty() || text.codePointCount(0, text.length()) > longest) {
            throw StrictJson.unreadable("'%s' has 1 to %d characters".formatted(field, longest));
        }
        return text;
    }
}
