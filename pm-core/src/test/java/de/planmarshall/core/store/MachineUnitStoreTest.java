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
        var escape = assertInstanceOf(MachineUnitStore.Refused.class, store.read("../escape.pmwf", 1024),
                "a name with a parent segment is refused");
        var large = assertInstanceOf(MachineUnitStore.Refused.class, store.read("large.pmwf", 10),
                "a file above the byte bound is refused");

        assertAll(
                () -> assertEquals(MachineUnitStore.Refused.Kind.INVALID_NAME, escape.kind(),
                        "the parent segment is an invalid name refusal"),
                () -> assertEquals(MachineUnitStore.Refused.Kind.TOO_LARGE, large.kind(),
                        "the oversized file is a too-large refusal"));
    }

    @Test
    @DisplayName("refuses symbolic links at the directory and at the unit file")
    void refusesSymbolicLinks() throws Exception {
        var base = temp.toRealPath();
        var workflows = Files.createDirectories(base.resolve(MachineUnitStore.DIRECTORY));
        var outside = Files.writeString(temp.toRealPath().resolve("outside.pmwf"), "outside", StandardCharsets.UTF_8);
        Files.createSymbolicLink(workflows.resolve("linked.pmwf"), outside);
        var linkedBase = Files.createDirectories(base.resolve("linked-base"));
        Files.createSymbolicLink(linkedBase.resolve(MachineUnitStore.DIRECTORY), workflows);
        var fileRefusal = assertInstanceOf(MachineUnitStore.Refused.class,
                new MachineUnitStore(base).read("linked.pmwf", 1024), "a linked unit file is refused");
        var directoryRefusal = assertInstanceOf(MachineUnitStore.Refused.class,
                new MachineUnitStore(linkedBase).read("fixture.pmwf", 1024), "a linked directory is refused");

        assertAll(
                () -> assertEquals(MachineUnitStore.Refused.Kind.SYMBOLIC_LINK, fileRefusal.kind(),
                        "the linked unit file carries the symbolic-link kind"),
                () -> assertEquals(MachineUnitStore.Refused.Kind.SYMBOLIC_LINK, directoryRefusal.kind(),
                        "the linked directory carries the symbolic-link kind"));
    }
}
