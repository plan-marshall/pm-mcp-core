/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Runs the confinement self-check of {@code pm-exec} once per runtime start (PM-SEC-5, Job Runtime § Confinement
 * Self-Check): the launcher's {@code --self-check} mode under a worker's confinement, with a fixture read set and write
 * set below the runtime's own {@code run/self-check/} directory, which this class creates and removes.
 * <p>
 * The launcher answers one JSON line with one result per check, which {@link SelfCheckResult#parse(String)} reads. The
 * check runs once with the fixed budget of a probe and is never retried by itself; a launcher that writes no line, exits
 * non-zero, or outlives the budget is a failed run, and the caller treats every mechanism as absent. The mode itself is
 * owed in {@code pm-exec} ({@code exec-hardening} of {@code pm-mcp-clients}); this class is the runtime's port over it.
 * <p>
 * Specification: {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Confinement Self-Check).
 *
 * @since 0.1
 */
public final class ConfinementSelfCheck {

    /** The launcher mode of the self-check, the only command the mode accepts. */
    public static final String MODE = "--self-check";

    /** The fixed probe key under which the self-check's budget is drawn. */
    public static final String BUDGET_KEY = ProbeBudget.SELF_CHECK_KEY;

    /** The fixed budget of one probe (Timeouts &amp; Budgets Specification, Job Budgets, probe budget). */
    private static final Duration DEFAULT_BUDGET = Duration.ofSeconds(ProbeBudget.selfCheck().seconds());

    /** How long a forcibly destroyed self-check may take to end before its directory is removed. */
    private static final Duration GRACE = Duration.ofSeconds(5);

    private final PmExecLauncher launcher;
    private final Duration budget;

    /**
     * @param launcher the launcher the self-check starts
     * @throws NullPointerException if the launcher is {@code null}
     */
    public ConfinementSelfCheck(PmExecLauncher launcher) {
        this(launcher, DEFAULT_BUDGET);
    }

    ConfinementSelfCheck(PmExecLauncher launcher, Duration budget) {
        this.launcher = Objects.requireNonNull(launcher, "launcher");
        this.budget = Objects.requireNonNull(budget, "budget");
    }

    /**
     * Runs the self-check with its fixture sets below the runtime's own {@code run/self-check/} directory.
     *
     * @param runDirectory the runtime's run directory; the self-check directory is created and removed below it
     * @param confinement  the confinement the check runs under, its fixture sets included
     * @param environment  the complete environment of the check; nothing of the runtime's own environment is added
     * @return what the check established
     * @throws IOException if the launcher cannot be started, writes no line, exits non-zero or outlives its budget
     */
    public SelfCheckResult run(Path runDirectory, JobConfinement confinement, Map<String, String> environment)
            throws IOException {
        Objects.requireNonNull(runDirectory, "runDirectory");
        Objects.requireNonNull(confinement, "confinement");
        Objects.requireNonNull(environment, "environment");
        var directory = runDirectory.resolve("self-check");
        remove(directory);
        var log = directory.resolve("self-check.log");
        try {
            Files.createDirectories(directory.resolve("write"));
            Files.createDirectories(directory.resolve("read"));
            writeFixtures(directory);
            return runIn(directory, log, confinement, environment);
        } finally {
            remove(directory);
        }
    }

    private SelfCheckResult runIn(Path directory, Path log, JobConfinement confinement, Map<String, String> environment)
            throws IOException {
        var command = new ArrayList<String>();
        command.add(launcher.launcher().toString());
        command.add(MODE);
        command.addAll(confinement.launcherArguments());
        var builder = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().clear();
        builder.environment().putAll(environment);
        var process = builder.start();
        try {
            if (!process.waitFor(Duration.of(budget.toMillis(), TimeUnit.MILLISECONDS.toChronoUnit()))) {
                process.destroyForcibly();
                process.waitFor(Duration.of(GRACE.toMillis(), TimeUnit.MILLISECONDS.toChronoUnit()));
                throw new IOException("The confinement self-check outlived its budget of " + budget);
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("The confinement self-check was interrupted", e);
        }
        if (process.exitValue() != 0) {
            throw new IOException("The confinement self-check exited " + process.exitValue());
        }
        return SelfCheckResult.parse(firstLine(log));
    }

    /**
     * Writes the stand-in fixture paths the two git-metadata and withheld-file pairs need: a repository directory with
     * a {@code .git} directory, a linked worktree's {@code .git} link file and a work file beside them, and a withheld
     * file beside one the worker may read (Job Runtime § Confinement Self-Check); the paths have Git's shape and are
     * not a live Git repository.
     */
    private static void writeFixtures(Path directory) throws IOException {
        var repository = directory.resolve("git-metadata/repository");
        Files.createDirectories(repository.resolve(".git/hooks"));
        Files.writeString(repository.resolve(".git/config"), "[core]\n");
        Files.writeString(repository.resolve("work.txt"), "fixture work file\n");
        var worktree = directory.resolve("git-metadata/worktree");
        Files.createDirectories(worktree);
        Files.writeString(worktree.resolve(".git"), "gitdir: ../repository/.git/worktrees/worktree\n");
        Files.writeString(worktree.resolve("work.txt"), "fixture worktree file\n");
        var withheld = directory.resolve("withheld");
        Files.createDirectories(withheld);
        Files.writeString(withheld.resolve("secret.txt"), "fixture withheld file\n");
        Files.writeString(withheld.resolve("beside.txt"), "fixture file beside the withheld one\n");
    }

    private static String firstLine(Path log) throws IOException {
        var text = Files.readString(log, StandardCharsets.UTF_8);
        var end = text.indexOf('\n');
        if (end < 0) {
            if (text.isEmpty()) {
                throw new IOException("The confinement self-check wrote no line");
            }
            return text;
        }
        if (!text.substring(end + 1).isEmpty()) {
            throw new IOException("The confinement self-check wrote more than one line");
        }
        return text.substring(0, end);
    }

    private static void remove(Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (var entries = Files.walk(directory)) {
            entries.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException _) {
                    // best effort
                }
            });
        } catch (IOException _) {
            // best effort: the directory lies below the runtime's own run directory
        }
    }
}
