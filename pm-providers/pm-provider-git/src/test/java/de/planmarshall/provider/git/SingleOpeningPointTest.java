/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The single opening point of the module's production sources (PLAN-PV-10 D4(b), corrected by PLAN-PV-12 D5): no class
 * opens a repository except {@link CommitPathRefusals#open(Path)}, which every local operation goes through and which
 * builds the repository on the library's {@code RefusingFS} itself. The scan reads the sources and names every construct
 * that opens a repository — the builders, a {@code Git} instance, the cache and a submodule walk — so a new opening path
 * is refused before it can start a process. A matched control per construct proves the scan sees it.
 */
@EnableGeneratorController
@DisplayName("Single opening point")
class SingleOpeningPointTest {

    /** The one source that may open a repository. */
    private static final String OPENING_POINT = "CommitPathRefusals.java";

    /**
     * Every construct by which JGit opens a repository: the two builders, a built repository, a {@code Git} instance
     * and its factory methods, the process-wide cache, the file key of a repository and the submodule walk. The scan
     * compares a whitespace-free copy of the source, so a legal spelling such as {@code Git .init(...)} is seen too.
     */
    private static final List<String> OPENING_CONSTRUCTS = List.of(
            "FileRepositoryBuilder", "RepositoryBuilder", "newFileRepository(",
            "Git.open(", "Git.init(", "Git.cloneRepository(", "newGit(",
            "RepositoryCache", "FileKey", "SubmoduleWalk");

    /** The static imports that would make a call of the opening API name no class. */
    private static final List<String> STATIC_IMPORT_PREFIXES = List.of(
            "importstaticorg.eclipse.jgit.api.", "importstaticorg.eclipse.jgit.storage.");

    @Test
    @DisplayName("no repository is opened outside the facade's single opening point")
    void singleOpeningPoint() throws Exception {
        Path sources = Path.of("src", "main", "java", "de", "planmarshall", "provider", "git");
        assertTrue(Files.isDirectory(sources), "the production sources are where the scan expects them");

        try (Stream<Path> files = Files.walk(sources)) {
            List<String> offenders = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !OPENING_POINT.equals(file.getFileName().toString()))
                    .filter(SingleOpeningPointTest::namesAnOpeningConstruct)
                    .map(file -> file.getFileName().toString())
                    .sorted()
                    .toList();

            assertEquals(List.of(), offenders, "only the opening point opens a repository");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("openingConstructs")
    @DisplayName("the scan refuses a source that names an opening construct")
    void scanRefusesEachOpeningConstruct(String construct) {
        var source = "var repository = " + construct + ");";

        assertTrue(namesAnOpeningConstruct(source), "the scan sees the opening construct");
    }

    @Test
    @DisplayName("the scan refuses a whitespace-spelled opening call")
    void scanRefusesAWhitespacedCall() {
        assertTrue(namesAnOpeningConstruct("var repository = Git .init().setDirectory(dir).call();"),
                "a space before the method name hides nothing");
    }

    @Test
    @DisplayName("the scan refuses a static import of the opening API")
    void scanRefusesAStaticImport() {
        assertAll(
                () -> assertTrue(namesAnOpeningConstruct("import static org.eclipse.jgit.api.Git.init;"),
                        "a static import of the api is refused"),
                () -> assertTrue(namesAnOpeningConstruct("import static org.eclipse.jgit.storage.file"
                                + ".FileRepositoryBuilder.setup;"),
                        "a static import of the storage builder is refused"));
    }

    @Test
    @DisplayName("a source that names no opening construct passes the scan")
    void scanAdmitsAPlainSource() {
        assertFalse(namesAnOpeningConstruct("var repository = openThroughTheOpeningPoint(root);"),
                "a plain source names no opening construct");
    }

    static Stream<String> openingConstructs() {
        return OPENING_CONSTRUCTS.stream();
    }

    private static boolean namesAnOpeningConstruct(Path file) {
        try {
            return namesAnOpeningConstruct(Files.readString(file));
        } catch (IOException e) {
            throw new IllegalStateException("a source of the package is unreadable", e);
        }
    }

    private static boolean namesAnOpeningConstruct(String source) {
        var compact = source.replaceAll("\\s+", "");
        return OPENING_CONSTRUCTS.stream().anyMatch(compact::contains)
                || STATIC_IMPORT_PREFIXES.stream().anyMatch(compact::contains);
    }
}
