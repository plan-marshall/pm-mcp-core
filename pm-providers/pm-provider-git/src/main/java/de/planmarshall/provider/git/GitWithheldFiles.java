/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import de.cuioss.git.document.core.RefusingFS;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.errors.NoWorkTreeException;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.WithheldFilesPort;

/**
 * The git adapter of {@link WithheldFilesPort}: it reads the ignored entries of every checkout through
 * {@link WorktreeStatusReader#ignoredEntries}, which reports a directory ignored as a whole as one entry and does not
 * enter it. A repository within a checkout, a submodule or a clone, is a checkout of its own.
 * <p>
 * A worktree that waits in {@code .marshall/local/renewals/} on its way to another file system
 * ({@link GitTreeRenewal}) is no worktree of git any more, so nothing tells its ignored files from the tracked ones. Every
 * file there whose name is a secret's is listed.
 *
 * @since 0.1
 */
public final class GitWithheldFiles implements WithheldFilesPort {

    /** The directory of the linked worktrees' administration below the common directory: git's own layout. */
    private static final String WORKTREES_DIRECTORY = "worktrees";

    /** The file of a linked worktree's administration that names the {@code .git} of the worktree: git's own layout. */
    private static final String POINTER_FILE = "gitdir";

    /** The name of a repository's directory in its main worktree, and of the pointer file in a linked one. */
    private static final String GIT_DIRECTORY = ".git";

    /** Where a worktree of the product waits while it is moved to another file system. */
    private static final Path RENEWALS = Path.of(".marshall", "local", "renewals");

    /** The configuration of the common directory's own worktree, beside {@code config}: git's own layout. */
    private static final String WORKTREE_CONFIGURATION = "config.worktree";

    private static final String CORE_SECTION = "core";
    private static final String BARE_KEY = "bare";

    /** The most bytes a worktree pointer is read for; a path is far shorter. */
    private static final int POINTER_LIMIT = 8192;

    private final GitOperations git;

    /**
     * What was found so far.
     *
     * @param checkouts the checkouts that were read, by their real path
     * @param secrets   the ignored entries whose name is a secret's
     * @param nested    the repositories found within a checkout, still to be read
     */
    private record Listing(Map<Path, Checkout> checkouts, SortedSet<Path> secrets, Queue<Path> nested) {
    }

    /**
     * A checkout that was read: the worktree its index entries are relative to, that index, and whether its repository
     * has linked worktrees.
     */
    private record Checkout(Path workTree, DirCache index, boolean linked) {

        private boolean tracks(Path file) {
            var names = StreamSupport.stream(workTree.relativize(file).spliterator(), false).map(Path::toString);
            return index.getEntry(names.collect(Collectors.joining("/"))) != null;
        }
    }

    /** @param git the operations the linked worktrees are listed with */
    public GitWithheldFiles(GitOperations git) {
        this.git = Objects.requireNonNull(git, "git");
    }

    @Override
    public List<Path> withheldFiles(List<Path> projectRoots) throws IOException {
        var listing = new Listing(new LinkedHashMap<>(), new TreeSet<>(), new ArrayDeque<>());
        var roots = new ArrayList<Path>();
        for (var root : projectRoots) {
            realPath(root).ifPresent(roots::add);
        }
        for (var root : roots) {
            readAll(checkoutsOf(root, roots), listing);
        }
        while (!listing.nested().isEmpty()) {
            var repository = listing.nested().remove();
            readAll(List.of(repository), listing);
            var checkout = listing.checkouts().get(repository);
            // only a repository with linked worktrees is asked for them: the library fails for one whose administration
            // it cannot open as a repository with a main worktree, and such a nested layout has none to list
            if (checkout != null && checkout.linked()) {
                readAll(checkoutsOf(repository, roots), listing);
            }
        }
        for (var checkout : listing.checkouts().keySet()) {
            addWaiting(checkout, listing.secrets());
        }
        var withheld = new TreeSet<Path>();
        for (var secret : listing.secrets()) {
            if (Files.isSymbolicLink(secret)) {
                target(secret).filter(target -> untracked(target, listing.checkouts())).ifPresent(withheld::add);
            }
            // a link to a directory or to nothing names no file that could be read
            if (Files.isRegularFile(secret)) {
                withheld.add(secret);
            }
        }
        return List.copyOf(withheld);
    }

