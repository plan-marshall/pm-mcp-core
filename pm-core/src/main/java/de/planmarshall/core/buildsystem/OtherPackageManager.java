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
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.discovery.DescriptorParseException;
import de.planmarshall.core.discovery.PackageJsonParser;

/**
 * The one check for a package that is not npm's (Domain Extensions § Commands a Project Names Itself): a lockfile of
 * {@code pnpm}, {@code yarn} or {@code bun}, or a {@code package.json} whose {@code packageManager} field names another
 * tool than npm. Both the command-name lookup and an npm build job ask it; the job reads the working tree at the start
 * of the job, because a plan can change it.
 *
 * @since 0.1
 */
@UtilityClass
public class OtherPackageManager {

    /** The tool name of the package manager this runtime runs. */
    public static final String NPM = "npm";

    private static final long MAX_PACKAGE_JSON_BYTES = 1024L * 1024L;

    private static final List<Map.Entry<String, String>> LOCKFILES = List.of(
            Map.entry("pnpm-lock.yaml", "pnpm"),
            Map.entry("yarn.lock", "yarn"),
            Map.entry("bun.lock", "bun"),
            Map.entry("bun.lockb", "bun"));

    /**
     * Answers which other package manager the package directory names.
     *
     * @param packageRoot the directory of the package
     * @return the manager's name, or empty when the package is npm's or names no manager
     */
    public static Optional<String> check(Path packageRoot) {
        Objects.requireNonNull(packageRoot, "packageRoot");
        for (var lockfile : LOCKFILES) {
            var candidate = packageRoot.resolve(lockfile.getKey());
            if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
                return Optional.of(lockfile.getValue());
            }
        }
        return declaredManager(packageRoot);
    }

    private static Optional<String> declaredManager(Path packageRoot) {
        var packageJson = packageRoot.resolve("package.json");
        try {
            if (!Files.isRegularFile(packageJson, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(packageJson) > MAX_PACKAGE_JSON_BYTES) {
                return Optional.empty();
            }
            var field = PackageJsonParser.parse(Files.readAllBytes(packageJson), "package.json").packageManager();
            if (field == null || field.isBlank()) {
                return Optional.empty();
            }
            var declared = field.trim();
            var separator = declared.indexOf('@');
            var name = (separator >= 0 ? declared.substring(0, separator) : declared).trim().toLowerCase(Locale.ROOT);
            return name.isEmpty() || NPM.equals(name) ? Optional.empty() : Optional.of(name);
        } catch (IOException | DescriptorParseException _) {
            return Optional.empty();
        }
    }
}
