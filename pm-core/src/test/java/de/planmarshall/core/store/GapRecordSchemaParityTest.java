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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;

/**
 * The gap record's {@code cause} enumeration is the closed list of Store Schemas § Gap Record, and the file
 * {@code gap-record.schema.json} beside the status codec in {@code pm-core/src/main/resources/de/planmarshall/core/store/}
 * carries every cause the specification names, so the gap record of a fallback validates against it. A gap the
 * pre-merge barrier hands the plan back with names a cause of its own, beside the causes of the fallbacks.
 * <p>
 * The schema is test input (R10): its enumeration and the description of the cause are the contract this test pins. The
 * wire names and the phase and state of the fixture are the contract too; the timestamp is the one the fixture pins.
 */
@DisplayName("Gap record schema parity")
class GapRecordSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/gap-record.schema.json";

    // The wire names are the contract: they are the values the specification names for these gaps.
    private static final String BASELINE_RED = "baseline_red";

    // The fixture's phase, state and timestamp are the hand-back's own, so the document is a real gap record.
    private static final String RECORD = """
            {"cause": "%s", "phase": "finalize", "state_id": "finalize.hand-back", "recorded_at": "2026-11-29T00:00:00Z"}
            """;

    @Test
    @DisplayName("a gap record of a baseline-red hand-back validates against the file")
    void baselineRedCauseValidates() {
        assertAll(
                () -> assertEquals(List.of(), violations(BASELINE_RED),
                        "the baseline-red gap should validate"),
                () -> assertTrue(causes().contains("files_not_applicable"),
                        "the kept neighbour should stay declared"));
    }

    @Test
    @DisplayName("a gap record of a closed or unlanded merge validates against the file")
    void pullRequestEndCausesValidate() {
        assertAll(
                () -> assertEquals(List.of(), violations("pr_closed"),
                        "the closed pull request gap should validate"),
                () -> assertEquals(List.of(), violations("pr_merged"),
                        "the unlanded merge gap should validate"),
                () -> assertTrue(causes().contains("deliverable_removed"),
                        "the kept neighbour should stay declared"));
    }

    @Test
    @DisplayName("the baseline-red cause names the barrier outcome, what the gap lists and the hand-back")
    void baselineRedCauseIsDescribed() {
        var description = descriptionOfCause();

        assertAll(
                () -> assertTrue(description.contains("baseline_red_required"),
                        "the description should name the barrier outcome"),
                () -> assertTrue(description.contains("the checks and the base commit"),
                        "the description should name what the gap lists"),
                () -> assertTrue(description.contains("hand-back"),
                        "the description should name the hand-back"));
    }

    @Test
    @DisplayName("deliverable_removed is a gap cause, and it stays one beside the new causes")
    void deliverableRemovedIsAGapCause() {
        // the fallback half of the same rule is pinned in pm-workflow, PlanInstanceHeaderTest.deliverableRemovedIsNoFallbackCause
        assertAll(
                () -> assertTrue(causes().contains("deliverable_removed"),
                        "the gap record should carry deliverable_removed"),
                () -> assertTrue(causes().contains(BASELINE_RED),
                        "the gap record should carry the new causes beside it"));
    }

    private static List<?> violations(String cause) {
        return SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)),
                RECORD.formatted(cause));
    }

    private static List<String> causes() {
        return SchemaResource.array(SchemaResource.object(properties().get("cause")).get("enum")).stream()
                .map(String::valueOf).toList();
    }

    private static String descriptionOfCause() {
        return String.valueOf(SchemaResource.object(properties().get("cause")).get("description"));
    }

    private static Map<?, ?> properties() {
        return SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
    }
}
