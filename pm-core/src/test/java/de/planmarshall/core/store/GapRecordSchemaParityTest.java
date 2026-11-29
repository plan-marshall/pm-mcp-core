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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * The gap record's {@code cause} enumeration is the closed list of Store Schemas § Gap Record, and the file
 * {@code gap-record.schema.json} beside the status codec in {@code pm-core/src/main/resources/de/planmarshall/core/store/}
 * carries every cause the specification names, so the gap record of a fallback validates against it. A gap the
 * pre-merge barrier hands the plan back with names a cause of its own, beside the causes of the fallbacks.
 * <p>
 * The schema is test input (R10): its enumeration and the description of each cause are the contract this test pins.
 */
@DisplayName("Gap record schema parity")
class GapRecordSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/gap-record.schema.json";

    // The wire names are the contract: they are the values the specification names for these gaps.
    private static final String BASELINE_RED = "baseline_red";
    private static final String PR_CLOSED = "pr_closed";
    private static final String PR_MERGED = "pr_merged";

    @Test
    @DisplayName("the gap cause of a baseline-red hand-back is in the closed cause enumeration")
    void baselineRedCauseIsDeclared() {
        assertAll(
                () -> assertTrue(causes().contains(BASELINE_RED), "the baseline-red cause should be declared"),
                () -> assertTrue(causes().contains("files_not_applicable"),
                        "the kept neighbour should stay declared"));
    }

    @Test
    @DisplayName("the gap causes of a pull request closed or merged without HEAD are in the enumeration")
    void pullRequestEndCausesAreDeclared() {
        assertAll(
                () -> assertTrue(causes().contains(PR_CLOSED), "the closed pull request cause should be declared"),
                () -> assertTrue(causes().contains(PR_MERGED), "the unlanded merge cause should be declared"),
                () -> assertTrue(causes().contains("deliverable_removed"),
                        "the kept neighbour should stay declared"));
    }

    @Test
    @DisplayName("the baseline-red cause names the barrier outcome, what the gap lists and the hand-back")
    void baselineRedCauseIsDescribed() {
        var description = descriptionOf("cause");

        assertAll(
                () -> assertTrue(description.contains("baseline_red_required")
                                || description.contains(BASELINE_RED),
                        "the description should name the barrier outcome"),
                () -> assertTrue(description.contains("the checks and the base commit"),
                        "the description should name what the gap lists"),
                () -> assertTrue(description.contains("hand-back"),
                        "the description should name the hand-back"));
    }

    @Test
    @DisplayName("deliverable_removed is a gap cause and no fallback cause, as the specification words it")
    void deliverableRemovedIsNoFallback() {
        assertAll(
                () -> assertTrue(causes().contains("deliverable_removed"),
                        "the gap record should carry deliverable_removed"),
                () -> assertTrue(causes().contains("baseline_red"),
                        "the gap record should carry the new causes beside it"));
    }

    private static List<String> causes() {
        return SchemaResource.array(SchemaResource.object(properties().get("cause")).get("enum")).stream()
                .map(String::valueOf).toList();
    }

    private static String descriptionOf(String member) {
        return String.valueOf(SchemaResource.object(properties().get(member)).get("description"));
    }

    private static Map<?, ?> properties() {
        return SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
    }
}
