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
 * The native PIT XML mutation report parser ({@code pit-xml}): the recorded fixture below {@code ported/mutation}, every
 * status of the result table, the streamed bounded read, the freshness gate, the DTD refusal and the skipped embedded
 * source text. The parser takes no exit code, so a full report is read whatever the job's exit was.
 *
 * @since 0.1
 */
@DisplayName("PitReportParser")
class PitReportParserTest {

    private static final String XML_HEADER = """
            <?xml version="1.0" encoding="UTF-8"?>
            <mutations>
            """;

    @TempDir
    Path directory;

    @Test
    @DisplayName("reads the fixture report with its format, location style and every status outcome")
    void readsTheFixtureReport() {
        MutationReport report = MutationReportFixtures.reportOf(
                PitReportParser.parse(MutationReportFixtures.path("pit-mutations.xml"), Instant.EPOCH));

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, report.format(), "The report names the PIT XML format"),
                () -> assertEquals("pit-xml", report.format().id(), "The format id is pit-xml"),
                () -> assertEquals("class_and_line", report.format().locatesBy().wireName(),
                        "PIT locates a mutant by class and line"),
                () -> assertEquals(7, report.mutants().size(), "The fixture carries seven mutants"),
                () -> assertEquals(2, report.killedMutants(), "Killed and timed out make the killed figure two"),
                () -> assertEquals(List.of(MutationStatus.KILLED, MutationStatus.SURVIVED,
                                MutationStatus.NO_COVERAGE, MutationStatus.TIMED_OUT, MutationStatus.NON_VIABLE,
                                MutationStatus.NON_VIABLE, MutationStatus.NON_VIABLE),
                        report.mutants().stream().map(MutationReport.Mutant::status).toList(),
                        "Every PIT status maps to its outcome"));
    }

    @Test
    @DisplayName("reads file, line, mutator, class, method and signature of the mutant fields")
    void readsTheMutantFields() {
        MutationReport report = MutationReportFixtures.reportOf(
                PitReportParser.parse(MutationReportFixtures.path("pit-mutations.xml"), Instant.EPOCH));
        MutationReport.Mutant first = report.mutants().getFirst();
        MutationReport.Mutant timedOut = report.mutants().get(3);

        assertAll(
                () -> assertEquals("Calculator.java", first.filePath(), "The sourceFile is the file path"),
                () -> assertEquals(15, first.line(), "The lineNumber is the line"),
                () -> assertNull(first.endLine(), "A PIT mutant has no end line"),
                () -> assertEquals("org.pitest.mutationtest.engine.gregor.mutators.MathMutator", first.mutator(),
                        "The mutator is the mutator element"),
                () -> assertEquals("com.example.Calculator", first.className(), "The class is the mutatedClass"),
                () -> assertEquals("add", first.methodName(), "The method is the mutatedMethod"),
                () -> assertEquals("(II)I", first.signature(), "The signature is the methodDescription"),
                () -> assertNull(first.exclusionReason(), "A killed mutant carries no exclusion reason"),
                () -> assertEquals(MutationStatus.TIMED_OUT, timedOut.status(),
                        "A TIMED_OUT mutant maps to timed out"),
                () -> assertEquals(31, timedOut.line(), "The timed out mutant keeps its line"),
                () -> assertEquals("slow", timedOut.methodName(), "The timed out mutant keeps its method"));
    }

    @Test
    @DisplayName("keeps the survivors of a full report whatever the job exit code was")
    void keepsSurvivorsWhateverTheExitCode() {
        MutationReport report = MutationReportFixtures.reportOf(
                PitReportParser.parse(MutationReportFixtures.path("pit-mutations.xml"), Instant.EPOCH));
        List<MutationReport.Mutant> survivors = report.mutants().stream()
                .filter(mutant -> mutant.status() == MutationStatus.SURVIVED
                        || mutant.status() == MutationStatus.NO_COVERAGE)
                .toList();

        assertAll(
                () -> assertEquals(2, survivors.size(), "The fixture reports two surviving mutants"),
                () -> assertEquals(MutationStatus.SURVIVED, survivors.get(0).status(),
                        "The survived mutant keeps its status"),
                () -> assertEquals(MutationStatus.NO_COVERAGE, survivors.get(1).status(),
                        "The uncovered mutant keeps its status"),
                () -> assertEquals(24, survivors.get(1).line(), "The uncovered survivor keeps its line"));
    }

    @Test
    @DisplayName("parses a report without mutants as an empty parsed report, never a refusal")
    void readsAReportWithoutMutants() {
        MutationReport selfClosing = MutationReportFixtures.reportOf(PitReportParser.parse("<mutations/>"));
        MutationReport empty = MutationReportFixtures.reportOf(
                PitReportParser.parse("<mutations></mutations>"));

        assertAll(
                () -> assertEquals(0, selfClosing.mutants().size(), "The self-closing report has no mutant"),
                () -> assertEquals(0, selfClosing.killedMutants(), "A report without mutants kills none"),
                () -> assertEquals(0, empty.mutants().size(), "The empty report has no mutant"),
                () -> assertEquals(MutationFormat.PIT_XML, empty.format(), "The empty report keeps its format"));
    }

    @Test
    @DisplayName("reads a status child element and the ignored status with its reason")
    void readsStatusChildAndIgnoredStatus() {
        MutationReport childStatus = MutationReportFixtures.reportOf(PitReportParser.parse(XML_HEADER + """
                <mutation>
                  <sourceFile>Child.java</sourceFile>
                  <mutatedClass>com.example.Child</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>5</lineNumber>
                  <mutator>ChildMutator</mutator>
                  <status>KILLED</status>
                </mutation>
                </mutations>
                """));
        MutationReport ignored = MutationReportFixtures.reportOf(PitReportParser.parse(XML_HEADER + """
                <mutation status="IGNORED">
                  <sourceFile>Child.java</sourceFile>
                  <mutatedClass>com.example.Child</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>7</lineNumber>
                  <mutator>ChildMutator</mutator>
                  <statusReason>ignored by the configuration</statusReason>
                </mutation>
                </mutations>
                """));
        MutationReport excluded = MutationReportFixtures.reportOf(PitReportParser.parse(XML_HEADER + """
                <mutation status="EXCLUDED">
                  <sourceFile>Child.java</sourceFile>
                  <mutatedClass>com.example.Child</mutatedClass>
                  <mutatedMethod>run</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>9</lineNumber>
                  <mutator>ChildMutator</mutator>
                </mutation>
                </mutations>
                """));

        assertAll(
                () -> assertEquals(MutationStatus.KILLED, childStatus.mutants().getFirst().status(),
                        "A status child element decides the mutant status"),
                () -> assertEquals(1, childStatus.killedMutants(), "The killed status child counts as killed"),
                () -> assertEquals(MutationStatus.IGNORED, ignored.mutants().getFirst().status(),
                        "An IGNORED mutant maps to ignored"),
                () -> assertEquals("ignored by the configuration", ignored.mutants().getFirst().exclusionReason(),
                        "The statusReason carries the ignored reason"),
                () -> assertEquals(MutationStatus.IGNORED, excluded.mutants().getFirst().status(),
                        "An EXCLUDED mutant maps to ignored"),
                () -> assertNull(excluded.mutants().getFirst().exclusionReason(),
                        "An exclusion without a reason carries none"));
    }

    @Test
    @DisplayName("refuses a DTD and never resolves it")
    void refusesADtd() {
        MutationParseResult.Refused external = refused("<!DOCTYPE mutations SYSTEM \"http://example.invalid/mutations.dtd\">"
                + "<mutations></mutations>");
        MutationParseResult.Refused internal = refused("<!DOCTYPE mutations [<!ENTITY x \"y\">]>"
                + "<mutations><mutation status=\"SURVIVED\"><sourceFile>A.java</sourceFile>"
                + "<lineNumber>1</lineNumber><mutator>M</mutator></mutation></mutations>");

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, external.format(), "The DTD refusal names pit-xml"),
                () -> assertTrue(external.reason().startsWith("pit-xml: "),
                        "The DTD refusal opens with the format id"),
                () -> assertTrue(external.reason().contains("DTD"), "The reason names the refused DTD"),
                () -> assertTrue(internal.reason().contains("DTD"),
                        "An internal DTD subset is refused as well"));
    }

    @Test
    @DisplayName("skips embedded source text and unknown element content, never holding it")
    void skipsEmbeddedSourceText() {
        String sentinel = "EMBEDDED-SOURCE-TEXT-SENTINEL";
        MutationReport report = MutationReportFixtures.reportOf(PitReportParser.parse(XML_HEADER + """
                <source>%s</source>
                <mutation status="SURVIVED">
                  <sourceFile>Hidden.java</sourceFile>
                  <mutatedClass>com.example.Hidden</mutatedClass>
                  <mutatedMethod>read</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>12</lineNumber>
                  <mutator>HiddenMutator</mutator>
                  <lineContent>%s</lineContent>
                  <source>%s</source>
                </mutation>
                </mutations>
                """.formatted(sentinel, sentinel, sentinel)));

        assertAll(
                () -> assertEquals(1, report.mutants().size(), "The report still yields its one mutant"),
                () -> assertEquals("Hidden.java", report.mutants().getFirst().filePath(),
                        "The sourceFile is still the file path"),
                () -> assertEquals(12, report.mutants().getFirst().line(),
                        "The lineNumber is still the line"),
                () -> assertFalse(report.toString().contains(sentinel),
                        "The embedded source text is not held in the report"));
    }

    @Test
    @DisplayName("never leaks nested content into a captured scalar or out of an unknown subtree")
    void skipsNestedAndUnknownContent() {
        String nestedSentinel = "NESTED-SCALAR-SENTINEL";
        String wrapperSentinel = "WRAPPER-SUBTREE-SENTINEL";
        MutationReport report = MutationReportFixtures.reportOf(PitReportParser.parse(XML_HEADER + """
                <mutation status="SURVIVED">
                  <sourceFile>Hidden<note>%s</note>.java</sourceFile>
                  <mutatedClass>com.example.Hidden</mutatedClass>
                  <mutatedMethod>read</mutatedMethod>
                  <methodDescription>()V</methodDescription>
                  <lineNumber>12</lineNumber>
                  <mutator>HiddenMutator</mutator>
                  <description><sourceFile>%s.java</sourceFile></description>
                </mutation>
                </mutations>
                """.formatted(nestedSentinel, wrapperSentinel)));

        assertAll(
                () -> assertEquals(1, report.mutants().size(), "The report still yields its one mutant"),
                () -> assertEquals("Hidden.java", report.mutants().getFirst().filePath(),
                        "Nested text is not captured into the scalar"),
                () -> assertEquals("com.example.Hidden", report.mutants().getFirst().className(),
                        "The real class is still captured"),
                () -> assertEquals(12, report.mutants().getFirst().line(),
                        "The real line is still captured"),
                () -> assertFalse(report.toString().contains(nestedSentinel),
                        "The nested scalar text is not held in the report"),
                () -> assertFalse(report.toString().contains(wrapperSentinel),
                        "The unknown subtree text is not held in the report"));
    }

    @Test
    @DisplayName("refuses a missing report naming the format and its file name only")
    void refusesAMissingReport() {
        Path absent = directory.resolve("absent-mutations.xml");

        MutationParseResult.Refused refused = refused(PitReportParser.parse(absent, Instant.EPOCH));

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, refused.format(), "The refusal names pit-xml"),
                () -> assertTrue(refused.reason().startsWith("pit-xml: "),
                        "The reason opens with the format identifier"),
                () -> assertTrue(refused.reason().contains("absent-mutations.xml"),
                        "The reason names the missing file"),
                () -> assertTrue(refused.reason().contains("no such file"),
                        "The reason names the failure kind"),
                () -> assertFalse(refused.reason().contains(directory.toString()),
                        "The reason never names the directory"));
    }

    @Test
    @DisplayName("refuses a report older than the job start and accepts a fresher one")
    void refusesAnOldReport() throws Exception {
        Path reportFile = write("old-mutations.xml", Files.readString(
                MutationReportFixtures.path("pit-mutations.xml")));
        Instant jobStart = Instant.parse("2026-12-31T12:00:00Z");
        Files.setLastModifiedTime(reportFile, FileTime.from(jobStart.minusSeconds(1)));

        MutationParseResult tooOld = PitReportParser.parse(reportFile, jobStart);
        MutationParseResult freshEnough = PitReportParser.parse(reportFile, jobStart.minusSeconds(2));

        MutationParseResult.Refused refused = refused(tooOld);
        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, refused.format(), "The stale refusal names pit-xml"),
                () -> assertTrue(refused.reason().startsWith("pit-xml: "),
                        "The stale reason opens with the format id"),
                () -> assertTrue(refused.reason().contains("older than the job's start"),
                        "The stale reason states the report is older"),
                () -> assertInstanceOf(MutationParseResult.Parsed.class, freshEnough,
                        "A report newer than the job start is parsed"));
    }

    @Test
    @DisplayName("refuses a cut report naming the format")
    void refusesACutReport() throws Exception {
        String full = Files.readString(MutationReportFixtures.path("pit-mutations.xml"));
        Path cut = write("cut-mutations.xml", full.substring(0, full.length() / 2));

        MutationParseResult.Refused refused = refused(PitReportParser.parse(cut, Instant.EPOCH));

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, refused.format(), "The cut refusal names pit-xml"),
                () -> assertTrue(refused.reason().startsWith("pit-xml: "),
                        "The cut refusal opens with the format id"),
                () -> assertEquals("pit-xml", refused.format().id(), "The refusal carries the format id"));
    }

    @Test
    @DisplayName("reads a report at the stream bound and refuses one byte past it")
    void enforcesTheStreamBound() throws Exception {
        Path reportFile = write("bounded-mutations.xml", Files.readString(
                MutationReportFixtures.path("pit-mutations.xml")));
        long size = Files.size(reportFile);

        MutationParseResult over = PitReportParser.parse(reportFile, size - 1, Instant.EPOCH);
        MutationParseResult at = PitReportParser.parse(reportFile, size, Instant.EPOCH);

        MutationParseResult.Refused refused = refused(over);
        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, refused.format(), "The bound refusal names pit-xml"),
                () -> assertTrue(refused.reason().contains("limit of " + (size - 1) + " bytes"),
                        "The refusal names the byte limit of the stream"),
                () -> assertInstanceOf(MutationParseResult.Parsed.class, at,
                        "A report at its size is parsed"));
    }

    @Test
    @DisplayName("combines every per-module mutations.xml below a report directory in path order")
    void combinesPerModuleReportsBelowDirectory() throws Exception {
        Path reports = directory.resolve("pit-reports");
        Path first = reports.resolve("202601011200/module-a/mutations.xml");
        Path second = reports.resolve("202601011201/module-b/mutations.xml");
        Files.createDirectories(first.getParent());
        Files.createDirectories(second.getParent());
        Files.writeString(first, XML_HEADER + """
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
        Files.writeString(second, XML_HEADER + """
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

        MutationReport report = MutationReportFixtures.reportOf(PitReportParser.parse(reports, Instant.EPOCH));

        assertAll(
                () -> assertEquals(2, report.mutants().size(), "Both module reports contribute their mutants"),
                () -> assertEquals("com.example.A", report.mutants().get(0).className(),
                        "Reports are combined in path order"),
                () -> assertEquals("com.example.B", report.mutants().get(1).className(),
                        "The second module report follows the first"),
                () -> assertEquals(1, report.killedMutants(), "Killed counts from every module are summed"));
    }

    @Test
    @DisplayName("refuses an empty report directory naming the format")
    void refusesEmptyReportDirectory() throws Exception {
        Path empty = Files.createDirectories(directory.resolve("empty-pit-reports"));

        MutationParseResult.Refused refused = refused(PitReportParser.parse(empty, Instant.EPOCH));

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, refused.format(), "The empty directory names pit-xml"),
                () -> assertTrue(refused.reason().contains("no mutations.xml report found"),
                        "The refusal names the missing report file"));
    }

    @Test
    @DisplayName("refuses a report directory when any per-module report is stale, cut or refused")
    void refusesDirectoryWithOneBadReport() throws Exception {
        Path reports = directory.resolve("bad-pit-reports");
        Path good = reports.resolve("a-good/mutations.xml");
        Path stale = reports.resolve("b-stale/mutations.xml");
        Path cut = reports.resolve("c-cut/mutations.xml");
        Files.createDirectories(good.getParent());
        Files.createDirectories(stale.getParent());
        Files.createDirectories(cut.getParent());
        String fixture = Files.readString(MutationReportFixtures.path("pit-mutations.xml"));
        Files.writeString(good, fixture);
        Files.writeString(stale, fixture);
        Files.writeString(cut, fixture.substring(0, fixture.length() / 2));
        Instant jobStart = Instant.parse("2026-12-31T12:00:00Z");
        Files.setLastModifiedTime(good, FileTime.from(jobStart.plusSeconds(5)));
        Files.setLastModifiedTime(stale, FileTime.from(jobStart.minusSeconds(1)));
        Files.setLastModifiedTime(cut, FileTime.from(jobStart.plusSeconds(5)));

        MutationParseResult.Refused staleRefusal = refused(PitReportParser.parse(reports, jobStart));

        Files.setLastModifiedTime(stale, FileTime.from(jobStart.plusSeconds(5)));
        MutationParseResult.Refused cutRefusal = refused(PitReportParser.parse(reports, jobStart));

        assertAll(
                () -> assertTrue(staleRefusal.reason().contains("older than the job's start"),
                        "A stale module report refuses the directory"),
                () -> assertTrue(cutRefusal.reason().contains("pit-xml"),
                        "A cut module report refuses the directory"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedDocuments")
    @DisplayName("refuses an unknown, missing or malformed status and mutant field")
    void refusesMalformedDocuments(String name, String xml, String expectedReason) {
        MutationParseResult.Refused refused = refused(PitReportParser.parse(xml));

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, refused.format(), "The malformed refusal names pit-xml"),
                () -> assertTrue(refused.reason().startsWith("pit-xml: "),
                        "The malformed reason opens with the format id"),
                () -> assertTrue(refused.reason().contains(expectedReason),
                        "The reason names the broken status or field"));
    }

    static Stream<Arguments> malformedDocuments() {
        String fields = """
                <sourceFile>A.java</sourceFile>
                <mutatedClass>a.A</mutatedClass>
                <mutatedMethod>m</mutatedMethod>
                <methodDescription>()V</methodDescription>
                <lineNumber>3</lineNumber>
                <mutator>M</mutator>
                """;
        return Stream.of(
                Arguments.of("Non-mutations root", "<report><mutation status=\"KILLED\">" + fields
                        + "</mutation></report>", "not mutations"),
                Arguments.of("Missing status", XML_HEADER + "<mutation>" + fields
                        + "</mutation></mutations>", "no status"),
                Arguments.of("Blank status", XML_HEADER + "<mutation status=\" \">" + fields
                        + "</mutation></mutations>", "no status"),
                Arguments.of("Unknown status", XML_HEADER + "<mutation status=\"EXPLODED\">" + fields
                        + "</mutation></mutations>", "unknown mutant status"),
                Arguments.of("Unknown status attribute beside a valid child", XML_HEADER
                        + "<mutation status=\"EXPLODED\">" + fields
                        + "<status>KILLED</status></mutation></mutations>", "unknown mutant status"),
                Arguments.of("Unknown status child", XML_HEADER + "<mutation status=\"KILLED\">" + fields
                        + "<status>EXPLODED</status></mutation></mutations>", "unknown mutant status"),
                Arguments.of("Conflicting status attribute and child", XML_HEADER
                        + "<mutation status=\"KILLED\">" + fields
                        + "<status>SURVIVED</status></mutation></mutations>", "conflicting status"),
                Arguments.of("Missing source file", XML_HEADER + "<mutation status=\"KILLED\">"
                        + "<lineNumber>3</lineNumber><mutator>M</mutator></mutation></mutations>",
                        "no sourceFile"),
                Arguments.of("Missing line number", XML_HEADER + "<mutation status=\"KILLED\">"
                        + "<sourceFile>A.java</sourceFile><mutator>M</mutator></mutation></mutations>",
                        "no lineNumber"),
                Arguments.of("Non-numeric line number", XML_HEADER + "<mutation status=\"KILLED\">"
                        + "<sourceFile>A.java</sourceFile><lineNumber>three</lineNumber>"
                        + "<mutator>M</mutator></mutation></mutations>", "is not a whole number"),
                Arguments.of("Line number below one", XML_HEADER + "<mutation status=\"KILLED\">"
                        + "<sourceFile>A.java</sourceFile><lineNumber>0</lineNumber>"
                        + "<mutator>M</mutator></mutation></mutations>", "at least 1"),
                Arguments.of("Missing mutator", XML_HEADER + "<mutation status=\"KILLED\">"
                        + "<sourceFile>A.java</sourceFile><lineNumber>3</lineNumber>"
                        + "</mutation></mutations>", "no mutator"),
                Arguments.of("Nested mutation", XML_HEADER + "<mutation status=\"KILLED\">" + fields
                        + "<mutation status=\"SURVIVED\">" + fields + "</mutation></mutation></mutations>",
                        "nested"),
                Arguments.of("Mutation in unknown wrapper", XML_HEADER + "<wrapper><mutation status=\"KILLED\">"
                        + fields + "</mutation></wrapper></mutations>", "not a direct child"),
                Arguments.of("Mutation in nested mutations element", XML_HEADER + "<mutations><mutation "
                        + "status=\"KILLED\">" + fields + "</mutation></mutations></mutations>",
                        "not a direct child"),
                Arguments.of("Empty document", "", "pit-xml"),
                Arguments.of("Truncated document", XML_HEADER + "<mutation status=\"KILLED\">" + fields,
                        "pit-xml"));
    }

    private static MutationParseResult.Refused refused(String xml) {
        return refused(PitReportParser.parse(xml));
    }

    private static MutationParseResult.Refused refused(MutationParseResult result) {
        return assertInstanceOf(MutationParseResult.Refused.class, result, "The document is refused");
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(directory.resolve(name), content, StandardCharsets.UTF_8);
    }
}
