/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FixDiffReader;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Failed;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.FixDiffReader.Unresolved;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;
import de.planmarshall.core.store.JsonlStoreFile.Refused;
import de.planmarshall.core.store.SelfReviewRoundLog.Lines;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.selfreview.RoundScope.Delta;
import de.planmarshall.workflow.selfreview.RoundScope.Error;
import de.planmarshall.workflow.selfreview.RoundScope.Full;
import de.planmarshall.workflow.selfreview.RoundScope.Reason;
import de.planmarshall.workflow.selfreview.RoundScope.Unresolvable;

/** The outcomes, the verdicts and the names of the errors are the contract; the commits only differ from each other. */
@EnableGeneratorController
@DisplayName("What the next round of the self-review covers")
class RoundScopeTest {

    private static final String BASE = "a".repeat(40);
    private static final String HEAD = "b".repeat(40);

    private final FixDiffReader git = createMock(FixDiffReader.class);
    private final SelfReviewRoundRecord findings = CoreGenerators.selfReviewRounds().next();
    private final String anchor = findings.headAtCompletion();
    private final List<ChangedFile> changed = List.of(new ChangedFile("A.java", ChangeKind.MODIFIED, false, 1, 0,
            List.of()));

    private static Lines history(SelfReviewRoundRecord... rounds) {
        var entries = Stream.of(rounds).<Entry<SelfReviewRoundRecord>>map(round -> new Accepted<>(1, round)).toList();
        return new Lines(Path.of("rounds"), entries, null);
    }

    private RoundScope next(Lines history) {
        replay(git);
        var scope = RoundScope.next(history, BASE, HEAD, git);
        verify(git);
        return scope;
    }

    private void baseResolves() {
        expect(git.mergeBase(BASE, HEAD)).andReturn(new Read<>(BASE));
    }

    @Test
    @DisplayName("the first round covers the whole change, also after rounds that reviewed nothing")
    void firstRound() {
        baseResolves();
        var notRun = findings.toBuilder().outcome(Outcome.NOT_RUN).reason("not_submitted").verdict(null)
                .findings(List.of()).build();

        assertEquals(new Full(Reason.FIRST_ROUND), next(history(notRun)), "no round has reviewed the change");
    }

    @Test
    @DisplayName("after a round with findings the next one covers what changed since its head")
    void afterFindings() {
        baseResolves();
        expect(git.mergeBase(anchor, HEAD)).andReturn(new Read<>(anchor));
        expect(git.diff(anchor, HEAD, List.of())).andReturn(new Read<>(changed));

        assertEquals(new Delta(anchor, changed), next(history(findings)), "the last reviewed head is the anchor");
    }

    @Test
    @DisplayName("a round that did not run is no anchor: the last reviewed one stays it")
    void anchorIsReviewed() {
        baseResolves();
        expect(git.mergeBase(anchor, HEAD)).andReturn(new Read<>(anchor));
        expect(git.diff(anchor, HEAD, List.of())).andReturn(new Read<>(changed));
        var notRun = CoreGenerators.selfReviewRounds().next().toBuilder().outcome(Outcome.NOT_RUN)
                .reason("not_submitted").verdict(null).findings(List.of()).build();

        assertEquals(new Delta(anchor, changed), next(history(findings, notRun)), "the reviewed head stays the anchor");
    }

    @Test
    @DisplayName("a clean delta round is followed by a full one")
    void afterCleanDelta() {
        baseResolves();
        var clean = findings.toBuilder().verdict(RoundOutcome.CLEAN).findings(List.of()).build();

        assertEquals(new Full(Reason.CLEAN_DELTA), next(history(findings, clean)), "a clean delta closes nothing");
    }

    @Test
    @DisplayName("after a full round that closed the step a new head is a delta round again")
    void afterCleanFull() {
        baseResolves();
        expect(git.mergeBase(anchor, HEAD)).andReturn(new Read<>(anchor));
        expect(git.diff(anchor, HEAD, List.of())).andReturn(new Read<>(changed));
        var clean = findings.toBuilder().scope(Scope.FULL).anchor(null).verdict(RoundOutcome.CLEAN)
                .findings(List.of()).mayClose(true).build();

        assertEquals(new Delta(anchor, changed), next(history(clean)), "the reviewed part is not read again");
    }

    @Test
    @DisplayName("after a rebase the next round is a full one")
    void afterRebase() {
        baseResolves();
        expect(git.mergeBase(anchor, HEAD)).andReturn(new Read<>(BASE));

        assertEquals(new Full(Reason.ANCHOR_NOT_ANCESTOR), next(history(findings)), "the old head is no ancestor");
    }

    @Test
    @DisplayName("without a change since the last round a delta round would review nothing")
    void nothingChanged() {
        baseResolves();
        expect(git.mergeBase(anchor, HEAD)).andReturn(new Read<>(anchor));
        expect(git.diff(anchor, HEAD, List.of())).andReturn(new Read<>(List.of()));

        assertEquals(new Full(Reason.NOTHING_CHANGED), next(history(findings)), "an empty delta is no round");
    }

    @Test
    @DisplayName("a torn history has no anchor")
    void unreadableHistory() {
        baseResolves();
        var torn = new Lines(Path.of("rounds"), history(findings).entries(), 12L);

        assertEquals(new Full(Reason.HISTORY_UNREADABLE), next(torn), "the last round may be missing");
    }

    @Test
    @DisplayName("a history with a line that cannot be read has no anchor")
    void refusedHistory() {
        baseResolves();
        var log = Path.of("rounds");
        var refused = new Lines(log, List.of(new Accepted<>(1, findings),
                new Refused<>(2, StoreRefusal.ofVersion(log, 9, 1))), null);

        assertEquals(new Full(Reason.HISTORY_UNREADABLE), next(refused), "the refused line may be the last round");
    }

    static Stream<Arguments> answers() {
        return Stream.of(arguments(new Unresolved<String>(BASE), BASE), arguments(new Failed<String>("busy"), "busy"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answers")
    @DisplayName("a base that cannot be resolved is an error by name, never a wider or a skipped round")
    void unresolvableBase(FixDiffReader.Answer<String> answer, String detail) {
        expect(git.mergeBase(BASE, HEAD)).andReturn(answer);

        assertEquals(new Unresolvable(Error.BASE_UNRESOLVABLE, detail), next(history(findings)),
                "the base is what is named");
    }

    @Test
    @DisplayName("an anchor that cannot be resolved, or whose diff cannot be read, is an error by name")
    void unresolvableAnchor() {
        baseResolves();
        expect(git.mergeBase(anchor, HEAD)).andReturn(new Unresolved<>(anchor));

        assertEquals(new Unresolvable(Error.ANCHOR_UNRESOLVABLE, anchor), next(history(findings)),
                "the anchor is what is named");
    }

    @Test
    @DisplayName("a diff that cannot be read is an error of the anchor")
    void unreadableDiff() {
        baseResolves();
        expect(git.mergeBase(anchor, HEAD)).andReturn(new Read<>(anchor));
        expect(git.diff(anchor, HEAD, List.of())).andReturn(new Failed<>("busy"));

        assertEquals(new Unresolvable(Error.ANCHOR_UNRESOLVABLE, "busy"), next(history(findings)),
                "the cause is carried along");
        assertEquals("anchor_unresolvable", Error.ANCHOR_UNRESOLVABLE.wireName(), "the error has its name");
    }
}
