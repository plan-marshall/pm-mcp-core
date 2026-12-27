/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.EpicLandingPort.OpenPullRequest;
import de.planmarshall.core.spi.EpicLandingPort.OpenRequest;
import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitChange;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitExpectation;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.store.LifecycleGate;

/**
 * The decisions and sequence of a short landing's prepare and commit (PM-WF-16; State Catalogue § Short Landings): a
 * pure value over the git port the {@code pm-provider-git} primitive serves and the {@code EpicLandingPort}. For a
 * kind ({@code removal}, {@code unit}, {@code setup}) and the project's landing in force: {@code landing.files}
 * prepares in the primary checkout and leaves the change uncommitted there ({@code left}, no commit, no pull
 * request); {@code landing.main} asks the port to prepare the worktree, commit and push onto the base branch
 * ({@code landed}); {@code landing.pull-request} asks it to prepare, write, stage, commit and push a branch and then
 * opens one pull request through {@link EpicLandingPort} (reusing an open pull request observed on that branch).
 * <p>
 * The prepare of the port is the one writer of the change: a {@code unit} landing hands its change in as a
 * {@link UnitChange}, write this text or remove the file, and this class and its caller write no file. A
 * {@code removal} hands in the digest of the stored content of each document; the port keeps a document whose file no
 * longer holds it, or that the base branch does not have while the primary checkout still does, and every outcome
 * the port reaches after it has looked at the documents names the kept paths; a refusal before that, as
 * {@code base_unreachable}, names none. The repeat of a landing that already took effect is no conflict: it answers {@link Left} under
 * {@code landing.files} and {@code nothing_to_land} where the base branch already holds the change.
 * <p>
 * The prepare asks the project's lifecycle right before the port writes anything: a project that is released, or whose
 * release runs, starts no short landing. The caller registers the landing as running before it calls
 * {@link #land}, and the release closes the lifecycle before it looks for running landings, so a landing is either
 * refused here or seen and awaited by the release.
 * <p>
 * A refusal names its cause: {@code nothing_to_land}, {@code path_outside_set}, {@code lifecycle_closed},
 * {@code base_unreachable}, {@code worktree_failed}, {@code commit_failed}, {@code refused_push} or
 * {@code pull_request_head_mismatch}. A refused push is the one refusal that becomes the hold {@code landing_failed}
 * ({@link ShortLandingWait#holdOf(ShortLandingKind, Refused)}).
 *
 * @since 0.1
 */
@UtilityClass
public class ShortLanding {

    /** An open pull request on the branch reports another head than the pushed one. */
    public static final String PULL_REQUEST_HEAD_MISMATCH = "pull_request_head_mismatch";

    /** The change set is empty, or the base branch already holds the change: there is nothing to land. */
    public static final String NOTHING_TO_LAND = ShortLandingGitPort.NOTHING_TO_LAND;

    /** A change set path lies outside the kind's set. */
    public static final String PATH_OUTSIDE_SET = ShortLandingGitPort.PATH_OUTSIDE_SET;

    /** The project is released, or its release runs: it starts no short landing. */
    public static final String LIFECYCLE_CLOSED = LifecycleGate.Decision.LIFECYCLE_CLOSED.code();

    /** The base branch of the landing cannot be reached. */
    public static final String BASE_UNREACHABLE = ShortLandingGitPort.BASE_UNREACHABLE;

    /** The short-lived worktree could not be added or cleared. */
    public static final String WORKTREE_FAILED = ShortLandingGitPort.WORKTREE_FAILED;

    /** The unit's file is another version than the one the decision was taken for. */
    public static final String UNIT_CHANGED = ShortLandingGitPort.UNIT_CHANGED;

    /** The commit of the change failed. */
    public static final String COMMIT_FAILED = ShortLandingGitPort.COMMIT_FAILED;

    /** The push was refused after the commit. */
    public static final String REFUSED_PUSH = ShortLandingGitPort.REFUSED_PUSH;

    private static final String LANDING_FILES = "landing.files";

    private static final String LANDING_PULL_REQUEST = "landing.pull-request";

    private static final String LANDING_MAIN = "landing.main";

