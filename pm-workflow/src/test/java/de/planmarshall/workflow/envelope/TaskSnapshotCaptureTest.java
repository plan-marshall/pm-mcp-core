/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.spi.WorktreeGitRead.PathDigest;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.core.store.TaskSnapshot.Entry;
import de.planmarshall.core.store.TaskSnapshot.State;

/**
 * The capture of a task snapshot from the worktree-read port (PM-IMPL-7): the changed paths with their content
 * digests, two tasks in turn attributed disjointly, and the snapshot that could not be taken, which is recorded
 * unavailable with its reason and never as an empty one.
 */
@EnableGeneratorController
@DisplayName("Task snapshot capture")
class TaskSnapshotCaptureTest {

    // The grammar of a full commit name and of a SHA-256 in hex.
    private static final String BASE_REF = "c".repeat(40);
    private static final String DIGEST_A = "a".repeat(64);
    private static final String DIGEST_B = "b".repeat(64);

    private Instant at;
    private String baseBranch;
    private String pathA;
    private String pathB;
    private String gone;

    @BeforeEach
    void drawData() {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        baseBranch = Generators.letterStrings(3, 10).next();
        var name = Generators.letterStrings(3, 10).next();
        pathA = "a/" + name + ".java";
        pathB = "b/" + name + ".java";
        gone = "z/" + name + ".txt";
    }