    /**
     * Adds the files with the name of a secret in the trees that wait in a checkout; a part that is deleted meanwhile
     * holds none. A worker can write in its worktree, so a link there never leads the search out of the checkout.
     */
    private static void addWaiting(Path checkout, SortedSet<Path> secrets) throws IOException {
        var place = waitingIn(checkout);
        if (place.isEmpty()) {
            return;
        }
        Files.walkFileTree(place.get(), new SimpleFileVisitor<>() {

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (WithheldFilesPort.isSecretName(file.getFileName().toString())) {
                    secrets.add(file);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException failure) throws IOException {
                requireGone(file, unlisted(file, failure));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException failure)
                    throws IOException {
                if (failure != null) {
                    requireGone(directory, unlisted(directory, failure));
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * The real directory in which trees wait in a checkout; empty when there is none, and for a link out of the checkout.
     * One that cannot be looked at, and a link that cannot be followed, is a failure and never an absent one.
     */
    private static Optional<Path> waitingIn(Path checkout) throws IOException {
        var place = checkout;
        for (var name : RENEWALS) {
            var next = realPath(place.resolve(name)).filter(path -> path.startsWith(checkout) && Files.isDirectory(path));
            if (next.isEmpty()) {
                return next;
            }
            place = next.get();
        }
        return Optional.of(place);
    }

    private static IOException unlisted(Path file, IOException failure) {
        return new IOException("The files of '%s' cannot be listed: %s".formatted(file, failure), failure);
    }

    private static void readAll(List<Path> checkouts, Listing listing) throws IOException {
        for (var checkout : checkouts) {
            if (!listing.checkouts().containsKey(checkout)) {
                read(checkout, listing).ifPresent(found -> listing.checkouts().put(checkout, found));
            }
        }
    }

    /** As {@link #checkouts}; none for a root that was deleted while its worktrees were listed. */
    private List<Path> checkoutsOf(Path root, List<Path> bounds) throws IOException {
        try {
            return checkouts(root, bounds);
        } catch (IOException e) {
            requireGone(root, e);
            return List.of();
        }
    }

    /** Passes the failure on unless the directory it was met in is gone, which holds no file any more. */
    private static void requireGone(Path directory, IOException failure) throws IOException {
        if (!Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw failure;
        }
    }

    /**
     * The checkout of a root and every linked worktree of its repository below one of the bounds; none for a root
     * without git.
     *
     * @param bounds the real paths of the project roots, which bound the listing for a nested repository too
     */
    private List<Path> checkouts(Path root, List<Path> bounds) throws IOException {
        var gitRoot = gitRoot(root);
        if (gitRoot.isEmpty()) {
            return List.of();
        }
        var checkouts = new ArrayList<Path>();
        checkouts.add(root);
        for (var worktree : worktrees(root, gitRoot.get())) {
            if (isPresent(worktree, bounds)) {
                realPath(worktree).filter(path -> isBelow(path, bounds) && !path.equals(root))
                        .ifPresent(checkouts::add);
            }
        }
        return checkouts;
    }

    /**
     * The worktrees of the repository a root belongs to whose directory may still be there. The library opens the main
     * worktree for its listing and fails for a repository that has none, so the linked worktrees of a bare repository
     * are read from its administration here; any other failed listing is a failure.
     */
    private List<Path> worktrees(Path root, Path gitRoot) throws IOException {
        var listed = git.worktreeList(gitRoot);
        if (listed.isOk()) {
            return Objects.requireNonNull(listed.value()).stream().filter(worktree -> !worktree.prunable())
                    .map(GitOperations.Worktree::path).toList();
        }
        Optional<List<Path>> ofBare;
        try {
            ofBare = worktreesOfBare(gitRoot);
        } catch (IOException e) {
            throw new IOException("The worktrees of '%s' cannot be listed: %s (%s), nor read from the repository: %s"
                    .formatted(root, listed.outcome(), listed.detail(), e.getMessage()), e);
        }
        if (ofBare.isEmpty()) {
            throw new IOException("The worktrees of '%s' cannot be listed: %s (%s)".formatted(root, listed.outcome(),
                    listed.detail()));
        }
        return ofBare.get();
    }

    /**
     * The worktrees a bare repository registers, read from git's own layout: one directory per worktree below
     * {@code worktrees} of the common directory, whose file {@code gitdir} names the {@code .git} of the worktree. An
     * entry that is no directory, one without that file, one whose file is blank and one whose {@code .git} is gone
     * name no directory that could hold a file, as for the library. A common directory named {@code .git} has a
     * directory around it that was a main worktree before the repository was marked bare, and that directory is
     * listed too, so that marking a repository bare takes no checkout out of the listing. The paths are what the
     * repository says and are trusted for nothing: the caller keeps those below a project root, by their real path,
     * and reads each as a checkout of its own.
     *
     * @return the worktrees; empty when the repository of the directory is not marked bare
     * @throws IOException if the repository or its administration is there and cannot be read
     */
    private static Optional<List<Path>> worktreesOfBare(Path checkout) throws IOException {
        Path common;
        try (Repository repository = CommitPathRefusals.open(checkout)) {
            common = repository.getCommonDirectory().toPath();
            if (!isMarkedBare(repository.getConfig(), common)) {
                return Optional.empty();
            }
        } catch (IllegalArgumentException | JGitInternalException e) {
            throw new IOException("The repository of '%s' cannot be read: %s".formatted(checkout, e.getMessage()), e);
        }
        var worktrees = new ArrayList<Path>();
        var around = common.getParent();
        if (around != null && Path.of(GIT_DIRECTORY).equals(common.getFileName())) {
            worktrees.add(around);
        }
        try (var entries = Files.newDirectoryStream(common.resolve(WORKTREES_DIRECTORY))) {
            for (var entry : entries) {
                registered(entry).ifPresent(worktrees::add);
            }
        } catch (NoSuchFileException _) {
            // a repository that never had a linked worktree, or whose last one was removed meanwhile
            return Optional.of(List.copyOf(worktrees));
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }
        return Optional.of(List.copyOf(worktrees));
    }

    /**
     * Whether git takes the repository for a bare one. Where {@code extensions.worktreeConfig} is set, git reads
     * {@code config.worktree} of the common directory after {@code config}, and its value counts:
     * {@code git sparse-checkout set} in a linked worktree sets the extension and moves {@code core.bare} there. The
     * library reads {@code config} alone. A repository without that file is marked by {@code config}.
     *
     * @throws IOException if the file is there and cannot be read
     */
    private static boolean isMarkedBare(Config config, Path common) throws IOException {
        var marked = config.getBoolean(CORE_SECTION, BARE_KEY, false);
        var file = common.resolve(WORKTREE_CONFIGURATION);
        if (!config.getBoolean("extensions", "worktreeConfig", false) || !exists(file)) {
            return marked;
        }
        // the library takes anything but a file there for a missing file
        if (!Files.isRegularFile(file)) {
            throw new IOException("The configuration '%s' is no regular file".formatted(file));
        }
        // no base and no file system of its own: the file alone is read, and no program is run for it
        var own = new FileBasedConfig(file.toFile(), new RefusingFS());
        try {
            own.load();
        } catch (IOException | ConfigInvalidException e) {
            throw new IOException("The configuration '%s' cannot be read: %s".formatted(file, e.getMessage()), e);
        }
        return own.getBoolean(CORE_SECTION, BARE_KEY, marked);
    }

    /**
     * The worktree an entry of the administration names; empty for an entry that is no directory or was removed
     * meanwhile, and for one whose pointer is gone or blank, or whose {@code .git} is no longer there. A pointer that
     * is there and is no regular file, is longer than {@link #POINTER_LIMIT} bytes, cannot be read, is no UTF-8 text or
     * names no path is a failure.
     * <p>
     * A directory whose {@code .git} is gone can still hold a secret file. It is not listed, because without that
     * file nothing says that the directory is a checkout of this repository, nor which rules and which index tell its
     * ignored and tracked files apart: git itself calls such an entry prunable. The files of one inside another
     * checkout are that checkout's and listed by its rules.
     */
    private static Optional<Path> registered(Path entry) throws IOException {
        var file = entry.resolve(POINTER_FILE);
        String pointer;
        try {
            if (!Files.readAttributes(entry, BasicFileAttributes.class).isDirectory()) {
                return Optional.empty();
            }
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                throw new IOException("The worktree pointer '%s' is no regular file".formatted(file));
            }
            pointer = pointer(file);
        } catch (NoSuchFileException _) {
            // no pointer, or a registration that was removed since the directory named it
            return Optional.empty();
        }
        if (pointer.isBlank()) {
            return Optional.empty();
        }
        try {
            // not normalized: a segment before ".." may be a link, and the file system decides what the path names
            var exact = entry.resolve(pointer);
            // git and the library cut blanks at the end too; the exact name counts first, since a name may end with one
            var named = isGone(exact) ? entry.resolve(pointer.stripTrailing()) : exact;
            return isGone(named) ? Optional.empty() : Optional.ofNullable(named.getParent());
        } catch (InvalidPathException e) {
            throw new IOException("The worktree pointer '%s' names no path: %s".formatted(file, e.getMessage()), e);
        }
    }

    /**
     * Whether the {@code .git} a pointer names is known to be gone. One that cannot be reached is not: its worktree
     * stays a candidate, and the caller fails for it where it lies below a project root.
     */
    private static boolean isGone(Path gitFile) {
        try {
            Files.readAttributes(gitFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return false;
        } catch (NoSuchFileException _) {
            return true;
        } catch (IOException _) {
            return false;
        }
    }

    /** The text of a pointer file without its line end; git writes the path and one line feed. */
    private static String pointer(Path file) throws IOException {
        byte[] bytes;
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            bytes = in.readNBytes(POINTER_LIMIT + 1);
        }
        if (bytes.length > POINTER_LIMIT) {
            throw new IOException("The worktree pointer '%s' is longer than %d bytes".formatted(file, POINTER_LIMIT));
        }
        var text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        var end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return text.substring(0, end);
    }

    /** The real path of a root or a worktree; empty for one that is not there or was removed since it was listed. */
    private static Optional<Path> realPath(Path directory) throws IOException {
        try {
            return Optional.of(directory.toRealPath());
        } catch (NoSuchFileException _) {
            return Optional.empty();
        }
    }

    /** Whether a linked worktree is there; one below a bound that cannot be reached is a failure. */
    private static boolean isPresent(Path worktree, List<Path> bounds) throws IOException {
        return Files.isDirectory(worktree) || isBelow(worktree, bounds) && exists(worktree);
    }

    private static boolean isBelow(Path path, List<Path> bounds) {
        return bounds.stream().anyMatch(path::startsWith);
    }

    /** Whether the path exists; one that cannot be reached is a failure and never an absent one. */
    private static boolean exists(Path path) throws IOException {
        try {
            Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return true;
        } catch (NoSuchFileException _) {
            return false;
        }
    }

    /**
     * The directory whose {@code .git} holds the root, readable or not: the root itself or the nearest one above it. The
     * library searches no parent directory, so a root below a repository's is listed from there.
     */
    private static Optional<Path> gitRoot(Path root) throws IOException {
        for (@Nullable Path directory = root; directory != null; directory = directory.getParent()) {
            if (exists(directory.resolve(GIT_DIRECTORY))) {
                return Optional.of(directory);
            }
        }
        return Optional.empty();
    }

    /**
     * Adds the ignored entries of a checkout whose name is a secret's and the repositories found within it, and answers
     * how to tell a tracked file; empty for a checkout that was deleted meanwhile.
     */
    private static Optional<Checkout> read(Path checkout, Listing listing) throws IOException {
        try (Repository repository = CommitPathRefusals.open(checkout)) {
            var workTree = repository.getWorkTree().toPath().toRealPath();
            var index = repository.readDirCache();
            var found = WorktreeStatusReader.ignoredEntries(repository, index);
            for (var entry : found.entries()) {
                var path = workTree.resolve(entry);
                if (!entry.endsWith("/") && path.startsWith(checkout)
                        && WithheldFilesPort.isSecretName(path.getFileName().toString())) {
                    listing.secrets().add(path);
                }
            }
            found.repositories().stream().map(workTree::resolve).filter(path -> path.startsWith(checkout))
                    .forEach(listing.nested()::add);
            var linked = Files.isDirectory(repository.getCommonDirectory().toPath().resolve(WORKTREES_DIRECTORY));
            return Optional.of(new Checkout(workTree, index, linked));
        } catch (IOException | NoWorkTreeException | JGitInternalException | IllegalArgumentException e) {
            // JGit names no path for a damaged index, and a nested repository is none the caller knows of.
            requireGone(checkout, new IOException("The ignored files of '%s' cannot be listed: %s".formatted(checkout,
                    e.getMessage()), e));
        }
        return Optional.empty();
    }

    /** The file a symbolic link leads to; empty for one that leads nowhere or to no regular file, never for one denied. */
    private static Optional<Path> target(Path link) throws IOException {
        try {
            return Optional.of(link.toRealPath()).filter(Files::isRegularFile);
        } catch (AccessDeniedException e) {
            throw e;
        } catch (FileSystemException _) {
            return Optional.empty();
        }
    }

    /** Whether a file lies in a checkout that was read and the innermost one that holds it does not track it. */
    private static boolean untracked(Path file, Map<Path, Checkout> checkouts) {
        return checkouts.entrySet().stream().filter(checkout -> file.startsWith(checkout.getKey()))
                .max(Comparator.comparingInt(checkout -> checkout.getKey().getNameCount()))
                .filter(checkout -> !checkout.getValue().tracks(file)).isPresent();
    }
}
