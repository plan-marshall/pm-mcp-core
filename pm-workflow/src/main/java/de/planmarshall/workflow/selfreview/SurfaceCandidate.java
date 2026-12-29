/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.List;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved;

/**
 * A place a detector asks the reviewer to look at. It is no finding: the task judges it.
 *
 * @param detector the name of the detector
 * @param path     the path of the file at the head, or at the base for a file the change deleted
 * @param lines    the lines the candidate stands on, at the head, or those of {@code removed} when it holds lines
 * @param cause    the text of the file that caused the candidate
 * @param reason   what does not fit, in one sentence
 * @param basePath the path at the base of a removed guard whose file the change renamed; {@code null} otherwise
 * @param removed  the lines the head no longer has: those at the base a removed guard stood on, or those of a file the
 *                 fix deleted, as it was at the last reviewed round; empty for every other candidate
 * @since 0.1
 */
@Builder
public record SurfaceCandidate(String detector, String path, LineRange lines, String cause, String reason,
@Nullable String basePath, List<SecurityGuardRemoved.RemovedLine> removed) {

    /**
     * Copies the removed lines.
     *
     * @throws NullPointerException if a required component is {@code null}
     */
    public SurfaceCandidate {
        Objects.requireNonNull(detector, "detector");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(lines, "lines");
        Objects.requireNonNull(cause, "cause");
        Objects.requireNonNull(reason, "reason");
        removed = List.copyOf(Objects.requireNonNull(removed, "removed"));
    }

    /**
     * @param detector the name of the detector
     * @param path     the path of the file at the head
     * @param lines    the lines at the head
     * @param cause    the text that caused the candidate
     * @param reason   what does not fit, in one sentence
     * @return a candidate at the head
     */
    public static SurfaceCandidate atHead(String detector, String path, LineRange lines, String cause, String reason) {
        return new SurfaceCandidate(detector, path, lines, cause, reason, null, List.of());
    }
}
