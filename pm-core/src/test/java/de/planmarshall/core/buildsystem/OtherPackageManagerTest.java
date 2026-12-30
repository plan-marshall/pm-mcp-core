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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
    void lockfileNamesManager(String lockfile, String manager, @TempDir Path packageRoot) throws IOException {
        Files.writeString(packageRoot.resolve(lockfile), "");

        assertEquals(Optional.of(manager), OtherPackageManager.check(packageRoot),
                "The lockfile names the other package manager");
    }

    @ParameterizedTest(name = "{0} names {1}")
    @CsvSource({"pnpm@9.0.0,pnpm", "yarn@4.1.0,yarn", "bun@1.2.0,bun", "other-tool@1.0.0,other-tool"})
    @DisplayName("a packageManager field naming another tool names that manager")
    void packageManagerFieldNamesManager(String field, String manager, @TempDir Path packageRoot) throws IOException {
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"name\":\"fixture\",\"packageManager\":\"" + field + "\"}");

        assertEquals(Optional.of(manager), OtherPackageManager.check(packageRoot),
                "The packageManager field names the other manager");
    }

    // Contract: Corepack writes the packageManager field as npm@version for npm.
    @Test
    @DisplayName("a packageManager field naming npm changes nothing")
    void packageManagerNpmChangesNothing(@TempDir Path packageRoot) throws IOException {
        Files.writeString(packageRoot.resolve("package.json"),
                "{\"packageManager\":\"npm@11.0.0\",\"scripts\":{\"test\":\"jest\"}}");

        assertEquals(Optional.empty(), OtherPackageManager.check(packageRoot),
                "A packageManager naming npm is no other manager");
    }

    @Test
    @DisplayName("a package without the field or a lockfile is npm's")
    void plainPackageIsNpms(@TempDir Path packageRoot) throws IOException {
        Files.writeString(packageRoot.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");

        assertTrue(OtherPackageManager.check(packageRoot).isEmpty(), "No lockfile and no field name no other manager");
    }

    @Test
    @DisplayName("a malformed or unreadable package.json names no other manager")
    void malformedPackageJsonNamesNothing(@TempDir Path packageRoot) throws IOException {
        Files.writeString(packageRoot.resolve("package.json"), "{\"packageManager\":");

        assertEquals(Optional.empty(), OtherPackageManager.check(packageRoot),
                "A malformed descriptor yields no manager name");
    }

    @Test
    @DisplayName("a missing directory names no other manager")
    void missingDirectoryNamesNothing(@TempDir Path packageRoot) {
        var missing = packageRoot.resolve("missing");

        assertAll(
                () -> assertEquals(Optional.empty(), OtherPackageManager.check(missing),
                        "A missing directory yields no manager name"),
                () -> assertEquals(Optional.empty(), OtherPackageManager.check(packageRoot),
                        "An empty directory yields no manager name"));
    }
}
