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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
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
}
