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
import java.util.LinkedHashSet;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.core.store.ReferencesRecord.Cause;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The realized-footprint capture ({@link FootprintCapture}) over an EasyMock double of
 * {@link WorktreeGitRead}: a rename contributing both paths and its pair, the union of the diff and the status,
 * the unresolved/pending capture without a worktree, and a failed git read that is never measured.
 * <p>
 * Paths, commit ids, the base branch, the counts and the capture instant are generated. The literals that stay are
 * the contract: the name-status letters, the porcelain v1 {@code -z} entries, the numstat line and the reason codes of
 * a failed capture.
 */
@SuppressWarnings("java:S5778")
@EnableGeneratorController
@DisplayName("Footprint capture")
class FootprintCaptureTest {

    private final String head = WorkflowGenerators.commitShas().next();
    private final String baseRef = WorkflowGenerators.commitShas().next();
    private final String baseBranch = WorkflowGenerators.identifiers(4, 12).next();
    private final Instant at = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());

    private static List<String> paths(int count) {
        var paths = new LinkedHashSet<String>();
        while (paths.size() < count) {
            paths.add(WorkflowGenerators.repoPaths().next());
        }
        return List.copyOf(paths);
    }

    /** One numstat line, the wire format {@code <insertions>\t<deletions>\t<path>\n}. */
    private static String numstatLine(int insertions, int deletions, String path) {
        return insertions + "\t" + deletions + "\t" + path + "\n";
    }

    private WorktreeGitRead port(List<DiffEntry> diff, String porcelain, String numstat, Result<String> mergeBase,
            int commitsBehind) {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase(baseBranch)).andReturn(mergeBase);
        if (!mergeBase.failed()) {
            expect(git.commitsBehind(baseBranch)).andReturn(Result.of(commitsBehind));
            expect(git.diffNameStatus(baseRef)).andReturn(Result.of(diff));
            expect(git.statusPorcelain()).andReturn(Result.of(porcelain));
            expect(git.diffNumstat(baseRef)).andReturn(Result.of(numstat));
        }
        replay(git);
        return git;
    }

    private WorktreeGitRead port(List<DiffEntry> diff, String porcelain, String numstat) {
        return port(diff, porcelain, numstat, Result.of(baseRef), Generators.integers(0, 50).next());
    }

    @Test
    @DisplayName("a rename (name-status R) contributes both paths and the rename pair")
    void renameContributesBothPathsAndPair() {
        var generated = paths(2);
        var renamed = generated.getFirst();
        var original = generated.getLast();
        var behind = Generators.integers(0, 50).next();
        var insertions = Generators.integers(0, 500).next();
        var deletions = Generators.integers(0, 500).next();
        var git = port(List.of(new DiffEntry('R', renamed, original)), "",
                numstatLine(insertions, deletions, renamed), Result.of(baseRef), behind);

        var outcome = FootprintCapture.capture(git, baseBranch, head, at);

        var capture = assertInstanceOf(FootprintCapture.Captured.class, outcome, "The capture should measure")
                .capture();
        var state = capture.realizedState();
        assertAll("The rename capture",
                () -> assertEquals(List.of(renamed, original), capture.realizedFiles(),
                        "The rename contributes both paths"),
                () -> assertEquals(List.of(new RealizedRename(original, renamed)),
                        capture.realizedRenames(), "The rename pair is recorded"),
                () -> assertEquals(State.MEASURED, state.state(), "The capture is measured"),
                () -> assertEquals(head, state.head(), "The measured head is recorded"),
                () -> assertEquals(baseRef, state.baseRef(), "The base reference is recorded"),
                () -> assertEquals(behind, state.baseCommitsBehind(), "The commits behind are recorded"),
                () -> assertEquals(at, state.capturedAt(), "The capture instant is recorded"),
                () -> assertEquals(1, state.filesTotal(), "The one numstat line is one file"),
                () -> assertEquals(insertions, state.insertionsTotal(), "The insertions are parsed"),
                () -> assertEquals(deletions, state.deletionsTotal(), "The deletions are parsed"));
    }

    @Test
    @DisplayName("realized_files is the union of the diff and the porcelain status entries")
    void unionOfDiffAndStatus() {
        var generated = paths(5);
        var added = generated.get(0);
        var modified = generated.get(1);
        var untracked = generated.get(2);
        var renamed = generated.get(3);
        var original = generated.get(4);
        // Porcelain v1 -z: a modified entry, an untracked entry and a rename whose source follows after a NUL.
        var status = " M " + modified + "\0?? " + untracked + "\0R  " + renamed + "\0" + original + "\0";
        var git = port(List.of(new DiffEntry('A', added, null), new DiffEntry('M', modified, null)),
                status, numstatLine(Generators.integers(1, 500).next(), Generators.integers(0, 500).next(), added));

        var capture = assertInstanceOf(FootprintCapture.Captured.class,
                FootprintCapture.capture(git, baseBranch, head, at), "The capture should measure").capture();

        assertAll("The union",
                () -> assertEquals(List.of(added, modified, untracked, renamed, original),
                        capture.realizedFiles(), "The union keeps every path once"),
                () -> assertEquals(List.of(new RealizedRename(original, renamed)),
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
    @DisplayName("a failed git read is never measured and names the reason code merge_base_failed")
    void failedGitReadIsNeverMeasured() {
        var git = port(List.of(), "", "", Result.failed(Generators.nonBlankStrings().next()),
                Generators.integers(0, 50).next());

        var outcome = FootprintCapture.capture(git, baseBranch, head, at);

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
    @DisplayName("a failed diff, status or numstat read is never measured (the value is the reason code's read name)")
    void failedLaterReadIsNeverMeasured(String failing) {
        var detail = Generators.nonBlankStrings().next();
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase(baseBranch)).andReturn(Result.of(baseRef));
        expect(git.commitsBehind(baseBranch)).andReturn(Result.of(Generators.integers(0, 50).next()));
        expect(git.diffNameStatus(baseRef)).andReturn("diff".equals(failing)
                ? Result.failed(detail) : Result.of(List.of()));
        expect(git.statusPorcelain()).andReturn("status".equals(failing)
                ? Result.failed(detail) : Result.of(""));
        expect(git.diffNumstat(baseRef)).andReturn("numstat".equals(failing)
                ? Result.failed(detail) : Result.of(""));
        replay(git);

        var outcome = FootprintCapture.capture(git, baseBranch, head, at);

        var failed = assertInstanceOf(FootprintCapture.Failed.class, outcome, "The failed read is a value");
        assertTrue(failed.reason().contains(failing), "The failure names the failed read");
    }

    @Test
    @DisplayName("a malformed merge base and a negative commits-behind count are failed captures")
    void malformedBaseValuesAreFailed() {
        // A letter string is never forty hex digits: the malformed merge base.
        var notASha = WorkflowGenerators.identifiers(4, 12).next() + "-";
        WorktreeGitRead badBase = createMock(WorktreeGitRead.class);
        expect(badBase.mergeBase(baseBranch)).andReturn(Result.of(notASha));
        replay(badBase);
        WorktreeGitRead badBehind = createMock(WorktreeGitRead.class);
        expect(badBehind.mergeBase(baseBranch)).andReturn(Result.of(baseRef));
        expect(badBehind.commitsBehind(baseBranch)).andReturn(Result.of(-Generators.integers(1, 50).next()));
        replay(badBehind);

        var baseOutcome = FootprintCapture.capture(badBase, baseBranch, head, at);
        var behindOutcome = FootprintCapture.capture(badBehind, baseBranch, head, at);

        // The reason codes are the contract of a failed capture.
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
    @DisplayName("a malformed porcelain status read is a failed capture (each value is a malformed wire entry)")
    void malformedPorcelainIsFailed(String porcelain) {
        var git = port(List.of(), porcelain, "");

        var outcome = FootprintCapture.capture(git, baseBranch, head, at);

        var failed = assertInstanceOf(FootprintCapture.Failed.class, outcome, "Malformed status is a failure");
        assertTrue(failed.reason().contains("status_porcelain_unparseable"), "The failure names the malformed status");
    }

    @Test
    @DisplayName("a malformed name-status entry is refused at construction (the letters are git's wire values)")
    void malformedDiffEntryRefused() {
        var generated = paths(2);
        var path = generated.getFirst();
        var other = generated.getLast();

        assertAll("The name-status entry",
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('Z', path, null),
                        "An unknown status is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('R', path, null),
                        "A rename without a source path is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('M', path, other),
                        "A non-rename with a source path is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DiffEntry('A', "", null),
                        "An empty path is refused"));
    }

    @Test
    @DisplayName("a malformed numstat read, an overflowing total and an invalid head are failed captures")
    void malformedNumstatAndHeadAreFailed() {
        var path = WorkflowGenerators.repoPaths().next();
        // A line without the two tab-separated counts is no numstat line.
        var numstat = FootprintCapture.capture(port(List.of(), "", WorkflowGenerators.identifiers(4, 12).next()),
                baseBranch, head, at);
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        replay(git);
        var invalidHead = FootprintCapture.capture(git, baseBranch,
                WorkflowGenerators.identifiers(4, 12).next() + "-", at);
        // Two lines of Integer.MAX_VALUE insertions overflow the int total: the boundary is the contract.
        var overflowing = numstatLine(Integer.MAX_VALUE, 0, path) + numstatLine(Integer.MAX_VALUE, 0, path);

        var overflow = FootprintCapture.capture(port(List.of(), "", overflowing), baseBranch, head, at);

        assertAll("The malformed inputs",
                () -> assertInstanceOf(FootprintCapture.Failed.class, numstat,
                        "Malformed numstat is a failure"),
                () -> assertTrue(((FootprintCapture.Failed) numstat).reason().contains("numstat_unparseable"),
                        "The failure names malformed numstat"),
                () -> assertInstanceOf(FootprintCapture.Failed.class, overflow,
                        "An overflowing numstat total is a failure"),
                () -> assertInstanceOf(FootprintCapture.Failed.class, invalidHead,
                        "An invalid head is a failure"),
                () -> assertTrue(((FootprintCapture.Failed) invalidHead).reason().contains("head_invalid"),
                        "The failure names the invalid head"));
    }
}
