/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.Objects;

/**
 * One changed line range of a production file of the plan, the unit a mutation report that locates mutants by line
 * range is judged in (Phase Workflows § Mutation Step).
 *
 * @param filePath  the repository-relative path of the changed file, non-blank
 * @param startLine the first changed line of the range, at least 1
 * @param endLine   the last changed line of the range, at least {@code startLine}
 * @since 0.1
 */
public record ChangedRange(String filePath, int startLine, int endLine) {

    /**
     * @throws NullPointerException     if the file path is {@code null}
     * @throws IllegalArgumentException if the file path is blank or the range is invalid
     */
    public ChangedRange {
        Objects.requireNonNull(filePath, "filePath");
        if (filePath.isBlank()) {
            throw new IllegalArgumentException("filePath must not be blank");
        }
        if (startLine < 1 || endLine < startLine) {
            throw new IllegalArgumentException("the range must be a valid line range");
        }
    }

    /**
     * @return the range in the {@code <path>:<start>-<end>} wire form of the {@code changes} argument
     */
    public String entry() {
        return filePath + ":" + startLine + "-" + endLine;
    }
}
