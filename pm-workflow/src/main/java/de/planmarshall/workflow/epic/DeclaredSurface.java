/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicQueueRow;

/**
 * A queue row's declared surface, resolved against a {@link WorkspaceView} (Model Work § Staging-Time Surface
 * Disjointness, item 1).
 * <p>
 * A path entry is a tracked file, a directory prefix-matched over the tracked files, or a glob expanded against them;
 * a module entry is resolved to its discovered directory. An untracked path (a file the plan will create) is admitted
 * only inside a tracked directory; a directory the plan will create is not declarable, so a plan names the files under
 * it. {@link #resolve(WorkspaceView, EpicQueueRow.DeclaredSurface)} answers one
 * {@link Resolution} per row: the {@link Resolved} surface, or an {@link Undeclared} refusal {@code
 * surface_undeclared} naming every offending entry. An undeclarable surface is never read as empty or disjoint, and a
 * refusal is per row, never a population-wide indeterminate count.
 * <p>
 * The resolved value answers the overlap of two surfaces: the tracked files both match plus the untracked entries they
 * share (an untracked entry of one that the other names or covers by a directory or glob).
 *
 * @param paths             the resolved entries, each with its kind and the tracked files it matches
 * @param moduleDirectories the resolved module ids to their directories
 * @since 0.1
 */
public record DeclaredSurface(List<DeclaredPath> paths, Map<String, String> moduleDirectories) {

    /** The refusal of a surface that cannot be declared. */
    public static final String SURFACE_UNDECLARED = "surface_undeclared";

    /**
     * @throws NullPointerException     if a component or an entry is {@code null}
     * @throws IllegalArgumentException if the surface names neither a path nor a module
     */
    public DeclaredSurface {
        paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
        moduleDirectories = Collections.unmodifiableMap(new TreeMap<>(
                Objects.requireNonNull(moduleDirectories, "moduleDirectories")));
        if (paths.isEmpty() && moduleDirectories.isEmpty()) {
            throw new IllegalArgumentException("a declared surface names no path and no module");
        }
    }

