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
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheIterator;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.FileTreeIterator;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.WorkingTreeIterator;

/**
 * The one status reader of the working-tree digest and the {@code git.status} operation.
 * <p>
 * The reader answers the flat, sorted sets the contract reports. {@code changed} is the union of the added, changed and
 * modified paths, {@code deleted} the union of the removed and missing paths, and {@code untracked}, {@code conflicting}
 * and the optional {@code ignored} set are the status's own. The union of {@code changed}, {@code deleted},
 * {@code untracked} and {@code conflicting} is the seven-set union the {@code git.worktree-sha} digest hashes, so the
 * digest and the operation can never read a different status.
 *
 * @since 0.1
 */
@UtilityClass
final class WorktreeStatusReader {

    /** More than a {@code .git} pointer holds: the longest path of the supported platforms and its prefix. */
    private static final int MAX_POINTER_BYTES = 8192;

    /** The directory of the references in a git directory. */
    private static final String REFS = "refs";

    /** What git accepts as the content of a {@code HEAD}: a reference below {@code refs/} or the id of a commit. */
    private static final Pattern HEAD_CONTENT = Pattern.compile("ref:\\s*refs/|[0-9a-fA-F]{40}");

    /**
     * Reads the status of an opened repository.
     *
     * @param repository  the repository
     * @param listIgnored whether the ignored paths are listed
     * @return the flat, sorted path sets
     * @throws GitAPIException when the status cannot be read
     */
    static GitOperations.WorktreeStatus read(Repository repository, boolean listIgnored) throws GitAPIException {
        Status status = Git.wrap(repository).status().call();
        var changed = new TreeSet<String>();
        changed.addAll(status.getAdded());
        changed.addAll(status.getChanged());
        changed.addAll(status.getModified());
        var deleted = new TreeSet<String>();
        deleted.addAll(status.getRemoved());
        deleted.addAll(status.getMissing());
        var ignored = new TreeSet<String>();
        if (listIgnored) {
            Path workTree = repository.getWorkTree().toPath();
            for (var path : status.getIgnoredNotInIndex()) {
                ignored.add(isDirectory(workTree.resolve(path)) && !path.endsWith("/") ? path + "/" : path);
            }
        }
        return GitOperations.WorktreeStatus.builder()
                .changed(Collections.unmodifiableSortedSet(changed))
                .deleted(Collections.unmodifiableSortedSet(deleted))
                .untracked(Collections.unmodifiableSortedSet(new TreeSet<>(status.getUntracked())))
                .conflicting(Collections.unmodifiableSortedSet(new TreeSet<>(status.getConflicting())))
                .ignored(Collections.unmodifiableSortedSet(ignored))
                .build();
    }

    /**
     * What a walk of a worktree's names found.
     *
     * @param entries      the ignored paths that are not tracked, a directory ignored as a whole with a trailing
     *                     {@code /}
     * @param repositories the directories that are repositories of their own, which the walk did not enter
     */
    record IgnoredEntries(SortedSet<String> entries, SortedSet<String> repositories) {

        IgnoredEntries {
            entries = Collections.unmodifiableSortedSet(new TreeSet<>(entries));
            repositories = Collections.unmodifiableSortedSet(new TreeSet<>(repositories));
        }
    }

    /**
     * Lists the ignored entries of an opened repository's worktree without a status: every file and directory git
     * ignores and does not track. A directory ignored as a whole is one entry with a trailing {@code /} and is not
     * entered, unless it holds a tracked file. A directory that is a repository of its own, a submodule or an untracked
     * clone, is not entered either and is named apart, because its own rules and its own index decide about its files.
     * The walk compares the names of the worktree with the index and reads the content of no file but an ignore file
     * and a {@code .git} pointer, so neither a large change nor a filter driver, which this module refuses to run, can
     * fail it.
     * <p>
     * A directory that is gone when the walk reaches it, as a build deletes one, holds no file and fails nothing.
     *
     * @param repository the repository
     * @param index      its index
     * @return the ignored paths and the repositories of their own, relative to the worktree
     * @throws IOException when a directory or an ignore file that is there cannot be read
     */
    static IgnoredEntries ignoredEntries(Repository repository, DirCache index) throws IOException {
        return ignoredEntries(repository, index, directory -> Files.newDirectoryStream(directory).close());
    }

    /**
     * As {@link #ignoredEntries(Repository, DirCache)}, over the given check of a directory, which a test uses to
     * change the worktree in the middle of the walk.
     */
    static IgnoredEntries ignoredEntries(Repository repository, DirCache index, DirectoryAccess access)
            throws IOException {
        var ignored = new TreeSet<String>();
        var repositories = new TreeSet<String>();
        var root = repository.getWorkTree().toPath();
        access.open(root);
        try (var walk = new TreeWalk(repository)) {
            var tracked = walk.addTree(new DirCacheIterator(index));
            // the default strategy names a directory with a .git a git link, whose directory-only ignore rules then fail
            var files = new FileTreeIterator(repository, FileTreeIterator.NoGitlinksStrategy.INSTANCE);
            var worktree = walk.addTree(files);
            files.setDirCacheIterator(walk, tracked);
            while (walk.next()) {
                var file = walk.getTree(worktree, WorkingTreeIterator.class);
                if (file == null) {
                    continue;
                }
                var path = walk.getPathString();
                var directory = file.getEntryFileMode() == FileMode.TREE;
                // the index holds a submodule as an entry and not as a directory, so the walk does not pair the two
                var known = walk.getTree(tracked, DirCacheIterator.class) != null || index.getEntry(path) != null;
                if (!known && isIgnored(file, root.resolve(path))) {
                    ignored.add(directory ? path + "/" : path);
                } else if (directory && isThere(root.resolve(path), access)) {
                    enterOrName(walk, root.resolve(path), repositories);
                }
            }
        }
        return new IgnoredEntries(ignored, repositories);
    }

