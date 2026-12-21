/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.core.store.ReferencesRecord.Cause;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.State;

/**
 * The realized-footprint capture ({@link FootprintCapture}) over an EasyMock double of
 * {@link WorktreeGitRead}: a rename contributing both paths and its pair, the union of the diff and the status,
 * the unresolved/pending capture without a worktree, and a failed git read that is never measured.
 */
@DisplayName("Footprint capture")
class FootprintCaptureTest {

    private static final String HEAD = "a".repeat(40);
    private static final String BASE_REF = "b".repeat(40);
    private static final Instant AT = Instant.parse("2026-12-21T10:15:30Z");

    private static WorktreeGitRead port(String diffStatus, List<DiffEntry> diff, String porcelain, String numstat,
            Result<String> mergeBase) {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase("main")).andReturn(mergeBase);
        if (!mergeBase.failed()) {
            expect(git.commitsBehind("main")).andReturn(Result.of(2));
            expect(git.diffNameStatus(BASE_REF)).andReturn(Result.of(diff));
            expect(git.statusPorcelain()).andReturn(Result.of(porcelain));
            expect(git.diffNumstat(BASE_REF)).andReturn(Result.of(numstat));
        }
        replay(git);
        return git;
    }

    @Test
    @DisplayName("a rename contributes both paths and the rename pair")
    void renameContributesBothPathsAndPair() {
        var git = port("", List.of(new DiffEntry('R', "new.java", "old.java")), "", "1\t0\tnew.java\n",
                Result.of(BASE_REF));

        var outcome = FootprintCapture.capture(git, "main", HEAD, AT);

        var capture = assertInstanceOf(FootprintCapture.Captured.class, outcome, "The capture should measure")
                .capture();
        var state = capture.realizedState();
        assertAll("The rename capture",
                () -> assertEquals(List.of("new.java", "old.java"), capture.realizedFiles(),
                        "The rename contributes both paths"),
                () -> assertEquals(List.of(new RealizedRename("old.java", "new.java")),
                        capture.realizedRenames(), "The rename pair is recorded"),
                () -> assertEquals(State.MEASURED, state.state(), "The capture is measured"),
                () -> assertEquals(HEAD, state.head(), "The measured head is recorded"),
                () -> assertEquals(BASE_REF, state.baseRef(), "The base reference is recorded"),
                () -> assertEquals(2, state.baseCommitsBehind(), "The commits behind are recorded"),
                () -> assertEquals(AT, state.capturedAt(), "The capture instant is recorded"),
                () -> assertEquals(1, state.filesTotal(), "The size is parsed from the numstat"),
                () -> assertEquals(1, state.insertionsTotal(), "The insertions are parsed"));
    }

    @Test
    @DisplayName("realized_files is the union of the diff and the status")
    void unionOfDiffAndStatus() {
        var status = " M b.java\0?? c.java\0R  new.java\0old.java\0";
        var git = port("", List.of(new DiffEntry('A', "a.java", null), new DiffEntry('M', "b.java", null)),
                status, "1\t0\ta.java\n", Result.of(BASE_REF));

        var capture = assertInstanceOf(FootprintCapture.Captured.class,
                FootprintCapture.capture(git, "main", HEAD, AT), "The capture should measure").capture();

        assertAll("The union",
                () -> assertEquals(List.of("a.java", "b.java", "c.java", "new.java", "old.java"),
                        capture.realizedFiles(), "The union keeps every path once"),
                () -> assertEquals(List.of(new RealizedRename("old.java", "new.java")),
                        capture.realizedRenames(), "The status rename contributes its pair"));
    }

    @Test
    @DisplayName("a worktree not yet materialised is unresolved with cause pending")
    void unresolvedPendingWithoutWorktree() {
        var capture = FootprintCapture.unresolvedPending();

        assertAll("The pending capture",
                () -> assertEquals(State.UNRESOLVED, capture.realizedState().state(),
                        "The state is unresolved"),
                () -> assertEquals(Cause.PENDING, capture.realizedState().cause(),
                        "The cause is pending"),
                () -> assertTrue(capture.realizedFiles().isEmpty(), "No realized file is claimed"));
    }

    @Test
    @DisplayName("a failed git read is never measured")
    void failedGitReadIsNeverMeasured() {
        var git = port("", List.of(), "", "", Result.failed("git executable missing"));

        var outcome = FootprintCapture.capture(git, "main", HEAD, AT);

        assertAll("The failed capture",
                () -> assertInstanceOf(FootprintCapture.Failed.class, outcome,
                        "A failed read returns a failure, never a capture"),
                () -> assertFalse(outcome instanceof FootprintCapture.Captured,
                        "A failed read is not a measured state"),
                () -> assertTrue(((FootprintCapture.Failed) outcome).reason().contains("merge_base_failed"),
                        "The failure names the failed read"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"diff", "status", "numstat"})
    @DisplayName("a failed diff, status or numstat read is never measured")
    void failedLaterReadIsNeverMeasured(String failing) {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase("main")).andReturn(Result.of(BASE_REF));
        expect(git.commitsBehind("main")).andReturn(Result.of(0));
        expect(git.diffNameStatus(BASE_REF)).andReturn("diff".equals(failing)
                ? Result.failed("diff failed") : Result.of(List.of()));
        expect(git.statusPorcelain()).andReturn("status".equals(failing)
                ? Result.failed("status failed") : Result.of(""));
        expect(git.diffNumstat(BASE_REF)).andReturn("numstat".equals(failing)
                ? Result.failed("numstat failed") : Result.of(""));
        replay(git);

        var outcome = FootprintCapture.capture(git, "main", HEAD, AT);

        var failed = assertInstanceOf(FootprintCapture.Failed.class, outcome, "The failed read is a value");
        assertTrue(failed.reason().contains(failing), "The failure names the failed read");
    }

    @Test
    @DisplayName("a malformed merge base and a negative commits-behind count are failed captures")
    void malformedBaseValuesAreFailed() {
        WorktreeGitRead badBase = createMock(WorktreeGitRead.class);
        expect(badBase.mergeBase("main")).andReturn(Result.of("not-a-sha"));
        replay(badBase);
        WorktreeGitRead badBehind = createMock(WorktreeGitRead.class);
        expect(badBehind.mergeBase("main")).andReturn(Result.of(BASE_REF));
        expect(badBehind.commitsBehind("main")).andReturn(Result.of(-1));
        replay(badBehind);

        var baseOutcome = FootprintCapture.capture(badBase, "main", HEAD, AT);
        var behindOutcome = FootprintCapture.capture(badBehind, "main", HEAD, AT);

        assertAll("The malformed base values",
                () -> assertInstanceOf(FootprintCapture.Failed.class, baseOutcome,
                        "A malformed merge base is a failure"),
                () -> assertTrue(((FootprintCapture.Failed) baseOutcome).reason().contains("base_ref_invalid"),
                        "The failure names the malformed merge base"),
                () -> assertInstanceOf(FootprintCapture.Failed.class, behindOutcome,
                        "A negative commits-behind count is a failure"),
                () -> assertTrue(((FootprintCapture.Failed) behindOutcome).reason()
                                .contains("base_commits_behind_invalid"),
                        "The failure names the negative commits-behind count"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad", "ZZ file\0", " M file", "?? \0"})
    @DisplayName("a malformed porcelain status read is a failed capture")
    void malformedPorcelainIsFailed(String porcelain) {
        var git = port("", List.of(), porcelain, "", Result.of(BASE_REF));

        var outcome = FootprintCapture.capture(git, "main", HEAD, AT);

        var failed = assertInstanceOf(FootprintCapture.Failed.class, outcome, "Malformed status is a failure");
        assertTrue(failed.reason().contains("status_porcelain_unparseable"), "The failure names the malformed status");
    }

    @Test
    @DisplayName("a malformed name-status entry is refused at construction")
    void malformedDiffEntryRefused() {
        assertAll("The name-status entry",
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('Z', "a.java", null),
                        "An unknown status is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('R', "new.java", null),
                        "A rename without a source path is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('M', "a.java", "old.java"),
                        "A non-rename with a source path is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('A', "", null),
                        "An empty path is refused"));
    }

    @Test
    @DisplayName("a malformed numstat read and an invalid head are failed captures")
    void malformedNumstatAndHeadAreFailed() {
        var numstat = FootprintCapture.capture(port("", List.of(), "", "not a numstat line", Result.of(BASE_REF)),
                "main", HEAD, AT);
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        replay(git);
        var head = FootprintCapture.capture(git, "main", "not-a-sha", AT);

        var baseNumstat = "2147483647\t0\tx\n2147483647\t0\tx\n";
        var overflow = FootprintCapture.capture(
                port("", List.of(), "", baseNumstat, Result.of(BASE_REF)), "main", HEAD, AT);
        assertAll("The malformed inputs",
                () -> assertInstanceOf(FootprintCapture.Failed.class, numstat,
                        "Malformed numstat is a failure"),
                () -> assertTrue(((FootprintCapture.Failed) numstat).reason().contains("numstat_unparseable"),
                        "The failure names malformed numstat"),
                () -> assertInstanceOf(FootprintCapture.Failed.class, overflow,
                        "An overflowing numstat total is a failure"),
                () -> assertInstanceOf(FootprintCapture.Failed.class, head,
                        "An invalid head is a failure"),
                () -> assertTrue(((FootprintCapture.Failed) head).reason().contains("head_invalid"),
                        "The failure names the invalid head"));
    }
}
