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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The failure envelope keeps parity with {@code failure-envelope.schema.json}: every member the codec writes matches
 * the schema, every required member is enforced by the codec, closed enumerations and bounds match the schema, and
 * valid instances pass JSON Schema validation.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("Failure envelope schema parity")
class FailureEnvelopeSchemaParityTest {

    private static final String RESOURCE = "de/planmarshall/core/store/failure-envelope.schema.json";

    private static String fingerprint() {
        return "%064x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    private static String jobId() {
        return "b-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    private static Instant recordedAt() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static FailureEnvelope sampleFull() {
        var token = CoreGenerators.lowerCaseWords(6, 12).next().replace(' ', '-');
        return FailureEnvelope.builder()
                .failureId("FL-1")
                .gatherJobId(jobId())
                .gatherStateId("state-" + token)
                .failureClass(FailureClass.BUILD)
                .kind("compile")
                .source("src-" + token)
                .file("src/" + token + ".java")
                .line(Generators.integers(1, 5000).next())
                .message(CoreGenerators.lowerCaseWords(4, 10).next())
                .fingerprint(fingerprint())
                .excerptUri("pm://plan/" + token + "/builds/" + jobId() + "/log")
                .baseline(true)
                .gate("gate-" + token)
                .waivable(false)
                .recordedAt(recordedAt())
                .build();
    }

    private static byte[] written() {
        return FailureEnvelopeCodec.write(sampleFull());
    }

    @Test
    @DisplayName("the envelope's members are exactly the schema's members")
    void recordMembers() {
        var schema = SchemaParity.load(RESOURCE);
        var diffs = new TreeSet<>(SchemaParity.memberDiffs(SchemaParity.members(written()), schema));

        assertEquals(new TreeSet<String>(), diffs, "the envelope's members should equal the file's");
    }

    @Test
    @DisplayName("the required members of the record are the schema's required members")
    void recordRequiredMembers() {
        var schema = SchemaParity.load(RESOURCE);

        assertAll(
                () -> assertFalse(SchemaParity.required(schema).isEmpty(), "the schema declares required members"),
                () -> assertEquals(Set.copyOf(SchemaParity.required(schema)),
                        SchemaParity.requiredByCodec(written(), FailureEnvelopeCodec::read),
                        "the required envelope members should match"));
    }

    @Test
    @DisplayName("the failure class enum matches the schema enum and build kinds are closed")
    void enumsAndClosedBuildKinds() {
        var schema = SchemaParity.load(RESOURCE);

        assertAll(
                () -> assertEquals(SchemaParity.enumOf(schema, "class"),
                        SchemaParity.wireNames(FailureClass.values(), FailureClass::wireName),
                        "the failure classes should equal the schema enum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> sampleFull().toBuilder().kind("made_up").build(),
                        "build class should refuse an undeclared kind"));
    }

    /**
     * The closed kinds of a class as the description of {@code kind} lists them: the lists {@code a|b|c}, a kind added
     * with {@code or}, or the one kind of a class that has no list.
     */
    private static Set<String> kindsOf(FailureClass failureClass) {
        var property = SchemaResource.object(SchemaResource.object(SchemaResource.load(RESOURCE).get("properties"))
                .get("kind"));
        var listed = Arrays.stream(String.valueOf(property.get("description")).replace("Closed per class: ", "")
                .split("; ")).filter(part -> part.startsWith(failureClass.wireName() + " ")).findFirst().orElseThrow()
                .substring(failureClass.wireName().length() + 1);
        return Pattern.compile("[a-z_]+(?:\\|[a-z_]+)+| or [a-z_]+|^[a-z_]+\\.$").matcher(listed).results()
                .flatMap(match -> Arrays.stream(match.group().replace(" or ", "").replace(".", "").split("\\|")))
                .collect(Collectors.toSet());
    }

