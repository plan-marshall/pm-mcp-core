/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingCodec;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.testing.generators.GoldenFindings;
import de.planmarshall.workflow.finalize.MutationStep.ChangedMember;
import de.planmarshall.workflow.finalize.MutationStep.Decision;
import de.planmarshall.workflow.finalize.MutationStep.DecisionInput;
import de.planmarshall.workflow.finalize.MutationStep.DerivedMembers;
import de.planmarshall.workflow.finalize.MutationStep.Exclusion;
import de.planmarshall.workflow.finalize.MutationStep.MethodRun;
import de.planmarshall.workflow.finalize.MutationStep.MutationRun;
import de.planmarshall.workflow.finalize.MutationStep.NotDerivedMembers;
import de.planmarshall.workflow.finalize.MutationStep.NotDerivedRequest;
import de.planmarshall.workflow.finalize.MutationStep.NotMutatedKind;
import de.planmarshall.workflow.finalize.MutationStep.PreparedRequest;
import de.planmarshall.workflow.finalize.MutationStep.RunStatus;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The opt-in mutation step (Phase Workflows § Mutation Step): its decisions, the start through the existing
 * {@link JobStarter} with the changed production classes as arguments, the non-blocking findings filed through the
 * seam, the mutants offered to review-code and the not-mutated classes.
 */
@EnableGeneratorController
@DisplayName("Mutation step")
class MutationStepTest {

    private static String word() {
        return WorkflowGenerators.identifiers(3, 10).next();
    }

