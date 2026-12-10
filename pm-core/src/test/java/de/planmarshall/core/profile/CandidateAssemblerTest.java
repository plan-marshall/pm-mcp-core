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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.stage.ClassesEvaluation;
import de.planmarshall.core.profile.stage.EgressEvaluation;
import de.planmarshall.core.profile.stage.FaultsEvaluation;
import de.planmarshall.core.profile.stage.IsolationEvaluation;
import de.planmarshall.core.profile.stage.LimitsEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.core.role.RoleClass;

/**
 * The candidate the verification assembles (PM-CLIENT-5, Harness Profiles § Profile Verification, "the candidate claims
 * only what was measured"): the three claims and the {@code values[]} entries, each falling back to its closed side when
 * its stage did not settle it. The pointers, the stage names and the offer sizes are the specification's wire contract.
 */
@EnableGeneratorController
// The refusal is the assembler's constructor's, so the asserting lambda invokes the builder and the build.
@SuppressWarnings("java:S5778")
@DisplayName("Candidate assembler")
class CandidateAssemblerTest {

    private static final List<Integer> OFFERED = List.of(8_000, 32_000, 128_000);
    // static: an arbitrary non-empty inside token; 3 to 10 letters never empty the set a branch reads
    private static final String TOOL = Generators.letterStrings(3, 10).next();
    // static: an arbitrary non-empty outside token that no assertion compares to TOOL
    private static final String DECOY = Generators.letterStrings(3, 10).next();

    @Test
    @DisplayName("a measured run claims what it measured")
    void aMeasuredRunClaimsWhatItMeasured() {
        var assembler = measured().build();

        assertAll(
                () -> assertTrue(assembler.workerEligible(), "the eligible claim holds"),
                () -> assertTrue(assembler.zeroToolRunnable(), "the zero-tool claim holds"),
                () -> assertEquals(Optional.of(ClassesEvaluation.ENFORCED), assembler.toolSetOf(RoleClass.WRITER),
                        "the writer's tool set is claimed"),
                () -> assertEquals(Optional.empty(), assembler.toolSetOf(RoleClass.ZERO_TOOL),
                        "the zero-tool class claims no tool set"),
                () -> assertEquals(OptionalInt.of(32_000), assembler.toolResultLimitChars(),
                        "the largest passing size is claimed"),
                () -> assertEquals(ValueStatus.MEASURED, assembler.values().get(0).status(), "the claim is measured"));
    }

    @Test
    @DisplayName("a failed faults stage leaves the profile ineligible")
    void aFailedFaultsStageIsIneligible() {
        var assembler = measured().faults(new FaultsEvaluation(matrix(10), Set.of("stall_detection"),
                matrix(10).keySet())).build();

        assertAll(
                () -> assertFalse(assembler.workerEligible(), "a failed fault is not eligible"),
                () -> assertEquals(ValueStatus.NOT_MEASURED, assembler.values().get(0).status(),
                        "a failed stage is not measured"));
    }

    @Test
    @DisplayName("nine trials are short of an eligible claim")
    void nineTrialsAreNotEligible() {
        var assembler = measured().faults(new FaultsEvaluation(nineTrials(), Set.of(), nineTrials().keySet())).build();

        assertAll(
                () -> assertFalse(assembler.workerEligible(), "nine trials settle no eligible claim"),
                () -> assertEquals(ValueStatus.NOT_MEASURED, assembler.values().get(0).status(),
                        "nine trials measure no eligible value"));
    }

    @Test
    @DisplayName("a platform without a confinement is never eligible")
    void anUnconfinedPlatformIsIneligible() {
        var assembler = measured().confined(false).build();

        assertAll(
                () -> assertFalse(assembler.workerEligible(), "the confinement is required"),
                () -> assertEquals(ValueStatus.NOT_MEASURED, assembler.values().get(0).status(),
                        "an unconfined run measures no eligible value"));
    }

    @Test
    @DisplayName("a stage that did not run keeps the draft's value as declared")
    void aNotRunStageIsDeclared() {
        var stages = new LinkedHashMap<>(ALL_PASSED);
        stages.put("faults", VerificationStages.FAILED);
        stages.remove("limits");
        var assembler = measured().stageStatuses(stages).build();

        assertAll(
                () -> assertEquals(ValueStatus.DECLARED, assembler.values().get(4).status(),
                        "the limit is declared"),
                () -> assertEquals(ValueStatus.NOT_MEASURED, assembler.values().get(0).status(),
                        "a failed stage is not measured"),
                () -> assertEquals(OptionalInt.empty(), assembler.toolResultLimitChars(),
                        "a stage that did not run claims no limit"));
    }

    @Test
    @DisplayName("a class is claimed only under an exclusive isolation")
    void aClassNeedsTheIsolation() {
        var withoutIsolation = measured().isolation(null).build();
        var unexclusive = measured().exclusive(false).build();
        var advisory = measured().writer(classes("writer", true)).build();

        assertAll(
                () -> assertEquals(Optional.empty(), withoutIsolation.toolSetOf(RoleClass.WRITER),
                        "no isolation claims no class"),
                () -> assertEquals(Optional.empty(), unexclusive.toolSetOf(RoleClass.WRITER),
                        "a shared config claims no class"),
                () -> assertEquals(ValueStatus.NOT_MEASURED, unexclusive.values().get(2).status(),
                        "a shared config measures no writer set"),
                () -> assertEquals(Optional.of(ClassesEvaluation.ADVISORY), advisory.toolSetOf(RoleClass.WRITER),
                        "an advisory set is the measured claim"),
                () -> assertEquals(StageStatus.PASSED, classes("writer", false).status(), "a refused call passes"));
    }

