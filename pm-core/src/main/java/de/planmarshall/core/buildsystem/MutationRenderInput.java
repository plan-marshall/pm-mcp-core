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

import java.util.List;
import java.util.Objects;
import lombok.Builder;

/**
 * The caller-supplied inputs with which a {@code mutation} template renders its change group and its job placeholders
 * (Domain Extensions § Change Group of a {@code mutation} Template; Job Runtime § Server-only {@code mutation} Verb).
 * <p>
 * {@code changes} is the sorted, comma-separated list of {@code <path>:<start>-<end>} entries of the plan's changed
 * production lines. {@code sourceRoots} are the repository-relative production source roots of the build map, longest
 * prefix first. {@code jobDirectory} is the job's own directory and {@code workers} the number of processors the job may
 * use.
 *
 * @param changes      the {@code changes} argument, comma-separated {@code <path>:<start>-<end>} entries
 * @param sourceRoots  the repository-relative production source roots of the build map; may be empty
 * @param jobDirectory the job's own directory; not blank
 * @param workers      the number of processors the job may use, at least 1
 * @since 0.1
 */
@Builder
public record MutationRenderInput(String changes, List<String> sourceRoots, String jobDirectory, int workers) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the job directory is blank or the worker count below 1
     */
    public MutationRenderInput {
        Objects.requireNonNull(changes, "changes");
        sourceRoots = List.copyOf(Objects.requireNonNull(sourceRoots, "sourceRoots"));
        Objects.requireNonNull(jobDirectory, "jobDirectory");
        if (jobDirectory.isBlank()) {
            throw new IllegalArgumentException("jobDirectory must not be blank");
        }
        if (workers < 1) {
            throw new IllegalArgumentException("workers must be at least 1: " + workers);
        }
    }
}
