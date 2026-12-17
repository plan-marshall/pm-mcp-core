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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The permission set per operation class. Every literal is a contract: the permission names ({@code pull_requests},
 * {@code issues}, {@code contents}, {@code metadata}, {@code administration}) and the access levels ({@code read},
 * {@code write}) are GitHub's wire vocabulary of an installation-token request, so no datum here is generated.
 */
@DisplayName("GitHubOperation: permission set per operation class")
class GitHubOperationTest {

    @Test
    @DisplayName("requests pull_requests:write for a pull-request comment, not issues:write")
    void pullRequestCommentNeedsPullRequestsWrite() {
        var permissions = GitHubOperation.PULL_REQUEST_COMMENT.permissions();

        assertAll("the pull-request comment permissions",
                () -> assertEquals(Map.of("pull_requests", "write"), permissions,
                        "a pull-request comment needs pull_requests:write"),
                () -> assertFalse(permissions.containsKey("issues"),
                        "a pull-request comment asks for no issues access"));
    }

    @ParameterizedTest
    @EnumSource(GitHubOperation.class)
    @DisplayName("maps every operation class to its narrowest permission set")
    void mapsOperations(GitHubOperation operation) {
        assertEquals(expectedPermissions(operation), operation.permissions(),
                "the operation's permission set is the narrowest one");
    }

    /**
     * @param operation an operation class
     * @return the permission set the specification names for it; the switch has no default, so a new constant needs an
     *         expectation here
     */
    private static Map<String, String> expectedPermissions(GitHubOperation operation) {
        return switch (operation) {
            case REVIEW_THREADS_READ -> Map.of("pull_requests", "read");
            case REVIEW_THREAD_RESOLVE -> Map.of("pull_requests", "write");
            case PULL_REQUEST_COMMENT -> Map.of("pull_requests", "write");
            case ISSUE_COMMENT -> Map.of("issues", "write");
            case ISSUE_READ -> Map.of("issues", "read");
            case MERGE_QUEUE_ENQUEUE -> Map.of("contents", "write", "pull_requests", "write");
            case MERGE_QUEUE_READ -> Map.of("contents", "read", "pull_requests", "read");
            case MERGE -> Map.of("contents", "write");
            case PULL_REQUEST_READ -> Map.of("pull_requests", "read", "contents", "read", "metadata", "read",
                    "checks", "read", "statuses", "read");
            case CHECKS_READ -> Map.of("checks", "read", "statuses", "read");
            case PULL_REQUEST_WRITE -> Map.of("pull_requests", "write");
            case PULL_REQUEST_CLOSE -> Map.of("pull_requests", "write");
            case RUNS_CANCEL -> Map.of("actions", "write");
            case GRANTED_READ -> Map.of("metadata", "read", "contents", "read");
            case LABELS_READ -> Map.of("issues", "read", "metadata", "read");
            case CODE_SCANNING_READ -> Map.of("security_events", "read");
            case CODE_SCANNING_DISMISS -> Map.of("security_events", "write");
        };
    }

    @Test
    @DisplayName("asks for security_events read only on the code scanning read class")
    void codeScanningReadCarriesNoWrite() {
        var permissions = GitHubOperation.CODE_SCANNING_READ.permissions();

        assertAll("the code scanning read permission set",
                () -> assertEquals(Map.of("security_events", "read"), permissions,
                        "the read carries security_events read alone"),
                () -> assertFalse(permissions.containsValue("write"),
                        "the code scanning read carries no write permission"));
    }

    @ParameterizedTest
    @EnumSource(GitHubOperation.class)
    @DisplayName("never asks for an administrative permission and exposes an immutable set")
    void staysNarrow(GitHubOperation operation) {
        var permissions = operation.permissions();

        assertAll("the narrow permission set of " + operation,
                () -> assertFalse(permissions.isEmpty(), "every operation asks for some permission"),
                () -> assertFalse(permissions.containsKey("administration"),
                        "no operation asks for administration"),
                () -> assertThrows(UnsupportedOperationException.class,
                        () -> permissions.put("administration", "write"),
                        "the permission set cannot be modified"));
    }
}
