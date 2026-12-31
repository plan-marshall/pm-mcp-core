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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A second JVM for the intake-marker tests: it probes a marker or holds its lock, so the tests see the liveness of a
 * marker as another process sees it.
 */
public final class KitIntakeMarkerProcess {

    private KitIntakeMarkerProcess() {
    }

    /**
     * @param args the mode and its path and item
     * @throws Exception if the lock cannot be taken or stdin cannot be read
     */
    public static void main(String[] args) throws Exception {
        if ("probe".equals(args[0])) {
            var live = KitIntakeRecorder.intakeInProgress(Path.of(args[1]), args[2]);
            // The parent process reads this line as the probe's answer; it is no log record.
            // cui-rewrite:disable CuiLoggerStandardsRecipe
            System.out.println(live ? "live" : "stale");
        } else if ("lock".equals(args[0])) {
            try (var channel = FileChannel.open(Path.of(args[1]), StandardOpenOption.READ, StandardOpenOption.WRITE)) {
                channel.lock();
                // The parent process waits for this line before it probes the held lock.
                // cui-rewrite:disable CuiLoggerStandardsRecipe
                System.out.println("locked");
                System.out.flush();
                System.in.read();
            }
        } else {
            throw new IllegalArgumentException("unknown marker process mode: " + args[0]);
        }
    }

    /**
     * @param base   the base directory of the runtime
     * @param itemId the item
     * @return whether another process sees a live intake marker
     */
    static boolean probe(Path base, String itemId) {
        var output = run("probe", base.toString(), itemId);
        return switch (output) {
            case "live" -> true;
            case "stale" -> false;
            default -> throw new IllegalStateException("unexpected marker probe answer: " + output);
        };
    }

    /**
     * Starts another process that holds the marker's exclusive lock until the returned process's input is closed.
     *
     * @param marker the marker file
     * @return the process holding the lock
     */
    static Process lock(Path marker) {
        var process = start("lock", marker.toString());
        var line = readLine(process).orElse(null);
        if (!"locked".equals(line)) {
            process.destroyForcibly();
            throw new IllegalStateException("the marker lock process did not lock: " + line);
        }
        return process;
    }

    private static Optional<String> readLine(Process process) {
        var future = CompletableFuture.supplyAsync(() -> {
            try {
                return Optional.ofNullable(process.inputReader(UTF_8).readLine());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        try {
            return future.get(60, TimeUnit.SECONDS);
        } catch (TimeoutException _) {
            process.destroyForcibly();
            future.cancel(true);
            throw new IllegalStateException("the marker process did not answer in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            future.cancel(true);
            throw new IllegalStateException("interrupted while waiting for the marker process answer", e);
        } catch (ExecutionException e) {
            process.destroyForcibly();
            throw new IllegalStateException("the marker process answer could not be read", e.getCause());
        }
    }

    /**
     * Lets the lock-holding process end and waits for it.
     *
     * @param process the process returned by {@link #lock(Path)}
     */
    static void unlock(Process process) {
        try {
            process.getOutputStream().close();
            if (!process.waitFor(Duration.ofMinutes(1))) {
                process.destroyForcibly();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IllegalStateException("interrupted while waiting for the marker lock process", e);
        }
    }

    private static String run(String... args) {
        var process = start(args);
        try {
            if (!process.waitFor(Duration.ofMinutes(1))) {
                process.destroyForcibly();
                throw new IllegalStateException("the marker process did not end in time");
            }
            return new String(process.getInputStream().readAllBytes(), UTF_8).trim();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IllegalStateException("interrupted while waiting for the marker process", e);
        }
    }

    private static Process start(String... args) {
        var command = new ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add(KitIntakeMarkerProcess.class.getName());
        command.addAll(List.of(args));
        try {
            return new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new UncheckedIOException("the marker process cannot be started", e);
        }
    }
}
