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
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
 * enter it.
 *
 * @since 0.1
 */
public final class GitWithheldFiles implements WithheldFilesPort {

    private final GitOperations git;

    /** A checkout that was read: the worktree its index entries are relative to, and that index. */
    private record Checkout(Path workTree, DirCache index) {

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
        var checkouts = new LinkedHashMap<Path, Checkout>();
        var secrets = new TreeSet<Path>();
        for (var root : projectRoots) {
            for (var checkout : checkouts(root)) {
                if (!checkouts.containsKey(checkout)) {
                    checkouts.put(checkout, read(checkout, secrets));
                }
            }
        }
        var withheld = new TreeSet<Path>();
        for (var secret : secrets) {
            if (Files.isSymbolicLink(secret)) {
                target(secret).filter(target -> untracked(target, checkouts)).ifPresent(withheld::add);
            }
            // a link to a directory or to nothing names no file that could be read
            if (Files.isRegularFile(secret)) {
                withheld.add(secret);
            }
        }
        return List.copyOf(withheld);
    }

    /** The checkout of a root and every linked worktree below it; none for a root that does not exist or has no git. */
    private List<Path> checkouts(Path projectRoot) throws IOException {
        if (Files.notExists(projectRoot)) {
            return List.of();
        }
        var root = projectRoot.toRealPath();
        var repositoryRoot = repositoryRoot(root);
        if (repositoryRoot.isEmpty()) {
            return List.of();
        }
        var listed = git.worktreeList(repositoryRoot.get());
        if (!listed.isOk()) {
            throw new IOException("The worktrees of '%s' cannot be listed: %s (%s)".formatted(root, listed.outcome(),
                    listed.detail()));
        }
        var checkouts = new ArrayList<Path>();
        checkouts.add(root);
        for (var worktree : Objects.requireNonNull(listed.value())) {
            if (!worktree.prunable() && isPresent(worktree.path(), root)) {
                var path = worktree.path().toRealPath();
                if (path.startsWith(root) && !path.equals(root)) {
                    checkouts.add(path);
                }
            }
        }
        return checkouts;
    }

    /** Whether a linked worktree is there; one below the root that cannot be reached is a failure. */
    private static boolean isPresent(Path worktree, Path root) throws IOException {
        return Files.isDirectory(worktree) || worktree.startsWith(root) && exists(worktree);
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
     * The worktree root that holds a directory: the directory itself or the nearest one above it with a {@code .git}
     * entry, readable or not; empty for a directory without git. {@link GitOperations#worktreeList} takes such a root
     * alone and searches no parent.
     */
    private static Optional<Path> repositoryRoot(Path root) throws IOException {
        for (@Nullable Path directory = root; directory != null; directory = directory.getParent()) {
            if (exists(directory.resolve(".git"))) {
                return Optional.of(directory);
            }
        }
        return Optional.empty();
    }

    /** Adds the ignored entries of a checkout whose name is a secret's, and answers how to tell a tracked file. */
    private static Checkout read(Path checkout, TreeSet<Path> secrets) throws IOException {
        try (Repository repository = CommitPathRefusals.open(checkout)) {
            var workTree = repository.getWorkTree().toPath().toRealPath();
            var index = repository.readDirCache();
            for (var entry : WorktreeStatusReader.ignoredEntries(repository, index)) {
                var path = workTree.resolve(entry);
                if (!entry.endsWith("/") && path.startsWith(checkout)
                        && WithheldFilesPort.isSecretName(path.getFileName().toString())) {
                    secrets.add(path);
                }
            }
            return new Checkout(workTree, index);
        } catch (NoWorkTreeException | JGitInternalException | IllegalArgumentException e) {
            throw new IOException("The ignored files of '%s' cannot be listed".formatted(checkout), e);
        }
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
