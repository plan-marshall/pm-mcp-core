/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.discovery.PackageJsonParser;
import de.planmarshall.core.discovery.PyprojectParser;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * The command-name lookup proposes the template per verb a project really has (Domain Extensions § Commands a Project
 * Names Itself). The script and alias names are the specification's examples; the descriptor parsers supply them.
 */
@DisplayName("Command name lookup")
class CommandNameLookupTest {

    private static final BuildSystemRecords RECORDS = BuildSystemRecords.compiled();

    private static Argv npm(String name) {
        return new Argv(List.of(new Argv.Literal("run"), new Argv.Literal(name),
                new Argv.ModuleGroup(List.of("--workspace", "{module}"))));
    }

    private static Argv pw(String name) {
        return new Argv(List.of(new Argv.Literal(name), new Argv.ModuleGroup(List.of("{module}"))));
    }

    // Contract: Domain Extensions § Commands a Project Names Itself names test and check for this example.
    @Test
    @DisplayName("an npm package with test and check proposes quality-gate and verify but no compile")
    void npmProjectWithTestAndCheck() {
        var packageJson = PackageJsonParser.parse(
                "{\"scripts\":{\"test\":\"jest\",\"check\":\"eslint .\"}}".getBytes(UTF_8), "package.json");
        var proposals = CommandNameLookup.propose(RECORDS.require("npm"), packageJson.scripts(), false);

        assertAll(
                () -> assertEquals(npm("check"), proposals.get("quality-gate"),
                        "npm quality-gate is run check"),
                () -> assertEquals(npm("test"), proposals.get("verify"), "npm verify is run test"),
                () -> assertFalse(proposals.containsKey("compile"), "npm compile is not proposed without a name"),
                () -> assertEquals(Set.of("module-tests", "quality-gate", "verify"), proposals.keySet(),
                        "Only the verbs with a defined name are proposed"));
    }

    @Test
    @DisplayName("the first command name in the record order wins")
    void firstRecordedNameWins() {
        var packageJson = PackageJsonParser.parse(
                "{\"scripts\":{\"lint\":\"eslint\",\"check\":\"eslint\"}}".getBytes(UTF_8), "package.json");

        var proposals = CommandNameLookup.propose(RECORDS.require("npm"), packageJson.scripts(), false);

        assertEquals(npm("lint"), proposals.get("quality-gate"), "npm quality-gate takes the first list name");
    }

    @Test
    @DisplayName("a pyproject with an array of tables beside its aliases gives its templates")
    void pyprojectWithRealDescriptor() {
        var descriptor = PyprojectParser.parse("""
                [project]
                name = "fixture"
                description = \"\"\"
                a real descriptor
                \"\"\"

                [[tool.mypy.overrides]]
                module = ["legacy"]

                [tool.pyprojectx.aliases]
                test = "pytest"
                quality-gate = "ruff check ."
                """.getBytes(UTF_8), Path.of("."), "pyproject.toml");
        var proposals = CommandNameLookup.propose(RECORDS.require("pyproject"), descriptor.aliases(), true);

        assertAll(
                () -> assertEquals(pw("test"), proposals.get("verify"),
                        "pyproject verify is the test alias"),
                () -> assertEquals(pw("test"), proposals.get("module-tests"),
                        "pyproject module-tests is the test alias"),
                () -> assertEquals(pw("quality-gate"), proposals.get("quality-gate"),
                        "pyproject quality-gate is its own alias"),
                () -> assertEquals(Set.of("module-tests", "quality-gate", "verify"), proposals.keySet(),
                        "Only the verbs with a defined alias are proposed"));
    }

    @Test
    @DisplayName("a pyproject alias named mutation is proposed no template")
    void mutationAliasIsProposedNothing() {
        var proposals = CommandNameLookup.propose(RECORDS.require("pyproject"), Set.of("mutation"), true);

        assertEquals(Map.of(), proposals, "No mutation template is proposed from an alias");
    }

    @Test
    @DisplayName("a project without an enrolled pw gets no proposal for Python")
    void noPwEnrolledProposesNoPython() {
        var proposals = CommandNameLookup.propose(RECORDS.require("pyproject"), Set.of("test", "verify"), false);

        assertEquals(Map.of(), proposals, "A Python project without pw gets no proposal");
    }

