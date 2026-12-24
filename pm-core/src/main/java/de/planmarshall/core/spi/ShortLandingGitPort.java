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
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The git half of a short landing (PM-WF-16; State Catalogue § Short Landings): prepares the kind's change in the
 * primary checkout under {@code landing.files} and in a short-lived worktree of the fetched base branch under
 * {@code landing.pull-request} and {@code landing.main}, stages exactly the change set's paths, commits with the
 * message the call site resolves, pushes it, and removes the worktree on every exit. The prepare is the one writer of
 * the change: the caller hands it in as a value and writes no file itself. The {@code pm-provider-git} primitive
 * serves this port; the assembly wires it.
 * <p>
 * The port reads no git status: the caller hands the change set in as paths, exactly as {@code CommitSite.dirtyPaths}
 * hands it to {@code GitStageAndCommitPrimitive}. The refusal causes are {@link #NOTHING_TO_LAND},
 * {@link #PATH_OUTSIDE_SET}, {@link #BASE_UNREACHABLE}, {@link #WORKTREE_FAILED}, {@link #COMMIT_FAILED} and
 * {@link #REFUSED_PUSH}.
 *
 * @since 0.1
 */
public interface ShortLandingGitPort {

    /**
     * The change set is empty, or the base branch already holds the change: there is nothing to land. That includes a
     * unit that already is what the request wants there, the repeat of a landing that took effect, and a removal of
     * which no document is on the base branch.
     */
    String NOTHING_TO_LAND = "nothing_to_land";

    /** A change set path lies outside the kind's set. */
    String PATH_OUTSIDE_SET = "path_outside_set";

    /** The base branch of the landing cannot be reached: the fetch failed or the remote has no such branch. */
    String BASE_UNREACHABLE = "base_unreachable";

    /**
     * The short-lived worktree could not be added, or one a crash left holds somebody's content or somebody's lock and
     * is not cleared.
     */
    String WORKTREE_FAILED = "worktree_failed";

    /** The commit of the change failed. */
    String COMMIT_FAILED = "commit_failed";

    /**
     * The unit's file is neither what the request expects it to be nor what the request wants where the change takes
     * effect: another version was written or landed after the decision, and nothing is written over it. A unit that
     * already is what the request wants is no such conflict; it answers {@link Outcome#LEFT} in the primary checkout
     * and {@link #NOTHING_TO_LAND} on the base branch.
     */
    String UNIT_CHANGED = "unit_changed";

    /** The push was refused after the commit: the cause {@code refused_push} of the hold {@code landing_failed}. */
    String REFUSED_PUSH = LandingFailureCause.REFUSED_PUSH.wireName();

    /**
     * Prepares the change under the project's landing in force.
     *
     * @param request the request
     * @return the outcome
     */
    Result prepare(PrepareRequest request);

    /**
     * What a {@code unit} landing does to the unit's file: the closed choice between writing a text and removing the
     * file. Absence never stands for a removal, so a caller that names no change loses no file.
     *
     * @since 0.1
     */
    sealed interface UnitChange permits UnitChange.Write, UnitChange.Remove {

        /**
         * Writes the unit's text at its path, replacing a file that is there.
         *
         * @param text the unit's text, written as UTF-8
         * @since 0.1
         */
        record Write(String text) implements UnitChange {

            /** @throws NullPointerException if the text is {@code null} */
            public Write {
                Objects.requireNonNull(text, "text");
            }
        }

        /**
         * Removes the unit's file; a file that is not there is left absent.
         *
         * @since 0.1
         */
        record Remove() implements UnitChange {
        }
    }

    /**
     * What the unit's file is expected to be where the change takes effect — the primary checkout under
     * {@code landing.files}, the fetched head of the base branch otherwise — so that a decision taken for one version
     * of the unit never writes over or removes another.
     *
     * @param sha256 the SHA-256, lower-case hex, of the bytes the file is expected to hold; {@code null} when the
     *               file is expected to be absent
     * @since 0.1
     */
    record UnitExpectation(@Nullable String sha256) {

        /** @return the expectation that the unit's file is absent */
        public static UnitExpectation absent() {
            return new UnitExpectation(null);
        }

        /**
         * @param sha256 the SHA-256 of the expected bytes
         * @return the expectation that the unit's file holds these bytes
         * @throws NullPointerException if the digest is {@code null}
         */
        public static UnitExpectation holding(String sha256) {
            return new UnitExpectation(Objects.requireNonNull(sha256, "sha256"));
        }
    }

    /**
     * The request of one short landing's git half.
     *
     * @param kind            the kind
     * @param landing         the project's landing in force ({@code landing.files}, {@code landing.pull-request} or
     *                        {@code landing.main})
     * @param primaryCheckout the root of the project's primary checkout
     * @param baseBranch      the project's base branch
     * @param branch          the branch to push to for {@code landing.pull-request}; not read otherwise
     * @param message         the commit message the call site resolved
     * @param paths           the change set paths, repository-relative
     * @param unitChange      for kind {@code unit}: what happens to the unit's file; {@code null} for the other kinds
     * @param removalDigests  for kind {@code removal}: the SHA-256 of the stored content of each path; empty for the
     *                        other kinds, and a builder without it reads none
     * @param unitExpectation for kind {@code unit}: what the unit's file is expected to be where the change takes
     *                        effect, checked before anything is written; {@code null} checks nothing
     * @since 0.1
     */
    @Builder
    record PrepareRequest(ShortLandingKind kind, String landing, Path primaryCheckout, String baseBranch,
    @Nullable String branch, String message, List<String> paths, @Nullable UnitChange unitChange,
    Map<String, String> removalDigests, @Nullable UnitExpectation unitExpectation) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a {@code unit} request with a path names no change, or a {@code removal} request
         *                                  lacks the digest of one of its paths
         */
        public PrepareRequest {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(landing, "landing");
            Objects.requireNonNull(primaryCheckout, "primaryCheckout");
            Objects.requireNonNull(baseBranch, "baseBranch");
            Objects.requireNonNull(message, "message");
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
            removalDigests = removalDigests == null ? Map.of() : Map.copyOf(removalDigests);
            if (kind == ShortLandingKind.UNIT && !paths.isEmpty() && unitChange == null) {
                throw new IllegalArgumentException("A unit landing names its change: a text to write or a removal");
            }
            if (kind == ShortLandingKind.REMOVAL && !removalDigests.keySet().containsAll(paths)) {
                throw new IllegalArgumentException("A removal names the digest of the stored content of each path");
            }
        }
    }

    /**
     * What the git half answered.
     *
     * @param outcome the outcome
     * @param refusal the refusal cause, {@code null} unless {@code outcome} is {@link Outcome#REFUSED}
     * @param detail  the detail of a refusal, of a worktree that could not be removed after the push, or of a
     *                directory an addition of the worktree left behind and the prepare walked around; {@code null}
     *                where none
     * @param head    the head commit pushed, or the commit whose push was refused; {@code null} when nothing was
     *                committed
     * @param branch  the branch pushed, {@code null} when none
     * @param kept    for kind {@code removal}: the paths that were not removed because their file no longer holds the
     *                stored content, or because the base branch does not have the document while the primary checkout
     *                still holds it, in the request's order; empty where none, and a builder without it reads none
     * @since 0.1
     */
    @Builder
    record Result(Outcome outcome, @Nullable String refusal, @Nullable String detail, @Nullable String head,
    @Nullable String branch, List<String> kept) {

        /**
         * @throws NullPointerException if the outcome is {@code null}
         */
        public Result {
            Objects.requireNonNull(outcome, "outcome");
            kept = kept == null ? List.of() : List.copyOf(kept);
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
        /** The git half refused before writing, while committing or while pushing. */
        REFUSED
    }
}
