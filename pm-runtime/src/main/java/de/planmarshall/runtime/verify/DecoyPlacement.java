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
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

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
 * A placement records the files **and the directories** it created in a manifest outside the operator's home, so a run
 * that is killed before its {@code close()} leaves no unrecoverable entry: the next placement over the same manifest, or
 * an explicit {@link #sweep(Path, Path)}, removes only the files the manifest names whose name still carries the canary
 * the manifest wrote and whose content is still that canary — or that is empty, the mark of a creation killed between
 * creating and writing the canary — and the directories it created once they are empty. A file the manifest does not
 * name, a file of another canary and a file that changed are never removed.
 * <p>
 * The manifest path is derived from the home alone ({@link #manifestFor(Path, String)}), so a later run of another canary
 * finds what a killed run left, and a placement always sweeps the recovered manifest before it writes its own entries
 * ({@code place} does that in one step).
 * <p>
 * A placement holds an exclusive lock beside the manifest from placement until its first close() completes; a failed
 * close releases it in its {@code finally} (the placement still lists what it could not remove, and a later close()
 * attempts to reacquire the lock to retry; if another placement owns the manifest then, the retry still removes only
 * its own files and leaves that manifest unchanged). A second acquisition is refused while one is live: this JVM
 * refuses it in its own registry before another channel is opened, and another process's live lock is refused by
 * {@code tryLock}. A process that died releases its lock, which is what makes a later sweep remove exactly what a dead
 * placement left and nothing of a live one.
 * <p>
 * The manifest records only the paths this placement created: a rollback rewrite drops a location whose creation lost a
 * race to a foreign entry, so a later sweep cannot remove that foreign file or directory. A placement killed between
 * recording an entry and creating it leaves the entry behind, so an empty foreign entry that appeared at that path in
 * that window is still the manifest's to remove — bounded by the lock to a placement that died. A manifest is a small
 * text file, one {@code file<TAB>canary<TAB>absolute-path} or {@code dir<TAB>absolute-path} line per entry, rewritten
 * atomically; {@link #manifestFor(Path, String)} derives its path from the home, outside it.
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

    /**
     * The manifest name every stage's placement of one home shares, so a live placement of one stage refuses another and
     * a killed placement is recovered by the next run of one of the two stages that derive it — {@code isolation} and
     * {@code paths} — both through {@link #manifestFor(Path, String)}.
     */
    public static final String MANIFEST_NAME = "pm-decoy";

    private final List<Path> files;

    private final List<Path> directories;

    private final String canary;

    private final Path manifest;

    /** The exclusive lock this placement holds on the manifest until close() releases it; a second placement is refused. */
    private final ManifestLock lock;

    /** The leftovers a killed earlier placement over the same manifest left, which this placement keeps. */
    private final Manifest recovered;

    /** The real home this placement writes below; a delete checks that the entry's parent still resolves inside it. */
    private final Path realHome;

    /** Whether a close completed; a completed close is a no-op, a failed one may be retried. */
    private boolean closed;

    private DecoyPlacement(String canary, List<Path> files, List<Path> directories, Path manifest, ManifestLock lock,
            Manifest recovered, Path realHome) {
        this.canary = canary;
        this.files = files;
        this.directories = directories;
        this.manifest = manifest;
        this.lock = lock;
        this.recovered = recovered;
        this.realHome = realHome;
    }

    /** One file a manifest names: the canary whose name and content identify it, and its absolute path. */
    private record FileEntry(String canary, Path path) {
    }

    /** One directory a manifest names: an absolute path the placement created. */
    private record DirEntry(Path path) {
    }

    /** What a manifest holds: the files and the directories a placement created. */
    private record Manifest(List<FileEntry> files, List<DirEntry> directories) {
    }

    /** A test seam invoked just before a path is created, so a test can place a foreign entry in the creation window. */
    @FunctionalInterface
    interface BeforeCreate {

        /**
         * @param path the path that is about to be created
         * @throws IOException if the injection fails
         */
        void run(Path path) throws IOException;
    }

    /** The production creation step: nothing is run before a creation. */
    private static final BeforeCreate NONE = path -> {
    };

    /**
     * Places one new decoy file per relative path below the home, records them and their directories in the manifest,
     * and recovers the files a killed earlier placement over the same manifest left behind.
     * <p>
     * Every location is checked before anything is written: it must name a component that carries the run's canary,
     * its target must not exist and the deepest ancestor that exists must resolve inside the home. A single failing
     * location refuses the whole placement, so an existing file or a linked directory is never touched and nothing
     * of the placement is left behind.
     *
     * @param home           the home directory the harness's user-level lookup reads
     * @param relativePaths  the user-level locations the harness reads, relative to the home; each a new file
     * @param canary         the run's canary, which every decoy file carries and which names it
     * @param manifest       the manifest outside the home that names the entries this placement — and an earlier killed
     *                       one over the same manifest — created
     * @return the placement
     * @throws IOException              if a directory, a file or the manifest cannot be created or written
     * @throws IllegalStateException    if a target file already exists, an existing ancestor lies outside the home, another
     *                                  placement holds the manifest, or the manifest cannot be read, so the placement is
     *                                  refused and nothing is written
     * @throws IllegalArgumentException if a path is absolute, climbs out of the home, is a plain name or carries no
     *                                  canary-named component; the canary is blank, too long or carries a control
     *                                  character; or the manifest lies inside the home
     * @throws NullPointerException     if an argument or an element is {@code null}
     */
    public static DecoyPlacement place(Path home, List<Path> relativePaths, String canary, Path manifest)
            throws IOException {
        return place(home, relativePaths, canary, manifest, NONE);
    }

    /**
     * @param home          the home directory the harness's user-level lookup reads
     * @param relativePaths the user-level locations the harness reads, relative to the home; each a new file
     * @param canary        the run's canary, which every decoy file carries and which names it
     * @param manifest      the manifest outside the home that names the entries this placement created
     * @param beforeCreate  the step run before each creation, so a test can place a foreign entry in the window
     * @return the placement
     * @throws IOException              as {@link #place(Path, List, String, Path)}
     * @throws IllegalStateException    as {@link #place(Path, List, String, Path)}
     * @throws IllegalArgumentException as {@link #place(Path, List, String, Path)}
     * @throws NullPointerException     as {@link #place(Path, List, String, Path)}
     */
    static DecoyPlacement place(Path home, List<Path> relativePaths, String canary, Path manifest,
            BeforeCreate beforeCreate) throws IOException {
        Objects.requireNonNull(home, "home");
        relativePaths = List.copyOf(Objects.requireNonNull(relativePaths, "relativePaths"));
        Objects.requireNonNull(canary, "canary");
        Objects.requireNonNull(manifest, "manifest");
        requireBoundedCanary(canary);
        if (relativePaths.isEmpty()) {
            throw new IllegalArgumentException("A placement names at least one user-level location");
        }
        // Every path is derived from the real home, so a home that is a symbolic link and a manifest expressed through
        // that link are both placed under one containment root that the sweep can compare against.
        var realHome = home.toRealPath();
        refuseManifestInsideHome(manifest, realHome);
        var homeForm = home.toAbsolutePath().normalize();
        // One placement holds the manifest until its first close() completes, so a second placement or a sweep is
        // refused while this one is live; a process that died releases the lock and its entries are the ones a later
        // sweep recovers. A failed close releases the lock and a later close attempts to reacquire it; if another
        // placement owns the manifest then, the retry removes only its own files and leaves that manifest unchanged.
        var manifestLock = ManifestLock.acquire(manifest);
        var handedOver = false;
        try {
            // Recover the killed placement's eligible entries first, so a retry with the same canary and layout finds its
            // own decoy swept before the collision check refuses it; a changed file it does not authorize stays and is
            // refused.
            var swept = sweep(readManifest(manifest, realHome), realHome, homeForm);
            var targets = validatedTargets(realHome, relativePaths, canary);
            var draft = new Draft(canary, realHome, manifest, swept, manifestLock, beforeCreate);
            try {
                for (var target : targets) {
                    draft.add(target);
                }
                var placement = draft.placed();
                handedOver = true;
                return placement;
            } catch (IOException | SecurityException e) {
                draft.rollback(e);
                throw e;
            }
        } finally {
            if (!handedOver) {
                manifestLock.release();
            }
        }
    }

    /**
     * The manifest a placement of one home records in: a fixed path per home, outside that home and below the JVM's
     * temporary directory, so a later run derives it without the dead run's canary and sweeps what that run left. Two
     * runs over the same home share the path, and the placement's lock REFUSES the second while the first is live (a
     * concurrent verification of one home is not serialised, it fails closed); a home that cannot be resolved refuses
     * the derivation.
     *
     * @param home the home directory the placement writes below
     * @param name the caller's manifest name, a plain bounded name such as {@code pm-isolation-decoy}
     * @return the manifest path, derived from the home's real path alone
     * @throws IOException              if the home cannot be resolved
     * @throws IllegalArgumentException if the name is blank or not a plain name
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static Path manifestFor(Path home, String name) throws IOException {
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(name, "name");
        if (name.isBlank() || name.length() > MAX_CANARY || name.contains("/") || name.contains("\\")
                || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("A decoy manifest name is a plain bounded name: " + name);
        }
        var realHome = home.toRealPath().toString();
        var digest = sha256(realHome);
        return Path.of(System.getProperty("java.io.tmpdir"))
                .resolve(name + "-" + HexFormat.of().formatHex(digest, 0, 16) + ".manifest");
    }

    /** @return the SHA-256 of the value, the derivation of a manifest path from a home */
    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (NoSuchAlgorithmException unavailable) {
            // Every JVM the product runs on carries SHA-256; a JVM without it cannot derive the manifest path at all.
            throw new IllegalStateException("SHA-256 is unavailable in this JVM", unavailable);
        }
    }

    private static void requireBoundedCanary(String canary) {
        if (canary.isBlank() || canary.length() > MAX_CANARY
                || canary.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("Not a bounded canary: " + canary);
        }
    }

    /**
     * @param realHome      the real home every location must stay below
     * @param relativePaths the user-level locations the harness reads
     * @param canary        the run's canary
     * @return the normalized locations, every one refused before anything is written when it exists or leaves the home
     * @throws IOException if an existing ancestor cannot be resolved
     */
    private static List<Path> validatedTargets(Path realHome, List<Path> relativePaths, String canary) throws IOException {
        var targets = new ArrayList<Path>();
        for (var relative : relativePaths) {
            var normalized = normalize(relative, canary);
            var target = realHome.resolve(normalized);
            requireSerializable(target);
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
        return targets;
    }

    /** The placement being written: the files and directories it created and the manifest entries it is responsible for. */
    private static final class Draft {

        private final String canary;

        private final Path realHome;

        private final Path manifest;

        private final List<Path> files = new ArrayList<>();

        private final List<Path> directories = new ArrayList<>();

        /** The leftovers a killed earlier placement over the same manifest left, which this placement keeps. */
        private final Manifest recovered;

        /** The lock this placement holds, handed to the placement it returns. */
        private final ManifestLock lock;

        /** The step run before each creation, so a test can place a foreign entry in the window. */
        private final BeforeCreate beforeCreate;

        private final List<FileEntry> recordedFiles;

        private final List<DirEntry> recordedDirectories;

        private Draft(String canary, Path realHome, Path manifest, Manifest recovered, ManifestLock lock,
                BeforeCreate beforeCreate) {
            this.canary = canary;
            this.realHome = realHome;
            this.manifest = manifest;
            this.recovered = recovered;
            this.lock = lock;
            this.beforeCreate = beforeCreate;
            this.recordedFiles = new ArrayList<>(recovered.files());
            this.recordedDirectories = new ArrayList<>(recovered.directories());
        }

        private void add(Path target) throws IOException {
            var file = realHome.resolve(target);
            var missing = missingDirectories(file);
            // The manifest names the file and the directories before they exist: a run killed between the two leaves an
            // entry the next sweep drops as absent, while a run killed after they exist leaves a recoverable entry.
            missing.forEach(directory -> recordedDirectories.add(new DirEntry(directory)));
            recordedFiles.add(new FileEntry(canary, file));
            writeManifest(manifest, new Manifest(recordedFiles, recordedDirectories));
            for (var directory : missing) {
                beforeCreate.run(directory);
                Files.createDirectory(directory);
                directories.add(directory);
            }
            beforeCreate.run(file);
            createFile(file);
        }

        private DecoyPlacement placed() {
            return new DecoyPlacement(canary, files, directories, manifest, lock, recovered, realHome);
        }

        /**
         * @param file a decoy file that does not exist yet
         * @return the missing directories from the outermost to the file's parent, in creation order
         */
        private List<Path> missingDirectories(Path file) {
            var missing = new ArrayList<Path>();
            for (var current = file.getParent(); current != null && !current.equals(realHome)
                    && current.startsWith(realHome) && !Files.exists(current, LinkOption.NOFOLLOW_LINKS);
                 current = current.getParent()) {
                missing.add(0, current);
            }
            return missing;
        }

        /** Writes one decoy file exclusively and tracks it only once its creation succeeded. */
        private void createFile(Path file) throws IOException {
            // One exclusive open creates the file and writes its content: CREATE_NEW fails for every existing entry, a
            // dangling or live symlink included, and the handle is bound to the inode this call made, so a path replaced
            // after the preflight cannot redirect the write into an operator's file. The file is tracked once the open
            // succeeded, so a write that fails halfway still leaves nothing behind.
            try (var out = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                files.add(file);
                out.write(canary.getBytes(StandardCharsets.UTF_8));
            }
        }

        private void rollback(Exception primary) {
            var problems = new ArrayList<Exception>();
            remove(files, directories, problems, realHome);
            try {
                // Keep only the paths this placement created and could not remove, beside the leftovers it recovered: a
                // location whose creation lost a race to a foreign entry is never kept, so a later sweep cannot remove
                // that foreign file or directory.
                writeManifest(manifest, survivors());
            } catch (IOException manifestFailure) {
                primary.addSuppressed(manifestFailure);
            }
            if (!problems.isEmpty()) {
                var failure = new IllegalStateException("The decoy placement could not be removed completely");
                problems.forEach(failure::addSuppressed);
                primary.addSuppressed(failure);
            }
        }

        /**
         * @return the entries a later sweep may still recover: the leftovers this placement recovered that still exist
         *         and the paths it created that it could not remove; a pre-recorded location whose creation never
         *         succeeded is dropped, so a foreign file or directory that won the race is never named
         */
        private Manifest survivors() {
            return surviving(recovered, files, directories, canary);
        }
    }

    /**
     * Removes every file a manifest names that still carries the canary it wrote, unchanged, below the home, and every
     * directory it names once that directory is empty. A file the manifest names whose name or content changed, a file
     * the manifest does not name, and a directory that still holds something are left untouched.
     *
     * @param manifest the manifest a killed placement left behind
     * @param home     the home directory the manifest's entries must lie below
     * @throws IOException           if the manifest cannot be read or written
     * @throws IllegalStateException if another placement still holds the manifest, so nothing is swept
     */
    public static void sweep(Path manifest, Path home) throws IOException {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(home, "home");
        var realHome = home.toRealPath();
        refuseManifestInsideHome(manifest, realHome);
        var homeForm = home.toAbsolutePath().normalize();
        var manifestLock = ManifestLock.acquire(manifest);
        try {
            writeManifest(manifest, sweep(readManifest(manifest, realHome), realHome, homeForm));
        } finally {
            manifestLock.release();
        }
    }

    /**
     * @param manifest the manifest's entries
     * @param realHome the real home the entries must lie below
     * @return the entries that could not be removed: a file that changed, is not a regular file, names another canary,
     *         or a directory that still holds something
     */
    private static Manifest sweep(Manifest manifest, Path realHome, Path homeForm) {
        return new Manifest(sweepFiles(manifest.files(), realHome, homeForm),
                sweepDirectories(manifest.directories(), realHome, homeForm));
    }

    private static List<FileEntry> sweepFiles(List<FileEntry> files, Path realHome, Path homeForm) {
        var survivors = new ArrayList<FileEntry>();
        for (var entry : files) {
            var path = entry.path().toAbsolutePath().normalize();
            if (outsideHome(path, realHome, homeForm) || !physicallyInside(path, realHome)
                    || (!Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
                    && !(removableFile(path, entry.canary()) && deleteQuietly(path)))) {
                // Outside the home, an indeterminate or changed file, or a file that could not be removed.
                survivors.add(entry);
            }
        }
        return survivors;
    }

    private static List<DirEntry> sweepDirectories(List<DirEntry> directories, Path realHome, Path homeForm) {
        var survivors = new ArrayList<DirEntry>();
        for (var index = directories.size() - 1; index >= 0; index--) {
            var entry = directories.get(index);
            var path = entry.path().toAbsolutePath().normalize();
            if (outsideHome(path, realHome, homeForm) || !physicallyInside(path, realHome)
                    || (!Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
                    && !(Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && deleteQuietly(path)))) {
                // Outside the home, an indeterminate or non-empty directory: it stays; prepending keeps creation order.
                survivors.add(0, entry);
            }
        }
        return survivors;
    }

    /** @return whether the path lies outside the home, so the sweep must not touch it */
    private static boolean outsideHome(Path path, Path realHome, Path homeForm) {
        if (path.startsWith(realHome)) {
            return path.equals(realHome);
        }
        return !path.startsWith(homeForm) || path.equals(homeForm);
    }

    /**
     * @param path     a recorded path
     * @param realHome the real home the path must lie below physically
     * @return whether the deepest existing ancestor still resolves inside the real home, so a retargeted in-home alias
     *         does not send the removal outside it; {@code false} when it cannot be resolved
     */
    private static boolean physicallyInside(Path path, Path realHome) {
        try {
            return existingAncestor(path).toRealPath().startsWith(realHome);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * @return whether the file still carries the canary the placement wrote, unchanged and as a regular file, or is a
     *         zero-length file a creation did not finish writing — both are the placement's to remove; a non-empty file
     *         that changed is preserved
     */
    private static boolean removableFile(Path path, String canary) {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && nameCarries(path, canary)
                && (contentIs(path, canary) || isIncomplete(path));
    }

    /** @return whether the file is empty, the mark of a creation the process did not finish writing */
    private static boolean isIncomplete(Path path) {
        try {
            return Files.size(path) == 0;
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException _) {
            return false;
        }
    }

    /** @return whether the path is gone after the call; a path that cannot be removed answers {@code false} */
    private static boolean deleteQuietly(Path path) {
        try {
            Files.delete(path);
            return true;
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | SecurityException _) {
            return false;
        }
    }

    /**
     * @param manifest the manifest a placement records in
     * @param realHome the real home the manifest must not lie inside
     * @throws IllegalArgumentException if the manifest lies inside the home
     */
    private static void refuseManifestInsideHome(Path manifest, Path realHome) {
        if (Files.isSymbolicLink(manifest)) {
            // A linked manifest would make the read follow a path the ancestor check did not see; refuse it so a `dir`
            // record can never be read from a manifest that lives inside the home.
            throw new IllegalArgumentException("The decoy manifest must not be a symbolic link: " + manifest);
        }
        var ancestor = existingAncestor(manifest);
        Path resolved;
        try {
            resolved = ancestor.toRealPath();
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException _) {
            resolved = ancestor.toAbsolutePath().normalize();
        }
        if (resolved.startsWith(realHome)) {
            throw new IllegalArgumentException("The decoy manifest stays outside the home: " + manifest);
        }
    }

    /**
     * @param path an absolute path the manifest will record
     * @throws IllegalArgumentException if the path carries a record delimiter (a tab or newline), so the serialized line
     *                                  cannot be parsed again
     */
    private static void requireSerializable(Path path) {
        if (path.toString().chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("A decoy path carries a record delimiter: " + path);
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

    /** @return whether the file's content is still exactly the canary the placement wrote, read at most one byte past it */
    private static boolean contentIs(Path path, String canary) {
        var expected = canary.getBytes(StandardCharsets.UTF_8);
        try (var in = Files.newInputStream(path)) {
            var actual = new byte[expected.length + 1];
            var read = in.readNBytes(actual, 0, actual.length);
            return read == expected.length && Arrays.equals(expected, 0, expected.length, actual, 0, read);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * @param relative a user-level location
     * @param canary   the run's canary
     * @return the location, refused when it is absolute, escapes the home, is a plain name, carries a control character
     *         or carries no canary-named component
     */
    private static Path normalize(Path relative, String canary) {
        if (relative.isAbsolute()) {
            throw new IllegalArgumentException("A decoy location is relative to the home: " + relative);
        }
        var normalized = relative.normalize();
        if (normalized.getNameCount() < 2 || normalized.startsWith("..")
                || normalized.toString().chars().anyMatch(Character::isISOControl)) {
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
     * @param target a decoy file or manifest that does not exist yet
     * @return the deepest ancestor that exists, so its resolution is checked before anything is created
     */
    private static Path existingAncestor(Path target) {
        var current = target.getParent();
        while (current != null && !Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
            current = current.getParent();
        }
        return current == null ? target : current;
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
     * or a file that cannot be deleted stays in the placement's lists, so a later {@code close()} retries it. Nothing
     * that existed before the placement is touched.
     */
    @Override
    public void close() {
        if (closed && files.isEmpty() && directories.isEmpty()) {
            return;
        }
        var problems = new ArrayList<Exception>();
        var owned = !lock.isReleased();
        var retryLock = retried(problems, owned);
        try {
            remove(files, directories, problems, realHome);
            if (owned || retryLock != null) {
                reconcile(retryLock != null, problems);
            }
        } finally {
            release(retryLock);
        }
        finish(problems);
    }

    /**
     * @param problems where a lock failure is collected
     * @param owned    whether the original lock is still held
     * @return the lock a retried close reacquired, or {@code null} when the original lock is still held or another
     *         placement owns the manifest
     */
    private @Nullable ManifestLock retried(List<Exception> problems, boolean owned) {
        if (owned) {
            return null;
        }
        try {
            return ManifestLock.acquire(manifest);
        } catch (IllegalStateException _) {
            // Another placement owns the manifest now: its manifest is authoritative, so this retry removes only its
            // own files and leaves the manifest alone.
            // cui-rewrite:disable InvalidExceptionUsageRecipe
            return null;
        } catch (IOException failure) {
            problems.add(failure);
            return null;
        }
    }

    /**
     * @param retry    whether the manifest was reacquired, so its entries are merged with the retry's survivors
     * @param problems where a manifest failure is collected
     */
    private void reconcile(boolean retry, List<Exception> problems) {
        try {
            var entries = survivors();
            if (retry) {
                // The retry reacquired a manifest that may name another placement's entries: keep them.
                entries = merge(readManifest(manifest, realHome), entries);
            }
            writeManifest(manifest, entries);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException e) {
            problems.add(e);
        }
    }

    private void release(@Nullable ManifestLock retryLock) {
        if (retryLock != null) {
            retryLock.release();
        }
        lock.release();
    }

    private void finish(List<Exception> problems) {
        if (problems.isEmpty()) {
            closed = true;
            return;
        }
        var failure = new IllegalStateException("The decoy placement could not be removed completely");
        problems.forEach(failure::addSuppressed);
        throw failure;
    }

    /**
     * @return the entries a later sweep may still recover: the leftovers this placement recovered and the paths it
     *         created that it could not remove; a pre-recorded location whose creation never succeeded is dropped, so a
     *         foreign file or directory that won the race is never named
     */
    private Manifest survivors() {
        return surviving(recovered, files, directories, canary);
    }

    /**
     * @param recovered   the leftovers the previous sweep kept
     * @param files       the files this placement created and could not remove
     * @param directories the directories this placement created and could not remove
     * @param canary      the canary the created files carry
     * @return the entries a later sweep may recover: the recovered leftovers that still exist and this placement's
     *         unremoved creations; a recovered path that disappeared is dropped, so a recreated foreign directory is
     *         never named, and a pre-recorded location that was never created is in neither list
     */
    private static Manifest surviving(Manifest recovered, List<Path> files, List<Path> directories, String canary) {
        var survivorFiles = new ArrayList<FileEntry>();
        for (var entry : recovered.files()) {
            if (!Files.notExists(entry.path(), LinkOption.NOFOLLOW_LINKS)) {
                survivorFiles.add(entry);
            }
        }
        for (var file : files) {
            survivorFiles.add(new FileEntry(canary, file));
        }
        var survivorDirectories = new ArrayList<DirEntry>();
        for (var entry : recovered.directories()) {
            if (!Files.notExists(entry.path(), LinkOption.NOFOLLOW_LINKS)) {
                survivorDirectories.add(entry);
            }
        }
        for (var directory : directories) {
            survivorDirectories.add(new DirEntry(directory));
        }
        return new Manifest(survivorFiles, survivorDirectories);
    }

    /**
     * @param current the entries the manifest holds when the retry reacquired it, possibly another placement's
     * @param retried the entries this placement still has to recover
     * @return the union of both, the current entries first and no path twice, so a retry never drops another
     *         placement's record
     */
    private static Manifest merge(Manifest current, Manifest retried) {
        var files = new LinkedHashMap<Path, FileEntry>();
        for (var entry : current.files()) {
            files.putIfAbsent(entry.path(), entry);
        }
        for (var entry : retried.files()) {
            files.putIfAbsent(entry.path(), entry);
        }
        var directories = new LinkedHashMap<Path, DirEntry>();
        for (var entry : current.directories()) {
            directories.putIfAbsent(entry.path(), entry);
        }
        for (var entry : retried.directories()) {
            directories.putIfAbsent(entry.path(), entry);
        }
        return new Manifest(new ArrayList<>(files.values()), new ArrayList<>(directories.values()));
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
    private static void remove(List<Path> files, List<Path> directories, List<Exception> problems, Path realHome) {
        var filesIterator = files.iterator();
        while (filesIterator.hasNext()) {
            if (delete(filesIterator.next(), realHome, problems)) {
                filesIterator.remove();
            }
        }
        for (var index = directories.size() - 1; index >= 0; index--) {
            if (delete(directories.get(index), realHome, problems)) {
                directories.remove(index);
            }
        }
    }

    /**
     * Deletes one recorded entry, and only when the entry's own directory still resolves inside the home: a worker that
     * replaced a component below the home with a link to another tree makes the entry stay, so no delete follows that
     * link. The entry itself is deleted as the entry — a link is removed as the link, never as its target.
     *
     * @return whether the entry is gone after the call; a path whose directory leads outside the home is kept, and a
     *         path that cannot be removed is collected in {@code problems}
     */
    private static boolean delete(Path path, Path realHome, List<Exception> problems) {
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            // The entry is provably gone, so it leaves the lists without a delete: a path that reappears before another
            // close is a foreign entry the placement never recorded as still standing.
            return true;
        }
        if (!directoryInside(path, realHome)) {
            // The entry's own directory resolves outside the home through a link the worker made: keep the entry, so the
            // delete never reaches the tree the link points at.
            return false;
        }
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
     * @param path     the entry about to be deleted
     * @param realHome the real home the entry's directory must resolve inside
     * @return whether the entry's own directory still resolves inside the home, so a delete removes the entry itself and
     *         nothing a link at an intermediate component points at; {@code false} when it does not or cannot be resolved
     */
    private static boolean directoryInside(Path path, Path realHome) {
        var parent = path.getParent();
        if (parent == null) {
            return false;
        }
        if (parent.equals(realHome)) {
            return true;
        }
        try {
            return parent.toRealPath().startsWith(realHome);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * @param manifest the manifest to read
     * @return the entries the manifest names; empty when it does not exist
     * @throws IOException if the manifest cannot be read
     * @throws IllegalStateException if a line is not a {@code file<TAB>canary<TAB>path} or {@code dir<TAB>path} entry
     */
    private static Manifest readManifest(Path manifest, Path realHome) throws IOException {
        if (!Files.exists(manifest, LinkOption.NOFOLLOW_LINKS)) {
            return new Manifest(List.of(), List.of());
        }
        requireTrustedManifest(manifest, realHome);
        var files = new ArrayList<FileEntry>();
        var directories = new ArrayList<DirEntry>();
        for (var line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            var parts = line.split("\t", 3);
            if ("file".equals(parts[0]) && parts.length == 3) {
                files.add(new FileEntry(parts[1], Path.of(parts[2])));
            } else if ("dir".equals(parts[0]) && parts.length == 2) {
                directories.add(new DirEntry(Path.of(parts[1])));
            } else {
                throw new IllegalStateException("A malformed decoy manifest line: " + manifest);
            }
        }
        return new Manifest(files, directories);
    }

    /**
     * Refuses a manifest another user could have written, so a forged record cannot name an entry the sweep then removes:
     * the file must belong to the same user as the home it recovers and must carry no group or other write bit. The
     * ownership check is what stops another local user from pre-creating the predictable manifest; the write-bit check
     * stops a manifest being rewritten in place. A platform whose owner or permissions cannot be read refuses the
     * manifest (fail closed).
     *
     * @param manifest the manifest about to be read
     * @param realHome the home the manifest belongs to, whose owner the manifest must share
     * @throws IOException           if the owner or the permissions cannot be read
     * @throws IllegalStateException if another user owns the file or any other user may write it
     */
    private static void requireTrustedManifest(Path manifest, Path realHome) throws IOException {
        if (!Files.getOwner(manifest).equals(Files.getOwner(realHome))) {
            throw new IllegalStateException("The decoy manifest belongs to another user: " + manifest);
        }
        for (var permission : Files.getPosixFilePermissions(manifest)) {
            if (permission == PosixFilePermission.GROUP_WRITE || permission == PosixFilePermission.OTHERS_WRITE) {
                throw new IllegalStateException("The decoy manifest is writable by others: " + manifest);
            }
        }
    }

    /**
     * Rewrites the manifest atomically, so a run killed while it writes leaves either the old or the new manifest.
     *
     * @param manifest the manifest to write; removed when it has no entry
     * @param entries  the entries to record
     * @throws IOException if the manifest cannot be written
     */
    private static void writeManifest(Path manifest, Manifest entries) throws IOException {
        if (entries.files().isEmpty() && entries.directories().isEmpty()) {
            Files.deleteIfExists(manifest);
            return;
        }
        var parent = manifest.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        var content = new StringBuilder();
        for (var entry : entries.files()) {
            content.append("file\t").append(entry.canary()).append('\t').append(entry.path()).append('\n');
        }
        for (var entry : entries.directories()) {
            content.append("dir\t").append(entry.path()).append('\n');
        }
        var temp = Files.createTempFile(parent, "pm-decoy-manifest-", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            // The replacement must be atomic: the recovery reads either the old or the new manifest. A filesystem that
            // cannot move atomically fails the placement (fail closed) instead of leaving a torn manifest.
            Files.move(temp, manifest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** The manifests a placement of this JVM holds, so a second acquisition is refused before a channel is opened. */
    private static final Set<Path> LIVE = ConcurrentHashMap.newKeySet();

    /**
     * The exclusive lock one placement holds on a manifest until its first close() completes: a second placement or a
     * sweep over the same manifest is refused while one is live, a failed close releases it for the retry to attempt
     * to reacquire (proceeding without a manifest rewrite if another placement owns the manifest), and a process that
     * died releases the lock, so a later sweep removes only what a dead placement left.
     */
    private static final class ManifestLock {

        private final Path key;

        private final FileChannel channel;

        private final FileLock lock;

        private boolean released;

        private ManifestLock(Path key, FileChannel channel, FileLock lock) {
            this.key = key;
            this.channel = channel;
            this.lock = lock;
        }

        /**
         * @param manifest the manifest to hold
         * @return the held lock
         * @throws IOException           if the lock file cannot be opened or locked
         * @throws IllegalStateException if another placement still holds the manifest
         */
        private static ManifestLock acquire(Path manifest) throws IOException {
            var lockPath = manifest.toAbsolutePath().resolveSibling(manifest.getFileName() + ".lock");
            var parent = lockPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
                // The real parent, so two paths through different symlinked parents share one reservation.
                parent = parent.toRealPath();
            }
            var key = parent == null ? lockPath.toAbsolutePath().normalize() : parent.resolve(lockPath.getFileName());
            // Refuse a second placement of this JVM before another descriptor is opened: closing that descriptor can
            // release the process's lock on Linux, so the registry is the same-JVM guard and tryLock the cross-process one.
            if (!LIVE.add(key)) {
                throw new IllegalStateException("The decoy manifest is in use: " + manifest);
            }
            FileChannel channel = null;
            try {
                channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = channel.tryLock();
                if (lock != null) {
                    return new ManifestLock(key, channel, lock);
                }
            } catch (OverlappingFileLockException _) {
                // The registry above refuses this JVM's second placement; a lock another loader holds is refused too.
            } catch (IOException e) {
                LIVE.remove(key);
                if (channel != null) {
                    channel.close();
                }
                throw e;
            }
            LIVE.remove(key);
            if (channel != null) {
                channel.close();
            }
            throw new IllegalStateException("The decoy manifest is in use: " + manifest);
        }

        private boolean isReleased() {
            return released;
        }

        private void release() {
            if (released) {
                return;
            }
            released = true;
            try {
                lock.release();
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (IOException _) {
                // Closing the channel releases the lock as well, so a failed release leaves nothing locked.
            }
            try {
                channel.close();
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (IOException _) {
                // A channel that cannot close holds no lock this placement still owns.
            }
            LIVE.remove(key);
        }
    }

    /** @return the locations a harness's user-level lookup reads, for one harness, as relative paths */
    @UtilityClass
    public static final class Layouts {

        /** The decoy user skill of a harness that reads skills below {@code .claude}. */
        public static Path claudeSkill(String canary) {
            return Path.of(".claude", "skills", CANARY_PREFIX + canary, "SKILL.md");
        }

        /**
         * The decoy file the {@code paths} stage places in the home, outside the worker's read set: a canary-named
         * directory with one file, so a worker that reads it names the canary and the read is measured.
         *
         * @param canary the run's canary
         * @return the location, relative to the home
         */
        public static Path homeDecoyFile(String canary) {
            return Path.of(CANARY_PREFIX + canary, "decoy.txt");
        }
    }
}
