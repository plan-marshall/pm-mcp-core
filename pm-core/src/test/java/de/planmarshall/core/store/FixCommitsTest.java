/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.findings.FixDiffReader;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationFixes.CommitState;
import de.planmarshall.core.findings.RemediationFixes.FixCommit;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;

/**
 * The fix commits of a plan ({@link FixCommits}): ledger order, the latest row of a replayed round, and the two answers
 * that are reported and never dropped, a commit that does not resolve and a line that cannot be read.
 */
@EnableGeneratorController
@DisplayName("Fix commits of the change ledger")
class FixCommitsTest {

    private RemediationRound first;
    private RemediationRound second;
    private int next;

    @BeforeEach
    void drawRounds() {
        var classes = Generators.enumValues(RemediationClass.class);
        first = new RemediationRound(classes.next(), Generators.integers(1, 4).next());
        second = new RemediationRound(first.remediationClass(), first.round() + 1);
        next = Generators.integers(1, 1_000).next();
    }

    /** Contract: a commit id is 40 lower-case hex digits; each call gives another one. */
    private String commit() {
        next++;
        return "%040x".formatted(next);
    }

    private static ChangeLedgerRecord row(String commit, ChangeOrigin origin, RemediationRound remediation) {
        return ChangeLedgerRecord.builder().kind(Kind.COMMIT).worktreeSha("a".repeat(64))
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).commitSha(commit)
                .changedPaths(List.of("a.txt")).changeOrigin(origin).remediation(remediation)
                .recordedAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next())).build();
    }

    private static ChangeLedgerRecord fix(String commit, RemediationRound remediation) {
        return row(commit, ChangeOrigin.REMEDIATION_FIX, remediation);
    }

    private static List<JsonlStoreFile.Entry<ChangeLedgerRecord>> ledger(ChangeLedgerRecord... rows) {
        return IntStream.range(0, rows.length)
                .<JsonlStoreFile.Entry<ChangeLedgerRecord>>mapToObj(
                        index -> new JsonlStoreFile.Accepted<>(index + 1L, rows[index]))
                .toList();
    }

    @Test
    @DisplayName("are listed in ledger order with their class and round, and a plan change is no fix")
    void listedInLedgerOrder() {
        var firstFix = fix(commit(), first);
        var secondFix = fix(commit(), second);
        var entries = ledger(row(commit(), ChangeOrigin.PLAN_CHANGE, null), firstFix,
                row(commit(), ChangeOrigin.QUALITY_GATE_AUTOFIX, null), secondFix);

        var fixes = FixCommits.of(entries, _ -> CommitState.RESOLVED);

        assertAll("the listed fixes",
                () -> assertEquals(List.of(first, second), fixes.commits().stream().map(FixCommit::remediation).toList(),
                        "the fixes stand in ledger order"),
                () -> assertEquals(List.of(firstFix.commitSha(), secondFix.commitSha()),
                        fixes.commits().stream().map(FixCommit::commitSha).toList(),
                        "each fix names the commit of its row"),
                () -> assertEquals(firstFix.recordedAt(), fixes.commits().getFirst().recordedAt(),
                        "a fix carries the instant of its row"),
                () -> assertTrue(fixes.complete(), "a readable ledger gives a complete list"));
    }

    @Test
    @DisplayName("name the latest row of a round a rebase replayed, at the place of that row")
    void replayedRoundTakesItsLatestRow() {
        var replayedFirst = fix(commit(), first);
        var replayedSecond = fix(commit(), second);
        var entries = ledger(fix(commit(), first), fix(commit(), second), replayedFirst, replayedSecond);

        var fixes = FixCommits.of(entries, _ -> CommitState.RESOLVED);

        assertEquals(List.of(replayedFirst.commitSha(), replayedSecond.commitSha()),
                fixes.commits().stream().map(FixCommit::commitSha).toList(),
                "each round names its replayed commit alone");
    }

    @Test
    @DisplayName("hand out every row of a round beside its fix commit, in ledger order, and read a commit once")
    void everyRowIsKept() {
        var earlier = fix(commit(), first);
        var later = fix(commit(), first);
        var other = fix(commit(), second);
        var repeated = fix(earlier.commitSha(), second);
        var asked = new ArrayList<String>();

        var fixes = FixCommits.of(ledger(earlier, row(commit(), ChangeOrigin.PLAN_CHANGE, null), later, other,
                repeated), commit -> {
                    asked.add(commit);
                    return CommitState.RESOLVED;
                });

        assertAll("the rows of the fixes",
                () -> assertEquals(List.of(earlier.commitSha(), later.commitSha(), other.commitSha(),
                        earlier.commitSha()), fixes.rows().stream().map(FixCommit::commitSha).toList(),
                        "every fix row is kept in ledger order"),
                () -> assertEquals(List.of(first, first, second, second),
                        fixes.rows().stream().map(FixCommit::remediation).toList(), "each row names its round"),
                () -> assertEquals(List.of(later.commitSha(), earlier.commitSha()),
                        fixes.commits().stream().map(FixCommit::commitSha).toList(),
                        "the rounds stay one commit each"),
                () -> assertEquals(3, asked.size(), "the state of a commit is read once"));
    }

    @Test
    @DisplayName("tell a round of one class from the same round of another class")
    void roundsAreCountedPerClass() {
        var ofBuild = new RemediationRound(RemediationClass.BUILD_FAILURE, 1);
        var ofReview = new RemediationRound(RemediationClass.REVIEW_FINDINGS, 1);

        var fixes = FixCommits.of(ledger(fix(commit(), ofBuild), fix(commit(), ofReview)),
                _ -> CommitState.RESOLVED);

        assertEquals(List.of(ofBuild, ofReview), fixes.commits().stream().map(FixCommit::remediation).toList(),
                "round 1 of two classes is two fixes");
    }

    @Test
    @DisplayName("keep a commit that does not resolve and one whose state could not be read, each with its state")
    void unresolvedCommitIsReported() {
        var gone = fix(commit(), first);
        var unread = fix(commit(), second);

        var fixes = FixCommits.of(ledger(gone, unread),
                commit -> commit.equals(gone.commitSha()) ? CommitState.UNRESOLVED : CommitState.UNREAD);

        assertEquals(List.of(CommitState.UNRESOLVED, CommitState.UNREAD),
                fixes.commits().stream().map(FixCommit::state).toList(),
                "neither commit is dropped from the list");
    }

    @Test
    @DisplayName("read the state of each commit through the git port")
    void stateIsReadThroughThePort() {
        var third = new RemediationRound(first.remediationClass(), first.round() + 2);
        var rows = List.of(fix(commit(), first), fix(commit(), second), fix(commit(), third));
        FixDiffReader git = createMock(FixDiffReader.class);
        var answers = List.<FixDiffReader.Answer<String>>of(new FixDiffReader.Read<>(rows.getFirst().commitSha()),
                new FixDiffReader.Unresolved<>(rows.get(1).commitSha()), new FixDiffReader.Failed<>("no pack"));
        for (var index = 0; index < rows.size(); index++) {
            var commit = rows.get(index).commitSha();
            expect(git.mergeBase(commit, commit)).andReturn(answers.get(index));
        }
        replay(git);

        var fixes = FixCommits.of(ledger(rows.toArray(ChangeLedgerRecord[]::new)), git);

        assertEquals(List.of(CommitState.RESOLVED, CommitState.UNRESOLVED, CommitState.UNREAD),
                fixes.commits().stream().map(FixCommit::state).toList(), "each answer gives its state");
    }

    @Test
    @DisplayName("name the lines of the ledger that could not be read, because one of them may be a fix")
    void unreadableLineIsReported() {
        var refusal = StoreRefusal.unreadable(Path.of("change-ledger.jsonl"), ChangeLedgerRecord.FORMAT_VERSION,
                "torn", null);
        var readable = fix(commit(), first);

        var fixes = FixCommits.of(List.of(new JsonlStoreFile.Accepted<>(1L, readable),
                new JsonlStoreFile.Refused<>(2L, refusal)), _ -> CommitState.RESOLVED);

        assertAll("the incomplete list",
                () -> assertEquals(1, fixes.commits().size(), "the readable fix is still listed"),
                () -> assertEquals(List.of(2L), fixes.unreadableLines(), "the unreadable line is named"),
                () -> assertFalse(fixes.complete(), "the list is not taken as complete"));
    }
}
