/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.runtime.metrics.MachineStoreSize.Size;

/**
 * The disk use of the machine store (Runtime Lifecycle § The Runtime's Metrics): the measurement sums the store's files
 * and records the instant, the port answers the last measurement, and a store that cannot be read answers
 * {@code unavailable}, never zero, while the last measurement stays as it was.
 */
@EnableGeneratorController
@DisplayName("Disk use")
class DiskUseTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z");

    @TempDir
    Path base;

    private static String payload() {
        return Generators.letterStrings(3, 40).next();
    }

    @Test
    @DisplayName("measures the machine store and records the instant, keeping the last measurement")
    void measuresAndKeepsTheLast() throws Exception {
        var diskUse = new DiskUse(base, Clock.fixed(NOW, ZoneOffset.UTC));
        var machine = Files.createDirectories(base.resolve("machine"));
        var payload = payload();
        Files.writeString(machine.resolve("state.json"), payload);
        var expectedSize = (long) payload.getBytes(StandardCharsets.UTF_8).length;

        var first = diskUse.measure();

        assertAll(
                () -> assertEquals(expectedSize, first.orElseThrow().bytes(), "the size sums the store's files"),
                () -> assertEquals(NOW, first.orElseThrow().measuredAt(), "the measurement should carry its instant"),
                () -> assertEquals(first, diskUse.last(), "the last measurement should be the one just taken"),
                () -> assertEquals(first.map(Size::measuredAt), diskUse.measuredAt(),
                        "the instant should be reportable"));
    }

    @Test
    @DisplayName("an absent store measures zero, and the measurement is recorded")
    void absentStore() {
        var diskUse = new DiskUse(base, Clock.fixed(NOW, ZoneOffset.UTC));

        var measured = diskUse.measure();

        assertAll(
                () -> assertEquals(0L, measured.orElseThrow().bytes(), "an absent store should measure zero"),
                () -> assertTrue(diskUse.last().isPresent(), "the zero should be recorded"));
    }

    @Test
    @DisplayName("a symlinked machine directory answers unavailable, never zero")
    @EnabledOnOs({OS.LINUX,
            OS.MAC})
    void symlinkedStore() throws Exception {
        var diskUse = new DiskUse(base, Clock.fixed(NOW, ZoneOffset.UTC));
        var outside = Files.createDirectories(base.resolve("outside"));
        Files.writeString(outside.resolve("state.json"), payload());
        Files.createSymbolicLink(base.resolve("machine"), outside);

        var measured = diskUse.measure();

        assertAll("a symlinked machine directory",
                () -> assertTrue(measured.isEmpty(), "a symlinked store answers unavailable"),
                () -> assertTrue(diskUse.last().isEmpty(), "no zero measurement is recorded"));
    }

    @Test
    @DisplayName("an unreadable parent of the machine store answers unavailable, never zero")
    void unreadableParent() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "the refusal needs POSIX permissions");
        var diskUse = new DiskUse(base.resolve("locked"), Clock.fixed(NOW, ZoneOffset.UTC));
        var machine = Files.createDirectories(base.resolve("locked").resolve("machine"));
        Files.writeString(machine.resolve("state.json"), payload());
        var locked = base.resolve("locked");
        Files.setPosixFilePermissions(locked, Set.<PosixFilePermission>of());
        assumeTrue(!Files.isExecutable(locked), "a privileged user still enters the directory");
        try {
            var measured = diskUse.measure();

            assertAll("an unreadable parent",
                    () -> assertTrue(measured.isEmpty(), "an unreadable parent answers unavailable"),
                    () -> assertTrue(diskUse.last().isEmpty(), "no zero measurement is recorded"));
        } finally {
            Files.setPosixFilePermissions(locked, Set.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        }
    }

    @Test
    @DisplayName("a store that cannot be read answers unavailable, never zero, and the last measurement stays")
    void unreadableStore() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "the refusal needs POSIX permissions");
        var diskUse = new DiskUse(base, Clock.fixed(NOW, ZoneOffset.UTC));
        var machine = Files.createDirectories(base.resolve("machine"));
        Files.writeString(machine.resolve("state.json"), payload());
        var measured = diskUse.measure();
        var blocked = Files.createDirectories(machine.resolve("blocked"));
        Files.setPosixFilePermissions(blocked, Set.<PosixFilePermission>of());
        assumeTrue(!Files.isExecutable(blocked), "a privileged user still enters the directory");

        try {
            var unavailable = diskUse.measure();

            assertAll(
                    () -> assertTrue(measured.isPresent(), "the readable store is measured first"),
                    () -> assertTrue(unavailable.isEmpty(), "an unreadable store answers unavailable"),
                    () -> assertEquals(measured, diskUse.last(), "the last measurement stays as it was"));
        } finally {
            Files.setPosixFilePermissions(blocked, Set.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        }
    }
}
