/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.StreamSupport;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Git's own metadata, which is no document of the operator: a {@code .git} directory or file at any depth, and the git
 * directory of the checkout wherever it lies (a worktree's, or one {@code .git} names in a file or as a link).
 */
@UtilityClass
class GitMetadata {

    private static final String NAME = ".git";
    private static final String GITDIR = "gitdir:";
    private static final String COMMON_DIR = "commondir";

    /** The longest pointer file that is read; git writes one line. */
    private static final int MAX_POINTER_BYTES = 8192;

    /**
     * @param checkout the checkout
     * @return the real paths of the checkout's git directory and of the one it shares with its other worktrees; empty
     *         for a checkout without a {@code .git}
     */
    static Set<Path> directoriesOf(Path checkout) {
        var directories = new HashSet<Path>();
        var named = checkout.resolve(NAME);
        var git = Files.isDirectory(named) ? directory(checkout, NAME)
                : pointer(named).filter(line -> line.startsWith(GITDIR))
                        .flatMap(line -> directory(checkout, line.substring(GITDIR.length()).strip()));
        git.ifPresent(own -> {
            directories.add(own);
            pointer(own.resolve(COMMON_DIR)).flatMap(line -> directory(own, line)).ifPresent(directories::add);
        });
        return Set.copyOf(directories);
    }

    /**
     * @param path   a path
     * @param root   the root of the pick; a name above it is not looked at
     * @param own    the git directories of the checkout
     * @return whether the path is git's metadata or lies in it
     */
    static boolean contains(Path path, Path root, Set<Path> own) {
        if (own.stream().anyMatch(path::startsWith)) {
            return true;
        }
        var below = path.startsWith(root) ? root.relativize(path) : path;
        return StreamSupport.stream(below.spliterator(), false).anyMatch(GitMetadata::isNamed);
    }

    /** @return whether a name is git's, also on a file system that ignores case */
    static boolean isNamed(Path name) {
        return NAME.equalsIgnoreCase(name.toString());
    }

    /**
     * @param file     a file
     * @param checkout the checkout where the file lies in it, at which the search ends; {@code null} otherwise
     * @return whether a repository other than the checkout holds the file: git's answer for the checkout says nothing
     *         about it
     */
    static boolean inOtherRepository(Path file, @Nullable Path checkout) {
        for (var directory = file.getParent(); directory != null; directory = directory.getParent()) {
            if (directory.equals(checkout)) {
                return false;
            }
            if (Files.exists(directory.resolve(NAME), LinkOption.NOFOLLOW_LINKS)) {
                return true;
            }
        }
        return false;
    }

    private static Optional<String> pointer(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try (var in = Files.newInputStream(file)) {
            return new String(in.readNBytes(MAX_POINTER_BYTES), StandardCharsets.UTF_8).lines().findFirst()
                    .map(String::strip);
        } catch (IOException _) {
            // Not readable: the metadata it would name is still recognised where it is called .git
            return Optional.empty();
        }
    }

    private static Optional<Path> directory(Path base, String named) {
        try {
            return Optional.of(base.resolve(named).toRealPath());
        } catch (IOException | InvalidPathException _) {
            return Optional.empty();
        }
    }
}
