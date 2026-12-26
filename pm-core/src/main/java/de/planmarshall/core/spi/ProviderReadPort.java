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
import java.util.Map;
import java.util.Optional;

/**
 * The provider read port of a start's external sources (State Catalogue § Issues by Number or URL; Phase Workflows §
 * Plan Source Contracts, {@code issue} and {@code pr}). The engine never relies on a provider module: the issue view,
 * the pull-request view and the identity of the credential travel as data of this contract, and the assembly wires
 * the adapter over the shipped CI provider ({@code ci.issue-view}, {@code ci.pr-view}, {@code ci.whoami}).
 *
 * @since 0.1
 */
public interface ProviderReadPort {

    /**
     * Reads one issue by its URL.
     *
     * @param url the issue URL
     * @return the issue view, or the closed cause of a failed read
     */
    ProviderReadResult<IssueView> readIssue(String url);

    /**
     * Reads one pull request by its URL.
     *
     * @param url the pull request URL
     * @return the pull request view, or the closed cause of a failed read
     */
    ProviderReadResult<PullRequestView> readPullRequest(String url);

    /**
     * Reads the diff of single paths of a pull request, for the operator who decides on a change that needs a look.
     *
     * @param url     the pull request URL
     * @param headSha the head commit the diffs belong to
     * @param paths   the changed paths whose diff is wanted
     * @return the unified diff of each path against the base, by path and uncut; a path the forge answers no diff for
     *         (a binary file, a file it finds too large) is left out. A renamed file answers for its new and for its old
     *         path alike with the diff that names both, also where its content is unchanged
     */
    ProviderReadResult<Map<String, String>> readPullRequestDiffs(String url, String headSha, List<String> paths);

    /**
     * @param forge the forge whose credential identity is asked
     * @return the identity of the credential; empty where the forge has no credential
     */
    Optional<CredentialIdentity> credentialIdentity(String forge);
}
