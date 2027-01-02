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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.MutationFormat;
import de.planmarshall.core.build.MutationParseResult;
import de.planmarshall.core.build.MutationReport;
import de.planmarshall.core.build.MutationReportJsonParser;
import de.planmarshall.core.build.MutationStatus;
import de.planmarshall.core.build.PitReportParser;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.workflow.finalize.MutationStep.ChangedMember;
import de.planmarshall.workflow.finalize.MutationStep.DerivedMembers;
import de.planmarshall.workflow.finalize.MutationStep.MutationRun;
import de.planmarshall.workflow.finalize.MutationStep.NotMutated;
import de.planmarshall.workflow.finalize.MutationStep.NotMutatedKind;
import de.planmarshall.workflow.finalize.MutationStep.RangeMembers;
import de.planmarshall.workflow.finalize.MutationStep.Result;
import de.planmarshall.workflow.finalize.MutationStep.RunStatus;

/**
 * The one conversion of a parsed mutation report into the mutation step's {@link MutationRun} (Phase Workflows §
 * Mutation Step): survivors, timed-out mutants never counted as killed, exclusions, non-viable counts per method or
 * changed range, a range without a mutant yielding {@code no_mutant} with no member derived, and the step's filing over
 * the converted run for both compiled report formats. The inline reports are wire-format contract literals of PIT's XML
 * and of the mutation-testing-report-schema JSON.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("Mutation report conversion")
class MutationReportConversionTest {

    @TempDir
    java.nio.file.Path directory;

    private static final String XML_HEADER = """
            <?xml version="1.0" encoding="UTF-8"?>
            <mutations>
            """;

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static MutationReport parsed(MutationParseResult result) {
        MutationParseResult.Parsed parsed =
                assertInstanceOf(MutationParseResult.Parsed.class, result, "The mutation report is parsed");
        return parsed.report();
    }

    private static Result complete(MutationRun run, List<Finding> filed) {
        var ids = new AtomicInteger();
        return MutationStep.complete(run, () -> "F-" + ids.incrementAndGet(), filed::add, instant());
    }

    @Test
    @DisplayName("converts a PIT report into survivors, methods and a timed out mutant not counted as killed")
    void convertsAPitReport() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <mutations>
                <mutation status="KILLED"><sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass><mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription><lineNumber>10</lineNumber>
                  <mutator>MathMutator</mutator></mutation>
                <mutation status="SURVIVED"><sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass><mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription><lineNumber>11</lineNumber>
                  <mutator>BoundaryMutator</mutator></mutation>
                <mutation status="NO_COVERAGE"><sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass><mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription><lineNumber>12</lineNumber>
                  <mutator>ReturnMutator</mutator></mutation>
                <mutation status="TIMED_OUT"><sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass><mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription><lineNumber>13</lineNumber>
                  <mutator>CallMutator</mutator></mutation>
                <mutation status="NON_VIABLE"><sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass><mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription><lineNumber>14</lineNumber>
                  <mutator>MathMutator</mutator></mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/Calc.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.Calc", "add", 1, 20, "(II)I"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, report.format(), "The report is the PIT format"),
                () -> assertEquals(RunStatus.COMPLETED, run.status(), "A parsed report yields a completed run"),
                () -> assertEquals(2, report.killedMutants(), "The PIT killed figure includes the timed out one"),
                () -> assertEquals(2, run.killedMutants(), "The conversion keeps the tool's killed figure"),
                () -> assertEquals(1, run.methodRuns().size(), "One method unit is aggregated for the method"),
                () -> assertEquals(5, run.methodRuns().getFirst().generatedMutants(),
                        "All five mutants are generated for the method"),
                () -> assertEquals(4, run.methodRuns().getFirst().viableMutants(),
                        "The non-viable mutant is not viable for the method"),
                () -> assertEquals(2, run.survivingMutants().size(), "Both survivors convert to surviving mutants"),
                () -> assertEquals(SurvivingMutant.Reason.SURVIVED, run.survivingMutants().get(0).reason(),
                        "The survived mutant keeps its reason"),
                () -> assertEquals(SurvivingMutant.Reason.NO_COVERAGE, run.survivingMutants().get(1).reason(),
                        "The uncovered mutant keeps its reason"),
                () -> assertEquals(filePath, run.survivingMutants().get(0).filePath(),
                        "The survivor carries the report's file path"),
                () -> assertEquals(11, run.survivingMutants().get(0).line(), "The survivor carries its line"),
                () -> assertEquals("com.example.Calc", run.survivingMutants().get(0).className(),
                        "The survivor carries the class where named"),
                () -> assertEquals(1, run.timedOutMutants().size(), "The timed out mutant is listed once"),
                () -> assertEquals(13, run.timedOutMutants().getFirst().line(),
                        "The timed out mutant keeps its line"),
                () -> assertEquals(1, result.killedMutants(), "The step subtracts the timed out mutant"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.TIMED_OUT
                                        && Integer.valueOf(13).equals(entry.line())),
                        "The timed out mutant is a not_mutated timed_out entry"),
                () -> assertEquals(3, filed.size(), "Two survivors and one timed out finding are filed"),
                () -> assertTrue(filed.stream().noneMatch(Finding::blocking),
                        "Every mutation finding is non-blocking"),
                () -> assertTrue(filed.stream().allMatch(finding -> filePath.equals(finding.filePath())),
                        "Every mutant finding carries the file path"),
                () -> assertTrue(filed.getFirst().summary().contains("survived"),
                        "The first survivor finding names survived"),
                () -> assertTrue(filed.get(1).summary().contains("no_coverage"),
                        "The second survivor finding names no_coverage"));
    }

    @Test
    @DisplayName("converts a JSON range report with its survivors and range counts")
    void convertsAJsonRangeReport() {
        String json = """
                {"files":{"src/app.js":{"mutants":[
                  {"mutatorName":"ArithmeticOperator","status":"Survived",
                   "location":{"start":{"line":10,"column":1},"end":{"line":10,"column":2}}},
                  {"mutatorName":"StringLiteral","status":"NoCoverage",
                   "location":{"start":{"line":11,"column":1},"end":{"line":11,"column":2}}},
                  {"mutatorName":"BlockStatement","status":"Killed",
                   "location":{"start":{"line":12,"column":1},"end":{"line":12,"column":2}}},
                  {"mutatorName":"ConditionalExpression","status":"RuntimeError",
                   "location":{"start":{"line":13,"column":1},"end":{"line":13,"column":2}}}
                ]}}}
                """;
        MutationReport report = parsed(MutationReportJsonParser.parse(json));
        MutationRun run = MutationStep.fromReport(report, new RangeMembers(List.of(
                new ChangedRange("src/app.js", 9, 14))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, report.format(),
                        "The report is the mutation-report-json format"),
                () -> assertEquals(1, run.rangeRuns().size(), "One changed range is counted"),
                () -> assertEquals(4, run.rangeRuns().getFirst().generatedMutants(),
                        "All four mutants belong to the changed range"),
                () -> assertEquals(3, run.rangeRuns().getFirst().viableMutants(),
                        "The runtime error mutant is not viable"),
                () -> assertEquals(2, run.survivingMutants().size(), "Both survivors convert to survivors"),
                () -> assertEquals("src/app.js", run.survivingMutants().getFirst().filePath(),
                        "The survivor carries the JSON file path"),
                () -> assertEquals(SurvivingMutant.Reason.NO_COVERAGE, run.survivingMutants().get(1).reason(),
                        "The JSON NoCoverage mutant keeps its reason"),
                () -> assertEquals(1, result.killedMutants(), "The killed mutant is counted and nothing else"),
                () -> assertEquals(2, filed.size(), "Two survivor findings are filed"),
                () -> assertTrue(filed.get(1).summary().contains("no_coverage"),
                        "The finding summary names the no coverage reason"));
    }

    @Test
    @DisplayName("a changed range without a mutant yields no_mutant with no member derived")
    void rangeWithoutMutantYieldsNoMutant() {
        String json = """
                {"files":{"src/app.js":{"mutants":[
                  {"mutatorName":"ArithmeticOperator","status":"Survived",
                   "location":{"start":{"line":10,"column":1},"end":{"line":10,"column":2}}}
                ]}}}
                """;
        MutationReport report = parsed(MutationReportJsonParser.parse(json));
        MutationRun run = MutationStep.fromReport(report, new RangeMembers(List.of(
                new ChangedRange("src/app.js", 10, 12), new ChangedRange("src/app.js", 30, 40))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        NotMutated noMutant = result.notMutated().stream()
                .filter(entry -> entry.kind() == NotMutatedKind.NO_MUTANT).findFirst().orElseThrow();
        assertAll(
                () -> assertEquals(2, run.rangeRuns().size(), "Both changed ranges get a range run"),
                () -> assertEquals(0, run.rangeRuns().get(1).generatedMutants(),
                        "The untouched range generated no mutant"),
                () -> assertEquals("src/app.js", noMutant.filePath(), "The no_mutant entry carries the file"),
                () -> assertEquals(30, noMutant.line(), "The no_mutant entry starts at the range"),
                () -> assertEquals(40, noMutant.endLine(), "The no_mutant entry names the range end"),
                () -> assertNull(noMutant.className(), "No class member is derived for the range"),
                () -> assertNull(noMutant.methodName(), "No method is derived for the range"),
                () -> assertNull(noMutant.signature(), "No member signature is derived for the range"),
                () -> assertEquals("src/app.js:30-40", noMutant.target(),
                        "The range renders as file:start-end with no member"),
                () -> assertEquals(2, filed.size(), "One survivor and one no_mutant finding are filed"));
    }

    @Test
    @DisplayName("a range with only non-viable mutants yields no_viable_mutant")
    void rangeWithOnlyNonViableMutantsYieldsNoViableMutant() {
        String json = """
                {"files":{"src/a.js":{"mutants":[
                  {"mutatorName":"M1","status":"CompileError",
                   "location":{"start":{"line":5,"column":1},"end":{"line":5,"column":2}}},
                  {"mutatorName":"M2","status":"RuntimeError",
                   "location":{"start":{"line":5,"column":1},"end":{"line":5,"column":3}}},
                  {"mutatorName":"M3","status":"MemoryError",
                   "location":{"start":{"line":6,"column":1},"end":{"line":6,"column":2}}}
                ]}}}
                """;
        MutationReport report = parsed(MutationReportJsonParser.parse(json));
        MutationRun run = MutationStep.fromReport(report, new RangeMembers(List.of(
                new ChangedRange("src/a.js", 1, 10))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(3, run.rangeRuns().getFirst().generatedMutants(),
                        "All three mutants are generated for the range"),
                () -> assertEquals(0, run.rangeRuns().getFirst().viableMutants(),
                        "No mutant is viable for the range"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NO_VIABLE_MUTANT
                                        && "src/a.js".equals(entry.filePath())),
                        "The range is reported as no_viable_mutant"),
                () -> assertEquals(0, result.killedMutants(), "No mutant is counted as killed"),
                () -> assertTrue(result.survivingMutants().isEmpty(), "No survivor is reported"),
                () -> assertEquals(1, filed.size(), "One no_viable_mutant finding is filed"));
    }

    @Test
    @DisplayName("a timed out mutant is counted in the tool's figure and never as killed")
    void timedOutMutantIsNotKilled() {
        MutationReport report = new MutationReport(MutationFormat.MUTATION_REPORT_JSON, List.of(
                MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("src/a.js").line(1)
                        .endLine(1).mutator("KilledMutator").build(),
                MutationReport.Mutant.builder().status(MutationStatus.TIMED_OUT).filePath("src/a.js").line(2)
                        .endLine(2).mutator("TimeoutMutator").build()), 2);
        MutationRun run = MutationStep.fromReport(report, new RangeMembers(List.of(
                new ChangedRange("src/a.js", 1, 5))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(2, report.killedMutants(), "The report includes the timed out figure"),
                () -> assertEquals(2, run.killedMutants(), "The run keeps the tool's killed figure"),
                () -> assertEquals(1, result.killedMutants(), "The step subtracts the timed out mutant"),
                () -> assertEquals(1, run.timedOutMutants().size(), "The timed out mutant is listed"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.TIMED_OUT),
                        "The timed out mutant is a not_mutated entry"),
                () -> assertEquals(2, run.rangeRuns().getFirst().generatedMutants(),
                        "Both mutants belong to the changed range"),
                () -> assertEquals(2, run.rangeRuns().getFirst().viableMutants(),
                        "Both mutants are viable for the changed range"));
    }

    @Test
    @DisplayName("an ignored JSON mutant becomes an exclusion keeping its range location")
    void ignoredJsonMutantBecomesExclusion() {
        String json = """
                {"files":{"src/a.js":{"mutants":[
                  {"mutatorName":"StringLiteral","status":"Ignored","statusReason":"ignored by comment",
                   "location":{"start":{"line":4,"column":1},"end":{"line":5,"column":2}}}
                ]}}}
                """;
        MutationReport report = parsed(MutationReportJsonParser.parse(json));
        MutationRun run = MutationStep.fromReport(report, new RangeMembers(List.of(
                new ChangedRange("src/a.js", 1, 10))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);
        var excluded = result.notMutated().stream()
                .filter(entry -> entry.kind() == NotMutatedKind.EXCLUDED).findFirst().orElseThrow();

        assertAll(
                () -> assertEquals(1, run.exclusions().size(), "The ignored mutant becomes one exclusion"),
                () -> assertEquals("src/a.js:4-5", run.exclusions().getFirst().target(),
                        "The exclusion target is the mutant line range"),
                () -> assertEquals("src/a.js", run.exclusions().getFirst().filePath(),
                        "The exclusion carries the file path"),
                () -> assertEquals("ignored by comment", run.exclusions().getFirst().comment(),
                        "The exclusion carries the report's reason"),
                () -> assertNull(run.exclusions().getFirst().setting(),
                        "A report reason fills the comment and not the setting"),
                () -> assertEquals(4, excluded.line(), "The unmatched range exclusion keeps its start line"),
                () -> assertEquals(5, excluded.endLine(), "The unmatched range exclusion keeps its end line"),
                () -> assertEquals("src/a.js:4-5", excluded.target(),
                        "The unmatched range exclusion keeps its range target"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED
                                        && "ignored by comment".equals(entry.comment())),
                        "The excluded mutant is listed as a not_mutated entry"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NO_VIABLE_MUTANT),
                        "The ignored-only range has no viable mutant"),
                () -> assertEquals(2, filed.size(), "One no_viable_mutant and one excluded finding are filed"),
                () -> assertTrue(filed.stream().anyMatch(finding -> finding.summary().contains("ignored by comment")),
                        "The exclusion finding names the reason"));
    }

    @Test
    @DisplayName("an ignored PIT mutant excludes its changed method by class, method and signature")
    void ignoredPitMutantBecomesMethodExclusion() {
        String xml = """
                <mutations>
                <mutation status="IGNORED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>CallMutator</mutator>
                  <statusReason>ignored by setting</statusReason>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/A.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.A", "run", 1, 10, "()V"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(1, run.exclusions().size(), "The ignored mutant becomes one exclusion"),
                () -> assertEquals("com.example.A#run()V", run.exclusions().getFirst().target(),
                        "The exclusion target is class#method and descriptor"),
                () -> assertEquals("ignored by setting", run.exclusions().getFirst().comment(),
                        "The exclusion carries the report's reason"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED
                                        && "com.example.A".equals(entry.className())
                                        && "run".equals(entry.methodName())
                                        && "()V".equals(entry.signature())),
                        "The method exclusion keeps class, method and signature"),
                () -> assertEquals(1, filed.size(), "One excluded finding is filed"));
    }

    @Test
    @DisplayName("an empty PIT report yields no_mutant for the changed method and no member derived")
    void emptyPitReportYieldsNoMutant() {
        String filePath = "src/main/java/com/example/Calc.java";
        MutationReport report = parsed(PitReportParser.parse("<mutations></mutations>"));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.Calc", "add", 1, 20, "(II)I"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        NotMutated noMutant = result.notMutated().stream()
                .filter(entry -> entry.kind() == NotMutatedKind.NO_MUTANT).findFirst().orElseThrow();
        assertAll(
                () -> assertTrue(run.methodRuns().isEmpty(), "An empty report yields no method run"),
                () -> assertEquals(RunStatus.COMPLETED, result.status(), "The run is completed, not failed"),
                () -> assertEquals("com.example.Calc", noMutant.className(), "The method member keeps its class"),
                () -> assertEquals("add", noMutant.methodName(), "The method member keeps its method"),
                () -> assertEquals(1, noMutant.line(), "The method member starts at its changed line"),
                () -> assertEquals(1, filed.size(), "One no_mutant finding is filed"),
                () -> assertTrue(filed.getFirst().summary().contains("no_mutant"),
                        "The finding summary names the no_mutant marker"));
    }

    @Test
    @DisplayName("a PIT method with only a non-viable mutant yields no_viable_mutant")
    void pitMethodWithOnlyNonViableMutantYieldsNoViableMutant() {
        String xml = """
                <mutations>
                <mutation status="NON_VIABLE">
                  <sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>7</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/Calc.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.Calc", "add", 1, 20, "(II)I"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(1, run.methodRuns().size(), "One method unit is aggregated"),
                () -> assertEquals(1, run.methodRuns().getFirst().generatedMutants(),
                        "The non-viable mutant is generated for the method"),
                () -> assertEquals(0, run.methodRuns().getFirst().viableMutants(),
                        "The non-viable mutant is not viable for the method"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NO_VIABLE_MUTANT
                                        && "com.example.Calc".equals(entry.className())),
                        "The method is reported as no_viable_mutant"),
                () -> assertEquals(1, filed.size(), "One no_viable_mutant finding is filed"));
    }

    @Test
    @DisplayName("a PIT basename sourceFile resolves through the matching changed member")
    void pitBasenameResolvesThroughChangedMember() {
        String xml = """
                <mutations>
                <mutation status="SURVIVED">
                  <sourceFile>Calculator.java</sourceFile>
                  <mutatedClass>com.example.Calculator</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>11</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                <mutation status="TIMED_OUT">
                  <sourceFile>Calculator.java</sourceFile>
                  <mutatedClass>com.example.Calculator</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>13</lineNumber>
                  <mutator>SlowMutator</mutator>
                </mutation>
                <mutation status="IGNORED">
                  <sourceFile>Calculator.java</sourceFile>
                  <mutatedClass>com.example.Calculator</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>12</lineNumber>
                  <mutator>CommentMutator</mutator>
                  <statusReason>ignored by comment</statusReason>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/Calculator.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.Calculator", "add", 1, 20, "(II)I"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(filePath, run.survivingMutants().getFirst().filePath(),
                        "The survivor uses the changed member path"),
                () -> assertEquals(filePath, run.timedOutMutants().getFirst().filePath(),
                        "The timed out mutant uses the changed member path"),
                () -> assertEquals(filePath, run.exclusions().getFirst().filePath(),
                        "The exclusion uses the changed member path"),
                () -> assertTrue(result.notMutated().stream().filter(entry -> entry.kind() == NotMutatedKind.TIMED_OUT)
                                .allMatch(entry -> filePath.equals(entry.filePath())),
                        "The timed_out entry uses the changed member path"),
                () -> assertEquals(3, filed.size(), "One survivor, one timed_out and one excluded finding filed"),
                () -> assertTrue(filed.stream().allMatch(finding -> filePath.equals(finding.filePath())),
                        "Every finding carries the resolved changed member path"));
    }

    @Test
    @DisplayName("a PIT basename with no matching changed member stays the report's sourceFile")
    void pitBasenameWithoutMatchingMemberStaysAsReported() {
        String xml = """
                <mutations>
                <mutation status="SURVIVED">
                  <sourceFile>Calculator.java</sourceFile>
                  <mutatedClass>com.example.Calculator</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>11</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of()));
        var filed = new ArrayList<Finding>();

        complete(run, filed);

        assertAll(
                () -> assertEquals("Calculator.java", run.survivingMutants().getFirst().filePath(),
                        "The unmatched basename stays the report's sourceFile"),
                () -> assertEquals("Calculator.java", filed.getFirst().filePath(),
                        "The filed finding keeps the report's basename"));
    }

    @Test
    @DisplayName("ambiguous changed member paths fall back to the report's sourceFile")
    void pitAmbiguousChangedMemberPathsFallBackToSourceFile() {
        String xml = """
                <mutations>
                <mutation status="SURVIVED">
                  <sourceFile>Calculator.java</sourceFile>
                  <mutatedClass>com.example.Calculator</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>11</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember("src/main/java/com/example/Calculator.java", "com.example.Calculator", "add",
                        1, 20, "(II)I"),
                new ChangedMember("src/test/java/com/example/Calculator.java", "com.example.Calculator", "add",
                        1, 20, "(II)I"))));

        assertEquals("Calculator.java", run.survivingMutants().getFirst().filePath(),
                "An ambiguous member path match falls back to the sourceFile");
    }

    @Test
    @DisplayName("ignored and CompileError mutants in a range yield no_viable_mutant")
    void ignoredAndCompileErrorYieldNoViableMutant() {
        String json = """
                {"files":{"src/a.js":{"mutants":[
                  {"mutatorName":"StringLiteral","status":"Ignored","statusReason":"ignored by comment",
                   "location":{"start":{"line":4,"column":1},"end":{"line":5,"column":2}}},
                  {"mutatorName":"ArithmeticOperator","status":"CompileError",
                   "location":{"start":{"line":6,"column":1},"end":{"line":6,"column":2}}}
                ]}}}
                """;
        MutationReport report = parsed(MutationReportJsonParser.parse(json));
        MutationRun run = MutationStep.fromReport(report, new RangeMembers(List.of(
                new ChangedRange("src/a.js", 1, 10))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(2, run.rangeRuns().getFirst().generatedMutants(),
                        "Both mutants belong to the changed range"),
                () -> assertEquals(0, run.rangeRuns().getFirst().viableMutants(),
                        "Neither the ignored nor the compile error mutant is viable"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NO_VIABLE_MUTANT
                                        && "src/a.js".equals(entry.filePath())),
                        "The range is reported as no_viable_mutant"),
                () -> assertEquals(1, run.exclusions().size(), "The ignored mutant stays one exclusion entry"));
    }

    @Test
    @DisplayName("an ignored PIT mutant is not viable in the method accumulator")
    void ignoredPitMutantIsNotViableInMethodAccumulator() {
        String xml = """
                <mutations>
                <mutation status="IGNORED">
                  <sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>11</lineNumber>
                  <mutator>CommentMutator</mutator>
                  <statusReason>ignored by comment</statusReason>
                </mutation>
                <mutation status="NON_VIABLE">
                  <sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>12</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember("src/main/java/com/example/Calc.java", "com.example.Calc", "add", 1, 20,
                        "(II)I"))));

        assertAll(
                () -> assertEquals(1, run.methodRuns().size(), "One method unit is aggregated"),
                () -> assertEquals(2, run.methodRuns().getFirst().generatedMutants(),
                        "Both mutants are generated for the method"),
                () -> assertEquals(0, run.methodRuns().getFirst().viableMutants(),
                        "Neither the ignored nor the non-viable mutant is viable"));
    }

    @Test
    @DisplayName("PIT methodDescription descriptors match changed member signatures literally")
    void pitMethodDescriptionMatchesDescriptorSignature() {
        String xml = """
                <mutations>
                <mutation status="SURVIVED">
                  <sourceFile>src/main/java/com/example/Calc.java</sourceFile>
                  <mutatedClass>com.example.Calc</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>11</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/Calc.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.Calc", "add", 1, 20, "(II)I"),
                new ChangedMember(filePath, "com.example.Calc", "add", 21, 40, "(J)J"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals("(II)I", run.methodRuns().getFirst().signature(),
                        "The method run keeps the JVM descriptor signature"),
                () -> assertEquals(0, result.notMutated().stream()
                                .filter(entry -> "(II)I".equals(entry.signature())).count(),
                        "The matching descriptor signature is judged"),
                () -> assertEquals(1, result.notMutated().stream()
                                .filter(entry -> entry.kind() == NotMutatedKind.NO_MUTANT
                                        && "(J)J".equals(entry.signature())).count(),
                        "The other descriptor overload has no mutant"));
    }

    @Test
    @DisplayName("equivalent relative paths join JSON mutants to changed ranges")
    void equivalentRelativePathsJoinRanges() {
        String json = """
                {"files":{
                  "./src/a.js":{"mutants":[
                    {"mutatorName":"ArithmeticOperator","status":"Survived",
                     "location":{"start":{"line":10,"column":1},"end":{"line":10,"column":2}}}
                  ]},
                  "src\\\\b.js":{"mutants":[
                    {"mutatorName":"StringLiteral","status":"Killed",
                     "location":{"start":{"line":2,"column":1},"end":{"line":2,"column":2}}}
                  ]}
                }}
                """;
        MutationReport report = parsed(MutationReportJsonParser.parse(json));
        MutationRun run = MutationStep.fromReport(report, new RangeMembers(List.of(
                new ChangedRange("src/a.js", 1, 10), new ChangedRange("src/b.js", 1, 5))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(2, run.rangeRuns().size(), "Both changed ranges get a range run"),
                () -> assertEquals(1, run.rangeRuns().get(0).generatedMutants(),
                        "The leading ./ path matches the changed range"),
                () -> assertEquals(1, run.rangeRuns().get(0).viableMutants(),
                        "The survived mutant is viable for the matched range"),
                () -> assertEquals(1, run.rangeRuns().get(1).generatedMutants(),
                        "The backslash path matches the changed range"),
                () -> assertEquals(1, run.rangeRuns().get(1).viableMutants(),
                        "The killed mutant is viable for the matched range"),
                () -> assertTrue(result.notMutated().isEmpty(), "No matched range is reported as not_mutated"),
                () -> assertEquals(1, filed.size(), "One survivor finding is filed"));
    }

    @Test
    @DisplayName("an ignored PIT mutant excludes only its own overload")
    void ignoredPitMutantExcludesOnlyItsOverload() {
        String xml = """
                <mutations>
                <mutation status="IGNORED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>CallMutator</mutator>
                  <statusReason>ignored by comment</statusReason>
                </mutation>
                <mutation status="NON_VIABLE">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>(I)V</methodDescription>
                  <lineNumber>15</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/A.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.A", "run", 1, 10, "()V"),
                new ChangedMember(filePath, "com.example.A", "run", 11, 20, "(I)V"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(2, result.notMutated().size(), "Both changed overloads are classified"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED
                                        && "()V".equals(entry.signature())),
                        "The overload with the ignored mutant is excluded"),
                () -> assertTrue(result.notMutated().stream()
                                .anyMatch(entry -> entry.kind() == NotMutatedKind.NO_VIABLE_MUTANT
                                        && "(I)V".equals(entry.signature())),
                        "The other overload is no_viable_mutant, not excluded"));
    }

    @Test
    @DisplayName("an absent member signature aggregates compatible overloads regardless of report order")
    void absentSignatureAggregatesCompatibleOverloads() {
        String firstMutant = """
                <mutation status="NON_VIABLE">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                """;
        String secondMutant = """
                <mutation status="KILLED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>(I)V</methodDescription>
                  <lineNumber>15</lineNumber>
                  <mutator>CallMutator</mutator>
                </mutation>
                """;
        String filePath = "src/main/java/com/example/A.java";
        var members = new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.A", "run", 1, 10, null),
                new ChangedMember(filePath, "com.example.A", "run", 11, 20, null)));
        var forward = MutationStep.fromReport(parsed(PitReportParser.parse(XML_HEADER + firstMutant
                + secondMutant + "</mutations>")), members);
        var reversed = MutationStep.fromReport(parsed(PitReportParser.parse(XML_HEADER + secondMutant
                + firstMutant + "</mutations>")), members);
        var forwardResult = complete(forward, new ArrayList<>());
        var reversedResult = complete(reversed, new ArrayList<>());

        assertAll(
                () -> assertTrue(forwardResult.notMutated().isEmpty(),
                        "Compatible overload counts aggregate in report order"),
                () -> assertTrue(reversedResult.notMutated().isEmpty(),
                        "Compatible overload counts aggregate in reverse order"));
    }

    @Test
    @DisplayName("normalizes a source declaration signature against the PIT JVM descriptor")
    void normalizesSourceDeclarationSignatureAgainstDescriptor() {
        String xml = XML_HEADER + """
                <mutation status="KILLED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/A.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.A", "add", 1, 10, "add(int, int)"),
                new ChangedMember(filePath, "com.example.A", "add", 11, 20, "add(long, long)"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertTrue(result.notMutated().stream().noneMatch(entry ->
                                "add(int, int)".equals(entry.signature())),
                        "The source declaration matches the JVM descriptor"),
                () -> assertTrue(result.notMutated().stream().anyMatch(entry ->
                                entry.kind() == NotMutatedKind.NO_MUTANT
                                        && "add(long, long)".equals(entry.signature())),
                        "The other overload remains no_mutant"));
    }

    @Test
    @DisplayName("normalizes source signatures for primitive arrays and varargs")
    void normalizesPrimitiveArrayAndVarargsSignatures() {
        String xml = XML_HEADER + """
                <mutation status="KILLED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>([I)V</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                <mutation status="KILLED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>([Ljava/lang/String;)V</methodDescription>
                  <lineNumber>15</lineNumber>
                  <mutator>CallMutator</mutator>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/A.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.A", "add", 1, 10, "add(int[])"),
                new ChangedMember(filePath, "com.example.A", "add", 11, 20, "add(String...)"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertTrue(result.notMutated().isEmpty(),
                "Primitive arrays and varargs match their JVM descriptors");
    }

    @Test
    @DisplayName("combines per-module PIT reports before classifying changed modules")
    void combinesPerModuleReportsBeforeClassification() throws Exception {
        java.nio.file.Path first = directory.resolve("pit-reports/202601011200/module-a/mutations.xml");
        java.nio.file.Path second = directory.resolve("pit-reports/202601011201/module-b/mutations.xml");
        java.nio.file.Files.createDirectories(first.getParent());
        java.nio.file.Files.createDirectories(second.getParent());
        java.nio.file.Files.writeString(first, XML_HEADER + """
                <mutation status="KILLED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>add</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """);
        java.nio.file.Files.writeString(second, XML_HEADER + """
                <mutation status="SURVIVED">
                  <sourceFile>src/main/java/com/example/B.java</sourceFile>
                  <mutatedClass>com.example.B</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>7</lineNumber>
                  <mutator>CallMutator</mutator>
                </mutation>
                </mutations>
                """);
        MutationReport report = parsed(PitReportParser.parse(directory.resolve("pit-reports"), Instant.EPOCH));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember("src/main/java/com/example/A.java", "com.example.A", "add", 1, 10, "(II)I"),
                new ChangedMember("src/main/java/com/example/B.java", "com.example.B", "run", 1, 10, "()V"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(2, report.mutants().size(), "Both module reports were read"),
                () -> assertEquals("src/main/java/com/example/B.java",
                        run.survivingMutants().getFirst().filePath(),
                        "The survivor of the second module is kept"),
                () -> assertTrue(result.notMutated().isEmpty(),
                        "Neither changed module is called no_mutant after combining"));
    }

    @Test
    @DisplayName("a survivor in a sibling method resolves its file through the changed class")
    void siblingMethodSurvivorResolvesThroughClass() {
        String xml = XML_HEADER + """
                <mutation status="SURVIVED">
                  <sourceFile>Calculator.java</sourceFile>
                  <mutatedClass>com.example.Calculator</mutatedClass>
                  <mutatedMethod>subtract</mutatedMethod>
                  <methodDescription>(II)I</methodDescription>
                  <lineNumber>30</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/Calculator.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.Calculator", "add", 1, 20, "(II)I"))));
        var filed = new ArrayList<Finding>();

        complete(run, filed);

        assertAll(
                () -> assertEquals(filePath, run.survivingMutants().getFirst().filePath(),
                        "The survivor resolves through the changed class"),
                () -> assertEquals(filePath, filed.getFirst().filePath(),
                        "The survivor finding carries the repository path"));
    }

    @Test
    @DisplayName("a PIT lambda mutant is attributed to the changed overload enclosing its line")
    void pitLambdaMutantMapsToEnclosingOverload() {
        String xml = XML_HEADER + """
                <mutation status="KILLED">
                  <sourceFile>src/main/java/com/example/A.java</sourceFile>
                  <mutatedClass>com.example.A</mutatedClass>
                  <mutatedMethod>lambda$run$0</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>MathMutator</mutator>
                </mutation>
                </mutations>
                """;
        String filePath = "src/main/java/com/example/A.java";
        MutationReport report = parsed(PitReportParser.parse(xml));
        MutationRun run = MutationStep.fromReport(report, new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.A", "run", 1, 10, "()V"),
                new ChangedMember(filePath, "com.example.A", "run", 11, 20, "(I)V"))));
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals("run", run.methodRuns().getFirst().methodName(),
                        "The lambda mutant maps to its enclosing method"),
                () -> assertEquals("()V", run.methodRuns().getFirst().signature(),
                        "The lambda mutant maps to the enclosing overload signature"),
                () -> assertTrue(result.notMutated().stream().noneMatch(entry ->
                                "()V".equals(entry.signature())),
                        "The overload holding the lambda mutant is judged"),
                () -> assertTrue(result.notMutated().stream().anyMatch(entry ->
                                entry.kind() == NotMutatedKind.NO_MUTANT && "(I)V".equals(entry.signature())),
                        "Only the overload without mutants is reported as no_mutant"));
    }

    @Test
    @DisplayName("a broad method exclusion still excludes every overload of the method")
    void broadMethodExclusionExcludesEveryOverload() {
        String filePath = "src/main/java/com/example/A.java";
        var members = new DerivedMembers(List.of(
                new ChangedMember(filePath, "com.example.A", "run", 1, 10, "()V"),
                new ChangedMember(filePath, "com.example.A", "run", 11, 20, "(I)V")));
        MutationRun run = MutationRun.builder()
                .status(RunStatus.COMPLETED)
                .killedMutants(0)
                .survivingMutants(List.of())
                .timedOutMutants(List.of())
                .methodRuns(List.of(
                        new MutationStep.MethodRun("com.example.A", "run", 1, 1, "()V"),
                        new MutationStep.MethodRun("com.example.A", "run", 1, 1, "(I)V")))
                .rangeRuns(List.of())
                .exclusions(List.of(MutationStep.Exclusion.builder().target("com.example.A#run")
                        .filePath(filePath).setting("mutators.off").build()))
                .changedMembers(members)
                .build();
        var filed = new ArrayList<Finding>();

        Result result = complete(run, filed);

        assertAll(
                () -> assertEquals(2, result.notMutated().size(), "Both overloads are listed once"),
                () -> assertTrue(result.notMutated().stream()
                                .allMatch(entry -> entry.kind() == NotMutatedKind.EXCLUDED),
                        "The broad configuration exclusion matches every overload"));
    }
}
