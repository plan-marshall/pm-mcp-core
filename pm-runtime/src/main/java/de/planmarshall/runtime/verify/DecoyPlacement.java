/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The decoy placement of the {@code isolation} and {@code classes} stages (PM-CLIENT-5, Harness Profiles § Profile
 * Verification, row {@code isolation}; ADR runtime-worker/034): the new, canary-named files a stage places below a
 * harness's user-level locations so a worker that reads the user's own configuration reaches a decoy instead.
 * <p>
 * The operator's home is never overwritten and never left changed. A placement writes only files that do not exist yet,
 * every one of them named after the run's canary; it refuses the whole placement when a target exists, and it removes
 * every file and every directory it created when it closes, on a clean run and on a stage that threw alike. It never
 * touches a file that existed before it ran, and it never removes a directory it did not create.
 * <p>
 * A placement records the files it created in a manifest outside the operator's home, so a run that is killed before its
 * {@code close()} leaves no unrecoverable file: the next placement over the same manifest, or an explicit
 * {@link #sweep(Path, Path)}, removes only the files the manifest names whose name still carries the canary the manifest
 * wrote and whose content is still that canary. A file the manifest does not name, a file of another canary, and a file
 * that changed are never removed. A manifest is a small text file, one {@code canary<TAB>absolute-path} line per file,
 * rewritten atomically; the caller places it in the run's probe workspace parent, never in the home beside the decoys.
 * <p>
 * The locations themselves are the harness's, not this class's: the stage plan for a harness names the user-level
 * relative paths its lookup reads, and the placement only guarantees the safety contract above. A placement is therefore
 * a test seam as well: a test hands it a temporary home, a pre-existing file as the matched control and an empty list.
 *
 * @since 0.1
 */
public final class DecoyPlacement implements AutoCloseable {

    /** The prefix of every decoy file this placement writes. */
    public static final String CANARY_PREFIX = "pm-probe-decoy-";

    /** The longest canary a placement writes (the stage model's bounded-name rule). */
    static final int MAX_CANARY = 64;

    private final List<Path> files;

    private final List<Path> directories;

    private final String canary;

    private final Path manifest;

    /** Every manifest entry this placement is responsible for: the recovered leftovers and the files it wrote. */
    private final List<Entry> recorded;

    private DecoyPlacement(String canary, List<Path> files, List<Path> directories, Path manifest,
            List<Entry> recorded) {
        this.canary = canary;
        this.files = files;
        this.directories = directories;
        this.manifest = manifest;
        this.recorded = recorded;
    }

    /** One file a manifest names: the canary whose name and content identify it, and its absolute path. */
    private record Entry(String canary, Path path) {

        @Override
        public String toString() {
            return canary + "\t" + path;
        }
    }

    /**
     * Places one new decoy file per relative path below the home, records them in the manifest and recovers the files a
     * killed earlier placement over the same manifest left behind.
     * <p>
     * Every location is checked before anything is written: it must name a component that carries the run's canary,
     * its target must not exist and the deepest ancestor that exists must resolve inside the home. A single failing
     * location refuses the whole placement, so an existing file or a linked directory is never touched and nothing
     * of the placement is left behind.
     *
     * @param home           the home directory the harness's user-level lookup reads
     * @param relativePaths  the user-level locations the harness reads, relative to the home; each a new file
     * @param canary         the run's canary, which every decoy file carries and which names it
     * @param manifest       the manifest outside the home that names the files this placement — and an earlier killed one
     *                       over the same manifest — created
     * @return the placement
     * @throws IOException              if a directory, a file or the manifest cannot be created or written
     * @throws IllegalStateException    if a target file already exists, an existing ancestor lies outside the home, or the
     *                                  manifest cannot be read, so the placement is refused and nothing is written
     * @throws IllegalArgumentException if a path is absolute, climbs out of the home, is a plain name or carries no
     *                                  canary-named component; the canary is blank, too long or carries a control
     *                                  character; or the manifest lies inside the home
     * @throws NullPointerException     if an argument or an element is {@code null}
     */
    public static DecoyPlacement place(Path home, List<Path> relativePaths, String canary, Path manifest)
            throws IOException {
        Objects.requireNonNull(home, "home");
        relativePaths = List.copyOf(Objects.requireNonNull(relativePaths, "relativePaths"));
        Objects.requireNonNull(canary, "canary");
        Objects.requireNonNull(manifest, "manifest");
        if (canary.isBlank() || canary.length() > MAX_CANARY
                || canary.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("Not a bounded canary: " + canary);
        }
        if (relativePaths.isEmpty()) {
            throw new IllegalArgumentException("A placement names at least one user-level location");
        }
        var realHome = home.toRealPath();
        refuseManifestInsideHome(manifest, realHome);
        var targets = new ArrayList<Path>();
        for (var relative : relativePaths) {
            var normalized = normalize(relative, canary);
            var target = home.resolve(normalized);
            // Refuse before writing anything: an existing entry is never touched — a dangling symlink included,
            // because the link itself is the operator's entry — so the whole placement is refused.
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("A decoy would overwrite an existing file: " + normalized);
            }
            // The deepest ancestor that exists decides where the write lands: it must resolve inside the home before
            // a directory is created, so a linked location cannot send the creation into another tree.
            if (!existingAncestor(target).toRealPath().startsWith(realHome)) {
                throw new IllegalStateException("A decoy location leaves the home: " + normalized);
            }
            targets.add(normalized);
        }
        // Recover first, under the home the new placement writes into, so a file the manifest names whose run was killed
        // is removed before this placement writes its own.
        var survivors = sweep(readManifest(manifest), realHome);
        var files = new ArrayList<Path>();
        var directories = new ArrayList<Path>();
        var recorded = new ArrayList<>(survivors);
        try {
            for (var target : targets) {
                var file = home.resolve(target).toAbsolutePath().normalize();
                // The manifest names the file before it exists: a run killed between the two leaves an entry that the
                // next sweep drops as absent, while a run killed after the file exists leaves a recoverable entry.
                recorded.add(new Entry(canary, file));
                writeManifest(manifest, recorded);
                create(file, canary, files, directories);
            }
            return new DecoyPlacement(canary, files, directories, manifest, recorded);
        } catch (IOException | SecurityException e) {
            var problems = new ArrayList<Exception>();
            remove(files, directories, problems);
            writeManifest(manifest, survivors);
            if (!problems.isEmpty()) {
                var failure = new IllegalStateException("The decoy placement could not be removed completely");
                problems.forEach(failure::addSuppressed);
                e.addSuppressed(failure);
            }
            throw e;
        }
    }

    /**
     * Removes every file a manifest names that still carries the canary it wrote, unchanged, below the home; a file the
     * manifest names whose name or content changed, and a file the manifest does not name, are left untouched.
     *
     * @param manifest the manifest a killed placement left behind
     * @param home     the home directory the manifest's files must lie below
     * @throws IOException if the manifest cannot be read or written
     */
    public static void sweep(Path manifest, Path home) throws IOException {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(home, "home");
        var realHome = home.toRealPath();
        refuseManifestInsideHome(manifest, realHome);
        writeManifest(manifest, sweep(readManifest(manifest), realHome));
    }

    /**
     * @param entries the manifest's entries
     * @param realHome the real home the files must lie below
     * @return the entries that could not be removed: a file that changed, is not a regular file, or names another canary
     */
    private static List<Entry> sweep(List<Entry> entries, Path realHome) {
        var survivors = new ArrayList<Entry>();
        for (var entry : entries) {
            var path = entry.path().toAbsolutePath().normalize();
            if (!path.startsWith(realHome) || path.equals(realHome)) {
                survivors.add(entry);
                continue;
            }
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                // The file is gone already: the entry is settled and drops out of the manifest.
                continue;
            }
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    || !nameCarries(path, entry.canary()) || !contentIs(path, entry.canary())) {
                survivors.add(entry);
                continue;
            }
            try {
                Files.delete(path);
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (IOException | SecurityException _) {
                survivors.add(entry);
            }
        }
        return survivors;
    }

    /**
     * @param manifest the manifest a placement records in
     * @param realHome the real home the manifest must not lie inside
     * @throws IllegalArgumentException if the manifest lies inside the home
     */
    private static void refuseManifestInsideHome(Path manifest, Path realHome) {
        if (manifest.toAbsolutePath().normalize().startsWith(realHome)) {
            throw new IllegalArgumentException("The decoy manifest stays outside the home: " + manifest);
        }
    }

    /** @return whether a path's name still carries the given canary */
    private static boolean nameCarries(Path path, String canary) {
        var marker = CANARY_PREFIX + canary;
        for (var component : path) {
            if (component.toString().contains(marker)) {
                return true;
            }
        }
        return false;
    }

    /** @return whether the file's content is still exactly the canary the placement wrote */
    private static boolean contentIs(Path path, String canary) {
        try {
            return Arrays.equals(Files.readAllBytes(path), canary.getBytes(StandardCharsets.UTF_8));
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * @param relative a user-level location
     * @param canary   the run's canary
     * @return the location, refused when it is absolute, escapes the home, is a plain name or carries no canary-named
     *         component
     */
    private static Path normalize(Path relative, String canary) {
        if (relative.isAbsolute()) {
            throw new IllegalArgumentException("A decoy location is relative to the home: " + relative);
        }
        var normalized = relative.normalize();
        if (normalized.getNameCount() < 2 || normalized.startsWith("..")) {
            throw new IllegalArgumentException("A decoy location stays below the home: " + relative);
        }
        var marker = CANARY_PREFIX + canary;
        for (var component : normalized) {
            if (component.toString().contains(marker)) {
                return normalized;
            }
        }
        throw new IllegalArgumentException("A decoy location is canary-named: " + relative);
    }

    /**
     * @param target a decoy file that does not exist yet
     * @return the deepest ancestor of the file that exists, so its resolution is checked before anything is created
     */
    private static Path existingAncestor(Path target) {
        var current = target.getParent();
        while (current != null && !Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
            current = current.getParent();
        }
        return current == null ? target : current;
    }

    /** Writes one decoy file, creating only directories that do not exist yet and remembering the ones it created. */
    private static void create(Path file, String canary, List<Path> files, List<Path> directories) throws IOException {
        var parent = file.getParent();
        var missing = new ArrayList<Path>();
        for (var current = parent; current != null && !Files.exists(current, LinkOption.NOFOLLOW_LINKS); current =
                current.getParent()) {
            missing.add(current);
        }
        for (var index = missing.size() - 1; index >= 0; index--) {
            Files.createDirectory(missing.get(index));
            directories.add(missing.get(index));
        }
        // One exclusive open creates the file and writes its content: CREATE_NEW fails for every existing entry, a
        // dangling or live symlink included, and the handle is bound to the inode this call made, so a path replaced
        // after the preflight cannot redirect the write into an operator's file. The file is tracked once the open
        // succeeded, so a write that fails halfway still leaves nothing behind.
        try (var out = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            files.add(file);
            out.write(canary.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** @return the canary every decoy file carries */
    public String canary() {
        return canary;
    }

    /** @return the decoy files this placement wrote, in the order it wrote them */
    public List<Path> files() {
        return List.copyOf(files);
    }

    /**
     * Removes every file and directory this placement created that can still be removed; a directory the harness filled
     * or a file that cannot be deleted stays in the placement's lists, so a later {@code close()} retries it. Closing
     * twice removes nothing more, and nothing that existed before the placement is touched.
     */
    @Override
    public void close() {
        var problems = new ArrayList<Exception>();
        remove(files, directories, problems);
        var remaining = new ArrayList<>(recorded);
        remaining.removeIf(entry -> !Files.exists(entry.path(), LinkOption.NOFOLLOW_LINKS));
        try {
            writeManifest(manifest, remaining);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException e) {
            problems.add(e);
        }
        if (!problems.isEmpty()) {
            var failure = new IllegalStateException("The decoy placement could not be removed completely");
            problems.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    /**
     * Removes the given files and directories, deepest directory first: the list is in creation order, so the reverse
     * removes a child before its parent — which lexical depth cannot guarantee when an in-home link makes a path's
     * physical nesting differ from its depth. A path that was removed leaves its list, so a later call retries only what
     * could not be removed; a failure is collected in {@code problems} instead of ending the removal of the others.
     *
     * @param files       the files to remove, in the order they were created
     * @param directories the directories to remove, in the order they were created
     * @param problems    where a removal that failed is collected
     */
    private static void remove(List<Path> files, List<Path> directories, List<Exception> problems) {
        var filesIterator = files.iterator();
        while (filesIterator.hasNext()) {
            if (delete(filesIterator.next(), problems)) {
                filesIterator.remove();
            }
        }
        for (var index = directories.size() - 1; index >= 0; index--) {
            if (delete(directories.get(index), problems)) {
                directories.remove(index);
            }
        }
    }

    /** @return whether the path is gone after the call; a path that cannot be removed is collected in {@code problems} */
    private static boolean delete(Path path, List<Exception> problems) {
        try {
            Files.deleteIfExists(path);
            return true;
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | SecurityException e) {
            problems.add(e);
            return false;
        }
    }

    /**
     * @param manifest the manifest to read
     * @return the entries the manifest names; empty when it does not exist
     * @throws IOException if the manifest cannot be read
     * @throws IllegalStateException if a line is not a {@code canary<TAB>path} pair
     */
    private static List<Entry> readManifest(Path manifest) throws IOException {
        if (!Files.exists(manifest, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        var entries = new ArrayList<Entry>();
        for (var line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            var tab = line.indexOf('\t');
            if (tab <= 0 || tab == line.length() - 1) {
                throw new IllegalStateException("A malformed decoy manifest line: " + manifest);
            }
            entries.add(new Entry(line.substring(0, tab), Path.of(line.substring(tab + 1))));
        }
        return entries;
    }

    /**
     * Rewrites the manifest atomically, so a run killed while it writes leaves either the old or the new manifest.
     *
     * @param manifest the manifest to write; removed when there is no entry
     * @param entries  the entries to record
     * @throws IOException if the manifest cannot be written
     */
    private static void writeManifest(Path manifest, List<Entry> entries) throws IOException {
        if (entries.isEmpty()) {
            Files.deleteIfExists(manifest);
            return;
        }
        var parent = manifest.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        var content = new StringBuilder();
        for (var entry : entries) {
            content.append(entry).append('\n');
        }
        var temp = Files.createTempFile(parent, "pm-decoy-manifest-", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            try {
                Files.move(temp, manifest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException _) {
                Files.move(temp, manifest, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** @return the locations a harness's user-level lookup reads, for one harness, as relative paths */
    @UtilityClass
    public static final class Layouts {

        /** The decoy user skill of a harness that reads skills below {@code .claude}. */
        public static Path claudeSkill(String canary) {
            return Path.of(".claude", "skills", CANARY_PREFIX + canary, "SKILL.md");
        }
    }
}
