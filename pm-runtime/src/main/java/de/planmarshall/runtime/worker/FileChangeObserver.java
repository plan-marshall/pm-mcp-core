/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.RoleClass;

/**
 * Compares the worktree the runtime observes itself (Harness Profiles § What a Worker Does, the observed file changes):
 * a take at the start of the attempt and one after every {@code tool_result} entry, one changed path per presence or
 * digest difference, and no entry for a path a harness {@code file_changed} named since the previous take.
 * <p>
 * The comparison is pure over {@link WorkTreeStatus}, so the dedup, the ignored-path property and the no-observation
 * cases are tested without a repository. Ignored paths never reach the observer because the real status reads
 * {@code git status}, which lists no ignored path. Nothing is retried and no timer polls: an observation happens only
 * at the two points the specification names.
 *
 * @since 0.1
 */
public final class FileChangeObserver {

    private final WorkTreeStatus status;
    private final Set<String> harnessReported = new HashSet<>();
    private @Nullable Map<String, Optional<String>> baseline;

    /**
     * @param status the worktree as the observation reads it
     */
    public FileChangeObserver(WorkTreeStatus status) {
        this.status = Objects.requireNonNull(status, "status");
    }

    /**
     * The observation of a worker's worktree, when the worker has one.
     *
     * @param workingDirectory the worker's working directory
     * @param roleClass        the class of the served role
     * @param metadataTrusted  whether the git metadata digest has been compared and still holds; run before every git
     *                         invocation
     * @return the observation, or empty for a {@code zero_tool} role or a directory that is no git work tree
     */
    public static Optional<FileChangeObserver> forWorker(Path workingDirectory, RoleClass roleClass,
            BooleanSupplier metadataTrusted) {
        if (!observes(roleClass, true)) {
            return Optional.empty();
        }
        return GitWorkTreeStatus.forWorkingDirectory(workingDirectory, metadataTrusted)
                .map(FileChangeObserver::new);
    }

    /**
     * @param roleClass    the class of the served role
     * @param gitWorkTree  whether the worker's working directory is a git work tree
     * @return whether a role's worker is observed: never a {@code zero_tool} worker, never without a git work tree
     */
    public static boolean observes(RoleClass roleClass, boolean gitWorkTree) {
        return roleClass != RoleClass.ZERO_TOOL && gitWorkTree;
    }

    /** Takes the attempt's first observation, which is the baseline of every later comparison. */
    void beginAttempt() {
        harnessReported.clear();
        baseline = snapshot();
    }

    /**
     * @param path a path a harness {@code file_changed} entry named, or {@code null} when the entry names none
     */
    void harnessReported(@Nullable String path) {
        if (path != null) {
            harnessReported.add(path);
        }
    }

    /**
     * Takes the observation after a {@code tool_result} entry and returns the paths a runtime {@code file_changed} entry
     * is owed for: every path whose presence or digest differs from the previous take, except one the harness named
     * since that take.
     *
     * @return the changed paths, sorted; empty when no observation can be taken or nothing changed
     */
    List<String> afterToolResult() {
        var previous = baseline;
        var current = snapshot();
        baseline = current;
        if (previous == null || current == null) {
            harnessReported.clear();
            return List.of();
        }
        var changed = new TreeSet<String>();
        var paths = new TreeSet<>(previous.keySet());
        paths.addAll(current.keySet());
        for (var path : paths) {
            if (!Objects.equals(previous.get(path), current.get(path))) {
                changed.add(path);
            }
        }
        changed.removeAll(harnessReported);
        harnessReported.clear();
        return List.copyOf(changed);
    }

    /** Forgets the attempt's baseline, so a successor attempt starts from its own first take. */
    void forget() {
        baseline = null;
        harnessReported.clear();
    }

    private @Nullable Map<String, Optional<String>> snapshot() {
        var lines = status.porcelainLines().orElse(null);
        if (lines == null) {
            return null;
        }
        var snapshot = new TreeMap<String, Optional<String>>();
        for (var line : lines) {
            for (var path : paths(line)) {
                snapshot.put(path, status.digest(path));
            }
        }
        return snapshot;
    }

    /**
     * @param line one porcelain line: the two status columns, a space and the path; a rename or copy names both paths
     * @return the paths the line names
     */
    private static List<String> paths(String line) {
        if (line.length() < 4) {
            return List.of();
        }
        var path = unquote(line.substring(3));
        if ((line.charAt(0) == 'R' || line.charAt(0) == 'C') && path.contains(" -> ")) {
            var parts = path.split(" -> ", 2);
            var paths = new ArrayList<String>(2);
            paths.add(unquote(parts[0]));
            paths.add(unquote(parts[1]));
            return paths;
        }
        return List.of(path);
    }

    private static String unquote(String path) {
        if (path.length() >= 2 && path.startsWith("\"") && path.endsWith("\"")) {
            return path.substring(1, path.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return path;
    }
}
