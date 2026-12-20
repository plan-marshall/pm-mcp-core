/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.store.MachineUnitStore;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.log.WorkflowLogMessages.INFO;
import de.planmarshall.workflow.log.WorkflowLogMessages.WARN;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The loader of the machine-level units ({@code <PM_MCP_BASE>/workflows/}): an absent file is no finding, a present
 * valid file loads with the MACHINE origin, and an invalid machine unit refuses the load naming file and line.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("MachineUnitLoader")
class MachineUnitLoaderTest {

    @TempDir
    Path temp;

    private Path machineBase;

    private Object seed;

    @BeforeEach
    void setUp() throws IOException {
        seed = UnitFixtures.reseed();
        machineBase = Files.createDirectories(temp.toRealPath().resolve("machine"));
    }

    private MachineUnitLoader loader() {
        return loaderAt(machineBase);
    }

    private static MachineUnitLoader loaderAt(Path base) {
        return new MachineUnitLoader(UnitFixtures.context(), UnitFixtures.defaultUnits(),
                InvariantFixtures.defaultRoster(), UnitFixtures.UNIT_FILES, new MachineUnitStore(base));
    }

    private String personAuthored(String file) {
        return InvariantFixtures.read(file).replace("\nauthor: " + UnitFixtures.DEFAULT_AUTHOR + "\n",
                "\n" + UnitFixtures.projectAuthorLine(seed) + "\n");
    }

