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
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.TreeStatusPort;
import de.planmarshall.core.spi.TreeStatusPort.TreeStatus;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.ProjectEnrolment.WorkerKind;
import de.planmarshall.runtime.job.JobEvidence.Exited;
import de.planmarshall.runtime.job.JobEvidence.ParseResult;
import de.planmarshall.runtime.job.JobEvidence.WaitStatus;
import de.planmarshall.runtime.job.ProjectScriptPayload.Status;

/**
 * Judges one run of the project script that sets a new tree up (PM-EXEC-4): it composes the input of the script, reads
 * its answer, and asks git before and after the run whether it wrote more than ignored files. The plan would otherwise
 * commit what nobody planned.
 *
 * @since 0.1
 */
final class TreeSetupCheck {

    /** What git found decides the fate like a diagnostic of the run: {@code failed}, row 9. */
    private static final OutcomeDerivation.Outcome WROTE_TOO_MUCH = new OutcomeDerivation.Outcome(Fate.FAILED, 9);

    /** A run that a signal ended which the runtime did not send is a failure of the script: {@code failed}, row 10. */
    private static final OutcomeDerivation.Outcome INTERRUPTED = new OutcomeDerivation.Outcome(Fate.FAILED, 10);

    private final TreeStatusPort status;
    private final Path root;
    private final Path tree;
    private final @Nullable TreeStatus expected;
    private final Runnable changed;
    private final AtomicReference<@Nullable TreeStatus> before = new AtomicReference<>();

    /**
     * @param status   reads the tree
     * @param root     the root of the project's checkout
     * @param tree     the tree the script sets up
     * @param expected what git reported of the tree when nobody had worked there; {@code null} starts no script
     * @param changed  learns that somebody has begun to work there since, which starts no script either
     */
    TreeSetupCheck(TreeStatusPort status, Path root, Path tree, @Nullable TreeStatus expected, Runnable changed) {
        this.status = Objects.requireNonNull(status, "status");
        this.root = Objects.requireNonNull(root, "root");
        this.tree = Objects.requireNonNull(tree, "tree");
        this.expected = expected;
        this.changed = Objects.requireNonNull(changed, "changed");
    }

    /** @return the tree the script sets up */
    Path tree() {
        return tree;
    }

    /**
     * @param job the record of the job
     * @return what the script reads on its standard input
     * @throws UncheckedIOException if git cannot report the tree, or if somebody changed it since; the script is then
     *                              not started, because its failure would remove what they wrote
     */
    byte[] input(JobRecord job) {
        TreeStatus found;
        try {
            found = status.read(tree);
            if (!found.equals(expected)) {
                changed.run();
                throw new IOException("somebody works in " + tree);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The working tree of %s cannot be read".formatted(job.jobId()), e);
        }
        before.set(found);
        var scope = job.scope();
        return ProjectScriptPayload.write(ProjectScriptPayload.Input.builder().jobId(job.jobId())
                .planId(scope.type() == JobRecord.Scope.Type.PLAN ? scope.id() : null)
                .workerKind(WorkerKind.TREE_SETUP).workspaceRoot(root).worktree(tree)
                .worktreeSha(found.worktreeSha()).build());
    }

    /**
     * @param log      the log of the job
     * @param output   its output
     * @param exitCode its exit code
     * @return what the answer of the script says; a status that contradicts the exit code is no success
     */
    static ParseResult parse(Path log, String output, int exitCode) {
        return ProjectScriptPayload.read(log, output).map(answer -> {
            var contradicts = answer.status() == Status.SUCCEEDED && exitCode != 0
                    || answer.status() == Status.FAILED && exitCode == 0;
            return ParseResult.builder().successMarker(answer.status() == Status.SUCCEEDED)
                    .diagnostics(answer.findings()).contradictingEvidence(false)
                    .selfReportContradiction(contradicts ? new JobRecord.SelfReportContradiction(
                            answer.status().wireName(), (long) exitCode, "exit code " + exitCode) : null)
                    .build();
        }).orElse(ParseResult.NOTHING);
    }

    /**
     * Decides the fate of a run the runtime did not end.
     *
     * @param derived what the outcome table says
     * @param ended   how the process ended
     * @param log     the log of the job, to which every file is added that ends the run
     * @return the outcome of the run
     */
    OutcomeDerivation.Outcome judge(OutcomeDerivation.Outcome derived, WaitStatus ended, Path log) {
        if (!(ended instanceof Exited(var code))) {
            return INTERRUPTED;
        }
        if (code != 0) {
            return derived;
        }
        var problems = problems();
        if (problems.isEmpty()) {
            return derived;
        }
        note(log, problems);
        return WROTE_TOO_MUCH;
    }

    private List<String> problems() {
        var earlier = before.get();
        if (earlier == null) {
            return List.of("tree_setup: the tree was not read before the run");
        }
        TreeStatus now;
        try {
            now = status.read(tree);
        } catch (IOException e) {
            return List.of("tree_setup: the tree cannot be read: " + e.getMessage());
        }
        var problems = new ArrayList<String>();
        added(problems, "changed the tracked file", earlier.changed(), now.changed());
        added(problems, "created a file git does not ignore", earlier.untracked(), now.untracked());
        added(problems, "created a file whose name marks a secret", earlier.secrets(), now.secrets());
        if (problems.isEmpty() && !earlier.worktreeSha().equals(now.worktreeSha())) {
            problems.add("tree_setup: the script changed a file that differed from the commit before");
        }
        return problems;
    }

    private static void added(List<String> problems, String what, List<String> earlier, List<String> now) {
        var known = Set.copyOf(earlier);
        now.stream().filter(path -> !known.contains(path))
                .forEach(path -> problems.add("tree_setup: the script %s: %s".formatted(what, path)));
    }

    private static void note(Path log, List<String> problems) {
        try {
            Files.writeString(log, "\n" + String.join("\n", problems) + "\n", StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("The log cannot name what the script wrote: " + log, e);
        }
    }
}
