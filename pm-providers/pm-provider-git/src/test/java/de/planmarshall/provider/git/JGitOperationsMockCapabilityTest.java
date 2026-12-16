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
 * <p>
 * These three operations remain stubs because no real {@code RefusingFS} stimulus reaches them:
 * {@code worktreeList} inspects {@code .git/worktrees/} metadata only, {@code fetchCommit} fetches a plain URL into a
 * bare cache with default {@code uploadpack} and no named remote or hook, and {@code releaseBranchReservation} deletes
 * a reservation lock file without running hooks, filters, or processes.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): mocked capability refusals")
class JGitOperationsMockCapabilityTest extends JGitOperationsFixtures {

    @Test
    @DisplayName("prefixes a capability refusal returned by worktreeList with the capability class")
    void worktreeListCapabilityRefused() {
        // stub: worktreeList inspects .git/worktrees/ metadata only and cannot trigger RefusingFS directly
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        // literal contract: RefusingFS emits "process_execution" at the resolved library version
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
        // stub: fetchCommit uses a plain URL into a bare cache with default uploadpack and cannot trigger RefusingFS
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        // generated bare repository directory name with standard .git suffix
        var cache = temp.resolve(names.next() + ".git");
        var commit = commitId();
        var url = "file://" + temp.resolve(names.next() + ".git");
        // literal contract: RefusingFS emits "repository_hook" at the resolved library version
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
        // stub: releaseBranchReservation deletes a lock file only and cannot trigger RefusingFS directly
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        var targetBranch = names.next();
        // literal contract: RefusingFS emits "process_execution" at the resolved library version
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
