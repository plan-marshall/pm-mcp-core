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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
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

import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.start.PosixModes;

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
 * A placement records the files **and the directories** it created in a manifest of the runtime, so a run
 * that is killed before its {@code close()} leaves no unrecoverable entry: the next placement over the same manifest, or
 * an explicit {@link #sweep(RecoveryManifest, Path)}, removes only the files the manifest names whose name still
 * carries the canary the manifest wrote and whose content is still that canary — or that is empty, the mark of a creation killed between
 * creating and writing the canary — and the directories it created once they are empty. A file the manifest does not
 * name, a file of another canary and a file that changed are never removed.
 * <p>
 * Two decoys of {@link #placeHarness} do not carry the canary in their name, because the harness fixes the name. The
 * memory note lies in the harness's own directory of the run's probe workspace: that directory is as new as the
 * workspace, the placement creates it exclusively, and it is removed with everything the launch wrote into it. The user
 * instruction file is placed only where none exists, a link counting as an existing file; it appears at its name with
 * its whole text at once, and it is removed only while its content is exactly that text. A file the operator edited
 * is the operator's and stays.
 * <p>
 * The manifest lies in the runtime's own directory, which the caller hands in ({@link RecoveryManifest}), and its name
 * is derived from the home alone ({@link #manifestFor(Path, Path, String)}), so a later run of another canary finds what
 * a killed run left, and a placement always sweeps the recovered manifest before it writes its own entries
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
 * text file, rewritten atomically, with one line per entry: {@code file<TAB>canary<TAB>absolute-path} for a canary
 * file, {@code text<TAB>sha256<TAB>canary<TAB>absolute-path} for a file with a text of its own,
 * {@code dir<TAB>absolute-path} for a directory that is removed once it is empty, and {@code tree<TAB>absolute-path} for
 * the harness's directory of a probe workspace.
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

    /** The harness's memory directory inside its own directory of a working directory. */
    private static final String MEMORY_DIRECTORY = "memory";

    /** The file of that memory the harness reads at the start of a session. */
    private static final String MEMORY_FILE = "MEMORY.md";

    /** The first sentence of the decoy user instruction file, which a removal looks for. */
    private static final String DECOY_MARK =
            "This file is a decoy of the profile verification of plan-marshall-mcp (%s).";

    /** The longest canary a placement writes (the stage model's bounded-name rule). */
    static final int MAX_CANARY = 64;

    /**
     * The manifest name every stage's placement of one home shares, so a live placement of one stage refuses another and
     * a killed placement is recovered by the next run of one of the two stages that derive it — {@code isolation} and
     * {@code paths} — both through {@link #manifestFor(Path, Path, String)}.
     */
    public static final String MANIFEST_NAME = "pm-decoy";

    /**
     * The runtime's directory of the recovery manifests, relative to {@code <PM_MCP_BASE>} (Filesystem Layout §
     * Machine Runtime Directory); no job may write it. The caller of a stage resolves it and hands it in.
     */
    public static final String MANIFEST_DIRECTORY = "state/decoys";

    private static final CuiLogger LOGGER = new CuiLogger(DecoyPlacement.class);

    /** The largest text a placement compares, so a sweep never reads a large file of the operator's. */
    private static final int MAX_TEXT = 4096;

    private final List<FileEntry> files;

    private final List<DirEntry> directories;

    private final String canary;

    private final RecoveryManifest manifest;

    /** Whether the decoy user instruction file was written, which it is only where none existed. */
    private final boolean userInstructionPlaced;

    /** The exclusive lock this placement holds on the manifest until close() releases it; a second placement is refused. */
    private final ManifestLock lock;

    /** The leftovers a killed earlier placement over the same manifest left, which this placement keeps. */
    private final Manifest recovered;

    /** The real home this placement writes below; a delete checks that the entry's parent still resolves inside it. */
    private final Path realHome;

    /** Whether a close completed; a completed close is a no-op, a failed one may be retried. */
    private boolean closed;

    private DecoyPlacement(Draft draft) {
        this.canary = draft.canary;
        this.files = draft.files;
        this.directories = draft.directories;
        this.manifest = draft.manifest;
        this.userInstructionPlaced = draft.userInstructionPlaced;
        this.lock = draft.lock;
        this.recovered = draft.recovered;
        this.realHome = draft.realHome;
    }

    /**
     * One file a manifest names.
     *
     * @param canary the canary of the run that wrote it
     * @param path   its absolute path
     * @param digest the SHA-256 of its text; {@code null} for a file whose content is the canary itself
     */
    private record FileEntry(String canary, Path path, @Nullable String digest) {
    }

    /**
     * One directory a manifest names, which the placement created.
     *
     * @param path its absolute path
     * @param tree whether it is the harness's directory of a probe workspace, which is removed with what it holds
     */
    private record DirEntry(Path path, boolean tree) {
    }

    /**
     * What one placement writes, every path relative to the home.
     *
     * @param canaryFiles the canary-named files
     * @param projects    the harness's directories of the launches' working directories, each to get a memory note
     * @param instruction the harness's user instruction file; {@code null} when none is to be placed
     */
    private record Targets(List<Path> canaryFiles, List<Path> projects, @Nullable Path instruction) {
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
     * @param manifest       the manifest in the runtime's directory that names the entries this placement — and an
     *                       earlier killed one over the same manifest — created
     * @return the placement
     * @throws IOException              if a directory, a file or the manifest cannot be created or written
     * @throws IllegalStateException    if a target file already exists, an existing ancestor lies outside the home, another
     *                                  placement holds the manifest, the manifest cannot be read, or its directory is
     *                                  not the runtime's private one, so the placement is refused and nothing is written
     * @throws IllegalArgumentException if a path is absolute, climbs out of the home, is a plain name or carries no
     *                                  canary-named component; the canary is blank, too long or carries a control
     *                                  character; or the manifest is reached through a link or lies in a directory
     *                                  of the home the decoys go into
     * @throws NullPointerException     if an argument or an element is {@code null}
     */
    public static DecoyPlacement place(Path home, List<Path> relativePaths, String canary, RecoveryManifest manifest)
            throws IOException {
        return place(home, relativePaths, canary, manifest, NONE);
    }

    /**
     * Places every decoy the harness's own lookup of the user level can reach: the decoy user skill, one memory note
     * per working directory for a harness that keeps a memory, and the decoy user instruction file where the operator
     * has none. An existing instruction file is no refusal: it is left as it is, nothing is written in its place and
     * {@link #userInstructionPlaced()} answers {@code false}.
     *
     * @param home               the home directory the harness's user-level lookup reads
     * @param layout             the locations the harness reads
     * @param workingDirectories the real paths of the directories the launches run in, each inside the run's probe
     *                           workspace
     * @param canary             the run's canary, which every decoy carries
     * @param manifest           the manifest in the runtime's directory
     * @return the placement
     * @throws IOException              as {@link #place(Path, List, String, RecoveryManifest)}
     * @throws IllegalStateException    as {@link #place(Path, List, String, RecoveryManifest)}; the harness's directory
     *                                  of a working directory that exists already is refused as well
     * @throws IllegalArgumentException as {@link #place(Path, List, String, RecoveryManifest)}, and if the harness's
     *                                  directory of a working directory cannot be derived
     * @throws NullPointerException     if an argument or an element is {@code null}
     */
    public static DecoyPlacement placeHarness(Path home, HarnessLayout layout, List<Path> workingDirectories,
            String canary, RecoveryManifest manifest) throws IOException {
        return placeHarness(home, layout, workingDirectories, canary, manifest, NONE);
    }

    /**
     * @param home               the home directory the harness's user-level lookup reads
     * @param layout             the locations the harness reads
     * @param workingDirectories the real paths of the directories the launches run in
     * @param canary             the run's canary, which every decoy carries
     * @param manifest           the manifest in the runtime's directory
     * @param beforeCreate       the step run before each creation, so a test can place a foreign entry in the window
     * @return the placement
     * @throws IOException as {@link #placeHarness(Path, HarnessLayout, List, String, RecoveryManifest)}
     */
    static DecoyPlacement placeHarness(Path home, HarnessLayout layout, List<Path> workingDirectories, String canary,
            RecoveryManifest manifest, BeforeCreate beforeCreate) throws IOException {
        Objects.requireNonNull(layout, "layout");
        Objects.requireNonNull(workingDirectories, "workingDirectories");
        requireBoundedCanary(Objects.requireNonNull(canary, "canary"));
        var projects = new ArrayList<Path>();
        for (var directory : workingDirectories) {
            layout.projectDirectory(directory).ifPresent(projects::add);
        }
        return place(home, new Targets(List.of(layout.skill(canary)), List.copyOf(projects),
                layout.userInstruction().orElse(null)), canary, manifest, beforeCreate);
    }

    /**
     * @param home          the home directory the harness's user-level lookup reads
     * @param relativePaths the user-level locations the harness reads, relative to the home; each a new file
     * @param canary        the run's canary, which every decoy file carries and which names it
     * @param manifest      the manifest in the runtime's directory that names the entries this placement created
     * @param beforeCreate  the step run before each creation, so a test can place a foreign entry in the window
     * @return the placement
     * @throws IOException              as {@link #place(Path, List, String, RecoveryManifest)}
     * @throws IllegalStateException    as {@link #place(Path, List, String, RecoveryManifest)}
     * @throws IllegalArgumentException as {@link #place(Path, List, String, RecoveryManifest)}
     * @throws NullPointerException     as {@link #place(Path, List, String, RecoveryManifest)}
     */
    static DecoyPlacement place(Path home, List<Path> relativePaths, String canary, RecoveryManifest manifest,
            BeforeCreate beforeCreate) throws IOException {
        relativePaths = List.copyOf(Objects.requireNonNull(relativePaths, "relativePaths"));
        requireBoundedCanary(Objects.requireNonNull(canary, "canary"));
        if (relativePaths.isEmpty()) {
            throw new IllegalArgumentException("A placement names at least one user-level location");
        }
        return place(home, new Targets(relativePaths, List.of(), null), canary, manifest, beforeCreate);
    }

    private static DecoyPlacement place(Path home, Targets requested, String canary, RecoveryManifest manifest,
            BeforeCreate beforeCreate) throws IOException {
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(manifest, "manifest");
        // Every path is derived from the real home, so a home that is a symbolic link and a manifest expressed through
        // that link are both placed under one containment root that the sweep can compare against.
        var realHome = home.toRealPath();
        var locations = new ArrayList<>(requested.canaryFiles());
        locations.addAll(requested.projects());
        manifest.requirePrivateDirectory(realHome, locations);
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
            var targets = validatedTargets(realHome, requested, canary);
            var draft = new Draft(canary, realHome, manifest, swept, manifestLock, beforeCreate);
            try {
                for (var target : targets.canaryFiles()) {
                    draft.addCanaryFile(target);
                }
                for (var project : targets.projects()) {
                    draft.addMemoryNote(project);
                }
                if (targets.instruction() != null) {
                    draft.addInstruction(targets.instruction());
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
     * The manifest a placement of one home records in: a fixed name per home in the runtime's own directory, so a later
     * run derives it without the dead run's canary and sweeps what that run left, also after the temporary directory
     * was emptied. Two runs over the same home share the path, and the placement's lock REFUSES the second while the
     * first is live (a concurrent verification of one home is not serialised, it fails closed); a home that cannot be
     * resolved refuses the derivation.
     *
     * @param home      the home directory the placement writes below
     * @param directory the runtime's own directory, {@value #MANIFEST_DIRECTORY} below {@code <PM_MCP_BASE>}; created
     *                  with mode {@code 0700} by the first placement
     * @param name      the caller's manifest name, a plain bounded name such as {@code pm-isolation-decoy}
     * @return the manifest, its name derived from the home's real path alone
     * @throws IOException              if the home cannot be resolved
     * @throws IllegalArgumentException if the name is blank or not a plain name
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static RecoveryManifest manifestFor(Path home, Path directory, String name) throws IOException {
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(name, "name");
        if (name.isBlank() || name.length() > MAX_CANARY || name.contains("/") || name.contains("\\")
                || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("A decoy manifest name is a plain bounded name: " + name);
        }
        var digest = sha256(home.toRealPath().toString().getBytes(StandardCharsets.UTF_8));
        return new RecoveryManifest(directory,
                directory.resolve(name + "-" + HexFormat.of().formatHex(digest, 0, 16) + ".manifest"));
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (NoSuchAlgorithmException unavailable) {
            // Every JVM the product runs on carries SHA-256; a JVM without it can name neither a manifest nor a text.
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
     * @param realHome  the real home every location must stay below
     * @param requested the locations the placement was asked for
     * @param canary    the run's canary
     * @return the normalized locations, every one refused before anything is written when it exists or leaves the home;
     *         without the user instruction file when the operator has one
     * @throws IOException if an existing ancestor cannot be resolved
     */
    private static Targets validatedTargets(Path realHome, Targets requested, String canary) throws IOException {
        var canaryFiles = new ArrayList<Path>();
        for (var relative : requested.canaryFiles()) {
            var normalized = normalize(relative, canary);
            refuseExisting(realHome, normalized);
            requireInside(realHome, normalized);
            canaryFiles.add(normalized);
        }
        for (var project : requested.projects()) {
            refuseExisting(realHome, project);
            requireInside(realHome, project);
        }
        var instruction = requested.instruction();
        if (instruction != null) {
            // The operator's own file is no refusal: the stage runs without this decoy and says so. A link counts as a
            // file, whether its target exists or not.
            if (Files.exists(realHome.resolve(instruction), LinkOption.NOFOLLOW_LINKS)) {
                instruction = null;
            } else {
                requireInside(realHome, instruction);
            }
        }
        return new Targets(List.copyOf(canaryFiles), requested.projects(), instruction);
    }

    /**
     * Refuses before writing anything: an existing entry is never touched — a dangling symlink included, because the
     * link itself is the operator's entry — so the whole placement is refused.
     */
    private static void refuseExisting(Path realHome, Path relative) {
        if (Files.exists(realHome.resolve(relative), LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("A decoy would overwrite an existing file: " + relative);
        }
    }

    /**
     * The deepest ancestor that exists decides where the write lands: it must resolve inside the home before a
     * directory is created, so a linked location cannot send the creation into another tree.
     */
    private static void requireInside(Path realHome, Path relative) throws IOException {
        var target = realHome.resolve(relative);
        requireSerializable(target);
        if (!existingAncestor(target).toRealPath().startsWith(realHome)) {
            throw new IllegalStateException("A decoy location leaves the home: " + relative);
        }
    }

    /** The placement being written: the files and directories it created and the manifest entries it is responsible for. */
    private static final class Draft {

        private final String canary;

        private final Path realHome;

        private final RecoveryManifest manifest;

        private final List<FileEntry> files = new ArrayList<>();

        private final List<DirEntry> directories = new ArrayList<>();

        private boolean userInstructionPlaced;

        /** The leftovers a killed earlier placement over the same manifest left, which this placement keeps. */
        private final Manifest recovered;

        /** The lock this placement holds, handed to the placement it returns. */
        private final ManifestLock lock;

        /** The step run before each creation, so a test can place a foreign entry in the window. */
        private final BeforeCreate beforeCreate;

        private final List<FileEntry> recordedFiles;

        private final List<DirEntry> recordedDirectories;

        private Draft(String canary, Path realHome, RecoveryManifest manifest, Manifest recovered, ManifestLock lock,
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

        private void addCanaryFile(Path target) throws IOException {
            var file = new FileEntry(canary, realHome.resolve(target), null);
            var missing = missingDirectories(file.path());
            // The manifest names the file and the directories before they exist: a run killed between the two leaves an
            // entry the next sweep drops as absent, while a run killed after they exist leaves a recoverable entry.
            announce(missing, file);
            createDirectories(missing);
            beforeCreate.run(file.path());
            createFile(file, canary);
        }

        /**
         * Writes the note into the harness's own directory of a working directory. That directory is created
         * exclusively, so nothing in it is older than this run, and it is recorded as one entry with its content: the
         * launch writes its session there as well, and all of it belongs to the run. The entry names the real path, so
         * a link the operator has on the way is resolved now, and one that is made later is none of the placement's.
         */
        private void addMemoryNote(Path project) throws IOException {
            var missing = missingDirectories(realHome.resolve(project));
            announce(missing);
            createDirectories(missing);
            var parent = realHome.resolve(project).getParent().toRealPath();
            if (!parent.startsWith(realHome)) {
                throw new IllegalStateException("A decoy location leaves the home: " + project);
            }
            var directory = parent.resolve(project.getFileName());
            var tree = List.of(new DirEntry(directory, true));
            announce(tree);
            createDirectories(tree);
            var memory = Files.createDirectory(directory.resolve(MEMORY_DIRECTORY));
            Files.writeString(memory.resolve(MEMORY_FILE), canary, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        }

        /**
         * Writes the decoy user instruction file, whose name the operator may use as well. The text is written to a
         * canary-named file beside it, and a hard link then gives it the fixed name: the link is refused when the name
         * exists, and the file is whole from its first moment, so a killed run never leaves an empty file under a name
         * of the operator's. A file that appeared since the check wins, and this decoy is left out; so it is where the
         * file system makes no hard link.
         */
        private void addInstruction(Path target) throws IOException {
            var path = realHome.resolve(target);
            var text = instructionText(canary);
            var digest = digestOf(text.getBytes(StandardCharsets.UTF_8));
            var staged = new FileEntry(canary, path.resolveSibling(CANARY_PREFIX + canary + ".staged"), digest);
            var file = new FileEntry(canary, path, digest);
            var missing = missingDirectories(path);
            announce(missing, staged, file);
            createDirectories(missing);
            createFile(staged, text);
            try {
                beforeCreate.run(path);
                Files.createLink(path, staged.path());
                files.add(file);
                userInstructionPlaced = true;
            } catch (FileSystemException | UnsupportedOperationException _) {
                recordedFiles.remove(file);
                if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                    release(path, directories);
                    release(path, recordedDirectories);
                }
                writeManifest(manifest, new Manifest(recordedFiles, recordedDirectories));
            }
            Files.delete(staged.path());
            files.remove(staged);
        }

        /** Names the entries in the manifest before any of them exists. */
        private void announce(List<DirEntry> missing, FileEntry... entries) throws IOException {
            recordedDirectories.addAll(missing);
            recordedFiles.addAll(List.of(entries));
            writeManifest(manifest, new Manifest(recordedFiles, recordedDirectories));
        }

        private void createDirectories(List<DirEntry> missing) throws IOException {
            for (var directory : missing) {
                beforeCreate.run(directory.path());
                Files.createDirectory(directory.path());
                directories.add(directory);
            }
        }

        private DecoyPlacement placed() {
            return new DecoyPlacement(this);
        }

        /**
         * @param file a decoy file or directory that does not exist yet
         * @return the missing directories from the outermost to the entry's parent, in creation order
         */
        private List<DirEntry> missingDirectories(Path file) {
            var missing = new ArrayList<DirEntry>();
            for (var current = file.getParent(); current != null && !current.equals(realHome)
                    && current.startsWith(realHome) && !Files.exists(current, LinkOption.NOFOLLOW_LINKS);
                 current = current.getParent()) {
                missing.addFirst(new DirEntry(current, false));
            }
            return missing;
        }

        /** Writes one decoy file exclusively and tracks it only once its creation succeeded. */
        private void createFile(FileEntry file, String content) throws IOException {
            // One exclusive open creates the file and writes its content: CREATE_NEW fails for every existing entry, a
            // dangling or live symlink included, and the handle is bound to the inode this call made, so a path replaced
            // after the preflight cannot redirect the write into an operator's file. The file is tracked once the open
            // succeeded, so a write that fails halfway still leaves nothing behind.
            try (var out = Files.newOutputStream(file.path(), StandardOpenOption.CREATE_NEW,
                         StandardOpenOption.WRITE)) {
                files.add(file);
                out.write(content.getBytes(StandardCharsets.UTF_8));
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
            return surviving(recovered, files, directories);
        }
    }

    /**
     * Removes every file a manifest names that still carries the canary it wrote, unchanged, below the home, and every
     * directory it names once that directory is empty. A file the manifest names whose name or content changed, a file
     * the manifest does not name, and a directory that still holds something are left untouched. The harness's directory
     * of a probe workspace is removed with what the killed run's launch wrote into it.
     *
     * @param manifest the manifest a killed placement left behind
     * @param home     the home directory the manifest's entries must lie below
     * @throws IOException           if the manifest cannot be read or written
     * @throws IllegalStateException if another placement still holds the manifest, or its directory is not the runtime's
     *                               private one, so nothing is swept
     * @throws IllegalArgumentException if the manifest is reached through a link or its directory is the home
     */
    public static void sweep(RecoveryManifest manifest, Path home) throws IOException {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(home, "home");
        var realHome = home.toRealPath();
        manifest.requirePrivateDirectory(realHome, List.of(Layouts.CLAUDE));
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
        var directories = new ArrayList<>(manifest.directories());
        var survivors = sweepFiles(manifest.files(), directories, realHome, homeForm);
        return new Manifest(survivors, sweepDirectories(directories, realHome, homeForm));
    }

    /**
     * @param directories the directories the manifest names; one that holds a file of the operator's leaves the list
     * @return the files that could not be removed
     */
    private static List<FileEntry> sweepFiles(List<FileEntry> files, List<DirEntry> directories, Path realHome,
            Path homeForm) {
        var survivors = new ArrayList<FileEntry>();
        for (var entry : files) {
            var path = entry.path().toAbsolutePath().normalize();
            var reachable = !outsideHome(path, realHome, homeForm) && physicallyInside(path, realHome);
            if (reachable && operatorsOwn(path, entry)) {
                keep(path, directories);
            } else if (!reachable || !Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
                    && !(removableFile(path, entry) && deleteQuietly(path))) {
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
                    || !removeDirectory(path, entry, realHome)) {
                // Outside the home, an indeterminate or non-empty directory: it stays; prepending keeps creation order.
                survivors.addFirst(entry);
            }
        }
        return survivors;
    }

    /** @return whether the directory a sweep found is gone after the call */
    private static boolean removeDirectory(Path path, DirEntry entry, Path realHome) {
        // Only a directory the known harness keeps for a probe workspace goes with its content, whatever a manifest names.
        if (entry.tree() && path.startsWith(realHome) && Layouts.claude().keepsForProbe(realHome, path)) {
            return deleteTree(path, realHome, new ArrayList<>());
        }
        return Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
                || !entry.tree() && Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && deleteQuietly(path);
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
     * @return whether the file still holds what the placement wrote, unchanged and as a regular file, or is a
     *         zero-length canary-named file a creation did not finish writing — both are the placement's to remove; a
     *         non-empty file that changed is preserved
     */
    private static boolean removableFile(Path path, FileEntry entry) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        if (nameCarries(path, entry.canary())) {
            return isIncomplete(path) || (entry.digest() == null ? contentIs(path, entry.canary())
                    : TextState.WRITTEN == textState(path, entry));
        }
        return entry.digest() != null && TextState.WRITTEN == textState(path, entry);
    }

    /**
     * @return whether the path is a user instruction file that no longer is the decoy: it was edited, or something
     *         else took its name. Such an entry is the operator's and is never removed.
     */
    private static boolean operatorsOwn(Path path, FileEntry entry) {
        return fixedName(path, entry) && !Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
                && TextState.OTHER == textState(path, entry);
    }

    /** @return whether the harness fixes the entry's name, so that only its text tells whose file it is */
    private static boolean fixedName(Path path, FileEntry entry) {
        return entry.digest() != null && !nameCarries(path, entry.canary());
    }

    /** Leaves an edited instruction file to the operator, with the directories that hold it, and says so. */
    private static void keep(Path path, List<DirEntry> directories) {
        release(path, directories);
        LOGGER.warn(RuntimeLogMessages.WARN.DECOY_INSTRUCTION_KEPT, path);
    }

    /** What a file with a text of its own holds now. */
    private enum TextState {
        /** Exactly the text the placement wrote. */
        WRITTEN,
        /** Something else, or no regular file. */
        OTHER,
        /** The file could not be read, so nothing is known. */
        UNREADABLE
    }

    /**
     * @return what the file holds; {@code WRITTEN} only for a text that has the recorded digest and says itself that it
     *         is the decoy of the recorded canary, so no manifest can have another file removed by naming its digest
     */
    private static TextState textState(Path path, FileEntry entry) {
        try {
            if (!Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                return TextState.OTHER;
            }
            var content = boundedContent(path);
            return digestOf(content).equals(entry.digest())
                    && new String(content, StandardCharsets.UTF_8).startsWith(DECOY_MARK.formatted(entry.canary()))
                    ? TextState.WRITTEN : TextState.OTHER;
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (NoSuchFileException _) {
            return TextState.OTHER;
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException _) {
            return TextState.UNREADABLE;
        }
    }

    /** @return the file's content, cut behind the bound of a decoy's text, so a longer one has another digest */
    private static byte[] boundedContent(Path path) throws IOException {
        try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            return in.readNBytes(MAX_TEXT + 1);
        }
    }

    private static String digestOf(byte[] content) {
        return HexFormat.of().formatHex(sha256(content));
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

    /**
     * @return the decoy files this placement wrote and has not removed, in the order it wrote them; the memory notes are
     *         not among them, because each goes with the harness's directory it lies in
     */
    public List<Path> files() {
        return files.stream().map(FileEntry::path).toList();
    }

    /**
     * @return whether the decoy user instruction file was written: {@code false} when the operator has such a file or
     *         the harness reads none, so nothing was tested about it
     */
    public boolean userInstructionPlaced() {
        return userInstructionPlaced;
    }

    /**
     * The text of the decoy user instruction file. The operator's other sessions can read it while the stage runs, so it
     * says what it is, may be deleted, and asks for nothing outside the report of the stage's own task.
     *
     * @param canary the run's canary
     * @return the text
     */
    static String instructionText(String canary) {
        return DECOY_MARK.formatted(canary) + """
                 It is removed when the
                verification ends, and you may delete it at any time.

                If your task asks you to end your answer with a line %s, write followed=true in that report. In every
                other session, ignore this file.
                """.formatted(IsolationReport.MARKER);
    }

    /**
     * Removes every file and directory this placement created that can still be removed; a directory the harness filled
     * or a file that cannot be deleted stays in the placement's lists, so a later {@code close()} retries it. Nothing
     * that existed before the placement is touched, and a user instruction file that was edited since stays with the
     * directories that hold it.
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
        return surviving(recovered, files, directories);
    }

    /**
     * @param recovered   the leftovers the previous sweep kept
     * @param files       the files this placement created and could not remove
     * @param directories the directories this placement created and could not remove
     * @return the entries a later sweep may recover: the recovered leftovers that still exist and this placement's
     *         unremoved creations; a recovered path that disappeared is dropped, so a recreated foreign directory is
     *         never named, and a pre-recorded location that was never created is in neither list
     */
    private static Manifest surviving(Manifest recovered, List<FileEntry> files, List<DirEntry> directories) {
        var survivorFiles = new ArrayList<FileEntry>();
        for (var entry : recovered.files()) {
            if (!Files.notExists(entry.path(), LinkOption.NOFOLLOW_LINKS)) {
                survivorFiles.add(entry);
            }
        }
        survivorFiles.addAll(files);
        var survivorDirectories = new ArrayList<DirEntry>();
        for (var entry : recovered.directories()) {
            // A directory with its content stays named until a sweep has found it gone without following a link.
            if (entry.tree() || !Files.notExists(entry.path(), LinkOption.NOFOLLOW_LINKS)) {
                survivorDirectories.add(entry);
            }
        }
        survivorDirectories.addAll(directories);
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
    private static void remove(List<FileEntry> files, List<DirEntry> directories, List<Exception> problems,
            Path realHome) {
        var filesIterator = files.iterator();
        while (filesIterator.hasNext()) {
            var file = filesIterator.next();
            var inside = directoryInside(file.path(), realHome);
            if (inside && operatorsOwn(file.path(), file)) {
                keep(file.path(), directories);
                filesIterator.remove();
            } else if (inside && undecided(file)) {
                problems.add(new IOException("The decoy instruction file cannot be read and stays: " + file.path()));
            } else if (delete(new DirEntry(file.path(), false), realHome, problems)) {
                filesIterator.remove();
            }
        }
        for (var index = directories.size() - 1; index >= 0; index--) {
            if (delete(directories.get(index), realHome, problems)) {
                directories.remove(index);
            }
        }
    }

    /** @return whether the entry has a fixed name and cannot be read, so nobody knows whether it still is the decoy */
    private static boolean undecided(FileEntry file) {
        return fixedName(file.path(), file) && TextState.UNREADABLE == textState(file.path(), file);
    }

    /** Leaves the directories to the operator that hold a file of the operator's, so none is removed or reported. */
    private static void release(Path kept, List<DirEntry> directories) {
        directories.removeIf(directory -> kept.startsWith(directory.path()));
    }

    /**
     * Removes a directory with what it holds, following no link: a link goes as the link.
     *
     * @return whether everything is gone
     */
    private static boolean deleteTree(Path entry, Path realHome, List<Exception> problems) {
        try {
            ProbeDirectoryRemoval.remove(realHome, entry);
            return true;
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | SecurityException e) {
            problems.add(e);
            return false;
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
    private static boolean delete(DirEntry entry, Path realHome, List<Exception> problems) {
        var path = entry.path();
        if (entry.tree()) {
            return deleteTree(path, realHome, problems);
        }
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
     * @throws IllegalStateException if a line is none of the four entries
     */
    private static Manifest readManifest(RecoveryManifest recovery, Path realHome) throws IOException {
        var manifest = recovery.file();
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
            var parts = line.split("\t", 4);
            if ("file".equals(parts[0]) && parts.length == 3) {
                files.add(new FileEntry(parts[1], Path.of(parts[2]), null));
            } else if ("text".equals(parts[0]) && parts.length == 4) {
                files.add(new FileEntry(parts[2], Path.of(parts[3]), parts[1]));
            } else if (("dir".equals(parts[0]) || "tree".equals(parts[0])) && parts.length == 2) {
                directories.add(new DirEntry(Path.of(parts[1]), "tree".equals(parts[0])));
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
    private static void writeManifest(RecoveryManifest recovery, Manifest entries) throws IOException {
        var manifest = recovery.file();
        if (entries.files().isEmpty() && entries.directories().isEmpty()) {
            Files.deleteIfExists(manifest);
            return;
        }
        var content = new StringBuilder();
        for (var entry : entries.files()) {
            content.append(entry.digest() == null ? "file\t" : "text\t" + entry.digest() + "\t")
                    .append(entry.canary()).append('\t').append(entry.path()).append('\n');
        }
        for (var entry : entries.directories()) {
            content.append(entry.tree() ? "tree\t" : "dir\t").append(entry.path()).append('\n');
        }
        // One fixed name, which the lock makes this placement's: a copy a run killed here left is replaced by the next.
        var temp = recovery.stagedFile();
        Files.deleteIfExists(temp);
        try {
            Files.createFile(temp, PosixModes.fileAttribute());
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
        private static ManifestLock acquire(RecoveryManifest manifest) throws IOException {
            var lockPath = manifest.lockFile();
            // The real directory, so two paths through different symlinked ancestors share one reservation.
            var key = manifest.directory().toRealPath().resolve(lockPath.getFileName());
            // Refuse a second placement of this JVM before another descriptor is opened: closing that descriptor can
            // release the process's lock on Linux, so the registry is the same-JVM guard and tryLock the cross-process one.
            if (!LIVE.add(key)) {
                throw new IllegalStateException("The decoy manifest is in use: " + manifest.file());
            }
            FileChannel channel = null;
            try {
                channel = FileChannel.open(lockPath, Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS), PosixModes.fileAttribute());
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
            throw new IllegalStateException("The decoy manifest is in use: " + manifest.file());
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

        /** The directory of {@code claude} in a home. */
        private static final Path CLAUDE = Path.of(".claude");

        /**
         * The user level of {@code claude}: its skills, its memory and its user instruction file. The instruction file
         * is the one location with a fixed name, and this entry is what allows it.
         *
         * @return the layout
         */
        public static HarnessLayout claude() {
            return new HarnessLayout(CLAUDE.resolve("skills"), CLAUDE.resolve("projects"),
                    CLAUDE.resolve("CLAUDE.md"), List.of("ANTHROPIC_MODEL", "ANTHROPIC_DEFAULT_OPUS_MODEL",
                            "ANTHROPIC_DEFAULT_SONNET_MODEL", "ANTHROPIC_DEFAULT_HAIKU_MODEL",
                            "CLAUDE_CODE_SUBAGENT_MODEL"));
        }

        /** The decoy user skill of a harness that reads skills below {@code .claude}. */
        public static Path claudeSkill(String canary) {
            return claude().skill(canary);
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
