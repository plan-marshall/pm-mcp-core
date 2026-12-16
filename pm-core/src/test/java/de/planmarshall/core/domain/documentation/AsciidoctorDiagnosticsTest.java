/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.CapabilityMissing;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.FailedUnparsed;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.HostTool;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.Interpreter;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link AsciidoctorDiagnostics} parses the four diagnostic forms of {@code asciidoc.validate} into findings with rule
 * {@code asciidoctor}, reports a non-zero exit without a parsable line as {@code failed_unparsed} and reports an
 * absent enrolment as {@code capability_missing} while the compiled verbs still run (Domain Extensions § Documentation
 * Domain Verbs).
 * <p>
 * The diagnostic lines are the verb's wire contract, and the display names say so where the test uses one literally.
 */
@EnableGeneratorController
@DisplayName("Asciidoctor diagnostics parser")
class AsciidoctorDiagnosticsTest {

    // Fixture host-tool coordinates; the tool names are the enrolment wire names and the paths are fixture values.
    private static final String RUBY_PATH = "/opt/fixture/bin/ruby";
    private static final String ASCIIDOCTOR_PATH = "/opt/fixture/bin/asciidoctor";
    private static final String DIGEST = "c".repeat(64);

    private static ProjectEnrolment enrolled() {
        return CoreGenerators.projectEnrolments().next().toBuilder()
                .hostTools(List.of(new HostTool(HostToolName.RUBY, RUBY_PATH, DIGEST, null, null),
                        new HostTool(HostToolName.ASCIIDOCTOR, ASCIIDOCTOR_PATH, DIGEST, Interpreter.RUBY, null)))
                .build();
    }

