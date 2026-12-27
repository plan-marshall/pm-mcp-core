/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.findings.Finding.IntroducedBy;
import de.planmarshall.core.findings.FixBalance.Records;
import de.planmarshall.core.findings.FixBalance.Round;
import de.planmarshall.core.findings.FixBalance.Size;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Failed;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.FixDiffReader.Unresolved;
import de.planmarshall.core.findings.RemediationFixes.CommitState;
import de.planmarshall.core.findings.RemediationFixes.FixCommit;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The balance of a plan's remediation fixes (Store Schemas § Fix Attribution and § Fix Size, PM-WF-7): the figures per
 * round, the sizes before the first fix and at the landing, and the rule that a figure that could not be read is unknown
 * and never {@code 0}. Git is read through the {@link FixDiffReader} port with EasyMock.
 */
@EnableGeneratorController
@DisplayName("Fix balance")
class FixBalanceTest {

    private static final String BASE = "0".repeat(40);
    private static final String FIRST = "1".repeat(40);
    private static final String SECOND = "2".repeat(40);
    private static final String HEAD = "f".repeat(40);

    private final FixDiffReader git = createMock(FixDiffReader.class);
    private final List<Finding> ledger = new ArrayList<>();
    private RemediationRound firstRound;
    private RemediationRound secondRound;
    private Size beforeFix;
    private Size firstSize;
    private Size secondSize;
    private Size atLanding;

    @BeforeEach
    void drawFigures() {
        firstRound = new RemediationRound(RemediationClass.REVIEW_FINDINGS, 1);
        secondRound = new RemediationRound(RemediationClass.REVIEW_FINDINGS, 2);
        beforeFix = size();
        firstSize = size();
        secondSize = size();
        atLanding = size();
    }

    private static Size size() {
        var lines = Generators.integers(1, 900);
        return new Size(lines.next(), lines.next());
    }

    private static FixCommit fix(RemediationRound round, String commit) {
        return FixCommit.builder().remediation(round).commitSha(commit).recordedAt(Instant.EPOCH)
                .state(CommitState.RESOLVED).build();
    }

    private RemediationFixes bothFixes() {
        return new RemediationFixes(List.of(fix(firstRound, FIRST), fix(secondRound, SECOND)), List.of());
    }

    private static ChangedFile textFile(Size size) {
        return ChangedFile.builder().path("src/" + Generators.letterStrings(3, 12).next() + ".java")
                .changeKind(ChangeKind.MODIFIED).linesAdded(size.linesAdded()).linesRemoved(size.linesRemoved())
                .build();
    }

    private void mergeBase(String first, String second, String base) {
        expect(git.mergeBase(first, second)).andReturn(new Read<>(base)).anyTimes();
    }

    private void diff(String older, String newer, ChangedFile... files) {
        expect(git.diff(older, newer, List.of())).andReturn(new Read<>(List.of(files))).anyTimes();
    }

    /** The history of a plan with two landed fixes, whose sizes the port answers. */
    private void historyOfTwoFixes() {
        mergeBase(BASE, HEAD, BASE);
        mergeBase(BASE, FIRST + "^", BASE);
        mergeBase(FIRST, HEAD, FIRST);
        mergeBase(SECOND, HEAD, SECOND);
        diff(BASE, FIRST + "^", textFile(beforeFix));
        diff(FIRST + "^", FIRST, textFile(firstSize));
        diff(SECOND + "^", SECOND, textFile(secondSize));
        diff(BASE, HEAD, textFile(atLanding));
    }

    /** Files a finding and gives its id. */
    private String filed(Resolution resolution, RemediationRound introducedBy) {
        var finding = CoreGenerators.findings().next().toBuilder().findingId("F-" + (1000 + ledger.size()))
                .source(FindingSourceKind.QGATE).findingType(null).security(null).submittedSeverity(null)
                .disposition(null).suppressReason(null).resolution(resolution)
                .introducedBy(introducedBy == null ? null : new IntroducedBy(introducedBy.remediationClass(),
                        introducedBy.round(), FIRST)).build();
        ledger.add(finding);
        return finding.findingId();
    }

