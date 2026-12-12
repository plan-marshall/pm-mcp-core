/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The confined, size-bounded read every read of the discovery package uses (Domain Extensions § Per-Descriptor Failure
 * Isolation): a file is read only when its canonical path lies inside the project root and its size is within the
 * bound, and no class of the package reads a file around it. The fixture trees are the contract.
 */
@DisplayName("Confined files")
class ConfinedFilesTest {

    private static final long LIMIT = 1024;

    private static final Pattern FILE_READ = Pattern.compile(
            "\\bFiles\\.(read|lines|newInputStream|newBufferedReader|newByteChannel)"
                    + "|new\\s+(FileInputStream|FileReader|BufferedReader|Scanner)\\s*\\(");

    @Test
    @DisplayName("reads a regular file inside the root")
    void readsAConfinedFile(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", "the descriptor");

        var content = ConfinedFiles.readBounded(root, root.resolve("pom.xml"), LIMIT);

        assertEquals("the descriptor", new String(content.orElseThrow(), StandardCharsets.UTF_8),
                "The confined read returns the file content");
    }

    @Test
    @DisplayName("refuses a file larger than the bound")
    void refusesAnOversizedFile(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", "a".repeat((int) LIMIT + 1));

        assertTrue(ConfinedFiles.readBounded(root, root.resolve("pom.xml"), LIMIT).isEmpty(),
                "A file larger than the bound is not read");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("refuses a symbolic link that escapes the root")
    void refusesAnEscapingLink(@TempDir Path root, @TempDir Path outside) throws Exception {
        var target = DiscoveryFixtures.file(outside, "pom.xml", "outside content");
        DiscoveryFixtures.symlink(root, "pom.xml", target);

        assertTrue(ConfinedFiles.readBounded(root, root.resolve("pom.xml"), LIMIT).isEmpty(),
                "A link whose target lies outside the root is not read");
    }

    @Test
    @DisplayName("refuses a directory")
    void refusesADirectory(@TempDir Path root) throws Exception {
        DiscoveryFixtures.directory(root, "module");

        assertTrue(ConfinedFiles.readBounded(root, root.resolve("module"), LIMIT).isEmpty(),
                "A directory is not read as a confined file");
    }

    @Nested
    @DisplayName("the read guard of the package")
    class ReadGuard {

        @Test
        @DisplayName("every file read goes through the confined read")
        void everyReadGoesThroughTheConfinedRead() throws Exception {
            var sources = Path.of("src", "main", "java", "de", "planmarshall", "core", "discovery");
            var offenders = new ArrayList<String>();
            try (var files = Files.walk(sources)) {
                files.filter(file -> file.toString().endsWith(".java"))
                        .filter(file -> !"ConfinedFiles.java".equals(file.getFileName().toString()))
                        .filter(ReadGuard::readsAFile)
                        .forEach(file -> offenders.add(file.getFileName().toString()));
            }

            assertEquals(List.of(), offenders, "Only ConfinedFiles reads files directly");
        }

        private static boolean readsAFile(Path file) {
            try {
                var text = Files.readString(file, StandardCharsets.UTF_8);
                return FILE_READ.matcher(text).find();
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }
    }
}