    private static int line() {
        return Generators.integers(1, 500).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static JobStarter.StartResult actuallyStarted() {
        return new JobStarter.StartResult.Started("b-%016x".formatted(Generators.longs().next()));
    }

    private static MutationRun completedRun(List<SurvivingMutant> survivors, List<SurvivingMutant> timedOut,
            List<MethodRun> methodRuns, List<Exclusion> exclusions, MutationStep.ChangedMembers members,
            int killedMutants) {
        return MutationRun.builder()
                .status(RunStatus.COMPLETED)
                .killedMutants(killedMutants)
                .survivingMutants(survivors)
                .timedOutMutants(timedOut)
                .methodRuns(methodRuns)
                .exclusions(exclusions)
                .changedMembers(members)
                .build();
    }

    @Test
    @DisplayName("a project without default:mutation in final_verification does not run the step")
    void notConfigured() {
        var input = new DecisionInput(List.of("verify:quality-gate", "verify:module-tests"), true, true);

        var decision = MutationStep.decide(input);

        assertEquals(Decision.NOT_CONFIGURED, decision, "the step is not configured");
    }

    @Test
    @DisplayName("a failed earlier sweep step does not run the step")
    void earlierStepFailed() {
        var input = new DecisionInput(List.of(MutationStep.STEP_ID), false, true);

        assertEquals(Decision.EARLIER_STEP_FAILED, MutationStep.decide(input),
                "a failed earlier step keeps the step from running");
    }

    @Test
    @DisplayName("a domain without a mutation verb records not_run")
    void verbMissingRecordsNotRun() {
        var input = new DecisionInput(List.of(MutationStep.STEP_ID), true, false);

        var decision = MutationStep.decide(input);

        assertAll(
                () -> assertEquals(Decision.NOT_RUN, decision, "the step records not_run"),
                () -> assertEquals("not_run", decision.wireName(), "the recorded name is not_run"));
    }

    @Test
    @DisplayName("a configured project whose earlier steps passed and whose domain has the verb runs the step")
    void configuredRuns() {
        var input = new DecisionInput(List.of(MutationStep.STEP_ID), true, true);

        assertEquals(Decision.RUN, MutationStep.decide(input), "the configured step runs");
    }

    @Test
    @DisplayName("the verb is started as a build job with the changed production classes as arguments")
    void verbStartedWithChangedProductionClassesAsArguments() {
        var planId = Generators.letterStrings(3, 12).next();
        var className = word() + "." + word();
        var secondClass = word() + "." + word();
        var expected = actuallyStarted();
        JobStarter starter = createMock(JobStarter.class);
        var captured = new AtomicReference<JobStarter.StartRequest>();
        expect(starter.start(anyObject(JobStarter.StartRequest.class))).andAnswer(() -> {
            captured.set((JobStarter.StartRequest) getCurrentArguments()[0]);
            return expected;
        });
        replay(starter);

        var result = MutationStep.start(starter, planId, List.of(secondClass, className));

        assertAll(
                () -> assertEquals(expected, result, "the port's answer is answered"),
                () -> assertEquals(planId, captured.get().scopeId(), "the request carries the scope"),
                () -> assertEquals(MutationStep.STATE_ID, captured.get().stateId(), "the state is the mutation step"),
                () -> assertEquals(MutationStep.PRIMITIVE_ID, captured.get().primitiveId(),
                        "the primitive is the mutation build job"),
                () -> assertEquals(Map.of(MutationStep.ARGUMENT_VERB, MutationStep.VERB,
                                MutationStep.ARGUMENT_CLASSES, Stream.of(className, secondClass)
                                        .sorted().collect(Collectors.joining(","))),
                        captured.get().arguments(), "the verb and the changed production classes are arguments"));
    }

    @Test
    @DisplayName("the finding of a surviving mutant is written as the golden finding pm-core validates")
    void findingHasTheShapeOfTheGoldenFinding() {
        var run = completedRun(List.of(new SurvivingMutant("a.B", 42, "MATH")), List.of(), List.of(), List.of(),
                new DerivedMembers(List.of()), 0);
        var filed = new ArrayList<Finding>();

        MutationStep.complete(run, () -> GoldenFindings.MUTATION_FINDING_ID, filed::add,
                Instant.parse(GoldenFindings.MUTATION_CREATED_AT));

        assertEquals(GoldenFindings.MUTATION, new String(FindingCodec.write(filed.getFirst()), UTF_8),
                "the written finding equals the golden finding");
    }

    @Test
    @DisplayName("two surviving mutants are filed as two non-blocking findings and the sweep is not failed")
    void twoSurvivorsFiledNonBlocking() {
        var className = word() + "." + word();
        var first = new SurvivingMutant(className, line(), word());
        var second = new SurvivingMutant(className, line(), word());
        var run = completedRun(List.of(first, second), List.of(), List.of(), List.of(), new DerivedMembers(List.of()),
                0);
        var filed = new ArrayList<Finding>();
        var ids = new AtomicInteger();
        var createdAt = instant();

        var result = MutationStep.complete(run, () -> "F-" + ids.incrementAndGet(), filed::add, createdAt);

        assertAll(
                () -> assertEquals(2, result.survivingMutants().size(), "the two survivors are in the result"),
                () -> assertEquals(2, filed.size(), "two findings are filed"),
                () -> assertEquals(2, result.reviewCodeFacts().survivingMutants().size(),
                        "the mutants are offered to review-code"),
                () -> assertTrue(filed.stream().allMatch(finding -> finding.source() == FindingSourceKind.MUTATION),
                        "every finding names the mutation producer"),
                () -> assertTrue(filed.stream().allMatch(
                                finding -> finding.findingType() == FindingType.SURVIVING_MUTANT),
                        "every finding carries the surviving_mutant type"),
                () -> assertTrue(filed.stream().noneMatch(Finding::blocking), "every finding is non-blocking"),
                () -> assertEquals(List.of(first.line(), second.line()),
                        filed.stream().map(Finding::line).toList(), "each finding carries its line"),
                () -> assertTrue(filed.getFirst().summary().contains(first.className())
                        && filed.getFirst().summary().contains(first.mutator()),
                        "the finding summary names its class and mutator"),
                () -> assertTrue(filed.stream().allMatch(finding -> finding.createdAt().equals(createdAt)),
                        "every finding carries the creation instant"));
    }

    @Test
    @DisplayName("a MutationStep finding without path, rule id or head round-trips through the codec")
    void mutationStepFindingRoundTripsThroughTheCodec() {
        var className = word() + "." + word();
        var mutant = new SurvivingMutant(className, line(), word());
        var run = completedRun(List.of(mutant), List.of(), List.of(), List.of(), new DerivedMembers(List.of()), 0);
        var filed = new ArrayList<Finding>();
        var ids = new AtomicInteger();

        MutationStep.complete(run, () -> "F-" + ids.incrementAndGet(), filed::add, instant());

        var finding = filed.getFirst();
        assertAll(
                () -> assertEquals(finding, FindingCodec.read(FindingCodec.write(finding)),
                        "the mutation finding round-trips through the codec"),
                () -> assertEquals(FindingSourceKind.MUTATION, finding.source(), "the finding names mutation"),
                () -> assertEquals(FindingType.SURVIVING_MUTANT, finding.findingType(),
                        "the finding carries its type"),
                () -> assertTrue(finding.filePath() == null && finding.ruleId() == null
                        && finding.raisedAtHead() == null,
                        "the finding has no path, rule id or head"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = RunStatus.class, names = {"FAILED", "INDETERMINATE"})
    @DisplayName("a failed or indeterminate mutation run never fails the sweep")
    void failedOrIndeterminateNeverFailsSweep(RunStatus status) {
        var run = MutationRun.builder()
                .status(status)
                .killedMutants(1)
                .survivingMutants(List.of())
                .timedOutMutants(List.of())
                .methodRuns(List.of())
                .exclusions(List.of())
                .changedMembers(new DerivedMembers(List.of()))
                .build();
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), filed::add,
                instant());

        assertAll(
                () -> assertEquals(status, result.status(), "the status is the run's"),
                () -> assertTrue(filed.isEmpty(), "no finding is filed for a run without a result"),
                () -> assertTrue(result.findings().isEmpty(), "the failed result carries no finding"),
                () -> assertEquals(status.wireName(),
                        SurvivingMutantsSection.render(result).orElseThrow().lines()
                                .filter(line -> line.startsWith("- status: ")).findFirst()
                                .map(line -> line.substring("- status: ".length())).orElse(null),
                        "a failed or indeterminate run renders its status"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = RunStatus.class, names = {"FAILED", "INDETERMINATE"})
    @DisplayName("a failed or indeterminate run still excludes timed-out mutants from killed")
    void failedRunExcludesTimedOutFromKilled(RunStatus status) {
        var timedOut = new SurvivingMutant(word() + "." + word(), line(), word());
        var run = MutationRun.builder()
                .status(status)
                .killedMutants(2)
                .survivingMutants(List.of())
                .timedOutMutants(List.of(timedOut))
                .methodRuns(List.of())
                .exclusions(List.of())
                .changedMembers(new DerivedMembers(List.of()))
                .build();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), _ -> {
        }, instant());

        assertAll(
                () -> assertEquals(1, result.killedMutants(), "a timed-out mutant is never counted as killed"),
                () -> assertTrue(result.findings().isEmpty(), "a failed run files no findings"));
    }

    @Test
    @DisplayName("a completed run keeps the tool's killed count when no mutant timed out (matched control)")
    void completedRunKeepsKilledWhenNothingTimedOut() {
        var run = completedRun(List.of(), List.of(), List.of(), List.of(), new DerivedMembers(List.of()), 3);

        var result = MutationStep.complete(run, () -> "F-1", _ -> {
        }, instant());

        assertEquals(3, result.killedMutants(), "a run without timed-out mutants keeps the killed count");
    }

    @Test
    @DisplayName("startRequest answers not_derived for 100 classes over the argument bound and calls no port")
    void hundredClassesOverBoundAnswerNotDerived() {
        var classes = new ArrayList<String>();
        for (var index = 0; index < 100; index++) {
            classes.add("com.example.production.longpackage.ChangedClassNumber" + "%03d".formatted(index));
        }
        JobStarter starter = createMock(JobStarter.class);
        replay(starter);

        var outcome = MutationStep.startRequest("plan", classes);
        var started = MutationStep.start(starter, "plan", classes);

        assertAll(
                () -> assertInstanceOf(NotDerivedRequest.class, outcome, "the long list is not derived"),
                () -> assertTrue(((NotDerivedRequest) outcome).reason().contains("100"),
                        "the reason names the count of classes"),
                () -> assertTrue(outcome instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the reason names not_derived"),
                () -> assertTrue(started instanceof JobStarter.StartResult.Refused refused
                        && refused.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the start is refused with the not_derived reason"),
                () -> verify(starter));
    }

    @Test
    @DisplayName("startRequest answers not_derived for a non-ASCII class name and calls no port")
    void nonAsciiClassNameAnswersNotDerived() {
        JobStarter starter = createMock(JobStarter.class);
        replay(starter);

        var outcome = MutationStep.startRequest("plan", List.of("com.example.Clässe"));
        var started = MutationStep.start(starter, "plan", List.of("com.example.Clässe"));

        assertAll(
                () -> assertTrue(outcome instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the non-ASCII class name is not derived"),
                () -> assertTrue(started instanceof JobStarter.StartResult.Refused refused
                        && refused.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the start is refused with the not_derived reason"),
                () -> verify(starter));
    }

    @Test
    @DisplayName("startRequest answers not_derived for a name with a comma and a space and calls no port")
    void commaAndSpaceInClassNameAnswersNotDerived() {
        JobStarter starter = createMock(JobStarter.class);
        replay(starter);

        var outcome = MutationStep.startRequest("plan", List.of("com.example.One, com.example.Two"));
        var started = MutationStep.start(starter, "plan", List.of("com.example.One, com.example.Two"));

        assertAll(
                () -> assertTrue(outcome instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the comma and space name is not derived"),
                () -> assertTrue(started instanceof JobStarter.StartResult.Refused refused
                        && refused.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the start is refused with the not_derived reason"),
                () -> verify(starter));
    }

    @Test
    @DisplayName("startRequest answers not_derived for a null list or a null class name")
    void nullListOrNullClassNameAnswersNotDerived() {
        var nullList = MutationStep.startRequest("plan", null);
        var nullElement = MutationStep.startRequest("plan", Arrays.asList("com.example.Ok", null));

        assertAll(
                () -> assertTrue(nullList instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "a null class list is not derived"),
                () -> assertTrue(nullElement instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "a null class name is not derived"));
    }

    @Test
    @DisplayName("startRequest prepares a request for valid classes and answers the class arguments")
    void validClassesPrepareRequest() {
        var outcome = MutationStep.startRequest("plan", List.of("com.example.Second", "com.example.First"));

        var prepared = (PreparedRequest) outcome;

        assertAll(
                () -> assertInstanceOf(PreparedRequest.class, outcome, "the valid class list is prepared"),
                () -> assertEquals("com.example.First,com.example.Second",
                        prepared.request().arguments().get(MutationStep.ARGUMENT_CLASSES),
                        "the classes are sorted and joined by commas"),
                () -> assertEquals(MutationStep.VERB, prepared.request().arguments().get(MutationStep.ARGUMENT_VERB),
                        "the verb argument is mutation"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = RunStatus.class, names = {"FAILED", "INDETERMINATE"})
    @DisplayName("a failed or indeterminate run with an underivable member set still carries the marker")
    void failedRunUnderivableCarriesMarker(RunStatus status) {
        var reason = "no language server for " + word();
        var run = MutationRun.builder()
                .status(status)
                .killedMutants(1)
                .survivingMutants(List.of())
                .timedOutMutants(List.of())
                .methodRuns(List.of())
                .exclusions(List.of())
                .changedMembers(new NotDerivedMembers(reason))
                .build();
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 99).next(), filed::add,
                instant());
        var section = SurvivingMutantsSection.render(result);

        assertAll(
                () -> assertEquals(reason, result.notDerivedReason(), "the reason is carried on the result"),
                () -> assertEquals(1, result.notMutated().size(), "the not_derived marker is not empty"),
                () -> assertEquals(NotMutatedKind.NOT_DERIVED, result.notMutated().getFirst().kind(),
                        "the marker carries the not_derived kind"),
                () -> assertTrue(filed.isEmpty(), "no finding is filed for a failed run marker"),
                () -> assertTrue(section.isPresent() && section.get().contains("not_mutated: not_derived"),
                        "the section states not_derived with its reason"));
    }

    @Test
    @DisplayName("the four not-mutated kinds are listed, timed-out never counted as killed, section rendered")
    void fourNotMutatedKindsListed() {
        var className = word() + "." + word();
        var killedMethod = word();
        var noMutantMethod = word();
        var noViableMethod = word();
        var excludedMethod = word();
        var excludedTarget = className + "#" + excludedMethod;
        var setting = word() + "." + word();
        var timedOut = new SurvivingMutant(className, line(), word());
        var members = new DerivedMembers(List.of(
                new ChangedMember(className, killedMethod, 1, 20, null),
                new ChangedMember(className, noMutantMethod, 21, 40, null),
                new ChangedMember(className, noViableMethod, 41, 60, null),
                new ChangedMember(className, excludedMethod, 61, 80, null)));
        var run = completedRun(List.of(), List.of(timedOut),
                List.of(new MethodRun(className, killedMethod, 2, 2, null),
                        new MethodRun(className, noMutantMethod, 0, 0, null),
                        new MethodRun(className, noViableMethod, 2, 0, null)),
                List.of(new Exclusion(excludedTarget, setting)), members, 1);
        var filed = new ArrayList<Finding>();
        var ids = new AtomicInteger();

        var result = MutationStep.complete(run, () -> "F-" + ids.incrementAndGet(), filed::add, instant());
        var section = SurvivingMutantsSection.render(result).orElseThrow();

        assertAll(
                () -> assertEquals(0, result.killedMutants(), "a timed-out mutant is never counted as killed"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NO_MUTANT),
                        "the no_mutant kind is listed"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NO_VIABLE_MUTANT),
                        "the no_viable_mutant kind is listed"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.TIMED_OUT),
                        "the timed_out kind is listed"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED
                                        && setting.equals(entry.setting())),
                        "the excluded kind names its setting"),
                () -> assertTrue(section.contains("not_mutated: no_mutant")
                        && section.contains("not_mutated: no_viable_mutant")
                        && section.contains("not_mutated: timed_out")
                        && section.contains("not_mutated: excluded")
                        && section.contains(setting),
                        "the section lists every kind with its marker and setting"),
                () -> assertEquals(4, filed.size(), "four not_mutated findings are filed"),
                () -> assertTrue(filed.stream().allMatch(
                                finding -> finding.findingType() == FindingType.NOT_MUTATED),
                        "each not_mutated finding carries the not_mutated type"),
                () -> assertTrue(filed.stream().noneMatch(Finding::blocking), "every finding is non-blocking"));
    }

    @Test
    @DisplayName("an underivable member set answers not_derived and never an empty list")
    void underivableMembersAnswersNotDerived() {
        var reason = "no language server for " + word();
        var run = completedRun(List.of(), List.of(), List.of(), List.of(),
                new NotDerivedMembers(reason), 0);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 99).next(), filed::add,
                instant());
        var section = SurvivingMutantsSection.render(result);

        assertAll(
                () -> assertEquals(reason, result.notDerivedReason(), "the reason is carried on the result"),
                () -> assertEquals(1, result.notMutated().size(), "the not_derived entry is not empty"),
                () -> assertEquals(NotMutatedKind.NOT_DERIVED, result.notMutated().getFirst().kind(),
                        "the entry carries the not_derived kind"),
                () -> assertEquals(reason, result.notMutated().getFirst().reason(),
                        "the entry carries the not_derived reason"),
                () -> assertTrue(filed.isEmpty(), "no finding is filed for a not_derived marker"),
                () -> assertTrue(section.isPresent(), "the section is not omitted for a not_derived result"),
                () -> assertTrue(section.get().contains("not_mutated: not_derived")
                        && section.get().contains(reason),
                        "the section states not_derived with its reason"));
    }

    @Test
    @DisplayName("an underivable member set still lists a known excluded class and files it")
    void underivableMembersKeepKnownExclusions() {
        var className = word() + "." + word();
        var setting = word();
        var reason = "no language server for " + word();
        var run = completedRun(List.of(), List.of(), List.of(), List.of(new Exclusion(className, setting)),
                new NotDerivedMembers(reason), 0);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 99).next(), filed::add,
                instant());

