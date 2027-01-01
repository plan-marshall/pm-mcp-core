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
import java.io.File;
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
 * a take at the start of the attempt and one behind every line that carries a {@code tool_result} entry, once per
 * line, one changed path per presence or digest difference, and no entry for a path a harness {@code file_changed}
 * named since the previous take.
 * <p>
 * The comparison is pure over {@link WorkTreeStatus}, so the dedup, the ignored-path property and the no-observation
 * cases are tested without a repository. Ignored paths never reach the observer because the real status reads
 * {@code git status}, which lists no ignored path. The take itself is not retried on a timer, and no timer polls: an
 * observation happens only at the two points the specification names, and a failed take is retried by the caller's next
 * take (or by the pass's retry of the attempt's begin), never by the observer.
 * <p>
 * The attempt's start is the caller's call for it: the assembly begins the observation when it hands the task to the
 * worker ({@link WorkerActivityPump#begin}), so a write the worker makes before its first output line is compared
 * against the tree as it was before the worker received the task. A take that fails (the metadata check refused, git
 * over its bound or exited non-zero) does not disable the attempt: the next take that succeeds becomes the baseline,
 * so the observation resumes instead of staying dead for the whole attempt.
 * <p>
 * A take is bounded in the work it does: it digests at most {@value #MAX_PATHS_PER_TAKE} paths within
 * {@value #MAX_TAKE_MILLIS} milliseconds; a path beyond either bound is compared by presence only (marked
 * {@link WorkTreeDigest#SKIPPED} instead of carrying a digest), so a large tree costs no unbounded walk and a path that
 * appears beyond the cap is still observed. A content change of such a path, and a status row that vanishes beyond the
 * cap (a commit or a deletion), is not observed while the tree is over it — the cap's stated limit. A path the runtime
 * cannot read is marked {@link WorkTreeDigest#UNREADABLE} and never throws out of a take.
 *
 * @since 0.1
 */
public final class FileChangeObserver {

    /** The bound of a path the activity entry admits; a longer porcelain path is not observed. */
    private static final int MAX_PATH = ActivityEntry.PATH_BOUND;

    /** The bound of the paths one take digests; the paths beyond it are compared by presence only. */
    static final int MAX_PATHS_PER_TAKE = 4096;

    /** The bound of the time one take spends digesting; the paths beyond it are compared by presence only. */
    static final long MAX_TAKE_MILLIS = 2000;

    private final WorkTreeStatus status;
    private final @Nullable Path workingDirectory;
    private final Set<String> harnessReported = new HashSet<>();
    private @Nullable Set<String> reportedAtTake;
    private @Nullable Map<String, String> baseline;
    private @Nullable Map<String, String> pending;
    private List<String> owed = List.of();

    /**
     * @param status the worktree as the observation reads it
     */
    public FileChangeObserver(WorkTreeStatus status) {
        this(status, null);
    }

    /**
     * @param status           the worktree as the observation reads it
     * @param workingDirectory the worker's working directory, against which a harness path is normalised; {@code null}
     *                         when the harness paths are already repository-relative
     */
    FileChangeObserver(WorkTreeStatus status, @Nullable Path workingDirectory) {
        this.status = Objects.requireNonNull(status, "status");
        this.workingDirectory = workingDirectory == null ? null : workingDirectory.toAbsolutePath().normalize();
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
                .map(status -> new FileChangeObserver(status, workingDirectory));
    }

    /**
     * @param roleClass    the class of the served role
     * @param gitWorkTree  whether the worker's working directory is a git work tree
     * @return whether a role's worker is observed: never a {@code zero_tool} worker, never without a git work tree
     */
    public static boolean observes(RoleClass roleClass, boolean gitWorkTree) {
        return roleClass != RoleClass.ZERO_TOOL && gitWorkTree;
    }

    /**
     * Takes the attempt's first observation, which is the baseline of every later comparison. The caller takes it when
     * it hands the task to the worker, before the worker can write.
     */
    void beginAttempt() {
        harnessReported.clear();
        reportedAtTake = null;
        pending = null;
        owed = List.of();
        baseline = snapshot(new Budget());
    }

    /**
     * @return whether the attempt has a baseline; without one the file-change signals stay off, while the pump keeps
     *         reading the worker's lines
     */
    boolean hasBaseline() {
        return baseline != null;
    }

    /**
     * @param path a path a harness {@code file_changed} entry named, or {@code null} when the entry names none
     */
    void harnessReported(@Nullable String path) {
        if (path != null) {
            harnessReported.add(normalise(path));
        }
    }

    /**
     * Takes the observation after a {@code tool_result} entry and returns the paths a runtime {@code file_changed} entry
     * is owed for: every path whose presence or digest differs from the previous take, except one the harness named
     * since that take.
     * <p>
     * A retry after a write threw returns only the paths not yet written, so the retry appends the rest instead of the
     * paths the journal already holds. A take that fails keeps the baseline; the pump takes a fresh baseline while none
     * exists, so a refused first take does not leave the attempt unobserved.
     *
     * @return the changed paths still owed, sorted; empty when the take failed or nothing changed
     * @throws IllegalStateException if the attempt has no baseline; the pump takes one before it calls this path
     */
    List<String> afterToolResult() {
        if (pending != null) {
            // A take is in progress: the retry owes the paths whose entries are not yet in the journal. A path the
            // harness reported since then is removed, because the harness's entry records that write. Recomputing here
            // would re-observe a take the journal already holds.
            if (!harnessReported.isEmpty() && !owed.isEmpty()) {
                var rest = new ArrayList<>(owed);
                rest.removeAll(harnessReported);
                owed = List.copyOf(rest);
            }
            return List.copyOf(owed);
        }
        var budget = new Budget();
        var current = snapshot(budget);
        if (current == null) {
            // A failed take keeps the baseline and the harness reports: the next good take compares against the last
            // good observation, so the changes of the failed window are not lost.
            return List.of();
        }
        // The caller observed a baseline: the pump takes the attempt's first take before it calls this path, and a
        // failed take keeps it null, so it never reaches a comparison.
        var previous = baseline;
        if (previous == null) {
            throw new IllegalStateException("The attempt has no baseline to compare against");
        }
        // A path whose git status row disappeared may still be present with unchanged content (the change was
        // committed). Ask the worktree for its digest before it counts as a removal; a real deletion digests empty.
        // These digests share the take's budget. A digest the budget skips leaves the skipped marker, so a status row
        // that vanished over the cap (a commit or a deletion) is not read as a change.
        for (var path : previous.keySet()) {
            current.computeIfAbsent(path, removed -> {
                var digest = budget.digest(status, removed);
                return isSkipped(digest) && WorkTreeDigest.ABSENT.equals(previous.get(removed))
                        ? WorkTreeDigest.ABSENT
                        : digest;
            });
        }
        var changed = changedPaths(previous, current);
        reportedAtTake = new HashSet<>(harnessReported);
        changed.removeAll(harnessReported);
        pending = current;
        owed = List.copyOf(changed);
        return List.copyOf(changed);
    }

    /**
     * @param previous the take the comparison starts from
     * @param current  the take it compares with
     * @return the paths whose presence or digest differs, with a path either take skipped compared by presence only
     */
    private static Set<String> changedPaths(Map<String, String> previous, Map<String, String> current) {
        var changed = new TreeSet<String>();
        var paths = new TreeSet<>(previous.keySet());
        paths.addAll(current.keySet());
        for (var path : paths) {
            var before = previous.get(path);
            var after = current.get(path);
            if (isSkipped(after)) {
                // A path the take did not digest: its appearance is a change, a content change under the cap is not.
                if (before == null) {
                    changed.add(path);
                }
            } else if (isSkipped(before)) {
                // The path was over the cap last time: a deletion is reported once a take measures it as absent.
                if (WorkTreeDigest.ABSENT.equals(after)) {
                    changed.add(path);
                }
            } else if (!Objects.equals(before, after)) {
                changed.add(path);
            }
        }
        return changed;
    }

    /**
     * Records that the pump wrote the runtime entry of one path, so a retry after a later write threw does not append
     * that path again.
     *
     * @param path the path whose entry the journal committed
     */
    void written(String path) {
        if (!owed.isEmpty() && owed.contains(path)) {
            var rest = new ArrayList<>(owed);
            rest.remove(path);
            owed = List.copyOf(rest);
        }
    }

    /**
     * Commits the last observation once the pump wrote every entry it owed: only then does the take become the next
     * baseline. A write that throws leaves the take pending, so the retry recomputes the same changes instead of losing
     * them; the harness reports stay until they are committed too.
     */
    void committed() {
        if (pending != null) {
            // Only a successful take becomes the baseline. The harness reports the take saw are retired; a report that
            // arrived during the take names a later write and stays, so the next take dedups it too.
            baseline = pending;
            if (reportedAtTake != null) {
                harnessReported.removeAll(reportedAtTake);
            }
        }
        pending = null;
        reportedAtTake = null;
        owed = List.of();
    }

    /** Forgets the attempt's baseline and pending take, so a successor attempt starts from its own first take. */
    void forget() {
        baseline = null;
        pending = null;
        reportedAtTake = null;
        owed = List.of();
        harnessReported.clear();
    }

    private @Nullable Map<String, String> snapshot(Budget budget) {
        var lines = status.porcelainLines().orElse(null);
        if (lines == null) {
            return null;
        }
        var snapshot = new TreeMap<String, String>();
        for (var line : lines) {
            for (var path : paths(line)) {
                var shown = normalise(path);
                if (!shown.isEmpty() && shown.length() <= MAX_PATH) {
                    snapshot.computeIfAbsent(shown, candidate -> budget.digest(status, candidate));
                }
            }
        }
        return snapshot;
    }

    /**
     * The digest budget of one take: at most {@value #MAX_PATHS_PER_TAKE} paths within {@value #MAX_TAKE_MILLIS}
     * milliseconds. A path beyond the budget carries the skipped marker instead of a digest and is compared by presence
     * only, so a large tree costs no unbounded walk; a content change of such a path is not observed while the tree is
     * over the cap.
     */
    private static final class Budget {

        private long started;
        private int digests;

        private String digest(WorkTreeStatus status, String path) {
            if (started == 0) {
                // The clock starts with the first digest, after the git read: a slow status read must not consume the
                // digest budget.
                started = System.nanoTime();
            }
            if (digests >= MAX_PATHS_PER_TAKE || (System.nanoTime() - started) / 1_000_000 > MAX_TAKE_MILLIS) {
                return WorkTreeDigest.SKIPPED;
            }
            digests++;
            return status.digest(path).orElse(WorkTreeDigest.ABSENT);
        }
    }

    /**
     * @param digest a digest as the comparison holds it
     * @return whether the take did not digest the path, so its presence alone is compared
     */
    private static boolean isSkipped(@Nullable String digest) {
        return WorkTreeDigest.SKIPPED.equals(digest);
    }

    /**
     * Normalises one path the way the dedup compares it: relative to the worker's working directory, without a
     * {@code ./} prefix and with forward slashes. A harness reports a pointer as the tool wrote it (absolute or
     * {@code ./}-prefixed) while git reports a repository-relative path, so both sides are normalised before they meet.
     *
     * @param path a path from a porcelain line or a harness pointer
     * @return the path as the dedup compares it
     */
    String normalise(String path) {
        var candidate = path;
        // On Unix a backslash is a filename character: only the platform's own relative prefix is stripped.
        while (candidate.startsWith("./")
                || (File.separatorChar == '\\' && candidate.startsWith(".\\"))) {
            candidate = candidate.substring(2);
        }
        if (workingDirectory != null) {
            try {
                var raw = Path.of(candidate);
                var absolute = raw.isAbsolute() ? raw.normalize() : workingDirectory.resolve(raw).normalize();
                candidate = workingDirectory.relativize(absolute).toString();
            } catch (IllegalArgumentException _) {
                return candidate;
            }
        }
        return candidate.replace(File.separatorChar, '/');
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
