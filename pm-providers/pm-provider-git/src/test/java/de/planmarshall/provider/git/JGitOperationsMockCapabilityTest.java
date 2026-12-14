/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.worktrees.WorktreeOperations;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.FetchCommitInput;

/**
 * Facade delegation tests for capability refusals returned by injected {@link RepositoryOperations} and
 * {@link WorktreeOperations} collaborators.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): mocked capability refusals")
class JGitOperationsMockCapabilityTest extends JGitOperationsFixtures {

    @Test
    @DisplayName("prefixes a capability refusal returned by worktreeList with the capability class")
    void worktreeListCapabilityRefused() {
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        // literal contract: RefusingFS emits the documented "process_execution" token
        EasyMock.expect(worktrees.worktreeList(repo))
                .andReturn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "process_execution"));
        EasyMock.replay(repositories, worktrees);
        var facade = new JGitOperations(repositories, worktrees);

        var result = facade.worktreeList(repo);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a capability refusal on worktreeList is refused by policy"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "the worktreeList detail carries the capability prefix"));
        EasyMock.verify(repositories, worktrees);
    }

    @Test
    @DisplayName("prefixes a capability refusal returned by fetchCommit with the capability class")
    void fetchCommitCapabilityRefused() {
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        var cache = temp.resolve("cache.git");
        var commit = commitId();
        var url = "file://" + temp.resolve("remote.git");
        // literal contract: RefusingFS emits the documented "repository_hook" token
        EasyMock.expect(repositories.fetchCommit(RepositoryOperations.GitFetchCommitInput.builder()
                        .cache(cache).url(url).commit(commit).policy(RemotePolicy.localOnly()).build()))
                .andReturn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "repository_hook"));
        EasyMock.replay(repositories, worktrees);
        var facade = new JGitOperations(repositories, worktrees);

        var result = facade.fetchCommit(new FetchCommitInput(cache, url, commit, RemotePolicy.localOnly()));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a capability refusal on fetchCommit is refused by policy"),
                () -> assertEquals("capability refused: repository_hook", result.detail(),
                        "the fetchCommit detail carries the capability prefix"));
        EasyMock.verify(repositories, worktrees);
    }

    @Test
    @DisplayName("prefixes a capability refusal returned by releaseBranchReservation with the capability class")
    void releaseBranchReservationCapabilityRefused() {
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        var targetBranch = names.next();
        // literal contract: RefusingFS emits the documented "process_execution" token
        EasyMock.expect(worktrees.releaseBranchReservation(repo, targetBranch))
                .andReturn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "process_execution"));
        EasyMock.replay(repositories, worktrees);
        var facade = new JGitOperations(repositories, worktrees);

        var result = facade.releaseBranchReservation(repo, targetBranch);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a capability refusal on release is refused"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "releaseBranchReservation carries capability prefix"));
        EasyMock.verify(repositories, worktrees);
    }
}
