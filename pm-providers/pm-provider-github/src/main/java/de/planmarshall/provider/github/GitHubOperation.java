/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import java.util.Map;

/**
 * The operation classes of the native GitHub variant, each with the narrowest repository permission set an
 * installation token is minted with for it ({@link InstallationTokens#token(long, String, GitHubOperation)}).
 * <p>
 * A comment on a pull request travels through the issue-comment endpoint
 * ({@code POST /repos/{owner}/{repo}/issues/{number}/comments}) and still needs {@code pull_requests: write}:
 * GitHub answers a token narrowed to {@code issues: write} alone with {@code 403} there.
 *
 * @since 0.1
 */
public enum GitHubOperation {

    /** Listing the review threads of a pull request. */
    REVIEW_THREADS_READ(Map.of(Permission.PULL_REQUESTS, Permission.READ)),
    /** Resolving a review thread. */
    REVIEW_THREAD_RESOLVE(Map.of(Permission.PULL_REQUESTS, Permission.WRITE)),
    /** Posting a comment on a pull request. */
    PULL_REQUEST_COMMENT(Map.of(Permission.PULL_REQUESTS, Permission.WRITE)),
    /** Posting a comment on an issue that is no pull request. */
    ISSUE_COMMENT(Map.of(Permission.ISSUES, Permission.WRITE)),
    /** Reading one issue. */
    ISSUE_READ(Map.of(Permission.ISSUES, Permission.READ)),
    /** Adding a pull request to the merge queue. */
    MERGE_QUEUE_ENQUEUE(Map.of(Permission.CONTENTS, Permission.WRITE, Permission.PULL_REQUESTS, Permission.WRITE)),
    /** Reading the entries of a branch's merge queue ({@code ci.queue-membership}). */
    MERGE_QUEUE_READ(Map.of(Permission.CONTENTS, Permission.READ, Permission.PULL_REQUESTS, Permission.READ)),
    /** Merging a pull request ({@code ci.merge}). */
    MERGE(Map.of(Permission.CONTENTS, Permission.WRITE)),
    /**
     * Reading one pull request ({@code ci.pr-view}) and the observation: the specification's pull-request read set,
     * with {@code checks: read} and {@code statuses: read} for the observation's head check rollup (the App permission
     * list already names both).
     */
    PULL_REQUEST_READ(Map.of(Permission.PULL_REQUESTS, Permission.READ, Permission.CONTENTS, Permission.READ,
            Permission.METADATA, Permission.READ, Permission.CHECKS, Permission.READ, Permission.STATUSES,
            Permission.READ)),
    /**
     * Reading the checks of a commit ({@code ci.checks}): the permission set the specification names for the check
     * visibility rule ({@code checks: read} and {@code statuses: read}).
     */
    CHECKS_READ(Map.of(Permission.CHECKS, Permission.READ, Permission.STATUSES, Permission.READ)),
    /** Creating a pull request or editing its body ({@code ci.pr-create}). */
    PULL_REQUEST_WRITE(Map.of(Permission.PULL_REQUESTS, Permission.WRITE)),
    /**
     * Closing a pull request ({@code ci.pr-close}): the close itself is a pull-request write, and the reason comment
     * travels through the issue-comment endpoint, which needs {@code pull_requests: write} for a pull request.
     */
    PULL_REQUEST_CLOSE(Map.of(Permission.PULL_REQUESTS, Permission.WRITE)),
    /**
     * Cancelling the workflow runs of a head ({@code ci.cancel-run}): {@code actions: write}, the one member the
     * specification's App permission list lacks (it names {@code actions: read} only), reported to the operator.
     */
    RUNS_CANCEL(Map.of(Permission.ACTIONS, Permission.WRITE)),
    /**
     * The four granted reads beyond the project's own repository ({@code ci.org-repos}, {@code ci.code-search},
     * {@code ci.repo-file} and {@code ci.labels}): the read-only set the specification names for them,
     * {@code metadata: read} and {@code contents: read}. An organisation grant mints this token without a
     * {@code repositories} member, so it covers the organisation's installation read-only; a single-repository grant
     * narrows it to that one repository.
     */
    GRANTED_READ(Map.of(Permission.METADATA, Permission.READ, Permission.CONTENTS, Permission.READ)),
    /**
     * The label list of one repository ({@code ci.labels}): GitHub answers the labels of a private repository only for
     * a token that carries the Issues permission, so this read mints its token with {@code issues: read} beside
     * {@code metadata: read}, while the other three granted reads keep {@link #GRANTED_READ}. The App's own permission
     * list already carries {@code issues: write}, so the read asks for no permission the App does not hold.
     */
    LABELS_READ(Map.of(Permission.ISSUES, Permission.READ, Permission.METADATA, Permission.READ)),
    /**
     * Reading GitHub code scanning alerts, alert instances and analyses ({@code github-code-scanning}): the read-only
     * permission set, minted as an installation token. The credential never carries the write permission.
     */
    CODE_SCANNING_READ(Map.of(Permission.SECURITY_EVENTS, Permission.READ)),
    /**
     * Dismissing a GitHub code scanning alert ({@code github-code-scanning}): the write permission, used only by the
     * adapter's dismissal with the operator's user access token and never by a read.
     */
    CODE_SCANNING_DISMISS(Map.of(Permission.SECURITY_EVENTS, Permission.WRITE));

    private final Map<String, String> permissions;

    GitHubOperation(Map<String, String> permissions) {
        this.permissions = permissions;
    }

    /**
     * @return the permission set of the installation token, permission name to access level
     */
    public Map<String, String> permissions() {
        return permissions;
    }

    /** Names and access levels of GitHub App repository permissions. */
    private static final class Permission {

        static final String PULL_REQUESTS = "pull_requests";
        static final String ISSUES = "issues";
        static final String CONTENTS = "contents";
        static final String METADATA = "metadata";
        static final String CHECKS = "checks";
        static final String STATUSES = "statuses";
        static final String ACTIONS = "actions";
        static final String SECURITY_EVENTS = "security_events";
        static final String READ = "read";
        static final String WRITE = "write";

        private Permission() {
        }
    }
}
