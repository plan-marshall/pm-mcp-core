/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The check of a checkout's team configuration before it lands (Domain Extensions § Checking a checkout before it
 * lands, PM-EXT-7).
 * <p>
 * Given a checkout's root, the check reads only its {@code .marshall/config/project.json} and
 * {@code .marshall/config/workflow.json} through the closed readers of this plan, and takes the unit verification of the
 * project's workflow units as a port the caller fills (the unit verification lives in {@code pm-workflow}, which
 * {@code pm-core} may not depend on). It reads no machine level and writes nothing. A root that holds no
 * {@code .marshall/} is valid with no findings.
 * <p>
 * The route {@code POST /api/v1/config/check} and the terminal verb {@code pm-operator config check} are owed outside:
 * they are plan-marshall-mcp and pm-mcp-clients work.
 *
 * @since 0.1
 */
@UtilityClass
public class ConfigCheck {

    /** The team configuration directory, relative to a checkout's root. */
    public static final String CONFIG_DIRECTORY = ".marshall/config/";

    /**
     * The unit verification of the project's workflow units. The implementation lives in {@code pm-workflow} or the
     * assembly and reads only the checkout's own units.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface UnitVerifier {

        /**
         * @param root the checkout's root
         * @return every verification finding, each with its file and pointer or line
         */
        List<ConfigFinding> verify(Path root);
    }

    /**
     * Checks a checkout without unit verification.
     *
     * @param root the checkout's root
     * @return every finding, each with file, pointer or line, reason and consequence class
     */
    public static List<ConfigFinding> check(Path root) {
        return check(root, ignored -> List.of());
    }

    /**
     * Checks a checkout.
     *
     * @param root    the checkout's root
     * @param verifier the unit verification to run beside the file readers
     * @return every finding, each with file, pointer or line, reason and consequence class
     */
    public static List<ConfigFinding> check(Path root, UnitVerifier verifier) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(verifier, "verifier");
        var normalized = root.toAbsolutePath().normalize();
        var config = normalized.resolve(CONFIG_DIRECTORY);
        Path realRoot;
        try {
            realRoot = normalized.toRealPath();
        } catch (IOException _) {
            return List.of(outside(ConfigFileReader.Kind.PROJECT, CONFIG_DIRECTORY,
                    "the checkout cannot be resolved").findings().getFirst());
        }
        var marshall = normalized.resolve(".marshall");
        if (!Files.exists(marshall)) {
            if (Files.isSymbolicLink(marshall)) {
                return List.of(outside(ConfigFileReader.Kind.PROJECT, CONFIG_DIRECTORY,
                        "the .marshall symbolic link has no target").findings().getFirst());
            }
            return List.of();
        }
        if (!Files.exists(config)) {
            if (Files.isSymbolicLink(config)) {
                return directoryRefusal(realRoot, verifier,
                        "the .marshall/config symbolic link has no target");
            }
            return verifier.verify(realRoot);
        }
        Path realConfig;
        try {
            realConfig = config.toRealPath();
        } catch (IOException _) {
            return directoryRefusal(realRoot, verifier, "the .marshall/config directory cannot be resolved");
        }
        if (!Files.isDirectory(realConfig) || !realConfig.startsWith(realRoot)) {
            return directoryRefusal(realRoot, verifier, "the .marshall/config directory leaves the checkout");
        }
        var findings = new ArrayList<ConfigFinding>();
        for (var kind : List.of(ConfigFileReader.Kind.PROJECT, ConfigFileReader.Kind.WORKFLOW)) {
            findings.addAll(read(realRoot, realConfig, kind).findings());
        }
        findings.addAll(verifier.verify(realRoot));
        return List.copyOf(findings);
    }

    private static ConfigFileReader.Reading read(Path realRoot, Path realConfig, ConfigFileReader.Kind kind) {
        var file = realConfig.resolve(kind.fileName());
        if (!Files.exists(file) && !Files.isSymbolicLink(file)) {
            return ConfigFileReader.read(kind, kind.fileName(), null);
        }
        try {
            var realFile = file.toRealPath();
            if (!realFile.startsWith(realRoot)) {
                return outside(kind, kind.fileName(), "the configuration file leaves the checkout");
            }
            if (!Files.isRegularFile(realFile)) {
                return outside(kind, kind.fileName(), "the configuration entry is not a regular file");
            }
            return ConfigFileReader.read(kind, kind.fileName(), Files.readString(realFile, StandardCharsets.UTF_8));
        } catch (IOException _) {
            return outside(kind, kind.fileName(), "the configuration file cannot be resolved or read");
        }
    }

    private static List<ConfigFinding> directoryRefusal(Path realRoot, UnitVerifier verifier, String detail) {
        var findings = new ArrayList<ConfigFinding>();
        findings.add(outside(ConfigFileReader.Kind.PROJECT, CONFIG_DIRECTORY, detail).findings().getFirst());
        findings.addAll(verifier.verify(realRoot));
        return List.copyOf(findings);
    }

    private static ConfigFileReader.Reading outside(ConfigFileReader.Kind kind, String file, String detail) {
        return ConfigFileReader.Reading.builder().kind(kind).file(file).status(ConfigFileReader.Status.INVALID)
                .values(Map.of())
                .findings(List.of(ConfigFinding.builder().file(file).pointer("")
                        .code(ConfigFinding.Code.CONFIG_INVALID)
                        .reason("%s: %s".formatted(ConfigFinding.Code.CONFIG_INVALID.wireName(), detail))
                        .consequenceClass(kind.consequenceClass()).build()))
                .build();
    }
}
