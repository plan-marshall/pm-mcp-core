/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.util.List;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.PullRequestView;

/**
 * The changed files of a pull request as the rules over them read it.
 *
 * @param changedPaths   the changed repository-relative paths
 * @param complete       whether the list names every changed path
 * @param hooksDirectory the project's effective {@code core.hooksPath}, repository-relative; {@code null} where none is
 *                       set
 * @since 0.1
 */
public record PullRequestChange(List<String> changedPaths, boolean complete, @Nullable String hooksDirectory) {

    /** @throws NullPointerException if the paths are {@code null} */
    public PullRequestChange {
        changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
    }

    /**
     * @param view           the pull request as the forge answered it
     * @param hooksDirectory the project's effective hooks directory, or {@code null}
     * @return its changed files
     */
    public static PullRequestChange of(PullRequestView view, @Nullable String hooksDirectory) {
        return new PullRequestChange(view.changedPaths(), view.changedPathsComplete(), hooksDirectory);
    }
}
