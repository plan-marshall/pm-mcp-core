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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Cause;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The footprint resolver ({@link FootprintResolver}): a fresh capture from the live worktree, the persisted capture
 * of the references record when the worktree is gone, and {@code unresolved} with cause {@code pending} when neither
 * exists; a failed live capture is never measured.
 * <p>
 * Paths, commit ids, the base branch, the counts and the capture instant are generated. The literals that stay are
 * the contract: the name-status letter, the numstat line and the fragments of the reason a resolution states.
 */
@SuppressWarnings("java:S5778")
@EnableGeneratorController
@DisplayName("Footprint resolver")
class FootprintResolverTest {

    private final String head = WorkflowGenerators.commitShas().next();
    private final String baseRef = WorkflowGenerators.commitShas().next();
    private final String baseBranch = WorkflowGenerators.identifiers(4, 12).next();
    private final Instant at = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());

    private WorktreeGitRead livePort(String livePath) {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase(baseBranch)).andReturn(Result.of(baseRef));
        expect(git.commitsBehind(baseBranch)).andReturn(Result.of(Generators.integers(0, 50).next()));
        expect(git.diffNameStatus(baseRef)).andReturn(Result.of(List.of(new DiffEntry('A', livePath, null))));
        expect(git.statusPorcelain()).andReturn(Result.of(""));
        // The numstat wire format: <insertions>\t<deletions>\t<path>\n.
        expect(git.diffNumstat(baseRef)).andReturn(Result.of(Generators.integers(0, 500).next() + "\t"
                + Generators.integers(0, 500).next() + "\t" + livePath + "\n"));
        replay(git);
        return git;
    }

    private RealizedState measuredState() {
        return RealizedState.builder()
                .state(State.MEASURED).baseRef(baseRef).baseCommitsBehind(Generators.integers(0, 50).next())
                .capturedAt(at).head(head).filesTotal(Generators.integers(1, 50).next())
                .insertionsTotal(Generators.integers(0, 500).next())
                .deletionsTotal(Generators.integers(0, 500).next()).build();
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
        var livePath = WorkflowGenerators.repoPaths().next();

        var resolution = FootprintResolver.resolve(livePort(livePath), null, baseBranch, head, at);

        assertAll("The live resolution",
                () -> assertEquals(FootprintResolver.Source.LIVE_WORKTREE, resolution.source(),
                        "The live worktree has the first tier"),
                () -> assertTrue(resolution.measured(), "The live capture is measured"),
                () -> assertEquals(List.of(livePath), resolution.realizedFiles(),
                        "The fresh capture names the realized file"));
    }

    @Test
    @DisplayName("answers from the persisted capture when the worktree is gone")
    void answersFromPersistedCapture() {
        var persistedPath = WorkflowGenerators.repoPaths().next();
        var persisted = persisted(measuredState(), List.of(persistedPath));

        var resolution = FootprintResolver.resolve(null, persisted, baseBranch, head, at);

        assertAll("The persisted resolution",
                () -> assertEquals(FootprintResolver.Source.PERSISTED_CAPTURE, resolution.source(),
                        "The persisted capture is the second tier"),
                () -> assertTrue(resolution.measured(), "The persisted state is measured"),
                () -> assertEquals(List.of(persistedPath), resolution.realizedFiles(),
                        "The persisted files are answered"));
    }

    @Test
    @DisplayName("answers unresolved with cause pending when neither exists")
    void answersUnresolvedWithoutWorktreeOrCapture() {
        var resolution = FootprintResolver.resolve(null, null, baseBranch, head, at);
        var notCaptured = FootprintResolver.resolve(null,
                persisted(RealizedState.notCaptured(), List.of()), baseBranch, head, at);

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
        expect(failing.mergeBase(baseBranch)).andReturn(Result.failed(Generators.nonBlankStrings().next()));
        replay(failing);

        var resolution = FootprintResolver.resolve(failing, null, baseBranch, head, at);

        assertAll("The failed live resolution",
                () -> assertFalse(resolution.measured(), "A failed read is never measured"),
                () -> assertTrue(resolution.reason().contains("live capture failed"),
                        "The reason names the failed live capture"));
    }

    @Test
    @DisplayName("a live worktree without a head never falls back to a persisted capture")
    void liveWorktreeWithoutHeadDoesNotFallBack() {
        var persistedPath = WorkflowGenerators.repoPaths().next();
        var persisted = persisted(measuredState(), List.of(persistedPath));
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        replay(git);

        var resolution = FootprintResolver.resolve(git, persisted, baseBranch, null, at);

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
