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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.findings.Finding.IntroducedBy;
import de.planmarshall.core.findings.FixAttribution.Attribution;
import de.planmarshall.core.findings.FixAttribution.Introduced;
import de.planmarshall.core.findings.FixAttribution.NotIntroduced;
import de.planmarshall.core.findings.FixAttribution.Unread;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Failed;
import de.planmarshall.core.findings.FixDiffReader.Hunk;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.FixDiffReader.Unresolved;
import de.planmarshall.core.findings.RemediationFixes.CommitState;
import de.planmarshall.core.findings.RemediationFixes.FixCommit;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The attribution of a located finding to the fix whose lines it stands on (Store Schemas § Fix Attribution, PM-WF-7),
 * over the {@link FixDiffReader} port with EasyMock. The hunks are the contract of the port, so they are literals: a fix
 * that writes the lines 10 to 12 of a file, and later commits that move or rewrite them.
 */
@EnableGeneratorController
@DisplayName("Fix attribution")
class FixAttributionTest {

    private static final String FIRST = "1".repeat(40);
    private static final String SECOND = "2".repeat(40);
    private static final String HEAD = "f".repeat(40);
    /** The hunk of a fix that rewrites line 10 as the lines 10 to 12. */
    private static final Hunk FIX = new Hunk(10, 1, 10, 3);

    private final FixDiffReader git = createMock(FixDiffReader.class);
    private RemediationRound firstRound;
    private RemediationRound secondRound;
    private String path;

    @BeforeEach
    void drawRounds() {
        firstRound = new RemediationRound(Generators.enumValues(RemediationClass.class).next(), 1);
        secondRound = new RemediationRound(firstRound.remediationClass(), 2);
        path = "src/" + Generators.letterStrings(3, 12).next() + ".java";
    }

    private static Finding finding(String path, Integer line, String head) {
        return CoreGenerators.findings().next().toBuilder().source(FindingSourceKind.QGATE).findingType(null)
                .security(null).submittedSeverity(null).filePath(path).line(line).raisedAtHead(head).build();
    }

    private static FixCommit fix(RemediationRound round, String commit) {
        return FixCommit.builder().remediation(round).commitSha(commit).recordedAt(Instant.EPOCH)
                .state(CommitState.RESOLVED).build();
    }

    private RemediationFixes bothFixes() {
        return new RemediationFixes(List.of(fix(firstRound, FIRST), fix(secondRound, SECOND)), List.of());
    }

    private RemediationFixes firstFix() {
        return new RemediationFixes(List.of(fix(firstRound, FIRST)), List.of());
    }

    private ChangedFile changed(Hunk... hunks) {
        return ChangedFile.builder().path(path).changeKind(ChangeKind.MODIFIED).hunks(List.of(hunks))
                .linesAdded(Arrays.stream(hunks).mapToInt(Hunk::newCount).sum())
                .linesRemoved(Arrays.stream(hunks).mapToInt(Hunk::oldCount).sum()).build();
    }

    private void ancestor(String commit) {
        expect(git.mergeBase(commit, HEAD)).andReturn(new Read<>(commit)).anyTimes();
    }

    private void diff(String older, String newer, ChangedFile... files) {
        expect(git.diff(older, newer, List.of(path))).andReturn(new Read<>(List.of(files))).anyTimes();
    }

    private Attribution attribute(int line, RemediationFixes fixes) {
        replay(git);
        return FixAttribution.attribute(finding(path, line, HEAD), fixes, git);
    }

    private static void assertIntroducedBy(RemediationRound round, String commit, Attribution actual) {
        assertEquals(new Introduced(new IntroducedBy(round.remediationClass(), round.round(), commit)), actual,
                "the finding names the fix of its line");
    }

    @Test
    @DisplayName("a line round 1 changed and a later commit moved is attributed to round 1")
    void movedLineKeepsItsFix() {
        ancestor(FIRST);
        // a later commit inserts five lines at the start of the file: the fix's lines are now 15 to 17
        diff(FIRST, HEAD, changed(new Hunk(0, 0, 1, 5)));
        diff(FIRST + "^", FIRST, changed(FIX));

        assertIntroducedBy(firstRound, FIRST, attribute(16, firstFix()));
    }

    @Test
    @DisplayName("the line number the fix had, which a later commit moved away from it, is not the fix's")
    void formerLineNumberIsNotTheFixs() {
        ancestor(FIRST);
        diff(FIRST, HEAD, changed(new Hunk(0, 0, 1, 5)));
        diff(FIRST + "^", FIRST, changed(FIX));

        assertEquals(new NotIntroduced(), attribute(11, firstFix()), "the line at the head is compared, not at the fix");
    }

    @Test
    @DisplayName("a deletion before the line moves it up, and one behind it does not")
    void deletionMovesTheLineUp() {
        ancestor(FIRST);
        // line 3 is deleted: the empty new range starts at the line before it; the lines 40 and 41 are deleted as well
        diff(FIRST, HEAD, changed(new Hunk(3, 1, 2, 0), new Hunk(40, 2, 38, 0)));
        diff(FIRST + "^", FIRST, changed(FIX));

        assertIntroducedBy(firstRound, FIRST, attribute(9, firstFix()));
    }

