/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.provider.git.GitOperations;
import de.planmarshall.provider.git.GitOperations.CommitInfo;
import de.planmarshall.provider.git.GitOperations.MergeBaseInput;
import de.planmarshall.provider.git.GitOperations.RemoteInput;
import de.planmarshall.provider.git.primitive.GitBranchSyncStatePrimitive.Outcome;
import de.planmarshall.provider.git.primitive.GitBranchSyncStatePrimitive.Params;

/**
 * {@code git.branch-sync-state}: one case per closed state of the probe, the fetch before the classification and the
 * failed fetch.
 */
@EnableGeneratorController
@DisplayName("GitBranchSyncStatePrimitive")
class GitBranchSyncStatePrimitiveTest {

    private static final String REMOTE = "origin";
    private static final String BRANCH = "feature/" + Generators.letterStrings(4, 8).next().toLowerCase();
    private static final Path ROOT = Path.of("/tmp/" + Generators.letterStrings(4, 8).next());
    private static final String HEAD = sha("a");
    private static final String REMOTE_HEAD = sha("b");
    private static final String BASE = sha("c");

    private static String sha(String digit) {
        return digit.repeat(40);
    }

    private static CommitInfo commit(String id) {
        return CommitInfo.builder().id(id).parents(List.of()).build();
    }

    private static Params params(String pushedAt, boolean landed) {
        return Params.builder().root(ROOT).remote(REMOTE).branchName(BRANCH).branchPushedAtSha(pushedAt)
                .landedEvidence(landed).build();
    }

    private static WorkflowExecutionContext context() {
        WorkflowExecutionContext context = createMock(WorkflowExecutionContext.class);
        replay(context);
        return context;
    }

    private static GitOperations mocked() {
        return createMock(GitOperations.class);
    }

    private static GitResult<List<CommitInfo>> okCommits(String id) {
        return GitResult.ok(List.of(commit(id)));
    }

    @Test
    @DisplayName("synced: the remote branch holds the local head")
    void synced() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        expect(git.log(ROOT, "refs/remotes/" + REMOTE + "/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(HEAD, false));

        assertAll("synced classification",
                () -> assertEquals(Outcome.SYNCED, result.outcome(), "equal heads are synced"),
                () -> assertEquals("synced", result.updatedFacts().get("state"), "the state fact is synced"));
        verify(git);
    }

    @Test
    @DisplayName("ahead: the remote branch is an ancestor of the local head")
    void ahead() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        expect(git.log(ROOT, "refs/remotes/" + REMOTE + "/" + BRANCH, 1)).andReturn(okCommits(REMOTE_HEAD));
        expect(git.mergeBase(anyObject(MergeBaseInput.class))).andReturn(GitResult.ok(REMOTE_HEAD));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(REMOTE_HEAD, false));

        assertEquals(Outcome.AHEAD, result.outcome(), "an ancestor remote head is ahead");
        verify(git);
    }

    @Test
    @DisplayName("behind: the local head is an ancestor of the remote branch")
    void behind() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        expect(git.log(ROOT, "refs/remotes/" + REMOTE + "/" + BRANCH, 1)).andReturn(okCommits(REMOTE_HEAD));
        expect(git.mergeBase(anyObject(MergeBaseInput.class))).andReturn(GitResult.ok(HEAD));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(HEAD, false));

        assertEquals(Outcome.BEHIND, result.outcome(), "a remote head that contains HEAD is behind");
        verify(git);
    }

    @Test
    @DisplayName("diverged: neither head is an ancestor of the other")
    void diverged() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        expect(git.log(ROOT, "refs/remotes/" + REMOTE + "/" + BRANCH, 1)).andReturn(okCommits(REMOTE_HEAD));
        expect(git.mergeBase(anyObject(MergeBaseInput.class))).andReturn(GitResult.ok(BASE));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(HEAD, false));

        assertEquals(Outcome.DIVERGED, result.outcome(), "a distinct merge base is diverged");
        verify(git);
    }

    @Test
    @DisplayName("never_pushed: a branch without a recorded push is never pushed")
    void neverPushed() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(null, false));

        assertEquals(Outcome.NEVER_PUSHED, result.outcome(), "no recorded push means never_pushed");
        verify(git);
    }

    @Test
    @DisplayName("remote_absent_unverified: an absent remote branch without provider evidence")
    void remoteAbsentUnverified() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        expect(git.log(ROOT, "refs/remotes/" + REMOTE + "/" + BRANCH, 1))
                .andReturn(GitResult.of(GitOutcome.NOT_FOUND, "absent"));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(HEAD, false));

        assertEquals(Outcome.REMOTE_ABSENT_UNVERIFIED, result.outcome(), "an absent remote branch is unverified");
        verify(git);
    }

    @Test
    @DisplayName("remote_absent_landed: an absent remote branch with provider landing evidence")
    void remoteAbsentLanded() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        expect(git.log(ROOT, "refs/remotes/" + REMOTE + "/" + BRANCH, 1))
                .andReturn(GitResult.of(GitOutcome.NOT_FOUND, "absent"));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(HEAD, true));

        assertEquals(Outcome.REMOTE_ABSENT_LANDED, result.outcome(), "landing evidence classifies as landed");
        verify(git);
    }

    @Test
    @DisplayName("a failed remote lookup ends the probe failed instead of asserting absence")
    void failedRemoteLookup() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class))).andReturn(GitResult.ok(List.of()));
        expect(git.log(ROOT, "refs/heads/" + BRANCH, 1)).andReturn(okCommits(HEAD));
        expect(git.log(ROOT, "refs/remotes/" + REMOTE + "/" + BRANCH, 1))
                .andReturn(GitResult.of(GitOutcome.FAILED, "unreadable ref"));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(HEAD, true));

        assertAll("failed remote lookup",
                () -> assertEquals(Outcome.FAILED, result.outcome(), "a read failure fails the probe"),
                () -> assertEquals("resolve_failed", result.reason().wireName(), "the reason is resolve_failed"));
        verify(git);
    }

    @Test
    @DisplayName("a failed fetch ends the probe failed")
    void failedFetch() {
        var git = mocked();
        expect(git.fetch(anyObject(RemoteInput.class)))
                .andReturn(GitResult.of(GitOutcome.UNREACHABLE, "remote unreachable"));
        replay(git);

        var result = new GitBranchSyncStatePrimitive(git).execute(context(), params(HEAD, false));

        assertAll("failed fetch",
                () -> assertEquals(Outcome.FAILED, result.outcome(), "a failed fetch fails the probe"),
                () -> assertEquals("fetch_failed", result.reason().wireName(), "the reason is fetch_failed"));
        verify(git);
    }
}