    private static DocumentFinding singleFinding(String stderr, int exitCode) {
        var outcome = AsciidoctorDiagnostics.parse(stderr, exitCode, "doc/guide.adoc");
        var findings = assertInstanceOf(Findings.class, outcome, "The stderr yields findings");
        return findings.findings().getFirst();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("diagnosticForms")
    @DisplayName("parses each diagnostic form into its finding")
    void parsesDiagnosticForm(String stderr, @Nullable Integer expectedLine, Severity expectedSeverity,
            String expectedMessage) {
        var finding = singleFinding(stderr, 0);

        assertAll("The diagnostic finding",
                () -> assertEquals("doc/guide.adoc", finding.file(), "The finding names the file"),
                () -> assertEquals(expectedLine, finding.line(), "The finding carries the expected line"),
                () -> assertEquals(expectedSeverity, finding.severity(), "The severity matches the form"),
                () -> assertEquals("asciidoctor", finding.rule(), "The rule is asciidoctor"),
                () -> assertEquals(expectedMessage, finding.message(), "The message is preserved"));
    }

    private static Stream<Arguments> diagnosticForms() {
        return Stream.of(
                Arguments.of("asciidoctor: WARNING: doc/guide.adoc: line 7: unterminated block\n", 7,
                        Severity.WARNING, "unterminated block"),
                Arguments.of("asciidoctor: ERROR: doc/guide.adoc: line 12: include file not found\n", 12,
                        Severity.ERROR, "include file not found"),
                Arguments.of("asciidoctor: WARNING: doc/guide.adoc: dropping line\n", null,
                        Severity.WARNING, "dropping line"),
                Arguments.of("asciidoctor: ERROR: doc/guide.adoc: missing attribute entry\n", null,
                        Severity.ERROR, "missing attribute entry"));
    }

    @Nested
    @DisplayName("diagnostic forms")
    class DiagnosticForms {

        @Test
        @DisplayName("keeps an unlocated warning's complete message with the validated file as fallback")
        void unlocatedWarningUsesFallbackFile() {
            var outcome = AsciidoctorDiagnostics.validate(enrolled(), "guide.adoc",
                    "asciidoctor: WARNING: skipping reference to missing attribute: missing\n", 0);

            var finding = assertInstanceOf(Findings.class, outcome, "The unlocated warning is parsed")
                    .findings().getFirst();
            assertAll("The unlocated warning",
                    () -> assertEquals("guide.adoc", finding.file(), "The fallback file is used"),
                    () -> assertNull(finding.line(), "The unlocated warning carries no line"),
                    () -> assertEquals("skipping reference to missing attribute: missing", finding.message(),
                            "The complete message is preserved"));
        }

        @Test
        @DisplayName("recognizes the location marker only in the location field")
        void locationMarkerInMessageIsNoLine() {
            var finding = singleFinding("asciidoctor: WARNING: doc/guide.adoc: message: line x\n", 0);

            assertAll("The message containing a location marker",
                    () -> assertEquals("doc/guide.adoc", finding.file(), "The file is the location prefix"),
                    () -> assertNull(finding.line(), "The marker in the message is no line number"),
                    () -> assertEquals("message: line x", finding.message(), "The complete message is preserved"),
                    () -> assertEquals("asciidoctor", finding.rule(), "The rule is asciidoctor"));
        }

        @Test
        @DisplayName("keeps an unparsable body as an asciidoc.unparsed finding beside a parsed line")
        void unparsableLineIsKeptBesideParsedOne() {
            var outcome = AsciidoctorDiagnostics.parse("""
                    asciidoctor: WARNING: doc/guide.adoc: line 7: unterminated block
                    asciidoctor: WARNING: unterminated block
                    """, 0, "doc/guide.adoc");

            var findings = assertInstanceOf(Findings.class, outcome, "Both lines yield findings")
                    .findings();
            assertAll("The unparsable diagnostic line",
                    () -> assertEquals(2, findings.size(), "The parsed and unparsable lines both survive"),
                    () -> assertEquals("asciidoctor", findings.get(0).rule(), "The parsed line keeps its rule"),
                    () -> assertEquals("asciidoc.unparsed", findings.get(1).rule(),
                            "The unparsable line carries the unparsed rule"),
                    () -> assertEquals(Severity.WARNING, findings.get(1).severity(),
                            "The unparsed finding keeps its severity"),
                    () -> assertEquals("doc/guide.adoc", findings.get(1).file(),
                            "The unparsed finding names the file parameter"),
                    () -> assertEquals("unterminated block", findings.get(1).message(),
                            "The unparsable body is the finding message"));
        }

        @Test
        @DisplayName("accepts the tool-reported basename as the source prefix")
        void basenamePrefixIsAccepted() {
            var outcome = AsciidoctorDiagnostics.parse(
                    "asciidoctor: WARNING: guide.adoc: line 7: unterminated block\n", 0, "doc/guide.adoc");

            var finding = assertInstanceOf(Findings.class, outcome, "The diagnostic yields a finding")
                    .findings().getFirst();
            assertAll("The basename source prefix",
                    () -> assertEquals("doc/guide.adoc", finding.file(),
                            "The supplied path stays the finding file"),
                    () -> assertEquals(7, finding.line(), "The located line is kept"),
                    () -> assertEquals("unterminated block", finding.message(), "The message is preserved"));
        }

        @Test
        @DisplayName("keeps location-like text inside an unlocated message with no line")
        void locationLikeMessageTextIsNoLine() {
            var finding = singleFinding("asciidoctor: WARNING: doc/guide.adoc: message: line 9: tail\n", 0);

            assertAll("The unlocated location-like message",
                    () -> assertNull(finding.line(), "The message marker is no line number"),
                    () -> assertEquals("message: line 9: tail", finding.message(),
                            "The complete message is preserved"));
        }

        @Test
        @DisplayName("takes the first location marker when the message contains another marker")
        void firstLocationMarkerWinsOverMessageMarker() {
            var outcome = AsciidoctorDiagnostics.parse(
                    "asciidoctor: WARNING: doc/guide.adoc: line 7: message: line 9: tail\n", 0, "doc/guide.adoc");

            var finding = assertInstanceOf(Findings.class, outcome, "The diagnostic yields a finding")
                    .findings().getFirst();
            assertAll("The repeated location marker",
                    () -> assertEquals(7, finding.line(), "The first location marker supplies the line"),
                    () -> assertEquals("message: line 9: tail", finding.message(),
                            "The complete message is preserved"));
        }

        @Test
        @DisplayName("attributes a colon-bearing message to the file parameter, not to its first segment")
        void colonBearingMessageUsesFileParameter() {
            var outcome = AsciidoctorDiagnostics.parse("asciidoctor: ERROR: failed: details\n", 0, "guide.adoc");

            var finding = assertInstanceOf(Findings.class, outcome, "The diagnostic yields a finding")
                    .findings().getFirst();
            assertAll("The colon-bearing message",
                    () -> assertEquals("guide.adoc", finding.file(), "The file parameter is the finding file"),
                    () -> assertNull(finding.line(), "The unlocated finding carries no line"),
                    () -> assertEquals("failed: details", finding.message(), "The whole body stays the message"),
                    () -> assertEquals("asciidoctor", finding.rule(), "The rule is asciidoctor"));
        }

        @Test
        @DisplayName("bounds and sanitises a long diagnostic message")
        void longDiagnosticMessageIsBoundedAndSanitised() {
            var outcome = AsciidoctorDiagnostics.parse("asciidoctor: WARNING: doc/guide.adoc: line 3: "
                    + "a".repeat(1_000) + "\u0001\u202Etail\n", 0, "doc/guide.adoc");

            var finding = assertInstanceOf(Findings.class, outcome, "The diagnostic yields a finding")
                    .findings().getFirst();
            assertAll("The bounded and sanitised message",
                    () -> assertTrue(finding.message().length() <= 200, "The message stays within the bound"),
                    () -> assertEquals(1L, finding.message().lines().count(), "The message stays one line"),
                    () -> assertTrue(finding.message().chars().noneMatch(character -> character < 0x20
                                    || character == 0x202E),
                            "Control and bidirectional characters are removed"));
        }
    }

    @Nested
    @DisplayName("failed_unparsed, matched control and absent enrolment")
    class Outcomes {

        @Test
        @DisplayName("reports a non-zero exit without a parsable line as failed_unparsed")
        void nonZeroExitWithoutParsableLine() {
            var outcome = AsciidoctorDiagnostics.parse("something went wrong\n", 1, "guide.adoc");

            assertInstanceOf(FailedUnparsed.class, outcome, "An unparsable failure is never a pass");
        }

        @Test
        @DisplayName("reports an abnormal exit code with a parsed line as failed_unparsed")
        void abnormalExitCodeWithParsedLineIsFailedUnparsed() {
            var outcome = AsciidoctorDiagnostics.parse(
                    "asciidoctor: WARNING: doc/guide.adoc: line 7: unterminated block\n", 137, "doc/guide.adoc");

            var failed = assertInstanceOf(FailedUnparsed.class, outcome,
                    "A killed or timed-out run is never findings");
            assertTrue(failed.detail().contains("137"), "The detail names the abnormal exit code");
        }

        @Test
        @DisplayName("reports parsed findings with exit code 1 as findings")
        void exitOneWithParsedFindingsIsFindings() {
            var outcome = AsciidoctorDiagnostics.parse(
                    "asciidoctor: WARNING: doc/guide.adoc: line 7: unterminated block\n", 1, "doc/guide.adoc");

            var findings = assertInstanceOf(Findings.class, outcome,
                    "Exit code 1 with a parsable finding stays findings");
            assertAll("The exit-one findings",
                    () -> assertEquals(1, findings.findings().size(), "The parsed finding is kept"),
                    () -> assertEquals("asciidoctor", findings.findings().getFirst().rule(),
                            "The finding keeps its rule"));
        }

        @Test
        @DisplayName("reports a clean document with empty stderr and exit 0 as no findings")
        void cleanDocumentHasNoFinding() {
            var outcome = AsciidoctorDiagnostics.validate(enrolled(), "guide.adoc", "", 0);

            var findings = assertInstanceOf(Findings.class, outcome, "A clean tool run yields findings");
            assertTrue(findings.findings().isEmpty(), "A clean document ends without findings");
        }

        @Test
        @DisplayName("reports capability_missing while verify-links and format still report on the same file")
        void missingEnrolmentLeavesCompiledVerbsReporting(@TempDir Path projectRoot) throws Exception {
            var document = projectRoot.resolve("same-file.adoc");
            Files.writeString(document, "= Same File\n\nSee xref:missing.adoc[lost].  \n");
            var withoutTools = CoreGenerators.projectEnrolments().next().toBuilder().hostTools(List.of()).build();

            var validate = AsciidoctorDiagnostics.validate(withoutTools, document.getFileName().toString(), "", 0);
            var linkOutcome = AsciidocLinkChecker.check(new WorkspaceRoots(projectRoot, Set.of()), document);
            var formatOutcome = AsciidocFormatter.check(Files.readString(document), "same-file.adoc");
            var linkFindings = assertInstanceOf(Findings.class, linkOutcome, "The link checker yields findings");
            var formatFindings = assertInstanceOf(Findings.class, formatOutcome, "The formatter yields findings");

            assertAll("The compiled verbs without the enrolment",
                    () -> assertInstanceOf(CapabilityMissing.class, validate,
                            "The validate verb ends capability_missing"),
                    () -> assertTrue(((CapabilityMissing) validate).detail().contains("pm-operator project add"),
                            "The detail names the enrolment command"),
                    () -> assertFalse(linkFindings.findings().isEmpty(),
                            "The link checker still reports on the file"),
                    () -> assertFalse(formatFindings.findings().isEmpty(),
                            "The formatter still reports on the file"));
        }
    }
}
