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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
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
import org.eclipse.jgit.errors.NoWorkTreeException;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.WithheldFilesPort;

/**
 * The git adapter of {@link WithheldFilesPort}: it reads the ignored entries of every checkout through
 * {@link WorktreeStatusReader#ignoredEntries}, which reports a directory ignored as a whole as one entry and does not
 * enter it. A repository within a checkout, a submodule or a clone, is a checkout of its own.
 *
 * @since 0.1
 */
public final class GitWithheldFiles implements WithheldFilesPort {

    /** The directory of the linked worktrees' administration below the common directory: git's own layout. */
    private static final String WORKTREES_DIRECTORY = "worktrees";

    /** The file of a linked worktree's administration that names the {@code .git} of the worktree: git's own layout. */
    private static final String POINTER_FILE = "gitdir";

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
        var ofBare = worktreesOfBare(gitRoot);
        if (ofBare.isEmpty()) {
            throw new IOException("The worktrees of '%s' cannot be listed: %s (%s)".formatted(root, listed.outcome(),
                    listed.detail()));
        }
        return ofBare.get();
    }

    /**
     * The linked worktrees a bare repository registers, read from git's own layout: one directory per worktree below
     * {@code worktrees} of the common directory, whose file {@code gitdir} names the {@code .git} of the worktree. An
     * entry without that file, or whose file names no path, names no directory that could hold a file. The paths are
     * what the repository says and are trusted for nothing: the caller keeps those below a project root, by their real
     * path, and reads each as a checkout of its own.
     *
     * @return the worktrees; empty when the directory is no linked worktree of a bare repository
     * @throws IOException if the repository or its administration is there and cannot be read
     */
    private static Optional<List<Path>> worktreesOfBare(Path linked) throws IOException {
        Path administration;
        try (Repository repository = CommitPathRefusals.open(linked)) {
            var common = repository.getCommonDirectory().toPath();
            if (common.equals(repository.getDirectory().toPath()) || !repository.getConfig().getBoolean("core", "bare",
                    false)) {
                return Optional.empty();
            }
            administration = common.resolve(WORKTREES_DIRECTORY);
        } catch (IllegalArgumentException | JGitInternalException e) {
            throw new IOException("The repository of '%s' cannot be read: %s".formatted(linked, e.getMessage()), e);
        }
        var worktrees = new ArrayList<Path>();
        try (var entries = Files.newDirectoryStream(administration)) {
            for (var entry : entries) {
                registered(entry).ifPresent(worktrees::add);
            }
        }
        return Optional.of(List.copyOf(worktrees));
    }

    /**
     * The worktree an entry of the administration names; empty for one whose pointer is gone or names no path. A
     * pointer that is there and cannot be read, or is no UTF-8 text, is a failure.
     */
    private static Optional<Path> registered(Path entry) throws IOException {
        String pointer;
        try {
            pointer = Files.readString(entry.resolve(POINTER_FILE), StandardCharsets.UTF_8).strip();
        } catch (NoSuchFileException _) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(entry.resolve(pointer).normalize().getParent());
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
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
            if (exists(directory.resolve(".git"))) {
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
