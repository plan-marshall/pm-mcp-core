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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Cause;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;

/**
 * The footprint resolver ({@link FootprintResolver}): a fresh capture from the live worktree, the persisted capture
 * of the references record when the worktree is gone, and {@code unresolved} with cause {@code pending} when neither
 * exists; a failed live capture is never measured.
 */
@SuppressWarnings("java:S5778")
@DisplayName("Footprint resolver")
class FootprintResolverTest {

    private static final String HEAD = "a".repeat(40);
    private static final String BASE_REF = "b".repeat(40);
    private static final Instant AT = Instant.parse("2026-12-21T10:15:30Z");

    private static WorktreeGitRead livePort() {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase("main")).andReturn(Result.of(BASE_REF));
        expect(git.commitsBehind("main")).andReturn(Result.of(0));
        expect(git.diffNameStatus(BASE_REF)).andReturn(Result.of(List.of(new DiffEntry('A', "live.java", null))));
        expect(git.statusPorcelain()).andReturn(Result.of(""));
        expect(git.diffNumstat(BASE_REF)).andReturn(Result.of("1\t0\tlive.java\n"));
        replay(git);
        return git;
    }

    private static ReferencesRecord persisted(RealizedState state, List<String> realizedFiles) {
        return ReferencesRecord.builder()
                .declaredFiles(List.of())
                .derivedFiles(Derived.empty())
                .unplannedChanges(List.of())
                .realizedFiles(realizedFiles)
                .realizedRenames(List.of())
                .realizedState(state)
                .capturedChanges(null)
                .build();
    }

    @Test
    @DisplayName("answers with a fresh capture from the live worktree")
    void answersFromLiveWorktree() {
        var resolution = FootprintResolver.resolve(livePort(), null, "main", HEAD, AT);

        assertAll("The live resolution",
                () -> assertEquals(FootprintResolver.Source.LIVE_WORKTREE, resolution.source(),
                        "The live worktree has the first tier"),
                () -> assertTrue(resolution.measured(), "The live capture is measured"),
                () -> assertEquals(List.of("live.java"), resolution.realizedFiles(),
                        "The fresh capture names the realized file"));
    }

    @Test
    @DisplayName("answers from the persisted capture when the worktree is gone")
    void answersFromPersistedCapture() {
        var state = RealizedState.builder()
                .state(State.MEASURED).baseRef(BASE_REF).baseCommitsBehind(1).capturedAt(AT)
                .head(HEAD).filesTotal(1).insertionsTotal(1).deletionsTotal(0).build();
        var persisted = persisted(state, List.of("persisted.java"));

        var resolution = FootprintResolver.resolve(null, persisted, "main", HEAD, AT);

        assertAll("The persisted resolution",
                () -> assertEquals(FootprintResolver.Source.PERSISTED_CAPTURE, resolution.source(),
                        "The persisted capture is the second tier"),
                () -> assertTrue(resolution.measured(), "The persisted state is measured"),
                () -> assertEquals(List.of("persisted.java"), resolution.realizedFiles(),
                        "The persisted files are answered"));
    }

    @Test
    @DisplayName("answers unresolved with cause pending when neither exists")
    void answersUnresolvedWithoutWorktreeOrCapture() {
        var resolution = FootprintResolver.resolve(null, null, "main", HEAD, AT);
        var notCaptured = FootprintResolver.resolve(null,
                persisted(RealizedState.notCaptured(), List.of()), "main", HEAD, AT);

        assertAll("The unresolved resolution",
                () -> assertEquals(FootprintResolver.Source.UNRESOLVED, resolution.source(),
                        "No tier answered the resolution"),
                () -> assertFalse(resolution.measured(), "An unresolved footprint is never measured"),
                () -> assertEquals(State.UNRESOLVED, resolution.realizedState().state(),
                        "The state is unresolved"),
                () -> assertEquals(Cause.PENDING, resolution.realizedState().cause(),
                        "The cause is pending"),
                () -> assertEquals(State.UNRESOLVED, notCaptured.realizedState().state(),
                        "A not_captured record resolves unresolved"));
    }

    @Test
    @DisplayName("a failed live capture is never measured")
    void failedLiveCaptureIsNeverMeasured() {
        WorktreeGitRead failing = createMock(WorktreeGitRead.class);
        expect(failing.mergeBase("main")).andReturn(Result.failed("git missing"));
        replay(failing);

        var resolution = FootprintResolver.resolve(failing, null, "main", HEAD, AT);

        assertAll("The failed live resolution",
                () -> assertFalse(resolution.measured(), "A failed read is never measured"),
                () -> assertTrue(resolution.reason().contains("live capture failed"),
                        "The reason names the failed live capture"));
    }

    @Test
    @DisplayName("a live worktree without a head never falls back to a persisted capture")
    void liveWorktreeWithoutHeadDoesNotFallBack() {
        var state = RealizedState.builder()
                .state(State.MEASURED).baseRef(BASE_REF).baseCommitsBehind(1).capturedAt(AT)
                .head(HEAD).filesTotal(1).insertionsTotal(1).deletionsTotal(0).build();
        var persisted = persisted(state, List.of("persisted.java"));
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        replay(git);

        var resolution = FootprintResolver.resolve(git, persisted, "main", null, AT);

        assertAll("The live worktree without a head",
                () -> assertEquals(FootprintResolver.Source.UNRESOLVED, resolution.source(),
                        "A live worktree never uses the persisted capture"),
                () -> assertEquals(State.UNRESOLVED, resolution.realizedState().state(),
                        "The state stays unresolved"),
                () -> assertEquals(Cause.PENDING, resolution.realizedState().cause(),
                        "The unresolved cause is pending"),
                () -> assertTrue(resolution.reason().contains("without a head"),
                        "The reason names the missing head"));
    }
}