    private Records records(RemediationFixes fixes, Map<RemediationRound, List<String>> carried) {
        return Records.builder().fixes(fixes).findings(ledger).carried(carried).base(BASE).head(HEAD).build();
    }

    private FixBalance derive(Records records) {
        replay(git);
        return FixBalance.derive(records, git);
    }

    @Test
    @DisplayName("lists both rounds with what each cleared and introduced, and names the net worse one")
    void twoRoundsWithOneNetWorse() {
        historyOfTwoFixes();
        var cleared = filed(Resolution.FIXED, null);
        var clearedToo = filed(Resolution.FIXED, null);
        var open = filed(Resolution.PENDING, firstRound);
        filed(Resolution.PENDING, secondRound);
        filed(Resolution.PENDING, secondRound);
        filed(Resolution.FIXED, null);

        var balance = derive(records(bothFixes(), Map.of(firstRound, List.of(cleared, clearedToo),
                secondRound, List.of(open))));

        assertAll("the balance of two rounds",
                () -> assertEquals(List.of(
                                Round.builder().remediation(firstRound).commitSha(FIRST).findingsCleared(2)
                                        .findingsIntroduced(1).size(firstSize).build(),
                                Round.builder().remediation(secondRound).commitSha(SECOND).findingsCleared(0)
                                        .findingsIntroduced(2).size(secondSize).build()), balance.rounds(),
                        "each round states its own figures"),
                () -> assertEquals(List.of(Optional.of(false), Optional.of(true)),
                        balance.rounds().stream().map(Round::netWorse).toList(), "the second round alone is net worse"),
                () -> assertEquals(beforeFix, balance.sizeBeforeFix(), "the size before the first fix is read"),
                () -> assertEquals(atLanding, balance.sizeAtLanding(), "the size at the landing is read"),
                () -> assertTrue(balance.complete(), "a readable ledger gives every round"));
    }

    @Test
    @DisplayName("counts a finding two rounds carried for the last one alone")
    void findingOfTwoRoundsIsClearedOnce() {
        historyOfTwoFixes();
        var finding = filed(Resolution.FIXED, null);

        var balance = derive(records(bothFixes(), Map.of(firstRound, List.of(finding), secondRound,
                List.of(finding))));

        assertEquals(List.of(0, 1), balance.rounds().stream().map(Round::findingsCleared).toList(),
                "the round before the last did not resolve it");
    }

    @Test
    @DisplayName("states the cleared figure of a round without a readable record as unknown, never as 0")
    void unreadableRoundRecordIsUnknown() {
        historyOfTwoFixes();
        var fixes = bothFixes();

        var withoutRecord = derive(records(fixes, Map.of(firstRound, List.of())));
        var withoutStatus = FixBalance.derive(records(fixes, Map.of()), git);
        var unknownFinding = FixBalance.derive(records(fixes, Map.of(firstRound, List.of("F-1"))), git);

        assertAll("an unreadable round record",
                () -> assertEquals(0, withoutRecord.rounds().getFirst().findingsCleared(),
                        "the round with a record is counted"),
                () -> assertNull(withoutRecord.rounds().getLast().findingsCleared(),
                        "the round without a record is unknown"),
                () -> assertEquals(0, withoutRecord.rounds().getLast().findingsIntroduced(),
                        "what the ledger answers stays a figure"),
                () -> assertEquals(Optional.empty(), withoutRecord.rounds().getLast().netWorse(),
                        "no verdict is given over an unknown count"),
                () -> assertTrue(withoutStatus.rounds().stream().allMatch(round -> round.findingsCleared() == null),
                        "an unreadable status leaves every round unknown"),
                () -> assertNull(unknownFinding.rounds().getFirst().findingsCleared(),
                        "a finding the ledger lacks cannot be judged"));
    }

