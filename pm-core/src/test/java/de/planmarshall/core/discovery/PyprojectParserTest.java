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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The {@code pyproject} parser reads the project metadata, the declared dependencies, the pytest, mypy and ruff tables,
 * the test roots and the top-level package directories through the strict TOML subset reader (Domain Extensions §
 * Server-Owned Module Discovery, Python row). The {@code pyproject.toml} texts are the fixture content.
 */
@DisplayName("pyproject parser")
class PyprojectParserTest {

    private static final String DESCRIPTOR = "pyproject.toml";

    private static PyprojectParser.PyprojectDescriptor parse(Path moduleRoot, String content) {
        return PyprojectParser.parse(content.getBytes(StandardCharsets.UTF_8), moduleRoot, DESCRIPTOR);
    }

    @Test
    @DisplayName("reads the metadata, tools, test roots and package directories")
    void readsDeclaredFacts(@TempDir Path moduleRoot) throws Exception {
        DiscoveryFixtures.file(moduleRoot, "src/fixture/__init__.py", "");
        var descriptor = parse(moduleRoot, """
                [project]
                name = "fixture"
                version = "1.0.0"
                dependencies = ["requests>=2", "pytest"]

                [tool.pytest.ini_options]
                testpaths = ["tests"]

                [tool.mypy]
                strict = true

                [tool.ruff]
                line-length = 100
                """);

        assertAll(
                () -> assertEquals("fixture", descriptor.projectName(), "The project name is read literally"),
                () -> assertEquals("1.0.0", descriptor.version(), "The project version is read literally"),
                () -> assertEquals(List.of("requests>=2", "pytest"), descriptor.dependencies(),
                        "The declared dependencies are read"),
                () -> assertTrue(descriptor.pytestConfigured(), "The pytest table is configured"),
                () -> assertTrue(descriptor.mypyConfigured(), "The mypy table is configured"),
                () -> assertTrue(descriptor.ruffConfigured(), "The ruff table is configured"),
                () -> assertEquals(List.of("tests"), descriptor.testRoots(), "The declared test root is read"),
                () -> assertEquals(List.of("src/fixture"), descriptor.packageDirectories(),
                        "The package directory carries an init file"));
    }

    @Test
    @DisplayName("falls back to the conventional test roots")
    void fallsBackToConventionalTestRoots(@TempDir Path moduleRoot) throws Exception {
        DiscoveryFixtures.directory(moduleRoot, "tests");
        var descriptor = parse(moduleRoot, "[project]\nname = \"fixture\"\n");

        assertEquals(List.of("tests"), descriptor.testRoots(),
                "A project without testpaths uses the tests directory");
    }

    @Test
    @DisplayName("reads the command aliases beside an array of tables and a multi-line string")
    void readsAliasesBesideRealDescriptors(@TempDir Path moduleRoot) {
        var descriptor = parse(moduleRoot, """
                [project]
                name = "fixture"
                description = \"\"\"
                a real descriptor
                \"\"\"

                [[tool.mypy.overrides]]
                module = ["legacy"]
                ignore_errors = true

                [tool.pyprojectx.aliases]
                build = "uv build"
                check = ["@lint", "@test"]
                """);

        assertEquals(Set.of("build", "check"), descriptor.aliases(),
                "The alias keys are the project command names");
    }

    @Test
    @DisplayName("merges the aliases of the matching operating system table as pw does")
    void readsMatchingOsAliases(@TempDir Path moduleRoot) {
        var platform = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        var system = platform.contains("win") ? "win" : platform.contains("mac") || platform.contains("darwin")
                ? "darwin" : platform.contains("linux") ? "linux" : platform;
        var descriptor = parse(moduleRoot, """
                [tool.pyprojectx.aliases]
                shared = "true"
                [tool.pyprojectx.os.%s.aliases]
                system-alias = "true"
                [tool.pyprojectx.os.plan9.aliases]
                other-system = "true"
                """.formatted(system));

        assertEquals(Set.of("shared", "system-alias"), descriptor.aliases(),
                "Only the matching system alias table is merged");
    }

    @Test
    @DisplayName("refuses a pyproject with an unsupported construct")
    void refusesUnsupportedConstruct(@TempDir Path moduleRoot) {
        var content = "[project]\nreleased = 2026-12-10\n";

        assertThrows(DescriptorParseException.class, () -> parse(moduleRoot, content),
                "A date is outside the supported TOML subset");
    }
}