    @Test
    @DisplayName("the lookup proposes nothing for another package manager and names it")
    void lookupProposesNothingForAnotherManager(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("pnpm-lock.yaml"), "");
        Files.writeString(packageRoot.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        var result = CommandNameLookup.lookup(packageRoot, packageRoot, RECORDS.require("npm"), Set.of("test", "check"),
                false);

        assertAll(
                () -> assertEquals(Map.of(), result.templates(), "No template is proposed for a pnpm package"),
                () -> assertEquals("pnpm", result.otherPackageManager(), "The lookup names the manager it found"));
    }

    @Test
    @DisplayName("a pyproject lookup ignores another npm package manager at the root")
    void pyprojectLookupIgnoresNpmPackageManager(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("yarn.lock"), "");
        Files.writeString(packageRoot.resolve("package.json"), "{\"packageManager\":\"yarn@4.1.0\"}");

        var result = CommandNameLookup.lookup(packageRoot, packageRoot, RECORDS.require("pyproject"), Set.of("test"),
                true);

        assertAll(
                () -> assertEquals(pw("test"), result.templates().get("verify"),
                        "The pyproject lookup still proposes its template"),
                () -> assertNull(result.otherPackageManager(),
                        "The npm package manager does not select Python"));
    }

    @Test
    @DisplayName("a pyproject lookup ignores an unchecked npm descriptor")
    void pyprojectLookupIgnoresUncheckedNpmDescriptor(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"packageManager\":");

        var result = CommandNameLookup.lookup(packageRoot, packageRoot, RECORDS.require("pyproject"), Set.of("test"),
                true);

        assertAll(
                () -> assertEquals(pw("test"), result.templates().get("verify"),
                        "The pyproject lookup ignores the invalid npm descriptor"),
                () -> assertNull(result.otherPackageManager(),
                        "An unchecked npm descriptor names no Python manager"));
    }

    @Test
    @DisplayName("the lookup proposes nothing when the descriptor cannot be checked")
    void lookupProposesNothingForUncheckedDescriptor(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"packageManager\":");

        var result = CommandNameLookup.lookup(packageRoot, packageRoot, RECORDS.require("npm"), Set.of("test", "check"),
                false);

        assertAll(
                () -> assertEquals(Map.of(), result.templates(), "No template is proposed for an unchecked package"),
                () -> assertNull(result.otherPackageManager(), "An unchecked package names no other manager"));
    }

    @Test
    @DisplayName("the lookup proposes the package templates when it is npm's")
    void lookupProposesForNpmPackage(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\",\"check\":\"eslint .\"}}");

        var result = CommandNameLookup.lookup(packageRoot, packageRoot, RECORDS.require("npm"), Set.of("test", "check"),
                false);

        assertAll(
                () -> assertEquals(npm("check"), result.templates().get("quality-gate"),
                        "The lookup proposes run check for quality-gate"),
                () -> assertEquals(npm("test"), result.templates().get("verify"),
                        "The lookup proposes run test for verify"),
                () -> assertNull(result.otherPackageManager(), "An npm package names no other manager"));
    }

    @Test
    @DisplayName("an npm lookup in a declared pnpm workspace names pnpm and proposes nothing")
    void npmLookupInPnpmWorkspace(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages:\n- 'packages/*'\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\",\"check\":\"eslint .\"}}");

        var result = CommandNameLookup.lookup(child, root, RECORDS.require("npm"), Set.of("test", "check"), false);

        assertAll(
                () -> assertEquals(Map.of(), result.templates(), "No template is proposed for a workspace member"),
                () -> assertEquals("pnpm", result.otherPackageManager(),
                        "The lookup names the pnpm workspace manager"));
    }

    @Test
    @DisplayName("Maven and Gradle records propose nothing")
    void mavenAndGradleProposeNothing() {
        assertAll(
                () -> assertEquals(Map.of(),
                        CommandNameLookup.propose(RECORDS.require("maven"), Set.of("verify"), true),
                        "Maven carries no command names"),
                () -> assertEquals(Map.of(),
                        CommandNameLookup.propose(RECORDS.require("gradle"), Set.of("verify"), true),
                        "Gradle carries no command names"));
    }
}
