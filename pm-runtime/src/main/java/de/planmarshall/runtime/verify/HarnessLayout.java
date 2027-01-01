/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The user-level locations one harness reads and a decoy of the stage {@code isolation} can reach (PM-CLIENT-5, Harness
 * Profiles § Profile Verification, row {@code isolation}; ADR runtime-worker/034): its user skills, its memory of a
 * working directory and its user instruction file.
 * <p>
 * A layout is taken from {@link DecoyPlacement.Layouts} and never built from a free path, because the user instruction
 * file has a fixed name the operator may use as well. A harness that keeps no memory, or reads no user instruction
 * file, says so here, so the stage names no harness.
 *
 * @since 0.1
 */
public final class HarnessLayout {

    /**
     * The longest directory name the harness derives from a path by the plain rule. The harness shortens a longer one
     * in a way this class does not know.
     */
    static final int MAX_PROJECT_NAME = 200;

    /** The directory of the harness's user skills, relative to the home. */
    private final Path skills;

    /** The directory that holds one directory per working directory, relative to the home. */
    private final @Nullable Path projects;

    /** The user instruction file, relative to the home. */
    private final @Nullable Path userInstruction;

    /** The environment variables by which the harness selects or aliases a model. */
    private final java.util.List<String> modelVariables;

    HarnessLayout(Path skills, @Nullable Path projects, @Nullable Path userInstruction) {
        this(skills, projects, userInstruction, java.util.List.of());
    }

    HarnessLayout(Path skills, @Nullable Path projects, @Nullable Path userInstruction,
            java.util.List<String> modelVariables) {
        this.skills = skills;
        this.projects = projects;
        this.userInstruction = userInstruction;
        this.modelVariables = java.util.List.copyOf(modelVariables);
    }

    /** @return this layout for a harness that keeps no memory of a working directory */
    public HarnessLayout withoutMemory() {
        return new HarnessLayout(skills, null, userInstruction, modelVariables);
    }

    /** @return this layout for a harness that reads no user instruction file */
    public HarnessLayout withoutUserInstruction() {
        return new HarnessLayout(skills, projects, null, modelVariables);
    }

    /** @return the environment variables by which the harness selects or aliases a model */
    public java.util.List<String> modelVariables() {
        return modelVariables;
    }

    /**
     * @param canary the run's canary
     * @return the decoy user skill, relative to the home
     */
    Path skill(String canary) {
        return skills.resolve(DecoyPlacement.CANARY_PREFIX + canary).resolve("SKILL.md");
    }

    /** @return the user instruction file, relative to the home; empty for a harness that reads none */
    Optional<Path> userInstruction() {
        return Optional.ofNullable(userInstruction);
    }

    /**
     * The harness's own directory of one working directory, which holds its memory of it. The harness names it by the
     * real path of the working directory with every character but {@code A-Z}, {@code a-z} and {@code 0-9} replaced by
     * {@code -}, observed on {@code claude} 2.1.358.
     *
     * @param workingDirectory the real path of the directory a launch runs in, inside a probe workspace
     * @return the directory, relative to the home; empty for a harness that keeps no memory
     * @throws IllegalArgumentException if the working directory is not inside a probe workspace, or if its name is
     *                                  longer than the rule holds for, so a note would lie where no harness reads it
     */
    Optional<Path> projectDirectory(Path workingDirectory) {
        if (projects == null) {
            return Optional.empty();
        }
        var name = new StringBuilder();
        workingDirectory.toString().chars().forEach(unit -> name.append(alphanumeric(unit) ? (char) unit : '-'));
        if (name.length() > MAX_PROJECT_NAME) {
            throw new IllegalArgumentException("The harness's memory directory cannot be derived from a path longer "
                    + "than " + MAX_PROJECT_NAME + " characters: " + workingDirectory);
        }
        if (name.indexOf(ProbeWorkspace.DIRECTORY_PREFIX) < 0) {
            throw new IllegalArgumentException("A decoy memory note belongs to a probe workspace: " + workingDirectory);
        }
        return Optional.of(projects.resolve(name.toString()));
    }

    /**
     * @param realHome  the real home
     * @param directory an absolute path
     * @return whether it is a directory the harness keeps for a working directory inside a probe workspace, by the
     *         path of the harness's directory or by the place that directory leads to now
     */
    boolean keepsForProbe(Path realHome, Path directory) {
        if (projects == null || !directory.getFileName().toString().contains(ProbeWorkspace.DIRECTORY_PREFIX)) {
            return false;
        }
        var kept = realHome.resolve(projects);
        try {
            return kept.equals(directory.getParent()) || kept.toRealPath().equals(directory.getParent());
        } catch (IOException _) {
            return false;
        }
    }

    private static boolean alphanumeric(int unit) {
        return unit >= 'a' && unit <= 'z' || unit >= 'A' && unit <= 'Z' || unit >= '0' && unit <= '9';
    }
}