    @Test
    @DisplayName("credits no round with a finding that a later fix without a readable record may have cleared")
    void unknownLaterCarrierLeavesTheCountUnknown() {
        historyOfTwoFixes();
        var cleared = Map.of(firstRound, List.of(filed(Resolution.FIXED, null)));
        var pending = Map.of(firstRound, List.of(filed(Resolution.PENDING, null)));
        var first = fix(firstRound, FIRST);
        var selfReview = new RemediationFixes(List.of(first,
                fix(new RemediationRound(RemediationClass.SELF_REVIEW, 1), SECOND)), List.of());
        var unreadLine = new RemediationFixes(List.of(first), List.of(3L));

        var ofOneClass = derive(records(bothFixes(), cleared));
        var beforeSelfReview = FixBalance.derive(records(selfReview, cleared), git);

        assertAll("a later fix without a record",
                () -> assertNull(ofOneClass.rounds().getFirst().findingsCleared(),
                        "the second round may have cleared the finding"),
                () -> assertNull(FixBalance.derive(records(unreadLine, cleared), git).rounds().getFirst()
                        .findingsCleared(), "an unreadable ledger line may be a later fix"),
                () -> assertEquals(0, FixBalance.derive(records(bothFixes(), pending), git).rounds().getFirst()
                        .findingsCleared(), "an open finding was cleared by no round"),
                () -> assertEquals(1, beforeSelfReview.rounds().getFirst().findingsCleared(),
                        "a self-review fixes only what it found itself"));
    }

    @Test
    @DisplayName("credits no round with a self-review finding while a later self-review fix has no record")
    void laterSelfReviewMayClearItsOwnFinding() {
        historyOfTwoFixes();
        var id = filed(Resolution.FIXED, null);
        ledger.set(0, ledger.getFirst().toBuilder().source(FindingSourceKind.SELF_REVIEW).phase(null).build());
        var fixes = new RemediationFixes(List.of(fix(firstRound, FIRST),
                fix(new RemediationRound(RemediationClass.SELF_REVIEW, 1), SECOND)), List.of());

        assertNull(derive(records(fixes, Map.of(firstRound, List.of(id)))).rounds().getFirst().findingsCleared(),
                "the self-review may have cleared its own finding");
    }

    @Test
    @DisplayName("states both counts as unknown when a line of the findings ledger cannot be read")
    void unreadableFindingIsUnknown() {
        historyOfTwoFixes();
        var cleared = filed(Resolution.FIXED, null);

        var round = derive(Records.builder().fixes(bothFixes()).findings(null)
                .carried(Map.of(firstRound, List.of(cleared))).base(BASE).head(HEAD).build()).rounds().getFirst();

        assertAll("the counts over an unreadable ledger",
                () -> assertNull(round.findingsCleared(), "the cleared count is unknown"),
                () -> assertNull(round.findingsIntroduced(), "the introduced count is unknown"),
                () -> assertEquals(firstSize, round.size(), "the size does not come from the ledger"));
    }

    @Test
    @DisplayName("has no row for a round whose fix has no landed commit")
    void roundWithoutACommitHasNoRow() {
        historyOfTwoFixes();
        var fixes = new RemediationFixes(List.of(fix(firstRound, FIRST)), List.of());

        var balance = derive(records(fixes, Map.of(firstRound, List.of(), secondRound, List.of())));

        assertEquals(List.of(firstRound), balance.rounds().stream().map(Round::remediation).toList(),
                "the round without a commit is not listed");
    }

    @Test
    @DisplayName("after a replaying rebase counts the plan's own lines alone, against the new merge base")
    void rebasedPlanCountsItsOwnLines() {
        // the rebase replayed both fixes on a base that moved on; the old commits are no part of the head any more
        var newBase = "b".repeat(40);
        historyOfTwoFixes();
        mergeBase(newBase, HEAD, newBase);
        mergeBase(newBase, FIRST + "^", newBase);
        diff(newBase, FIRST + "^", textFile(new Size(5, 1)));
        diff(newBase, HEAD, textFile(new Size(9, 2)));

        var balance = derive(Records.builder().fixes(bothFixes()).findings(ledger).carried(Map.of())
                .base(newBase).head(HEAD).build());

        assertAll("the rebased plan",
                () -> assertEquals(List.of(FIRST, SECOND), balance.rounds().stream().map(Round::commitSha).toList(),
                        "the rows name the current commits"),
                () -> assertEquals(new Size(5, 1), balance.sizeBeforeFix(), "the base's own lines are not counted"),
                () -> assertEquals(new Size(9, 2), balance.sizeAtLanding(), "the landing counts the plan alone"));
    }

