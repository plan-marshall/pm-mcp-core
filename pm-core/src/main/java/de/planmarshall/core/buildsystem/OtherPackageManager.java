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
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.PatternSyntaxException;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.discovery.DescriptorParseException;
import de.planmarshall.core.discovery.PackageJsonParser;

/**
 * The one check for a package that is not npm's (Domain Extensions § Commands a Project Names Itself): a lockfile of
 * {@code pnpm}, {@code yarn} or {@code bun}, or a {@code package.json} whose {@code packageManager} field names another
 * tool than npm. Both the command-name lookup and an npm build job ask it; the job reads the working tree at the start
 * of the job, because a plan can change it.
 * <p>
 * The check distinguishes a package that is npm's from one whose descriptor cannot be checked: an unreadable,
 * oversized or unconfined descriptor is {@link Inspection.Unchecked}, never silently npm's; a missing descriptor names
 * no other manager. A symbolic link of a descriptor is followed only when its real path stays inside the given
 * workspace root.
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
     * declared workspace member resolves to the ancestor workspace that owns it, while a subpackage with its own
     * descriptor and no owning workspace keeps its own manager.
     *
     * @param workingDirectory the directory the job runs in
     * @param workspaceRoot    the root the walk stops at
     * @return what the check of the effective package directory found
     */
    public static Inspection inspectInWorkspace(Path workingDirectory, Path workspaceRoot) {
        Objects.requireNonNull(workingDirectory, "workingDirectory");
        Objects.requireNonNull(workspaceRoot, "workspaceRoot");
        var directory = realOrNormalized(workingDirectory);
        var boundary = realOrNormalized(workspaceRoot);
        while (true) {
            if (hasPackageIndicator(directory)) {
                if (present(directory.resolve(PACKAGE_JSON))) {
                    var owner = workspaceOwner(directory, boundary);
                    if (owner.isPresent()) {
                        return inspect(owner.get(), boundary);
                    }
                }
                return inspect(directory, boundary);
            }
            if (directory.equals(boundary) || directory.getParent() == null || !directory.startsWith(boundary)) {
                return new Inspection.Npm();
            }
            directory = directory.getParent();
        }
    }

    private static Optional<Path> workspaceOwner(Path packageDirectory, Path boundary) {
        var current = packageDirectory.getParent();
        while (current != null && (current.equals(boundary) || current.startsWith(boundary))) {
            var descriptor = descriptorOf(current, boundary);
            if (descriptor.isPresent() && matchesWorkspace(packageDirectory, current, descriptor.get().workspaces())) {
                return Optional.of(current);
            }
            if (current.equals(boundary)) {
                break;
            }
            current = current.getParent();
        }
        return Optional.empty();
    }

    private static Optional<PackageJsonParser.PackageJsonDescriptor> descriptorOf(Path directory, Path boundary) {
        var packageJson = directory.resolve(PACKAGE_JSON);
        if (!present(packageJson)) {
            return Optional.empty();
        }
        try {
            if (!Files.isRegularFile(packageJson)) {
                return Optional.empty();
            }
            var real = packageJson.toRealPath();
            var root = boundary.toAbsolutePath().normalize().toRealPath();
            if (!real.startsWith(root) || Files.size(real) > MAX_PACKAGE_JSON_BYTES) {
                return Optional.empty();
            }
            return Optional.of(PackageJsonParser.parse(Files.readAllBytes(real), PACKAGE_JSON));
        } catch (IOException | DescriptorParseException _) {
            return Optional.empty();
        }
    }

    private static boolean matchesWorkspace(Path member, Path owner, List<String> globs) {
        var relative = owner.relativize(member);
        if (relative.getNameCount() == 0) {
            return false;
        }
        var separator = FileSystems.getDefault().getSeparator();
        for (var glob : globs) {
            if (glob == null || glob.isBlank()) {
                continue;
            }
            var normalized = glob.replace('\\', '/');
            while (normalized.startsWith("./")) {
                normalized = normalized.substring(2);
            }
            while (normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            if (normalized.isEmpty()) {
                continue;
            }
            normalized = normalized.replace("/", separator);
            try {
                if (FileSystems.getDefault().getPathMatcher("glob:" + normalized).matches(relative)) {
                    return true;
                }
            } catch (PatternSyntaxException _) {
                // a malformed workspace glob matches no member
            }
        }
        return false;
    }

    private static boolean hasPackageIndicator(Path directory) {
        if (present(directory.resolve(PACKAGE_JSON))) {
            return true;
        }
        for (var lockfile : LOCKFILES) {
            var candidate = directory.resolve(lockfile.getKey());
            if (present(candidate) && !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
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
