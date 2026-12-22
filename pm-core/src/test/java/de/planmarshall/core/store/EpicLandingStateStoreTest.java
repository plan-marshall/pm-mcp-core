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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.spi.EpicLandingPort.LandingAttempt;
import de.planmarshall.core.store.EpicLandingState.OpenPullRequest;
import de.planmarshall.core.store.EpicLandingState.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The landing-state record's store: the state that survives a restart through the project's machine store, the
 * same-head block of a failed landing until a new head or a retry, and the strict refusal of an unreadable document.
 */
@EnableGeneratorController
@DisplayName("Epic landing state store")
class EpicLandingStateStoreTest {

    @TempDir
    Path temp;

    private String projectId;
    private Path base;
    private Path projectStore;
    private RecordingLockManager locks;
    private EpicLandingStateStore store;
    private Instant now;

    @BeforeEach
    void createStore() throws IOException {
        projectId = "project-" + CoreGenerators.lowerCaseWords(4, 12).next();
        base = temp.resolve("base");
        projectStore = temp.resolve("project-store");
        Files.createDirectories(base);
        Files.createDirectories(projectStore);
        locks = new RecordingLockManager();
        now = Instant.parse("2026-12-18T12:00:00Z");
        store = new EpicLandingStateStore(new AtomicStoreFile(
                projectStore.resolve(EpicLandingStateStore.FILE_NAME), LockKey.epicsWorktree(base, projectId)), locks);
    }

    private static String head() {
        return "%040x".formatted(Generators.longs().next());
    }

    private EpicLandingState state(String head, Outcome outcome, String cause, boolean retried) {
        return new EpicLandingState(EpicLandingState.FORMAT_VERSION, head, outcome, cause,
                new OpenPullRequest(42, head, "pm-mcp/epics"), retried, now);
    }

    @Test
    @DisplayName("an absent state reads as empty")
    void absentStateReadsEmpty() {
        assertTrue(store.read().isEmpty(), "an absent landing state reads empty");
    }

    @Test
    @DisplayName("a written state round-trips across a restarted store and still blocks its head")
    void writtenStateRoundTripsAcrossRestart() {
        var state = state(head(), Outcome.FAILED, "timed_out", false);

        var written = store.write(state);
        var restarted = new EpicLandingStateStore(new AtomicStoreFile(
                        projectStore.resolve(EpicLandingStateStore.FILE_NAME), LockKey.epicsWorktree(base, projectId)),
                new RecordingLockManager());
        var read = restarted.read().orElseThrow();

        assertAll("the round-tripped state",
                () -> assertEquals(state, written, "the write returns the state it wrote"),
                () -> assertTrue(Files.exists(projectStore.resolve(EpicLandingStateStore.FILE_NAME)),
                        "the state lies in the project machine store"),
                () -> assertEquals(state, read, "the state survives a restarted store"),
                () -> assertFalse(read.allowsLandingOn(state.head()),
                        "the restarted failed state blocks its head"),
                () -> assertEquals(new LandingAttempt(state.head(), true), read.attempt(),
                        "the restarted state maps to a failed attempt"));
    }

    @Test
    @DisplayName("a failed landing blocks the same head until a new head or a retry is recorded")
    void failedLandingBlocksSameHeadUntilRetryOrNewHead() {
        var failed = state(head(), Outcome.FAILED, "timed_out", false);
        var retried = failed.retried(now);

        assertAll("the same-head block",
                () -> assertFalse(failed.allowsLandingOn(failed.head()),
                        "a failed landing blocks the same head"),
                () -> assertTrue(failed.allowsLandingOn(head()), "a new head is allowed"),
                () -> assertTrue(retried.allowsLandingOn(failed.head()), "a retry allows the same head"),
                () -> assertEquals(new LandingAttempt(retried.head(), false), retried.attempt(),
                        "the retried state no longer blocks the same head"),
                () -> assertTrue(state(failed.head(), Outcome.LANDED, null, false)
                        .allowsLandingOn(failed.head()), "a landed state leaves the next landing open"));
    }

    @Test
    @DisplayName("the store requires the epics-worktree lock and writes in one transaction")
    void storeRequiresTheEpicsWorktreeLock() {
        var wrong = new AtomicStoreFile(projectStore.resolve(EpicLandingStateStore.FILE_NAME),
                LockKey.workspace(base, projectId));
        assertAll("the store lock",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicLandingStateStore(wrong, locks),
                        "a non epics-worktree lock is refused"));
        store.write(state(head(), Outcome.LANDED, null, false));
        assertEquals(1, locks.transactions(), "the write runs in one transaction");
    }

    @Test
    @DisplayName("an unreadable state document is refused and is never read as absent")
    void unreadableDocumentRefused() throws Exception {
        Files.writeString(projectStore.resolve(EpicLandingStateStore.FILE_NAME), "not a record\n",
                StandardCharsets.UTF_8);

        assertThrows(StoreRefusal.class, store::read, "the unreadable state is refused");
    }

    @Test
    @DisplayName("the state record refuses a failed landing without a cause and a landed one with a cause")
    void stateRecordRefusesInconsistentOutcomes() {
        var failedWithoutCause = assertThrows(IllegalArgumentException.class, this::invalidFailedLanding,
                "a failed landing names its cause");
        var landedWithCause = assertThrows(IllegalArgumentException.class, this::invalidLandedLanding,
                "a landed state carries no cause");

        assertAll("the state record",
                () -> assertTrue(failedWithoutCause.getMessage().contains("cause"),
                        "the failed refusal names the cause"),
                () -> assertTrue(landedWithCause.getMessage().contains("cause"),
                        "the landed refusal names the cause"));
    }

    private EpicLandingState invalidFailedLanding() {
        return EpicLandingState.builder().formatVersion(EpicLandingState.FORMAT_VERSION).head(head())
                .outcome(Outcome.FAILED).cause(null).retried(false).updatedAt(now).build();
    }

    private EpicLandingState invalidLandedLanding() {
        return EpicLandingState.builder().formatVersion(EpicLandingState.FORMAT_VERSION).head(head())
                .outcome(Outcome.LANDED).cause("timed_out").retried(false).updatedAt(now).build();
    }
}
