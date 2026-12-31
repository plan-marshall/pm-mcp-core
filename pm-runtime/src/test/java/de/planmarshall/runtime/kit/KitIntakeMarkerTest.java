/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The intake-in-progress marker: a marker of the current process is live, a marker of an ended process or an empty or
 * missing marker is not (Kits § Intake; ADR runtime-kit/021).
 */
@EnableGeneratorController
@DisplayName("Kit intake marker")
class KitIntakeMarkerTest {

    @TempDir
    Path base;

    private static final String ITEM = "skill-item";

    private Path marker() {
        return KitIntakeRecorder.inProgressMarker(base, ITEM);
    }

    private void writeMarker(String content) throws IOException {
        Files.createDirectories(marker().getParent());
        Files.createDirectories(KitIntakeRecorder.area(base, "intake"));
        Files.writeString(marker(), content);
    }

    private static String liveContent() {
        var started = ProcessHandle.current().info().startInstant().map(Object::toString).orElse("-");
        return ProcessHandle.current().pid() + "\n" + started + "\nintake";
    }

    @Test
    @DisplayName("a marker of another live process is live")
    void anotherLiveProcessIsLive() throws Exception {
        var live = ProcessHandle.current().parent().orElseThrow();
        var started = live.info().startInstant().map(Object::toString).orElse("-");
        writeMarker(live.pid() + "\n" + started + "\nintake");

        assertTrue(KitIntakeRecorder.intakeInProgress(base, ITEM), "the live foreign pid is an intake in progress");
    }

    @Test
    @DisplayName("a marker of the current process outside a confirmation is not live")
    void currentProcessOutsideConfirmationIsNotLive() throws Exception {
        writeMarker(liveContent());

        assertFalse(KitIntakeRecorder.intakeInProgress(base, ITEM),
                "a current-process marker without confirmation is stale");
    }

    @Test
    @DisplayName("a marker whose intake area is missing is not live")
    void missingIntakeAreaIsNotLive() throws Exception {
        writeMarker(liveContent());
        KitIntakeRecorder.delete(KitIntakeRecorder.area(base, "intake"));

        assertFalse(KitIntakeRecorder.intakeInProgress(base, ITEM), "the missing intake area leaves no live window");
    }

    @Test
    @DisplayName("a marker of an ended process, another start instant, an empty marker and a missing marker are not live")
    void staleAndEmptyAreNotLive() throws Exception {
        writeMarker("999999999\n-\nintake");
        var ended = KitIntakeRecorder.intakeInProgress(base, ITEM);
        writeMarker(ProcessHandle.current().pid() + "\n1970-01-01T00:00:00Z\nintake");
        var reusedPid = KitIntakeRecorder.intakeInProgress(base, ITEM);
        writeMarker("");
        var empty = KitIntakeRecorder.intakeInProgress(base, ITEM);
        Files.delete(marker());

        assertAll("the stale markers",
                () -> assertFalse(ended, "an ended pid is no live intake"),
                () -> assertFalse(reusedPid, "another start instant of the pid is no live intake"),
                () -> assertFalse(empty, "an empty marker is no live intake"),
                () -> assertFalse(KitIntakeRecorder.intakeInProgress(base, ITEM), "a missing marker is no intake"));
    }
}
