/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;

/**
 * The realized-footprint capture over the one worktree-read port (Store Schemas § Three-Way File Footprint
 * Reconciliation; Phase Workflows § Realized Footprint Capture).
 * <p>
 * {@code realized_files} is the union of {@code git diff --name-status -M <base_ref>...HEAD} and {@code git status
 * --porcelain=v1 -z}; a rename or copy contributes both its paths and a pair in {@code realized_renames}. The size is
 * parsed by {@link ChangeSize#fromNumstat(String, String)} and written into the typed {@code realized_state}, with
 * {@code base_ref} and {@code base_commits_behind}. The state is {@code measured} only when every read succeeded from
 * the plan's own worktree; a failed read or malformed read output is a {@link Failed} and never a measured capture. A
 * worktree not yet materialised is {@link #unresolvedPending()}, never another tree's empty set.
 *
 * @since 0.1
 */
@UtilityClass
public final class FootprintCapture {

    private static final Pattern FULL_SHA = Pattern.compile("^[0-9a-f]{40}$");

    /**
     * One captured realized footprint.
     *
     * @param realizedFiles   the realized paths
     * @param realizedRenames the rename pairs
     * @param realizedState   the realized state with its size
     * @since 0.1
     */
    public record Capture(List<String> realizedFiles, List<RealizedRename> realizedRenames,
    RealizedState realizedState) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Capture {
            realizedFiles = List.copyOf(Objects.requireNonNull(realizedFiles, "realizedFiles"));
            realizedRenames = List.copyOf(Objects.requireNonNull(realizedRenames, "realizedRenames"));
            Objects.requireNonNull(realizedState, "realizedState");
        }
    }

    /** The result of a capture: a measured capture or a failure. */
    public sealed interface Outcome permits Captured, Failed {
    }

    /**
     * The measured capture.
     *
     * @param capture the capture
     * @since 0.1
     */
    public record Captured(Capture capture) implements Outcome {

        /**
         * @throws NullPointerException if the capture is {@code null}
         */
        public Captured {
            Objects.requireNonNull(capture, "capture");
        }
    }

    /**
     * The capture failed; a failed read is never a measured state.
     *
     * @param reason why the capture failed
     * @since 0.1
     */
    public record Failed(String reason) implements Outcome {

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        public Failed {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Captures the realized footprint from the plan's own worktree through the port.
     *
     * @param git         the worktree-read port of the plan's own worktree
     * @param baseBranch  the base branch
     * @param head        the commit the capture measured
     * @param capturedAt  when the capture was taken
     * @return the measured capture or the failure
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Outcome capture(WorktreeGitRead git, String baseBranch, String head, Instant capturedAt) {
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(capturedAt, "capturedAt");
        if (!FULL_SHA.matcher(head).matches()) {
            return new Failed("head_invalid: not a full commit name");
        }
        var mergeBaseResult = git.mergeBase(baseBranch);
        if (mergeBaseResult.failed()) {
            return new Failed("merge_base_failed: " + mergeBaseResult.failure());
        }
        var baseRef = mergeBaseResult.value();
        if (!FULL_SHA.matcher(baseRef).matches()) {
            return new Failed("base_ref_invalid: not a full commit name");
        }
        var behindResult = git.commitsBehind(baseBranch);
        if (behindResult.failed()) {
            return new Failed("base_commits_behind_failed: " + behindResult.failure());
        }
        if (behindResult.value() < 0) {
            return new Failed("base_commits_behind_invalid: negative commit count");
        }
        var diffResult = git.diffNameStatus(baseRef);
        if (diffResult.failed()) {
            return new Failed("diff_name_status_failed: " + diffResult.failure());
        }
        var statusResult = git.statusPorcelain();
        if (statusResult.failed()) {
            return new Failed("status_porcelain_failed: " + statusResult.failure());
        }
        var numstatResult = git.diffNumstat(baseRef);
        if (numstatResult.failed()) {
            return new Failed("diff_numstat_failed: " + numstatResult.failure());
        }
        var realizedFiles = new LinkedHashSet<String>();
        var realizedRenames = new ArrayList<RealizedRename>();
        for (var entry : diffResult.value()) {
            addDiffEntry(entry, realizedFiles, realizedRenames);
        }
        final List<StatusEntry> statuses;
        try {
            statuses = parsePorcelain(statusResult.value());
        } catch (IllegalArgumentException e) {
            return new Failed("status_porcelain_unparseable: " + e.getMessage());
        }
        for (var status : statuses) {
            realizedFiles.add(status.path());
            if (status.originalPath() != null) {
                realizedFiles.add(status.originalPath());
                addRename(realizedRenames, status.originalPath(), status.path());
            }
        }
        final ChangeSize size;
        try {
            size = ChangeSize.fromNumstat(numstatResult.value(), head);
        } catch (IllegalArgumentException | ArithmeticException e) {
            return new Failed("numstat_unparseable: " + e.getMessage());
        }
        var state = size.applyTo(RealizedState.builder()
                .state(State.MEASURED)
                .baseRef(baseRef)
                .baseCommitsBehind(behindResult.value())
                .capturedAt(capturedAt)
                .build());
        return new Captured(new Capture(new ArrayList<>(realizedFiles), realizedRenames, state));
    }

    /**
     * Lists the paths of the worktree changed since the base: the union of the committed diff against the merge base
     * and the porcelain status, a rename contributing both of its paths. It is the path set of a task snapshot
     * (PM-IMPL-7) and reads nothing a capture does not read.
     *
     * @param git        the worktree-read port of the plan's own worktree
     * @param baseBranch the base branch
     * @return the changed paths in the order they were met, each once, or the failure of the read that failed
     * @throws NullPointerException if an argument is {@code null}
     */
    public static WorktreeGitRead.Result<List<String>> changedPaths(WorktreeGitRead git, String baseBranch) {
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(baseBranch, "baseBranch");
        var mergeBaseResult = git.mergeBase(baseBranch);
        if (mergeBaseResult.failed()) {
            return WorktreeGitRead.Result.failed("merge_base_failed: " + mergeBaseResult.failure());
        }
        var baseRef = mergeBaseResult.value();
        if (!FULL_SHA.matcher(baseRef).matches()) {
            return WorktreeGitRead.Result.failed("base_ref_invalid: not a full commit name");
        }
        var diffResult = git.diffNameStatus(baseRef);
        if (diffResult.failed()) {
            return WorktreeGitRead.Result.failed("diff_name_status_failed: " + diffResult.failure());
        }
        var statusResult = git.statusPorcelain();
        if (statusResult.failed()) {
            return WorktreeGitRead.Result.failed("status_porcelain_failed: " + statusResult.failure());
        }
        var paths = new LinkedHashSet<String>();
        for (var entry : diffResult.value()) {
            addDiffEntry(entry, paths, new ArrayList<>());
        }
        final List<StatusEntry> statuses;
        try {
            statuses = parsePorcelain(statusResult.value());
        } catch (IllegalArgumentException e) {
            return WorktreeGitRead.Result.failed("status_porcelain_unparseable: " + e.getMessage());
        }
        for (var status : statuses) {
            paths.add(status.path());
            if (status.originalPath() != null) {
                paths.add(status.originalPath());
            }
        }
        return WorktreeGitRead.Result.of(List.copyOf(paths));
    }

    /**
     * @return the capture of a worktree not yet materialised: no realized files, state {@code unresolved} with cause
     *         {@code pending}
     */
    public static Capture unresolvedPending() {
        return new Capture(List.of(), List.of(), RealizedState.unresolvedPending());
    }

    private static void addDiffEntry(DiffEntry entry, LinkedHashSet<String> realizedFiles,
            List<RealizedRename> realizedRenames) {
        realizedFiles.add(entry.path());
        if (entry.originalPath() != null) {
            realizedFiles.add(entry.originalPath());
            addRename(realizedRenames, entry.originalPath(), entry.path());
        }
    }

    private static void addRename(List<RealizedRename> renames, String from, String to) {
        var rename = new RealizedRename(from, to);
        if (!renames.contains(rename)) {
            renames.add(rename);
        }
    }

    /**
     * Parses the NUL-terminated porcelain v1 output into its entries. For a rename or copy the source path is the
     * next NUL-terminated token.
     */
    private static List<StatusEntry> parsePorcelain(String output) {
        var entries = new ArrayList<StatusEntry>();
        if (output.isEmpty()) {
            return entries;
        }
        if (!output.endsWith("\0")) {
            throw new IllegalArgumentException("The porcelain status is not NUL-terminated");
        }
        var tokens = output.split("\0", -1);
        var index = 0;
        while (index < tokens.length - 1) {
            index = addEntry(entries, tokens, index);
        }
        return entries;
    }

    private static int addEntry(List<StatusEntry> entries, String[] tokens, int index) {
        var token = tokens[index];
        validateToken(token);
        var code = token.substring(0, 2);
        var path = token.substring(3);
        if (code.indexOf('R') >= 0 || code.indexOf('C') >= 0) {
            return addRenameEntry(entries, tokens, index, code, path);
        }
        entries.add(new StatusEntry(code, path, null));
        return index + 1;
    }

    private static void validateToken(String token) {
        if (token.isEmpty()) {
            throw new IllegalArgumentException("The porcelain status holds an empty entry");
        }
        if (token.length() < 4 || token.charAt(2) != ' ') {
            throw new IllegalArgumentException("Not a porcelain v1 entry: " + token);
        }
        var code = token.substring(0, 2);
        if (!validStatus(code)) {
            throw new IllegalArgumentException("Not a porcelain v1 status: " + code);
        }
        if (token.substring(3).isEmpty()) {
            throw new IllegalArgumentException("A porcelain v1 entry names no path: " + token);
        }
    }

    private static int addRenameEntry(List<StatusEntry> entries, String[] tokens, int index, String code,
            String path) {
        if (index + 1 >= tokens.length || tokens[index + 1].isEmpty()) {
            throw new IllegalArgumentException("A porcelain rename carries its source path: " + tokens[index]);
        }
        entries.add(new StatusEntry(code, path, tokens[index + 1]));
        return index + 2;
    }

    private static boolean validStatus(String code) {
        if ("??".equals(code) || "!!".equals(code)) {
            return true;
        }
        var statuses = " MTADRCU";
        return statuses.indexOf(code.charAt(0)) >= 0 && statuses.indexOf(code.charAt(1)) >= 0
                && !"  ".equals(code);
    }

    private record StatusEntry(String code, String path, @Nullable String originalPath) {
    }
}
