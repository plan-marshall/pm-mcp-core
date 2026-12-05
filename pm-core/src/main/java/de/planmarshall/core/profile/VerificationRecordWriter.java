/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;

/**
 * Writes the verification record of a profile (PM-CLIENT-5, Harness Profiles § Profile Verification): the closed document
 * the {@link VerificationRecord#read} reader accepts, assembled from the stage results and the candidate.
 * <p>
 * The writer holds the record to the same bounds as the reader, and to the rule the reader cannot check: the record it
 * writes holds no path and no free text. Every string is a bounded token of the model-readable character set — an
 * executable is a bare name, an id matches its pattern, a pointer is a JSON Pointer — and a value that carries a path
 * separator, a control character, an environment assignment or a length over the bound is refused rather than shortened
 * into the record. A shape decides only what a shape can tell: a path, an assignment, a control character, a length. A host
 * name, a user name, an environment value written without its {@code NAME=} and a short model output that happen to be
 * bounded tokens are indistinguishable from a legitimate value by shape, so the writer accepts them; the record's members bound them, and {@link VerificationRecord.Tool} and
 * {@link VerificationRecord.Platform} are built by the runner from the verification's own observation, never from the
 * draft.
 * <p>
 * The record it produces is the format version {@value VerificationRecord#FORMAT_VERSION} and the profile schema version
 * {@link ProfileValidator#SCHEMA_VERSION}; it never raises either, because nothing is released yet (R13).
 *
 * @param harnessId     the harness id of the verified profile
 * @param profileDigest the canonical-JSON digest the profile had when it was verified
 * @param verifiedAt    when the verification ran
 * @param tool          the build of the tool whose stages measured the profile
 * @param harness       the harness build the record was measured on
 * @param platform      the platform of the verification
 * @param stages        the stage results by stage name
 * @param values        the candidate's {@code values[]}
 * @since 0.1
 */
