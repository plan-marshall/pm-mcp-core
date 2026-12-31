/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.discovery.DescriptorParseException;
import de.planmarshall.core.discovery.PackageJsonParser;

/**
 * The one check for a package that is not npm's (Domain Extensions § Commands a Project Names Itself): a lockfile of
 * {@code pnpm}, {@code yarn} or {@code bun}, or a {@code package.json} whose {@code packageManager} field names another
 * tool than npm. Both the command-name lookup and an npm build job ask it; the job reads the working tree at the start
 * of the job, because a plan can change it.
 * <p>
 * The check distinguishes a package that is npm's from one whose descriptor cannot be checked: a missing, unreadable,
 * oversized or unconfined descriptor is {@link Inspection.Unchecked}, never silently npm's. A symbolic link of a
 * descriptor is followed only when its real path stays inside the given workspace root.
 *
 * @since 0.1
 */
@UtilityClass
public class OtherPackageManager {

    /** The tool name of the package manager this runtime runs. */
    public static final String NPM = "npm";

    private static final long MAX_PACKAGE_JSON_BYTES = 1024L * 1024L;

    private static final String PACKAGE_JSON = "package.json";

    private static final List<Map.Entry<String, String>> LOCKFILES = List.of(
            Map.entry("pnpm-lock.yaml", "pnpm"),
            Map.entry("yarn.lock", "yarn"),
            Map.entry("bun.lock", "bun"),
            Map.entry("bun.lockb", "bun"));

    /**
     * What the package-manager check found for a package directory.
     *
     * @since 0.1
     */
    public sealed interface Inspection permits Inspection.Npm, Inspection.Other, Inspection.Unchecked {

        /** The package directory is npm's or names no other manager. */
        record Npm() implements Inspection {
        }

        /**
         * The package directory names another package manager.
         *
         * @param manager the package manager's name
         * @since 0.1
         */
        record Other(String manager) implements Inspection {

            /**
             * @throws NullPointerException if the manager is {@code null}
             */
            public Other {
                Objects.requireNonNull(manager, "manager");
            }
        }

        /**
         * The check could not complete, so the package cannot be taken for npm's.
         *
         * @param reason why the check could not complete
         * @since 0.1
         */
        record Unchecked(String reason) implements Inspection {

            /**
             * @throws NullPointerException if the reason is {@code null}
             */
            public Unchecked {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    /**
     * Answers what the package directory names, confining a descriptor symbolic link to that directory.
     *
     * @param packageRoot the directory of the package
     * @return what the check found
     */
    public static Inspection inspect(Path packageRoot) {
        Objects.requireNonNull(packageRoot, "packageRoot");
        return inspect(packageRoot, packageRoot);
    }

    /**
     * Answers what the package directory names, confining a descriptor symbolic link to the workspace root.
     *
     * @param packageDirectory the directory of the package
     * @param workspaceRoot    the root the descriptor's real path must lie in
     * @return what the check found
     */
    public static Inspection inspect(Path packageDirectory, Path workspaceRoot) {
        Objects.requireNonNull(packageDirectory, "packageDirectory");
        Objects.requireNonNull(workspaceRoot, "workspaceRoot");
        for (var lockfile : LOCKFILES) {
            var candidate = packageDirectory.resolve(lockfile.getKey());
            if (present(candidate) && !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
                return new Inspection.Other(lockfile.getValue());
            }
        }
        return declaredManager(packageDirectory, workspaceRoot);
    }

    /**
     * Resolves npm's effective package directory inside the workspace root: starting at the working directory, it walks
     * up to the nearest directory holding a {@code package.json} or a lockfile, and never past the workspace root. A
     * subpackage with its own descriptor therefore keeps its own manager rather than inheriting an ancestor's.
     *
     * @param workingDirectory the directory the job runs in
     * @param workspaceRoot    the root the walk stops at
     * @return what the check of the effective package directory found
     */
    public static Inspection inspectInWorkspace(Path workingDirectory, Path workspaceRoot) {
        Objects.requireNonNull(workingDirectory, "workingDirectory");
        Objects.requireNonNull(workspaceRoot, "workspaceRoot");
        var directory = workingDirectory.toAbsolutePath().normalize();
        var boundary = realOrNormalized(workspaceRoot);
        while (true) {
            if (hasPackageIndicator(directory)) {
                return inspect(directory, boundary);
            }
            if (directory.equals(boundary) || directory.getParent() == null || !directory.startsWith(boundary)) {
                return new Inspection.Npm();
            }
            directory = directory.getParent();
        }
    }

    private static boolean hasPackageIndicator(Path directory) {
        if (present(directory.resolve(PACKAGE_JSON))) {
            return true;
        }
        for (var lockfile : LOCKFILES) {
            if (present(directory.resolve(lockfile.getKey()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean present(Path path) {
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path);
    }

    private static Path realOrNormalized(Path path) {
        try {
            return path.toAbsolutePath().normalize().toRealPath();
        } catch (IOException _) {
            return path.toAbsolutePath().normalize();
        }
    }

    private static Inspection declaredManager(Path packageDirectory, Path workspaceRoot) {
        var packageJson = packageDirectory.resolve(PACKAGE_JSON);
        if (!present(packageJson)) {
            return new Inspection.Npm();
        }
        try {
            if (!Files.isRegularFile(packageJson)) {
                return new Inspection.Unchecked("package.json is not a regular file");
            }
            var real = packageJson.toRealPath();
            var root = workspaceRoot.toAbsolutePath().normalize().toRealPath();
            if (!real.startsWith(root)) {
                return new Inspection.Unchecked("package.json resolves outside the workspace");
            }
            if (Files.size(real) > MAX_PACKAGE_JSON_BYTES) {
                return new Inspection.Unchecked("package.json is larger than 1 MiB");
            }
            var field = PackageJsonParser.parse(Files.readAllBytes(real), PACKAGE_JSON).packageManager();
            if (field == null || field.isBlank()) {
                return new Inspection.Npm();
            }
            var declared = field.trim();
            var separator = declared.indexOf('@');
            var name = (separator >= 0 ? declared.substring(0, separator) : declared).trim().toLowerCase(Locale.ROOT);
            return name.isEmpty() || NPM.equals(name) ? new Inspection.Npm() : new Inspection.Other(name);
        } catch (IOException _) {
            return new Inspection.Unchecked("package.json cannot be read");
        } catch (DescriptorParseException _) {
            return new Inspection.Unchecked("package.json is not valid JSON");
        }
    }
}
