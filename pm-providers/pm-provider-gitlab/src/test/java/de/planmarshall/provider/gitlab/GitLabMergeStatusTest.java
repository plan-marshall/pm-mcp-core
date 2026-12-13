/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.gitlab;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import de.planmarshall.provider.ci.MergeRefusal;
import org.jspecify.annotations.Nullable;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The closed catalogue of GitLab's {@code detailed_merge_status} that the adapter's {@code behind} and its refusal
 * follow-up read share. The walk covers every status the adapter names, so a status added to the adapter without an
 * answer — or an answer added without the status — fails here.
 * <p>
 * Contract literals, kept by design: the status names are GitLab's wire format and the refusal members the contract's.
 */
@DisplayName("GitLab's detailed merge status catalogue")
class GitLabMergeStatusTest {

    /** One expected answer: the three-valued {@code behind} and the refusal, {@code unknown} where none. */
    private static final Map<String, Expected> EXPECTED = expected();

    private static Map<String, Expected> expected() {
        return Map.ofEntries(
                Map.entry("need_rebase", new Expected(Boolean.TRUE, MergeRefusal.BEHIND)),
                Map.entry("mergeable", new Expected(Boolean.FALSE, MergeRefusal.UNKNOWN)),
                Map.entry("approvals_syncing", new Expected(null, MergeRefusal.UNKNOWN)),
                // blocked_status is the name an older GitLab answers for a blocked merge request
                Map.entry("blocked_status", new Expected(null, MergeRefusal.BLOCKED)),
                Map.entry("checking", new Expected(null, MergeRefusal.UNKNOWN)),
                Map.entry("ci_must_pass", new Expected(null, MergeRefusal.CHECKS_FAILED)),
                Map.entry("ci_still_running", new Expected(null, MergeRefusal.CHECKS_PENDING)),
                Map.entry("commits_status", new Expected(null, MergeRefusal.UNKNOWN)),
                Map.entry("conflict", new Expected(null, MergeRefusal.CONFLICT)),
                Map.entry("discussions_not_resolved", new Expected(null, MergeRefusal.BLOCKED)),
                Map.entry("draft_status", new Expected(null, MergeRefusal.DRAFT)),
                // external_status_checks is the name an older GitLab answers for a foreign status check
                Map.entry("external_status_checks", new Expected(null, MergeRefusal.CHECKS_PENDING)),
                Map.entry("jira_association_missing", new Expected(null, MergeRefusal.BLOCKED)),
                Map.entry("locked_lfs_files", new Expected(null, MergeRefusal.UNKNOWN)),
                Map.entry("locked_paths", new Expected(null, MergeRefusal.BLOCKED)),
                Map.entry("merge_request_blocked", new Expected(null, MergeRefusal.UNKNOWN)),
                Map.entry("merge_time", new Expected(null, MergeRefusal.BLOCKED)),
                Map.entry("not_approved", new Expected(null, MergeRefusal.REVIEW_REQUIRED)),
                Map.entry("not_open", new Expected(null, MergeRefusal.UNKNOWN)),
                Map.entry("preparing", new Expected(null, MergeRefusal.UNKNOWN)),
                Map.entry("requested_changes", new Expected(null, MergeRefusal.REVIEW_REQUIRED)),
                Map.entry("security_policy_pipeline_check", new Expected(null, MergeRefusal.UNKNOWN)),
                Map.entry("security_policy_violations", new Expected(null, MergeRefusal.BLOCKED)),
                Map.entry("status_checks_must_pass", new Expected(null, MergeRefusal.CHECKS_PENDING)),
                Map.entry("title_regex", new Expected(null, MergeRefusal.BLOCKED)),
                Map.entry("unchecked", new Expected(null, MergeRefusal.UNKNOWN)));
    }

    /** @return the adapter's catalogue, as the parameter source of the walk */
    static Stream<GitLabCiProvider.StatusAnswer> statusAnswers() {
        return GitLabCiProvider.statusAnswers().stream();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("walks the answer of every detailed_merge_status the adapter names")
    @MethodSource("statusAnswers")
    void walksEveryDocumentedStatus(GitLabCiProvider.StatusAnswer answer) {
        Expected expected = EXPECTED.get(answer.status());
        assertNotNull(expected, "every named status carries an expected answer");

        assertAll("the status " + answer.status(),
                () -> assertEquals(expected.behind(), answer.behind(),
                        "the status's behind answer is the documented one"),
                () -> assertEquals(expected.refusal(), answer.refusal(),
                        "the status's refusal answer is the documented one"));
    }

    @Test
    @DisplayName("covers exactly the documented statuses, each one once")
    void coversExactlyTheDocumentedStatuses() {
        List<GitLabCiProvider.StatusAnswer> catalogue = GitLabCiProvider.statusAnswers();
        var statuses = catalogue.stream().map(GitLabCiProvider.StatusAnswer::status)
                .collect(Collectors.toSet());

        assertAll("the catalogue's coverage",
                () -> assertEquals(EXPECTED.keySet(), statuses,
                        "a documented status without an answer fails"),
                () -> assertEquals(catalogue.size(), statuses.size(),
                        "a status named twice would make the first answer win"));
    }

    /**
     * One expected answer of the catalogue.
     *
     * @param behind  the three-valued {@code behind} the status proves, {@code null} where it proves none
     * @param refusal the refusal the status states, {@link MergeRefusal#UNKNOWN} where it states none
     */
    private record Expected(@Nullable Boolean behind, MergeRefusal refusal) {
    }
}
