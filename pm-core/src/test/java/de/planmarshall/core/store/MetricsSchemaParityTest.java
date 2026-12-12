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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.HarnessUsage.UnmeasuredReason;
import de.planmarshall.core.store.MetricsRow.CauseClass;
import de.planmarshall.core.store.MetricsRow.DurationBasis;
import de.planmarshall.core.store.MetricsRow.Form;
import de.planmarshall.core.store.MetricsRow.Outcome;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.Population;
import de.planmarshall.core.store.MetricsRow.SpendClass;

/**
 * The metrics store and its two row schemas keep parity with {@code store-schemas/05}: the document's members and
 * required members are the file's, the task row and the worker-idle row carry every member the file declares for
 * them, and the enumerations of both rows are the file's closed sets. The worker-idle row's control proves a written
 * row is valid and that the comparison reports a member only one side has; the file-only and record-only negative
 * controls prove each direction of that report.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertAll entry builds its value under test in the assertion, by design
@DisplayName("Metrics store schema parity")
class MetricsSchemaParityTest {

    private static final String RESOURCE = "de/planmarshall/core/store/metrics.schema.json";
    private static final String TASK_ROW = "taskRow";
    private static final String WORKER_IDLE_ROW = "workerIdleRow";

    /** Contract: the queue-task id grammar ({@code ^qt-[0-9a-f]{16}$}); the value behind it is drawn. */
    private static String queueTaskId() {
        return "qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    /** Contract: the job id grammar ({@code ^l-[0-9a-f]{16}$}); the value behind it is drawn. */
    private static String jobId() {
        return "l-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    private static Instant recordedAt() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static byte[] written() {
        return MetricsCodec.write(new MetricsCodec.Document(List.of(row()), List.of(), List.of()));
    }

    private static byte[] writtenIdle() {
        return MetricsCodec.write(new MetricsCodec.Document(List.of(), List.of(idleRow()), List.of()));
    }

    private static MetricsRow row() {
        var usage = new HarnessUsage(Measurement.measured(1), Measurement.measured(2), Measurement.measured(3),
                Measurement.measured(4), Measurement.measured(5), Measurement.measured(6), null, null);
        return MetricsRow.builder().queueTaskId(queueTaskId()).attempt(1).role("implementer").jobId(jobId())
                .generationId(jobId()).harness("opencode").harnessVersion("1").model("model").effort("high")
                .servedModels(ServedModels.of(List.of("model"))).form(Form.FRESH).phase(Phase.PHASE_5_EXECUTE).stepId("step").envelopeId(null).predictedCost(null)
                .yieldReason(null).outcome(Outcome.SUBMITTED).continuation(null)
                .causeClass(CauseClass.BENIGN).spendClass(SpendClass.SUBMITTED).population(Population.MODEL_JOB)
                .usage(usage).durationMs(1L).durationBasis(DurationBasis.PROCESS).queuedMs(1L).consultationOf(null)
                .recordedAt(recordedAt()).build();
    }

    private static WorkerIdleRow idleRow() {
        var usage = new HarnessUsage(Measurement.measured(1), Measurement.measured(2), Measurement.measured(3),
                Measurement.measured(4), Measurement.measured(5), Measurement.measured(6), null, null);
        return new WorkerIdleRow(jobId(), "implementer", "opencode", "1", "model", usage,
                Generators.integers(0, 10).next(), recordedAt());
    }

    private static Map<?, ?> taskRow() {
        return SchemaParity.object(SchemaParity.array(SchemaParity.document(written()).get("rows")).getFirst());
    }

    private static Map<?, ?> idleRowDocument() {
        return SchemaParity.object(SchemaParity.array(SchemaParity.document(writtenIdle()).get("rows")).getFirst());
    }

    /** @return the {@code $defs} declaration of the named row kind */
    private static Map<?, ?> rowSchema(String name) {
        return SchemaParity.object(SchemaParity.object(SchemaParity.load(RESOURCE).get("$defs")).get(name));
    }

    @Test
    @DisplayName("the members and required members of the document are the file's")
    void documentMembers() {
        var schema = SchemaParity.load(RESOURCE);
        var document = written();

        assertAll(
                () -> assertFalse(SchemaParity.properties(schema).isEmpty(), "the schema declares members"),
                () -> assertEquals(List.of(), SchemaParity.memberDiffs(SchemaParity.members(document), schema),
                        "the document members should equal the schema"),
                () -> assertEquals(Set.copyOf(SchemaParity.required(schema)),
                        SchemaParity.requiredByCodec(document, MetricsCodec::read),
                        "the required document members should match"),
                () -> assertEquals(1,
                        ((Number) SchemaParity.member(schema, "format_version").get("const")).intValue(),
                        "the schema's format version stays 1"),
                () -> assertEquals(1, ((Number) SchemaParity.document(document).get("format_version")).intValue(),
                        "the codec's written format version stays 1"));
    }

    @Test
    @DisplayName("the members of the task row are the file's, with no deviation")
    void taskRowMembers() {
        var schema = SchemaParity.object(SchemaParity.object(SchemaParity.load(RESOURCE).get("$defs"))
                .get(TASK_ROW));

        assertAll(
                () -> assertFalse(SchemaParity.properties(schema).isEmpty(), "the task row schema declares members"),
                () -> assertEquals(List.of(), SchemaParity.memberDiffs(SchemaParity.members(taskRow()), schema),
                        "the task row members should equal the schema"),
                () -> assertTrue(Set.copyOf(SchemaParity.members(taskRow()))
                                .containsAll(SchemaParity.required(schema)),
                        "the task row should carry every required member"),
                () -> assertTrue(SchemaParity.required(schema).contains("served_models"),
                        "the task row requires its served models"),
                () -> assertTrue(SchemaParity.members(taskRow()).contains("served_models"),
                        "the written row carries its served models"));
    }

    @Test
    @DisplayName("the served models are an array of distinct identifiers or unmeasured")
    void servedModelsShape() {
        var schema = SchemaParity.object(SchemaParity.object(SchemaParity.load(RESOURCE).get("$defs"))
                .get(TASK_ROW));
        var servedModels = SchemaParity.object(SchemaParity.member(schema, "served_models"));
        var alternatives = SchemaParity.array(servedModels.get("oneOf"));
        var array = SchemaParity.object(alternatives.getFirst());
        var items = SchemaParity.object(array.get("items"));
        var unmeasured = SchemaParity.object(alternatives.get(1));

        assertAll(
                () -> assertEquals("array", array.get("type"), "the measured form is an array"),
                () -> assertEquals(1, SchemaParity.bound(array, "minItems"), "an empty array is no value"),
                () -> assertEquals(true, array.get("uniqueItems"), "the identifiers are distinct"),
                () -> assertEquals(1, SchemaParity.bound(items, "minLength"), "an identifier is not empty"),
                () -> assertEquals(128, SchemaParity.bound(items, "maxLength"),
                        "an identifier has at most 128 characters"),
                () -> assertEquals("unmeasured", unmeasured.get("const"), "the other form is unmeasured"));
    }

    @Test
    @DisplayName("a row of the sanity-check phase round-trips and an unknown phase is refused")
    void sanityCheckPhaseRoundTrip() {
        var written = MetricsCodec.write(new MetricsCodec.Document(
                List.of(row().withPhase(Phase.PHASE_SANITY_CHECK)), List.of(), List.of()));
        var unknownPhase = new String(written, StandardCharsets.UTF_8)
                .replace("\"phase\":\"phase-sanity-check\"", "\"phase\":\"phase-7-unknown\"");

        var file = Path.of("metrics-sanity-check.json");

        assertAll(
                () -> assertEquals(Phase.PHASE_SANITY_CHECK,
                        MetricsCodec.read(file, written).taskRows().getFirst().phase(),
                        "the sanity-check phase value should round-trip"),
                () -> assertThrows(StoreRefusal.class, () -> MetricsCodec.read(file,
                                unknownPhase.getBytes(StandardCharsets.UTF_8)),
                        "an undeclared phase value should be refused"));
    }

    @Test
    @DisplayName("the row refuses an attempt below the file's minimum")
    void taskRowLimits() {
        var schema = SchemaParity.object(SchemaParity.object(SchemaParity.load(RESOURCE).get("$defs"))
                .get(TASK_ROW));

        assertAll(
                () -> assertEquals(1, SchemaParity.bound(SchemaParity.member(schema, "attempt"), "minimum"),
                        "the file's attempt minimum stays 1"),
                () -> assertThrows(IllegalArgumentException.class, () -> row().withAttempt(0),
                        "the row should refuse an attempt below its minimum"));
    }

    @Test
    @DisplayName("the enumerations of the task row are the file's closed sets")
    void taskRowEnumerations() {
        var schema = SchemaParity.object(SchemaParity.object(SchemaParity.load(RESOURCE).get("$defs"))
                .get(TASK_ROW));
        var phase = SchemaParity.object(SchemaParity.object(SchemaParity.load(RESOURCE).get("$defs")).get("phase"));

        assertAll(
                () -> assertEquals(Set.copyOf(SchemaParity.array(phase.get("enum")).stream().map(String::valueOf)
                                .toList()),
                        SchemaParity.wireNames(Phase.values(), Phase::wireName),
                        "the phases should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "form"),
                        SchemaParity.wireNames(Form.values(), Form::wireName),
                        "the forms should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "outcome"),
                        SchemaParity.wireNames(Outcome.values(), Outcome::wireName),
                        "the outcomes should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "cause_class"),
                        SchemaParity.wireNames(CauseClass.values(), CauseClass::wireName),
                        "the cause classes should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "spend_class"),
                        SchemaParity.wireNames(SpendClass.values(), SpendClass::wireName),
                        "the spend classes should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "population"),
                        SchemaParity.wireNames(Population.values(), Population::wireName),
                        "the populations should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "duration_basis"),
                        SchemaParity.wireNames(DurationBasis.values(), DurationBasis::wireName),
                        "the duration bases should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "unmeasured_reason"),
                        SchemaParity.wireNames(UnmeasuredReason.values(), UnmeasuredReason::wireName),
                        "the unmeasured reasons should equal the schema enum"));
    }

    @Test
    @DisplayName("the members of the worker-idle row are the file's")
    void workerIdleRowMembers() {
        var schema = rowSchema(WORKER_IDLE_ROW);

        assertAll(
                () -> assertFalse(SchemaParity.properties(schema).isEmpty(),
                        "the worker-idle schema declares members"),
                () -> assertEquals(SchemaParity.properties(schema), SchemaParity.members(idleRowDocument()),
                        "the worker-idle members should equal the schema"));
    }

    @Test
    @DisplayName("the required members of the worker-idle row are the file's, in its order")
    void workerIdleRowRequiredMembers() {
        var schema = rowSchema(WORKER_IDLE_ROW);

        assertEquals(SchemaParity.required(schema), SchemaParity.members(idleRowDocument()),
                "the row writes exactly the required members in order");
    }

    @Test
    @DisplayName("the enumerations of the worker-idle row are the file's")
    void workerIdleRowEnumerations() {
        var schema = rowSchema(WORKER_IDLE_ROW);

        assertAll(
                () -> assertEquals(WorkerIdleRow.KIND, SchemaParity.member(schema, "kind").get("const"),
                        "the worker-idle kind is the codec's"),
                () -> assertEquals(WorkerIdleRow.POPULATION, SchemaParity.member(schema, "population").get("const"),
                        "the worker-idle population is the codec's"),
                () -> assertEquals(SchemaParity.enumOf(schema, "unmeasured_reason"),
                        SchemaParity.wireNames(UnmeasuredReason.values(), UnmeasuredReason::wireName),
                        "the unmeasured reasons should equal the schema enum"));
    }

    @Test
    @DisplayName("a written worker-idle row is valid, and the comparison reports a member only one side has")
    void workerIdleRowControls() {
        var schema = rowSchema(WORKER_IDLE_ROW);
        var written = idleRowDocument();
        var validator = SchemaValidation.compile(SchemaResource.text(RESOURCE));

        assertAll(
                () -> assertEquals(List.of(),
                        SchemaValidation.validate(validator,
                                SchemaParity.text(SchemaParity.document(writtenIdle()))),
                        "the written worker-idle document is valid"),
                () -> assertEquals(List.of("file-only:synthetic_member"),
                        SchemaParity.withFileOnly(SchemaParity.members(written), schema, "synthetic_member"),
                        "the extra file member should be reported"),
                () -> assertEquals(List.of("record-only:kind"),
                        SchemaParity.withRecordOnly(SchemaParity.members(written), schema, "kind"),
                        "the missing file member should be reported"));
    }

    @Test
    @DisplayName("the comparison reports a member the file has and the document lacks")
    void fileOnlyNegativeControl() {
        var diffs = SchemaParity.withFileOnly(SchemaParity.members(written()), SchemaParity.load(RESOURCE),
                "synthetic_member");

        assertEquals(List.of("file-only:synthetic_member"), diffs, "the extra file member should be reported");
    }

    @Test
    @DisplayName("the comparison reports a member the document has and the file lacks")
    void recordOnlyNegativeControl() {
        var diffs = SchemaParity.withRecordOnly(SchemaParity.members(written()), SchemaParity.load(RESOURCE), "rows");

        assertEquals(List.of("record-only:rows"), diffs, "the missing file member should be reported");
    }
}
