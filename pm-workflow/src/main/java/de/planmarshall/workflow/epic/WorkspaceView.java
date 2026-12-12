/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What a declared surface is resolved against: the files git tracks at the epic's {@code HEAD}, the directories module
 * discovery attributes to the epic's modules, and the paths git ignores (Model Work § Staging-Time Surface Disjointness,
 * item 1). The value is handed in by the caller, because {@code pm-workflow} reaches no git and no machine store; the
 * assembly builds it from the repository and the project's {@code module_discovery} fact (owed outside).
 * <p>
 * The tracked-file set is the whole workspace at one commit, so a glob is expanded and a directory is prefix-matched
 * only over it; a path outside it is untracked. An ignored path is a repository-relative file or directory prefix git
 * ignores, such as {@code .marshall/local}, and every entry below it is ignored with it.
 *
 * @param trackedFiles      the repository-relative paths git tracks, forward-slash separated
 * @param moduleDirectories the repository-relative directory of each discovered module, keyed by module id; {@code "."}
 *                          for the root
 * @param ignoredPaths      the repository-relative paths git ignores, each a file or a directory prefix
 * @since 0.1
 */
public record WorkspaceView(Set<String> trackedFiles, Map<String, String> moduleDirectories, Set<String> ignoredPaths) {

    /**
     * @throws NullPointerException     if a component or an entry is {@code null}
     * @throws IllegalArgumentException if an entry is blank
     */
    public WorkspaceView {
        trackedFiles = Collections.unmodifiableSet(copied(trackedFiles, "trackedFiles"));
        ignoredPaths = Collections.unmodifiableSet(copied(ignoredPaths, "ignoredPaths"));
        Objects.requireNonNull(moduleDirectories, "moduleDirectories");
        var directories = new TreeMap<String, String>();
        moduleDirectories.forEach((module, directory) -> {
            if (module == null || module.isBlank()) {
                throw new IllegalArgumentException("a module id is not blank");
            }
            if (directory == null || directory.isBlank()) {
                throw new IllegalArgumentException("a module directory is not blank: " + module);
            }
            directories.put(module, directory);
        });
        moduleDirectories = Collections.unmodifiableMap(directories);
    }

    /**
     * @param path a repository-relative path
     * @return whether git tracks the path at the epic's {@code HEAD}
     */
    public boolean isTracked(String path) {
        return trackedFiles.contains(path);
    }

    /**
     * @param directory a repository-relative directory, or {@code ""} or {@code "."} for the workspace root
     * @return whether git tracks at least one file below the directory
     */
    public boolean hasTrackedDirectory(String directory) {
        if (directory.isEmpty() || ".".equals(directory)) {
            return true;
        }
        var prefix = directory + "/";
        for (var file : trackedFiles) {
            if (file.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param directory a repository-relative directory, or {@code ""} or {@code "."} for the workspace root
     * @return the tracked files below the directory, sorted
     */
    public Set<String> filesUnder(String directory) {
        var prefix = directory.isEmpty() || ".".equals(directory) ? "" : directory + "/";
        var files = new TreeSet<String>();
        for (var file : trackedFiles) {
            if (prefix.isEmpty() || file.startsWith(prefix)) {
                files.add(file);
            }
        }
        return Collections.unmodifiableSet(files);
    }

    /**
     * @param path a repository-relative path
     * @return whether git ignores the path, itself or through an ignored directory above it
     */
    public boolean isIgnored(String path) {
        for (var ignored : ignoredPaths) {
            if (path.equals(ignored) || path.startsWith(ignored + "/")) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> copied(Set<String> values, String member) {
        Objects.requireNonNull(values, member);
        var copy = new TreeSet<String>();
        for (var value : values) {
            Objects.requireNonNull(value, member);
            if (value.isBlank()) {
                throw new IllegalArgumentException("a '%s' entry is not blank".formatted(member));
            }
            copy.add(value);
        }
        return copy;
    }
}
