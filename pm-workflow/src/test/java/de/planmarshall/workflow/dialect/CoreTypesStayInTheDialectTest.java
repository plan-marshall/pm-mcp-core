/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("The shared workflow core stays behind the package dialect")
class CoreTypesStayInTheDialectTest {

    // The package name of the shared core is the contract: it is what an import of one of its types names.
    private static final String CORE_PACKAGE = "de.cuioss.workflow";
    private static final Path SOURCES = Path.of("src/main/java");
    private static final Path DIALECT = SOURCES.resolve("de/planmarshall/workflow/dialect");

    @Test
    @DisplayName("no main class outside the package dialect names a type of the shared core")
    void noClassOutsideTheDialectNamesTheCore() throws IOException {
        var naming = new ArrayList<String>();
        var scanned = 0;
        try (var files = Files.walk(SOURCES)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                scanned++;
                if (!file.startsWith(DIALECT) && Files.readString(file, StandardCharsets.UTF_8).contains(CORE_PACKAGE)) {
                    naming.add(SOURCES.relativize(file).toString());
                }
            }
        }

        assertNotEquals(0, scanned, "the scan reads the main sources");
        assertEquals(List.of(), naming, "only the package dialect names the core");
    }

    @Test
    @DisplayName("the package dialect itself names the shared core, so the scan finds what it looks for")
    void theDialectNamesTheCore() throws IOException {
        var text = Files.readString(DIALECT.resolve("PlanDialect.java"), StandardCharsets.UTF_8);

        assertTrue(text.contains("import " + CORE_PACKAGE + "."), "the dialect imports the core");
    }
}
