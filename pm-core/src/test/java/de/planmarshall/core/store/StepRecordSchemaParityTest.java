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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * {@link StepRecord} and {@link Firing} keep parity with the schema's {@code steps.*} in both directions: every closed
 * value and pattern the code writes is the schema's, and every value the schema enumerates is one the code accepts.
 */
@EnableGeneratorController
@DisplayName("Step record schema parity")
class StepRecordSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/status.schema.json";
    private static final Map<?, ?> STEP_PROPERTIES = SchemaResource.object(SchemaResource.object(
            SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"))
                    .get("steps")).get("additionalProperties")).get("properties"));
    private static final Map<?, ?> SKIP_BASIS_PROPERTIES = SchemaResource.object(
            SchemaResource.object(STEP_PROPERTIES.get("skip_basis")).get("properties"));
    private static final Map<?, ?> FIRING_PROPERTIES = SchemaResource.object(
            SchemaResource.object(SchemaResource.object(STEP_PROPERTIES.get("firings")).get("items"))
                    .get("properties"));
    private static final Map<?, ?> PROPOSAL_PROPERTIES = SchemaResource.object(
            SchemaResource.object(SchemaResource.object(FIRING_PROPERTIES.get("proposals")).get("items"))
                    .get("properties"));

    @Test
    @DisplayName("the outcome enum is the schema's in both directions")
    void outcomeEnumParity() {
        assertBidirectional("outcome", StepRecord.Outcome.values(),
                Arrays.stream(StepRecord.Outcome.values()).map(StepRecord.Outcome::wireName).toList(),
                STEP_PROPERTIES.get("outcome"));
    }

    @Test
    @DisplayName("the skip-basis verdict enum is the schema's in both directions")
    void verdictEnumParity() {
        var schema = nonNullEnum(SKIP_BASIS_PROPERTIES.get("verdict"));
        assertAll("skip-basis verdict",
                () -> assertEquals(sorted(schema), sorted(StepRecord.VERDICT_NAMES),
                        "the schema and production verdict sets are equal"),
                () -> assertEquals(sorted(StepRecord.VERDICT_NAMES), sorted(schema),
                        "the production verdicts are exactly the schema's"));
    }

    @Test
    @DisplayName("the closed sets of landing delivery and assurance verdict are the schema's in both directions")
    void closedSetsParity() {
        assertAll("closed sets",
                () -> assertEquals(sorted(nonNullEnum(STEP_PROPERTIES.get("landing_delivery"))),
                        sorted(StepRecord.LANDING_DELIVERIES), "landing delivery matches the schema"),
                () -> assertEquals(sorted(StepRecord.LANDING_DELIVERIES),
                        sorted(nonNullEnum(STEP_PROPERTIES.get("landing_delivery"))),
                        "the schema landing delivery values are the production set"),
                () -> assertEquals(sorted(nonNullEnum(STEP_PROPERTIES.get("assurance_verdict"))),
                        sorted(StepRecord.ASSURANCE_VERDICTS), "assurance verdict matches the schema"),
                () -> assertEquals(sorted(StepRecord.ASSURANCE_VERDICTS),
                        sorted(nonNullEnum(STEP_PROPERTIES.get("assurance_verdict"))),
                        "the schema assurance verdicts are the production set"));
    }

    @Test
    @DisplayName("the firing cause and outcome enums are the schema's in both directions")
    void firingEnumsParity() {
        assertAll("firing enums",
                () -> assertEquals(sorted(nonNullEnum(FIRING_PROPERTIES.get("cause"))),
                        sorted(Arrays.stream(Firing.Cause.values()).map(Firing.Cause::wireName).toList()),
                        "the firing cause enum matches the schema"),
                () -> assertEquals(sorted(nonNullEnum(FIRING_PROPERTIES.get("outcome"))),
                        sorted(Arrays.stream(Firing.Outcome.values()).map(Firing.Outcome::wireName).toList()),
                        "the firing outcome enum matches the schema"));
    }

    @Test
    @DisplayName("the head, job, task, waiver and proposal patterns and bounds are the schema's")
    void patternsAndBoundsParity() {
        var headPattern = String.valueOf(SchemaResource.object(STEP_PROPERTIES.get("head_at_completion"))
                .get("pattern"));
        var waiverPattern = concise(String.valueOf(SchemaResource.object(STEP_PROPERTIES.get("waiver_ref"))
                .get("pattern")));
        var jobPattern = String.valueOf(SchemaResource.object(FIRING_PROPERTIES.get("job_id")).get("pattern"));
        var taskPattern = String.valueOf(SchemaResource.object(
                SchemaResource.object(FIRING_PROPERTIES.get("queue_task_ids")).get("items")).get("pattern"));
        var proposalPattern = concise(String.valueOf(SchemaResource.object(PROPOSAL_PROPERTIES.get("proposal_id"))
                .get("pattern")));

        assertAll("patterns and bounds",
                () -> assertEquals(headPattern, CommitIdFormat.FULL_COMMIT_ID.pattern(),
                        "the head pattern is the shared commit-id pattern"),
                () -> assertEquals(headPattern, StepRecord.HEAD.pattern(), "the step record reuses the head pattern"),
                () -> assertEquals(headPattern, Firing.HEAD.pattern(), "the firing reuses the head pattern"),
                () -> assertEquals(waiverPattern, StepRecord.WAIVER_REF.pattern(), "the waiver pattern matches"),
                () -> assertEquals(jobPattern, Firing.JOB_ID.pattern(), "the job id pattern matches"),
                () -> assertEquals(taskPattern, Firing.QUEUE_TASK_ID.pattern(), "the task id pattern matches"),
                () -> assertEquals(proposalPattern, Firing.Proposal.PROPOSAL_ID.pattern(),
                        "the proposal id pattern matches"),
                () -> assertEquals(
                        Firing.Proposal.MAX_CHANGE, SchemaResource.object(PROPOSAL_PROPERTIES.get("change")).get("maxLength"), "the proposal change bound matches"),
                () -> assertEquals(
                        Firing.Proposal.MAX_RATIONALE, SchemaResource.object(PROPOSAL_PROPERTIES.get("rationale")).get("maxLength"), "the proposal rationale bound matches"));
    }

    private static void assertBidirectional(String name, Object[] values, List<String> production,
            Object property) {
        var schema = nonNullEnum(property);
        assertAll(name + " parity",
                () -> assertEquals(sorted(production), sorted(schema),
                        "production and schema sets equal in both directions"));
        assertEquals(values.length, new TreeSet<>(production).size(),
                "the production enum has no duplicate wire names");
    }

    private static List<String> nonNullEnum(Object property) {
        var values = SchemaResource.array(SchemaResource.object(property).get("enum"));
        return values.stream().filter(Objects::nonNull).map(String::valueOf).toList();
    }

    /** The schema spells the digit class {@code [0-9]}; the code writes the equivalent {@code \d}. */
    private static String concise(String pattern) {
        return pattern.replace("[0-9]", "\\d");
    }

    private static List<String> sorted(Collection<String> values) {
        return List.copyOf(new TreeSet<>(values));
    }
}