    private static boolean accepts(FailureClass failureClass, String kind) {
        try {
            return kind.equals(sampleFull().toBuilder().failureClass(failureClass).kind(kind).build().kind());
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    @ParameterizedTest(name = "class {0}")
    @EnumSource(FailureClass.class)
    @DisplayName("every class accepts each kind the schema lists for it and refuses every other")
    void kindsAreClosedForEveryClass(FailureClass failureClass) {
        var listed = kindsOf(failureClass);
        // the kinds of the other classes, and names the gatherings once used that the schema never listed
        var candidates = Stream.concat(Arrays.stream(FailureClass.values()).flatMap(other -> kindsOf(other).stream()),
                Stream.of("timed_out", "gate_failed", "findings", "not_wired", "refused_hard"));

        assertAll("The kinds of the class",
                () -> assertEquals(listed, failureClass.kinds(), "the class declares the kinds of the schema"),
                () -> assertEquals(listed, candidates.filter(kind -> accepts(failureClass, kind))
                        .collect(Collectors.toSet()), "the record accepts the kinds of the schema"));
    }

    @Test
    @DisplayName("the written document validates against failure-envelope.schema.json")
    void validatesAgainstJsonSchema() {
        var validator = SchemaValidation.compile(SchemaResource.text(RESOURCE));
        var json = new String(written(), StandardCharsets.UTF_8);
        var minimal = sampleFull().toBuilder()
                .gatherJobId(null)
                .file(null)
                .line(null)
                .excerptUri(null)
                .baseline(false)
                .gate(null)
                .build();
        var minimalJson = new String(FailureEnvelopeCodec.write(minimal), StandardCharsets.UTF_8);

        assertAll(
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, json),
                        "a full failure envelope passes schema validation"),
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, minimalJson),
                        "a minimal failure envelope passes validation"));
    }

    @Test
    @DisplayName("round-trips both full and minimal envelopes and omits baseline default on read")
    void roundTripsAndBounds() {
        var full = sampleFull();
        var fullRoundTrip = FailureEnvelopeCodec.read(Path.of("failures.jsonl"), FailureEnvelopeCodec.write(full));
        var minimalJson = """
                {"format_version":1,"failure_id":"FL-2","gather_job_id":null,"gather_state_id":"verify",\
                "class":"build","kind":"unparsed","source":"unknown","message":"tool failed",\
                "fingerprint":"%s","waivable":false,"recorded_at":"2026-10-22T10:00:00Z"}"""
                .formatted(fingerprint())
                .getBytes(StandardCharsets.UTF_8);
        var parsedMinimal = FailureEnvelopeCodec.read(Path.of("failures.jsonl"), minimalJson);

        assertAll(
                () -> assertEquals(full, fullRoundTrip, "full envelope round-trips cleanly"),
                () -> assertFalse(parsedMinimal.baseline(), "omitted baseline defaults to false"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> full.toBuilder().line(0).build(),
                        "line below minimum one should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> full.toBuilder().message("x".repeat(401)).build(),
                        "message exceeding 400 code points is refused"),
                () -> assertEquals(400,
                        FailureEnvelopeCodec
                                .read(Path.of("failures.jsonl"),
                                        FailureEnvelopeCodec.write(full.toBuilder().message("a".repeat(400)).build()))
                                .message()
                                .codePointCount(0, 400),
                        "400 code points preserved by envelope and codec"));
    }

    @Test
    @DisplayName("the comparison detects missing or extra schema members")
    void negativeControls() {
        var schema = SchemaParity.load(RESOURCE);

        assertAll(
                () -> assertEquals(List.of("file-only:synthetic"),
                        SchemaParity.withFileOnly(SchemaParity.members(written()), schema, "synthetic"),
                        "only the extra file member is reported"),
                () -> assertEquals(List.of("record-only:kind"),
                        SchemaParity.withRecordOnly(SchemaParity.members(written()), schema, "kind"),
                        "only the missing schema member is reported"));
    }
}
