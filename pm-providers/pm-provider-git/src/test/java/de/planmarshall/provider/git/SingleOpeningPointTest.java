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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The single opening point of the module's production sources (PLAN-PV-10 D4(b)): no class opens a repository with
 * JGit's builders except {@link CommitPathRefusals#open(Path, org.eclipse.jgit.util.FS)}, which every local operation
 * goes through and which builds the repository on the library's {@code RefusingFS}. The check reads the sources, so a
 * new opening path is refused before it can start a process.
 */
@EnableGeneratorController
@DisplayName("Single opening point")
class SingleOpeningPointTest {

    /** The one source that may name a repository builder. */
    private static final String OPENING_POINT = "CommitPathRefusals.java";

    /** The builders and helpers that open a repository on a file system of the caller's choice. */
    private static final List<String> BUILDERS =
            List.of("FileRepositoryBuilder", "RepositoryBuilder", "new FileRepository(", "Git.open(");

    @Test
    @DisplayName("no repository is opened outside the facade's single opening point")
    void singleOpeningPoint() throws Exception {
        Path sources = Path.of("src", "main", "java", "de", "planmarshall", "provider", "git");
        assertTrue(Files.isDirectory(sources), "the production sources are where the scan expects them");

        try (Stream<Path> files = Files.walk(sources)) {
            List<String> offenders = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !OPENING_POINT.equals(file.getFileName().toString()))
                    .filter(SingleOpeningPointTest::namesABuilder)
                    .map(file -> file.getFileName().toString())
                    .sorted()
                    .toList();

            assertEquals(List.of(), offenders, "only the opening point names a repository builder");
        }
    }

    @Test
    @DisplayName("the opening point itself names a builder and the library's file system")
    void openingPointBuildsOnTheRefusingFileSystem() throws Exception {
        String source = Files.readString(Path.of("src", "main", "java", "de", "planmarshall", "provider", "git",
                OPENING_POINT));

        assertTrue(source.contains("FileRepositoryBuilder"), "the opening point names the builder");
        assertTrue(source.contains("RefusingFS"), "the opening point is built on the library's file system");
    }

    private static boolean namesABuilder(Path file) {
        try {
            String source = Files.readString(file);
            return BUILDERS.stream().anyMatch(source::contains);
        } catch (IOException e) {
            throw new IllegalStateException("a source of the package is unreadable", e);
        }
    }
}