    @Test
    @DisplayName("with the base merged into the branch after the first fix counts the plan's lines alone before it")
    void baseMergedAfterTheFirstFixIsNotThePlans() {
        // the base moved on and was merged into the branch behind the first fix: the merge base of the landed head is
        // the newer base, which the parent of the first fix does not hold
        var mergedBase = "b".repeat(40);
        historyOfTwoFixes();
        mergeBase(mergedBase, HEAD, mergedBase);
        mergeBase(mergedBase, FIRST + "^", BASE);
        diff(mergedBase, HEAD, textFile(atLanding));

        var balance = derive(Records.builder().fixes(bothFixes()).findings(ledger).carried(Map.of())
                .base(mergedBase).head(HEAD).build());

        assertAll("the plan whose base was merged in",
                () -> assertEquals(beforeFix, balance.sizeBeforeFix(), "the size before the fix is the plan's alone"),
                () -> assertEquals(atLanding, balance.sizeAtLanding(), "the landing is measured as before"));
    }

    @Test
    @DisplayName("a first round with two commits puts neither into the size before the fix")
    void firstRoundOfTwoCommitsIsNoPartOfTheSizeBefore() {
        var earlier = "a".repeat(40);
        var beforeEarlier = new Size(beforeFix.linesAdded() + 1_000, beforeFix.linesRemoved());
        historyOfTwoFixes();
        mergeBase(earlier, HEAD, earlier);
        mergeBase(BASE, earlier + "^", BASE);
        diff(BASE, earlier + "^", textFile(beforeEarlier));
        var fixes = new RemediationFixes(List.of(fix(firstRound, FIRST), fix(secondRound, SECOND)),
                List.of(fix(firstRound, earlier), fix(firstRound, FIRST), fix(secondRound, SECOND)), List.of());

        var balance = derive(records(fixes, Map.of()));

        assertAll("the first round of two commits",
                () -> assertEquals(beforeEarlier, balance.sizeBeforeFix(), "the size ends before the earlier commit"),
                () -> assertEquals(List.of(FIRST, SECOND), balance.rounds().stream().map(Round::commitSha).toList(),
                        "the rounds stay one row each"));
    }

    @Test
    @DisplayName("passes over a row of the first round that a rebase replaced and measures before the replayed one")
    void replacedRowOfTheFirstRoundIsPassedOver() {
        var replaced = "a".repeat(40);
        historyOfTwoFixes();
        mergeBase(replaced, HEAD, BASE);
        var fixes = new RemediationFixes(List.of(fix(firstRound, FIRST), fix(secondRound, SECOND)),
                List.of(fix(firstRound, replaced), fix(firstRound, FIRST), fix(secondRound, SECOND)), List.of());

        var balance = derive(records(fixes, Map.of()));

        assertEquals(beforeFix, balance.sizeBeforeFix(), "the size ends before the replayed commit");
    }

    @Test
    @DisplayName("where the read of an earlier row of the first round fails the size before the fix is unknown")
    void failedReadOfAnEarlierRowIsUnknown() {
        // the later commit of the round is landed, and its parent would count the lines of the earlier one
        var earlier = "a".repeat(40);
        historyOfTwoFixes();
        expect(git.mergeBase(earlier, HEAD)).andReturn(new Failed<>("no pack")).anyTimes();
        var fixes = new RemediationFixes(List.of(fix(firstRound, FIRST), fix(secondRound, SECOND)),
                List.of(fix(firstRound, earlier), fix(firstRound, FIRST), fix(secondRound, SECOND)), List.of());

        var balance = derive(records(fixes, Map.of()));

        assertAll("an earlier row that could not be read",
                () -> assertNull(balance.sizeBeforeFix(), "the size before the fix is unknown"),
                () -> assertEquals(atLanding, balance.sizeAtLanding(), "the size at the landing is read"));
    }

    @Test
    @DisplayName("where the head holds no commit of the first round the size before the fix stays unknown")
    void noLandedCommitOfTheFirstRoundIsUnknown() {
        // the second round is landed; its parent is no stand-in for the first fix, whose lines it would count
        mergeBase(BASE, HEAD, BASE);
        mergeBase(FIRST, HEAD, BASE);
        mergeBase(SECOND, HEAD, SECOND);
        diff(SECOND + "^", SECOND, textFile(secondSize));
        diff(BASE, HEAD, textFile(atLanding));

        var balance = derive(records(bothFixes(), Map.of()));

        assertAll("a first round the head does not hold",
                () -> assertNull(balance.sizeBeforeFix(), "the size before the fix is unknown"),
                () -> assertEquals(atLanding, balance.sizeAtLanding(), "the size at the landing is read"));
    }