    /** Lets the walk enter a directory, or names the one that is a repository of its own. */
    private static void enterOrName(TreeWalk walk, Path directory, SortedSet<String> repositories) throws IOException {
        if (isRepository(directory)) {
            repositories.add(walk.getPathString());
        } else {
            walk.enterSubtree();
        }
    }

    /** Opens a directory before the walk lists it, because the walk would take one it cannot list for an empty one. */
    @FunctionalInterface
    interface DirectoryAccess {

        /**
         * @param directory the directory the walk is about to list
         * @throws IOException when it cannot be listed
         */
        void open(Path directory) throws IOException;
    }

    /** Whether a directory is still one to be listed; one that is there and cannot be listed is a failure. */
    private static boolean isThere(Path directory, DirectoryAccess access) throws IOException {
        try {
            access.open(directory);
            return true;
        } catch (NoSuchFileException | NotDirectoryException _) {
            return false;
        }
    }

    /**
     * Whether git ignores an entry. The rules of its directory are read with the first question, so a directory that
     * was deleted between its listing and that question has none to read, and its entries are gone with it; so are
     * those of one a file has replaced.
     */
    static boolean isIgnored(WorkingTreeIterator entry, Path path) throws IOException {
        try {
            return entry.isEntryIgnored();
        } catch (IOException e) {
            var directory = path.getParent();
            if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)
                    || Files.isRegularFile(directory, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            throw e;
        }
    }

    /**
     * Whether a directory is a repository of its own: its {@code .git} is a git directory or the pointer to one. As for
     * git, a {@code .git} that leads to no {@code HEAD} with a reference or a commit, no object directory or no
     * directory of references makes none, and the directory belongs to the outer repository. A git directory that is
     * there and cannot be read is a failure.
     */
    static boolean isRepository(Path directory) throws IOException {
        var dotGit = directory.resolve(Constants.DOT_GIT);
        try {
            var attributes = Files.readAttributes(dotGit, BasicFileAttributes.class);
            if (!attributes.isRegularFile()) {
                return attributes.isDirectory() && isGitDirectory(dotGit);
            }
            var pointer = head(dotGit);
            return pointer.startsWith(Constants.GITDIR)
                    && isGitDirectory(directory.resolve(pointer.substring(Constants.GITDIR.length())));
        } catch (NoSuchFileException | InvalidPathException _) {
            return false;
        }
    }

    private static boolean isGitDirectory(Path gitDirectory) throws IOException {
        if (!isHead(gitDirectory.resolve(Constants.HEAD))) {
            return false;
        }
        var common = commonDirectory(gitDirectory);
        return mayBeDirectory(common.resolve(Constants.OBJECTS)) && mayBeDirectory(common.resolve(REFS));
    }

    /**
     * Whether a file is a {@code HEAD} git accepts: a reference or a commit by its content, or a link to a reference,
     * the older form, whose target is not there before the first commit.
     */
    private static boolean isHead(Path head) throws IOException {
        if (Files.isSymbolicLink(head)) {
            return Files.readSymbolicLink(head).startsWith(REFS);
        }
        return !Files.notExists(head) && !Files.isDirectory(head) && HEAD_CONTENT.matcher(head(head)).lookingAt();
    }

    /** Whether a directory is there or cannot be looked at: one that is denied is never taken for an absent one. */
    private static boolean mayBeDirectory(Path path) {
        return !Files.notExists(path) && !Files.isRegularFile(path);
    }

    /** The directory that holds the objects and references: another one for a linked worktree, else the given one. */
    private static Path commonDirectory(Path gitDirectory) throws IOException {
        try {
            return gitDirectory.resolve(head(gitDirectory.resolve(Constants.COMMONDIR_FILE)));
        } catch (NoSuchFileException _) {
            return gitDirectory;
        }
    }

    /** The first bytes of a file git writes a path into, without its line end; a space at the end is the path's. */
    private static String head(Path file) throws IOException {
        try (var content = Files.newInputStream(file)) {
            var text = new String(content.readNBytes(MAX_POINTER_BYTES), StandardCharsets.UTF_8);
            var end = text.length();
            while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
                end--;
            }
            return text.substring(0, end);
        }
    }

    /**
     * Whether the ignored path is a directory of the worktree. The final entry is not followed, so an ignored symbolic
     * link to a directory stays a link and keeps git's file shape.
     */
    private static boolean isDirectory(Path path) {
        return Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * The union of the four non-ignored sets, the path set the working-tree digest hashes.
     *
     * @param status the status sets
     * @return the sorted union
     */
    static SortedSet<String> digestPaths(GitOperations.WorktreeStatus status) {
        var paths = new TreeSet<String>();
        paths.addAll(status.changed());
        paths.addAll(status.deleted());
        paths.addAll(status.untracked());
        paths.addAll(status.conflicting());
        return Collections.unmodifiableSortedSet(paths);
    }
}
