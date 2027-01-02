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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.buildsystem.OtherPackageManager.Inspection;
import de.planmarshall.core.buildsystem.OtherPackageManager.Inspection.Npm;
import de.planmarshall.core.buildsystem.OtherPackageManager.Inspection.Other;
import de.planmarshall.core.buildsystem.OtherPackageManager.Inspection.Unchecked;

/**
 * The one package-manager check names pnpm, Yarn and Bun from their lockfiles or the {@code packageManager} field
 * (Domain Extensions § Commands a Project Names Itself, the other-package-managers bullet). The literal file names
 * and manager names are the specification's contract.
 */
@DisplayName("Other package manager check")
class OtherPackageManagerTest {

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"pnpm-lock.yaml,pnpm", "yarn.lock,yarn", "bun.lock,bun", "bun.lockb,bun"})
    @DisplayName("each lockfile names its package manager")
    void lockfileNamesManager(String lockfile, String manager, @TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve(lockfile), "");

        assertEquals(new Other(manager), OtherPackageManager.inspect(packageRoot),
                "The lockfile names the other package manager");
    }

    @ParameterizedTest(name = "{0} names {1}")
    @CsvSource({"pnpm@9.0.0,pnpm", "yarn@4.1.0,yarn", "bun@1.2.0,bun", "other-tool@1.0.0,other-tool"})
    @DisplayName("a packageManager field naming another tool names that manager")
    void packageManagerFieldNamesManager(String field, String manager, @TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"name\":\"fixture\",\"packageManager\":\"" + field + "\"}");

        assertEquals(new Other(manager), OtherPackageManager.inspect(packageRoot),
                "The packageManager field names the other manager");
    }

    // Contract: Corepack writes the packageManager field as npm@version for npm.
    @Test
    @DisplayName("a packageManager field naming npm changes nothing")
    void packageManagerNpmChangesNothing(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"packageManager\":\"npm@11.0.0\",\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Npm(), OtherPackageManager.inspect(packageRoot),
                "A packageManager naming npm is no other manager");
    }

    @Test
    @DisplayName("a package without the field or a lockfile is npm's")
    void plainPackageIsNpms(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Npm(), OtherPackageManager.inspect(packageRoot),
                "No lockfile and no field name no other manager");
    }

    @Test
    @DisplayName("a malformed package.json is reported as unchecked")
    void malformedPackageJsonIsUnchecked(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"packageManager\":");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "A malformed descriptor cannot be checked");

        assertTrue(inspection.reason().contains("not valid JSON"),
                "The unchecked reason names the malformed descriptor");
    }

    @Test
    @DisplayName("a symlinked descriptor inside the package names its manager")
    void symlinkedDescriptorInsidePackageIsFollowed(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("descriptor.base.json"), "{\"packageManager\":\"yarn@4.1.0\"}");
        Files.createSymbolicLink(packageRoot.resolve("package.json"), packageRoot.resolve("descriptor.base.json"));

        assertEquals(new Other("yarn"), OtherPackageManager.inspect(packageRoot),
                "The confined descriptor symlink names yarn");
    }

    @Test
    @DisplayName("a symlinked descriptor outside the package is reported as unchecked")
    void symlinkedDescriptorOutsidePackageIsUnchecked(@TempDir Path outer) throws Exception {
        var packageRoot = Files.createDirectories(outer.resolve("package"));
        var outside = outer.resolve("outside.json");
        Files.writeString(outside, "{\"packageManager\":\"yarn@4.1.0\"}");
        Files.createSymbolicLink(packageRoot.resolve("package.json"), outside);

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "A descriptor leaving the package cannot be checked");

        assertTrue(inspection.reason().contains("outside the workspace"),
                "The unchecked reason names the unconfined target");
    }

    @Test
    @DisplayName("an oversized descriptor is reported as unchecked")
    void oversizedDescriptorIsUnchecked(@TempDir Path packageRoot) throws Exception {
        var descriptor = "{\"packageManager\":\"yarn@4.1.0\",\"padding\":\""
                + "a".repeat(1024 * 1024) + "\"}";
        Files.writeString(packageRoot.resolve("package.json"), descriptor);

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "An oversized descriptor cannot be checked");

        assertTrue(inspection.reason().contains("larger than 1 MiB"),
                "The unchecked reason names the size bound");
    }

    @Test
    @DisplayName("a missing directory or an empty directory names no other manager")
    void missingDirectoryNamesNothing(@TempDir Path packageRoot) {
        var missing = packageRoot.resolve("missing");

        assertAll(
                () -> assertEquals(new Npm(), OtherPackageManager.inspect(missing),
                        "A missing directory yields no manager name"),
                () -> assertEquals(new Npm(), OtherPackageManager.inspect(packageRoot),
                        "An empty directory yields no manager name"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("resolutionCases")
    @DisplayName("a workspace member or subfolder resolves to its package manager")
    void workspaceResolutionCases(String scenario, String rootPackageJson, String rootWorkspaceYaml,
            String childPackageJson, Inspection expected, @TempDir Path root) throws Exception {
        if (rootPackageJson != null) {
            Files.writeString(root.resolve("package.json"), rootPackageJson);
        }
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        if (rootWorkspaceYaml != null) {
            Files.writeString(root.resolve("pnpm-workspace.yaml"), rootWorkspaceYaml);
        }
        var child = Files.createDirectories(root.resolve("packages/child"));
        if (childPackageJson != null) {
            Files.writeString(child.resolve("package.json"), childPackageJson);
        }

        assertEquals(expected, OtherPackageManager.inspectInWorkspace(child, root),
                "the member resolves to its package manager");
    }

    private static Stream<Arguments> resolutionCases() {
        return Stream.of(
                Arguments.of("a subfolder of a pnpm project settles on the pnpm root",
                        "{\"scripts\":{\"test\":\"jest\"}}", null, null, new Other("pnpm")),
                Arguments.of("an independent npm subpackage keeps its own manager",
                        "{\"scripts\":{\"test\":\"jest\"}}", null,
                        "{\"scripts\":{\"test\":\"jest\"}}", new Npm()),
                Arguments.of("a declared workspace member resolves to the workspace root",
                        "{\"workspaces\":[\"packages/*\"]}", null,
                        "{\"scripts\":{\"test\":\"jest\"}}", new Other("pnpm")),
                Arguments.of("a workspace member keeps its own other-manager refusal",
                        "{\"workspaces\":[\"packages/*\"]}", null,
                        "{\"packageManager\":\"yarn@4.1.0\"}", new Other("yarn")),
                Arguments.of("a pnpm workspace file resolves the member to its root", null,
                        "packages:\n  - 'packages/*'\n",
                        "{\"scripts\":{\"test\":\"jest\"}}", new Other("pnpm")),
                Arguments.of("a pnpm workspace indentless list resolves the member", null,
                        "packages:\n- 'packages/*'\n",
                        "{\"scripts\":{\"test\":\"jest\"}}", new Other("pnpm")),
                Arguments.of("a pnpm workspace flow list with braces resolves the member", null,
                        "packages: ['packages/{child,other}']\n",
                        "{\"scripts\":{\"test\":\"jest\"}}", new Other("pnpm")));
    }

    @Test
    @DisplayName("a malformed pnpm packages value reports unchecked")
    void malformedPnpmPackagesIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: not-a-list\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "A malformed pnpm workspace cannot be checked");

        assertTrue(inspection.reason().contains("not a list of strings"),
                "The unchecked reason names the pnpm packages shape");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("workspacePatternCases")
    @DisplayName("a workspace pattern case answers the expected inspection")
    void workspacePatternCases(String scenario, String rootPackageJson, String childPackageJson,
            boolean yarnLockDirectory, boolean parentLockfile, Inspection expected, @TempDir Path root)
            throws Exception {
        Path child;
        if (parentLockfile) {
            var workspace = Files.createDirectories(root.resolve("workspace"));
            Files.writeString(root.resolve("yarn.lock"), "");
            child = workspace;
        } else {
            Files.writeString(root.resolve("package.json"), rootPackageJson);
            Files.writeString(root.resolve("pnpm-lock.yaml"), "");
            child = Files.createDirectories(root.resolve("packages/child"));
            if (childPackageJson != null) {
                Files.writeString(child.resolve("package.json"), childPackageJson);
            }
            if (yarnLockDirectory) {
                Files.createDirectories(child.resolve("yarn.lock"));
            }
        }

        assertEquals(expected, OtherPackageManager.inspectInWorkspace(child, parentLockfile ? child : root),
                "the workspace pattern case answers the expected inspection");
    }

    private static Stream<Arguments> workspacePatternCases() {
        return Stream.of(
                Arguments.of("a double-star workspace pattern matches zero directories",
                        "{\"workspaces\":[\"packages/**/child\"]}",
                        "{\"scripts\":{\"test\":\"jest\"}}", false, false, new Other("pnpm")),
                Arguments.of("an excluded workspace member stays independent",
                        "{\"workspaces\":[\"packages/*\",\"!packages/child\"]}",
                        "{\"scripts\":{\"test\":\"jest\"}}", false, false, new Npm()),
                Arguments.of("an unreadable ancestor descriptor reports unchecked",
                        "{\"workspaces\":[\"packages/*\"],\"padding\":\"" + "a".repeat(1024 * 1024) + "\"}",
                        "{\"scripts\":{\"test\":\"jest\"}}", false, false,
                        new Unchecked("package.json is larger than 1 MiB")),
                Arguments.of("a lockfile directory does not stop the workspace walk",
                        "{\"scripts\":{\"test\":\"jest\"}}", null, true, false, new Other("pnpm")),
                Arguments.of("the walk stops at the workspace root",
                        null, null, false, true, new Npm()));
    }

    @Test
    @DisplayName("a workspace pattern beyond the brace bound is refused within a second")
    void workspacePatternBeyondBoundIsRefused(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var pattern = "packages/" + "{a,b}".repeat(30);
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"" + pattern + "\"]}");
        var child = Files.createDirectories(root.resolve("packages/a"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        var inspection = assertTimeoutPreemptively(Duration.ofSeconds(1),
                () -> OtherPackageManager.inspectInWorkspace(child, root),
                "the bounded workspace pattern settles in time");

        assertInstanceOf(Unchecked.class, inspection, "a pattern beyond the bound is unchecked");
    }

    @Test
    @DisplayName("a workspace pattern beyond the length bound before normalization is refused")
    void workspacePatternRawLengthBeyondBoundIsRefused(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var pattern = "./".repeat(600) + "packages/child";
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"" + pattern + "\"]}");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "a long raw pattern is refused before normalization");
    }

    @Test
    @DisplayName("a pnpm packages value the YAML reader throws on is reported unchecked")
    void pnpmPackagesReaderFailureIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: !!int x\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "a throwing YAML reader is reported unchecked");
    }

    // Contract: the pattern forms the check treats as unknown (ADR core-buildsystem/004, build-system guide).
    @ParameterizedTest(name = "{0}")
    @CsvSource({"packages/[ab]", "packages/+(a|b)", "packages/{1..3}"})
    @DisplayName("an unknown workspace pattern form under another manager is reported unchecked")
    void unknownPatternUnderAnotherManagerIsUnchecked(String pattern, @TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: ['" + pattern + "']\n");
        var child = Files.createDirectories(root.resolve("packages/a"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an unknown pattern form is reported unchecked");
    }

    @Test
    @DisplayName("an unknown workspace pattern of an npm root changes nothing")
    void unknownPatternOfNpmRootChangesNothing(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/[ab]\"]}");
        var child = Files.createDirectories(root.resolve("packages/a"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "an unknown pattern of an npm root changes nothing");
    }

    @Test
    @DisplayName("a scoped manager name with a version is another package manager")
    void scopedManagerNameIsAnotherManager(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"packageManager\":\"@pnpm/exe@9\"}");

        assertEquals(new Other("@pnpm/exe"), OtherPackageManager.inspect(packageRoot),
                "a scoped package name names another manager");
    }

    @Test
    @DisplayName("text that is no npm package name answers another package manager without repeating it")
    void invalidManagerTextIsNotRepeated(@TempDir Path packageRoot) throws Exception {
        var text = "x\nWARN forged@1";
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"packageManager\":\"" + jsonEscaped(text) + "\"}");

        assertEquals(new Other("another package manager"), OtherPackageManager.inspect(packageRoot),
                "invalid manager text is not repeated back");
    }

    @Test
    @DisplayName("a manager field beyond the bound is another package manager")
    void longManagerFieldIsAnotherManager(@TempDir Path packageRoot) throws Exception {
        var text = "a".repeat(1000);
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"packageManager\":\"" + text + "\"}");

        assertEquals(new Other("another package manager"), OtherPackageManager.inspect(packageRoot),
                "a manager field beyond the bound is refused");
    }

    @Test
    @DisplayName("a member that occurs twice is named in the reason")
    void duplicateMemberIsNamed(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"name\":\"a\",\"name\":\"b\"}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "a duplicate member cannot be checked");

        assertAll(
                () -> assertTrue(inspection.reason().contains("occurs twice"),
                        "the reason says the member occurs twice"),
                () -> assertTrue(inspection.reason().contains("'name'"),
                        "the reason names the duplicated member"),
                () -> assertFalse(inspection.reason().contains("not valid JSON"),
                        "the reason is not plain invalid JSON"));
    }

    @Test
    @DisplayName("a duplicated member whose name is long or has a line break is bounded in the reason")
    void duplicateMemberNameIsBounded(@TempDir Path packageRoot) throws Exception {
        var name = "a".repeat(10) + "\nforged" + "b".repeat(200);
        var escaped = jsonEscaped(name);
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"" + escaped + "\":1,\"" + escaped + "\":2}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "a long duplicate name cannot be checked");

        assertAll(
                () -> assertFalse(inspection.reason().contains("\n"), "the reason has no line break"),
                () -> assertTrue(inspection.reason().contains("?"),
                        "the line break inside the bound is replaced"),
                () -> assertTrue(inspection.reason().contains("..."),
                        "the truncated name carries the truncation marker"),
                () -> assertFalse(inspection.reason().contains(name), "the reason does not keep the long name"),
                () -> assertTrue(inspection.reason().contains("occurs twice"),
                        "the reason still says the member occurs twice"));
    }

    @Test
    @DisplayName("a root pnpm-workspace.yaml marks the package as pnpm's")
    void rootPnpmWorkspaceIsPnpm(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages:\n  - 'packages/*'\n");
        Files.writeString(root.resolve("package.json"), "{}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspect(root),
                "a root pnpm workspace names pnpm");
    }

    @Test
    @DisplayName("a workspace with more patterns than the bound is reported unchecked")
    void tooManyWorkspacePatternsIsUnchecked(@TempDir Path root) throws Exception {
        var yaml = new StringBuilder("packages:\n");
        for (var index = 0; index < 65; index++) {
            yaml.append("  - 'packages/p").append(index).append("'\n");
        }
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        Files.writeString(root.resolve("pnpm-workspace.yaml"), yaml.toString());
        var child = Files.createDirectories(root.resolve("packages/p1"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "too many workspace patterns cannot be checked");
    }

    @Test
    @DisplayName("duplicate member text replaces Unicode line breaks and format characters")
    void duplicateMemberUnicodeSeparatorsAreSanitized(@TempDir Path packageRoot) throws Exception {
        var name = "a\u2028b\u2029c\u0085d\u202Ee";
        var escaped = jsonEscaped(name);
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"" + escaped + "\":1,\"" + escaped + "\":2}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "a Unicode separator duplicate cannot be checked");

        assertAll(
                () -> assertFalse(inspection.reason().contains("\u2028"), "the reason has no line separator"),
                () -> assertFalse(inspection.reason().contains("\u2029"), "the reason has no paragraph separator"),
                () -> assertFalse(inspection.reason().contains("\u0085"), "the reason has no next-line control"),
                () -> assertFalse(inspection.reason().contains("\u202E"), "the reason has no bidi format character"),
                () -> assertTrue(inspection.reason().contains("occurs twice"),
                        "the reason still says the member occurs twice"));
    }

    @Test
    @DisplayName("a pnpm workspace directory is reported unchecked")
    void pnpmWorkspaceDirectoryIsUnchecked(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("pnpm-workspace.yaml"));

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(root),
                "a workspace directory cannot be checked");

        assertTrue(inspection.reason().contains("not a regular file"),
                "the reason names the non-file workspace");
    }

    @Test
    @DisplayName("a pnpm workspace symlink outside the root is unchecked")
    void pnpmWorkspaceSymlinkOutsideIsUnchecked(@TempDir Path outer) throws Exception {
        var root = Files.createDirectories(outer.resolve("project"));
        var outside = outer.resolve("outside.yaml");
        Files.writeString(outside, "packages: []\n");
        Files.createSymbolicLink(root.resolve("pnpm-workspace.yaml"), outside);

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(root),
                "an unconfined workspace cannot be checked");

        assertTrue(inspection.reason().contains("outside the workspace"),
                "the reason names the unconfined workspace");
    }

    @Test
    @DisplayName("an oversized pnpm workspace is reported unchecked")
    void oversizedPnpmWorkspaceIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: []\n#" + "a".repeat(1024 * 1024));

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(root),
                "an oversized workspace cannot be checked");

        assertTrue(inspection.reason().contains("larger than 1 MiB"),
                "the unchecked reason names the workspace size bound");
    }

    @Test
    @DisplayName("a blank pnpm workspace leaves the package to its descriptor")
    void blankPnpmWorkspaceIsIgnored(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), " \n");
        Files.writeString(root.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspect(root),
                "a blank pnpm workspace names no manager");
    }

    @Test
    @DisplayName("a blank ancestor pnpm workspace leaves a member independent")
    void blankAncestorPnpmWorkspaceLeavesMemberNpm(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "a blank ancestor workspace leaves the member npm's");
    }

    @Test
    @DisplayName("a blank nested pnpm workspace continues the ancestor walk")
    void blankNestedPnpmWorkspaceContinuesAncestorWalk(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var nested = Files.createDirectories(root.resolve("sub"));
        Files.writeString(nested.resolve("pnpm-workspace.yaml"), " \n");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(nested, root),
                "a blank nested workspace continues to the pnpm root");
    }

    @Test
    @DisplayName("a duplicate pnpm workspace key is reported unchecked")
    void duplicatePnpmWorkspaceKeyIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: []\npackages: []\n");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(root),
                "a malformed pnpm workspace cannot be checked");

        assertTrue(inspection.reason().contains("not valid YAML"),
                "the reason names the invalid workspace YAML");
    }

    @Test
    @DisplayName("a pnpm workspace that is not a mapping is reported unchecked")
    void pnpmWorkspaceNotMappingIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "- packages\n");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(root),
                "a non-mapping workspace cannot be checked");

        assertTrue(inspection.reason().contains("not a mapping"),
                "the reason names the workspace mapping shape");
    }

    @Test
    @DisplayName("a non-mapping ancestor pnpm workspace is reported unchecked")
    void nonMappingAncestorPnpmWorkspaceIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "- packages\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "a non-mapping ancestor workspace cannot be checked");
    }

    @Test
    @DisplayName("a pnpm workspace packages list of non-strings is unchecked")
    void pnpmPackagesWithNonStringsIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: [1]\n");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(root),
                "a packages list of non-strings cannot be checked");

        assertTrue(inspection.reason().contains("not a list of strings"),
                "the reason names the packages list shape");
    }

    @Test
    @DisplayName("an ancestor pnpm packages list of non-strings is unchecked")
    void ancestorPnpmPackagesWithNonStringsIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: [1]\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an ancestor non-string packages list cannot be checked");
    }

    @Test
    @DisplayName("an ancestor pnpm workspace directory is reported unchecked")
    void ancestorPnpmWorkspaceDirectoryIsUnchecked(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("pnpm-workspace.yaml"));
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an ancestor workspace directory cannot be checked");

        assertTrue(inspection.reason().contains("not a regular file"),
                "the reason names the non-file ancestor workspace");
    }

    @Test
    @DisplayName("an ancestor pnpm workspace symlink outside the root is unchecked")
    void ancestorPnpmWorkspaceSymlinkOutsideIsUnchecked(@TempDir Path outer) throws Exception {
        var root = Files.createDirectories(outer.resolve("project"));
        var outside = outer.resolve("outside.yaml");
        Files.writeString(outside, "packages: []\n");
        Files.createSymbolicLink(root.resolve("pnpm-workspace.yaml"), outside);
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an unconfined ancestor workspace cannot be checked");

        assertTrue(inspection.reason().contains("outside the workspace"),
                "the reason names the unconfined ancestor workspace");
    }

    @Test
    @DisplayName("an oversized ancestor pnpm workspace is reported unchecked")
    void oversizedAncestorPnpmWorkspaceIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: []\n#" + "a".repeat(1024 * 1024));
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an oversized ancestor workspace cannot be checked");

        assertTrue(inspection.reason().contains("larger than 1 MiB"),
                "the reason names the ancestor workspace size bound");
    }

    @Test
    @DisplayName("a root pnpm workspace without packages still names pnpm")
    void rootPnpmWorkspaceWithoutPackagesIsPnpm(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "catalog: {}\n");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspect(root),
                "a root workspace mapping still names pnpm");
    }

    @Test
    @DisplayName("an ancestor pnpm workspace without packages leaves a member npm's")
    void ancestorPnpmWorkspaceWithoutPackagesLeavesMemberNpm(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "catalog: {}\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "a workspace mapping without packages leaves the member npm's");
    }

    @Test
    @DisplayName("a pnpm workspace pattern that matches no member leaves it npm's")
    void nonMatchingPnpmPatternLeavesMemberNpm(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: ['other/*']\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "a non-matching workspace pattern leaves the member npm's");
    }

    @Test
    @DisplayName("an unknown package.json workspace pattern beside another manager is unchecked")
    void unknownPackageJsonPatternBesideOtherManagerIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/[ab]\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/a"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an unknown pattern beside a pnpm root cannot be checked");
    }

    @Test
    @DisplayName("an unknown package.json workspace pattern beside an uncheckable root is unchecked")
    void unknownPackageJsonPatternBesideUncheckableRootIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/[ab]\"]}");
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: [\n");
        var child = Files.createDirectories(root.resolve("packages/a"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an unknown pattern beside an unchecked root is unchecked");
    }

    @Test
    @DisplayName("a package.json directory is reported unchecked")
    void packageJsonDirectoryIsUnchecked(@TempDir Path packageRoot) throws Exception {
        Files.createDirectories(packageRoot.resolve("package.json"));

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "a package.json directory cannot be checked");

        assertTrue(inspection.reason().contains("not a regular file"),
                "the reason names the non-file descriptor");
    }

    @Test
    @DisplayName("an empty package.json is reported unchecked as empty")
    void emptyPackageJsonIsUnchecked(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "an empty descriptor cannot be checked");

        assertTrue(inspection.reason().contains("empty"),
                "the reason names the empty descriptor");
    }

    @Test
    @DisplayName("a package.json array is reported unchecked")
    void packageJsonArrayIsUnchecked(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "[]");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "a JSON array descriptor cannot be checked");

        assertTrue(inspection.reason().contains("not a JSON object"),
                "the reason names the missing JSON object");
    }

    @Test
    @DisplayName("a package.json with trailing content is reported unchecked")
    void packageJsonTrailingContentIsUnchecked(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{} {}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "a descriptor with trailing content cannot be checked");

        assertTrue(inspection.reason().contains("content after the document"),
                "the reason names the trailing descriptor content");
    }

    @Test
    @DisplayName("a deeply nested package.json is reported unchecked")
    void deeplyNestedPackageJsonIsUnchecked(@TempDir Path packageRoot) throws Exception {
        var nested = "{\"a\":".repeat(40) + "1" + "}".repeat(40);
        Files.writeString(packageRoot.resolve("package.json"), nested);

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(packageRoot),
                "a deeply nested descriptor cannot be checked");

        assertTrue(inspection.reason().contains("nested too deeply"),
                "the reason names the excessive JSON nesting");
    }

    @Test
    @DisplayName("a blank packageManager field changes nothing")
    void blankManagerFieldIsNpm(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"packageManager\":\"   \"}");

        assertEquals(new Npm(), OtherPackageManager.inspect(packageRoot),
                "a blank manager field names no other manager");
    }

    @ParameterizedTest(name = "{0} names {1}")
    @CsvSource({"pnpm,pnpm", "@pnpm/exe,@pnpm/exe", "pnpm@,another package manager",
            "pnpm@bad!,another package manager", "PNPM@1.0.0,another package manager"})
    @DisplayName("the packageManager field accepts names or answers another manager")
    void managerFieldShapes(String field, String manager, @TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"packageManager\":\"" + field + "\"}");

        assertEquals(new Other(manager), OtherPackageManager.inspect(packageRoot),
                "the manager field answers its bounded name or fallback");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("patternEdgeCases")
    @DisplayName("a workspace pattern edge case answers the expected inspection")
    void workspacePatternEdgeCases(String scenario, String rootPackageJson, Inspection expected,
            @TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), rootPackageJson);
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(expected, OtherPackageManager.inspectInWorkspace(child, root),
                "the pattern edge case answers the expected inspection");
    }

    private static Stream<Arguments> patternEdgeCases() {
        var expansion = "{a,b}".repeat(8);
        var tooComplex = new Unchecked("package.json workspace pattern is too complex to check");
        return Stream.of(
                Arguments.of("a blank workspace pattern matches no member",
                        "{\"workspaces\":[\"  \"]}", new Npm()),
                Arguments.of("a dot workspace pattern normalizes to empty and matches no member",
                        "{\"workspaces\":[\"./\"]}", new Npm()),
                Arguments.of("a workspace pattern with a trailing slash and question mark matches",
                        "{\"workspaces\":[\"packages/chil?/\"]}", new Other("pnpm")),
                Arguments.of("a backslash workspace pattern is normalized to a slash",
                        "{\"workspaces\":[\"packages\\\\child\"]}", new Other("pnpm")),
                Arguments.of("a workspace pattern with an unclosed brace is taken literally",
                        "{\"workspaces\":[\"packages/{child\"]}", new Npm()),
                Arguments.of("a workspace pattern beyond the expansion bound is unchecked",
                        "{\"workspaces\":[\"" + "{a,b}".repeat(9) + "\"]}", tooComplex),
                Arguments.of("a workspace beyond the aggregate expansion budget is unchecked",
                        "{\"workspaces\":[\"" + expansion + "\",\"" + expansion + "\",\"" + expansion + "\"]}",
                        tooComplex));
    }

    @Test
    @DisplayName("a working directory outside the workspace root names no manager")
    void outsideWorkingDirectoryIsNpm(@TempDir Path outer) throws Exception {
        var root = Files.createDirectories(outer.resolve("workspace"));
        var outside = Files.createDirectories(outer.resolve("outside"));

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(outside, root),
                "a directory outside the root names no manager");
    }

    // Contract: the two texts of the finding, each of which the reader casts wrongly.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"!!map x", "packages: !!str [a]"})
    @DisplayName("a pnpm workspace the YAML reader fails on with a class cast is unchecked")
    void classCastOfReaderIsUnchecked(String yaml, @TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), yaml + "\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertAll(
                () -> assertInstanceOf(Unchecked.class, OtherPackageManager.inspect(root),
                        "the workspace beside the package is unchecked"),
                () -> assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                        "the workspace above a member is unchecked"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("standardTags")
    @DisplayName("no standard tag on a scalar, a list or a mapping leaves the check as an exception")
    void standardTagsNeverThrow(String tag, @TempDir Path root) throws Exception {
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");
        var failures = new ArrayList<String>();
        var texts = new ArrayList<String>();
        for (var value : List.of("x", "''", "_", "1", "-", "1:2", "[]", "[a]", "[[a]]", "[{a: b}]", "{}", "{a: b}",
                "{a: [b]}")) {
            var tagged = tag + " " + value;
            texts.addAll(List.of(tagged, "packages: " + tagged, "packages: [" + tagged + "]", "other: " + tagged,
                    "? " + tagged + "\n: y"));
        }
        for (var yaml : texts) {
            Files.writeString(root.resolve("pnpm-workspace.yaml"), yaml + "\n");
            try {
                OtherPackageManager.inspectInWorkspace(child, root);
                if (OtherPackageManager.inspect(root) instanceof Npm) {
                    failures.add(yaml + " is taken for npm's");
                }
            } catch (RuntimeException e) {
                failures.add(yaml + " throws " + e);
            }
        }

        assertEquals(List.of(), failures, "every tagged text is answered, none as npm's");
    }

    // Contract: the tags of the YAML 1.1 tag repository.
    private static Stream<String> standardTags() {
        return Stream.of("!!map", "!!omap", "!!pairs", "!!set", "!!seq", "!!binary", "!!bool", "!!float", "!!int",
                "!!merge", "!!null", "!!str", "!!timestamp", "!!value", "!!yaml");
    }

    // Contract: npm takes the name before the @ and reads a range as well as a version after it.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"npm", "npm@^10.8.0", "npm@>=10 <12", "npm@~10.8", "npm@*", "npm@10 || 11", "npm@", "npm@!"})
    @DisplayName("a packageManager field whose name is npm is npm's, whatever follows the name")
    void npmWithAnyVersionIsNpm(String field, @TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"packageManager\":\"" + field + "\"}");

        assertEquals(new Npm(), OtherPackageManager.inspect(packageRoot), "the name before the @ decides for npm");
    }

    @Test
    @DisplayName("a packageManager field naming npm stays npm's beyond the length bound")
    void npmWithLongVersionIsNpm(@TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"packageManager\":\"npm@" + "1".repeat(1000) + "\"}");

        assertEquals(new Npm(), OtherPackageManager.inspect(packageRoot), "a long version leaves the name npm");
    }

    // Contract: npm strips a leading / or ./ of a pattern, and only an odd number of ! excludes (@npmcli/map-workspaces).
    @ParameterizedTest(name = "{0} gives {1}")
    @CsvSource({"/packages/*,pnpm", "//packages/*,pnpm", ".//packages/*,pnpm", "!!packages/*,pnpm",
            "!!/packages/*,pnpm", "!!!!./packages/*,pnpm", "packages//*,pnpm", "packages/./*,pnpm",
            "packages/*/.,pnpm", "/other/*,npm", "!packages/*,npm", "!!!packages/*,npm"})
    @DisplayName("a pattern with a leading slash, leading exclamation marks or an empty segment is read as npm reads it")
    void leadingSlashAndExclamationMarks(String pattern, String manager, @TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"" + pattern + "\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals("npm".equals(manager) ? new Npm() : new Other(manager),
                OtherPackageManager.inspectInWorkspace(child, root), "the pattern decides the owner as npm reads it");
    }

    @Test
    @DisplayName("an exclusion with three exclamation marks takes a member out again")
    void tripleExclamationMarkExcludes(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/*\",\"!!!/packages/child\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "an odd number of marks excludes the member");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("costlyPatternsOfNpmRoot")
    @DisplayName("the number and the size of the patterns of an npm root decide nothing")
    void costlyPatternsOfNpmRootChangeNothing(String scenario, String workspaces, @TempDir Path root)
            throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[" + workspaces + "]}");
        var child = Files.createDirectories(root.resolve("packages/p1"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "the member of an npm root stays npm's");
    }

    private static Stream<Arguments> costlyPatternsOfNpmRoot() {
        return Stream.of(
                Arguments.of("65 workspaces written out", IntStream.range(0, 65)
                        .mapToObj(index -> "\"packages/p" + index + "\"").collect(Collectors.joining(","))),
                Arguments.of("a pattern longer than the bound", "\"" + "./".repeat(600) + "packages/p1\""),
                Arguments.of("more brace groups than the bound", "\"packages/" + "{a,b}".repeat(30) + "\""),
                Arguments.of("more expansions than the bound", "\"packages/" + "{a,b}".repeat(9) + "\""));
    }

    @Test
    @DisplayName("a member among 65 workspaces of a root of another manager is that manager's")
    void manyPatternsOfOtherRoot(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[" + IntStream.range(0, 65)
                .mapToObj(index -> "\"packages/p" + index + "\"").collect(Collectors.joining(",")) + "]}");
        Files.writeString(root.resolve("yarn.lock"), "");
        var child = Files.createDirectories(root.resolve("packages/p1"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Other("yarn"), OtherPackageManager.inspectInWorkspace(child, root),
                "the member belongs to the root of Yarn");
    }

    @ParameterizedTest(name = "{0} workspaces")
    @ValueSource(ints = {64, 65, 1000})
    @DisplayName("the number of workspaces of an npm root inside a pnpm workspace decides nothing")
    void numberOfPatternsOfNestedNpmRoot(int number, @TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: ['**']\n");
        var apps = Files.createDirectories(root.resolve("apps"));
        Files.writeString(apps.resolve("package.json"), "{\"workspaces\":[" + IntStream.range(0, number)
                .mapToObj(index -> "\"p" + index + "\"").collect(Collectors.joining(",")) + "]}");
        var child = Files.createDirectories(apps.resolve("p1"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "the nearest root owns its member at any number");
    }

    // Contract: npm's rules for these forms are not pnpm's, whose reader takes a leading slash as an absolute path
    // and a backslash as an escape; a group with one choice is literal to both.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"'packages/*', '!/packages/child'", "'packages/*', '!!packages/child'", "'/packages/*'",
            "'packages//*'", "'packages/./*'", "'other/../packages/*'", "'{/packages,other}/*'",
            "'packages/*', '!packages\\child'", "'packages/*', '!packages/{child}'"})
    @DisplayName("a pattern of pnpm-workspace.yaml in a form npm reads in its own way is unchecked, never npm's")
    void formsOfNpmInPnpmWorkspace(String patterns, @TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: [" + patterns + "]\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Unchecked("pnpm-workspace.yaml workspace pattern cannot be checked"),
                OtherPackageManager.inspectInWorkspace(child, root), "the form of the pattern is not guessed");
    }

    // Contract: pnpm names the package at its root by the pattern "." beside those of its members.
    @Test
    @DisplayName("the pattern . of pnpm-workspace.yaml names its root alone")
    void rootPatternOfPnpmWorkspace(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: ['.', 'packages/*']\n");
        var member = Files.createDirectories(root.resolve("packages/child"));
        var outsider = Files.createDirectories(root.resolve("tools"));
        for (var directory : List.of(member, outsider)) {
            Files.writeString(directory.resolve("package.json"), "{}");
        }

        assertAll(
                () -> assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(member, root),
                        "the member is still found beside the root"),
                () -> assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(outsider, root),
                        "a package no pattern names stays npm's"));
    }

    @Test
    @DisplayName("a workspace pattern of package.json that climbs is unchecked under another manager")
    void climbingPatternIsUnchecked(@TempDir Path root) throws Exception {
        assertUncheckedUnderYarn("\"other/../packages/*\"", root);
    }

    // Contract: npm takes a brace group with one choice literally, so this pattern excludes nothing.
    @Test
    @DisplayName("an exclusion of package.json by a group with one choice is unchecked under another manager")
    void groupWithOneChoiceIsUnchecked(@TempDir Path root) throws Exception {
        assertUncheckedUnderYarn("\"packages/*\",\"!packages/{child}\"", root);
    }

    private static void assertUncheckedUnderYarn(String workspaces, Path root) throws IOException {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[" + workspaces + "]}");
        Files.writeString(root.resolve("yarn.lock"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Unchecked("package.json workspace pattern cannot be checked"),
                OtherPackageManager.inspectInWorkspace(child, root), "the pattern is never read as no member");
    }

    // Contract: numbers that are JSON and that the bounded reader does not take.
    @ParameterizedTest(name = "{0}")
    @MethodSource("largeNumbers")
    @DisplayName("a number that is too large is not called invalid JSON")
    void largeNumberIsNotInvalidJson(String scenario, String number, @TempDir Path packageRoot) throws Exception {
        Files.writeString(packageRoot.resolve("package.json"), "{\"config\":{\"limit\":" + number + "}}");

        assertEquals(new Unchecked("package.json has a number that is too large to read"),
                OtherPackageManager.inspect(packageRoot), "the reason names the number, not the JSON");
    }

    private static Stream<Arguments> largeNumbers() {
        return Stream.of(
                Arguments.of("an integer beyond 64 bits", "123456789012345678901234567890"),
                Arguments.of("a negative integer beyond 64 bits", "-123456789012345678901234567890"),
                Arguments.of("an integer of 2000 digits", "1".repeat(2000)),
                Arguments.of("a fraction of 2000 digits", "0." + "1".repeat(2000)),
                Arguments.of("an exponent beyond the decimal type", "1e99999999999"));
    }

    private static String jsonEscaped(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")
                .replace("\u0085", "\\u0085").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }
}
