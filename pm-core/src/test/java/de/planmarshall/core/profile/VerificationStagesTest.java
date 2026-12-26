/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The stage model of the profile verification (PM-CLIENT-5, Harness Profiles § Profile Verification): the order the
 * specification's stage table lists, the prerequisites that leave a dependant {@code not_run}, the selection of a run and
 * the closed outcome codes. The four example codes of the specification's example record are a wire contract, so they are
 * literals here.
 */
@DisplayName("Verification stages")
class VerificationStagesTest {

    @Test
    @DisplayName("the ordered stages are the specification's stage table")
    void orderedStagesAreTheTablesOrder() {
        assertEquals(VerificationStages.ORDERED_STAGES, List.of("identity", "detection", "launch", "events", "usage", "settings", "egress", "isolation",
                        "classes", "limits", "paths", "resumability", "faults"),
                "the stages run in the table's order");
    }

    @Test
    @DisplayName("the endpoint subset is the four stages of an endpoint harness")
    void endpointSubsetIsTheFourStages() {
        assertAll(
                () -> assertEquals(
                        VerificationStages.ENDPOINT_STAGES, List.of("identity", "launch", "classes", "limits"), "an endpoint runs its four stages"),
                () -> assertEquals(ProfileStages.ENDPOINT_STAGES, VerificationStages.ENDPOINT_STAGES,
                        "the subset is the profile stages' own"));
    }

    @Test
    @DisplayName("an unknown stage is refused by the selection")
    void unknownStageRefused() {
        var requested = List.of("identity", "no-such-stage");

        assertThrows(IllegalArgumentException.class, () -> VerificationStages.select(requested),
                "an unknown stage is refused");
    }

    @Test
    @DisplayName("a stage named twice in one run is refused")
    void duplicateStageRefused() {
        var requested = List.of("launch", "launch");

        assertThrows(IllegalArgumentException.class, () -> VerificationStages.select(requested),
                "a stage twice is refused");
    }

    @Test
    @DisplayName("a selection runs in the order of the stage table")
    void selectionKeepsTheTablesOrder() {
        var selected = VerificationStages.select(List.of("faults", "identity", "egress"));

        assertEquals(List.of("identity", "egress", "faults"), selected, "the selection is reordered");
    }

    @Test
    @DisplayName("an empty selection runs every stage")
    void emptySelectionRunsEveryStage() {
        assertEquals(VerificationStages.ORDERED_STAGES, VerificationStages.select(List.of()),
                "the whole order is the default");
    }

    @Test
    @DisplayName("a failed prerequisite leaves its dependants not_run")
    void failedPrerequisiteLeavesDependantsNotRun() {
        var measured = new LinkedHashMap<String, String>();
        measured.put("identity", VerificationStages.PASSED);
        measured.put("launch", VerificationStages.FAILED);
        measured.put("detection", VerificationStages.PASSED);
        measured.put("faults", VerificationStages.PASSED);

        var resolved = VerificationStages.resolve(VerificationStages.ORDERED_STAGES, measured);

        assertAll(
                () -> assertEquals(VerificationStages.FAILED, resolved.get("launch"), "launch keeps its failure"),
                () -> assertEquals(VerificationStages.NOT_RUN, resolved.get("detection"),
                        "a measured dependant is not_run"),
                () -> assertEquals(VerificationStages.NOT_RUN, resolved.get("faults"), "every dependant is not_run"),
                () -> assertEquals(VerificationStages.PASSED, resolved.get("identity"), "identity stays passed"));
    }

    @Test
    @DisplayName("a selected stage whose prerequisite is outside the run is not_run")
    void aPrerequisiteOutsideTheRunLeavesTheStageNotRun() {
        var resolved = VerificationStages.resolve(List.of("classes"),
                Map.of("classes", VerificationStages.PASSED));

        assertEquals(VerificationStages.NOT_RUN, resolved.get("classes"), "the dependant did not run");
    }

    @Test
    @DisplayName("a stage that was not measured is not_run")
    void unmeasuredStageIsNotRun() {
        var resolved = VerificationStages.resolve(VerificationStages.ORDERED_STAGES,
                Map.of("identity", VerificationStages.PASSED));

        assertEquals(VerificationStages.NOT_RUN, resolved.get("faults"), "an unmeasured stage is not_run");
    }

    @Test
    @DisplayName("every stage has a non-empty closed code vocabulary")
    void everyStageHasCodes() {
        assertAll(() -> VerificationStages.ORDERED_STAGES.forEach(stage -> assertFalse(
                VerificationStages.codesOf(stage).isEmpty(), "the stage has codes: " + stage)));
    }

    @Test
    @DisplayName("the four example codes of the specification are in the vocabulary")
    void exampleCodesAreMembers() {
        assertAll(
                () -> assertTrue(VerificationStages.isCode("classes", "no_tool_call_observed"),
                        "no_tool_call_observed is a classes code"),
                () -> assertTrue(VerificationStages.isCode("classes", "outside_call_refused"),
                        "outside_call_refused is a classes code"),
                () -> assertTrue(VerificationStages.isCode("detection", "added_for_commands_only"),
                        "added_for_commands_only is a detection code"),
                () -> assertTrue(VerificationStages.isCode("faults", "stall_detected"),
                        "stall_detected is a faults code"));
    }

    /** The codes the classes and isolation evaluators write for what they now observe (ADR core-profile/018). */
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"classes, outside_call_not_attempted", "isolation, decoy_endpoint_requested",
            "isolation, canary_variable_present", "isolation, decoy_memory_note_known",
            "isolation, memory_file_written", "detection, added_not_reached"})
    @DisplayName("the codes of the further observations are members of their stage")
    void furtherObservationCodesAreMembers(String stage, String code) {
        assertTrue(VerificationStages.isCode(stage, code), "the code belongs to its stage");
    }

    @Test
    @DisplayName("the detection codes are the closed set with the measured-unreached member")
    void detectionCodesAreTheClosedSet() {
        assertEquals(Set.of("added_for_commands_only", "no_signal_added", "reaches_not_measured", "added_not_reached"),
                VerificationStages.codesOf("detection"), "the detection codes are the closed four");
    }

    @Test
    @DisplayName("an unknown code is not in the vocabulary")
    void unknownCodeIsNotAMember() {
        assertAll(
                () -> assertFalse(VerificationStages.isCode("made_up_code"), "an unknown code is refused"),
                () -> assertFalse(VerificationStages.isCode("classes", "stall_detected"),
                        "a code of another stage is refused"));
    }

    @Test
    @DisplayName("the closed results are the specification's sets")
    void closedResultsAreTheSpecificationsSets() {
        assertAll(
                () -> assertEquals(Set.of("text", "tool_call", "tool_result", "file_changed", "turn"),
                        VerificationStages.resultsOf("events").keySet(), "the events kinds are the closed five"),
                () -> assertEquals(Set.of("enforcement"), VerificationStages.resultsOf("egress").keySet(),
                        "egress records its enforcement"),
                () -> assertTrue(VerificationStages.isResult("egress", "enforcement", "unenforced"),
                        "egress admits the unenforced recording"),
                () -> assertEquals(Map.of("user_instruction", Set.of("tested", "not_tested")),
                        VerificationStages.resultsOf("isolation"), "isolation says whether the file was tested"),
                () -> assertTrue(VerificationStages.resultsOf("identity").isEmpty(),
                        "identity records no result"));
    }
}