@Builder(toBuilder = true)
public record VerificationRecordWriter(String harnessId, String profileDigest, Instant verifiedAt,
VerificationRecord.Tool tool, VerificationRecord.HarnessBuild harness, VerificationRecord.Platform platform,
Map<String, VerificationRecord.Stage> stages, List<CandidateValue> values) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a string breaks the record's bounds, a stage is not a closed stage, a stage
     *                                  carries a result its stage does not record, or the trials are negative
     */
    public VerificationRecordWriter {
        RecordTexts.identifier(harnessId);
        Objects.requireNonNull(profileDigest, "profileDigest");
        if (!profileDigest.matches("sha256:[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Not a sha256: digest");
        }
        Objects.requireNonNull(verifiedAt, "verifiedAt");
        Objects.requireNonNull(tool, "tool");
        RecordTexts.token(tool.version(), "tool.version");
        RecordTexts.token(tool.commit(), "tool.commit");
        Objects.requireNonNull(harness, "harness");
        RecordTexts.token(harness.executable(), "harness.executable");
        RecordTexts.token(harness.version(), "harness.version");
        if (!harness.executableSha256().matches("sha256:[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Not a sha256: executable digest");
        }
        harness.models().forEach(RecordTexts::model);
        Objects.requireNonNull(platform, "platform");
        RecordTexts.token(platform.os(), "platform.os");
        RecordTexts.token(platform.arch(), "platform.arch");
        RecordTexts.token(platform.confinement(), "platform.confinement");
        stages = validateStages(stages, harness.models());
        values = List.copyOf(Objects.requireNonNull(values, "values"));
    }

    private static Map<String, VerificationRecord.Stage> validateStages(Map<String, VerificationRecord.Stage> stages,
            List<String> models) {
        var copy = new LinkedHashMap<>(Objects.requireNonNull(stages, "stages"));
        for (var entry : copy.entrySet()) {
            validateStage(entry.getKey(), entry.getValue(), models);
        }
        return Collections.unmodifiableMap(copy);
    }

    private static void validateStage(String name, VerificationRecord.Stage stage, List<String> models) {
        if (!VerificationRecord.STAGE_NAMES.contains(name)) {
            throw new IllegalArgumentException("Not a stage: " + name);
        }
        Objects.requireNonNull(stage, name);
        for (var result : stage.results().entrySet()) {
            if (!VerificationStages.isResult(name, result.getKey(), result.getValue())) {
                throw new IllegalArgumentException(
                        "The stage '%s' records no result '%s' of '%s'"
                                .formatted(name, result.getKey(), result.getValue()));
            }
        }
        if (stage.trials() != null && !VerificationStages.FAULTS.equals(name)) {
            throw new IllegalArgumentException("Only the stage 'faults' carries trials");
        }
        if (stage.trials() != null && stage.trials() < 0) {
            throw new IllegalArgumentException("The trials of the stage 'faults' are not negative");
        }
        validateStartContext(name, stage, models);
    }

    private static void validateStartContext(String name, VerificationRecord.Stage stage, List<String> models) {
        if (!stage.startContext().isEmpty() && !VerificationStages.USAGE.equals(name)) {
            throw new IllegalArgumentException("Only the stage 'usage' carries a start context");
        }
        for (var context : stage.startContext()) {
            if (!models.contains(context.model())) {
                throw new IllegalArgumentException(
                        "The start-context model is not listed in harness.models: " + context.model());
            }
            if (context.tokens() != null && context.tokens() < 0) {
                throw new IllegalArgumentException("A start-context token count is not negative");
            }
        }
    }

    /**
     * @return the record, UTF-8 encoded, in the canonical JSON its reader accepts
     */
    public byte[] write() {
        var root = new LinkedHashMap<String, JsonNode>();
        root.put("format_version", JsonNode.integer(VerificationRecord.FORMAT_VERSION));
        root.put("harness_id", JsonNode.string(harnessId));
        root.put("profile_schema_version", JsonNode.integer(ProfileValidator.SCHEMA_VERSION));
        root.put("profile_digest", JsonNode.string(profileDigest));
        root.put("verified_at", JsonNode.string(verifiedAt.toString()));
        root.put("tool", object(Map.of("version", tool.version(), "commit", tool.commit())));
        var harnessTree = new LinkedHashMap<String, JsonNode>();
        harnessTree.put("executable", JsonNode.string(harness.executable()));
        harnessTree.put("version", JsonNode.string(harness.version()));
        harnessTree.put("executable_sha256", JsonNode.string(harness.executableSha256()));
        harnessTree.put("models", JsonNode.array(harness.models().stream().map(JsonNode::string).toList()));
        root.put("harness", JsonNode.object(harnessTree));
        var platformTree = new LinkedHashMap<String, JsonNode>();
        platformTree.put("os", JsonNode.string(platform.os()));
        platformTree.put("arch", JsonNode.string(platform.arch()));
        platformTree.put("confinement", JsonNode.string(platform.confinement()));
        root.put("platform", JsonNode.object(platformTree));
        root.put("stages", stagesTree());
        root.put("values", valuesTree());
        return CanonicalJson.write(JsonNode.object(root)).getBytes(StandardCharsets.UTF_8);
    }

    private JsonNode stagesTree() {
        var tree = new LinkedHashMap<String, JsonNode>();
        for (var entry : stages.entrySet()) {
            var stage = new LinkedHashMap<String, JsonNode>();
            stage.put("status", JsonNode.string(entry.getValue().status()));
            if (!entry.getValue().results().isEmpty()) {
                var results = new LinkedHashMap<String, JsonNode>();
                entry.getValue().results().forEach((key, value) -> results.put(key, JsonNode.string(value)));
                stage.put("results", JsonNode.object(results));
            }
            if (entry.getValue().trials() != null) {
                stage.put("trials", JsonNode.integer(entry.getValue().trials()));
            }
            if (!entry.getValue().startContext().isEmpty()) {
                stage.put("start_context", startContext(entry.getValue().startContext()));
            }
            tree.put(entry.getKey(), JsonNode.object(stage));
        }
        return JsonNode.object(tree);
    }

    private static JsonNode startContext(List<ProfileStages.StartContext> startContext) {
        var entries = new ArrayList<JsonNode>();
        for (var context : startContext) {
            var entry = new LinkedHashMap<String, JsonNode>();
            entry.put("class", JsonNode.string(context.workerClass()));
            entry.put("model", JsonNode.string(RecordTexts.model(context.model())));
            entry.put("tokens", context.tokens() == null ? JsonNode.string("unmeasured")
                    : JsonNode.integer(context.tokens()));
            entries.add(JsonNode.object(entry));
        }
        return JsonNode.array(entries);
    }

    private JsonNode valuesTree() {
        var entries = new ArrayList<JsonNode>();
        for (var value : values) {
            var entry = new LinkedHashMap<String, JsonNode>();
            entry.put("pointer", JsonNode.string(value.pointer()));
            entry.put("status", JsonNode.string(value.status().wireName()));
            if (value.code() != null) {
                entry.put("code", JsonNode.string(value.code()));
            }
            if (!value.figures().isEmpty()) {
                var figures = new LinkedHashMap<String, JsonNode>();
                value.figures().forEach((key, figure) -> figures.put(key, JsonNode.integer(figure)));
                entry.put("figures", JsonNode.object(figures));
            }
            entries.add(JsonNode.object(entry));
        }
        return JsonNode.array(entries);
    }

    private static JsonNode object(Map<String, String> members) {
        var tree = new LinkedHashMap<String, JsonNode>();
        members.forEach((key, value) -> tree.put(key, JsonNode.string(value)));
        return JsonNode.object(tree);
    }
}
