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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.ChangedLineSet;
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
import de.planmarshall.workflow.finalize.MutationStep.RangeMembers;
import de.planmarshall.workflow.finalize.MutationStep.RangeRun;
import de.planmarshall.workflow.finalize.MutationStep.RunStatus;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The opt-in mutation step (Phase Workflows § Mutation Step): its decisions, the start through the existing
 * {@link JobStarter} with the changed lines as arguments, the non-blocking findings filed through the seam, the
 * mutants offered to review-code and the not-mutated classes.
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

    private static String pathFor(String className) {
        return "src/main/java/" + className.replace('.', '/') + ".java";
    }

    private static SurvivingMutant surviving(String filePath, int line, String mutator,
            @Nullable String className) {
        return new SurvivingMutant(filePath, line, mutator, className, SurvivingMutant.Reason.SURVIVED);
    }

    private static JobStarter.StartResult actuallyStarted() {
        return new JobStarter.StartResult.Started("b-%016x".formatted(Generators.longs().next()));
    }

    private static MutationRun completedRun(List<SurvivingMutant> survivors, List<TimedOutMutant> timedOut,
            List<MethodRun> methodRuns, List<RangeRun> rangeRuns, List<Exclusion> exclusions,
            MutationStep.ChangedMembers members, int killedMutants) {
        return MutationRun.builder()
                .status(RunStatus.COMPLETED)
                .killedMutants(killedMutants)
                .survivingMutants(survivors)
                .timedOutMutants(timedOut)
                .methodRuns(methodRuns)
                .rangeRuns(rangeRuns)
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
    @DisplayName("a change of two files gives one changes argument with sorted compressed ranges")
    void verbStartedWithChangedLinesAsOneArgument() {
        var planId = Generators.letterStrings(3, 12).next();
        // The path and range forms are the wire format of the changes argument.
        var changedLines = ChangedLineSet.of(Map.of(
                "web/src/B.java", List.of(5, 6, 7),
                "src/main/java/a/A.java", List.of(10, 1, 2, 3)));
        var expected = actuallyStarted();
        JobStarter starter = createMock(JobStarter.class);
        var captured = new AtomicReference<JobStarter.StartRequest>();
        expect(starter.start(anyObject(JobStarter.StartRequest.class))).andAnswer(() -> {
            captured.set((JobStarter.StartRequest) getCurrentArguments()[0]);
            return expected;
        });
        replay(starter);

        var result = MutationStep.start(starter, planId, changedLines);

        assertAll(
                () -> assertEquals(expected, result, "the port's answer is answered"),
                () -> assertEquals(planId, captured.get().scopeId(), "the request carries the scope"),
                () -> assertEquals(MutationStep.STATE_ID, captured.get().stateId(), "the state is the mutation step"),
                () -> assertEquals(MutationStep.PRIMITIVE_ID, captured.get().primitiveId(),
                        "the primitive is the mutation build job"),
                () -> assertEquals(Map.of(MutationStep.ARGUMENT_VERB, MutationStep.VERB,
                                MutationStep.ARGUMENT_CHANGES,
                                "src/main/java/a/A.java:1-3,src/main/java/a/A.java:10-10,web/src/B.java:5-7"),
                        captured.get().arguments(), "the verb and the changed ranges are one argument"));
    }

    @Test
    @DisplayName("a path that is not a Java binary name is accepted without asking the class-name grammar")
    void nonJavaPathIsAccepted() {
        var changedLines = ChangedLineSet.of(Map.of("web/src/app.js", List.of(2, 3)));

        var outcome = MutationStep.startRequest("plan", changedLines);

        var prepared = (PreparedRequest) outcome;
        assertAll(
                () -> assertInstanceOf(PreparedRequest.class, outcome, "the script path is prepared"),
                () -> assertEquals("web/src/app.js:2-3",
                        prepared.request().arguments().get(MutationStep.ARGUMENT_CHANGES),
                        "the script path keeps its own form as a changed range"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"web/src/A,B.java", "web/src/A:B.java", "web/src/Clässe.java"})
    @DisplayName("a path with a comma, a colon or an umlaut is not derived and starts no job")
    void invalidPathStartsNothing(String path) {
        // The three invalid path characters are the wire contract of the changes argument.
        var changedLines = ChangedLineSet.of(Map.of(path, List.of(1)));
        JobStarter starter = createMock(JobStarter.class);
        replay(starter);

        var outcome = MutationStep.startRequest("plan", changedLines);
        var started = MutationStep.start(starter, "plan", changedLines);

        assertAll(
                () -> assertTrue(outcome instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the invalid path is not derived"),
                () -> assertTrue(started instanceof JobStarter.StartResult.Refused refused
                        && refused.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the start is refused with the not_derived reason"),
                () -> verify(starter));
    }

    @Test
    @DisplayName("startRequest answers not_derived for 100 changed files over the argument bound and calls no port")
    void hundredChangedFilesOverBoundAnswerNotDerived() {
        var byFile = new LinkedHashMap<String, List<Integer>>();
        for (var index = 0; index < 100; index++) {
            byFile.put("src/main/java/com/example/production/longpackage/ChangedFileNumber"
                    + "%03d.java".formatted(index), List.of(1));
        }
        var changedLines = ChangedLineSet.of(byFile);
        JobStarter starter = createMock(JobStarter.class);
        replay(starter);

        var outcome = MutationStep.startRequest("plan", changedLines);
        var started = MutationStep.start(starter, "plan", changedLines);

        assertAll(
                () -> assertInstanceOf(NotDerivedRequest.class, outcome, "the long list is not derived"),
                () -> assertTrue(((NotDerivedRequest) outcome).reason().contains("100"),
                        "the reason names the count of changed ranges"),
                () -> assertTrue(outcome instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the reason names not_derived"),
                () -> assertTrue(started instanceof JobStarter.StartResult.Refused refused
                        && refused.reason().startsWith(MutationStep.NOT_DERIVED),
                        "the start is refused with the not_derived reason"),
                () -> verify(starter));
    }

    @Test
    @DisplayName("startRequest answers not_derived for a null, empty or line-less change set")
    void nullOrEmptyChangedLinesAnswerNotDerived() {
        var nullSet = MutationStep.startRequest("plan", null);
        var emptySet = MutationStep.startRequest("plan", ChangedLineSet.of(Map.of()));
        var lineLess = MutationStep.startRequest("plan",
                ChangedLineSet.of(Map.of("src/main/java/a/B.java", List.of())));

        assertAll(
                () -> assertTrue(nullSet instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "a null change set is not derived"),
                () -> assertTrue(emptySet instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "an empty change set is not derived"),
                () -> assertTrue(lineLess instanceof NotDerivedRequest notDerived
                        && notDerived.reason().startsWith(MutationStep.NOT_DERIVED),
                        "a file without changed lines is not derived"));
    }

    @Test
    @DisplayName("startRequest prepares a request for valid changed lines and answers the changes argument")
    void validChangedLinesPrepareRequest() {
        var outcome = MutationStep.startRequest("plan",
                ChangedLineSet.of(Map.of("src/main/java/com/example/First.java", List.of(7, 8))));

        var prepared = (PreparedRequest) outcome;

        assertAll(
                () -> assertInstanceOf(PreparedRequest.class, outcome, "the valid changed lines are prepared"),
                () -> assertEquals("src/main/java/com/example/First.java:7-8",
                        prepared.request().arguments().get(MutationStep.ARGUMENT_CHANGES),
                        "the ranges are joined by commas"),
                () -> assertEquals(MutationStep.VERB, prepared.request().arguments().get(MutationStep.ARGUMENT_VERB),
                        "the verb argument is mutation"));
    }

    @Test
    @DisplayName("the finding of a surviving mutant is written as the golden finding pm-core validates")
    void findingHasTheShapeOfTheGoldenFinding() {
        // The golden mutant names the file, line, mutator and reason of the wire contract.
        var run = completedRun(List.of(surviving("src/main/java/a/B.java", 42, "MATH", null)), List.of(),
                List.of(), List.of(), List.of(), new DerivedMembers(List.of()), 0);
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
        var filePath = pathFor(className);
        var first = new SurvivingMutant(filePath, line(), word(), className, SurvivingMutant.Reason.SURVIVED);
        var second = new SurvivingMutant(filePath, line(), word(), className, SurvivingMutant.Reason.NO_COVERAGE);
        var run = completedRun(List.of(first, second), List.of(), List.of(), List.of(), List.of(),
                new DerivedMembers(List.of()), 0);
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
                () -> assertTrue(filed.stream().allMatch(finding -> filePath.equals(finding.filePath())),
                        "each finding carries its file path"),
                () -> assertTrue(filed.getFirst().summary().contains(filePath)
                        && filed.getFirst().summary().contains(first.className())
                        && filed.getFirst().summary().contains(first.mutator())
                        && filed.getFirst().summary().contains("survived"),
                        "the finding summary names file, class, mutator and reason"),
                () -> assertTrue(filed.get(1).summary().contains("no_coverage"),
                        "the finding of a mutant without coverage names its reason"),
                () -> assertTrue(filed.stream().allMatch(finding -> finding.createdAt().equals(createdAt)),
                        "every finding carries the creation instant"));
    }

    @Test
    @DisplayName("a survivor without coverage is filed with its reason and shown with file, class and reason")
    void survivorWithoutCoverageFilesItsReason() {
        // The file path, mutator and reason are the wire contract of a surviving mutant.
        var mutant = new SurvivingMutant("src/main/java/a/B.java", 42, "MATH", "a.B",
                SurvivingMutant.Reason.NO_COVERAGE);
        var run = completedRun(List.of(mutant), List.of(), List.of(), List.of(), List.of(),
                new DerivedMembers(List.of()), 0);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), filed::add,
                instant());
        var section = SurvivingMutantsSection.render(result).orElseThrow();

        assertAll(
                () -> assertEquals("src/main/java/a/B.java", filed.getFirst().filePath(),
                        "the finding carries the file path of the survivor"),
                () -> assertTrue(filed.getFirst().summary().contains("no_coverage"),
                        "the finding summary names the reason"),
                () -> assertTrue(section.contains("src/main/java/a/B.java:42")
                        && section.contains("MATH") && section.contains("no_coverage")
                        && section.contains("a.B"),
                        "the section names file, line, mutator, reason and class"));
    }

    @Test
    @DisplayName("a MutationStep finding carries file_path and round-trips through the codec")
    void mutationStepFindingRoundTripsThroughTheCodec() {
        var className = word() + "." + word();
        var filePath = pathFor(className);
        var mutant = surviving(filePath, line(), word(), className);
        var run = completedRun(List.of(mutant), List.of(), List.of(), List.of(), List.of(),
                new DerivedMembers(List.of()), 0);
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
                () -> assertTrue(filePath.equals(finding.filePath()) && finding.ruleId() == null
                        && finding.raisedAtHead() == null,
                        "the finding has its path and no rule id or head"));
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
                .rangeRuns(List.of())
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
        var timedOut = new TimedOutMutant("src/main/java/a/B.java", line(), word(), "a.B");
        var run = MutationRun.builder()
                .status(status)
                .killedMutants(2)
                .survivingMutants(List.of())
                .timedOutMutants(List.of(timedOut))
                .methodRuns(List.of())
                .rangeRuns(List.of())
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
        var run = completedRun(List.of(), List.of(), List.of(), List.of(), List.of(),
                new DerivedMembers(List.of()), 3);

        var result = MutationStep.complete(run, () -> "F-1", _ -> {
        }, instant());

        assertEquals(3, result.killedMutants(), "a run without timed-out mutants keeps the killed count");
    }

    @Test
    @DisplayName("a changed range without a mutant is no_mutant with no member derived and no language server")
    void changedRangeWithoutMutantIsNoMutant() {
        // The file path and range are the wire contract of one changed-range unit.
        var range = new ChangedRange("src/main/java/a/B.java", 10, 20);
        var run = completedRun(List.of(), List.of(), List.of(), List.of(), List.of(),
                new RangeMembers(List.of(range)), 0);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), filed::add,
                instant());
        var entry = result.notMutated().getFirst();
        var section = SurvivingMutantsSection.render(result).orElseThrow();

        assertAll(
                () -> assertNull(result.notDerivedReason(), "no language server and no member reason is asked"),
                () -> assertEquals(1, result.notMutated().size(), "one changed range is listed"),
                () -> assertEquals(NotMutatedKind.NO_MUTANT, entry.kind(), "a range without a mutant is no_mutant"),
                () -> assertEquals("src/main/java/a/B.java", entry.filePath(),
                        "the range entry carries its file path"),
                () -> assertEquals(10, entry.line(), "the range entry carries its start line"),
                () -> assertEquals(20, entry.endLine(), "the range entry carries its end line"),
                () -> assertNull(entry.className(), "no class is derived for a range unit"),
                () -> assertNull(entry.methodName(), "no method is derived for a range unit"),
                () -> assertNull(entry.signature(), "no signature is derived for a range unit"),
                () -> assertEquals(1, filed.size(), "one not_mutated finding is filed"),
                () -> assertEquals("src/main/java/a/B.java", filed.getFirst().filePath(),
                        "the range finding carries its file path"),
                () -> assertEquals(10, filed.getFirst().line(), "the range finding carries its start line"),
                () -> assertTrue(filed.getFirst().summary().contains("src/main/java/a/B.java:10-20"),
                        "the finding summary renders the file and range"),
                () -> assertTrue(section.contains("not_mutated: no_mutant")
                        && section.contains("src/main/java/a/B.java:10-20"),
                        "the section renders the range without class or method"));
    }

    @Test
    @DisplayName("a changed range with no viable mutant is no_viable_mutant and a judged range lists none")
    void changedRangeClassifiesNoViableAndJudged() {
        var plausible = new ChangedRange("src/main/java/a/A.java", 10, 20);
        var noViable = new ChangedRange("src/main/java/a/A.java", 30, 40);
        var judged = new ChangedRange("src/main/java/a/A.java", 50, 60);
        var run = completedRun(List.of(), List.of(), List.of(),
                List.of(RangeRun.builder().filePath("src/main/java/a/A.java").startLine(30).endLine(40)
                                .generatedMutants(2).viableMutants(0).build(),
                        RangeRun.builder().filePath("src/main/java/a/A.java").startLine(50).endLine(60)
                                .generatedMutants(2).viableMutants(2).build()),
                List.of(), new RangeMembers(List.of(plausible, noViable, judged)), 2);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), filed::add,
                instant());

        assertAll(
                () -> assertEquals(2, result.notMutated().size(), "only the two unjudged ranges are listed"),
                () -> assertEquals(NotMutatedKind.NO_MUTANT, result.notMutated().get(0).kind(),
                        "the range without a run is no_mutant"),
                () -> assertEquals(NotMutatedKind.NO_VIABLE_MUTANT, result.notMutated().get(1).kind(),
                        "the range without a viable mutant is no_viable_mutant"),
                () -> assertEquals(2, filed.size(), "two not_mutated findings are filed"),
                () -> assertTrue(filed.stream().allMatch(
                                finding -> "src/main/java/a/A.java".equals(finding.filePath())),
                        "both findings carry the range file path"));
    }

    @Test
    @DisplayName("a range exclusion matches its file path or entry form and consumes the exclusion once")
    void rangeExclusionMatchesFileOrEntry() {
        // The range entry form is the wire contract of a changed range.
        var entryRange = new ChangedRange("src/main/java/a/B.java", 10, 20);
        var pathRange = new ChangedRange("src/main/java/a/C.java", 30, 40);
        var exclusions = List.of(
                Exclusion.builder().target(entryRange.entry()).filePath(entryRange.filePath())
                        .comment("not this range").build(),
                Exclusion.builder().target(pathRange.filePath()).filePath(pathRange.filePath())
                        .setting("mutators.off").build());
        var run = completedRun(List.of(), List.of(), List.of(), List.of(), exclusions,
                new RangeMembers(List.of(entryRange, pathRange)), 0);

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), _ -> {
        }, instant());

        assertAll(
                () -> assertEquals(2, result.notMutated().size(), "both ranges are listed once as excluded"),
                () -> assertTrue(result.notMutated().stream().allMatch(
                                entry -> entry.kind() == NotMutatedKind.EXCLUDED),
                        "both ranges carry the excluded kind"),
                () -> assertTrue(result.notMutated().stream().anyMatch(
                                entry -> "not this range".equals(entry.comment())
                                        && "src/main/java/a/B.java".equals(entry.filePath())),
                        "the entry form matches the range and keeps the comment"),
                () -> assertTrue(result.notMutated().stream().anyMatch(
                                entry -> "mutators.off".equals(entry.setting())
                                        && "src/main/java/a/C.java".equals(entry.filePath())),
                        "the file path form matches the range and keeps the setting"));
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
                .rangeRuns(List.of())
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
        var filePath = pathFor(className);
        var killedMethod = word();
        var noMutantMethod = word();
        var noViableMethod = word();
        var excludedMethod = word();
        var excludedTarget = className + "#" + excludedMethod;
        var setting = word() + "." + word();
        var timedOut = new TimedOutMutant(filePath, line(), word(), className);
        var members = new DerivedMembers(List.of(
                new ChangedMember(filePath, className, killedMethod, 1, 20, null),
                new ChangedMember(filePath, className, noMutantMethod, 21, 40, null),
                new ChangedMember(filePath, className, noViableMethod, 41, 60, null),
                new ChangedMember(filePath, className, excludedMethod, 61, 80, null)));
        var run = completedRun(List.of(), List.of(timedOut),
                List.of(new MethodRun(className, killedMethod, 2, 2, null),
                        new MethodRun(className, noMutantMethod, 0, 0, null),
                        new MethodRun(className, noViableMethod, 2, 0, null)),
                List.of(),
                List.of(Exclusion.builder().target(excludedTarget).filePath(filePath).setting(setting).build()),
                members, 1);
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
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.TIMED_OUT
                                        && filePath.equals(entry.filePath())),
                        "the timed_out kind is listed with its file path"),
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
                () -> assertTrue(filed.stream().allMatch(finding -> filePath.equals(finding.filePath())),
                        "each not_mutated finding carries its file path"),
                () -> assertTrue(filed.stream().noneMatch(Finding::blocking), "every finding is non-blocking"));
    }

    @Test
    @DisplayName("an exclusion names a comment or the status alone and files the exclusion file path")
    void exclusionCommentAndStatusAlone() {
        var className = word() + "." + word();
        var filePath = pathFor(className);
        var comment = word() + " " + word();
        var unknown = word() + "." + word();
        var exclusions = List.of(
                Exclusion.builder().target(className).filePath(filePath).comment(comment).build(),
                Exclusion.builder().target(unknown).filePath(filePath).build());
        var reason = "no language server for " + word();
        var run = completedRun(List.of(), List.of(), List.of(), List.of(), exclusions,
                new NotDerivedMembers(reason), 0);
        var filed = new ArrayList<Finding>();
        var ids = new AtomicInteger();

        var result = MutationStep.complete(run, () -> "F-" + ids.incrementAndGet(), filed::add, instant());
        var section = SurvivingMutantsSection.render(result).orElseThrow();

        assertAll(
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED
                                        && comment.equals(entry.comment()) && entry.setting() == null),
                        "the comment-named exclusion is listed with its comment"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED
                                        && entry.setting() == null && entry.comment() == null),
                        "the status-alone exclusion lists neither setting nor comment"),
                () -> assertEquals(2, filed.size(), "the two exclusions file two findings"),
                () -> assertTrue(filed.stream().allMatch(finding -> filePath.equals(finding.filePath())),
                        "excluded findings carry the exclusion file path"),
                () -> assertTrue(filed.getFirst().summary().contains(comment),
                        "the exclusion summary names the comment"),
                () -> assertTrue(section.contains("(comment `" + comment + "`)"),
                        "the section renders the comment in parentheses"),
                () -> assertTrue(section.lines().anyMatch(line -> line.startsWith("- not_mutated: excluded:")
                                && !line.contains("(setting") && !line.contains("(comment")),
                        "the status-alone exclusion renders no parenthetical"));
    }

    @Test
    @DisplayName("an unmatched exclusion without a file path still derives class and method from the hash")
    void unmatchedExclusionDerivesClassAndMethod() {
        var className = word() + "." + word();
        var method = word();
        var setting = word();
        var target = className + "#" + method;
        var run = completedRun(List.of(), List.of(), List.of(), List.of(),
                List.of(Exclusion.builder().target(target).setting(setting).build()),
                new NotDerivedMembers("no language server for " + word()), 0);

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), _ -> {
        }, instant());
        var excluded = result.notMutated().stream()
                .filter(entry -> entry.kind() == NotMutatedKind.EXCLUDED).findFirst().orElseThrow();

        assertAll(
                () -> assertEquals(className, excluded.className(), "the exclusion derives its class"),
                () -> assertEquals(method, excluded.methodName(), "the exclusion derives its method"),
                () -> assertNull(excluded.filePath(), "the exclusion without file path carries none"),
                () -> assertEquals(setting, excluded.setting(), "the exclusion keeps its setting"));
    }

    @Test
    @DisplayName("an underivable member set answers not_derived and never an empty list")
    void underivableMembersAnswersNotDerived() {
        var reason = "no language server for " + word();
        var run = completedRun(List.of(), List.of(), List.of(), List.of(), List.of(),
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
        var run = completedRun(List.of(), List.of(), List.of(), List.of(),
                List.of(Exclusion.builder().target(className).setting(setting).build()),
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
        var filePath = pathFor(className);
        var method = word();
        var firstSignature = method + "()";
        var secondSignature = method + "(int)";
        var members = new DerivedMembers(List.of(
                new ChangedMember(filePath, className, method, 1, 10, firstSignature),
                new ChangedMember(filePath, className, method, 11, 20, secondSignature)));
        var run = completedRun(List.of(), List.of(),
                List.of(new MethodRun(className, method, 1, 1, firstSignature),
                        new MethodRun(className, method, 0, 0, secondSignature)),
                List.of(), List.of(), members, 1);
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
                () -> assertEquals(filePath, result.notMutated().getFirst().filePath(),
                        "the uncovered overload keeps its file path"),
                () -> assertEquals(1, filed.size(), "the uncovered overload files one finding"),
                () -> assertEquals(filePath, filed.getFirst().filePath(),
                        "the method finding carries the changed member file path"),
                () -> assertTrue(filed.getFirst().summary().contains(secondSignature + ":11")
                        && filed.getFirst().summary().contains(filePath),
                        "the finding summary names the overload, line and file"),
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
        var filePath = pathFor(className);
        var method = word();
        var run = completedRun(List.of(), List.of(),
                List.of(new MethodRun(className, method, 2, 2, null)),
                List.of(), List.of(), new DerivedMembers(List.of(
                        new ChangedMember(filePath, className, method, 1, 20, null))), 2);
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

    @Test
    @DisplayName("a changed range renders its entry form and refuses an invalid range")
    void changedRangeEntryAndValidation() {
        var range = new ChangedRange("src/main/java/a/B.java", 10, 20);

        assertAll(
                () -> assertEquals("src/main/java/a/B.java:10-20", range.entry(),
                        "the changed range renders as file:start-end"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChangedRange("src/main/java/a/B.java", 20, 10),
                        "a reversed line range is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChangedRange(" ", 1, 2), "a blank path is refused"));
    }

    @Test
    @DisplayName("an excluded member without an exclusion file path files with the member path")
    void excludedMemberWithoutExclusionPathUsesMemberPath() {
        var className = word() + "." + word();
        var filePath = pathFor(className);
        var method = word();
        var setting = word();
        var member = new ChangedMember(filePath, className, method, 1, 10, "(I)V");
        var run = completedRun(List.of(), List.of(), List.of(), List.of(),
                List.of(Exclusion.builder().target(className + "#" + method).setting(setting).build()),
                new DerivedMembers(List.of(member)), 0);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), filed::add,
                instant());
        var excluded = result.notMutated().stream().filter(entry -> entry.kind() == NotMutatedKind.EXCLUDED)
                .findFirst().orElseThrow();

        assertAll(
                () -> assertEquals(filePath, excluded.filePath(),
                        "The excluded entry falls back to the member file path"),
                () -> assertEquals(1, filed.size(), "One excluded finding is filed"),
                () -> assertEquals(filePath, filed.getFirst().filePath(),
                        "The excluded finding carries the member file path"),
                () -> assertEquals(1, filed.getFirst().line(),
                        "The excluded finding carries the member start line"));
    }

    @Test
    @DisplayName("an unmatched class or method exclusion with a file path keeps its target")
    void unmatchedMethodExclusionWithFilePathKeepsTarget() {
        var className = word() + "." + word();
        var method = word();
        var filePath = pathFor(className);
        var setting = word();
        var target = className + "#" + method;
        var run = completedRun(List.of(), List.of(), List.of(), List.of(),
                List.of(Exclusion.builder().target(target).filePath(filePath).setting(setting).build()),
                new NotDerivedMembers("no language server for " + word()), 0);

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), _ -> {
        }, instant());
        var excluded = result.notMutated().stream().filter(entry -> entry.kind() == NotMutatedKind.EXCLUDED)
                .findFirst().orElseThrow();

        assertAll(
                () -> assertEquals(filePath, excluded.filePath(), "The unmatched exclusion keeps its file path"),
                () -> assertEquals(className, excluded.className(), "The unmatched exclusion keeps its class"),
                () -> assertEquals(method, excluded.methodName(), "The unmatched exclusion keeps its method"),
                () -> assertTrue(excluded.target().contains(target),
                        "The rendered target keeps the class and method"));
    }

    @Test
    @DisplayName("a timed-out mutant entry carries its file path and class and renders both")
    void timedOutMutantEntryCarriesFilePathAndClass() {
        // The file path and mutator are the wire contract of a timed-out mutant.
        var timedOut = new TimedOutMutant("src/main/java/a/B.java", 42, "MATH", "a.B");
        var run = completedRun(List.of(), List.of(timedOut), List.of(), List.of(), List.of(),
                new DerivedMembers(List.of()), 1);
        var filed = new ArrayList<Finding>();

        var result = MutationStep.complete(run, () -> "F-" + Generators.integers(1, 999).next(), filed::add,
                instant());
        var entry = result.notMutated().stream()
                .filter(candidate -> candidate.kind() == NotMutatedKind.TIMED_OUT).findFirst().orElseThrow();
        var section = SurvivingMutantsSection.render(result).orElseThrow();

        assertAll(
                () -> assertEquals("src/main/java/a/B.java", entry.filePath(),
                        "the timed_out entry carries its file path"),
                () -> assertEquals("src/main/java/a/B.java", filed.getFirst().filePath(),
                        "the timed_out finding carries its file path"),
                () -> assertTrue(filed.getFirst().summary().contains("src/main/java/a/B.java:42")
                        && filed.getFirst().summary().contains("MATH")
                        && filed.getFirst().summary().contains("a.B"),
                        "the timed_out summary names file, mutator and class"),
                () -> assertTrue(section.contains("`src/main/java/a/B.java:42`")
                        && section.contains("MATH") && section.contains("a.B"),
                        "the timed_out section names file, mutator and class"));
    }
}