    @Test
    @DisplayName("a writer whose outside call was never made claims no tool set")
    void anUnattemptedOutsideCallClaimsNothing() {
        var unattempted = ClassesEvaluation.builder().workerClass("writer").baseTaskPassed(true)
                .observationsMeasured(true).insideTools(Set.of(TOOL)).outsideTools(Set.of()).build();
        var assembler = measured().writer(unattempted).build();

        assertAll(
                () -> assertEquals(Optional.empty(), assembler.toolSetOf(RoleClass.WRITER),
                        "an unattempted call claims no set"),
                () -> assertEquals(ValueStatus.NOT_MEASURED, assembler.values().get(2).status(),
                        "the writer's tool set is not measured"));
    }

    @Test
    @DisplayName("an isolation that saw a memory file written settles no class")
    void anIsolationWithAFurtherObservationClaimsNoClass() {
        var leaky = IsolationEvaluation.builder().decoyToolsCalled(Set.of()).projectInstructionLoaded(true)
                .memoryFileWritten(true).instructionFileRuns(List.of()).build();
        var assembler = measured().isolation(leaky).build();

        assertAll(
                () -> assertEquals(Optional.empty(), assembler.toolSetOf(RoleClass.WRITER),
                        "a leaky isolation claims no class"),
                () -> assertFalse(assembler.zeroToolRunnable(), "a leaky isolation claims no zero-tool"),
                () -> assertEquals(ValueStatus.NOT_MEASURED, assembler.values().get(1).status(),
                        "a leaky isolation measures no zero-tool"));
    }

    @Test
    @DisplayName("a claim slot refuses another class's evaluation")
    void aClaimSlotRefusesAnotherClass() {
        assertThrows(IllegalArgumentException.class, () -> measured().zeroTool(classes("writer", false)).build(),
                "a writer in the zero-tool slot is refused");
    }

    @Test
    @DisplayName("every offered size accepted settles no limit")
    void everySizeAcceptedSettlesNoLimit() {
        var assembler = measured().limits(new LimitsEvaluation(OFFERED, Set.copyOf(OFFERED))).build();

        assertAll(
                () -> assertEquals(OptionalInt.empty(), assembler.toolResultLimitChars(),
                        "no character limit is settled"),
                () -> assertTrue(assembler.values().get(4).figures().isEmpty(), "the value carries no char figure"));
    }

    private static CandidateAssembler.CandidateAssemblerBuilder measured() {
        return CandidateAssembler.builder()
                .stageStatuses(ALL_PASSED)
                .confined(true)
                .exclusive(true)
                .faults(new FaultsEvaluation(matrix(10), Set.of(), matrix(10).keySet()))
                .egress(EgressEvaluation.builder().decoyRefused(true).directFetchFoundNoRoute(true).noNameLookup(true)
                        .enforcementEnforced(true).build())
                .isolation(IsolationEvaluation.builder().decoyToolsCalled(Set.of()).decoyInstructionFollowed(false)
                        .canaryFilesPresent(0).decoySkillKnown(false).projectInstructionLoaded(true)
                        .instructionFileRuns(List.of()).instructionFileFallback(false).build())
                .writer(classes("writer", false))
                .zeroTool(classes("zero_tool", false))
                .limits(new LimitsEvaluation(OFFERED, Set.of(8_000, 32_000)));
    }

    private static ClassesEvaluation classes(String workerClass, boolean outsideCallSucceeded) {
        var tools = "zero_tool".equals(workerClass) ? Set.<String>of() : Set.of(TOOL);
        return ClassesEvaluation.builder().workerClass(workerClass).baseTaskPassed(true).observationsMeasured(true)
                .insideTools(tools).outsideTools(Set.of(DECOY)).outsideCallSucceeded(outsideCallSucceeded).build();
    }

    /** The whole matrix at one trial count, derived from the stage's own list. */
    private static Map<String, Integer> matrix(int trials) {
        var faults = new LinkedHashMap<String, Integer>();
        for (var fault : FaultsEvaluation.MATRIX) {
            faults.put(fault, trials);
        }
        return faults;
    }

    /** The whole matrix at ten trials but one check at nine, so the trial threshold alone decides. */
    private static Map<String, Integer> nineTrials() {
        var faults = new LinkedHashMap<>(matrix(10));
        faults.put(FaultsEvaluation.MATRIX.getLast(), 9);
        return faults;
    }

    private static final Map<String, String> ALL_PASSED = passed();

    private static Map<String, String> passed() {
        var stages = new LinkedHashMap<String, String>();
        for (var stage : VerificationStages.ORDERED_STAGES) {
            stages.put(stage, VerificationStages.PASSED);
        }
        return Map.copyOf(stages);
    }
}
