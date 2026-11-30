/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.recorded;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.profile.Accumulation;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.profile.VerificationRecord;
import de.planmarshall.core.profile.VerificationStages;

/**
 * One recorded output of a harness version and stage, read from the fixtures below {@code recorded/} (PM-CLIENT-5, Harness
 * Profiles § Profile Verification: "recorded outputs of each harness and version, taken by these stages, are parsing
 * fixtures of the build, so that a changed output format fails a test").
 * <p>
 * The format is one JSON document per harness version and stage, documented in the {@code README.adoc} beside the
 * fixtures. Every fixture is <strong>synthetic</strong> until a real recording replaces it: {@link #synthetic()} is the
 * fixture's own statement, a test refuses a fixture that does not carry it, and no test that reads a fixture claims that a
 * real harness was recorded.
 *
 * @param harness        the harness id the output was taken from
 * @param harnessVersion the version of the harness
 * @param stage          the stage the output was taken by
 * @param accumulation   what the figures of a line are, for the stage {@code usage}
 * @param resultPointer  the profile's result pointer; empty when the format keeps no final line
 * @param synthetic      the fixture's statement that it is not a real recording
 * @param lines          the output lines, in their order
 * @since 0.1
 */
public record RecordedOutput(String harness, String harnessVersion, String stage, Accumulation accumulation,
String resultPointer, boolean synthetic, List<JsonNode> lines) {

    /** The one format version of a recorded output. */
    public static final int FORMAT_VERSION = 1;

    /** The directory of the fixtures on the test classpath. */
    public static final String DIRECTORY = "de/planmarshall/core/profile/recorded/";

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public RecordedOutput {
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(harnessVersion, "harnessVersion");
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(accumulation, "accumulation");
        Objects.requireNonNull(resultPointer, "resultPointer");
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
    }

    /**
     * @param name the file name below {@link #DIRECTORY}
     * @return the recorded output
     * @throws IllegalStateException if the resource is absent
     * @throws ProfileRefusal       if the document does not have the closed shape of a recorded output
     */
    public static RecordedOutput read(String name) {
        try (InputStream in = RecordedOutput.class.getResourceAsStream("/" + DIRECTORY + name)) {
            if (in == null) {
                throw new IllegalStateException("recorded output is absent: " + name);
            }
            return parse(in.readAllBytes(), name);
        } catch (IOException e) {
            throw new IllegalStateException("recorded output could not be read: " + name, e);
        }
    }

    /**
     * @param document the fixture, UTF-8 encoded
     * @param name     the fixture, as a refusal names it
     * @return the recorded output
     * @throws ProfileRefusal if the document does not have the closed shape of a recorded output
     */
    public static RecordedOutput parse(byte[] document, String name) {
        var root = JsonDocument.parse(document, name);
        var version = required(root, name, "format_version").integerValue()
                .orElseThrow(() -> ProfileRefusal.invalid(name, "/format_version", "the version is an integer"));
        if (version != FORMAT_VERSION) {
            throw ProfileRefusal.invalid(name, "/format_version", "the format version is %d".formatted(FORMAT_VERSION));
        }
        var synthetic = required(root, name, "synthetic").booleanValue()
                .orElseThrow(() -> ProfileRefusal.invalid(name, "/synthetic", "the label is a boolean"));
        var stage = text(root, name, "stage");
        if (!VerificationRecord.STAGE_NAMES.contains(stage)) {
            throw ProfileRefusal.invalid(name, "/stage", "not a stage of the verification");
        }
        var accumulation = required(root, name, "accumulation");
        var declared = accumulation.isNull() ? Accumulation.PER_TURN : Accumulation.fromWireName(
                accumulation.text().orElseThrow(() -> ProfileRefusal.invalid(name, "/accumulation",
                        "not an accumulation"))).orElseThrow(
                () -> ProfileRefusal.invalid(name, "/accumulation", "not an accumulation"));
        if (VerificationStages.USAGE.equals(stage) && accumulation.isNull()) {
            throw ProfileRefusal.invalid(name, "/accumulation", "the stage 'usage' declares its accumulation");
        }
        var resultPointer = required(root, name, "result_pointer");
        if (!resultPointer.isNull() && !resultPointer.isString()) {
            throw ProfileRefusal.invalid(name, "/result_pointer", "the result pointer is a string or null");
        }
        var lines = new ArrayList<JsonNode>();
        var recorded = required(root, name, "lines");
        if (!recorded.isArray()) {
            throw ProfileRefusal.invalid(name, "/lines", "the lines are an array");
        }
        for (var index = 0; index < recorded.elements().size(); index++) {
            var line = recorded.elements().get(index);
            if (!line.isObject()) {
                throw ProfileRefusal.invalid(name, "/lines/" + index, "a recorded line is an object");
            }
            lines.add(line);
        }
        return new RecordedOutput(text(root, name, "harness"), text(root, name, "harness_version"),
                stage, declared, resultPointer.isNull() ? "" : resultPointer.text().orElseThrow(), synthetic, lines);
    }

    private static JsonNode required(JsonNode root, String name, String member) {
        return root.member(member)
                .orElseThrow(() -> ProfileRefusal.invalid(name, "/" + member, "the member is missing"));
    }

    private static String text(JsonNode root, String name, String member) {
        var value = required(root, name, member);
        if (!value.isString()) {
            throw ProfileRefusal.invalid(name, "/" + member, "the member is a string");
        }
        return value.text().orElseThrow();
    }
}
