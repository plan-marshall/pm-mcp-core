/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.Objects;

/**
 * The input of {@code ci.pr-create}: one pull request to open (a merge request on GitLab), or - through the edit act of
 * the same operation - the body a recorded pull request is re-rendered with.
 * <p>
 * The body re-render of {@code finalize.open-pr} is the edit of the same operation, not a second operation: creating a
 * pull request and re-rendering the body of a recorded one are the same write of the same object, decided at the act
 * (module ADR {@code provider-ci/002}).
 *
 * @param repository the repository the pull request is opened in
 * @param headBranch the branch the pull request is opened from, never blank
 * @param baseBranch the branch the pull request targets, never blank
 * @param title      the title, never blank
 * @param body       the body, empty when the pull request carries none
 * @param draft      whether the pull request is a draft
 * @since 0.1
 */
public record PullRequestCreation(RepositoryRef repository, String headBranch, String baseBranch, String title,
String body, boolean draft) {

    /**
     * @param repository the repository
     * @param headBranch the head branch
     * @param baseBranch the base branch
     * @param title      the title
     * @param body       the body
     * @param draft      whether it is a draft
     */
    public PullRequestCreation {
        Objects.requireNonNull(repository, "repository");
        requireText(headBranch, "headBranch");
        requireText(baseBranch, "baseBranch");
        requireText(title, "title");
        Objects.requireNonNull(body, "body");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is never blank");
        }
    }

    /**
     * The answer of {@code ci.pr-create}: the new pull request's reference and its web URL.
     *
     * @param reference the pull request's reference
     * @param url       the pull request's web URL
     */
    public record Created(PullRequestRef reference, String url) {

        /**
         * @param reference the reference
         * @param url       the URL
         */
        public Created {
            Objects.requireNonNull(reference, "reference");
            requireText(url, "url");
        }
    }
}
