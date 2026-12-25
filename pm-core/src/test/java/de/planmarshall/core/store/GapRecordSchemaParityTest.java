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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The gap record's {@code cause} enumeration is the closed list of Store Schemas § Gap Record, and the file
 * {@code gap-record.schema.json} beside the status codec in {@code pm-core/src/main/resources/de/planmarshall/core/store/}
 * carries every cause the specification names, so the gap record of a fallback validates against it. A gap the
 * pre-merge barrier hands the plan back with names a cause of its own, beside the causes of the fallbacks.
 * <p>
 * The schema is test input (R10): its enumeration and the description of the cause are the contract this test pins. The
 * wire names and the phase and state of the fixture are the contract too; the timestamp is the one the fixture pins.
 */
@EnableGeneratorController
@DisplayName("Gap record schema parity")
class GapRecordSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/gap-record.schema.json";

    // The wire name is the contract: it is the value the specification names for this gap.
    private static final String BASELINE_RED = "baseline_red";

    // The wire names are the contract: they are the values the specification names for these gaps, in its order.
    private static final List<String> CAUSES = List.of("exhausted", "stepped_out", "decided", "infeasible", "condition",
            "provider_refused", "merge_by_operator", "operator_path", "local_only", "files_not_applicable",
            "deliverable_removed", "baseline_red", "pr_closed", "pr_merged");

    // The fixture's phase, state and timestamp are the hand-back's own, so the document is a real gap record.
    private static final String RECORD = """
            {"cause": "%s", "phase": "finalize", "state_id": "finalize.hand-back", "recorded_at": "2026-11-29T00:00:00Z"}
            """;

    // The same hand-back document without its cause, the negative control of the required list.
    private static final String RECORD_WITHOUT_CAUSE = """
            {"phase": "finalize", "state_id": "finalize.hand-back", "recorded_at": "2026-11-29T00:00:00Z"}
            """;

    @Test
    @DisplayName("the gap causes are the specification's wire names, in its order")
    void gapCausesAreTheSpecificationsList() {
        assertEquals(CAUSES, causes(), "the gap causes should be the fixed specification list");
    }

    @Test
    @DisplayName("the record's closed sets and members are the schema's, in its order")
    void recordMatchesTheSchema() {
        var reasons = SchemaResource.array(SchemaResource.object(properties().get("task_reason")).get("enum")).stream()
                .filter(String.class::isInstance).toList();
        var gap = CoreGenerators.gapRecords().next();
        var written = SchemaResource.object(SchemaResource.parse(
                ReplanRecordTest.json(generator -> GapCodec.write(generator, gap))));

        assertAll(
                () -> assertEquals(CAUSES, Arrays.stream(GapRecord.Cause.values()).map(GapRecord.Cause::wireName)
                        .toList(), "the causes of the record are the schema's"),
                () -> assertEquals(reasons, Arrays.stream(GapRecord.TaskReason.values())
                        .map(GapRecord.TaskReason::wireName).toList(), "the task reasons are the schema's"),
                () -> assertEquals(List.copyOf(properties().keySet()), List.copyOf(written.keySet()),
                        "the codec writes the schema's members in order"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(GapRecord.Cause.class)
    @DisplayName("a gap of each cause validates against the file and is read back equal")
    void everyCauseRoundTrips(GapRecord.Cause cause) {
        var gap = CoreGenerators.gapRecords().next(cause);
        var status = ReplanRecordTest.read(WorkflowStatusCodecTest.DOCUMENT).withGaps(List.of(gap));

        assertAll(
                () -> assertEquals(List.of(),
                        violationsOf(ReplanRecordTest.json(generator -> GapCodec.write(generator, gap))),
                        "the written gap should match its schema"),
                () -> assertEquals(List.of(gap), ReplanRecordTest.read(ReplanRecordTest.written(status)).gaps(),
                        "the gap should be read back equal"));
    }

    @Test
    @DisplayName("a gap record of a baseline-red hand-back validates against the file")
    void baselineRedCauseValidates() {
        assertEquals(List.of(), violations(BASELINE_RED), "the baseline-red gap should validate");
    }

    @Test
    @DisplayName("a gap record of a closed or unlanded merge validates against the file")
    void pullRequestEndCausesValidate() {
        assertAll(
                () -> assertEquals(List.of(), violations("pr_closed"),
                        "the closed pull request gap should validate"),
                () -> assertEquals(List.of(), violations("pr_merged"),
                        "the unlanded merge gap should validate"));
    }

    @Test
    @DisplayName("the baseline-red cause names the barrier outcome, what the hand-back lists and the hand-back")
    void baselineRedCauseIsDescribed() {
        var clause = baselineRedClause();

        assertAll(
                () -> assertTrue(clause.contains("baseline_red_required"),
                        "the clause should name the barrier outcome"),
                () -> assertTrue(clause.contains("the hand-back lists the checks and the base commit the read used"),
                        "the clause should name what the hand-back lists"),
                () -> assertTrue(clause.contains("hand-back"),
                        "the clause should name the hand-back"),
                () -> assertFalse(clause.contains("that shows them red"),
                        "the clause should not name a red commit"));
    }

    @Test
    @DisplayName("deliverable_removed is a gap cause, and it stays one beside the new causes")
    void deliverableRemovedIsAGapCause() {
        // the fallback half of the same rule is pinned in pm-workflow, PlanInstanceHeaderTest.deliverableRemovedIsNoFallbackCause
        assertEquals(List.of(), violations("deliverable_removed"),
                "the deliverable-removed gap should validate");
    }

    @Test
    @DisplayName("a gap record whose cause is outside the enumeration is refused")
    void causeOutsideTheEnumerationIsRefused() {
        assertFalse(violations("not_a_gap_cause").isEmpty(),
                "an unlisted cause should be refused");
    }

    @Test
    @DisplayName("a gap record without a cause is refused")
    void causeIsRequired() {
        assertFalse(violationsOf(RECORD_WITHOUT_CAUSE).isEmpty(),
                "a missing cause should be refused");
    }

    private static List<?> violations(String cause) {
        return violationsOf(RECORD.formatted(cause));
    }

    private static List<?> violationsOf(String document) {
        return SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)), document);
    }

    private static List<String> causes() {
        return SchemaResource.array(SchemaResource.object(properties().get("cause")).get("enum")).stream()
                .map(String::valueOf).toList();
    }

    private static String descriptionOfCause() {
        return String.valueOf(SchemaResource.object(properties().get("cause")).get("description"));
    }

    /** @return the baseline_red clause of the cause description, up to the next cause's clause */
    private static String baselineRedClause() {
        var description = descriptionOfCause();
        var start = description.indexOf(BASELINE_RED + ":");
        assertTrue(start >= 0, "the description should carry the baseline-red clause");
        var end = description.indexOf("; pr_closed:", start);
        return end < 0 ? description.substring(start) : description.substring(start, end);
    }

    private static Map<?, ?> properties() {
        return SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
    }
}
