/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;

/**
 * The compiled artifact pattern table of the gate's untracked side state (Job Runtime § Gate Honesty Verification, item
 * 5): the directory names of build output, dependency caches and tool caches, which a whole-tree gate may rest on without
 * the branch carrying them.
 * <p>
 * The match is case-sensitive and knows the directory form: {@code target}, {@code node_modules}, the Gradle and the
 * Python caches are dropped as a directory segment at any depth, while a file named {@code target} (no trailing
 * separator and no child path) is recorded as side state. {@code build} and {@code dist} are anchored to the start of a
 * module directory: they are dropped only as the first segment of a repository-relative path or as the segment
 * directly below a directory that holds a build file ({@code pom.xml}, {@code build.gradle},
 * {@code build.gradle.kts}, {@code package.json}, {@code pyproject.toml} — supplied as the module directories by the
 * caller from the discovery facts), so a worker-created {@code docs/build/local.cfg} or
 * {@code src/main/dist/seed.json} is recorded while {@code target/} and {@code node_modules/} stay dropped. A path
 * under no known module directory therefore keeps {@code build} and {@code dist} recorded (fail open to a record).
 * Capitalised names on a case-insensitive file system ({@code Target/}, {@code Node_Modules/}) are recorded, not
 * dropped, because the match is case-sensitive.
 * <p>
 * The table is deliberately narrow: an entry that would hide a file a worker created defeats the check, so {@code tmp},
 * {@code out}, {@code bin}, {@code logs} and {@code coverage} are not entries until a family owns them (ADR
 * {@code core-build/019}). The tests cover the matching behavior for every entry derived from {@link #entries()};
 * adding an entry remains a reviewed decision of the ADR, not an approval the tests grant.
 *
 * @since 0.1
 */
@UtilityClass
public class ArtifactPatternTable {

    private record Entry(String name, boolean anchored) {
    }

    /**
     * The directory names of the known build output, dependency caches and tool caches, one per family the package's
     * parsers serve, each with its matching scope.
     */
    private static final List<Entry> ENTRIES = List.of(
            new Entry("target", false), new Entry("build", true), new Entry("dist", true),
            new Entry(".gradle", false), new Entry("node_modules", false), new Entry("__pycache__", false),
            new Entry(".pytest_cache", false), new Entry(".mypy_cache", false), new Entry(".ruff_cache", false));

    /** The directory names anchored to the start of a module directory. */
    private static final Set<String> ANCHORED_SET = ENTRIES.stream()
            .filter(Entry::anchored).map(Entry::name).collect(Collectors.toUnmodifiableSet());

    /** The directory names dropped at any depth when they are a directory. */
    private static final Set<String> ANY_DEPTH_SET = ENTRIES.stream()
            .filter(entry -> !entry.anchored()).map(Entry::name).collect(Collectors.toUnmodifiableSet());

    /**
     * @return the table's directory names, in the table's order
     */
    public static List<String> entries() {
        return ENTRIES.stream().map(Entry::name).toList();
    }

    /**
     * Decides whether an ignored path matches a table entry without any module facts.
     *
     * @param path the repository-relative ignored path; a collapsed directory carries a trailing separator
     * @return whether the path is a known artifact path
     */
    public static boolean matches(String path) {
        return matches(path, List.of());
    }

    /**
     * Decides whether an ignored path matches a table entry.
     *
     * @param path              the repository-relative ignored path; a collapsed directory carries a trailing separator
     * @param moduleDirectories the repository-relative directories that hold a build file, from the discovery facts
     * @return whether the path is a known artifact path
     */
    public static boolean matches(String path, Collection<String> moduleDirectories) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(moduleDirectories, "moduleDirectories");
        String raw = path;
        while (raw.startsWith("./")) {
            raw = raw.substring(2);
        }
        boolean directory = raw.endsWith("/");
        var parts = raw.split("/", -1);
        int last = parts.length - 1;
        if (last >= 0 && parts[last].isEmpty()) {
            last--;
        }
        var modules = normalizedModules(moduleDirectories);
        for (int index = 0; index <= last; index++) {
            if (matchesSegment(parts, index, last, directory, modules)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> normalizedModules(Collection<String> moduleDirectories) {
        var modules = new TreeSet<String>();
        for (String module : moduleDirectories) {
            if (module != null && !module.isBlank()) {
                modules.add(module.endsWith("/") ? module.substring(0, module.length() - 1) : module);
            }
        }
        return modules;
    }

    private static boolean matchesSegment(String[] parts, int index, int last, boolean directory,
            Set<String> modules) {
        boolean directorySegment = index < last || directory;
        if (!directorySegment) {
            return false;
        }
        String segment = parts[index];
        if (ANY_DEPTH_SET.contains(segment)) {
            return true;
        }
        if (!ANCHORED_SET.contains(segment)) {
            return false;
        }
        if (index == 0) {
            return true;
        }
        String parent = String.join("/", Arrays.copyOfRange(parts, 0, index));
        return modules.contains(parent);
    }
}
