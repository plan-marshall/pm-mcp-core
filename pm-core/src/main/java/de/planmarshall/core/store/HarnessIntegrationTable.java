/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The single compiled harness-integration table of the repository (Operator decisions 2026-12-11, G12 and H19): per
 * harness row of {@code doc/specification/harness-integration/01-harness-detection.adoc} of {@code pm-mcp-clients}, the
 * project skill directory, the project-configuration paths protected in a plan and the instruction files the harness
 * loads.
 * <p>
 * The table is compiled data, never read from the harness profile or from the sibling checkout at run time: the
 * generated profile schema carries no protected project-configuration paths, and a test pins the columns against a
 * committed golden copy of the block that names its source path and commit (F-10). Re-pinning the golden copy when
 * {@code pm-mcp-clients} changes the table is owed outside this repository. {@link ProtectedPaths} reads the protected
 * project-configuration paths; a later plan reads the instruction files and compiles no table of its own.
 * <p>
 * The paths are repository-relative patterns in the table's own form: a pattern ending in {@code /**} names every file
 * below that directory, and every other pattern names a file at the repository root. Instruction files are file names
 * at any depth, a directory pattern below which every {@code .md} file is an instruction file
 * ({@code .claude/rules/**\/*.md}), and the imports a harness resolves from them.
 *
 * @since 0.1
 */
@UtilityClass
public final class HarnessIntegrationTable {

    /**
     * One harness row: the profile id, the project skill directory, the project-configuration paths protected in a plan
     * and the instruction files the harness loads.
     *
     * @param profile                          the harness profile id
     * @param projectSkillDirectory            the harness's own project skill directory, relative to the repository
     *                                         and without a closing {@code /}
     * @param protectedProjectConfigurationPaths the repository-relative path patterns of the project configuration
     * @param instructionFiles                 the instruction file names and patterns, at any depth
     * @since 0.1
     */
    @Builder
    public record Harness(String profile, String projectSkillDirectory,
    List<String> protectedProjectConfigurationPaths, List<String> instructionFiles) {

        /**
         * @param profile                          the profile id
         * @param projectSkillDirectory            the project skill directory
         * @param protectedProjectConfigurationPaths the protected project-configuration patterns, copied
         * @param instructionFiles                 the instruction files and patterns, copied
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the profile is blank
         */
        public Harness {
            Objects.requireNonNull(profile, "profile");
            if (profile.isBlank()) {
                throw new IllegalArgumentException("profile must not be blank");
            }
            Objects.requireNonNull(projectSkillDirectory, "projectSkillDirectory");
            protectedProjectConfigurationPaths = List
                    .copyOf(Objects.requireNonNull(protectedProjectConfigurationPaths, "protectedProjectConfigurationPaths"));
            instructionFiles = List.copyOf(Objects.requireNonNull(instructionFiles, "instructionFiles"));
        }
    }

    private static final String CLAUDE_MD = "CLAUDE.md";

    private static final String AGENTS_MD = "AGENTS.md";

    /** Every harness row of the table, in the table's order. */
    public static final List<Harness> HARNESSES = List.of(
            new Harness("claude", ".claude/skills", List.of(".claude/**", ".mcp.json"),
                    List.of(CLAUDE_MD, "CLAUDE.local.md", AGENTS_MD, ".claude/rules/**/*.md")),
            new Harness("opencode", ".opencode/skills", List.of(".opencode/**", "opencode.json", "opencode.jsonc"),
                    List.of(AGENTS_MD, CLAUDE_MD)),
            new Harness("antigravity", ".agents/skills", List.of(".agents/**"), List.of("GEMINI.md", AGENTS_MD)),
            new Harness("codex", ".agents/skills", List.of(".codex/**", ".agents/**"),
                    List.of(AGENTS_MD, "AGENTS.override.md")));

    /**
     * @return the union of the protected project-configuration paths of every harness row, in table order
     */
    public static List<String> protectedProjectConfigurationPaths() {
        return HARNESSES.stream().flatMap(harness -> harness.protectedProjectConfigurationPaths().stream()).distinct()
                .toList();
    }

    /**
     * @return the union of the instruction files of every harness row, in table order
     */
    public static List<String> instructionFiles() {
        return HARNESSES.stream().flatMap(harness -> harness.instructionFiles().stream()).distinct().toList();
    }

    /**
     * @param profile the harness profile id
     * @return the row of that profile, or empty when the table names no such harness
     */
    public static Optional<Harness> byProfile(String profile) {
        Objects.requireNonNull(profile, "profile");
        return HARNESSES.stream().filter(harness -> harness.profile().equals(profile)).findFirst();
    }
}