    /**
     * @param view    the workspace the row's surface is resolved against
     * @param declared the row's declared surface, as the queue row carries it
     * @return the resolved surface, or the {@code surface_undeclared} refusal naming the offending entries
     */
    public static Resolution resolve(WorkspaceView view, EpicQueueRow.DeclaredSurface declared) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(declared, "declared");
        if (declared.paths().isEmpty() && declared.modules().isEmpty()) {
            return new Undeclared(SURFACE_UNDECLARED, Set.of());
        }
        var paths = new ArrayList<DeclaredPath>();
        var modules = new LinkedHashMap<String, String>();
        var offenders = new TreeSet<String>();
        for (var raw : declared.paths()) {
            resolvePath(view, raw, paths, offenders);
        }
        for (var moduleId : declared.modules()) {
            resolveModule(view, moduleId, paths, modules, offenders);
        }
        if (!offenders.isEmpty()) {
            return new Undeclared(SURFACE_UNDECLARED, offenders);
        }
        return new Resolved(new DeclaredSurface(paths, modules));
    }

    private static void resolveModule(WorkspaceView view, String moduleId, List<DeclaredPath> paths,
            Map<String, String> modules, Set<String> offenders) {
        var directory = view.moduleDirectories().get(moduleId);
        if (directory == null) {
            offenders.add(moduleId);
            return;
        }
        var files = view.filesUnder(directory);
        if (files.isEmpty() && !".".equals(directory)) {
            offenders.add(moduleId);
            return;
        }
        modules.put(moduleId, directory);
        paths.add(new DeclaredPath(directory, Kind.DIRECTORY, files));
    }

    /** @return every tracked file the surface matches, sorted */
    public Set<String> trackedFiles() {
        var files = new TreeSet<String>();
        for (var path : paths) {
            files.addAll(path.matchedFiles());
        }
        return Collections.unmodifiableSet(files);
    }

    /** @return the untracked entries admitted as files the plan will create, sorted */
    public Set<String> untrackedEntries() {
        var entries = new TreeSet<String>();
        for (var path : paths) {
            if (path.kind() == Kind.UNTRACKED) {
                entries.add(path.entry());
            }
        }
        return Collections.unmodifiableSet(entries);
    }

    /**
     * @param other another resolved surface
     * @return the paths both surfaces match: the tracked files both match and the untracked entries they share
     */
    public Set<String> overlap(DeclaredSurface other) {
        Objects.requireNonNull(other, "other");
        var shared = new TreeSet<>(trackedFiles());
        shared.retainAll(other.trackedFiles());
        for (var untracked : untrackedEntries()) {
            if (other.covers(untracked)) {
                shared.add(untracked);
            }
        }
        for (var untracked : other.untrackedEntries()) {
            if (covers(untracked)) {
                shared.add(untracked);
            }
        }
        return Collections.unmodifiableSet(shared);
    }

    /**
     * @param other another resolved surface
     * @return the number of paths both surfaces share, the value the admission compares with {@code overlap_max_files}
     */
    public int sharedFileCount(DeclaredSurface other) {
        return overlap(other).size();
    }

    /**
     * @param path a path of the workspace, as git names it
     * @return whether the surface matches the path: one of its tracked files, or a path one of its entries names or
     *         covers by a directory or a glob
     */
    public boolean matchesPath(String path) {
        Objects.requireNonNull(path, "path");
        return trackedFiles().contains(path) || covers(path);
    }

    private boolean covers(String untracked) {
        for (var path : paths) {
            var covered = switch (path.kind()) {
                case FILE, UNTRACKED -> path.entry().equals(untracked);
                case DIRECTORY -> ".".equals(path.entry()) || untracked.startsWith(path.entry() + "/");
                case GLOB -> matches(path.entry(), untracked);
            };
            if (covered) {
                return true;
            }
        }
        return false;
    }

    private static void resolvePath(WorkspaceView view, String raw, List<DeclaredPath> paths, Set<String> offenders) {
        var normalized = normalize(raw);
        if (normalized.isEmpty()) {
            offenders.add(raw);
            return;
        }
        var entry = normalized.get();
        if (view.isIgnored(entry)) {
            offenders.add(raw);
            return;
        }
        if (isGlob(entry)) {
            resolveGlob(view, raw, entry, paths, offenders);
        } else {
            resolveNonGlob(view, raw, entry, raw.endsWith("/"), paths, offenders);
        }
    }

    private static void resolveGlob(WorkspaceView view, String raw, String entry, List<DeclaredPath> paths,
            Set<String> offenders) {
        List<GlobToken> tokens;
        try {
            tokens = parseGlob(entry);
        } catch (IllegalArgumentException _) {
            offenders.add(raw);
            return;
        }
        var matched = new TreeSet<String>();
        for (var file : view.trackedFiles()) {
            if (matches(tokens, file)) {
                matched.add(file);
            }
        }
        if (matched.isEmpty()) {
            offenders.add(raw);
            return;
        }
        paths.add(new DeclaredPath(entry, Kind.GLOB, matched));
    }

    private static void resolveNonGlob(WorkspaceView view, String raw, String entry, boolean directoryIntent,
            List<DeclaredPath> paths, Set<String> offenders) {
        if (view.isTracked(entry)) {
            paths.add(new DeclaredPath(entry, Kind.FILE, Set.of(entry)));
            return;
        }
        var below = view.filesUnder(entry);
        if (!below.isEmpty()) {
            paths.add(new DeclaredPath(entry, Kind.DIRECTORY, below));
            return;
        }
        if (directoryIntent) {
            offenders.add(raw);
            return;
        }
        if (view.hasTrackedDirectory(parentOf(entry))) {
            paths.add(new DeclaredPath(entry, Kind.UNTRACKED, Set.of()));
        } else {
            offenders.add(raw);
        }
    }

    private static Optional<String> normalize(String raw) {
        if (!raw.equals(raw.strip())) {
            return Optional.empty();
        }
        var text = raw;
        while (text.startsWith("./")) {
            text = text.substring(2);
        }
        if (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.isEmpty() || isOutside(text)) {
            return Optional.empty();
        }
        for (var segment : text.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return Optional.empty();
            }
        }
        return Optional.of(text);
    }

    private static boolean isOutside(String text) {
        return text.startsWith("/") || text.startsWith("\\") || text.matches("^[A-Za-z]:.*");
    }

    private static String parentOf(String entry) {
        var slash = entry.lastIndexOf('/');
        return slash < 0 ? "" : entry.substring(0, slash);
    }

    private static boolean isGlob(String entry) {
        return entry.indexOf('*') >= 0 || entry.indexOf('?') >= 0 || entry.indexOf('[') >= 0;
    }

    private static boolean matches(String glob, String path) {
        return matches(parseGlob(glob), path);
    }

    private static boolean matches(List<GlobToken> tokens, String path) {
        var previous = new boolean[path.length() + 1];
        previous[0] = true;
        for (var token : tokens) {
            previous = nextRow(token, previous, path);
        }
        return previous[path.length()];
    }

    private static boolean[] nextRow(GlobToken token, boolean[] previous, String path) {
        var current = new boolean[path.length() + 1];
        var anyPrevious = false;
        for (var index = 0; index <= path.length(); index++) {
            var existsBefore = anyPrevious;
            anyPrevious |= previous[index];
            current[index] = token.accepts(previous, current, index, path, existsBefore);
        }
        return current;
    }

    private static List<GlobToken> parseGlob(String glob) {
        var tokens = new ArrayList<GlobToken>();
        var index = 0;
        while (index < glob.length()) {
            var current = glob.charAt(index);
            index = switch (current) {
                case '*' -> appendWildcard(glob, index, tokens);
                case '?' -> {
                    tokens.add(new GlobToken(GlobKind.ONE, null, '\0'));
                    yield index + 1;
                }
                case '[' -> appendClass(glob, index, tokens);
                case ']' -> throw new IllegalArgumentException("unexpected character class close in glob: " + glob);
                default -> {
                    tokens.add(new GlobToken(GlobKind.LITERAL, null, current));
                    yield index + 1;
                }
            };
        }
        return tokens;
    }

    private static int appendWildcard(String glob, int index, List<GlobToken> tokens) {
        if (index + 1 < glob.length() && glob.charAt(index + 1) == '*') {
            if (index + 2 < glob.length() && glob.charAt(index + 2) == '/') {
                tokens.add(new GlobToken(GlobKind.SEGMENTS, null, '\0'));
                return index + 3;
            }
            tokens.add(new GlobToken(GlobKind.ANY, null, '\0'));
            return index + 2;
        }
        tokens.add(new GlobToken(GlobKind.STAR, null, '\0'));
        return index + 1;
    }

    private static int appendClass(String glob, int index, List<GlobToken> tokens) {
        var close = glob.indexOf(']', index + 1);
        if (close < 0) {
            throw new IllegalArgumentException("unclosed character class in glob: " + glob);
        }
        var characterClass = glob.substring(index + 1, close);
        if (characterClass.isEmpty()) {
            throw new IllegalArgumentException("empty character class in glob: " + glob);
        }
        tokens.add(new GlobToken(GlobKind.CLASS, characterClass, '\0'));
        return close + 1;
    }

    private record GlobToken(GlobKind kind, @Nullable String characterClass, char literal) {

        private boolean accepts(boolean[] previous, boolean[] current, int index, String path,
                boolean existsBefore) {
            return switch (kind) {
                case LITERAL, CLASS -> literalAt(previous, index, path);
                case ONE -> oneAt(previous, index, path);
                case STAR -> starAt(previous, current, index, path);
                case ANY -> anyAt(previous, current, index);
                case SEGMENTS -> segmentsAt(previous, index, path, existsBefore);
            };
        }

        private boolean literalAt(boolean[] previous, int index, String path) {
            return index > 0 && previous[index - 1] && matches(path.charAt(index - 1));
        }

        private boolean oneAt(boolean[] previous, int index, String path) {
            return index > 0 && previous[index - 1] && path.charAt(index - 1) != '/';
        }

        private boolean starAt(boolean[] previous, boolean[] current, int index, String path) {
            return previous[index] || (index > 0 && path.charAt(index - 1) != '/' && current[index - 1]);
        }

        private boolean anyAt(boolean[] previous, boolean[] current, int index) {
            return previous[index] || (index > 0 && current[index - 1]);
        }

        private boolean segmentsAt(boolean[] previous, int index, String path, boolean existsBefore) {
            return previous[index] || (index > 0 && path.charAt(index - 1) == '/' && existsBefore);
        }

        private boolean matches(char value) {
            return switch (kind) {
                case LITERAL -> value == literal;
                case CLASS -> matchesClass(characterClass, value);
                default -> false;
            };
        }

        private static boolean matchesClass(@Nullable String characterClass, char value) {
            if (characterClass == null) {
                return false;
            }
            var negated = characterClass.charAt(0) == '!';
            var body = negated ? characterClass.substring(1) : characterClass;
            var matched = false;
            var index = 0;
            while (index < body.length()) {
                if (index + 2 < body.length() && body.charAt(index + 1) == '-') {
                    if (value >= body.charAt(index) && value <= body.charAt(index + 2)) {
                        matched = true;
                    }
                    index += 3;
                } else {
                    if (body.charAt(index) == value) {
                        matched = true;
                    }
                    index++;
                }
            }
            return negated != matched;
        }
    }

    private enum GlobKind {
        LITERAL, ONE, STAR, ANY, SEGMENTS, CLASS
    }

    /** One resolved path entry: its normalized form, its kind and the tracked files it matches. */
    public record DeclaredPath(String entry, Kind kind, Set<String> matchedFiles) {

        /**
         * @throws NullPointerException if a component or an entry is {@code null}
         */
        public DeclaredPath {
            Objects.requireNonNull(entry, "entry");
            Objects.requireNonNull(kind, "kind");
            matchedFiles = Collections.unmodifiableSet(new TreeSet<>(
                    Objects.requireNonNull(matchedFiles, "matchedFiles")));
        }
    }

    /** How a path entry is read (Model Work § Staging-Time Surface Disjointness, item 1). */
    public enum Kind {
        /** A tracked file. */
        FILE,
        /** A directory, prefix-matched over the tracked files. */
        DIRECTORY,
        /** A glob, expanded against the tracked files. */
        GLOB,
        /** An untracked file the plan will create inside a tracked directory. */
        UNTRACKED
    }

    /** The outcome of resolving one row's declared surface. */
    public sealed interface Resolution permits Resolved, Undeclared {
    }

    /**
     * The surface is declared and comparable.
     *
     * @param surface the resolved surface
     */
    public record Resolved(DeclaredSurface surface) implements Resolution {

        /** @throws NullPointerException if the surface is {@code null} */
        public Resolved {
            Objects.requireNonNull(surface, "surface");
        }
    }

    /**
     * The surface cannot be declared; the refusal is {@value DeclaredSurface#SURFACE_UNDECLARED} and names the
     * offending entries.
     *
     * @param refusal the refusal code
     * @param entries the offending entries, sorted; empty for an empty surface
     */
    public record Undeclared(String refusal, Set<String> entries) implements Resolution {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Undeclared {
            Objects.requireNonNull(refusal, "refusal");
            entries = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(entries, "entries")));
        }
    }
}