    @Test
    @DisplayName("of a plan that took over commits and whose base holds the head states both sizes as unknown")
    void takenOverCommitsAreNotMeasuredAsEmpty() {
        // a plan of the lane adopt or land: its ledger names no commit, and its head holds those it took over
        mergeBase(HEAD, HEAD, HEAD);
        diff(HEAD, HEAD);
        var records = Records.builder().fixes(new RemediationFixes(List.of(), List.of())).findings(ledger)
                .carried(Map.of()).base(HEAD).uncommitted(true).foreignCommits(true).head(HEAD).build();

        var balance = derive(records);

        assertAll("a plan whose commits are not all its own",
                () -> assertNull(balance.sizeAtLanding(), "the size at the landing is unknown"),
                () -> assertNull(balance.sizeBeforeFix(), "the size before the fix is unknown"));
    }

    @Test
    @DisplayName("states the size of a fix the head does not hold as unknown, and the size before the first fix too")
    void replacedCommitIsUnknown() {
        mergeBase(BASE, HEAD, BASE);
        // the repository still holds the replaced commit, so its own diff would resolve
        mergeBase(FIRST, HEAD, BASE);
        expect(git.mergeBase(SECOND, HEAD)).andReturn(new Unresolved<>(SECOND));
        diff(FIRST + "^", FIRST, textFile(firstSize));
        diff(BASE, HEAD, textFile(atLanding));

        var balance = derive(records(bothFixes(), Map.of()));

        assertAll("commits that are not in the landed history",
                () -> assertEquals(2, balance.rounds().size(), "neither round is dropped"),
                () -> assertTrue(balance.rounds().stream().allMatch(round -> round.size() == null),
                        "neither fix states a size"),
                () -> assertNull(balance.sizeBeforeFix(), "the size before the fix is unknown"),
                () -> assertEquals(atLanding, balance.sizeAtLanding(), "the size at the landing is read"));
    }

    @Test
    @DisplayName("states each figure whose read fails as unknown, never as 0")
    void failedReadIsUnknown() {
        mergeBase(BASE, HEAD, BASE);
        mergeBase(BASE, FIRST + "^", BASE);
        mergeBase(FIRST, HEAD, FIRST);
        expect(git.diff(FIRST + "^", FIRST, List.of())).andReturn(new Failed<>("no pack"));
        expect(git.diff(BASE, FIRST + "^", List.of())).andReturn(new Failed<>("no pack"));
        expect(git.diff(BASE, HEAD, List.of())).andReturn(new Unresolved<>(HEAD));

        var balance = derive(records(new RemediationFixes(List.of(fix(firstRound, FIRST)), List.of()), Map.of()));

        assertAll("the failed reads",
                () -> assertNull(balance.rounds().getFirst().size(), "the size of the fix is unknown"),
                () -> assertNull(balance.sizeBeforeFix(), "the size before the fix is unknown"),
                () -> assertNull(balance.sizeAtLanding(), "the size at the landing is unknown"),
                () -> verify(git));
    }

    @Test
    @DisplayName("states the sizes as unknown when the base or the head is not known or the base holds the plan already")
    void unknownRevisionsAreUnknown() {
        historyOfTwoFixes();
        // a base read after the merge holds the plan: the merge base is the head and a size would read as 0
        mergeBase(SECOND, FIRST, FIRST);
        var none = new RemediationFixes(List.of(), List.of());
        var records = Records.builder().fixes(none).findings(ledger).carried(Map.of());
        replay(git);

        assertAll("the sizes without a merge base",
                () -> assertNull(FixBalance.derive(records.base(null).head(HEAD).build(), git).sizeAtLanding(),
                        "without a base the size is unknown"),
                () -> assertNull(FixBalance.derive(records.base(BASE).head(null).build(), git).sizeAtLanding(),
                        "without a head the size is unknown"),
                () -> assertNull(FixBalance.derive(records.base(SECOND).head(FIRST).build(), git).sizeAtLanding(),
                        "a merged plan is not measured as empty"));
    }

