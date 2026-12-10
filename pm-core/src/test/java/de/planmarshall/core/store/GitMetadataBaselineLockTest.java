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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The bound of the store's advisory lock (ADR {@code runtime-job/026}): a read-modify-write waits at most the configured
 * time for a lock another process holds and then fails with a named error, so a stalled foreign holder cannot block
 * this runtime without bound.
 * <p>
 * Contract literals that stay: the lock file name, the {@code locked} handshake line of the holder fixture, and the
 * failure's text. The directories are created below the temporary directory.
 */
@DisplayName("Git metadata baseline lock")
class GitMetadataBaselineLockTest {

    /** How long the holder process keeps the lock; long enough for the parent's bound to expire. */
    private static final String HOLD_MILLIS = "20000";

    /** The wait the tested store is given, far below the holder's hold. */
    private static final Duration WAIT = Duration.ofMillis(300);

    @TempDir
    Path base;

    @Test
    @DisplayName("Should fail with a named error when another process holds the lock")
    @SuppressWarnings("java:S2093") // java.lang.Process is not AutoCloseable; the holder is destroyed in the finally
    void shouldFailWhenAnotherProcessHoldsTheLock() throws Exception {
        var directory = Files.createDirectories(base.resolve("store"));
        var holder = new ProcessBuilder(javaCommand(), "-cp", System.getProperty("java.class.path"),
                GitMetadataLockHolder.class.getName(), directory.resolve("baseline.lock").toString(), HOLD_MILLIS)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            var handshake = new BufferedReader(new InputStreamReader(holder.getInputStream(), StandardCharsets.UTF_8))
                    .readLine();
            assertEquals("locked", handshake, "the holder process took the lock");
            var store = new GitMetadataBaselineStore(directory, WAIT);

            var started = System.nanoTime();
            var failure = assertThrows(GitMetadataBaselineStore.LockNotTakenException.class, () -> store.locked(() -> {
            }), "a foreign holder is a named lock-not-taken failure");
            var elapsed = Duration.ofNanos(System.nanoTime() - started);

            assertAll("The bound is the configured wait",
                    () -> assertTrue(failure.getMessage().contains("baseline.lock"),
                            "the failure names the lock file it could not take"),
                    () -> assertTrue(elapsed.compareTo(WAIT.plusSeconds(2)) < 0,
                            "the wait honours the configured bound"));
        } finally {
            holder.destroyForcibly();
            holder.waitFor();
        }
    }

    @Test
    @DisplayName("Should report an interrupted lock wait as a lock not taken")
    @SuppressWarnings("java:S2093") // java.lang.Process is not AutoCloseable; the holder is destroyed in the finally
    void shouldReportAnInterruptedWaitAsLockNotTaken() throws Exception {
        var directory = Files.createDirectories(base.resolve("store"));
        var holder = new ProcessBuilder(javaCommand(), "-cp", System.getProperty("java.class.path"),
                GitMetadataLockHolder.class.getName(), directory.resolve("baseline.lock").toString(), HOLD_MILLIS)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            var handshake = new BufferedReader(new InputStreamReader(holder.getInputStream(), StandardCharsets.UTF_8))
                    .readLine();
            assertEquals("locked", handshake, "the holder process took the lock");
            var store = new GitMetadataBaselineStore(directory, Duration.ofSeconds(5));
            var failure = new AtomicReference<Throwable>();
            var waiter = Thread.ofPlatform().unstarted(() -> {
                Thread.currentThread().interrupt();
                try {
                    store.locked(() -> {
                    });
                } catch (RuntimeException e) {
                    failure.set(e);
                }
            });
            waiter.start();
            waiter.join(Duration.ofSeconds(10).toMillis());

            var thrown = assertInstanceOf(GitMetadataBaselineStore.LockNotTakenException.class, failure.get(),
                    "an interrupted wait is a lock not taken");
            assertTrue(thrown.getMessage().contains("interrupted"), "the failure names the interrupted wait");
        } finally {
            holder.destroyForcibly();
            holder.waitFor();
        }
    }

    private static String javaCommand() {
        return ProcessHandle.current().info().command().orElseThrow();
    }
}
