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
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.EpicLandingPort.OpenPullRequest;
import de.planmarshall.core.spi.EpicLandingPort.OpenRequest;
import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingKind;

/**
 * The decisions and sequence of a short landing's prepare and commit (State Catalogue § Short Landings): a pure value
 * over the git port the {@code pm-provider-git} primitive serves and the {@code EpicLandingPort} of
 * {@code PLAN-CL-84}. For a kind ({@code removal}, {@code unit}, {@code setup}) and the project's landing in force:
 * {@code landing.files} prepares in the primary checkout and leaves the change uncommitted there ({@code left}, no
 * commit, no pull request); {@code landing.main} asks the port to prepare the worktree, commit and push onto the base
 * branch ({@code landed}); {@code landing.pull-request} asks it to prepare, write, stage, commit and push a branch and
 * then opens one pull request through {@link EpicLandingPort} (reusing an open pull request observed on that branch).
 * A refusal names its cause: {@code nothing_to_land}, {@code path_outside_set} or {@code base_unreachable}.
 *
 * @since 0.1
 */
@UtilityClass
public class ShortLanding {

    /** An open pull request on the branch reports another head than the pushed one. */
    public static final String PULL_REQUEST_HEAD_MISMATCH = "pull_request_head_mismatch";

    /** The change set is empty: there is nothing to land. */
    public static final String NOTHING_TO_LAND = ShortLandingGitPort.NOTHING_TO_LAND;

    /** A change set path lies outside the kind's set. */
    public static final String PATH_OUTSIDE_SET = ShortLandingGitPort.PATH_OUTSIDE_SET;

    /** The base branch of the landing cannot be reached. */
    public static final String BASE_UNREACHABLE = ShortLandingGitPort.BASE_UNREACHABLE;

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
     * @param unitContent     the unit's text for kind {@code unit}, or {@code null} to delete it
     * @param setupPaths      the changed {@code WORKSPACE} paths for kind {@code setup}
     * @param title           the pull request title
     * @param body            the pull request body
     * @since 0.1
     */
    @Builder
    public record Request(ShortLandingKind kind, String landing, Path primaryCheckout, String baseBranch,
    @Nullable String branch, String message, @Nullable RemovalRequest removal, @Nullable String unitPath,
    @Nullable String unitContent, List<String> setupPaths, @Nullable String title, @Nullable String body) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Request {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(landing, "landing");
            Objects.requireNonNull(primaryCheckout, "primaryCheckout");
            Objects.requireNonNull(baseBranch, "baseBranch");
            Objects.requireNonNull(message, "message");
            setupPaths = setupPaths == null ? List.of() : List.copyOf(setupPaths);
        }
    }

    /** The closed outcome of a short landing's prepare and commit. */
    public sealed interface Outcome permits Left, Landed, PullRequestOpened, Refused {
    }

    /** The change is prepared in the primary checkout and left uncommitted there. */
    public record Left() implements Outcome {
    }

    /** The change is committed and pushed onto the base branch. */
    public record Landed(String head) implements Outcome {

        /** @throws NullPointerException if the head is {@code null} */
        public Landed {
            Objects.requireNonNull(head, "head");
        }
    }

    /** The change is pushed to a branch and one pull request is open. */
    public record PullRequestOpened(OpenPullRequest pullRequest) implements Outcome {

        /** @throws NullPointerException if the pull request is {@code null} */
        public PullRequestOpened {
            Objects.requireNonNull(pullRequest, "pullRequest");
        }
    }

    /**
     * The landing is refused with its cause.
     *
     * @param cause the refusal cause
     * @param path  the offending path or detail, or {@code null}
     * @since 0.1
     */
    public record Refused(String cause, @Nullable String path) implements Outcome {

        /** @throws NullPointerException if the cause is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * Runs the prepare and commit decisions of one short landing.
     *
     * @param request       the request
     * @param git           the short-landing git port
     * @param epicLanding   the epic landing port the pull request is opened through
     * @return the outcome
     * @throws IllegalArgumentException if the landing variant is not one of the three
     */
    public static Outcome land(Request request, ShortLandingGitPort git, EpicLandingPort epicLanding) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(epicLanding, "epicLanding");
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
        var result = git.prepare(PrepareRequest.builder()
                .kind(request.kind())
                .landing(request.landing())
                .primaryCheckout(request.primaryCheckout())
                .baseBranch(request.baseBranch())
                .branch(request.branch())
                .message(request.message())
                .paths(paths)
                .unitContent(request.unitContent())
                .build());
        return switch (result.outcome()) {
            case REFUSED -> new Refused(Objects.requireNonNull(result.refusal(), "refusal"), result.detail());
            case LEFT -> new Left();
            case LANDED -> new Landed(Objects.requireNonNull(result.head(), "head"));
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
                    ? new PullRequestOpened(open)
                    : new Refused(PULL_REQUEST_HEAD_MISMATCH, open.head());
        }
        return new PullRequestOpened(epicLanding.openPullRequest(OpenRequest.builder()
                .branch(branch)
                .baseBranch(request.baseBranch())
                .head(head)
                .title(request.title() != null ? request.title() : branch)
                .body(request.body() != null ? request.body() : "")
                .build()));
    }

    private static boolean isKnownLanding(String landing) {
        return "landing.files".equals(landing) || "landing.pull-request".equals(landing)
                || "landing.main".equals(landing);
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
