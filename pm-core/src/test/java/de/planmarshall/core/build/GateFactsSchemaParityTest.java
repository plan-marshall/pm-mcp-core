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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordCodec;
import de.planmarshall.core.store.SchemaParity;

/**
 * The written {@code gate_facts} object keeps parity with the schema block of Store Schemas § Job Record (R10, PM-EXEC-4):
 * every member in schema order, every member required, the enumerations of the verdict and the parity relation, the
 * side-state bounds, and every written document validates against the block. The schema block is read through
 * {@link SchemaResource}, and a document that breaks it is refused, so the validation is not vacuous.
 *
 * @since 0.1
 */
// Every datum in this class is a contract: the schema file, its members and bounds are the specification.
@DisplayName("Gate facts schema parity")
class GateFactsSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/job-record.schema.json";

    private static Map<?, ?> gateFactsSchema;
    private static Map<?, ?> gateFactsProperties;

    @BeforeAll
    static void readSchema() {
        Map<?, ?> schema = SchemaResource.load(SCHEMA);
        gateFactsSchema = SchemaResource.object(
                SchemaResource.object(schema.get("properties")).get("gate_facts"));
        gateFactsProperties = SchemaResource.object(gateFactsSchema.get("properties"));
    }

    private static GateFacts facts() {
        return GateFacts.derive(
                List.of("mypy(production)", "module-tests [whole-tree pytest]"),
                List.of(new GateFacts.DegradedDimension("mypy(test)", "freshness suspect")),
                List.of("ruff"),
                Set.of("mypy(production)", "mypy(test)", "module-tests"),
                Set.of("mypy(production)", "mypy(test)", "ruff", "plugin-doctor", "module-tests"))
                .withSkippedTests(List.of(
                        new SkippedTest("pm-core", "com.example.DisabledTest.hidden", "not applicable"),
                        new SkippedTest("pm-core", "com.example.OtherTest.off", null)))
                .withSideState(new GateFacts.SideState(List.of(".marshall/tmp/fixture.json"), 3))
                .withUncoveredChanges(new UncoveredChanges(UncoveredChanges.Status.DERIVED, null, List.of(),
                        List.of(new UncoveredChanges.FileRanges("src/App.java",
                                List.of(new UncoveredChanges.LineRange(10, 12))))));
    }

    private static String written() {
        return GateFactsWriter.write(facts());
    }

    @Test
    @DisplayName("the written members are the schema's members in schema order")
    void membersEqualSchema() {
        List<String> expected = gateFactsProperties.keySet().stream().map(String::valueOf).toList();

        assertAll("the written members equal the schema's",
                () -> assertEquals(9, expected.size(), "the schema declares nine members"),
                () -> assertEquals(expected, SchemaParity.members(written().getBytes(StandardCharsets.UTF_8)),
                        "the written members follow the schema order"),
                () -> assertEquals(Set.copyOf(expected),
                        Set.copyOf(SchemaResource.array(gateFactsSchema.get("required")).stream()
                                .map(String::valueOf).toList()),
                        "every member of the block is required"));
    }

    @Test
    @DisplayName("the values of the verdict and the parity relation are those of the schema")
    void enumerationsEqualSchema() {
        Set<String> verdicts = SchemaParity.values(gateFactsProperties.get("gate_coverage"));
        Map<?, ?> parityItems = SchemaResource.object(
                SchemaResource.object(gateFactsProperties.get("parity_population")).get("items"));
        Set<String> relations = SchemaParity.values(
                SchemaResource.object(SchemaResource.object(parityItems.get("properties")).get("relation")));

        Map<?, ?> uncoveredProperties = SchemaResource.object(
                SchemaResource.object(gateFactsProperties.get("uncovered_changes")).get("properties"));
        Set<String> uncoveredStatuses = SchemaParity.values(SchemaResource.object(uncoveredProperties.get("status")));
        Set<String> uncoveredReasons = SchemaParity.array(
                SchemaResource.object(uncoveredProperties.get("reason")).get("enum"))
                .stream()
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .collect(Collectors.toUnmodifiableSet());

        assertAll("the enumerations equal the schema's",
                () -> assertEquals(verdicts, SchemaParity.wireNames(GateCoverage.values(), Enum::name),
                        "the verdicts are the schema's verdicts"),
                () -> assertEquals(relations,
                        SchemaParity.wireNames(GateFacts.ParityDimension.Relation.values(),
                                GateFacts.ParityDimension.Relation::wire),
                        "the parity relations are the schema's relations"),
                () -> assertEquals(uncoveredStatuses,
                        SchemaParity.wireNames(UncoveredChanges.Status.values(), UncoveredChanges.Status::wireName),
                        "uncovered_changes status values match schema"),
                () -> assertEquals(uncoveredReasons,
                        SchemaParity.wireNames(UncoveredChanges.NotDerivedReason.values(),
                                UncoveredChanges.NotDerivedReason::wireName),
                        "uncovered_changes reason values match schema"));
    }

    @Test
    @DisplayName("the side state and the skipped test carry the schema's members and bounds")
    void sideStateAndSkippedTestEqualSchema() {
        Map<?, ?> sideState = SchemaResource.object(gateFactsProperties.get("side_state"));
        Map<?, ?> skippedItems = SchemaResource.object(
                SchemaResource.object(gateFactsProperties.get("skipped_tests")).get("items"));
        Map<?, ?> skippedProperties = SchemaResource.object(skippedItems.get("properties"));

        assertAll("the typed members equal the schema's",
                () -> assertEquals(GateFacts.SideState.MAX_PATHS,
                        SchemaParity.bound(SchemaResource.object(sideState.get("properties")).get("paths"),
                                "maxItems"),
                        "the side state lists at most the schema's paths"),
                () -> assertEquals(GateFacts.SideState.MAX_PATH,
                        SchemaParity.bound(SchemaResource.object(SchemaResource.object(
                                        SchemaResource.object(sideState.get("properties")).get("paths")).get("items")),
                                "maxLength"),
                        "a side-state path is at most the schema's length"),
                () -> assertEquals(SkippedTest.MAX_TEST,
                        SchemaParity.bound(SchemaResource.object(skippedProperties.get("test")), "maxLength"),
                        "a skipped-test name is at most the schema's length"),
                () -> assertEquals(SkippedTest.MAX_REASON,
                        SchemaParity.bound(SchemaResource.object(skippedProperties.get("reason")), "maxLength"),
                        "a skip reason is at most the schema's length"),
                () -> assertEquals(Set.of("module", "test", "reason"), skippedProperties.keySet().stream()
                                .map(String::valueOf).collect(Collectors.toUnmodifiableSet()),
                        "a skipped test names module, test and reason"),
                () -> assertEquals(Set.of("module", "test", "reason"),
                        SchemaResource.array(skippedItems.get("required")).stream().map(String::valueOf)
                                .collect(Collectors.toUnmodifiableSet()),
                        "every skipped-test member is required"));
    }

    @Test
    @DisplayName("the written object validates against the gate_facts schema block")
    void writtenObjectValidates() {
        String document = written();
        String notDerivedDocument = GateFactsWriter.write(facts().withUncoveredChanges(
                new UncoveredChanges(UncoveredChanges.Status.NOT_DERIVED,
                        UncoveredChanges.NotDerivedReason.NO_LINE_DATA, List.of("src/App.java"), List.of())));
        var schema = SchemaValidation.compile(SchemaParity.text(gateFactsSchema));

        assertAll(
                () -> assertEquals(List.of(), SchemaValidation.validate(schema, document),
                        "the written gate facts should validate against the block"),
                () -> assertEquals(List.of(), SchemaValidation.validate(schema, notDerivedDocument),
                        "not_derived gate facts validate cleanly"));
    }

    @Test
    @DisplayName("a document that breaks the block is refused, so the validation is not vacuous")
    void invalidDocumentIsRefused() {
        Map<String, Object> extended = new LinkedHashMap<>();
        SchemaParity.document(written().getBytes(StandardCharsets.UTF_8))
                .forEach((name, value) -> extended.put(String.valueOf(name), value));
        extended.put("unexpected_member", true);
        var schema = SchemaValidation.compile(SchemaParity.text(gateFactsSchema));

        assertFalse(SchemaValidation.validate(schema, SchemaParity.text(extended)).isEmpty(),
                "an added member must break the closed gate_facts block");
    }

    @Test
    @DisplayName("the skip reason is null in the written object where the log gave none")
    void nullSkipReasonIsWritten() {
        Map<?, ?> document = SchemaParity.document(written().getBytes(StandardCharsets.UTF_8));
        List<?> skipped = SchemaResource.array(document.get("skipped_tests"));

        assertAll("the written skips",
                () -> assertEquals(2, skipped.size(), "both skipped tests are written"),
                () -> assertEquals("not applicable",
                        SchemaResource.object(skipped.getFirst()).get("reason"), "the read reason is kept"),
                () -> assertNull(SchemaResource.object(skipped.get(1)).get("reason"),
                        "the absent reason is written as JSON null"),
                () -> assertFalse(SchemaResource.array(document.get("parity_population")).isEmpty(),
                        "the written parity population is non-empty"));
    }

    @Test
    @DisplayName("the job record keeps the written text as the gate facts it was given")
    void jobRecordKeepsTheTextUnchanged() {
        String text = written();
        var jobRecord = JobRecord.builder()
                .jobId(new JobId("b-0123456789abcdef"))
                .execution(Execution.PROCESS)
                .scope(new Scope(Scope.Type.PROJECT, null))
                .budgetKey("build:verify")
                .budgetSeconds(600)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .argvDigest("0123456789abcdef".repeat(4))
                .status(Status.QUEUED)
                .confinement(Confinement.UNAVAILABLE)
                .egress(JobRecord.Egress.UNENFORCED)
                .createdAt(Instant.parse("2026-12-12T10:00:00Z"))
                .clampedValues(List.of())
                .gateFacts(text)
                .build();

        var reread = JobRecordCodec.read(Path.of("job.json"), JobRecordCodec.write(jobRecord));

        assertAll("the job record keeps the text",
                () -> assertEquals(text, jobRecord.gateFacts(), "the record holds the written text"),
                () -> assertEquals(SchemaParity.document(text.getBytes(StandardCharsets.UTF_8)),
                        SchemaParity.document(reread.gateFacts().getBytes(StandardCharsets.UTF_8)),
                        "the codec round-trips the object unchanged"));
    }
}
