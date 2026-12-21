/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The git half of a short landing (State Catalogue § Short Landings): prepares the kind's change in the primary
 * checkout under {@code landing.files} and in a short-lived worktree of the base branch under
 * {@code landing.pull-request} and {@code landing.main}, stages exactly the change set's paths, commits with the
 * message the call site resolves, pushes it, and removes the worktree on every exit. The {@code pm-provider-git}
 * primitive serves this port; the assembly wires it.
 * <p>
 * The port reads no git status: the caller hands the change set in as paths, exactly as {@code CommitSite.dirtyPaths}
 * hands it to {@code GitStageAndCommitPrimitive}. The three refusal causes are {@link #NOTHING_TO_LAND},
 * {@link #PATH_OUTSIDE_SET} and {@link #BASE_UNREACHABLE}.
 *
 * @since 0.1
 */
public interface ShortLandingGitPort {

    /** The change set is empty: there is nothing to land. */
    String NOTHING_TO_LAND = "nothing_to_land";

    /** A change set path lies outside the kind's set. */
    String PATH_OUTSIDE_SET = "path_outside_set";

    /** The base branch of the landing cannot be reached. */
    String BASE_UNREACHABLE = "base_unreachable";

    /**
     * Prepares the change under the project's landing in force.
     *
     * @param request the request
     * @return the outcome
     */
    Result prepare(PrepareRequest request);

    /**
     * The request of one short landing's git half.
     *
     * @param kind          the kind
     * @param landing       the project's landing in force ({@code landing.files}, {@code landing.pull-request} or
     *                      {@code landing.main})
     * @param primaryCheckout the root of the project's primary checkout
     * @param baseBranch    the project's base branch
     * @param branch        the branch to push to for {@code landing.pull-request}; {@code null} otherwise
     * @param message       the commit message the call site resolved
     * @param paths         the change set paths, repository-relative
     * @param unitContent   for kind {@code unit}: the text to write at the unit's path, or {@code null} to delete it
     * @since 0.1
     */
    @Builder
    record PrepareRequest(ShortLandingKind kind, String landing, Path primaryCheckout, String baseBranch,
    @Nullable String branch, String message, List<String> paths, @Nullable String unitContent) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public PrepareRequest {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(landing, "landing");
            Objects.requireNonNull(primaryCheckout, "primaryCheckout");
            Objects.requireNonNull(baseBranch, "baseBranch");
            Objects.requireNonNull(message, "message");
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
        }
    }

    /**
     * What the git half answered.
     *
     * @param outcome the outcome
     * @param refusal the refusal cause, {@code null} unless {@code outcome} is {@link Outcome#REFUSED}
     * @param detail  the detail of a refusal or of the branch pushed, {@code null} where none
     * @param head    the head commit pushed, {@code null} when nothing was committed
     * @param branch  the branch pushed, {@code null} when none
     * @since 0.1
     */
    @Builder
    record Result(Outcome outcome, @Nullable String refusal, @Nullable String detail, @Nullable String head,
    @Nullable String branch) {

        /**
         * @throws NullPointerException if the outcome is {@code null}
         */
        public Result {
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * The closed set of the git half's outcomes.
     *
     * @since 0.1
     */
    enum Outcome {
        /** The change is prepared in the primary checkout and left uncommitted there. */
        LEFT,
        /** The change is committed and pushed onto the base branch. */
        LANDED,
        /** The change is committed and pushed to the branch of the pull request. */
        BRANCH_PUSHED,
        /** The git half refused before writing or while pushing. */
        REFUSED
    }
}
