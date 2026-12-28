/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * The lookup of the files a rule asks a module for (PM-SKILL-6): which of the asked module-relative names are files of
 * the module in the working tree.
 * <p>
 * A {@code file_exists} rule names a file the module record does not hold, because the crawl stores descriptors,
 * source and test directories, plugin names and link targets only. The crawl answers the detection rules of the kit
 * through this lookup, and {@link ArchitectureQueries} answers the applicability rules of the domains through it, so
 * both apply the same limits. A name is untrusted text: it names a file when it is relative, in its shortest form and
 * without a step to a parent directory.
 * The file counts when its path stays in the module's directory, when it is a regular file, and when it and the file a
 * link leads to lie in the project and in no tree the crawl leaves out: a git-ignored path, a third-party tree, the
 * version control and the plan state.
 * <p>
 * The lookup reads the working tree at the time it is asked and changes no record: what it finds is evidence for the
 * rule that asked, never a stored file of the module.
 *
 * @since 0.1
 */
public final class ModuleFiles {

    private final Path root;
    private final Set<String> ignored;

    private ModuleFiles(Path root, Set<String> ignored) {
        this.root = root;
        this.ignored = ignored;
    }

    /**
     * @param projectRoot  the canonical project root the caller's confinement approved; it is taken as it stands and
     *                     never resolved here, so a root that is a link, also one put in the root's place
     *                     afterwards, finds no file; a real directory at the same path is the project
     * @param ignoredPaths the git-ignored paths, relative to the project root; a path that is blank, absolute or starts
     *                     with a step out of the root is dropped, and a trailing separator is not part of a path
     * @return the lookup over that project
     * @throws NullPointerException if the root or the paths are {@code null}
     */
    public static ModuleFiles of(Path projectRoot, Collection<String> ignoredPaths) {
        Objects.requireNonNull(projectRoot, "projectRoot");
        Objects.requireNonNull(ignoredPaths, "ignoredPaths");
        var normalized = new LinkedHashSet<String>();
        for (var path : ignoredPaths) {
            ModuleDiscovery.normalizeIgnored(path).ifPresent(normalized::add);
        }
        return new ModuleFiles(projectRoot, normalized);
    }

    /**
     * The lookup of a crawl, over the root the confinement approved and the ignored paths the crawl decided with. The
     * root is taken as it stands, as {@link #of(Path, Collection)} takes it: resolving it again would let the target
     * of a link put in its place afterwards become the project. The paths are taken as they stand too, where {@code of}
     * normalizes a listing, so the lookup leaves out exactly what the crawl left out.
     *
     * @param canonicalRoot the canonical project root the confinement approved
     * @param ignored       the ignored paths, already normalized and relative to that root
     * @return the lookup over that project
     */
    static ModuleFiles ofApprovedRoot(Path canonicalRoot, Set<String> ignored) {
        return new ModuleFiles(canonicalRoot, Set.copyOf(ignored));
    }

    /**
     * @param facts the module whose directory is asked
     * @param asked the module-relative names the rules ask for
     * @return the asked names that are files of the module; the names alone are looked up, so no name means no read,
     *         and a module whose path the platform refuses holds none
     * @throws NullPointerException if the facts or the names are {@code null}
     */
    public Set<String> present(DiscoveredModuleFacts facts, Set<String> asked) {
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(asked, "asked");
        if (asked.isEmpty()) {
            return Set.of();
        }
        Path directory;
        try {
            directory = root.resolve(facts.path()).normalize();
        } catch (InvalidPathException _) {
            return Set.of();
        }
        return asked.stream().filter(name -> isModuleFile(directory, name)).collect(Collectors.toUnmodifiableSet());
    }

    private boolean isModuleFile(Path directory, String name) {
        Path relative;
        try {
            relative = Path.of(name);
        } catch (InvalidPathException _) {
            return false;
        }
        if (relative.isAbsolute() || !relative.normalize().toString().equals(name) || hasParentStep(relative)) {
            return false;
        }
        var file = directory.resolve(relative).normalize();
        return file.startsWith(directory) && file.startsWith(root) && !isLeftOut(file)
                && ConfinedFiles.canonicalUnder(root, file).filter(Files::isRegularFile)
                .filter(canonical -> !isLeftOut(canonical)).isPresent();
    }

    /** A name that leaves the module and comes back, {@code ../service/x}, is one path of the file too many. */
    private static boolean hasParentStep(Path relative) {
        for (var segment : relative) {
            if ("..".equals(segment.toString())) {
                return true;
            }
        }
        return false;
    }

    private boolean isLeftOut(Path file) {
        for (var segment : root.relativize(file)) {
            if (ModuleDiscovery.SKIPPED_DIRECTORIES.contains(segment.toString())) {
                return true;
            }
        }
        return ModuleDiscovery.isIgnored(root, ignored, file) || ThirdPartyTrees.contains(root, file);
    }
}