    private WorktreeGitRead port(List<DiffEntry> diff, String status, Result<List<PathDigest>> digests,
            List<String> askedPaths) {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase(baseBranch)).andReturn(Result.of(BASE_REF));
        expect(git.diffNameStatus(BASE_REF)).andReturn(Result.of(diff));
        expect(git.statusPorcelain()).andReturn(Result.of(status));
        if (!askedPaths.isEmpty()) {
            expect(git.contentDigests(askedPaths)).andReturn(digests);
        }
        replay(git);
        return git;
    }

    @Test
    @DisplayName("two tasks in turn: the second snapshot lists both paths, its diff only the second task's")
    void twoTasksInTurnAreAttributedDisjointly() {
        var afterFirst = port(List.of(), " M " + pathA + "\0",
                Result.of(List.of(new PathDigest(pathA, DIGEST_A))), List.of(pathA));
        var afterSecond = port(List.of(), " M " + pathA + "\0?? " + pathB + "\0",
                Result.of(List.of(new PathDigest(pathB, DIGEST_B), new PathDigest(pathA, DIGEST_A))),
                List.of(pathA, pathB));

        var endOfFirst = TaskSnapshotCapture.take(afterFirst, baseBranch, at);
        var endOfSecond = TaskSnapshotCapture.take(afterSecond, baseBranch, at.plusSeconds(60));

        assertAll("The two snapshots",
                () -> assertEquals(List.of(new Entry(pathA, DIGEST_A)), endOfFirst.entries(),
                        "The first snapshot holds the first path"),
                () -> assertEquals(List.of(new Entry(pathA, DIGEST_A), new Entry(pathB, DIGEST_B)),
                        endOfSecond.entries(), "The second snapshot is sorted by path"),
                () -> assertEquals(Optional.of(List.of(pathA)), endOfFirst.changedPathsSince(null),
                        "The first task changed the first path"),
                () -> assertEquals(Optional.of(List.of(pathB)), endOfSecond.changedPathsSince(endOfFirst),
                        "The second task changed only its own path"));
        verify(afterFirst, afterSecond);
    }

    @Test
    @DisplayName("a committed change, a rename's two paths and a deleted path are all in the snapshot")
    void committedRenamedAndDeletedPaths() {
        var git = port(List.of(new DiffEntry('R', pathB, pathA)), " D " + gone + "\0",
                Result.of(List.of(new PathDigest(pathA, null), new PathDigest(pathB, DIGEST_B),
                        new PathDigest(gone, null))),
                List.of(pathB, pathA, gone));

        var snapshot = TaskSnapshotCapture.take(git, baseBranch, at);

        assertAll("The snapshot",
                () -> assertEquals(State.MEASURED, snapshot.state(), "The snapshot is measured"),
                () -> assertEquals(List.of(new Entry(pathA, null), new Entry(pathB, DIGEST_B),
                                new Entry(gone, null)), snapshot.entries(),
                        "Every changed path is listed with its digest"),
                () -> assertEquals(at, snapshot.takenAt(), "The snapshot carries its instant"));
        verify(git);
    }

    @Test
    @DisplayName("a clean worktree is a measured, empty snapshot, and no digest is asked for")
    void cleanWorktreeIsMeasuredAndEmpty() {
        var git = port(List.of(), "", Result.of(List.of()), List.of());

        var snapshot = TaskSnapshotCapture.take(git, baseBranch, at);

        assertAll("The clean worktree",
                () -> assertEquals(State.MEASURED, snapshot.state(), "A clean worktree is measured"),
                () -> assertTrue(snapshot.entries().isEmpty(), "The measured snapshot is empty"));
        verify(git);
    }

    @ParameterizedTest(name = "{0}")
    // The reason prefixes are the contract of an unavailable snapshot.
    @ValueSource(strings = {"merge_base_failed", "base_ref_invalid", "diff_name_status_failed",
            "status_porcelain_failed", "status_porcelain_unparseable"})
    @DisplayName("a failed read of the changed paths leaves the snapshot unavailable with its reason")
    void failedPathReadIsUnavailable(String reason) {
        var failure = Generators.letterStrings(5, 20).next();
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase(baseBranch)).andReturn(switch (reason) {
            case "merge_base_failed" -> Result.failed(failure);
            case "base_ref_invalid" -> Result.of("main");
            default -> Result.of(BASE_REF);
        });
        expect(git.diffNameStatus(BASE_REF)).andStubReturn("diff_name_status_failed".equals(reason)
                ? Result.failed(failure)
                : Result.of(List.of()));
        expect(git.statusPorcelain()).andStubReturn(switch (reason) {
            case "status_porcelain_failed" -> Result.failed(failure);
            case "status_porcelain_unparseable" -> Result.of("not porcelain");
            default -> Result.of("");
        });
        replay(git);

        var snapshot = TaskSnapshotCapture.take(git, baseBranch, at);

        assertAll("The unavailable snapshot",
                () -> assertEquals(State.UNAVAILABLE, snapshot.state(), "The snapshot is unavailable"),
                () -> assertTrue(snapshot.reason().startsWith(reason + ": "),
                        "The reason names the read that failed"),
                () -> assertTrue(snapshot.entries().isEmpty(), "An unavailable snapshot has no entry"),
                () -> assertTrue(snapshot.changedPathsSince(null).isEmpty(),
                        "Its changed paths are unknown, not empty"));
        verify(git);
    }

    @Test
    @DisplayName("a failed, incomplete, duplicate or malformed digest answer leaves the snapshot unavailable")
    void unusableDigestAnswerIsUnavailable() {
        var status = " M " + pathA + "\0?? " + pathB + "\0";
        var asked = List.of(pathA, pathB);
        var failed = port(List.of(), status, Result.failed(Generators.letterStrings(5, 20).next()), asked);
        var incomplete = port(List.of(), status, Result.of(List.of(new PathDigest(pathA, DIGEST_A))), asked);
        var duplicate = port(List.of(), status,
                Result.of(List.of(new PathDigest(pathA, DIGEST_A), new PathDigest(pathA, DIGEST_B))), asked);
        var malformed = port(List.of(), status,
                Result.of(List.of(new PathDigest(pathA, "abc"), new PathDigest(pathB, DIGEST_B))), asked);

        assertAll("The unusable digest answers",
                () -> assertEquals("content_digests_failed", prefix(TaskSnapshotCapture.take(failed, baseBranch, at)),
                        "A failed digest read is unavailable"),
                () -> assertEquals("content_digests_incomplete",
                        prefix(TaskSnapshotCapture.take(incomplete, baseBranch, at)),
                        "A missing digest is unavailable, never empty"),
                () -> assertEquals("content_digests_duplicate",
                        prefix(TaskSnapshotCapture.take(duplicate, baseBranch, at)),
                        "A path answered twice is unavailable"),
                () -> assertEquals("content_digest_invalid",
                        prefix(TaskSnapshotCapture.take(malformed, baseBranch, at)),
                        "A digest that is no SHA-256 is unavailable"));
        verify(failed, incomplete, duplicate, malformed);
    }

    private static String prefix(TaskSnapshot snapshot) {
        assertEquals(State.UNAVAILABLE, snapshot.state(), "The snapshot is unavailable");
        var reason = snapshot.reason();
        return reason.substring(0, reason.indexOf(':'));
    }
}
