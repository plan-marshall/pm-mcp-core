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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Each ADR directory of this module numbers its files without a duplicate number.
 */
@DisplayName("ADR number uniqueness")
class AdrNumberUniquenessTest {

    @Test
    @DisplayName("no ADR directory of pm-workflow holds two files with one number")
    void noDuplicateAdrNumbers() throws IOException {
        var adrRoot = Path.of("doc", "adr");
        var directories = new ArrayList<Path>();
        try (var paths = Files.walk(adrRoot)) {
            paths.filter(Files::isDirectory).forEach(directories::add);
        }
        var duplicates = new ArrayList<String>();
        for (var directory : directories) {
            Map<String, List<String>> byNumber = new HashMap<>();
            try (var files = Files.list(directory)) {
                files.filter(file -> file.getFileName().toString().endsWith(".adoc"))
                        .filter(file -> file.getFileName().toString().length() >= 3)
                        .filter(file -> file.getFileName().toString().substring(0, 3).matches("\\d{3}"))
                        .forEach(file -> byNumber.computeIfAbsent(file.getFileName().toString().substring(0, 3),
                                key -> new ArrayList<>()).add(file.getFileName().toString()));
            }
            byNumber.forEach((number, names) -> {
                if (names.size() > 1) {
                    duplicates.add(directory + " number " + number + ": " + names);
                }
            });
        }

        assertEquals(List.of(), duplicates, "duplicate ADR numbers in one directory");
    }
}
