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

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The shipped build-system records carry the command names of Domain Extensions § Commands a Project Names Itself.
 * The names and their order are the specification table's literals; Maven and Gradle carry the answered empty object.
 */
@DisplayName("Shipped build-system command names")
class BuildSystemCommandNamesTest {

    private static final BuildSystemRecords RECORDS = BuildSystemRecords.compiled();

    @Test
    @DisplayName("Maven and Gradle carry the answered empty command_names object")
    void mavenAndGradleCarryNoProjectNames() {
        assertAll(
                () -> assertEquals(Map.of(), RECORDS.require("maven").commandNames(),
                        "Maven's commands are the same in every project"),
                () -> assertEquals(Map.of(), RECORDS.require("gradle").commandNames(),
                        "Gradle's commands are the same in every project"));
    }

    // Contract: Domain Extensions § Commands a Project Names Itself, the npm command_names bullet.
    @Test
    @DisplayName("npm carries the project command names of the specification in order")
    void npmCarriesTheSpecifiedNamesInOrder() {
        var names = RECORDS.require("npm").commandNames();

        assertAll(
                () -> assertEquals(List.of("clean"), names.get("clean"), "npm clean looks for clean"),
                () -> assertEquals(List.of("build", "typecheck", "type-check"), names.get("compile"),
                        "npm compile looks for build, typecheck and type-check"),
                () -> assertEquals(List.of("typecheck", "type-check"), names.get("test-compile"),
                        "npm test-compile looks for typecheck and type-check"),
                () -> assertEquals(List.of("test"), names.get("module-tests"),
                        "npm module-tests looks for test"),
                () -> assertEquals(List.of("test:integration"), names.get("integration-tests"),
                        "npm integration-tests looks for test:integration"),
                () -> assertEquals(List.of("test:coverage", "coverage"), names.get("coverage"),
                        "npm coverage looks for test:coverage and coverage"),
                () -> assertEquals(List.of("lint", "check"), names.get("quality-gate"),
                        "npm quality-gate looks for lint and check"),
                () -> assertEquals(List.of("verify", "test"), names.get("verify"),
                        "npm verify looks for verify and test"),
                () -> assertFalse(names.containsKey("prepare"), "prepare gets no command name"));
    }

    // Contract: Domain Extensions § Commands a Project Names Itself, the pyproject command_names bullet.
    @Test
    @DisplayName("pyproject gives each verb its own name and verify and module-tests also test")
    void pyprojectCarriesItsOwnNames() {
        var names = RECORDS.require("pyproject").commandNames();

        assertAll(
                () -> assertEquals(List.of("verify", "test"), names.get("verify"),
                        "pyproject verify looks for verify and test"),
                () -> assertEquals(List.of("module-tests", "test"), names.get("module-tests"),
                        "pyproject module-tests looks for module-tests and test"),
                () -> assertEquals(List.of("compile"), names.get("compile"),
                        "pyproject compile looks for its own name"),
                () -> assertEquals(List.of("quality-gate"), names.get("quality-gate"),
                        "pyproject quality-gate looks for its own name"),
                () -> assertEquals(List.of("install"), names.get("install"),
                        "pyproject install looks for its own name"),
                () -> assertFalse(names.containsKey("prepare"), "prepare gets no command name"),
                () -> assertFalse(names.containsKey("mutation"), "mutation gets no command name"));
    }
}
