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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link AsciidocLinkChecker} reports the four defect classes of {@code asciidoc.verify-links} (Domain Extensions §
 * Documentation Domain Verbs): a cross-reference to a missing document, an anchor no target document defines, a
 * link/image/include target outside or missing from the project root, and an attribute the document neither defines nor
 * receives as a built-in. External URLs are never opened; a clean document yields no finding.
 * <p>
 * The fixture documents below {@code src/test/resources/asciidoc/links} are written for the test: their names and the
 * lines they place each defect on are the fixture contract, and the test says so where it uses one literally.
 */
@EnableGeneratorController
@DisplayName("AsciiDoc link checker")
class AsciidocLinkCheckerTest {

    private static final String FIXTURES = "/asciidoc/links";

    private static Path fixtureDirectory() {
        try {
            var url = Objects.requireNonNull(AsciidocLinkCheckerTest.class.getResource(FIXTURES),
                    "fixture directory must be on the test classpath");
            return Path.of(url.toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException("fixture directory is no path", e);
        }
    }

    private static WorkspaceRoots roots(Path directory) {
        return new WorkspaceRoots(directory, Set.of());
    }

    private static List<DocumentFinding> findings(Path directory, String file) {
        var outcome = AsciidocLinkChecker.check(roots(directory), directory.resolve(file));
        var findings = assertInstanceOf(Findings.class, outcome, "The checker ends with findings");
        return findings.findings();
    }

    private static DocumentFinding finding(List<DocumentFinding> findings, int line) {
        return findings.stream().filter(finding -> finding.line() != null && finding.line() == line).findFirst()
                .orElseThrow(() -> new AssertionError("No finding on line " + line + " in " + findings));
    }

    @Nested
    @DisplayName("reports the four defect classes")
    class DefectClasses {

        @Test
        @DisplayName("a cross-reference whose target document does not exist")
        void missingXrefTarget() {
            var finding = finding(findings(fixtureDirectory(), "broken.adoc"), 4);

            assertAll("The missing xref target",
                    () -> assertEquals("broken.adoc", finding.file(), "The finding names the document"),
                    () -> assertEquals(Severity.ERROR, finding.severity(), "A broken target is an error"),
                    () -> assertEquals("asciidoc.xref", finding.rule(), "The rule names the xref class"),
                    () -> assertTrue(finding.message().contains("missing.adoc"),
                            "The message names the missing target"));
        }

        @Test
        @DisplayName("an anchor no target document defines")
        void missingAnchor() {
            var finding = finding(findings(fixtureDirectory(), "broken.adoc"), 5);

            assertAll("The missing anchor",
                    () -> assertEquals("broken.adoc", finding.file(), "The finding names the document"),
                    () -> assertEquals(Severity.ERROR, finding.severity(), "An undefined anchor is an error"),
                    () -> assertEquals("asciidoc.anchor", finding.rule(), "The rule names the anchor class"),
                    () -> assertTrue(finding.message().contains("no-such-anchor"),
                            "The message names the missing anchor"));
        }

        @Test
        @DisplayName("link, image and include targets missing from the project root")
        void missingLinkImageAndIncludeTargets() {
            var findings = findings(fixtureDirectory(), "broken.adoc");

            assertAll("The missing targets",
                    () -> assertEquals("broken.adoc", finding(findings, 6).file(),
                            "The missing link names the document"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 6).severity(),
                            "A missing link target is an error"),
                    () -> assertEquals("asciidoc.target", finding(findings, 6).rule(),
                            "A missing link target is reported"),
                    () -> assertEquals("asciidoc.target", finding(findings, 7).rule(),
                            "A missing include target is reported"),
                    () -> assertEquals("asciidoc.target", finding(findings, 8).rule(),
                            "A missing image target is reported"));
        }

        @Test
        @DisplayName("cross-document angle references to a missing document or anchor")
        void crossDocumentAngleReferences(@TempDir Path root) throws IOException {
            Files.writeString(root.resolve("source.adoc"),
                    "See <<missing.adoc>>.\nSee <<target.adoc#no-anchor>>.\nSee <<target.adoc#_section>>.\n");
            Files.writeString(root.resolve("target.adoc"), "= Target\n\n== Section\n");

            var findings = findings(root, "source.adoc");

            assertAll("The cross-document angle references",
                    () -> assertEquals("asciidoc.xref", finding(findings, 1).rule(),
                            "A missing target document is reported"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 2).rule(),
                            "A missing target anchor is reported"),
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 3),
                            "A defined target anchor yields no finding"));
        }

        @Test
        @DisplayName("resolves expanded attributes, bare local ids and the images directory")
        void attributesLocalIdsAndImagesDirectory(@TempDir Path root) throws IOException {
            Files.createDirectories(root.resolve("images"));
            Files.writeString(root.resolve("images/logo.png"), CoreGenerators.lowerCaseWords(1, 3).next());
            Files.writeString(root.resolve("target.adoc"), "= Target\n\n[[here]]\n== Section\n");
            Files.writeString(root.resolve("source.adoc"), """
                    = Source
                    :dest: target.adoc
                    :imagesdir: images

                    [[here]]
                    [[sec.adoc]]
                    == Local
                    See xref:here[local], <<Local>>, <<sec.adoc,Local>>, xref:{dest}[expanded],
                    image::logo.png[logo], include::{dest}[].
                    """);

            var findings = findings(root, "source.adoc");

            assertTrue(findings.isEmpty(), "The expanded targets and imagesdir resolve cleanly");
        }

        @Test
        @DisplayName("reports invalid target syntax as a finding without throwing")
        void invalidTargetSyntaxIsAFinding(@TempDir Path root) throws IOException {
            Files.writeString(root.resolve("source.adoc"), "See link:bad\u0000name[x].\n");

            var findings = findings(root, "source.adoc");

            assertEquals("asciidoc.target", finding(findings, 1).rule(),
                    "An invalid target syntax is reported as a target finding");
        }

        @Test
        @DisplayName("a missing anchor in an existing target and an escaping target")
        void missingAnchorInExistingTargetAndEscapingTarget(@TempDir Path base) throws IOException {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            Files.writeString(root.resolve("source.adoc"),
                    "See xref:target.adoc#missing[missing].\nSee link:../outside.txt[outside].\n");
            Files.writeString(root.resolve("target.adoc"), "= Target\n\n== Real Section\n");
            Files.writeString(base.resolve("outside.txt"), CoreGenerators.lowerCaseWords(1, 3).next());

            var findings = findings(root, "source.adoc");

            assertAll("The missing anchor and escaping target",
                    () -> assertEquals("asciidoc.anchor", finding(findings, 1).rule(),
                            "A missing anchor in an existing document is reported"),
                    () -> assertEquals("asciidoc.target", finding(findings, 2).rule(),
                            "A target escaping the project root is reported"));
        }

        @Test
        @DisplayName("an attribute reference the document does not define")
        void undefinedAttribute() {
            var finding = finding(findings(fixtureDirectory(), "broken.adoc"), 9);

            assertAll("The undefined attribute",
                    () -> assertEquals("broken.adoc", finding.file(), "The finding names the document"),
                    () -> assertEquals(Severity.WARNING, finding.severity(), "An undefined attribute is a warning"),
                    () -> assertEquals("asciidoc.attribute", finding.rule(), "The rule names the attribute class"),
                    () -> assertTrue(finding.message().contains("undefined_attribute"),
                            "The message names the attribute"));
        }
    }

    @Nested
    @DisplayName("matched controls and external targets")
    class Controls {

        @Test
        @DisplayName("reports no finding for a clean document")
        void cleanDocumentHasNoFinding() {
            var findings = findings(fixtureDirectory(), "clean.adoc");

            assertTrue(findings.isEmpty(), "A clean document gives no finding");
        }

        @Test
        @DisplayName("never fetches an external URL")
        void externalUrlIsNeverOpened() {
            var findings = findings(fixtureDirectory(), "broken.adoc");

            assertAll("The external URLs",
                    () -> assertEquals(6, findings.size(), "Only the six real defects are reported"),
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.message().contains("never-fetched")),
                            "An external URL is never opened or reported"));
        }
    }
}
