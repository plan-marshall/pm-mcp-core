/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Each ADR directory of the repository numbers its files without a duplicate number (PLAN-CL-13).
 */
@DisplayName("ADR number uniqueness")
class AdrNumberUniquenessTest {

    private static final Path REPOSITORY = Path.of("..");
    private static final Pattern NUMBERED = Pattern.compile("(\\d{3})-.*\\.adoc");

    @Test
    @DisplayName("no ADR directory of the repository holds two files with one number")
    void noDuplicateAdrNumbers() throws Exception {
        var directories = adrDirectories(REPOSITORY);

        assertTrue(directories.containsAll(List.of(REPOSITORY.resolve("doc/adr"),
                        REPOSITORY.resolve("pm-core/doc/adr/core-config"), REPOSITORY.resolve("pm-runtime/doc/adr/runtime-job"),
                        REPOSITORY.resolve("pm-providers/pm-provider-git/doc/adr/provider-git-primitive"))),
                "Every module's ADRs should be covered: " + directories);
        assertEquals(List.of(), duplicates(directories), "duplicate ADR numbers in one directory");
    }

    @Test
    @DisplayName("a number taken twice is named with both files, the same number of another directory is not")
    void namesADuplicate(@TempDir Path root) throws Exception {
        var one = Files.createDirectories(root.resolve("module/doc/adr/one"));
        var two = Files.createDirectories(root.resolve("module/doc/adr/two"));
        for (var file : List.of(one.resolve("001-first.adoc"), one.resolve("001-second.adoc"),
                one.resolve("README.adoc"), two.resolve("001-third.adoc"))) {
            Files.createFile(file);
        }

        assertEquals(List.of(one + " number 001: [001-first.adoc, 001-second.adoc]"),
                duplicates(adrDirectories(root)), "Only the number taken twice should be named");
    }

    /** @return the directories below a {@code doc/adr} of the repository, sorted; no build output, no worktree */
    private static List<Path> adrDirectories(Path root) throws IOException {
        var directories = new ArrayList<Path>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                var name = directory.getFileName().toString();
                if (!directory.equals(root) && (name.startsWith(".") || Set.of("target", "src").contains(name))) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                var relative = root.relativize(directory).toString().replace('\\', '/');
                if (("/" + relative + "/").contains("/doc/adr/")) {
                    directories.add(directory);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return directories.stream().sorted().toList();
    }

    private static List<String> duplicates(List<Path> directories) throws IOException {
        var duplicates = new ArrayList<String>();
        for (var directory : directories) {
            var byNumber = new TreeMap<String, List<String>>();
            try (var files = Files.list(directory)) {
                files.map(file -> NUMBERED.matcher(file.getFileName().toString())).filter(Matcher::matches).sorted(
                        Comparator.comparing(Matcher::group)).forEach(name -> byNumber
                        .computeIfAbsent(name.group(1), _ -> new ArrayList<>()).add(name.group()));
            }
            byNumber.entrySet().stream().filter(entry -> entry.getValue().size() > 1).forEach(entry -> duplicates
                    .add(directory + " number " + entry.getKey() + ": " + entry.getValue()));
        }
        return duplicates;
    }
}