    @Test
    @DisplayName("measures a plan without a commit whose merge base is its head as an empty change, not as unknown")
    void planWithoutAChangeIsMeasured() {
        mergeBase(HEAD, HEAD, HEAD);
        diff(HEAD, HEAD);
        var records = Records.builder().fixes(new RemediationFixes(List.of(), List.of())).findings(ledger)
                .carried(Map.of()).base(HEAD).uncommitted(true).head(HEAD).build();

        var balance = derive(records);

        assertAll("a plan that changed nothing",
                () -> assertEquals(new Size(0, 0), balance.sizeAtLanding(), "the empty change is measured"),
                () -> assertEquals(new Size(0, 0), balance.sizeBeforeFix(), "both sizes are equal"));
    }

    @Test
    @DisplayName("names a binary file and counts no lines for it")
    void binaryFileIsNamed() {
        mergeBase(BASE, HEAD, BASE);
        mergeBase(BASE, FIRST + "^", BASE);
        mergeBase(FIRST, HEAD, FIRST);
        // the counts beside the binary flag are no lines, whatever an adapter answers
        var binary = ChangedFile.builder().path("doc/logo.png").changeKind(ChangeKind.ADDED).binary(true)
                .linesAdded(7).linesRemoved(3).build();
        diff(FIRST + "^", FIRST, textFile(firstSize), binary);
        diff(BASE, FIRST + "^", textFile(beforeFix));
        diff(BASE, HEAD, textFile(atLanding), binary);

        var balance = derive(records(new RemediationFixes(List.of(fix(firstRound, FIRST)), List.of()), Map.of()));

        assertAll("a fix with a binary file",
                () -> assertEquals(List.of("doc/logo.png"), balance.binaryFiles(), "the binary file is named once"),
                () -> assertEquals(firstSize, balance.rounds().getFirst().size(), "the fix counts its text lines"),
                () -> assertEquals(atLanding, balance.sizeAtLanding(), "the landing counts its text lines"));
    }

    @Test
    @DisplayName("of a plan without a fix is an empty list and equal sizes")
    void planWithoutAFix() {
        mergeBase(BASE, HEAD, BASE);
        diff(BASE, HEAD, textFile(atLanding));

        var balance = derive(records(new RemediationFixes(List.of(), List.of()), Map.of()));

        assertAll("a plan without a fix",
                () -> assertEquals(List.of(), balance.rounds(), "no fix gives an empty list"),
                () -> assertEquals(atLanding, balance.sizeAtLanding(), "the size at the landing is read"),
                () -> assertEquals(balance.sizeAtLanding(), balance.sizeBeforeFix(), "both sizes are equal"));
    }

    @Test
    @DisplayName("over an unreadable line of the change ledger is not complete, so its first fix is not known")
    void incompleteLedgerIsStated() {
        historyOfTwoFixes();

        var balance = derive(records(new RemediationFixes(bothFixes().commits(), List.of(3L)), Map.of()));

        assertAll("an incomplete list of fixes",
                () -> assertFalse(balance.complete(), "a round may be missing"),
                () -> assertNull(balance.sizeBeforeFix(), "the first fix is not known"),
                () -> assertNotEquals(List.of(), balance.rounds(), "the rounds that were read are listed"));
    }

    @Test
    @DisplayName("refuses a negative count")
    void negativeCountIsRefused() {
        var negative = -Generators.integers(1, 100).next();
        var cleared = Round.builder().remediation(firstRound).commitSha(FIRST).findingsCleared(negative);
        var introduced = Round.builder().remediation(firstRound).commitSha(FIRST).findingsIntroduced(negative);

        assertAll("a negative count",
                () -> assertThrows(IllegalArgumentException.class, cleared::build, "a cleared count is not negative"),
                () -> assertThrows(IllegalArgumentException.class, introduced::build,
                        "an introduced count is not negative"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Size(negative, 0),
                        "the added lines are not negative"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Size(0, negative),
                        "the removed lines are not negative"));
    }
}