    @Test
    @DisplayName("a line two fixes changed is attributed to the later one")
    void lineOfTwoFixesTakesTheLater() {
        ancestor(FIRST);
        ancestor(SECOND);
        diff(FIRST, HEAD, changed(new Hunk(11, 1, 11, 1)));
        diff(FIRST + "^", FIRST, changed(FIX));
        diff(SECOND, HEAD);
        diff(SECOND + "^", SECOND, changed(new Hunk(11, 1, 11, 1)));

        assertIntroducedBy(secondRound, SECOND, attribute(11, bothFixes()));
    }

    @Test
    @DisplayName("a line only the earlier commit of a round with two commits wrote is attributed to that round")
    void earlierCommitOfARoundIsCompared() {
        // the round recorded two rows; the latest one names the round in the balance and did not touch the line
        var earlier = "a".repeat(40);
        ancestor(earlier);
        ancestor(FIRST);
        diff(FIRST, HEAD);
        diff(FIRST + "^", FIRST, changed(new Hunk(40, 1, 40, 1)));
        diff(earlier, HEAD);
        diff(earlier + "^", earlier, changed(FIX));
        var fixes = new RemediationFixes(List.of(fix(firstRound, FIRST)),
                List.of(fix(firstRound, earlier), fix(firstRound, FIRST)), List.of());

        assertIntroducedBy(firstRound, earlier, attribute(11, fixes));
    }

    @Test
    @DisplayName("a finding raised at a head before the rebase is attributed to the round by its replaced commit")
    void headBeforeTheRebaseKeepsItsRound() {
        // the rebase replayed the fix as FIRST; the finding's head holds the commit it replaced and not FIRST
        var replaced = "a".repeat(40);
        ancestor(replaced);
        expect(git.mergeBase(FIRST, HEAD)).andReturn(new Read<>("b".repeat(40))).anyTimes();
        diff(replaced, HEAD);
        diff(replaced + "^", replaced, changed(FIX));
        var fixes = new RemediationFixes(List.of(fix(firstRound, FIRST)),
                List.of(fix(firstRound, replaced), fix(firstRound, FIRST)), List.of());

        assertIntroducedBy(firstRound, replaced, attribute(11, fixes));
    }

    @Test
    @DisplayName("a fix after raised_at_head is not considered, the earlier one is")
    void laterFixIsNotConsidered() {
        ancestor(FIRST);
        expect(git.mergeBase(SECOND, HEAD)).andReturn(new Read<>(HEAD));
        diff(FIRST, HEAD);
        diff(FIRST + "^", FIRST, changed(FIX));

        assertAll(
                () -> assertIntroducedBy(firstRound, FIRST, attribute(10, bothFixes())),
                () -> verify(git));
    }

    @Test
    @DisplayName("a line inside a later commit's hunk is no longer the fix's")
    void rewrittenLineIsNotTheFixs() {
        ancestor(FIRST);
        diff(FIRST, HEAD, changed(new Hunk(11, 1, 11, 2)));
        diff(FIRST + "^", FIRST, changed(FIX));

        assertEquals(new NotIntroduced(), attribute(12, firstFix()), "the later commit wrote the line");
    }

    @Test
    @DisplayName("a finding on an untouched line is not attributed")
    void untouchedLineIsNotAttributed() {
        ancestor(FIRST);
        diff(FIRST, HEAD);
        diff(FIRST + "^", FIRST, changed(FIX));

        assertEquals(new NotIntroduced(), attribute(13, firstFix()), "the line behind the fix is untouched");
    }

    @Test
    @DisplayName("a change of another file, of a binary file or of a deleted one attributes nothing")
    void onlyTheLinesOfTheFileCount() {
        ancestor(FIRST);
        diff(FIRST, HEAD, ChangedFile.builder().path(path).changeKind(ChangeKind.MODIFIED).binary(true).build());
        ancestor(SECOND);
        diff(SECOND, HEAD);
        // the path set of the port names prefixes too, so an answer can hold another file
        diff(SECOND + "^", SECOND, ChangedFile.builder().path(path + "/x").changeKind(ChangeKind.ADDED).linesAdded(20)
                .hunks(List.of(new Hunk(0, 0, 1, 20))).build());

        assertEquals(new NotIntroduced(), attribute(10, bothFixes()), "neither fix wrote a line of the file");
    }

    private Finding withoutHead(String filePath, Integer line) {
        return CoreGenerators.findings().next().toBuilder().source(FindingSourceKind.ANALYSIS).findingType(null)
                .provider("sonar").security(null).submittedSeverity(null).filePath(filePath).line(line)
                .raisedAtHead(null).build();
    }

