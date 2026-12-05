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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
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

import de.planmarshall.core.queue.ActivityEntry;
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

    /** The bound of a path the activity entry admits; a longer porcelain path is not observed. */
    private static final int MAX_PATH = ActivityEntry.PATH_BOUND;

    private final WorkTreeStatus status;
    private final Set<String> harnessReported = new HashSet<>();
    private @Nullable Map<String, Optional<String>> baseline;
    private @Nullable Map<String, Optional<String>> pending;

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
        pending = null;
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
        if (previous == null || current == null) {
            // A failed take keeps the baseline and the harness reports: the next take compares against the last good
            // observation, so the changes of the failed window are not lost.
            return List.of();
        }
        // A path whose git status row disappeared may still be present with unchanged content (the change was
        // committed). Ask the worktree for its digest before it counts as a removal; a real deletion digests empty.
        for (var path : previous.keySet()) {
            current.computeIfAbsent(path, status::digest);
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
        pending = current;
        return List.copyOf(changed);
    }

    /**
     * Commits the last observation once the pump wrote every entry it owed: only then does the take become the next
     * baseline. A write that throws leaves the take pending, so the retry recomputes the same changes instead of losing
     * them; the harness reports stay until they are committed too.
     */
    void committed() {
        if (pending != null) {
            baseline = pending;
        }
        pending = null;
        harnessReported.clear();
    }

    /** Forgets the attempt's baseline and pending take, so a successor attempt starts from its own first take. */
    void forget() {
        baseline = null;
        pending = null;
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
                if (!path.isEmpty() && path.length() <= MAX_PATH) {
                    snapshot.put(path, status.digest(path));
                }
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
        var raw = line.substring(3);
        var separator = separator(raw);
        if ((line.charAt(0) == 'R' || line.charAt(0) == 'C') && separator >= 0) {
            var paths = new ArrayList<String>(2);
            paths.add(unquote(raw.substring(0, separator)));
            paths.add(unquote(raw.substring(separator + 4)));
            return paths;
        }
        return List.of(unquote(raw));
    }

    /**
     * @return the index of the rename separator {@code " -> "} outside a quoted path, or -1
     */
    private static int separator(String raw) {
        var quoted = false;
        for (var index = 0; index < raw.length(); index++) {
            var current = raw.charAt(index);
            if (current == '"' && (index == 0 || raw.charAt(index - 1) != '\\')) {
                quoted = !quoted;
            } else if (!quoted && raw.startsWith(" -> ", index)) {
                return index;
            }
        }
        return -1;
    }

    /**
     * Git C-quotes a path whose bytes are not printable ASCII: the quoted form carries {@code \ooo} octal escapes that
     * name the UTF-8 bytes. Decoding them keeps a non-ASCII path observable, which a plain unescape would lose.
     */
    private static String unquote(String path) {
        if (path.length() < 2 || !path.startsWith("\"") || !path.endsWith("\"")) {
            return path;
        }
        var inner = path.substring(1, path.length() - 1);
        var bytes = new ByteArrayOutputStream(inner.length());
        var index = 0;
        while (index < inner.length()) {
            var current = inner.charAt(index);
            if (current != '\\' || index + 1 >= inner.length()) {
                bytes.writeBytes(String.valueOf(current).getBytes(StandardCharsets.UTF_8));
                index++;
            } else {
                index = escape(inner, index, bytes) + 1;
            }
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /**
     * @return the index of the last character the escape consumed
     */
    private static int escape(String inner, int backslash, ByteArrayOutputStream bytes) {
        var marker = inner.charAt(backslash + 1);
        switch (marker) {
            case 'a' -> bytes.write(7);
            case 'b' -> bytes.write(8);
            case 'f' -> bytes.write(12);
            case 'n' -> bytes.write(10);
            case 'r' -> bytes.write(13);
            case 't' -> bytes.write(9);
            case 'v' -> bytes.write(11);
            case '\\', '"' -> bytes.write(marker);
            default -> {
                var end = Math.min(backslash + 3, inner.length() - 1);
                var octal = inner.substring(backslash + 1, end + 1);
                if (octal.matches("[0-7]{3}")) {
                    bytes.write(Integer.parseInt(octal, 8));
                    return end;
                }
                bytes.write(marker);
            }
        }
        return backslash + 1;
    }
}
