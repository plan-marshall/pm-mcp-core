/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import lombok.experimental.UtilityClass;

/**
 * Writes the {@link GateFacts} of a gate result as the JSON text {@code JobRecord.gateFacts} keeps unchanged (Job
 * Runtime § Gate Honesty Verification, item 2).
 * <p>
 * The writer emits every member of the schema's {@code gate_facts} object, in the schema's order, so the text a job
 * record stores validates against that block without a rewrite. The {@code reason} of a skipped test is written as JSON
 * {@code null} when the log gave none.
 *
 * @since 0.1
 */
@UtilityClass
public class GateFactsWriter {

    private static final JsonFactory JSON = new JsonFactory();

    private static final String DIMENSION = "dimension";

    private static final String REASON = "reason";

    private static final String TEST = "test";

    /**
     * Writes the facts as JSON text.
     *
     * @param facts the facts to write
     * @return the JSON object as text
     * @throws NullPointerException  if the facts are null
     * @throws UncheckedIOException  if the object cannot be written
     */
    public static String write(GateFacts facts) {
        var out = new ByteArrayOutputStream();
        try (var generator = JSON.createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeStringField("gate_coverage", facts.gateCoverage().name());
            writeDegraded(generator, facts);
            writeStrings(generator, "empty_scope", facts.emptyScope());
            writeSkipped(generator, facts);
            writeSideState(generator, facts.sideState());
            writeLimits(generator, facts.structuralLimits());
            writeUncovered(generator, facts.uncovered());
            writeParity(generator, facts);
            writeUncoveredChanges(generator, facts.uncoveredChanges());
            generator.writeNumberField("diagnostic_paths_outside_root", facts.diagnosticPathsOutsideRoot());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("the gate facts cannot be written", e);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeDegraded(JsonGenerator generator, GateFacts facts) throws IOException {
        generator.writeArrayFieldStart("degraded");
        for (GateFacts.DegradedDimension entry : facts.degraded()) {
            generator.writeStartObject();
            generator.writeStringField(DIMENSION, entry.dimension());
            generator.writeStringField(REASON, entry.reason());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeStrings(JsonGenerator generator, String name, Iterable<String> values) throws IOException {
        generator.writeArrayFieldStart(name);
        for (String value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }

    private static void writeLimits(JsonGenerator generator, Map<String, String> limits) throws IOException {
        generator.writeObjectFieldStart("structural_limits");
        for (Map.Entry<String, String> entry : limits.entrySet()) {
            generator.writeStringField(entry.getKey(), entry.getValue());
        }
        generator.writeEndObject();
    }

    private static void writeUncovered(JsonGenerator generator, GateFacts.Uncovered uncovered) throws IOException {
        generator.writeObjectFieldStart("uncovered");
        writeStrings(generator, "not_at_this_scope", uncovered.notAtThisScope());
        writeStrings(generator, "not_by_this_gate", uncovered.notByThisGate());
        writeStrings(generator, "undeclared", uncovered.undeclared());
        generator.writeEndObject();
    }

    private static void writeParity(JsonGenerator generator, GateFacts facts) throws IOException {
        generator.writeArrayFieldStart("parity_population");
        for (GateFacts.ParityDimension cell : facts.parityPopulation()) {
            generator.writeStartObject();
            generator.writeStringField(DIMENSION, cell.dimension());
            generator.writeStringField("relation", cell.relation().wire());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeSkipped(JsonGenerator generator, GateFacts facts) throws IOException {
        generator.writeArrayFieldStart("skipped_tests");
        for (SkippedTest skipped : facts.skippedTests()) {
            generator.writeStartObject();
            generator.writeStringField("module", skipped.module());
            generator.writeStringField(TEST, skipped.test());
            if (skipped.reason() == null) {
                generator.writeNullField(REASON);
            } else {
                generator.writeStringField(REASON, skipped.reason());
            }
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeSideState(JsonGenerator generator, GateFacts.SideState state) throws IOException {
        generator.writeObjectFieldStart("side_state");
        writeStrings(generator, "paths", state.paths());
        generator.writeNumberField("total", state.total());
        generator.writeEndObject();
    }

    private static void writeUncoveredChanges(JsonGenerator generator, UncoveredChanges uncoveredChanges)
            throws IOException {
        generator.writeObjectFieldStart("uncovered_changes");
        generator.writeStringField("status", uncoveredChanges.status().wireName());
        if (uncoveredChanges.reason() == null) {
            generator.writeNullField(REASON);
        } else {
            generator.writeStringField(REASON, uncoveredChanges.reason().wireName());
        }
        writeStrings(generator, "unresolved_files", uncoveredChanges.unresolvedFiles());
        generator.writeArrayFieldStart("files");
        for (UncoveredChanges.FileRanges fileRanges : uncoveredChanges.files()) {
            generator.writeStartObject();
            generator.writeStringField("file", fileRanges.file());
            generator.writeArrayFieldStart("ranges");
            for (UncoveredChanges.LineRange range : fileRanges.ranges()) {
                generator.writeStartObject();
                generator.writeNumberField("start", range.start());
                generator.writeNumberField("end", range.end());
                generator.writeEndObject();
            }
            generator.writeEndArray();
            generator.writeEndObject();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }
}