    @Test
    @DisplayName("a finding without a path or a line is not attributed, with a head or without, and git is not read")
    void unlocatedFindingIsNotAttributed() {
        replay(git);

        assertAll(
                () -> assertEquals(new NotIntroduced(), FixAttribution.attribute(finding(null, null, HEAD), firstFix(),
                        git), "a finding without a path has no lines"),
                () -> assertEquals(new NotIntroduced(), FixAttribution.attribute(finding(path, null, HEAD), firstFix(),
                        git), "a finding without a line is not compared"),
                () -> assertEquals(new NotIntroduced(), FixAttribution.attribute(withoutHead(null, null), firstFix(),
                        git), "no location and no head is not compared"),
                () -> assertEquals(new NotIntroduced(), FixAttribution.attribute(withoutHead(path, null), firstFix(),
                        git), "no line and no head is not compared"),
                () -> verify(git));
    }

    @Test
    @DisplayName("a finding with a path and a line and no raised_at_head is unread and names the missing head")
    void locatedFindingWithoutAHeadIsUnread() {
        replay(git);
        var line = Generators.integers(1, 900).next();

        var attribution = FixAttribution.attribute(withoutHead(path, line), firstFix(), git);

        var unread = assertInstanceOf(Unread.class, attribution, "a located finding without a head is unread");
        assertAll(
                // the member name is the one of the finding record
                () -> assertTrue(unread.detail().contains("raised_at_head"), "the detail names the missing head"),
                () -> assertTrue(attribution.introducedBy().isEmpty(), "it is filed without an attribution"),
                () -> verify(git));
    }

    @Test
    @DisplayName("a fix commit that resolves no more is no ancestor of the head")
    void unresolvedFixIsNoAncestor() {
        expect(git.mergeBase(FIRST, HEAD)).andReturn(new Unresolved<>(FIRST));

        assertEquals(new NotIntroduced(), attribute(10, firstFix()), "the repository does not hold the fix");
    }

    @Test
    @DisplayName("a head the repository does not hold is unread, also when it is the fix commit itself")
    void unresolvedHeadIsUnread() {
        expect(git.mergeBase(FIRST, FIRST)).andReturn(new Unresolved<>(FIRST));
        replay(git);

        assertInstanceOf(Unread.class, FixAttribution.attribute(finding(path, 10, FIRST), firstFix(), git),
                "the head of the finding could not be read");
    }

    @Test
    @DisplayName("a failed read of a later fix is unread, also when an earlier fix wrote the line")
    void failedReadIsNotAnAnswer() {
        var detail = Generators.letterStrings(5, 20).next();
        expect(git.mergeBase(SECOND, HEAD)).andReturn(new Failed<>(detail)).anyTimes();
        ancestor(FIRST);
        diff(FIRST, HEAD);
        diff(FIRST + "^", FIRST, changed(FIX));
        replay(git);

        assertAll(
                () -> assertEquals(new Unread(detail), FixAttribution.attribute(finding(path, 20, HEAD), bothFixes(),
                        git), "the unread fix may have written the line"),
                () -> assertEquals(new Unread(detail), FixAttribution.attribute(finding(path, 10, HEAD), bothFixes(),
                        git), "the earlier fix is not shown to be the latest one"));
    }

    @Test
    @DisplayName("each read that gives no value leaves the attribution unread")
    void everyReadCanFail() {
        var third = "3".repeat(40);
        ancestor(FIRST);
        expect(git.diff(FIRST, HEAD, List.of(path))).andReturn(new Failed<>("no pack"));
        ancestor(SECOND);
        diff(SECOND, HEAD);
        expect(git.diff(SECOND + "^", SECOND, List.of(path))).andReturn(new Unresolved<>(SECOND + "^"));
        expect(git.mergeBase(third, HEAD)).andReturn(new Unresolved<>(HEAD));
        replay(git);
        var finding = finding(path, 10, HEAD);

        assertAll(
                () -> assertInstanceOf(Unread.class, FixAttribution.attribute(finding, firstFix(), git),
                        "the lines after the fix were not read"),
                () -> assertInstanceOf(Unread.class, FixAttribution.attribute(finding,
                                new RemediationFixes(List.of(fix(secondRound, SECOND)), List.of()), git),
                        "the lines of the fix were not read"),
                () -> assertInstanceOf(Unread.class, FixAttribution.attribute(finding,
                                new RemediationFixes(List.of(fix(secondRound, third)), List.of()), git),
                        "the head of the finding does not resolve"));
    }

    @Test
    @DisplayName("an unreadable line of the ledger may be a fix, so an untouched line is unread")
    void incompleteLedgerIsUnread() {
        ancestor(FIRST);
        diff(FIRST, HEAD);
        diff(FIRST + "^", FIRST, changed(FIX));

        var unread = assertInstanceOf(Unread.class, attribute(10,
                new RemediationFixes(firstFix().commits(), List.of(7L))), "a later fix may be missing from the list");

        assertTrue(unread.detail().contains("7"), "the detail names the unreadable line");
    }
}
