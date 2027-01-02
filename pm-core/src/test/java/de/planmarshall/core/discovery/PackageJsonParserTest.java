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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The npm descriptor parser reads the name, version, {@code workspaces} globs, scripts and declared dependency
 * coordinates of a {@code package.json} with Jackson's streaming API (Domain Extensions § Server-Owned Module
 * Discovery, npm row). The JSON texts are the fixture content, the contract of the parser.
 */
@DisplayName("npm descriptor parser")
class PackageJsonParserTest {

    private static final String DESCRIPTOR = "package.json";

    private static PackageJsonParser.PackageJsonDescriptor parse(String json) {
        return PackageJsonParser.parse(json.getBytes(StandardCharsets.UTF_8), DESCRIPTOR);
    }

    // Contract: longer than the 50000 characters to which the JSON library bounds a name by default.
    @Test
    @DisplayName("reads past a member whose name is longer than the library's own bound")
    void readsPastLongMemberName() {
        var descriptor = parse("{\"" + "n".repeat(60_000) + "\":1,\"name\":\"app\"}");

        assertEquals("app", descriptor.name(), "The member after the long name is read");
    }

    @Test
    @DisplayName("reads the name, workspaces, scripts and dependencies")
    void readsDeclaredFields() {
        var descriptor = parse("""
                {
                  "name": "@fixture/app",
                  "version": "1.2.3",
                  "packageManager": "pnpm@9.0.0",
                  "workspaces": ["packages/*"],
                  "scripts": { "build": "tsc", "test": "jest" },
                  "dependencies": { "left-pad": "^1.0.0" },
                  "devDependencies": { "typescript": "~5.0.0" }
                }
                """);

        assertAll(
                () -> assertEquals("@fixture/app", descriptor.name(), "The package name is read literally"),
                () -> assertEquals("1.2.3", descriptor.version(), "The package version is read literally"),
                () -> assertEquals("pnpm@9.0.0", descriptor.packageManager(),
                        "The package manager field is read literally"),
                () -> assertEquals(List.of("packages/*"), descriptor.workspaces(), "The workspaces are read"),
                () -> assertEquals(Set.of("build", "test"), descriptor.scripts(), "The scripts are read"),
                () -> assertEquals(List.of("left-pad@^1.0.0"), descriptor.dependencies(),
                        "The runtime dependency is read"),
                () -> assertEquals(List.of("typescript@~5.0.0"), descriptor.devDependencies(),
                        "The development dependency is read"));
    }

    @Test
    @DisplayName("reads the object spelling of the workspaces field")
    void readsWorkspacesObject() {
        var descriptor = parse("""
                { "workspaces": { "packages": ["packages/a", "packages/b"] } }
                """);

        assertEquals(List.of("packages/a", "packages/b"), descriptor.workspaces(),
                "The packages array of the workspaces object is read");
    }

    @Test
    @DisplayName("refuses a document that is not a JSON object")
    void refusesNonObject() {
        assertThrows(DescriptorParseException.class, () -> parse("[1, 2, 3]"),
                "A document that is not an object must be refused");
    }

    @Test
    @DisplayName("refuses malformed JSON")
    void refusesMalformedJson() {
        assertThrows(DescriptorParseException.class, () -> parse("{ \"name\": "),
                "A document that is not JSON must be refused");
    }
}
