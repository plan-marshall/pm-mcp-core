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
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheIterator;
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
     * Lists the ignored entries of an opened repository's worktree without a status: every file and directory git
     * ignores and does not track. A directory ignored as a whole is one entry with a trailing {@code /} and is not
     * entered, unless it holds a tracked file. The walk compares the names of the worktree with the index and reads the
     * content of no file, so neither a large change nor a filter driver, which this module refuses to run, can fail it.
     *
     * @param repository the repository
     * @param index      its index
     * @return the ignored paths, relative to the worktree and sorted
     * @throws IOException when a directory or an ignore file cannot be read
     */
    static SortedSet<String> ignoredEntries(Repository repository, DirCache index) throws IOException {
        var ignored = new TreeSet<String>();
        var root = repository.getWorkTree().toPath();
        requireReadable(root);
        try (var walk = new TreeWalk(repository)) {
            var tracked = walk.addTree(new DirCacheIterator(index));
            var files = new FileTreeIterator(repository);
            var worktree = walk.addTree(files);
            files.setDirCacheIterator(walk, tracked);
            while (walk.next()) {
                var file = walk.getTree(worktree, WorkingTreeIterator.class);
                if (file == null) {
                    continue;
                }
                var directory = file.getEntryFileMode() == FileMode.TREE;
                if (walk.getTree(tracked, DirCacheIterator.class) == null && file.isEntryIgnored()) {
                    ignored.add(directory ? walk.getPathString() + "/" : walk.getPathString());
                } else if (directory) {
                    requireReadable(root.resolve(walk.getPathString()));
                    walk.enterSubtree();
                }
            }
        }
        return Collections.unmodifiableSortedSet(ignored);
    }

    /** Fails for a directory that cannot be listed, which the walk itself would take for an empty one. */
    private static void requireReadable(Path directory) throws IOException {
        Files.newDirectoryStream(directory).close();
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
