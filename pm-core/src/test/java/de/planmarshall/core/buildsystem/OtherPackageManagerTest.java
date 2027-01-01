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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @Test
    @DisplayName("a subfolder of a pnpm project resolves to the pnpm package root")
    void subfolderResolvesToAncestorPackage(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "The subfolder resolves to the pnpm package root");
    }

    @Test
    @DisplayName("an independent npm subpackage does not inherit an ancestor lockfile")
    void independentSubpackageKeepsItsOwnManager(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "The independent npm subpackage is npm's own");
    }

    @Test
    @DisplayName("a declared workspace member resolves to the workspace root manager")
    void workspaceMemberResolvesToWorkspaceRoot(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/*\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "The declared workspace member resolves to pnpm");
    }

    @Test
    @DisplayName("a workspace member retains its own other-manager refusal")
    void workspaceMemberKeepsItsOwnRefusal(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/*\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"packageManager\":\"yarn@4.1.0\"}");

        assertEquals(new Other("yarn"), OtherPackageManager.inspectInWorkspace(child, root),
                "The member's own yarn declaration is preserved");
    }

    @Test
    @DisplayName("a pnpm workspace file resolves the member to the pnpm root")
    void pnpmWorkspaceFileResolvesMember(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages:\n  - 'packages/*'\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "The pnpm workspace file owns its declared member");
    }

    @Test
    @DisplayName("a pnpm workspace indentless list resolves the member")
    void pnpmWorkspaceIndentlessListResolvesMember(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages:\n- 'packages/*'\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "The indentless pnpm list owns its declared member");
    }

    @Test
    @DisplayName("a pnpm workspace flow list with braces resolves the member")
    void pnpmWorkspaceFlowListWithBracesResolvesMember(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        Files.writeString(root.resolve("pnpm-workspace.yaml"), "packages: ['packages/{child,other}']\n");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "The flow-list brace pattern owns its member");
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

    @Test
    @DisplayName("a double-star workspace pattern matches zero directories")
    void doubleStarPatternMatchesZeroDirectories(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/**/child\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "The double-star pattern matches the direct child");
    }

    @Test
    @DisplayName("an excluded workspace member stays independent")
    void excludedWorkspaceMemberIsIndependent(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"),
                "{\"workspaces\":[\"packages/*\",\"!packages/child\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "The excluded child keeps its own npm descriptor");
    }

    @Test
    @DisplayName("an unreadable ancestor descriptor reports unchecked")
    void unreadableAncestorDescriptorIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"),
                "{\"workspaces\":[\"packages/*\"],\"padding\":\"" + "a".repeat(1024 * 1024) + "\"}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "An unreadable ancestor descriptor cannot be checked");

        assertTrue(inspection.reason().contains("larger than 1 MiB"),
                "The unchecked reason names the unreadable ancestor");
    }

    @Test
    @DisplayName("a lockfile directory does not stop the workspace walk")
    void lockfileDirectoryDoesNotStopWalk(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.createDirectories(child.resolve("yarn.lock"));

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "The lockfile directory is skipped by the walk");
    }

    @Test
    @DisplayName("the walk stops at the workspace root")
    void walkStopsAtWorkspaceRoot(@TempDir Path outer) throws Exception {
        var root = Files.createDirectories(outer.resolve("workspace"));
        Files.writeString(outer.resolve("yarn.lock"), "");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(root, root),
                "The parent lockfile above the workspace is not read");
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
    @DisplayName("packageName returns the declared name or empty")
    void packageNameAnswersDeclaredName(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"name\":\"app\"}");
        var empty = Files.createDirectories(root.resolve("empty"));

        assertAll(
                () -> assertEquals(Optional.of("app"), OtherPackageManager.packageName(root, root),
                        "the declared package name is returned"),
                () -> assertTrue(OtherPackageManager.packageName(empty, root).isEmpty(),
                        "a missing descriptor names no package"));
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

    @Test
    @DisplayName("a blank workspace pattern matches no member")
    void blankWorkspacePatternMatchesNoMember(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"  \"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "a blank workspace pattern leaves the member npm's");
    }

    @Test
    @DisplayName("a dot workspace pattern normalizes to empty and matches no member")
    void dotWorkspacePatternMatchesNoMember(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"./\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "a dot workspace pattern leaves the member npm's");
    }

    @Test
    @DisplayName("a workspace pattern with a trailing slash and question mark matches")
    void trailingSlashAndQuestionMarkMatch(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/chil?/\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "the trailing slash and wildcard pattern matches the member");
    }

    @Test
    @DisplayName("a backslash workspace pattern is normalized to a slash")
    void backslashWorkspacePatternMatches(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages\\\\child\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Other("pnpm"), OtherPackageManager.inspectInWorkspace(child, root),
                "the backslash workspace pattern matches the member");
    }

    @Test
    @DisplayName("a workspace pattern with an unclosed brace is taken literally")
    void unclosedBraceWorkspacePatternIsLiteral(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"packages/{child\"]}");
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(child, root),
                "an unclosed brace workspace pattern matches no member");
    }

    @Test
    @DisplayName("a workspace pattern beyond the expansion bound is unchecked")
    void workspacePatternBeyondExpansionBoundIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var pattern = "{a,b}".repeat(9);
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"" + pattern + "\"]}");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        var inspection = assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "a pattern beyond the expansion bound is unchecked");

        assertTrue(inspection.reason().contains("too complex"),
                "the reason names the complex workspace pattern");
    }

    @Test
    @DisplayName("a workspace beyond the aggregate expansion budget is unchecked")
    void workspaceBeyondAggregateExpansionBudgetIsUnchecked(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pnpm-lock.yaml"), "");
        var pattern = "{a,b}".repeat(8);
        Files.writeString(root.resolve("package.json"), "{\"workspaces\":[\"" + pattern + "\",\"" + pattern
                + "\",\"" + pattern + "\"]}");
        var child = Files.createDirectories(root.resolve("packages/child"));
        Files.writeString(child.resolve("package.json"), "{}");

        assertInstanceOf(Unchecked.class, OtherPackageManager.inspectInWorkspace(child, root),
                "an aggregate expansion overflow cannot be checked");
    }

    @Test
    @DisplayName("a working directory outside the workspace root names no manager")
    void outsideWorkingDirectoryIsNpm(@TempDir Path outer) throws Exception {
        var root = Files.createDirectories(outer.resolve("workspace"));
        var outside = Files.createDirectories(outer.resolve("outside"));

        assertEquals(new Npm(), OtherPackageManager.inspectInWorkspace(outside, root),
                "a directory outside the root names no manager");
    }

    private static String jsonEscaped(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")
                .replace("\u0085", "\\u0085").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }
}
