/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The machine level of the workflow units ({@code <PM_MCP_BASE>/workflows/}): the store reads a present file, answers
 * absent for a missing one and refuses a path outside the store or a file above its byte bound.
 */
@EnableGeneratorController
@DisplayName("Machine unit store")
class MachineUnitStoreTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("reads a present unit file from its workflows directory")
    void readsPresentFile() throws Exception {
        var base = temp.toRealPath();
        var workflows = Files.createDirectories(base.resolve(MachineUnitStore.DIRECTORY));
        var text = Generators.nonEmptyStrings().next();
        Files.writeString(workflows.resolve("fixture.pmwf"), text, StandardCharsets.UTF_8);
        var store = new MachineUnitStore(base);

        var reading = store.read("fixture.pmwf", 1024);

        assertAll(
                () -> assertEquals(new MachineUnitStore.Present(text), reading, "the present unit reads its text"),
                () -> assertEquals("workflows/fixture.pmwf", store.pathOf("fixture.pmwf"),
                        "the path names the file below workflows"));
    }

    @Test
    @DisplayName("answers absent for a file the store does not hold")
    void absentFile() {
        var store = new MachineUnitStore(temp);

        var reading = store.read("missing.pmwf", 1024);

        assertInstanceOf(MachineUnitStore.Absent.class, reading, "a missing machine unit is absent");
    }

    @Test
    @DisplayName("refuses a name that leaves the store and a file above the bound")
    void refusesEscapesAndOversize() throws Exception {
        var base = temp.toRealPath();
        var workflows = Files.createDirectories(base.resolve(MachineUnitStore.DIRECTORY));
        Files.writeString(workflows.resolve("large.pmwf"), "x".repeat(64), StandardCharsets.UTF_8);
        var store = new MachineUnitStore(base);

        assertAll(
                () -> assertInstanceOf(MachineUnitStore.Refused.class, store.read("../escape.pmwf", 1024),
                        "a name with a parent segment is refused"),
                () -> assertInstanceOf(MachineUnitStore.Refused.class, store.read("large.pmwf", 10),
                        "a file above the byte bound is refused"));
    }
}
