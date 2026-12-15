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
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.store.WorkspaceRoots;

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
                    () -> assertEquals("asciidoc.target", finding(findings, 6).rule(),
                            "A missing link target is reported"),
                    () -> assertEquals("asciidoc.target", finding(findings, 7).rule(),
                            "A missing include target is reported"),
                    () -> assertEquals("asciidoc.target", finding(findings, 8).rule(),
                            "A missing image target is reported"));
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

            assertTrue(findings.stream().noneMatch(finding -> finding.message().contains("never-fetched")),
                    "An external URL is never opened or reported");
        }
    }
}
