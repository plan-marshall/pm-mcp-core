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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.lang.reflect.RecordComponent;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.domain.BoundedDocumentRead;
import de.planmarshall.core.domain.DiagnosticText;
import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.store.ConfinementOutcome.Reason;
import de.planmarshall.core.store.ConfinementOutcome.Rejected;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link AsciidocLinkChecker} reports the four defect classes of {@code asciidoc.verify-links} (Domain Extensions §
 * Documentation Domain Verbs): a cross-reference to a missing document, an anchor no target document defines, a
 * link/image/include target outside or missing from the project root, and an attribute the document neither defines nor
 * receives as a built-in. External URLs are never opened; a clean document yields no finding.
 * <p>
 * The fixture documents below {@code src/test/resources/asciidoc/links} are written for the test: their names and the
 * lines they place each defect on are the fixture contract, and the test says so where it uses one literally. The
 * absence of any connection-opening type in the checker is proved by the outbound-call guard {@code OutboundCallsArchTest}
 * of {@code pm-runtime}, whose rule A imports {@code de.planmarshall.core}; no test here scans the checker's source
 * text for network names.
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

    private static List<DocumentFinding> findings(Path directory, String file,
            AsciidocLinkChecker.TargetAccess access) {
        var outcome = AsciidocLinkChecker.check(roots(directory), directory.resolve(file), access);
        var findings = assertInstanceOf(Findings.class, outcome, "The checker ends with findings");
        return findings.findings();
    }

    private static AsciidocLinkChecker.TargetAccess deniedTargetAt(Path refusedAt, boolean insideRoots) {
        var ancestor = refusedAt.getParent() == null ? refusedAt : refusedAt.getParent();
        return (roots, rawPath) -> new PathConfinement.Detailed(new Rejected(Reason.PROBE_DENIED),
                refusedAt, null, new PathConfinement.Classification(ancestor, insideRoots));
    }

    static Stream<Arguments> recordedSectionIds() throws Exception {
        var url = Objects.requireNonNull(AsciidocLinkCheckerTest.class.getResource("/asciidoc/section-ids.tsv"),
                "the recorded Asciidoctor section ids must be on the test classpath");
        return Files.readAllLines(Path.of(url.toURI()), UTF_8).stream()
                .filter(line -> !line.startsWith("#"))
                .filter(line -> !line.isBlank())
                .map(line -> line.split("\t", -1))
                .map(parts -> Arguments.of(parts[0], parts[1]));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("recordedSectionIds")
    @DisplayName("derives the recorded Asciidoctor section id for each fixture title")
    void sectionIdAgreesWithRecordedAsciidoctorOutput(String title, String expected) {
        var anchors = AsciidocLinkChecker.extractAnchors("= Doc\n\n== " + title + "\n");

        assertAll("The recorded Asciidoctor section id",
                () -> assertEquals(expected, AsciidocLinkChecker.sectionId(title),
                        "The section id matches the recorded Asciidoctor output"),
                () -> {
                    if (expected.isEmpty()) {
                        assertFalse(anchors.contains("_"), "An empty title records no placeholder underscore anchor");
                    } else {
                        assertTrue(anchors.contains(expected),
                                "The heading records the recorded Asciidoctor section id");
                    }
                });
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
        void crossDocumentAngleReferences(@TempDir Path root) throws Exception {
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
        void attributesLocalIdsAndImagesDirectory(@TempDir Path root) throws Exception {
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
        void invalidTargetSyntaxIsAFinding(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), "See link:bad\u0000name[x].\n");

            var findings = findings(root, "source.adoc");

            assertEquals("asciidoc.target", finding(findings, 1).rule(),
                    "An invalid target syntax is reported as a target finding");
        }

        @Test
        @DisplayName("a missing anchor in an existing target and an escaping target")
        void missingAnchorInExistingTargetAndEscapingTarget(@TempDir Path base) throws Exception {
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
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 2).rule(),
                            "An escaping target uses the outside-roots rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 2).severity(),
                            "A target outside the roots is a warning"));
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
        @DisplayName("derives the Asciidoctor section id with dots and hyphens translated")
        void sectionIdsFollowAsciidoctor(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"),
                    "= Target\n\n== Pre-1.0 Notes\n\n== Three-Layer Analysis\n\n== Intro.\n");
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#_pre_1_0_notes[pre]
                    xref:target.adoc#_three_layer_analysis[three]
                    xref:target.adoc#_three-layer_analysis[old]
                    xref:target.adoc#_intro[dot]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The Asciidoctor section ids",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 1),
                            "The Asciidoctor id of Pre-1.0 Notes resolves"),
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 2),
                            "The Asciidoctor id of Three-Layer Analysis resolves"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 3).rule(),
                            "The old hyphen-kept id is no longer accepted"),
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 4),
                            "The trailing separator of Intro. is removed"));
        }

        @Test
        @DisplayName("reserves explicit IDs in document order and skips them for heading generation")
        void explicitIdsReserveGeneratedIdSpace(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"), """
                    = Target

                    [[custom]]
                    == Intro

                    == Intro

                    [#_intro_2]
                    == Setup

                    == Intro

                    == Intro
                    """);
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#custom[custom]
                    xref:target.adoc#_intro[first]
                    xref:target.adoc#_intro_2[second]
                    xref:target.adoc#_intro_3[third]
                    xref:target.adoc#_intro_4[fourth]
                    xref:target.adoc#_setup[setup]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The explicit and generated ids",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() >= 1 && finding.line() <= 5),
                            "The reserved and generated ids all resolve"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 6).rule(),
                            "The explicitly identified heading gets no generated setup id"));
        }

        @Test
        @DisplayName("keeps a pending explicit ID across block metadata lines")
        void pendingExplicitIdSurvivesBlockMetadata(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"), """
                    = Target

                    [[custom]]
                    // metadata comment
                    [role=foo]
                    == Intro

                    == Intro
                    """);
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#custom[custom]
                    xref:target.adoc#_intro[first]
                    xref:target.adoc#_intro_2[wrong]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The pending explicit ID",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() <= 2),
                            "The explicit id and the single generated id resolve"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 3).rule(),
                            "The second generated suffix is not allocated"));
        }

        @Test
        @DisplayName("keeps a pending explicit ID across a block title with punctuation")
        void pendingExplicitIdSurvivesPunctuatedBlockTitle(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"), """
                    = Target

                    [[custom]]
                    .-foo
                    == Intro

                    == Intro
                    """);
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#_intro[first]
                    xref:target.adoc#_intro_2[wrong]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The punctuation block title",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 1),
                            "The single generated id resolves"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 2).rule(),
                            "The explicit id suppresses the first generated id"));
        }

        @Test
        @DisplayName("yields no finding and never accesses a target for external URLs")
        void externalUrlsYieldNoFinding(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), """
                    See link:http://127.0.0.1:9/never-fetched[external].
                    image::http://127.0.0.1:9/never-fetched.png[external image]
                    See xref:https://127.0.0.1:9/never-fetched[external xref].
                    See link:mailto:someone@example.org[mail].
                    """, UTF_8);

            var findings = findings(root, "source.adoc", (roots, rawPath) -> {
                throw new AssertionError("external target accessed: " + rawPath);
            });

            assertTrue(findings.isEmpty(), "External URLs yield no finding and are never accessed");
        }

        @Test
        @DisplayName("detects a target access through the seam with a matched control")
        void targetAccessSeamDetectsAccess(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), "See link:missing.txt[missing].\n", UTF_8);
            var accessed = new AtomicBoolean();

            var findings = findings(root, "source.adoc", (roots, rawPath) -> {
                accessed.set(true);
                return PathConfinement.confineDetailed(roots, rawPath);
            });

            assertAll("The matched access control",
                    () -> assertTrue(accessed.get(), "The seam records the non-external target access"),
                    () -> assertEquals(1, findings.size(), "The missing target is reported"),
                    () -> assertEquals("asciidoc.target", findings.getFirst().rule(),
                            "The finding keeps the target rule"));
        }

        @Test
        @DisplayName("reports the named findings of the broken fixture and no external-URL finding")
        void brokenFixtureReportsTheNamedFindings() {
            var findings = findings(fixtureDirectory(), "broken.adoc");

            assertAll("The named findings of the broken fixture",
                    () -> assertEquals(6, findings.size(), "The broken fixture yields exactly six findings"),
                    () -> assertEquals("asciidoc.xref", finding(findings, 4).rule(),
                            "The missing xref is the named xref finding"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 5).rule(),
                            "The missing anchor is the named anchor finding"),
                    () -> assertEquals("asciidoc.target", finding(findings, 6).rule(),
                            "The missing link is the named target finding"),
                    () -> assertEquals("asciidoc.target", finding(findings, 7).rule(),
                            "The missing include is the named target finding"),
                    () -> assertEquals("asciidoc.target", finding(findings, 8).rule(),
                            "The missing image is the named target finding"),
                    () -> assertEquals("asciidoc.attribute", finding(findings, 9).rule(),
                            "The undefined attribute is the named attribute finding"),
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() >= 10),
                            "The external-URL lines yield no finding"));
        }
    }

    @Nested
    @DisplayName("conformance of the internal records")
    class Conformance {

        @Test
        @DisplayName("keeps every nested record's declared nullable members and no Optional component")
        void internalRecordsCarryNullableMembers() {
            var records = Arrays.stream(AsciidocLinkChecker.class.getDeclaredClasses())
                    .filter(Class::isRecord)
                    .sorted(Comparator.comparing(Class::getSimpleName))
                    .toList();
            var components = records.stream()
                    .flatMap(type -> Arrays.stream(type.getRecordComponents()))
                    .toList();
            var nullableComponents = components.stream()
                    .filter(Conformance::isNullable)
                    .toList();
            // Exact set of nullable components across all nested records; removing @Nullable from any one
            // (including Resolution.failure, which the former componentNamed pin missed) fails this test.
            var expectedNullable = Set.of(
                    "AnchorLookup.failure", // absent when the anchor target was read cleanly
                    "MacroScan.macro", // absent when scanning found no inline macro at this colon
                    "MacroStep.target", // absent when the candidate prefix is no valid macro target
                    "Resolution.failure", // absent unless canonicalization failed with an I/O reason
                    "Resolution.path", // absent when confinement rejected the target
                    "Resolution.reason"); // absent when confinement succeeded
            var actualNullable = nullableComponents.stream()
                    .map(component -> component.getDeclaringRecord().getSimpleName() + "." + component.getName())
                    .collect(Collectors.toSet());

            assertAll("The internal record components",
                    () -> assertFalse(records.isEmpty(), "The checker declares nested record types"),
                    () -> assertFalse(components.isEmpty(), "The checker declares record components"),
                    () -> assertTrue(components.stream().noneMatch(component -> component.getType() == Optional.class),
                            "No record component is an Optional"),
                    () -> assertEquals(expectedNullable, actualNullable,
                            "Every nested record nullable member matches the contract"),
                    () -> assertTrue(nullableComponents.stream().noneMatch(
                                    component -> component.getType().isPrimitive()),
                            "Every nullable member is a reference type"),
                    () -> assertTrue(nullableComponents.stream().allMatch(Conformance::accessorIsNullable),
                            "Every nullable member marks its accessor"),
                    () -> assertEquals(Path.class, component(components, "Resolution", "path").getType(),
                            "The resolution path is a Path, not an Optional"),
                    () -> assertEquals(String.class, component(components, "AnchorLookup", "failure").getType(),
                            "The anchor lookup failure is a String"));
        }

        private static RecordComponent component(List<RecordComponent> components, String recordName, String name) {
            return components.stream()
                    .filter(component -> recordName.equals(component.getDeclaringRecord().getSimpleName())
                            && name.equals(component.getName()))
                    .findFirst()
                    .orElseThrow();
        }

        private static boolean isNullable(RecordComponent component) {
            return component.getAnnotatedType().isAnnotationPresent(Nullable.class)
                    || component.isAnnotationPresent(Nullable.class);
        }

        private static boolean accessorIsNullable(RecordComponent component) {
            try {
                var accessor = component.getDeclaringRecord().getDeclaredMethod(component.getName());
                return accessor.getAnnotatedReturnType().isAnnotationPresent(Nullable.class)
                        || accessor.isAnnotationPresent(Nullable.class);
            } catch (NoSuchMethodException _) {
                return false;
            }
        }
    }

    @Nested
    @DisplayName("hardening of the link checker")
    class Hardening {

        @Test
        @DisplayName("refuses an oversized document with one unreadable finding naming the limit")
        void oversizedDocumentIsUnreadable(@TempDir Path root) throws Exception {
            var document = root.resolve("huge.adoc");
            Files.write(document, new byte[BoundedDocumentRead.MAX_BYTES + 1]);

            var findings = findings(root, "huge.adoc");

            assertAll("The oversized document",
                    () -> assertEquals(1, findings.size(), "One unreadable finding is reported"),
                    () -> assertEquals("asciidoc.unreadable", findings.getFirst().rule(),
                            "The rule names the unreadable class"),
                    () -> assertTrue(findings.getFirst().message().contains(
                                    String.valueOf(BoundedDocumentRead.MAX_BYTES)),
                            "The message names the read limit"),
                    () -> assertEquals("huge.adoc", findings.getFirst().file(),
                            "The finding names the document"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("refuses a symlinked checked document outside the roots")
        void symlinkedDocumentOutsideRootsIsRefused(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            var outside = base.resolve("outside.adoc");
            Files.writeString(outside, "= Outside\n", UTF_8);
            Files.createSymbolicLink(root.resolve("linked.adoc"), outside);

            var findings = findings(root, "linked.adoc");

            assertAll("The symlinked document",
                    () -> assertEquals(1, findings.size(), "One unreadable finding is reported"),
                    () -> assertEquals("asciidoc.unreadable", findings.getFirst().rule(),
                            "A confined document outside the roots is unreadable"),
                    () -> assertFalse(findings.getFirst().message().contains(base.toString()),
                            "The message carries no absolute path"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("reports a symlink inside the root that points outside as outside the roots")
        void symlinkTargetInsideRootPointingOutside(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            var outside = base.resolve("outside.txt");
            Files.writeString(outside, CoreGenerators.lowerCaseWords(1, 3).next(), UTF_8);
            Files.createSymbolicLink(root.resolve("escape.txt"), outside);
            Files.writeString(root.resolve("source.adoc"), "See link:escape.txt[escape].\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The escaping symlink target",
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 1).rule(),
                            "The symlink outside the roots uses the outside-roots rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 1).severity(),
                            "The outside-roots target is a warning"));
        }

        @Test
        @DisplayName("bounds and sanitises every finding message without an absolute path")
        void findingMessagesAreBoundedAndSanitized(@TempDir Path root) throws Exception {
            var huge = "a".repeat(10_000);
            var control = "bad\u0001\u202Ename";
            Files.writeString(root.resolve("source.adoc"),
                    "See link:" + huge + "[huge].\nSee link:" + control + "[control].\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The finding messages",
                    () -> assertFalse(findings.isEmpty(), "Both bad targets yield findings"),
                    () -> assertTrue(findings.stream().allMatch(finding -> finding.message().length()
                                    <= DiagnosticText.MAX_LENGTH),
                            "Every finding message is bounded"),
                    () -> assertTrue(findings.stream().allMatch(finding -> finding.message().lines().count() == 1),
                            "Every finding message is one line"),
                    () -> assertTrue(findings.stream().allMatch(finding -> finding.message().chars().noneMatch(
                                    character -> character < 0x20 || character == 0x202E)),
                            "Control and bidirectional characters are removed"),
                    () -> assertFalse(findings.get(1).message().contains(root.toString()),
                            "No finding message carries the absolute path"));
        }

        @Test
        @DisplayName("treats a data image as external and adds the intrinsic attributes")
        void dataImageAndIntrinsicAttributes(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), """
                    image::data:image/png;base64,AAAA[inline]
                    The {blank} {deg} {pp} {cxx} attributes are intrinsic.
                    """);

            var findings = findings(root, "source.adoc");

            assertTrue(findings.isEmpty(), "Data images and the intrinsic attributes yield no finding");
        }

        @Test
        @DisplayName("reports a removed non-intrinsic attribute reference as undefined")
        void removedAttributeIsUndefined(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), "The {copy} attribute is not intrinsic.\n");

            var findings = findings(root, "source.adoc");

            assertEquals("asciidoc.attribute", finding(findings, 1).rule(),
                    "A removed non-intrinsic attribute is undefined");
        }

        @Test
        @DisplayName("checks a macro after an indented delimiter because a literal paragraph flips nothing")
        void indentedDelimiterIsNoBlock(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), """
                    = Source

                    A literal paragraph follows:
                      ----
                    See xref:missing.adoc[missing].
                    """);

            var findings = findings(root, "source.adoc");

            assertEquals("asciidoc.xref", finding(findings, 5).rule(),
                    "The macro after the indented delimiters is still checked");
        }

        @Test
        @DisplayName("bounds macro backtracking and rejects mid-word and space targets")
        void macroPatternsFinishAndRespectBoundaries(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("boundary.adoc"), """
                    see image: foo[x]
                    wordxref:a[b]
                    an escaped \\xref:a[b]
                    """);
            var boundaryFindings = findings(root, "boundary.adoc");
            assertTrue(boundaryFindings.isEmpty(), "No boundary-shaped text is a macro");

            var sentinel = "\nSee xref:missing-sentinel.adoc[s].\n";
            Files.writeString(root.resolve("brackets.adoc"), "xref:a[".repeat(100_000) + sentinel, UTF_8);
            Files.writeString(root.resolve("angle.adoc"), "<<".repeat(100_000) + sentinel, UTF_8);
            Files.writeString(root.resolve("plain.adoc"), "xref:".repeat(100_000) + sentinel, UTF_8);
            Files.writeString(root.resolve("malformed.adoc"), "]" + "xref:a[".repeat(20_000) + sentinel, UTF_8);
            for (var name : List.of("brackets.adoc", "angle.adoc", "plain.adoc", "malformed.adoc")) {
                assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                    var outcome = AsciidocLinkChecker.check(roots(root), root.resolve(name));
                    var scanned = assertInstanceOf(Findings.class, outcome,
                            "Each long line finishes within the bound").findings();
                    assertFalse(scanned.isEmpty(), "The missing-target sentinel is reported");
                    assertEquals("asciidoc.xref", scanned.getFirst().rule(),
                            "The sentinel keeps the xref rule");
                    assertTrue(scanned.getFirst().message().contains("missing-sentinel.adoc"),
                            "The sentinel finding names its target");
                }, "The macro scanning finishes within the stated bound");
            }
        }

        @Test
        @DisplayName("reduces a long repeated inline-macro prefix within the bound")
        void inlineMacroScanIsLinear() {
            var title = "link:".repeat(100_000);
            var id = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> AsciidocLinkChecker.sectionId(title),
                    "The repeated inline-macro prefix finishes within the bound");

            assertTrue(id.startsWith("_link"), "The literal prefix is filtered into the section id");
        }

        @Test
        @DisplayName("scans a one-mebibyte anchor-macro line linearly and keeps its sentinel anchor")
        void anchorMacroScanIsLinear() {
            var sentinel = " anchor:sentinel[]";
            var runLength = BoundedDocumentRead.MAX_BYTES - sentinel.length();
            var line = "anchor:".repeat(runLength / 7) + sentinel;

            var anchors = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> AsciidocLinkChecker.extractAnchors(line),
                    "The one-mebibyte anchor scan finishes in time");

            assertTrue(anchors.contains("sentinel"), "The sentinel anchor is produced after the long run");
        }

        @Test
        @DisplayName("scans a one-mebibyte angle-bracket heading linearly and keeps its sentinel anchor")
        void headingAngleBracketScanIsLinear() {
            var prefix = "== ";
            var suffix = " Sentinel";
            var runLength = BoundedDocumentRead.MAX_BYTES - prefix.length() - suffix.length();
            var line = prefix + "<".repeat(runLength) + suffix;
            var text = "= Doc\n\n" + line + "\n";

            var anchors = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> AsciidocLinkChecker.extractAnchors(text),
                    "The one-mebibyte heading scan finishes in time");

            assertTrue(anchors.contains("_sentinel"), "The sentinel heading anchor is produced after the run");
        }

        @Test
        @DisplayName("records an explicit anchor macro and ignores an empty or whitespace target")
        void anchorMacrosRecordTheirId() {
            var anchors = AsciidocLinkChecker.extractAnchors("anchor:macro-id[] anchor: [x] anchor:[]\n");

            assertEquals(Set.of("macro-id"), anchors, "Only the well-formed anchor macro is recorded");
        }

        @Test
        @DisplayName("does not open a fence on a line of four backticks")
        void fourBackticksDoNotOpenFence(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), "````\nSee xref:missing.adoc[x].\n````\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The four-backtick lines",
                    () -> assertEquals(1, findings.size(), "The xref between four-backtick lines is checked"),
                    () -> assertEquals(2, findings.getFirst().line(), "The xref on line 2 is reported"),
                    () -> assertEquals("asciidoc.xref", findings.getFirst().rule(), "The xref keeps its rule"));
        }

        @Test
        @DisplayName("skips attributes, macros and includes inside a three-backtick listing fence")
        void backtickFenceIsListingBlockSkipped(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), """
                    = Source

                    ```
                    {undefined_attribute}
                    xref:missing.adoc[x]
                    link:missing.txt[l]
                    image::missing.png[i]
                    include::missing.adoc[]
                    ```

                    See xref:missing-after.adoc[after].
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The backtick fence",
                    () -> assertEquals(1, findings.size(), "Only the macro after the fence is checked"),
                    () -> assertEquals(11, findings.getFirst().line(),
                            "The finding sits on the line after the closing fence"),
                    () -> assertEquals("asciidoc.xref", findings.getFirst().rule(), "The outside xref keeps its rule"));
        }

        @Test
        @DisplayName("reports an oversized anchor target as oversized in the link checker")
        void oversizedAnchorTargetIsOversized(@TempDir Path root) throws Exception {
            Files.write(root.resolve("target.adoc"), new byte[BoundedDocumentRead.MAX_BYTES + 1]);
            Files.writeString(root.resolve("source.adoc"),
                    "See xref:target.adoc#" + "a".repeat(210) + "[anchor].\n");

            var findings = findings(root, "source.adoc");

            assertAll("The oversized anchor target",
                    () -> assertEquals(1, findings.size(), "One anchor finding is reported"),
                    () -> assertEquals("asciidoc.anchor", findings.getFirst().rule(),
                            "The oversized target yields an anchor finding"),
                    () -> assertTrue(findings.getFirst().message().contains("oversized"),
                            "The message says oversized"),
                    () -> assertFalse(findings.getFirst().message().contains("unreadable"),
                            "The message does not say unreadable"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("omits the absolute path from an unreadable document; no stream seam exists in the checker")
        void failedReadMessageHasNoAbsolutePath(@TempDir Path root) throws Exception {
            // The stream seam of BoundedDocumentRead is package-private in core.domain and the checker has none.
            var document = root.resolve("unreadable.adoc");
            Files.writeString(document, "= Unreadable\n", UTF_8);
            Files.setPosixFilePermissions(document, PosixFilePermissions.fromString("---------"));
            try {
                assumeFalse(Files.isReadable(document), "The test process can bypass file permissions");
                var findings = findings(root, "unreadable.adoc");
                assertAll("The failed read message",
                        () -> assertEquals(1, findings.size(), "One unreadable finding is reported"),
                        () -> assertEquals("asciidoc.unreadable", findings.getFirst().rule(),
                                "A failed read is unreadable"),
                        () -> assertFalse(findings.getFirst().message().contains(root.toString()),
                                "The message omits the absolute path"),
                        () -> assertTrue(findings.getFirst().message().length() <= DiagnosticText.MAX_LENGTH,
                                "The message stays bounded"));
            } finally {
                Files.setPosixFilePermissions(document, PosixFilePermissions.fromString("rw-------"));
            }
        }

        @Test
        @DisplayName("accepts an opening bracket inside a macro attribute list")
        void openingBracketInAttributeListIsAccepted(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), "See link:missing.txt[a[b].\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The bracketed attribute list",
                    () -> assertEquals(1, findings.size(), "The missing target is reported"),
                    () -> assertEquals("asciidoc.target", findings.getFirst().rule(),
                            "The rule names the target class"));
        }

        @Test
        @DisplayName("keeps a .. after a missing component as a target error")
        void missingParentDotDotIsTargetError(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), "See link:missing/../x.adoc[x].\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertEquals("asciidoc.target", finding(findings, 1).rule(),
                    "A .. after a missing component stays a target error");
        }

        @Test
        @DisplayName("suffixes a repeated heading id as Asciidoctor does")
        void repeatedHeadingIdGetsNumericSuffix(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"), "= Target\n\n== Intro\n\n== Intro\n");
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#_intro[first]
                    xref:target.adoc#_intro_2[second]
                    xref:target.adoc#_intro_3[third]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The repeated heading ids",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 1),
                            "The first heading id resolves"),
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 2),
                            "The suffixed second heading id resolves"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 3).rule(),
                            "A third id is not defined"));
        }

        @Test
        @DisplayName("suffixes a second empty-id heading as Asciidoctor does")
        void secondEmptyTitleHeadingGetsNumericSuffix(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"), "= Target\n\n== !!!\n\n== !!!\n");
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#_2[second]
                    xref:target.adoc#_3[third]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The repeated empty heading id",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 1),
                            "The second empty-id heading gets the _2 suffix"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 2).rule(),
                            "A third suffix is not defined"));
        }

        @Test
        @DisplayName("keeps a pending explicit id across an attribute entry line as Asciidoctor does")
        void pendingExplicitIdSurvivesAttributeEntry(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"), "= Target\n\n[[custom]]\n:foo: bar\n== Heading\n");
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#custom[explicit]
                    xref:target.adoc#_heading[generated]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The explicit id across an attribute entry",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 1),
                            "The explicit id binds to the heading after the entry"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 2).rule(),
                            "The heading receives no second generated id"));
        }

        @Test
        @DisplayName("does not promote anchor-shaped text inside an attribute entry value")
        void attributeEntryValueDoesNotCreatePendingExplicitId(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("block.adoc"), "= Target\n\n:foo: [[custom]]\n== Heading\n");
            Files.writeString(root.resolve("hash.adoc"), "= Target\n\n:foo: [#custom]\n== Heading\n");
            Files.writeString(root.resolve("source.adoc"), """
                    xref:block.adoc#_heading[block]
                    xref:hash.adoc#_heading[hash]
                    xref:block.adoc#custom[x]
                    xref:hash.adoc#custom[x]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The anchor-shaped attribute entry values",
                    () -> assertEquals(2, findings.size(), "Only the two value-shaped references are reported"),
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() <= 2),
                            "The generated heading ids stay resolvable"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 3).rule(),
                            "The [[custom]] value is no anchor"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 4).rule(),
                            "The [#custom] value is no anchor"));
        }

        @Test
        @DisplayName("does not generate a section id for the document header")
        void documentHeaderDoesNotReserveGeneratedId(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"), "= Intro\n\n== Intro\n");
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#_intro[section]
                    xref:target.adoc#_intro_2[wrong]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The document header",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 1),
                            "The section keeps the first generated id"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 2).rule(),
                            "The document header reserved no second id"));
        }

        @Test
        @DisplayName("checks a target containing a closing bracket before its attribute list")
        void closingBracketInTargetIsStillChecked(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), """
                    See link:missing]file.txt[x].
                    See link:]leading.txt[y].
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The bracketed targets",
                    () -> assertEquals(2, findings.size(), "Both missing targets are reported"),
                    () -> assertEquals("asciidoc.target", finding(findings, 1).rule(),
                            "The inner bracket target keeps the target rule"),
                    () -> assertTrue(finding(findings, 1).message().contains("missing]file.txt"),
                            "The finding names the inner bracket target as written"),
                    () -> assertTrue(finding(findings, 2).message().contains("]leading.txt"),
                            "The finding names the leading bracket target as written"));
        }

        @Test
        @DisplayName("gives a book part an id but the document title none")
        void bookPartGetsGeneratedIdAndDocumentTitleNone(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("target.adoc"),
                    "= Book\n:doctype: book\n\n= Part One\n\n== Chapter\n");
            Files.writeString(root.resolve("source.adoc"), """
                    xref:target.adoc#_part_one[part]
                    xref:target.adoc#_book[book]
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The book part and title ids",
                    () -> assertTrue(findings.stream().noneMatch(finding -> finding.line() != null
                                    && finding.line() == 1),
                            "The book part gets its generated id"),
                    () -> assertEquals("asciidoc.anchor", finding(findings, 2).rule(),
                            "The document title gets no generated id"));
        }

        @Test
        @DisplayName("skips a language-tagged backtick listing fence whole")
        void languageTaggedBacktickFenceIsSkipped(@TempDir Path root) throws Exception {
            Files.writeString(root.resolve("source.adoc"), """
                    ```java
                    xref:inside.adoc[inside]
                    ```
                    See xref:outside.adoc[outside].
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The language-tagged fence",
                    () -> assertEquals(1, findings.size(), "Only the macro after the fence is checked"),
                    () -> assertEquals(4, findings.getFirst().line(), "The outside macro line is reported"),
                    () -> assertEquals("asciidoc.xref", findings.getFirst().rule(),
                            "The outside macro keeps its rule"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("classifies a refused path through a symlink and parent name by its real location")
        void refusedPathThroughSymlinkAndParentIsOutside(@TempDir Path base) throws Exception {
            var root = Files.createDirectories(base.resolve("repo"));
            var outside = Files.createDirectories(base.resolve("outside"));
            Files.createSymbolicLink(root.resolve("jump"), outside);
            Files.createSymbolicLink(base.resolve("loop-a"), base.resolve("loop-b"));
            Files.createSymbolicLink(base.resolve("loop-b"), base.resolve("loop-a"));
            Files.writeString(root.resolve("source.adoc"), "See link:jump/../loop-a[x].\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The symlink-relative refused path",
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 1).rule(),
                            "The refusal is classified outside the roots"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 1).severity(),
                            "An outside refusal stays a warning"));
        }

        @Test
        @DisplayName("finishes an over-long target path end-to-end (probe count verified in PathConfinementTest)")
        void overLongTargetFinishesEndToEndWithinTheBound(@TempDir Path root) throws Exception {
            Files.createDirectories(root);
            var huge = "a/".repeat(50_000) + "x";
            Files.writeString(root.resolve("source.adoc"),
                    "See link:" + huge + "[huge].\nSee link:missing-sentinel.txt[sentinel].\n", UTF_8);

            var findings = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> findings(root, "source.adoc"),
                    "The long target scan finishes within the bound");

            assertAll("The long target path",
                    () -> assertTrue(findings.stream().anyMatch(f -> f.line() != null && f.line() == 2
                                    && "asciidoc.target".equals(f.rule())
                                    && f.message().contains("missing-sentinel.txt")),
                            "The sentinel target finding is reported"),
                    () -> assertTrue(findings.stream().anyMatch(f -> f.line() != null && f.line() == 1),
                            "The huge target yields one finding"));
        }

        @Test
        @DisplayName("reports an unlocated denied probe as a finding that says so")
        void unlocatedDeniedProbeIsItsOwnFinding(@TempDir Path root) throws Exception {
            Files.createDirectories(root);
            Files.writeString(root.resolve("source.adoc"),
                    "See link:unlocated.txt[x].\nSee xref:doc.adoc#a[y].\n", UTF_8);

            var findings = findings(root, "source.adoc",
                    (roots, rawPath) -> new PathConfinement.Detailed(new Rejected(Reason.PROBE_DENIED),
                            null, null, null));

            assertAll("The unlocated denied probe",
                    () -> assertEquals("asciidoc.target", finding(findings, 1).rule(),
                            "An unlocated probe uses the target rule"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 1).severity(),
                            "An unlocated probe is an error"),
                    () -> assertTrue(finding(findings, 1).message().contains("cannot be classified"),
                            "The message says the refusal has no location"),
                    () -> assertEquals("asciidoc.target", finding(findings, 2).rule(),
                            "An unlocated xref probe uses the target rule"),
                    () -> assertTrue(finding(findings, 2).message().contains("cannot be classified"),
                            "The xref message says the refusal has no location"));
        }

        @Test
        @DisplayName("reports an unlocated canonicalization failure as a finding that says so")
        void unlocatedCanonicalizationFailureIsItsOwnFinding(@TempDir Path root) throws Exception {
            Files.createDirectories(root);
            Files.writeString(root.resolve("source.adoc"), "See link:unlocated.txt[x].\n", UTF_8);

            var findings = findings(root, "source.adoc",
                    (roots, rawPath) -> new PathConfinement.Detailed(
                            new Rejected(Reason.CANONICALIZATION_FAILED), null,
                            PathConfinement.CanonicalizationFailure.OTHER, null));

            assertAll("The unlocated canonicalization failure",
                    () -> assertEquals("asciidoc.target", finding(findings, 1).rule(),
                            "An unlocated failure uses the target rule"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 1).severity(),
                            "An unlocated failure is an error"),
                    () -> assertTrue(finding(findings, 1).message().contains("cannot be classified"),
                            "The message says the refusal has no location"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("classifies a real denied filesystem probe as inside the project roots")
        void realDeniedProbeIsClassifiedInside(@TempDir Path base) throws Exception {
            var root = Files.createDirectories(base.resolve("repo"));
            var locked = Files.createDirectories(root.resolve("locked"));
            Files.writeString(locked.resolve("target.txt"), CoreGenerators.lowerCaseWords(1, 3).next(), UTF_8);
            Files.writeString(root.resolve("source.adoc"), "See link:locked/target.txt[x].\n", UTF_8);
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
            try {
                assumeFalse(Files.isExecutable(locked), "the test process can search the locked directory");
                var findings = findings(root, "source.adoc");

                assertAll("The real denied probe",
                        () -> assertEquals("asciidoc.target", finding(findings, 1).rule(),
                                "A real denied probe is the target error"),
                        () -> assertEquals(Severity.ERROR, finding(findings, 1).severity(),
                                "A real denied probe is an error"),
                        () -> assertTrue(finding(findings, 1).message().contains(
                                        "filesystem probe was denied"),
                                "The message names the denied probe"),
                        () -> assertTrue(finding(findings, 1).message().contains(
                                        "cannot be read inside the project root"),
                                "The probe is classified inside the roots"));
            } finally {
                Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
            }
        }

        @Test
        @DisplayName("names the neutral phrase for an unknown canonicalization failure class")
        void unknownFailureClassUsesTheNeutralPhrase(@TempDir Path root) throws Exception {
            Files.createDirectories(root);
            Files.writeString(root.resolve("source.adoc"), "See link:unknown.txt[x].\n", UTF_8);

            var findings = findings(root, "source.adoc",
                    (roots, rawPath) -> new PathConfinement.Detailed(
                            new Rejected(Reason.CANONICALIZATION_FAILED), root.resolve("unknown.txt"),
                            PathConfinement.CanonicalizationFailure.OTHER,
                            new PathConfinement.Classification(root, true)));

            assertAll("The unknown failure class",
                    () -> assertEquals("asciidoc.target", finding(findings, 1).rule(),
                            "An unknown failure class stays the target error"),
                    () -> assertTrue(finding(findings, 1).message().contains("the path cannot be resolved"),
                            "An unknown failure class uses the neutral phrase"));
        }

        @Test
        @DisplayName("reports an in-root denied probe as a target error with its own message")
        void inRootDeniedProbeIsTargetError(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            Files.writeString(root.resolve("source.adoc"), "See link:locked/target.txt[x].\n", UTF_8);
            var refused = root.resolve("locked/target.txt");

            var findings = findings(root, "source.adoc", deniedTargetAt(refused, true));
            var finding = finding(findings, 1);

            assertAll("The in-root denied probe",
                    () -> assertEquals("asciidoc.target", finding.rule(),
                            "An in-root denied probe is the target error"),
                    () -> assertEquals(Severity.ERROR, finding.severity(),
                            "An in-root denied probe is an error"),
                    () -> assertTrue(finding.message().contains("cannot be read inside the project root"),
                            "The message says the target cannot be read"),
                    () -> assertTrue(finding.message().contains("filesystem probe was denied"),
                            "The message names the denied probe"),
                    () -> assertFalse(finding.message().contains(root.toString()),
                            "The message names no absolute path"));
        }

        @Test
        @DisplayName("reports an outside target whose probe is denied as outside the roots")
        void deniedOutsideTargetProbeIsOutsideTheRoots(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            Files.writeString(root.resolve("source.adoc"), "See link:../locked/target.txt[x].\n", UTF_8);
            var refused = base.resolve("locked/target.txt");

            var findings = findings(root, "source.adoc", deniedTargetAt(refused, false));

            assertAll("The denied outside probe",
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 1).rule(),
                            "A denied outside probe uses the outside-roots rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 1).severity(),
                            "The outside target is a warning"));
        }

        @Test
        @DisplayName("reports xref and angle targets with a denied in-root probe as target errors")
        void deniedProbeXrefAndAngleTargets(@TempDir Path root) throws Exception {
            Files.createDirectories(root);
            Files.writeString(root.resolve("source.adoc"),
                    "See xref:target.adoc#a[ref].\nSee <<target.adoc#a>>.\n", UTF_8);
            var refused = root.resolve("locked/target.adoc");

            var findings = findings(root, "source.adoc", deniedTargetAt(refused, true));

            assertAll("The denied xref and angle probes",
                    () -> assertEquals(2, findings.size(), "Both xref forms yield one finding each"),
                    () -> assertEquals("asciidoc.target", finding(findings, 1).rule(),
                            "The xref denied probe is the target error"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 1).severity(),
                            "The xref denied probe is an error"),
                    () -> assertTrue(finding(findings, 1).message().contains("filesystem probe was denied"),
                            "The xref message names the denied probe"),
                    () -> assertEquals("asciidoc.target", finding(findings, 2).rule(),
                            "The angle denied probe is the target error"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 2).severity(),
                            "The angle denied probe is an error"),
                    () -> assertTrue(finding(findings, 2).message().contains("filesystem probe was denied"),
                            "The angle message names the denied probe"));
        }

        @Test
        @DisplayName("reports each outside-roots kind as warning and a missing inside target as error")
        void outsideRootsKindAndMissingInsideTarget(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            Files.writeString(base.resolve("outside.txt"), CoreGenerators.lowerCaseWords(1, 3).next(), UTF_8);
            Files.writeString(root.resolve("source.adoc"), """
                    See link:../outside.txt[link].
                    See image::../outside.png[image].
                    include::../outside.adoc[]
                    See link:missing-inside.txt[missing].
                    """);

            var findings = findings(root, "source.adoc");

            assertAll("The outside-roots and missing targets",
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 1).rule(),
                            "An outside link target is the outside-roots rule"),
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 2).rule(),
                            "An outside image target is the outside-roots rule"),
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 3).rule(),
                            "An outside include target is the outside-roots rule"),
                    () -> assertEquals("asciidoc.target", finding(findings, 4).rule(),
                            "A missing inside target stays the target rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 1).severity(),
                            "An outside-roots target is a warning"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 4).severity(),
                            "A missing inside target is an error"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("keeps in-root canonicalization failures as missing-target errors")
        void inRootCanonicalizationFailuresAreMissingTargets(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            Files.writeString(root.resolve("README.md"), CoreGenerators.lowerCaseWords(1, 3).next(), UTF_8);
            Files.createSymbolicLink(root.resolve("loop-a"), root.resolve("loop-b"));
            Files.createSymbolicLink(root.resolve("loop-b"), root.resolve("loop-a"));
            Files.writeString(root.resolve("source.adoc"), "See link:README.md/x[through-file].\nSee link:"
                    + "a".repeat(10_000) + "[long].\nSee link:loop-a[loop].\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The in-root canonicalization failures",
                    () -> assertEquals("asciidoc.target", finding(findings, 1).rule(),
                            "A path through a regular file is a missing target"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 1).severity(),
                            "A path through a regular file is an error"),
                    () -> assertEquals("asciidoc.target", finding(findings, 2).rule(),
                            "A name too long is a missing target"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 2).severity(),
                            "A name too long is an error"),
                    () -> assertTrue(finding(findings, 2).message().contains("the name is too long"),
                            "The message names the over-long name reason"),
                    () -> assertEquals("asciidoc.target", finding(findings, 3).rule(),
                            "A symlink loop is a missing target"),
                    () -> assertEquals(Severity.ERROR, finding(findings, 3).severity(),
                            "A symlink loop is an error"),
                    () -> assertTrue(finding(findings, 3).message().contains("symbolic link loop"),
                            "The message names the symlink loop reason"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("reports a long name and a symlink loop outside the roots as warnings naming the reason")
        void outsideCanonicalizationFailuresAreOutsideRootWarnings(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            var outside = Files.createDirectories(base.resolve("outside"));
            Files.createSymbolicLink(outside.resolve("loop-a"), outside.resolve("loop-b"));
            Files.createSymbolicLink(outside.resolve("loop-b"), outside.resolve("loop-a"));
            Files.writeString(root.resolve("source.adoc"), "See link:../" + "a".repeat(10_000)
                    + "[long].\nSee link:../outside/loop-a[loop].\n", UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The outside canonicalization failures",
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 1).rule(),
                            "An outside long name uses the outside-roots rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 1).severity(),
                            "An outside long name is a warning"),
                    () -> assertTrue(finding(findings, 1).message().contains("the name is too long"),
                            "The outside long-name message names the reason"),
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 2).rule(),
                            "An outside symlink loop uses the outside-roots rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 2).severity(),
                            "An outside symlink loop is a warning"),
                    () -> assertTrue(finding(findings, 2).message().contains("symbolic link loop"),
                            "The outside loop message names the reason"));
        }

        @Test
        @DisplayName("reports an xref and angle target outside the roots as a warning")
        void xrefTargetsOutsideTheRootsAreWarnings(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            Files.writeString(base.resolve("outside.adoc"), "= Outside\n\n== Section\n", UTF_8);
            Files.writeString(root.resolve("source.adoc"), """
                    See xref:../outside.adoc#missing[missing].
                    See <<../outside.adoc#missing>>.
                    """, UTF_8);

            var findings = findings(root, "source.adoc");

            assertAll("The outside xref targets",
                    () -> assertEquals(2, findings.size(), "Both outside xref forms yield one finding each"),
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 1).rule(),
                            "An outside xref target uses the outside-roots rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 1).severity(),
                            "An outside xref target is a warning"),
                    () -> assertEquals("asciidoc.target-outside-roots", finding(findings, 2).rule(),
                            "An outside angle target uses the outside-roots rule"),
                    () -> assertEquals(Severity.WARNING, finding(findings, 2).severity(),
                            "An outside angle target is a warning"));
        }
    }
}
