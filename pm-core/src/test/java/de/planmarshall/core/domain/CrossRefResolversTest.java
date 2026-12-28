/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.architecture.DerivationMerge;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code markdown} and {@code documentation} Axis-C resolvers (Domain Extensions § Four-Axis Domain Architecture;
 * § Server-Owned Module Discovery): a heading with a spaced em dash resolves through both the exact GitHub slug and
 * the collapsed slug form, a dropped reference's note names source file, locator and target, an edge both resolvers
 * find carries both ids, and a reference to a module outside the discovered set is dropped by the merge with a note.
 * <p>
 * The module ids are generated, except in the two cases whose expected edge is ported. The fixture documents (their
 * bodies and the paths their links name), the build-system names, the bundle path pattern, the skipped directory and
 * the reasons of the notes are the contract of the cross-reference scan and stay literal; the expected resolver ids
 * and the ported edges come from {@code ported/architecture/cross-reference-cases.txt}.
 */
@EnableGeneratorController
@DisplayName("Cross-reference resolvers")
class CrossRefResolversTest {

    private static final String CASES = "/ported/architecture/cross-reference-cases.txt";

    /** The descriptor hash is not read by these resolvers; a 64-character digest is the record's wire shape. */
    private static final String DESCRIPTOR_HASH = "0".repeat(64);

    private static final DerivationMerge MERGE = new DerivationMerge();

    /** The generated id of the documentation module of a test. */
    private String docsId;

    /** The generated id of the plug-in bundle of a test, which differs from its directory name. */
    private String bundleId;

    @BeforeEach
    void drawModuleIds() {
        docsId = name("docs");
        bundleId = name("bundle");
    }