    /**
     * The inputs of one short landing's prepare and commit.
     *
     * @param kind            the kind
     * @param landing         the project's landing in force
     * @param primaryCheckout the root of the project's primary checkout
     * @param baseBranch      the project's base branch
     * @param branch          the branch to push for {@code landing.pull-request}; ignored otherwise
     * @param message         the resolved commit message
     * @param removal         the removal request for kind {@code removal}, {@code null} otherwise
     * @param unitPath        the unit's path for kind {@code unit}, {@code null} otherwise
     * @param unitChange      for kind {@code unit}: the text to write or the removal of the file, {@code null}
     *                        otherwise
     * @param setupPaths      the changed {@code WORKSPACE} paths for kind {@code setup}
     * @param title           the pull request title; {@code null} for the branch's name
     * @param body            the pull request body
     * @param unitExpectation for kind {@code unit}: what the unit's file is expected to be where the change takes
     *                        effect; {@code null} checks nothing
     * @since 0.1
     */
    @Builder
    public record Request(ShortLandingKind kind, String landing, Path primaryCheckout, String baseBranch,
    @Nullable String branch, String message, @Nullable RemovalRequest removal, @Nullable String unitPath,
    @Nullable UnitChange unitChange, List<String> setupPaths, @Nullable String title, @Nullable String body,
    @Nullable UnitExpectation unitExpectation) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a {@code unit} request names a path and no change
         */
        public Request {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(landing, "landing");
            Objects.requireNonNull(primaryCheckout, "primaryCheckout");
            Objects.requireNonNull(baseBranch, "baseBranch");
            Objects.requireNonNull(message, "message");
            setupPaths = setupPaths == null ? List.of() : List.copyOf(setupPaths);
            if (kind == ShortLandingKind.UNIT && unitPath != null && !unitPath.isBlank() && unitChange == null) {
                throw new IllegalArgumentException("A unit landing names its change: a text to write or a removal");
            }
        }
    }

    /** The closed outcome of a short landing's prepare and commit. */
    public sealed interface Outcome permits Left, Landed, PullRequestOpened, Refused {
    }

    /**
     * The change is prepared in the primary checkout and left uncommitted there.
     *
     * @param kept the documents of a removal that were kept because their file changed after the intake; empty
     *             where none
     * @since 0.1
     */
    public record Left(List<String> kept) implements Outcome {

        /** @throws NullPointerException if the list is {@code null} */
        public Left {
            kept = List.copyOf(Objects.requireNonNull(kept, "kept"));
        }
    }

    /**
     * The change is committed and pushed onto the base branch.
     *
     * @param head     the landed head
     * @param kept     the documents of a removal that were kept because their file changed after the intake, or
     *                 because the base branch does not have them while the primary checkout does; empty where none
     * @param leftover why the short-lived worktree is still there after the push, or which directory an addition
     *                 that stopped left behind, as the git half reports it; {@code null} when nothing stays
     * @since 0.1
     */
    public record Landed(String head, List<String> kept, @Nullable String leftover) implements Outcome {

        /** @throws NullPointerException if the head or the kept list is {@code null} */
        public Landed {
            Objects.requireNonNull(head, "head");
            kept = List.copyOf(Objects.requireNonNull(kept, "kept"));
        }
    }

    /**
     * The change is pushed to a branch and one pull request is open.
     *
     * @param pullRequest the open pull request
     * @param kept        the documents of a removal that were kept because their file changed after the intake,
     *                    or because the base branch does not have them while the primary checkout does; empty
     *                    where none
     * @param leftover    why the short-lived worktree is still there after the push, or which directory an
     *                    addition that stopped left behind, as the git half reports it; {@code null} when nothing
     *                    stays
     * @since 0.1
     */
    public record PullRequestOpened(OpenPullRequest pullRequest, List<String> kept, @Nullable String leftover)
            implements Outcome {

        /** @throws NullPointerException if the pull request or the kept list is {@code null} */
        public PullRequestOpened {
            Objects.requireNonNull(pullRequest, "pullRequest");
            kept = List.copyOf(Objects.requireNonNull(kept, "kept"));
        }
    }

    /**
     * The landing is refused with its cause.
     *
     * @param cause the refusal cause
     * @param path  the offending path or detail, or {@code null}; a prepare that walked around a directory an
     *              addition of the worktree left behind names it here too, behind {@code leftover_initializing}, and
     *              one whose index is locked behind {@code leftover_index_locked}
     * @param head  the commit whose push was refused, or the other head of a mismatched pull request; {@code null}
     *              where the refusal has none
     * @param kept  the documents of a removal that were kept because their file changed after the intake, or
     *              because the base branch does not have them while the primary checkout does; empty where none
     * @param pushed   the commit this landing pushed to its branch before the refusal, which another push may have
     *                 moved on from since; {@code null} where the refusal comes before a push
     * @param leftover why the short-lived worktree is still there after the push, as the git half reports it;
     *                 {@code null} where it was removed or the refusal comes before a push
     * @since 0.1
     */
    @Builder
    public record Refused(String cause, @Nullable String path, @Nullable String head, List<String> kept,
    @Nullable String pushed, @Nullable String leftover) implements Outcome {

        /** @throws NullPointerException if the cause is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
            kept = kept == null ? List.of() : List.copyOf(kept);
        }

        /**
         * @param cause the refusal cause
         * @param path  the offending path or detail, or {@code null}
         */
        public Refused(String cause, @Nullable String path) {
            this(cause, path, null, List.of(), null, null);
        }
    }

    /**
     * Runs the prepare and commit decisions of one short landing.
     *
     * @param request       the request
     * @param git           the short-landing git port
     * @param epicLanding   the epic landing port the pull request is opened through
     * @param lifecycle     what {@link LifecycleGate#decideLanding} answers for the project now; asked once, right
     *                      before the port prepares. The gate looks at a running release first and reads the
     *                      enrolment behind it, so the caller hands the gate the read of the enrolment and never
     *                      a copy it read before
     * @return the outcome
     * @throws IllegalArgumentException if the landing variant is not one of the three
     */
    public static Outcome land(Request request, ShortLandingGitPort git, EpicLandingPort epicLanding,
            Supplier<LifecycleGate.Decision> lifecycle) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(epicLanding, "epicLanding");
        Objects.requireNonNull(lifecycle, "lifecycle");
        if (!isKnownLanding(request.landing())) {
            throw new IllegalArgumentException("Unknown landing variant: " + request.landing());
        }
        var paths = paths(request);
        if (paths.isEmpty()) {
            return new Refused(NOTHING_TO_LAND, null);
        }
        for (var path : paths) {
            if (!request.kind().admits(path)) {
                return new Refused(PATH_OUTSIDE_SET, path);
            }
        }
        if (lifecycle.get() == LifecycleGate.Decision.LIFECYCLE_CLOSED) {
            return new Refused(LIFECYCLE_CLOSED, null);
        }
        var removal = request.removal();
        var result = git.prepare(PrepareRequest.builder()
                .kind(request.kind())
                .landing(request.landing())
                .primaryCheckout(request.primaryCheckout())
                .baseBranch(request.baseBranch())
                .branch(request.branch())
                .message(request.message())
                .paths(paths)
                .unitChange(request.kind() == ShortLandingKind.UNIT ? request.unitChange() : null)
                .removalDigests(request.kind() == ShortLandingKind.REMOVAL && removal != null ? removal.digests()
                        : Map.of())
                .unitExpectation(request.kind() == ShortLandingKind.UNIT ? request.unitExpectation() : null)
                .build());
        return switch (result.outcome()) {
            case REFUSED -> Refused.builder().cause(Objects.requireNonNull(result.refusal(), "refusal"))
                    .path(result.detail()).head(result.head()).kept(result.kept()).build();
            case LEFT -> new Left(result.kept());
            case LANDED -> new Landed(Objects.requireNonNull(result.head(), "head"), result.kept(), result.detail());
            case BRANCH_PUSHED -> ensurePullRequest(request, result, epicLanding);
        };
    }

    /**
     * Opens the pull request of a pushed branch, or reuses the one the provider already shows as open for the same
     * pushed head, so a crash between the push and the open is resumed with one pull request and a retry opens no
     * second one; an open pull request reporting another head is refused.
     */
    private static Outcome ensurePullRequest(Request request, ShortLandingGitPort.Result result,
            EpicLandingPort epicLanding) {
        var branch = result.branch() != null ? result.branch() : request.branch();
        Objects.requireNonNull(branch, "branch");
        var head = Objects.requireNonNull(result.head(), "head");
        var existing = epicLanding.openPullRequest(branch);
        if (existing.isPresent()) {
            var open = existing.get();
            return open.head().equals(head)
                    ? new PullRequestOpened(open, result.kept(), result.detail())
                    : Refused.builder().cause(PULL_REQUEST_HEAD_MISMATCH).path(open.head()).head(open.head())
                    .kept(result.kept()).pushed(head).leftover(result.detail()).build();
        }
        return new PullRequestOpened(epicLanding.openPullRequest(OpenRequest.builder()
                .branch(branch)
                .baseBranch(request.baseBranch())
                .head(head)
                .title(request.title() != null ? request.title() : branch)
                .body(request.body() != null ? request.body() : "")
                .build()), result.kept(), result.detail());
    }

    private static boolean isKnownLanding(String landing) {
        return LANDING_FILES.equals(landing) || LANDING_PULL_REQUEST.equals(landing)
                || LANDING_MAIN.equals(landing);
    }

    private static List<String> paths(Request request) {
        return switch (request.kind()) {
            case REMOVAL -> request.removal() == null ? List.of() : request.removal().paths();
            case UNIT -> request.unitPath() == null || request.unitPath().isBlank() ? List.of()
                    : List.of(request.unitPath());
            case SETUP -> request.setupPaths();
        };
    }
}
