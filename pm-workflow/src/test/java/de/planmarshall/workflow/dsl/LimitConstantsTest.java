/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dsl;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.workflow.unit.ProjectUnitLoader;

/**
 * The two limit constants as values, not as a comparison of a constant with the seam that produced it (landing E, G,
 * F6, D). A constant hard-coded to today's value passes every test that reads the same shipped resource on both sides
 * of the assertion; this test instead loads the class through a loader that sees an alternate resource under the
 * shipped name FIRST, so the constant can only equal the alternate value when it really reads the resource. A loader
 * whose parent carries the test class path would resolve the shipped resource from that parent, so the constant could
 * never take the alternate value and the test would fail on correct code.
 */
@DisplayName("The limit constants under an alternate limits resource")
class LimitConstantsTest {

    private static final String SHIPPED_RESOURCE_NAME = "unit-limits.properties";
    private static final String ALTERNATE_RESOURCE = "/de/planmarshall/workflow/dsl/alternate-limits.properties";

    @Test
    @DisplayName("a constant takes the alternate value when its class loads child-first")
    void aConstantTakesTheAlternateValueLoadedChildFirst(@TempDir Path alternateDir) throws Exception {
        // contract: alternate-limits carries 42 for the echo limit and 1024 for the file-byte limit
        try (var in = Objects.requireNonNull(LimitConstantsTest.class.getResourceAsStream(ALTERNATE_RESOURCE),
                     "the alternate fixture resource must be on the test class path")) {
            var shippedName = alternateDir.resolve("de/planmarshall/workflow/dsl").resolve(SHIPPED_RESOURCE_NAME);
            Files.createDirectories(shippedName.getParent());
            Files.write(shippedName, in.readAllBytes());
        }

        try (var loader = limitsFirstLoader(alternateDir)) {
            var reader = loader.loadClass("de.planmarshall.workflow.dsl.UnitFrontmatterReader");
            var unitLoader = loader.loadClass("de.planmarshall.workflow.unit.ProjectUnitLoader");

            assertAll("the alternate-resource constants",
                    () -> assertEquals(42, reader.getField("MAX_ECHO_LENGTH").getInt(null),
                            "the echo constant takes the alternate value"),
                    () -> assertEquals(1024, unitLoader.getField("MAX_UNIT_FILE_BYTES").getInt(null),
                            "the file-byte constant takes the alternate value"));
        }
    }

    @Test
    @DisplayName("the shipped resource still gives today's value")
    void theShippedResourceGivesTodaysValue() {
        // contract: the shipped unit-limits.properties holds 80 for the echo limit and 1048576 for the file bytes
        assertAll("the shipped-resource constants",
                () -> assertEquals(80, UnitFrontmatterReader.MAX_ECHO_LENGTH,
                        "the shipped resource gives the echo value"),
                () -> assertEquals(1_048_576, ProjectUnitLoader.MAX_UNIT_FILE_BYTES,
                        "the shipped resource gives the file-byte value"));
    }

    /**
     * @return a loader whose first URL is the alternate directory and whose parent is the platform loader, so no
     *         application class path entry can supply the shipped resource ahead of the alternate one
     */
    private static URLClassLoader limitsFirstLoader(Path alternateDir) throws IOException {
        var urls = new ArrayList<URL>();
        urls.add(alternateDir.toUri().toURL());
        for (var entry : testClassPath()) {
            urls.add(Path.of(entry).toUri().toURL());
        }
        return new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
    }

    private static List<String> testClassPath() {
        var path = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        return Arrays.asList(path.split(File.pathSeparator));
    }
}