        assertAll(
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NOT_DERIVED),
                        "the not_derived marker is kept"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED
                                        && setting.equals(entry.setting())),
                        "the known excluded class is listed with its setting"),
                () -> assertEquals(1, filed.size(), "the known exclusion files one finding"),
                () -> assertEquals(FindingType.NOT_MUTATED, filed.getFirst().findingType(),
                        "the exclusion finding carries the not_mutated type"));
    }

    @Test
    @DisplayName("overloads sharing a method name match their own method run by signature")
    void overloadsMatchBySignature() {
        var className = word() + "." + word();
        var method = word();
        var firstSignature = method + "()";
        var secondSignature = method + "(int)";
        var members = new DerivedMembers(List.of(
                new ChangedMember(className, method, 1, 10, firstSignature),
                new ChangedMember(className, method, 11, 20, secondSignature)));
        var run = completedRun(List.of(), List.of(),
                List.of(new MethodRun(className, method, 1, 1, firstSignature),
                        new MethodRun(className, method, 0, 0, secondSignature)),
                List.of(), members, 1);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 99).next(), filed::add,
                instant());

        assertAll(
                () -> assertEquals(1, result.notMutated().size(), "the uncovered overload is listed once"),
                () -> assertEquals(NotMutatedKind.NO_MUTANT, result.notMutated().getFirst().kind(),
                        "the second overload has no mutant"),
                () -> assertEquals(secondSignature, result.notMutated().getFirst().signature(),
                        "the uncovered overload keeps its signature"),
                () -> assertEquals(11, result.notMutated().getFirst().line(),
                        "the uncovered overload keeps its start line"),
                () -> assertEquals(1, filed.size(), "the uncovered overload files one finding"),
                () -> assertTrue(filed.getFirst().summary().contains(secondSignature + ":11"),
                        "the finding summary names the overload and line"),
                () -> assertTrue(SurvivingMutantsSection.render(result).isPresent(),
                        "the section is rendered for the uncovered overload"),
                () -> assertTrue(SurvivingMutantsSection.render(result).orElseThrow()
                                .contains(secondSignature + ":11"),
                        "the section names the overload and start line"));
    }

    @Test
    @DisplayName("a fully mutated change lists no not-mutated entry and omits the section (matched control)")
    void fullyMutatedListsNone() {
        var className = word() + "." + word();
        var method = word();
        var run = completedRun(List.of(), List.of(),
                List.of(new MethodRun(className, method, 2, 2, null)),
                List.of(), new DerivedMembers(List.of(new ChangedMember(className, method, 1, 20, null))), 2);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 99).next(), filed::add,
                instant());

        assertAll(
                () -> assertTrue(result.notMutated().isEmpty(), "fully mutated code lists no not_mutated entry"),
                () -> assertTrue(result.survivingMutants().isEmpty(), "no survivor is reported"),
                () -> assertEquals(2, result.killedMutants(), "the two killed mutants are counted"),
                () -> assertTrue(SurvivingMutantsSection.render(result).isEmpty(), "the section is omitted"),
                () -> assertTrue(filed.isEmpty(), "no finding is filed for the fully mutated change"));
    }
}
