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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The native mutation-report-json parser ({@code mutation-report-json}): the fixture below {@code ported/mutation}, the
 * status table of the mutation-testing-report-schema JSON, the range location, the streamed bounded read, the freshness
 * gate and the skipped embedded source text. The parser takes no exit code, so a full report is read whatever the job's
 * exit was.
 *
 * @since 0.1
 */
@DisplayName("MutationReportJsonParser")
class MutationReportJsonParserTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("reads the fixture report with its format, range style and every status outcome")
    void readsTheFixtureReport() {
        MutationReport report = MutationReportFixtures.reportOf(
                MutationReportJsonParser.parse(MutationReportFixtures.path("mutation-report.json"), Instant.EPOCH));

        assertAll(
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, report.format(),
                        "The report names the mutation-report-json format"),
                () -> assertEquals("mutation-report-json", report.format().id(),
                        "The format id is mutation-report-json"),
                () -> assertEquals("line_range", report.format().locatesBy().wireName(),
                        "The JSON report locates by line range"),
                () -> assertEquals(8, report.mutants().size(), "The fixture carries eight mutants"),
                () -> assertEquals(2, report.killedMutants(), "Killed and timeout make the killed figure two"),
                () -> assertEquals(List.of(MutationStatus.KILLED, MutationStatus.SURVIVED,
                                MutationStatus.NO_COVERAGE, MutationStatus.TIMED_OUT, MutationStatus.IGNORED,
                                MutationStatus.NON_VIABLE, MutationStatus.NON_VIABLE, MutationStatus.NON_VIABLE),
                        report.mutants().stream().map(MutationReport.Mutant::status).toList(),
                        "Every JSON status maps to its outcome"));
    }

    @Test
    @DisplayName("reads the file path, range, mutator and ignored reason of each mutant")
    void readsTheMutantFields() {
        MutationReport report = MutationReportFixtures.reportOf(
                MutationReportJsonParser.parse(MutationReportFixtures.path("mutation-report.json"), Instant.EPOCH));
        MutationReport.Mutant killed = report.mutants().getFirst();
        MutationReport.Mutant survived = report.mutants().get(1);
        MutationReport.Mutant noCoverage = report.mutants().get(2);
        MutationReport.Mutant timedOut = report.mutants().get(3);
        MutationReport.Mutant ignored = report.mutants().get(4);

        assertAll(
                () -> assertEquals("src/calculator.js", killed.filePath(), "The files key is the file path"),
                () -> assertEquals(2, killed.line(), "The start line is the mutant line"),
                () -> assertEquals(2, killed.endLine(), "The end line is the mutant end line"),
                () -> assertEquals("ArithmeticOperator", killed.mutator(), "The mutator is the mutatorName"),
                () -> assertNull(killed.className(), "A JSON mutant names no class"),
                () -> assertNull(killed.methodName(), "A JSON mutant names no method"),
                () -> assertNull(killed.signature(), "A JSON mutant names no signature"),
                () -> assertNull(killed.exclusionReason(), "A killed mutant carries no exclusion reason"),
                () -> assertEquals("ConditionalExpression", survived.mutator(),
                        "The survived mutant keeps its mutator"),
                () -> assertEquals(6, survived.line(), "The survived mutant keeps its line"),
                () -> assertEquals(9, noCoverage.line(), "The uncovered mutant keeps its line"),
                () -> assertEquals(MutationStatus.TIMED_OUT, timedOut.status(),
                        "A Timeout mutant maps to timed out"),
                () -> assertEquals(11, timedOut.line(), "The timeout mutant starts at line 11"),
                () -> assertEquals(13, timedOut.endLine(), "The timeout mutant ends at line 13"),
                () -> assertEquals(MutationStatus.IGNORED, ignored.status(),
                        "An Ignored mutant maps to ignored"),
                () -> assertEquals("ignored by mutator comment", ignored.exclusionReason(),
                        "The statusReason names the ignored reason"));
    }

    @Test
    @DisplayName("skips embedded source text and test file source, never holding it")
    void skipsEmbeddedSourceText() {
        MutationReport report = MutationReportFixtures.reportOf(
                MutationReportJsonParser.parse(MutationReportFixtures.path("mutation-report.json"), Instant.EPOCH));
        String rendered = report.toString();

        assertAll(
                () -> assertFalse(rendered.contains("SOURCE-TEXT-SENTINEL"),
                        "The file source text is not held in the report"),
                () -> assertFalse(rendered.contains("ANOTHER-SOURCE-SENTINEL"),
                        "The empty file source is not held in the report"),
                () -> assertFalse(rendered.contains("TEST-SOURCE-SENTINEL"),
                        "The test file source is not held in the report"));
    }

    @Test
    @DisplayName("reads a report with empty files or an explicit empty mutants array, never a refusal")
    void readsAReportWithoutMutants() {
        MutationReport noFiles = MutationReportFixtures.reportOf(
                MutationReportJsonParser.parse("{\"schemaVersion\":\"2\",\"files\":{}}"));
        MutationReport emptyFile = MutationReportFixtures.reportOf(MutationReportJsonParser.parse("""
                {"schemaVersion":"2","files":{"src/a.js":{"mutants":[]}}}
                """));

        assertAll(
                () -> assertEquals(0, noFiles.mutants().size(), "The empty files map has no mutant"),
                () -> assertEquals(0, noFiles.killedMutants(), "A report without mutants kills none"),
                () -> assertEquals(0, emptyFile.mutants().size(), "A file without mutants has no mutant"),
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, noFiles.format(),
                        "The empty report keeps its format"));
    }

    @Test
    @DisplayName("converts the exclusive end position to the inclusive end line")
    void convertsExclusiveEndLocation() {
        MutationReport endingAtColumnOne = MutationReportFixtures.reportOf(MutationReportJsonParser.parse("""
                {"files":{"src/a.js":{"mutants":[
                  {"mutatorName":"M","status":"Killed",
                   "location":{"start":{"line":5,"column":1},"end":{"line":6,"column":1}}}
                ]}}}
                """));
        MutationReport endingPastColumnOne = MutationReportFixtures.reportOf(MutationReportJsonParser.parse("""
                {"files":{"src/a.js":{"mutants":[
                  {"mutatorName":"M","status":"Killed",
                   "location":{"start":{"line":5,"column":1},"end":{"line":6,"column":2}}}
                ]}}}
                """));
        MutationReport endingAtColumnZero = MutationReportFixtures.reportOf(MutationReportJsonParser.parse("""
                {"files":{"src/a.js":{"mutants":[
                  {"mutatorName":"M","status":"Killed",
                   "location":{"start":{"line":5,"column":0},"end":{"line":6,"column":0}}}
                ]}}}
                """));

        assertAll(
                () -> assertEquals(5, endingAtColumnOne.mutants().getFirst().line(),
                        "The start line is preserved as the mutant line"),
                () -> assertEquals(5, endingAtColumnOne.mutants().getFirst().endLine(),
                        "An end at column 1 covers only the preceding line"),
                () -> assertEquals(5, endingAtColumnZero.mutants().getFirst().endLine(),
                        "An end at column 0 covers only the preceding line"),
                () -> assertEquals(5, endingPastColumnOne.mutants().getFirst().line(),
                        "The start line stays the same for a multiline mutant"),
                () -> assertEquals(6, endingPastColumnOne.mutants().getFirst().endLine(),
                        "An end past column 1 keeps the end line"));
    }

    @Test
    @DisplayName("reads the TimedOut alias and counts it in the tool's killed figure")
    void readsTheTimedOutAlias() {
        MutationReport report = MutationReportFixtures.reportOf(MutationReportJsonParser.parse("""
                {"files":{"src/a.js":{"mutants":[
                  {"mutatorName":"M","status":"TimedOut","location":{"start":{"line":5,"column":0},
                   "end":{"line":5,"column":1}}}]}}}
                """));

        assertAll(
                () -> assertEquals(1, report.mutants().size(), "The report carries one mutant"),
                () -> assertEquals(MutationStatus.TIMED_OUT, report.mutants().getFirst().status(),
                        "The TimedOut alias maps to timed out"),
                () -> assertEquals(1, report.killedMutants(),
                        "The tool's killed figure includes the timed out mutant"));
    }

    @Test
    @DisplayName("refuses a missing report naming the format and its file name only")
    void refusesAMissingReport() {
        Path absent = directory.resolve("absent-mutation.json");

        MutationParseResult.Refused refused = refused(
                MutationReportJsonParser.parse(absent, Instant.EPOCH));

        assertAll(
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, refused.format(),
                        "The refusal names mutation-report-json"),
                () -> assertTrue(refused.reason().startsWith("mutation-report-json: "),
                        "The reason opens with the format identifier"),
                () -> assertTrue(refused.reason().contains("absent-mutation.json"),
                        "The reason names the missing file"),
                () -> assertTrue(refused.reason().contains("no such file"),
                        "The reason names the failure kind"),
                () -> assertFalse(refused.reason().contains(directory.toString()),
                        "The reason never names the directory"));
    }

    @Test
    @DisplayName("refuses a report older than the job start and accepts a fresher one")
    void refusesAnOldReport() throws Exception {
        Path reportFile = write("old-mutation.json", Files.readString(
                MutationReportFixtures.path("mutation-report.json")));
        Instant jobStart = Instant.parse("2026-12-31T12:00:00Z");
        Files.setLastModifiedTime(reportFile, FileTime.from(jobStart.minusSeconds(1)));

        MutationParseResult tooOld = MutationReportJsonParser.parse(reportFile, jobStart);
        MutationParseResult freshEnough = MutationReportJsonParser.parse(reportFile, jobStart.minusSeconds(2));

        MutationParseResult.Refused refused = refused(tooOld);
        assertAll(
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, refused.format(),
                        "The stale refusal names the JSON format"),
                () -> assertTrue(refused.reason().startsWith("mutation-report-json: "),
                        "The stale reason opens with the format id"),
                () -> assertTrue(refused.reason().contains("older than the job's start"),
                        "The stale reason states the report is older"),
                () -> assertInstanceOf(MutationParseResult.Parsed.class, freshEnough,
                        "A report newer than the job start is parsed"));
    }

    @Test
    @DisplayName("refuses a cut report naming the format")
    void refusesACutReport() throws Exception {
        String full = Files.readString(MutationReportFixtures.path("mutation-report.json"));
        Path cut = write("cut-mutation.json", full.substring(0, full.length() / 2));

        MutationParseResult.Refused refused = refused(MutationReportJsonParser.parse(cut, Instant.EPOCH));

        assertAll(
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, refused.format(),
                        "The cut refusal names the JSON format"),
                () -> assertTrue(refused.reason().startsWith("mutation-report-json: "),
                        "The cut refusal opens with the format id"));
    }

    @Test
    @DisplayName("reads a report at the stream bound and refuses one byte past it")
    void enforcesTheStreamBound() throws Exception {
        Path reportFile = write("bounded-mutation.json", Files.readString(
                MutationReportFixtures.path("mutation-report.json")));
        long size = Files.size(reportFile);

        MutationParseResult over = MutationReportJsonParser.parse(reportFile, size - 1, Instant.EPOCH);
        MutationParseResult at = MutationReportJsonParser.parse(reportFile, size, Instant.EPOCH);

        MutationParseResult.Refused refused = refused(over);
        assertAll(
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, refused.format(),
                        "The bound refusal names the JSON format"),
                () -> assertTrue(refused.reason().contains("limit of " + (size - 1) + " bytes"),
                        "The refusal names the byte limit of the stream"),
                () -> assertInstanceOf(MutationParseResult.Parsed.class, at,
                        "A report at its size is parsed"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedDocuments")
    @DisplayName("refuses an unknown, pending or malformed mutant and document")
    void refusesMalformedDocuments(String name, String json, String expectedReason) {
        MutationParseResult.Refused refused = refused(MutationReportJsonParser.parse(json));

        assertAll(
                () -> assertEquals(MutationFormat.MUTATION_REPORT_JSON, refused.format(),
                        "The malformed refusal names the JSON format"),
                () -> assertTrue(refused.reason().startsWith("mutation-report-json: "),
                        "The malformed reason opens with the format id"),
                () -> assertTrue(refused.reason().contains(expectedReason),
                        "The reason names the broken status or field"));
    }

    static Stream<Arguments> malformedDocuments() {
        return Stream.of(
                Arguments.of("Non-object root", "[]", "the document root is not an object"),
                Arguments.of("Missing files", "{}", "the document carries no files"),
                Arguments.of("Files is not an object", "{\"files\":[]}", "files is not an object"),
                Arguments.of("File is not an object", "{\"files\":{\"src/a.js\":[]}}",
                        "is not an object"),
                Arguments.of("Missing mutants array", "{\"files\":{\"src/a.js\":{}}}",
                        "carries no mutants array"),
                Arguments.of("Truncated document", "{\"files\":{\"src/a.js\":{\"mutants\":[{\"mutatorName\":"
                        + "\"M\",\"status\":\"Killed\"", "mutation-report-json"),
                Arguments.of("Content after the document", "{\"files\":{}}{}", "content after the document"),
                Arguments.of("Unknown status", mutantDocument("\"status\":\"Exploded\","
                        + "\"location\":{\"start\":{\"line\":1}}"), "unknown mutant status"),
                Arguments.of("Pending status", mutantDocument("\"status\":\"Pending\","
                        + "\"location\":{\"start\":{\"line\":1}}"), "has no outcome"),
                Arguments.of("Missing status", mutantDocument("\"location\":{\"start\":{\"line\":1}}"),
                        "carries no status"),
                Arguments.of("Missing mutator name", "{\"files\":{\"src/a.js\":{\"mutants\":[{\"status\":"
                        + "\"Killed\",\"location\":{\"start\":{\"line\":1}}}]}}}", "carries no mutatorName"),
                Arguments.of("Missing start line", mutantDocument("\"status\":\"Killed\","
                        + "\"location\":{\"start\":{\"column\":1}}"), "location.start.line is absent"),
                Arguments.of("Line below one", mutantDocument("\"status\":\"Killed\","
                        + "\"location\":{\"start\":{\"line\":0}}"), "location.start.line is below 1"),
                Arguments.of("End line before start", mutantDocument("\"status\":\"Killed\","
                        + "\"location\":{\"start\":{\"line\":5},\"end\":{\"line\":4}}"),
                        "location.end.line is before start.line"),
                Arguments.of("Duplicate status key", mutantDocument("\"status\":\"Killed\","
                        + "\"status\":\"Survived\",\"location\":{\"start\":{\"line\":1}}"), "status"));
    }

    private static String mutantDocument(String fields) {
        return "{\"files\":{\"src/a.js\":{\"mutants\":[{\"mutatorName\":\"M\"," + fields + "}]}}}";
    }

    private static MutationParseResult.Refused refused(MutationParseResult result) {
        return assertInstanceOf(MutationParseResult.Refused.class, result, "The document is refused");
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(directory.resolve(name), content, StandardCharsets.UTF_8);
    }
}
