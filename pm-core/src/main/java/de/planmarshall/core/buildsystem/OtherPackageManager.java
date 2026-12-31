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
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.PatternSyntaxException;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.discovery.DescriptorParseException;
import de.planmarshall.core.discovery.PackageJsonParser;
import de.planmarshall.core.discovery.PackageJsonParser.PackageJsonDescriptor;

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

    private static final String PNPM_WORKSPACE = "pnpm-workspace.yaml";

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

    private sealed interface DescriptorRead permits DescriptorRead.Missing, DescriptorRead.Unchecked,
            DescriptorRead.Read {

        record Missing() implements DescriptorRead {
        }

        record Unchecked(String reason) implements DescriptorRead {
        }

        record Read(PackageJsonDescriptor descriptor) implements DescriptorRead {
        }
    }

    private sealed interface Owner permits Owner.Found, Owner.Missing, Owner.Unchecked {

        record Found(Path directory) implements Owner {
        }

        record Missing() implements Owner {
        }

        record Unchecked(String reason) implements Owner {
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
        return switch (readPackageJson(packageDirectory, workspaceRoot)) {
            case DescriptorRead.Missing _ -> new Inspection.Npm();
            case DescriptorRead.Unchecked(String reason) -> new Inspection.Unchecked(reason);
            case DescriptorRead.Read(var descriptor) -> declaredManager(descriptor);
        };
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
                return inspectPackage(directory, boundary);
            }
            if (directory.equals(boundary) || directory.getParent() == null || !directory.startsWith(boundary)) {
                return new Inspection.Npm();
            }
            directory = directory.getParent();
        }
    }

    private static Inspection inspectPackage(Path directory, Path boundary) {
        var member = inspect(directory, boundary);
        if (member instanceof Inspection.Npm && present(directory.resolve(PACKAGE_JSON))) {
            return switch (workspaceOwner(directory, boundary)) {
                case Owner.Found(var owner) -> inspect(owner, boundary);
                case Owner.Unchecked(var reason) -> new Inspection.Unchecked(reason);
                case Owner.Missing _ -> member;
            };
        }
        return member;
    }

    private static Owner workspaceOwner(Path member, Path boundary) {
        var current = member.getParent();
        while (current != null && (current.equals(boundary) || current.startsWith(boundary))) {
            var packageJsonOwner = ownerFromPackageJson(member, current, boundary);
            if (!(packageJsonOwner instanceof Owner.Missing)) {
                return packageJsonOwner;
            }
            var pnpmOwner = ownerFromPnpmWorkspace(member, current, boundary);
            if (!(pnpmOwner instanceof Owner.Missing)) {
                return pnpmOwner;
            }
            current = current.equals(boundary) ? null : current.getParent();
        }
        return new Owner.Missing();
    }

    private static Owner ownerFromPackageJson(Path member, Path owner, Path boundary) {
        return switch (readPackageJson(owner, boundary)) {
            case DescriptorRead.Missing _ -> new Owner.Missing();
            case DescriptorRead.Unchecked(String reason) -> new Owner.Unchecked(reason);
            case DescriptorRead.Read(var descriptor) -> matchesWorkspace(member, owner, descriptor.workspaces())
                    ? new Owner.Found(owner)
                    : new Owner.Missing();
        };
    }

    private static Owner ownerFromPnpmWorkspace(Path member, Path owner, Path boundary) {
        var workspaceFile = owner.resolve(PNPM_WORKSPACE);
        if (!present(workspaceFile)) {
            return new Owner.Missing();
        }
        try {
            if (!Files.isRegularFile(workspaceFile)) {
                return new Owner.Unchecked("pnpm-workspace.yaml is not a regular file");
            }
            var real = workspaceFile.toRealPath();
            var root = boundary.toAbsolutePath().normalize().toRealPath();
            if (!real.startsWith(root)) {
                return new Owner.Unchecked("pnpm-workspace.yaml resolves outside the workspace");
            }
            if (Files.size(real) > MAX_PACKAGE_JSON_BYTES) {
                return new Owner.Unchecked("pnpm-workspace.yaml is larger than 1 MiB");
            }
            var packages = pnpmWorkspacePackages(new String(Files.readAllBytes(real), StandardCharsets.UTF_8));
            return matchesWorkspace(member, owner, packages) ? new Owner.Found(owner) : new Owner.Missing();
        } catch (IOException _) {
            return new Owner.Unchecked("pnpm-workspace.yaml cannot be read");
        }
    }

    private static DescriptorRead readPackageJson(Path directory, Path boundary) {
        var packageJson = directory.resolve(PACKAGE_JSON);
        if (!present(packageJson)) {
            return new DescriptorRead.Missing();
        }
        try {
            if (!Files.isRegularFile(packageJson)) {
                return new DescriptorRead.Unchecked("package.json is not a regular file");
            }
            var real = packageJson.toRealPath();
            var root = boundary.toAbsolutePath().normalize().toRealPath();
            if (!real.startsWith(root)) {
                return new DescriptorRead.Unchecked("package.json resolves outside the workspace");
            }
            if (Files.size(real) > MAX_PACKAGE_JSON_BYTES) {
                return new DescriptorRead.Unchecked("package.json is larger than 1 MiB");
            }
            return new DescriptorRead.Read(PackageJsonParser.parse(Files.readAllBytes(real), PACKAGE_JSON));
        } catch (IOException _) {
            return new DescriptorRead.Unchecked("package.json cannot be read");
        } catch (DescriptorParseException _) {
            return new DescriptorRead.Unchecked("package.json is not valid JSON");
        }
    }

    private static Inspection declaredManager(PackageJsonDescriptor descriptor) {
        var field = descriptor.packageManager();
        if (field == null || field.isBlank()) {
            return new Inspection.Npm();
        }
        var declared = field.trim();
        var separator = declared.indexOf('@');
        var name = (separator >= 0 ? declared.substring(0, separator) : declared).trim().toLowerCase(Locale.ROOT);
        return name.isEmpty() || NPM.equals(name) ? new Inspection.Npm() : new Inspection.Other(name);
    }

    private static List<String> pnpmWorkspacePackages(String yaml) {
        var lines = yaml.split("\\R", -1);
        for (var index = 0; index < lines.length; index++) {
            var stripped = stripYamlComment(lines[index]).strip();
            if (stripped.startsWith("packages:")) {
                var inline = stripped.substring("packages:".length()).strip();
                return inline.isEmpty() ? yamlBlockPackages(lines, index + 1, yamlIndent(lines[index]))
                        : yamlInlineList(inline);
            }
        }
        return List.of();
    }

    private static List<String> yamlBlockPackages(String[] lines, int start, int keyIndent) {
        var packages = new ArrayList<String>();
        for (var index = start; index < lines.length; index++) {
            var rawLine = lines[index];
            var stripped = stripYamlComment(rawLine).strip();
            if (!stripped.isEmpty()) {
                var indent = yamlIndent(rawLine);
                if (!stripped.startsWith("-") && indent <= keyIndent) {
                    break;
                }
                if (stripped.startsWith("-") && indent >= keyIndent) {
                    var item = yamlScalar(stripped.substring(1));
                    if (!item.isEmpty()) {
                        packages.add(item);
                    }
                }
            }
        }
        return packages;
    }

    private static List<String> yamlInlineList(String text) {
        var body = text.strip();
        if (!body.startsWith("[") || !body.endsWith("]")) {
            return List.of();
        }
        var packages = new ArrayList<String>();
        for (var item : body.substring(1, body.length() - 1).split(",", -1)) {
            var value = yamlScalar(item);
            if (!value.isEmpty()) {
                packages.add(value);
            }
        }
        return packages;
    }

    private static String stripYamlComment(String line) {
        var quote = 0;
        var index = 0;
        while (index < line.length()) {
            var character = line.charAt(index);
            if (quote == 0 && character == '#') {
                return line.substring(0, index);
            }
            if (quote == '"' && character == '\\') {
                index += 2;
            } else {
                if (quote == 0 && (character == '\'' || character == '"')) {
                    quote = character;
                } else if (quote != 0 && character == quote) {
                    quote = 0;
                }
                index++;
            }
        }
        return line;
    }

    private static int yamlIndent(String line) {
        var indent = 0;
        while (indent < line.length() && line.charAt(indent) == ' ') {
            indent++;
        }
        return indent;
    }

    private static String yamlScalar(String raw) {
        var value = raw.strip();
        if (value.length() >= 2) {
            var first = value.charAt(0);
            var last = value.charAt(value.length() - 1);
            if (first == last && (first == '\'' || first == '"')) {
                value = value.substring(1, value.length() - 1);
                value = first == '"' ? value.replace("\\\"", "\"").replace("\\\\", "\\")
                        : value.replace("''", "'");
            }
        }
        return value;
    }

    private static boolean matchesWorkspace(Path member, Path owner, List<String> globs) {
        var relative = owner.relativize(member);
        if (relative.getNameCount() == 0) {
            return false;
        }
        var separator = FileSystems.getDefault().getSeparator();
        var matched = false;
        for (var raw : globs) {
            if (raw != null && !raw.isBlank()) {
                var pattern = raw.strip();
                var excluded = pattern.startsWith("!");
                if (excluded) {
                    pattern = pattern.substring(1);
                }
                var normalized = normalizeGlob(pattern, separator);
                if (!normalized.isEmpty() && matchesPattern(normalized, relative)) {
                    matched = !excluded;
                }
            }
        }
        return matched;
    }

    private static String normalizeGlob(String raw, String separator) {
        var normalized = raw.replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.replace("/", separator);
    }

    private static boolean matchesPattern(String pattern, Path relative) {
        try {
            return FileSystems.getDefault().getPathMatcher("glob:" + pattern).matches(relative);
        } catch (PatternSyntaxException _) {
            return false;
        }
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
}