    private void write(String file, String text) throws IOException {
        var workflows = Files.createDirectories(machineBase.resolve(MachineUnitStore.DIRECTORY));
        Files.writeString(workflows.resolve(file), text, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("loads a valid machine unit with the MACHINE origin")
    void loadsMachineUnit() throws Exception {
        write(InvariantFixtures.REPLAN_FILE, personAuthored(InvariantFixtures.REPLAN_FILE));

        var result = loader().load();

        assertAll(
                () -> assertTrue(result.isVerified(), "a valid machine unit loads verified"),
                () -> assertTrue(result.units().containsKey("replan"), "the machine unit is loaded"),
                () -> assertEquals(UnitOrigin.MACHINE, result.units().get("replan").origin(),
                        "the machine unit carries the MACHINE origin"),
                () -> assertEquals("workflows/" + InvariantFixtures.REPLAN_FILE,
                        result.units().get("replan").location().resourceName(),
                        "the unit names the file below workflows"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.MACHINE_UNITS_VERIFIED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, "1 units"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, MachineUnitLoader.class));
    }

    @Test
    @DisplayName("defers on an absent machine unit with no finding")
    void absentMachineUnitDefers() {
        var result = loader().load();

        assertAll(
                () -> assertTrue(result.isVerified(), "an absent machine unit is no finding"),
                () -> assertEquals(0, result.units().size(), "an absent machine unit loads no unit"));
    }

    @Test
    @DisplayName("refuses an invalid machine unit naming file and line, and falls back to no level")
    void invalidMachineUnitRefused() throws Exception {
        var text = UnitFixtures.UNPARSABLE.apply(personAuthored(InvariantFixtures.REPLAN_FILE));
        write(InvariantFixtures.REPLAN_FILE, text);

        var result = loader().load();
        var refusal = result.refusal().orElseThrow();
        var compiled = UnitFixtures.defaultUnits();
        var project = UnitLoadResult.verified(Map.of());
        var refusedLoad = assertInstanceOf(UnitResolver.Refused.class,
                UnitResolver.of(compiled, result, project),
                "a refused machine load is a typed refusal");

        assertAll(
                () -> assertFalse(result.isVerified(), "an invalid machine unit refuses the load"),
                () -> assertEquals(0, result.units().size(), "a refused machine unit loads no unit"),
                () -> assertTrue(result.refusal().isPresent(), "the refusal is a value for the lifecycle"),
                () -> assertEquals("workflows/" + InvariantFixtures.REPLAN_FILE,
                        refusal.file(), "the refusal names the machine file"),
                () -> assertEquals(15, refusal.line(),
                        "the refusal names the line of the invalid unit"),
                () -> assertEquals(UnitFinding.Kind.PARSE, result.findings().getFirst().kind(),
                        "the parser refusal is the first finding"),
                () -> assertEquals(UnitResolver.Level.MACHINE, refusedLoad.level(),
                        "the typed value names the refused machine level"),
                () -> assertEquals(refusal.file(), refusedLoad.refusal().file(),
                        "the typed value names the refused machine file"),
                () -> assertEquals(refusal.line(), refusedLoad.refusal().line(),
                        "the typed value names the line of the refusal"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.MACHINE_UNIT_REFUSED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, refusal.file()),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO, MachineUnitLoader.class));
    }

    @Test
    @DisplayName("refuses a machine unit naming the reserved author as a machine unit")
    void reservedAuthorRefused() throws Exception {
        write(InvariantFixtures.REPLAN_FILE, InvariantFixtures.read(InvariantFixtures.REPLAN_FILE));

        var result = loader().load();
        var finding = result.findings().stream()
                .filter(item -> UnitFinding.AUTHOR_RESERVED.equals(item.code())).findFirst().orElseThrow();

        assertAll(
                () -> assertFalse(result.isVerified(), "the reserved machine author refuses the load"),
                () -> assertTrue(finding.message().contains("machine unit"),
                        "the finding names the machine level"),
                () -> assertTrue(finding.message().contains(UnitFixtures.DEFAULT_AUTHOR),
                        "the finding names the reserved author"));
    }

    @Test
    @DisplayName("refuses a symbolic-link machine unit as a confinement finding")
    void symbolicLinkRefused() throws Exception {
        var workflows = Files.createDirectories(machineBase.resolve(MachineUnitStore.DIRECTORY));
        var outside = Files.writeString(machineBase.resolve("outside.pmwf"), "outside", StandardCharsets.UTF_8);
        Files.createSymbolicLink(workflows.resolve(InvariantFixtures.REPLAN_FILE), outside);

        var result = loader().load();

        assertAll(
                () -> assertFalse(result.isVerified(), "a linked machine unit refuses the load"),
                () -> assertTrue(result.findings().stream().anyMatch(finding ->
                                finding.kind() == UnitFinding.Kind.CONFINEMENT
                                        && "path_traversal_rejected".equals(finding.code())),
                        "the linked machine unit is a confinement finding"));
    }

    @Test
    @DisplayName("maps a non-regular, oversized and non-UTF-8 machine unit to their own kinds")
    void mapsStoreRefusalKinds() throws Exception {
        var nonRegularBase = Files.createDirectories(temp.resolve("non-regular-machine"));
        Files.createDirectories(nonRegularBase.resolve(MachineUnitStore.DIRECTORY).resolve(InvariantFixtures.REPLAN_FILE));
        var tooLargeBase = Files.createDirectories(temp.resolve("too-large-machine"));
        var tooLargeWorkflows = Files.createDirectories(tooLargeBase.resolve(MachineUnitStore.DIRECTORY));
        Files.writeString(tooLargeWorkflows.resolve(InvariantFixtures.REPLAN_FILE),
                "a".repeat(ProjectUnitLoader.MAX_UNIT_FILE_BYTES + 1), StandardCharsets.UTF_8);
        var notUtf8Base = Files.createDirectories(temp.resolve("not-utf8-machine"));
        var notUtf8Workflows = Files.createDirectories(notUtf8Base.resolve(MachineUnitStore.DIRECTORY));
        Files.write(notUtf8Workflows.resolve(InvariantFixtures.REPLAN_FILE), new byte[]{(byte) 0xFF});

        var nonRegular = loaderAt(nonRegularBase).load().findings().getFirst();
        var tooLarge = loaderAt(tooLargeBase).load().findings().getFirst();
        var notUtf8 = loaderAt(notUtf8Base).load().findings().getFirst();

        assertAll(
                () -> assertEquals(UnitFinding.Kind.NOT_REGULAR, nonRegular.kind(),
                        "a directory unit is a NOT_REGULAR finding"),
                () -> assertEquals(UnitFinding.UNIT_UNREADABLE, nonRegular.code(),
                        "a non-regular unit refuses the load as unreadable"),
                () -> assertEquals(UnitFinding.Kind.TOO_LARGE, tooLarge.kind(),
                        "an oversized unit is a TOO_LARGE finding"),
                () -> assertEquals(UnitFinding.UNIT_TOO_LARGE, tooLarge.code(),
                        "an oversized unit refuses with unit_too_large"),
                () -> assertEquals(UnitFinding.Kind.UNREADABLE, notUtf8.kind(),
                        "invalid UTF-8 is an UNREADABLE finding"),
                () -> assertEquals(UnitFinding.UNIT_UNREADABLE, notUtf8.code(),
                        "invalid UTF-8 refuses as unreadable"));
    }
}