    /** @return a generated lower-case name behind a prefix that keeps it apart from every other name of the test */
    private static String name(String prefix) {
        return prefix + "-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private static Map<String, String> cases() {
        String text;
        try (InputStream stream = CrossRefResolversTest.class.getResourceAsStream(CASES)) {
            if (stream == null) {
                throw new IllegalStateException("the fixture is absent: " + CASES);
            }
            text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("the fixture cannot be read: " + CASES, e);
        }
        var parsed = new TreeMap<String, String>();
        for (var line : text.lines().toList()) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            var separator = line.indexOf('=');
            parsed.put(line.substring(0, separator), line.substring(separator + 1));
        }
        return parsed;
    }

    private static String value(String key) {
        var answer = cases().get(key);
        if (answer == null) {
            throw new IllegalStateException("the fixture has no value for " + key);
        }
        return answer;
    }

    private static DiscoveredModuleFacts module(String moduleId, String path, Set<String> buildSystems,
            List<String> componentRefs) {
        return DiscoveredModuleFacts.builder()
                .moduleId(moduleId)
                .path(path)
                .declaredDependencies(List.of())
                .buildSystems(buildSystems)
                .testDirectoryPresent(false)
                .files(Set.of())
                .coordinates(Map.of())
                .componentRefs(componentRefs)
                .descriptorHash(DESCRIPTOR_HASH)
                .build();
    }

    private static void write(Path root, String path, String content) throws IOException {
        var file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static WorkspaceDiscoveryContext context(Path root, List<DiscoveredModuleFacts> modules) {
        return WorkspaceDiscoveryContext.builder()
                .repositoryRoot(root)
                .modules(modules)
                .jobFacts(Map.of())
                .edgeResolverJobs(List.of())
                .build();
    }

    private static List<String> edgeStrings(ResolverExecutionResult result) {
        var edges = new ArrayList<String>();
        result.edges().forEach(edge -> edges.add(edge.fromModule() + "->" + edge.toModule()));
        return edges;
    }

    @Nested
    @DisplayName("the resolver identity")
    class Identity {

        @Test
        @DisplayName("the markdown and documentation resolvers stamp their ids")
        void stampsBothIds() {
            assertAll("The cross-reference resolver ids",
                    () -> assertEquals(value("markdown.id"), new MarkdownCrossRefResolver().resolverId(),
                            "The markdown resolver stamps markdown"),
                    () -> assertEquals(value("documentation.id"), new DocumentationCrossRefResolver().resolverId(),
                            "The documentation resolver stamps documentation"));
        }
    }

    @Nested
    @DisplayName("the slug forms")
    class Slugs {

        @Test
        @DisplayName("a heading with a spaced em dash resolves through both slug forms")
        void resolvesBothSlugForms(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [exact](../marketplace/bundles/plugin-b/docs/guide.md#alpha--beta)
                    [collapsed](../marketplace/bundles/plugin-b/docs/guide.md#alpha-beta)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n\n## Alpha — Beta\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The two slug forms of a spaced em dash heading",
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "Both references resolve to the plug-in bundle"),
                    () -> assertTrue(result.notes().isEmpty(),
                            "Neither slug form produces a dropped reference note"));
        }

        @Test
        @DisplayName("the anchor forms include the exact and the collapsed slug")
        void headingFormsIncludeBothSlugs() {
            var forms = CrossRefDocuments.headingForms("Alpha — Beta");

            assertAll("The heading anchor forms",
                    () -> assertTrue(forms.contains("alpha--beta"),
                            "The exact GitHub slug never collapses hyphens"),
                    () -> assertTrue(forms.contains("alpha-beta"),
                            "The collapsed slug form is present too"));
        }

        @Test
        @DisplayName("a heading with an underscore is reachable with and without the underscore")
        void underscoreHeadingKeepsTheUnderscoreAndTheCollapsedForm(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [with](../marketplace/bundles/plugin-b/docs/guide.md#manage_status)
                    [without](../marketplace/bundles/plugin-b/docs/guide.md#managestatus)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n\n## manage_status\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The underscore heading",
                    () -> assertTrue(CrossRefDocuments.headingForms("manage_status").contains("manage_status"),
                            "The underscore slug is an accepted form"),
                    () -> assertTrue(CrossRefDocuments.headingForms("manage_status").contains("managestatus"),
                            "The underscore-free slug stays an accepted form"),
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "Both references resolve to the plug-in bundle"),
                    () -> assertTrue(result.notes().isEmpty(), "No reference is dropped"));
        }

        @Test
        @DisplayName("a raw title without whitespace is not an accepted anchor form")
        void nonWhitespaceRawTitleIsNotAnAnchor(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [c](../marketplace/bundles/plugin-b/docs/guide.md#c++)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n\n## C++\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The raw title of a non-whitespace heading",
                    () -> assertFalse(CrossRefDocuments.headingForms("C++").contains("c++"),
                            "The raw title of C++ is not an anchor form"),
                    () -> assertTrue(result.edges().isEmpty(), "The invalid anchor yields no edge"),
                    () -> assertTrue(result.notes().stream()
                                    .anyMatch(note -> note.contains("anchor does not resolve")),
                            "The invalid anchor is reported as a dropped reference"));
        }
    }

    @Nested
    @DisplayName("the document syntax of the scan")
    class DocumentSyntax {

        @Test
        @DisplayName("accepts an inline Markdown link with a title")
        void acceptsATitledMarkdownLink(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [guide](../marketplace/bundles/plugin-b/docs/guide.md "Guide title")
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The titled Markdown link",
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "The titled link resolves to its destination"),
                    () -> assertTrue(result.notes().isEmpty(), "The titled link yields no dropped note"));
        }

        @Test
        @DisplayName("treats a line of dashes in Markdown as a thematic break, not a fence")
        void markdownThematicBreakIsNotAFence(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Intro

                    ----

                    [guide](../marketplace/bundles/plugin-b/docs/guide.md)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The Markdown thematic break",
                    () -> assertTrue(result.notes().isEmpty(), "The thematic break is not a code fence"),
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "The link after the break still resolves"));
        }

        @Test
        @DisplayName("closes a fenced code block only with the matching fence")
        void closesAFenceOnlyWithTheMatchingLength(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    ````
                    ```
                    [hidden](../scratch/scratch.md)
                    ````

                    [visible](../marketplace/bundles/plugin-b/docs/guide.md)
                    """);
            write(root, "scratch/scratch.md", "# Scratch\n");
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The length of the closing fence",
                    () -> assertTrue(result.notes().isEmpty(),
                            "The four-backtick fence is closed only by four"),
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "The visible link after the block still resolves"));
        }

        @Test
        @DisplayName("does not open a backtick fence when its info string carries a backtick")
        void inlineBacktickCodeSpanIsNotAFenceOpener(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    ```code```

                    [guide](../marketplace/bundles/plugin-b/docs/guide.md)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The inline backtick code span",
                    () -> assertTrue(result.notes().isEmpty(), "The inline code span is not a fence"),
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "The link after the inline code span still resolves"));
        }

        @Test
        @DisplayName("keeps a heading inside a fenced block out of the target anchors")
        void fencedHeadingIsNotATargetAnchor(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [guide](../marketplace/bundles/plugin-b/docs/guide.md#fake)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", """
                    # Guide

                    ```
                    # Fake
                    ```
                    """);
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The fenced heading of the target",
                    () -> assertTrue(result.edges().isEmpty(), "The fake heading inside code yields no edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("anchor does not resolve")),
                            "The invalid anchor is reported as dropped"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("prunes a skipped directory before traversing it")
        void prunesASkippedDirectory(@TempDir Path root) throws Exception {
            var locked = root.resolve("node_modules/locked");
            Files.createDirectories(locked);
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
            try {
                var docs = module(docsId, "doc", Set.of("documentation"), List.of());
                write(root, "doc/source.md", "# Source\n");
                var context = context(root, List.of(docs));

                var result = new MarkdownCrossRefResolver().deriveEdges(context);

                assertEquals(ResolverStatus.RAN, result.status(),
                        "The walk skips an unreadable excluded tree");
            } finally {
                Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwxr-xr-x"));
            }
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("prunes an inaccessible skipped directory itself")
        void prunesAnInaccessibleSkippedDirectory(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            write(root, "doc/source.md", "# Source\n");
            var locked = root.resolve("node_modules");
            Files.createDirectories(locked);
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
            try {
                var context = context(root, List.of(docs));

                var result = new MarkdownCrossRefResolver().deriveEdges(context);

                assertEquals(ResolverStatus.RAN, result.status(),
                        "The walk skips an unreadable excluded directory itself");
            } finally {
                Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwxr-xr-x"));
            }
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("does not descend below an inaccessible root documentation child")
        void rootDocumentationCorpusDoesNotDescend(@TempDir Path root) throws Exception {
            var docs = module(docsId, ".", Set.of("documentation"), List.of());
            write(root, "README.md", "# Root\n");
            var locked = root.resolve("locked");
            Files.createDirectories(locked);
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));
            try {
                var context = context(root, List.of(docs));

                var result = new DocumentationCrossRefResolver().deriveEdges(context);

                assertEquals(ResolverStatus.RAN, result.status(),
                        "The root documentation corpus reads only its direct files");
            } finally {
                Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwxr-xr-x"));
            }
        }
    }

    @Nested
    @DisplayName("the confinement of the document read")
    class Confinement {

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a symbolic link to a file outside the root is never read")
        void symlinkOutsideRootIsRefused(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root.resolve("doc"));
            var outside = base.resolve("outside.md");
            Files.writeString(outside, "# Outside\n\n[back](doc/source.md)\n", StandardCharsets.UTF_8);
            Files.writeString(root.resolve("doc/source.md"),
                    "# Source\n\n[x](outside.md)\n", StandardCharsets.UTF_8);
            Files.createSymbolicLink(root.resolve("doc/outside.md"), outside);
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var context = context(root, List.of(docs));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The escaping symbolic link",
                    () -> assertTrue(result.edges().isEmpty(), "The escaping link yields no edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("doc/source.md:3")
                                    && note.contains("outside.md")
                                    && note.contains("target escapes the repository root")),
                            "The escaping target is reported as dropped"));
        }
    }

    @Nested
    @DisplayName("the dropped reference note")
    class DroppedReferences {

        @Test
        @DisplayName("names the source file, the locator and the target")
        void namesFileLocatorAndTarget(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            write(root, "doc/source.adoc", """
                    = Source

                    xref:missing.adoc[missing]
                    xref:target.adoc#missing-anchor[bad anchor]
                    """);
            write(root, "doc/target.adoc", "= Target\n\n== Real Heading\n");
            var context = context(root, List.of(docs));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            var notes = result.notes();
            assertAll("The dropped reference notes",
                    () -> assertTrue(notes.stream().anyMatch(note -> note.contains("doc/source.adoc:3")
                                    && note.contains("missing.adoc")),
                            "The missing file note names file, locator and target"),
                    () -> assertTrue(notes.stream().anyMatch(note -> note.contains("doc/source.adoc:4")
                                    && note.contains("target.adoc#missing-anchor")),
                            "The dangling anchor note names file, locator and target"),
                    () -> assertTrue(result.edges().isEmpty(), "A dropped reference yields no edge"));
        }
    }

    @Nested
    @DisplayName("the overlap between the resolvers")
    class Overlap {

        @Test
        @DisplayName("an edge found by both resolvers carries both ids")
        void edgeFoundByBothResolversCarriesBothIds(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [guide](../marketplace/bundles/plugin-b/docs/guide.md)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var merged = MERGE.merge(Set.of(docsId, bundleId), List.of(
                    new DocumentationCrossRefResolver().deriveEdges(context),
                    new MarkdownCrossRefResolver().deriveEdges(context)));

            assertAll("The provenance of a shared cross-reference edge",
                    () -> assertEquals(1, merged.edges().size(), "The two resolvers yield one edge"),
                    () -> assertEquals(List.of("documentation", "markdown"),
                            merged.edges().getFirst().resolverIds(),
                            "The shared edge carries both resolver ids"));
        }

        @Test
        @DisplayName("a reference to a file no discovered module owns is dropped with a note")
        void unownedTargetIsDroppedByTheResolver(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var otherId = name("other");
            var other = module(otherId, otherId, Set.of("maven"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [scratch](../scratch/scratch.md)
                    """);
            write(root, "scratch/scratch.md", "# Scratch\n");
            var context = context(root, List.of(docs, other));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The unowned target reference",
                    () -> assertTrue(result.edges().isEmpty(), "The unowned target yields no edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("doc/source.md:3")
                                    && note.contains("scratch/scratch.md")
                                    && note.contains("no module owns the target")),
                            "The note names file, locator, target and reason"));
        }

        @Test
        @DisplayName("a reference to a module outside the discovered set is dropped by the merge")
        void unknownModuleIsDroppedByTheMerge(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var ghostId = name("ghost");
            write(root, "doc/source.md", """
                    # Source

                    [ghost](../marketplace/bundles/%s/README.md)
                    """.formatted(ghostId));
            write(root, "marketplace/bundles/" + ghostId + "/README.md", "# Ghost\n");
            var context = context(root, List.of(docs));

            var merged = MERGE.merge(Set.of(docsId), List.of(
                    new DocumentationCrossRefResolver().deriveEdges(context)));

            assertAll("The unknown module reference",
                    () -> assertTrue(merged.edges().isEmpty(), "The unknown module edge is dropped"),
                    () -> assertTrue(merged.resolverReports().getFirst().notes().stream()
                                    .anyMatch(note -> note.startsWith("merge: ")
                                            && note.contains("unknown module")
                                            && note.contains(ghostId)),
                            "The merge note names the unknown module endpoint"));
        }

        @Test
        @DisplayName("a root module does not capture a reference into an undiscovered plugin bundle")
        void rootModuleDoesNotCaptureUnknownPluginBundle(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var rootId = name("root");
            var rootModule = module(rootId, ".", Set.of("documentation"), List.of());
            var ghostId = name("ghost");
            write(root, "doc/source.md", """
                    # Source

                    [ghost](../marketplace/bundles/%s/README.md)
                    """.formatted(ghostId));
            write(root, "marketplace/bundles/" + ghostId + "/README.md", "# Ghost\n");
            var context = context(root, List.of(docs, rootModule));

            var merged = MERGE.merge(Set.of(docsId, rootId), List.of(
                    new DocumentationCrossRefResolver().deriveEdges(context)));

            assertAll("The unknown bundle with a root module present",
                    () -> assertTrue(merged.edges().isEmpty(), "The unknown module edge is dropped"),
                    () -> assertTrue(merged.resolverReports().getFirst().notes().stream()
                                    .anyMatch(note -> note.startsWith("merge: ")
                                            && note.contains("unknown module")
                                            && note.contains(ghostId)),
                            "The merge drops the undiscovered bundle by name"));
        }
    }

    @Nested
    @DisplayName("bounded reads and sanitised notes")
    class BoundedAndSanitised {

        @Test
        @DisplayName("skips an oversized document with one bounded note naming it")
        void skipsOversizedDocument(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [guide](../marketplace/bundles/plugin-b/docs/guide.md)
                    """);
            var huge = new byte[BoundedDocumentRead.MAX_BYTES + 1];
            Arrays.fill(huge, (byte) 0xFF);
            Files.write(root.resolve("doc/huge.md"), huge);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The oversized corpus document",
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "The other documents still resolve their edges"),
                    () -> assertEquals(1, result.notes().stream()
                                    .filter(note -> note.contains("doc/huge.md")).count(),
                            "The oversized document yields one note"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("doc/huge.md")
                                    && note.contains(String.valueOf(BoundedDocumentRead.MAX_BYTES))),
                            "The note names the document and the limit"));
        }

        @Test
        @DisplayName("reports an unreadable anchor target as unreadable, not as a missing anchor")
        void unreadableAnchorTargetIsNotAMissingAnchor(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [guide](../marketplace/bundles/plugin-b/docs/guide.md#guide)
                    """);
            Files.createDirectories(root.resolve("marketplace/bundles/plugin-b/docs"));
            Files.write(root.resolve("marketplace/bundles/plugin-b/docs/guide.md"),
                    new byte[]{(byte) 0xFF, (byte) 0xFE});
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The unreadable anchor target",
                    () -> assertTrue(result.edges().isEmpty(), "The unreadable target yields no edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("unreadable anchor target")),
                            "The note reports the target unreadable"),
                    () -> assertTrue(result.notes().stream().noneMatch(note -> note.contains("anchor does not resolve")),
                            "The read error is not reported as a missing anchor"));
        }

        @Test
        @DisplayName("reports an oversized anchor target as oversized, not as unreadable")
        void oversizedAnchorTargetIsOversized(@TempDir Path root) throws Exception {
            // The long fragment pins that the reason survives the bound of the note.
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", "# Source\n\n[guide](../marketplace/bundles/plugin-b/docs/guide.md#"
                    + "a".repeat(210) + ")\n");
            Files.createDirectories(root.resolve("marketplace/bundles/plugin-b/docs"));
            Files.write(root.resolve("marketplace/bundles/plugin-b/docs/guide.md"),
                    new byte[BoundedDocumentRead.MAX_BYTES + 1]);
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The oversized anchor target",
                    () -> assertTrue(result.edges().isEmpty(), "The oversized target yields no edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("oversized anchor target")),
                            "The note reports the target oversized"),
                    () -> assertTrue(result.notes().stream().noneMatch(note -> note.contains("unreadable anchor target")),
                            "The oversized read is not reported as unreadable"));
        }

        @Test
        @DisplayName("bounds a ten-thousand-character link token in its note")
        void boundsHugeLinkToken(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var hugeToken = "a".repeat(10_000);
            write(root, "doc/source.md", "# Source\n\n[x](../scratch/" + hugeToken + ")\n");
            var context = context(root, List.of(docs));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The huge link token",
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("...")),
                            "The token is truncated in the note"),
                    () -> assertTrue(result.notes().stream().noneMatch(note -> note.contains("a".repeat(250))),
                            "The whole token never enters the note"));
        }

        @Test
        @DisplayName("drops a NUL target reference with a note and keeps every other edge")
        void nulTargetDropsOneReferenceOnly(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    [bad](../scratch/bad\u0000.md)
                    [good](../marketplace/bundles/plugin-b/docs/guide.md)
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The NUL link target",
                    () -> assertEquals(List.of(docsId + "->" + bundleId), edgeStrings(result),
                            "The other reference still yields its edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("doc/source.md:3")
                                    && note.contains("invalid path")),
                            "The NUL target is dropped with a note"));
        }
    }

    @Nested
    @DisplayName("the plugin bundle component references")
    class ComponentReferences {

        @Test
        @DisplayName("the markdown resolver joins a bundle's component references")
        void markdownJoinsComponentReferences(@TempDir Path root) throws Exception {
            var alpha = module("alpha", "marketplace/bundles/alpha", Set.of("marshall-plugin"),
                    List.of("beta"));
            var beta = module("beta", "marketplace/bundles/beta", Set.of("marshall-plugin"), List.of());
            var context = context(root, List.of(alpha, beta));

            var result = new MarkdownCrossRefResolver().deriveEdges(context);

            assertEquals(List.of(value("markdown.edge")), edgeStrings(result),
                    "The bundle component reference yields the ported edge");
        }

        @Test
        @DisplayName("an unowned documentation component reference is dropped with a note")
        void unownedDocumentationComponentReferenceIsNoted(@TempDir Path root) throws Exception {
            Files.createDirectories(root.resolve("doc"));
            var docs = module(docsId, "doc", Set.of("documentation"), List.of("scratch/file.md"));
            var context = context(root, List.of(docs));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The unowned component reference",
                    () -> assertTrue(result.edges().isEmpty(), "The unowned component reference yields no edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("component_refs:")
                                    && note.contains("scratch/file.md")
                                    && note.contains("no module owns the target")),
                            "The component reference note names the target and reason"));
        }

        @Test
        @DisplayName("an invalid anchor drops its static component reference edge")
        void invalidAnchorDropsComponentReferenceEdge(@TempDir Path root) throws Exception {
            var docsWithComponentRef = module(docsId, "docs", Set.of("documentation"),
                    List.of("marketplace/bundles/plugin-b/README.md"));
            var docsWithDocument = module(docsId + "-b", "docs-b", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            Files.createDirectories(root.resolve("docs"));
            write(root, "docs-b/source.md", """
                    # Source

                    [bad](../marketplace/bundles/plugin-b/README.md#missing)
                    """);
            write(root, "marketplace/bundles/plugin-b/README.md", "# Guide\n");
            var context = context(root, List.of(docsWithComponentRef, docsWithDocument, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The invalid anchor of a component reference",
                    () -> assertTrue(result.edges().isEmpty(), "The invalid anchor drops the component edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("anchor does not resolve")),
                            "The dangling anchor is reported as dropped"));
        }

        @Test
        @DisplayName("drops the component edge for a link with a query and a missing anchor")
        void queryBeforeAnchorStillValidatesTheAnchor(@TempDir Path root) throws Exception {
            var docsWithComponentRef = module(docsId, "docs", Set.of("documentation"),
                    List.of("marketplace/bundles/plugin-b/README.md"));
            var docsWithDocument = module(docsId + "-b", "docs-b", Set.of("documentation"), List.of());
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            Files.createDirectories(root.resolve("docs"));
            write(root, "docs-b/source.md", """
                    # Source

                    [bad](../marketplace/bundles/plugin-b/README.md?view=plain#missing)
                    """);
            write(root, "marketplace/bundles/plugin-b/README.md", "# Guide\n");
            var context = context(root, List.of(docsWithComponentRef, docsWithDocument, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The query before an invalid anchor",
                    () -> assertTrue(result.edges().isEmpty(), "The invalid anchor drops the component edge"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("anchor does not resolve")),
                            "The query is removed before the anchor is validated"));
        }

        @Test
        @DisplayName("drops a component reference that only names a fenced example link")
        void fencedExampleDoesNotProduceAComponentEdge(@TempDir Path root) throws Exception {
            var docs = module(docsId, "doc", Set.of("documentation"),
                    List.of("marketplace/bundles/plugin-b/docs/guide.md"));
            var bundle = module(bundleId, "marketplace/bundles/plugin-b", Set.of("marshall-plugin"), List.of());
            write(root, "doc/source.md", """
                    # Source

                    ```
                    [example](../marketplace/bundles/plugin-b/docs/guide.md)
                    ```
                    """);
            write(root, "marketplace/bundles/plugin-b/docs/guide.md", "# Guide\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The fenced example link",
                    () -> assertTrue(result.edges().isEmpty(), "The fenced example yields no component edge"),
                    () -> assertTrue(result.notes().isEmpty(), "The fenced example yields no dropped note"));
        }

        @Test
        @DisplayName("the documentation resolver joins a module's component references")
        void documentationJoinsComponentReferences(@TempDir Path root) throws Exception {
            var docs = module("documentation", "doc", Set.of("documentation"),
                    List.of("marketplace/bundles/plan-marshall/SKILL.md"));
            var bundle = module("plan-marshall", "marketplace/bundles/plan-marshall",
                    Set.of("marshall-plugin"), List.of());
            Files.createDirectories(root.resolve("doc"));
            write(root, "marketplace/bundles/plan-marshall/SKILL.md", "# Plan Marshall\n");
            var context = context(root, List.of(docs, bundle));

            var result = new DocumentationCrossRefResolver().deriveEdges(context);

            assertEquals(List.of(value("documentation.edge")), edgeStrings(result),
                    "The documentation component reference yields the ported edge");
        }
    }

    @Nested
    @DisplayName("a resolver without its corpus")
    class NonRun {

        @Test
        @DisplayName("a project without a documentation module or any module is NOT_RUN")
        void absentCorpusIsNotRun(@TempDir Path root) {
            var mavenId = name("app");
            var maven = module(mavenId, mavenId, Set.of("maven"), List.of());
            var context = context(root, List.of(maven));
            var emptyContext = context(root, List.of());

            assertAll("The absent cross-reference corpora",
                    () -> assertAll("The documentation resolver without its module",
                            () -> assertEquals(ResolverStatus.NOT_RUN,
                                    new DocumentationCrossRefResolver().deriveEdges(context).status(),
                                    "The documentation resolver does not run"),
                            () -> assertEquals(NonRunReason.ABSENT,
                                    new DocumentationCrossRefResolver().deriveEdges(context).nonRunReason(),
                                    "The documentation reason is absent")),
                    () -> assertAll("The markdown resolver without a module",
                            () -> assertEquals(ResolverStatus.NOT_RUN,
                                    new MarkdownCrossRefResolver().deriveEdges(emptyContext).status(),
                                    "The markdown resolver does not run"),
                            () -> assertFalse(new MarkdownCrossRefResolver().deriveEdges(emptyContext)
                                            .edges().iterator().hasNext(),
                                    "A non-run markdown resolver has zero edges")));
        }

        @Test
        @DisplayName("a repository root that is not a directory is NOT_RUN with a reason")
        void rootThatIsNotADirectoryIsNotRun(@TempDir Path base) throws Exception {
            var file = base.resolve(name("file") + ".txt");
            Files.writeString(file, "text", StandardCharsets.UTF_8);
            var docs = module(docsId, "doc", Set.of("documentation"), List.of());
            var context = context(file, List.of(docs));

            var markdown = new MarkdownCrossRefResolver().deriveEdges(context);
            var documentation = new DocumentationCrossRefResolver().deriveEdges(context);

            assertAll("The non-directory repository root",
                    () -> assertEquals(ResolverStatus.NOT_RUN, markdown.status(), "Markdown does not run"),
                    () -> assertEquals(NonRunReason.ABSENT, markdown.nonRunReason(), "Markdown names the reason"),
                    () -> assertFalse(markdown.edges().iterator().hasNext(), "Markdown carries zero edges"),
                    () -> assertEquals(ResolverStatus.NOT_RUN, documentation.status(),
                            "Documentation does not run on a non-directory root"),
                    () -> assertEquals(NonRunReason.ABSENT, documentation.nonRunReason(),
                            "Documentation names the reason"));
        }

        @Test
        @DisplayName("a missing or escaping documentation module directory is NOT_RUN with a reason")
        void missingOrEscapingDocumentationDirectoryIsNotRun(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            var missing = module(docsId, name("missing"), Set.of("documentation"), List.of());
            var escaping = module(name("escaping"), "../escape", Set.of("documentation"), List.of());

            var fromMissing = new DocumentationCrossRefResolver()
                    .deriveEdges(context(root, List.of(missing)));
            var fromEscaping = new DocumentationCrossRefResolver()
                    .deriveEdges(context(root, List.of(escaping)));

            assertAll("The unavailable documentation directories",
                    () -> assertEquals(ResolverStatus.NOT_RUN, fromMissing.status(), "A missing directory is not run"),
                    () -> assertEquals(NonRunReason.ABSENT, fromMissing.nonRunReason(), "Its reason is absent"),
                    () -> assertEquals(ResolverStatus.NOT_RUN, fromEscaping.status(), "An escaping directory is not run"),
                    () -> assertEquals(NonRunReason.ABSENT, fromEscaping.nonRunReason(), "Its reason is absent"));
        }

        @Test
        @DisplayName("sanitises a hostile component reference in its note")
        void hostileComponentReferenceIsSanitised(@TempDir Path root) throws Exception {
            Files.createDirectories(root.resolve("doc"));
            var docs = module(docsId, "doc", Set.of("documentation"),
                    List.of("scratch/bad\nmerge: forged.md"));

            var result = new DocumentationCrossRefResolver().deriveEdges(context(root, List.of(docs)));

            assertAll("The hostile component reference",
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("component_refs:")),
                            "The component reference note is present"),
                    () -> assertTrue(result.notes().stream().allMatch(note -> note.lines().count() == 1
                                    && !note.startsWith("merge: ")),
                            "The note is single-line and has no merge prefix"));
        }
    }
}
