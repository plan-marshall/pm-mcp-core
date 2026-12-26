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

import java.util.List;
import java.util.Objects;
import lombok.Builder;

/**
 * The pull-request view a provider read hands to a start as data (State Catalogue § Source Units; Phase Workflows §
 * Plan Source Contracts, {@code pr}). The author is compared with the operator's forge login to decide whether the
 * changed files may be trusted; the head writability decides {@code head_not_writable}.
 *
 * @param url        the pull request's URL
 * @param state      the state of the pull request
 * @param title      the title text
 * @param body       the body text, empty when the pull request has none
 * @param author     the forge login of the pull request's author
 * @param baseBranch the branch the pull request merges into
 * @param headBranch the branch the pull request merges from
 * @param headSha    the head commit
 * @param headWritable whether the credential can push to the head branch
 * @param changedPaths the changed paths; a renamed file counts with its new and its old path, as the realized footprint
 *                     of a plan counts it, because a file that is renamed away is changed too
 * @param changedPathsComplete whether the list names every changed path; {@code false} where the forge or the read cut
 *                     it or a renamed file comes without its old path, so that a rule over the paths never takes a cut list for the whole one
 * @since 0.1
 */
@Builder
public record PullRequestView(String url, State state, String title, String body, String author, String baseBranch,
String headBranch, String headSha, boolean headWritable, List<String> changedPaths,
boolean changedPathsComplete) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public PullRequestView {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(headBranch, "headBranch");
        Objects.requireNonNull(headSha, "headSha");
        changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
    }

    /**
     * The state a forge reports for a pull request.
     *
     * @since 0.1
     */
    public enum State {
        /** The pull request is open. */
        OPEN,
        /** The pull request was closed without being merged. */
        CLOSED,
        /** The pull request was merged. */
        MERGED
    }
}
