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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The codec of the plan's history keeps parity with the schema of Store Schemas § The Plan's History (PM-ARCH-11): the
 * members {@link PlanHistoryCodec#write(PlanHistoryLine)} emits for a {@code left} line with a reason are the schema's
 * members in schema order, every member of a line without a reason is required and the optional {@code reason} is
 * not, a {@code reason} on a line that is no {@code left} line violates the schema, the values of {@code event} are
 * the wire names of {@link Event}, the format version is the schema's {@code const}, the bounds of the schema (the
 * {@code maxItems} of the call path, the minimums of {@code seq} and {@code instance_version}, the {@code minLength}
 * of {@code node}, the pattern of {@code outcome} and of {@code reason}) are the limits the codec enforces, and every
 * line the
 * codec writes is valid against the schema. The codec exposes no member
 * list, so the test reads the members of a written line. The schema is the file
 * {@code de/planmarshall/core/store/history-line.schema.json} beside the codec, read from the class path.
 */
@EnableGeneratorController
@DisplayName("Plan history line schema parity")
// The schema file, its member names and the event wire names are contracts; the line values are generated.
class PlanHistorySchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/history-line.schema.json";

    private static Map<?, ?> schema;
    private static Map<?, ?> properties;
    private static Schema validator;

    @BeforeAll
    static void readSchema() {
        schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
        validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
    }

    @Test
    @DisplayName("the members the codec writes are the members of the schema in schema order")
    void membersEqualSchema() {
        var expected = names(properties.keySet());

        var written = names(writtenMembers(reasonLine()).keySet());

        assertAll(
                () -> assertFalse(expected.isEmpty(), "The schema declares the members of a line"),
                () -> assertEquals(expected, written, "The codec writes the schema members in order"));
    }

    @Test
    @DisplayName("every member the codec writes for a line without a reason is required by the schema")
    void requiredEqualsMembers() {
        var written = Set.copyOf(names(writtenMembers(line(Event.ENTERED, null, null)).keySet()));
        var required = Set.copyOf(names(SchemaResource.array(schema.get("required"))));

        assertAll(
                () -> assertEquals(written, required, "The schema requires every member the codec writes"),
                () -> assertFalse(required.contains("reason"), "The reason member is not required"),
                () -> assertFalse(required.contains("caller_path"), "The caller path member is not required"),
                () -> assertTrue(properties.containsKey("caller_path"), "The caller path is a schema member"),
                () -> assertTrue(properties.containsKey("reason"), "The reason is a member of the schema"));
    }

    @Test
    @DisplayName("a left line with a reason is valid, and a reason on another line violates the schema")
    void reasonOnlyOnALeftLine() {
        var reasoned = text(reasonLine());
        var entered = text(line(Event.ENTERED, CoreGenerators.lowerCaseWords(1, 16).next(),
                CoreGenerators.lowerCaseWords(1, 16).next()));
        var injected = entered.substring(0, entered.length() - 1) + ",\"reason\":\""
                + CoreGenerators.lowerCaseWords(1, 16).next() + "\"}";

        assertAll(
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, reasoned),
                        "A left line with a reason is valid"),
                () -> assertFalse(SchemaValidation.validate(validator, injected).isEmpty(),
                        "A reason on an entered line is a violation"));
    }

    @Test
    @DisplayName("a left line with a null outcome and a reason is refused by the schema and the record")
    void reasonWithoutOutcomeIsRefused() {
        var reason = CoreGenerators.lowerCaseWords(1, 16).next();
        var bare = text(line(Event.LEFT, CoreGenerators.lowerCaseWords(1, 16).next(), null));
        var injected = bare.substring(0, bare.length() - 1) + ",\"reason\":\"" + reason + "\"}";
        var withoutOutcome = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION)
                .seq(Generators.longs(1, 1_000_000).next()).event(Event.LEFT)
                .node(Generators.letterStrings(1, 32).next()).callPath(List.of()).outcome(null).reason(reason)
                .instanceVersion(Generators.integers(1, 1_000).next()).at(Instant.EPOCH);

        assertAll(
                () -> assertFalse(SchemaValidation.validate(validator, injected).isEmpty(),
                        "A reason without an outcome is a violation"),
                () -> assertThrows(IllegalArgumentException.class, withoutOutcome::build,
                        "The record refuses a reason without outcome"));
    }

    @Test
    @DisplayName("the events and the format version are those of the schema")
    void valuesEqualSchema() {
        var events = Set.copyOf(names(
                SchemaResource.array(SchemaResource.object(properties.get("event")).get("enum"))));
        var formatVersion = ((Number) SchemaResource.object(properties.get("format_version")).get("const"))
                .intValue();

        assertAll(
                () -> assertEquals(events, Arrays.stream(Event.values()).map(Event::wireName)
                        .collect(Collectors.toUnmodifiableSet()), "The events are the wire names of the schema"),
                () -> assertEquals(PlanHistoryLine.FORMAT_VERSION, formatVersion,
                        "The format version is the schema const"));
    }

    @ParameterizedTest(name = "a written {0} line is valid with and without phase and outcome")
    @EnumSource(Event.class)
    @DisplayName("every line the codec writes is valid against the schema")
    void writtenLinesAreValid(Event event) {
        var bare = text(line(event, null, null));
        var full = text(line(event, CoreGenerators.lowerCaseWords(1, 16).next(),
                CoreGenerators.lowerCaseWords(1, 16).next()));
        var reasoned = text(reasonLine());

        assertAll(
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, bare),
                        "A line without phase and outcome is valid"),
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, full),
                        "A line with phase and outcome is valid"),
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, reasoned),
                        "A left line with a reason is valid"));
    }

    @Test
    @DisplayName("a line with an undeclared member is a violation of the schema")
    void undeclaredMemberIsViolation() {
        var written = text(line(Event.CALLED, CoreGenerators.lowerCaseWords(1, 16).next(), null));
        var extended = written.substring(0, written.length() - 1) + ",\"undeclared_"
                + CoreGenerators.lowerCaseWords(1, 16).next() + "\":1}";

        assertFalse(SchemaValidation.validate(validator, extended).isEmpty(),
                "An undeclared member violates the schema");
    }

    @Test
    @DisplayName("the bounds of the schema are the limits the codec enforces")
    void boundsEqualLimits() {
        var callPathMax = ((Number) SchemaResource.object(properties.get("call_path")).get("maxItems")).intValue();
        var callerPathMax = ((Number) SchemaResource.object(properties.get("caller_path")).get("maxItems"))
                .intValue();
        var seqMin = ((Number) SchemaResource.object(properties.get("seq")).get("minimum")).longValue();
        var versionMin = ((Number) SchemaResource.object(properties.get("instance_version")).get("minimum"))
                .intValue();
        var nodeMin = ((Number) SchemaResource.object(properties.get("node")).get("minLength")).intValue();
        var outcomePattern = Pattern.compile(
                String.valueOf(SchemaResource.object(properties.get("outcome")).get("pattern")));
        var reasonPattern = String.valueOf(SchemaResource.object(properties.get("reason")).get("pattern"));
        var word = CoreGenerators.lowerCaseWords(1, 16).next();
        var notWord = word.toUpperCase(Locale.ROOT);
        var refusedReason = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(seqMin)
                .event(Event.LEFT).node(word).callPath(List.of()).outcome(word).reason(notWord)
                .instanceVersion(versionMin).at(Instant.EPOCH);
        var hyphenatedReason = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(seqMin)
                .event(Event.LEFT).node(word).callPath(List.of()).outcome(word).reason("a-b")
                .instanceVersion(versionMin).at(Instant.EPOCH);

        assertAll(
                () -> assertEquals(PlanHistoryLine.MAX_CALL_PATH, callPathMax,
                        "The call path limit is the schema maxItems"),
                () -> assertEquals(callPathMax, callerPathMax, "The caller path has the call path's limit"),
                () -> assertDoesNotThrow(() -> build(seqMin, versionMin, callPathMax, word),
                        "The codec accepts every schema minimum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> build(seqMin - 1, versionMin, callPathMax, word),
                        "One below the seq minimum is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> build(seqMin, versionMin - 1, callPathMax, word),
                        "One below the version minimum is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> build(seqMin, versionMin, callPathMax + 1, word),
                        "One frame above the maxItems is refused"),
                () -> assertDoesNotThrow(() -> buildNode(nodeMin),
                        "The codec accepts the schema node minimum"),
                () -> assertThrows(IllegalArgumentException.class, () -> buildNode(nodeMin - 1),
                        "One below the node minLength is refused"),
                () -> assertTrue(outcomePattern.matcher(word).matches(),
                        "The schema outcome pattern accepts a word"),
                // These outcomes exercise the underscore and digit contract of the schema pattern.
                () -> assertTrue(outcomePattern.matcher("gate_failed").matches(),
                        "The schema outcome pattern accepts underscores"),
                () -> assertTrue(outcomePattern.matcher("retry2").matches(),
                        "The schema outcome pattern accepts digits"),
                () -> assertDoesNotThrow(() -> build(seqMin, versionMin, callPathMax, "gate_failed"),
                        "The constructor accepts an underscore outcome"),
                () -> assertDoesNotThrow(() -> build(seqMin, versionMin, callPathMax, "retry2"),
                        "The constructor accepts a digit outcome"),
                () -> assertFalse(outcomePattern.matcher(notWord).matches(),
                        "The schema outcome pattern refuses capitals"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> build(seqMin, versionMin, callPathMax, notWord),
                        "The codec refuses what the pattern refuses"),
                () -> assertEquals(outcomePattern.pattern(), PlanHistoryLine.OUTCOME_PATTERN.pattern(),
                        "The codec's outcome pattern is the schema's"),
                () -> assertEquals(reasonPattern, PlanHistoryLine.REASON_PATTERN.pattern(),
                        "The record's reason pattern is the schema's"),
                () -> assertThrows(IllegalArgumentException.class, refusedReason::build,
                        "The record refuses a reason the pattern refuses"),
                () -> assertFalse(PlanHistoryLine.OUTCOME_PATTERN.matcher("1a").matches(),
                        "A digit-first outcome is refused by the codec"),
                () -> assertFalse(PlanHistoryLine.OUTCOME_PATTERN.matcher("_x").matches(),
                        "An underscore-first outcome is refused by the codec"),
                // A hyphenated outcome is an outcome wire name the primitive registry admits.
                () -> assertTrue(outcomePattern.matcher("a-b").matches(),
                        "The schema outcome pattern accepts a hyphen"),
                () -> assertDoesNotThrow(() -> build(seqMin, versionMin, callPathMax, "a-b"),
                        "The codec accepts a hyphenated outcome"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> build(seqMin, versionMin, callPathMax, "1a"),
                        "The codec refuses a digit-first outcome"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> build(seqMin, versionMin, callPathMax, "_x"),
                        "The codec refuses an underscore-first outcome"),
                // A reason keeps the hyphen-free grammar of the registry's reason wire names.
                () -> assertFalse(Pattern.compile(reasonPattern).matcher("a-b").matches(),
                        "The schema reason pattern refuses a hyphen"),
                () -> assertThrows(IllegalArgumentException.class, hyphenatedReason::build,
                        "The record refuses a hyphenated reason"));
    }

    private static PlanHistoryLine buildNode(int nodeLength) {
        var node = nodeLength == 0 ? "" : Generators.letterStrings(nodeLength, nodeLength).next();
        return PlanHistoryLine.of(Generators.longs(1, 1_000_000).next(), Event.LEFT, node, List.of(), null, null,
                Generators.integers(1, 1_000).next(),
                Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()));
    }

    private static PlanHistoryLine build(long seq, int instanceVersion, int callFrames, String outcome) {
        var callPath = Generators.asCollectionGenerator(Generators.letterStrings(1, 16)).list(callFrames);
        return PlanHistoryLine.of(seq, Event.LEFT, Generators.letterStrings(1, 32).next(), callPath, null, outcome,
                instanceVersion, Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()));
    }

    private static PlanHistoryLine line(Event event, @Nullable String phase, @Nullable String outcome) {
        var callPath = Generators.asCollectionGenerator(Generators.letterStrings(1, 16))
                .list(Generators.integers(0, PlanHistoryLine.MAX_CALL_PATH).next());
        return PlanHistoryLine.of(Generators.longs(1, 1_000_000).next(), event, Generators.letterStrings(1, 32).next(),
                callPath, phase, outcome, Generators.integers(1, 1_000).next(),
                Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()));
    }

    /** @return a {@code left} line inside a call whose outcome carries a reason, so every member of the schema is written */
    private static PlanHistoryLine reasonLine() {
        return PlanHistoryLine.builder()
                .formatVersion(PlanHistoryLine.FORMAT_VERSION)
                .seq(Generators.longs(1, 1_000_000).next())
                .event(Event.LEFT)
                .node(Generators.letterStrings(1, 32).next())
                .callPath(List.of(Generators.letterStrings(1, 16).next()))
                .callerPath(List.of(Generators.letterStrings(1, 16).next()))
                .phase(CoreGenerators.lowerCaseWords(1, 16).next())
                .outcome(CoreGenerators.lowerCaseWords(1, 16).next())
                .reason(CoreGenerators.lowerCaseWords(1, 16).next())
                .instanceVersion(Generators.integers(1, 1_000).next())
                .at(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()))
                .build();
    }

    private static String text(PlanHistoryLine line) {
        return new String(PlanHistoryCodec.write(line), UTF_8);
    }

    private static Map<?, ?> writtenMembers(PlanHistoryLine line) {
        return SchemaResource.object(SchemaResource.parse(text(line)));
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }
}
