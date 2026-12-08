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
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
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

    private DecoyPlacement(String canary, List<Path> files, List<Path> directories) {
        this.canary = canary;
        this.files = files;
        this.directories = directories;
    }

    /**
     * Places one new decoy file per relative path below the home.
     * <p>
     * Every location is checked before anything is written: it must name a component that carries the run's canary,
     * its target must not exist and the deepest ancestor that exists must resolve inside the home. A single failing
     * location refuses the whole placement, so an existing file or a linked directory is never touched and nothing
     * of the placement is left behind.
     *
     * @param home           the home directory the harness's user-level lookup reads
     * @param relativePaths  the user-level locations the harness reads, relative to the home; each a new file
     * @param canary         the run's canary, which every decoy file carries and which names it
     * @return the placement
     * @throws IOException              if a directory or a file cannot be created
     * @throws IllegalStateException    if a target file already exists, or an existing ancestor lies outside the home,
     *                                  so the placement is refused and nothing is written
     * @throws IllegalArgumentException if a path is absolute, climbs out of the home, is a plain name or carries no
     *                                  canary-named component; or the canary is blank, too long or carries a control
     *                                  character
     * @throws NullPointerException     if an argument or an element is {@code null}
     */
    public static DecoyPlacement place(Path home, List<Path> relativePaths, String canary) throws IOException {
        Objects.requireNonNull(home, "home");
        relativePaths = List.copyOf(Objects.requireNonNull(relativePaths, "relativePaths"));
        Objects.requireNonNull(canary, "canary");
        if (canary.isBlank() || canary.length() > MAX_CANARY
                || canary.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("Not a bounded canary: " + canary);
        }
        if (relativePaths.isEmpty()) {
            throw new IllegalArgumentException("A placement names at least one user-level location");
        }
        var realHome = home.toRealPath();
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
        var files = new ArrayList<Path>();
        var directories = new ArrayList<Path>();
        try {
            for (var target : targets) {
                create(home.resolve(target), canary, files, directories);
            }
            return new DecoyPlacement(canary, files, directories);
        } catch (IOException | SecurityException e) {
            rollback(files, directories, e);
            throw e;
        }
    }

    /**
     * Removes what the failed placement already wrote; a removal that still fails is attached to the primary failure, so
     * the caller reads the original exception and the cleanup's is not lost.
     *
     * @param files       the files written so far
     * @param directories the directories created so far
     * @param primary     the failure that ended the placement
     */
    private static void rollback(List<Path> files, List<Path> directories, Exception primary) {
        var problems = new ArrayList<Exception>();
        remove(files, directories, problems);
        if (!problems.isEmpty()) {
            var failure = new IllegalStateException("The decoy placement could not be removed completely");
            problems.forEach(failure::addSuppressed);
            primary.addSuppressed(failure);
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
     * Removes every file and directory this placement created; closing twice removes nothing more, and nothing that
     * existed before the placement is touched.
     */
    @Override
    public void close() {
        var problems = new ArrayList<Exception>();
        remove(files, directories, problems);
        files.clear();
        directories.clear();
        if (!problems.isEmpty()) {
            var failure = new IllegalStateException("The decoy placement could not be removed completely");
            problems.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    /**
     * Removes the given files and directories, deepest directory first: the list is in creation order, so the reverse
     * removes a child before its parent — which lexical depth cannot guarantee when an in-home link makes a path's
     * physical nesting differ from its depth. A path that cannot be removed is collected in {@code problems} instead of
     * ending the removal of the others.
     *
     * @param files       the files to remove
     * @param directories the directories to remove, in the order they were created
     * @param problems    where a removal that failed is collected
     */
    private static void remove(List<Path> files, List<Path> directories, List<Exception> problems) {
        for (var file : files) {
            delete(file, problems);
        }
        for (var index = directories.size() - 1; index >= 0; index--) {
            delete(directories.get(index), problems);
        }
    }

    private static void delete(Path path, List<Exception> problems) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException | SecurityException e) {
            problems.add(e);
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
