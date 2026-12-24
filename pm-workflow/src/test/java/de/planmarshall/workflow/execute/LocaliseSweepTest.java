/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import static de.planmarshall.workflow.engine.ReplanFixtures.PLAN;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.workflow.execute.LocaliseSweep.Build;
import de.planmarshall.workflow.execute.LocaliseSweep.Culprit;
import de.planmarshall.workflow.execute.LocaliseSweep.Fact;
import de.planmarshall.workflow.execute.LocaliseSweep.Input;
import de.planmarshall.workflow.execute.LocaliseSweep.Probe;
import de.planmarshall.workflow.execute.LocaliseSweep.Settled;

/**
 * The localising bisection of {@code execute.localise-sweep} ({@link LocaliseSweep}) over EasyMock doubles of the
 * worktree port and the build port: no build runs and no repository exists, each probe's fate is handed back in.
 */
@EnableGeneratorController
@DisplayName("Localising bisection of a red sweep")
class LocaliseSweepTest {

    // The failing step of the sweep; a verification step of the state catalogue.
    private static final String STEP = "module-tests";

    private PlanWorktrees worktrees;

    private JobStarter starter;

    private String detached;

    private Capture<StartRequest> requests;

    @BeforeEach
    void createPorts() {
        worktrees = createStrictMock(PlanWorktrees.class);
        starter = createStrictMock(JobStarter.class);
        detached = ExecuteTestData.absolutePath();
        requests = newCapture(CaptureType.ALL);
    }

    private static final String FINGERPRINT = ExecuteTestData.worktreeSha();

    private static String name() {
        return LocaliseSweep.worktreeName(PLAN);
    }

    private void expectProbes(int count) {
        for (var probe = 0; probe < count; probe++) {
            expect(worktrees.detachedAt(eq(name()), anyString())).andReturn(new Outcome.Done<>(detached));
            expect(starter.start(capture(requests))).andReturn(new StartResult.Started(ExecuteTestData.buildJobId()));
        }
    }

    private void expectRemoval() {
        expect(worktrees.removeDetached(name())).andReturn(new Outcome.Done<>(true));
    }

    /** The input of a step: a probe that failed carries the fingerprint the sweep searches for. */
    private static Input input(List<String> commits, Map<String, ChangeLedgerRecord.Outcome> judged) {
        var probes = new HashMap<String, Probe>();
        judged.forEach((commit, outcome) -> probes.put(commit, new Probe(outcome,
                outcome == ChangeLedgerRecord.Outcome.FAILED ? List.of(FINGERPRINT) : List.of())));
        return Input.builder().scopeId(PLAN).planId(PLAN).step(STEP).commits(commits)
                .fingerprints(List.of(FINGERPRINT)).judged(probes).build();
    }

    /** Runs the bisection to its end, judging each probe red from the culprit on, and returns the fact. */
    private Culprit bisect(List<String> commits, int culprit) {
        var judged = new HashMap<String, ChangeLedgerRecord.Outcome>();
        var next = LocaliseSweep.next(input(commits, judged), worktrees, starter);
        while (next instanceof Build build) {
            judged.put(build.revision(), commits.indexOf(build.revision()) >= culprit
                    ? ChangeLedgerRecord.Outcome.FAILED : ChangeLedgerRecord.Outcome.SUCCEEDED);
            next = LocaliseSweep.next(input(commits, judged), worktrees, starter);
        }
        return assertInstanceOf(Settled.class, next, "The bisection settles").culprit();
    }

    private static int bound(int commits) {
        return 32 - Integer.numberOfLeadingZeros(commits - 1) + 1;
    }

    static Stream<Arguments> positions() {
        return IntStream.of(2, 3, 5, 8, 13).boxed()
                .flatMap(count -> IntStream.range(0, count).mapToObj(culprit -> Arguments.of(count, culprit)));
    }

    @ParameterizedTest(name = "{0} commits, culprit at {1}")
    @MethodSource("positions")
    @DisplayName("finds the culprit at each position within the build bound and removes the job-private worktree")
    void culpritFoundWithinTheBound(int count, int culprit) {
        var commits = ExecuteTestData.commits(count);
        var probes = new ArrayList<String>();
        worktrees = EasyMock.createMock(PlanWorktrees.class);
        starter = EasyMock.createMock(JobStarter.class);
        expect(worktrees.detachedAt(eq(name()), anyString())).andAnswer(() -> {
            probes.add((String) EasyMock.getCurrentArguments()[1]);
            return new Outcome.Done<>(detached);
        }).anyTimes();
        expect(starter.start(capture(requests))).andAnswer(
                () -> new StartResult.Started(ExecuteTestData.buildJobId())).anyTimes();
        expect(worktrees.removeDetached(name())).andReturn(new Outcome.Done<>(true)).once();
        replay(worktrees, starter);

        var found = bisect(commits, culprit);

        verify(worktrees, starter);
        assertAll("The bisection",
                () -> assertEquals(Fact.FOUND, found.fact(), "The culprit is found"),
                () -> assertEquals(commits.get(culprit), found.commit(), "It is the first red commit"),
                () -> assertTrue(found.builds() <= bound(count), "The builds stay within the bound"),
                () -> assertEquals(found.builds(), probes.size(), "Every counted build is a probe"),
                () -> assertTrue(found.worktreeRemoved(), "The job-private worktree is removed"),
                () -> assertEquals(probes, requests.getValues().stream()
                                .map(request -> request.arguments().get(LocaliseSweep.ARGUMENT_REVISION)).toList(),
                        "Each request names its revision"),
                () -> assertTrue(requests.getValues().stream().allMatch(
                                request -> detached.equals(request.arguments().get(LocaliseSweep.ARGUMENT_WORKTREE))),
                        "Each request names the detached worktree"));
    }

    @Test
    @DisplayName("a probe whose build still runs is answered again and no second build is started")
    void runningProbeIsNotStartedTwice() {
        var commits = ExecuteTestData.commits(4);
        var job = ExecuteTestData.buildJobId();
        replay(worktrees, starter);

        var build = assertInstanceOf(Build.class, LocaliseSweep.next(Input.builder().scopeId(PLAN).planId(PLAN)
                        .step(STEP).commits(commits).fingerprints(List.of(FINGERPRINT)).judged(Map.of())
                        .running(commits.getLast(), job).build(), worktrees,
                starter), "The step is the running build");

        verify(worktrees, starter);
        assertAll("The build that runs already",
                () -> assertEquals(commits.getLast(), build.revision(), "The running probe is named"),
                () -> assertEquals(job, build.jobId(), "Its job is the one handed in"),
                () -> assertNull(build.request(), "No request should be started"));
    }

    @Test
    @DisplayName("a probe that failed without a fingerprint of the sweep is not red: the run is indeterminate")
    void otherFailureIsNotRed() {
        var commits = ExecuteTestData.commits(3);
        var probes = Map.of(commits.getLast(), new Probe(ChangeLedgerRecord.Outcome.FAILED, List.of(FINGERPRINT)),
                commits.getFirst(), new Probe(ChangeLedgerRecord.Outcome.FAILED, List.of(ExecuteTestData.text())));
        expectRemoval();
        replay(worktrees, starter);

        var settled = assertInstanceOf(Settled.class, LocaliseSweep.next(Input.builder().scopeId(PLAN).planId(PLAN)
                        .step(STEP).commits(commits).fingerprints(List.of(FINGERPRINT)).judged(probes).build(), worktrees,
                starter), "The bisection settles");

        verify(worktrees, starter);
        assertAll("The probe with another failure",
                () -> assertEquals(Fact.INDETERMINATE, settled.culprit().fact(), "The fact is indeterminate"),
                () -> assertEquals(LocaliseSweep.PROBE_OTHER_FAILURE, settled.culprit().reason(),
                        "The reason is the other failure"),
                () -> assertEquals(List.of(commits.getFirst()), settled.culprit().skipped(),
                        "The probed commit is named as skipped"));
    }

    @Test
    @DisplayName("the job-private worktree has no name a plan id can have")
    void worktreeNameIsNoPlanId() {
        // the pattern of a plan id in the store schemas
        assertFalse(LocaliseSweep.worktreeName(PLAN).matches("[a-z0-9][a-z0-9-]*[a-z0-9]"),
                "No plan id names the worktree of a bisection");
    }

    @Test
    @DisplayName("a localisation without a failure fingerprint to search for is refused")
    void fingerprintIsRequired() {
        var incomplete = Input.builder().planId(PLAN).step(STEP).commits(ExecuteTestData.commits(2))
                .fingerprints(List.of()).judged(Map.of());

        assertThrows(IllegalArgumentException.class, incomplete::build, "No fingerprint should be refused");
    }

    @Test
    @DisplayName("a bisection that is given up removes its job-private worktree")
    void abandonRemovesTheWorktree() {
        expectRemoval();
        replay(worktrees, starter);

        var removed = LocaliseSweep.abandon(PLAN, worktrees);

        verify(worktrees, starter);
        assertTrue(removed, "The removal should be reported done");
    }

    @Test
    @DisplayName("each build request names the state, the primitive, the step, the worktree and the revision")
    void requestCarriesWorktreeAndRevision() {
        var commits = ExecuteTestData.commits(4);
        expectProbes(1);
        replay(worktrees, starter);

        var build = assertInstanceOf(Build.class, LocaliseSweep.next(input(commits, Map.of()), worktrees, starter),
                "The first step is a build");

        verify(worktrees, starter);
        var request = requests.getValue();
        assertAll("The first probe",
                () -> assertEquals(commits.getLast(), build.revision(), "The head is probed first"),
                () -> assertEquals(request, build.request(), "The step returns the started request"),
                // execute.localise-sweep is the state of the state catalogue
                () -> assertEquals("execute.localise-sweep", request.stateId(), "The request names the state"),
                () -> assertEquals(LocaliseSweep.PRIMITIVE_ID, request.primitiveId(), "It names the primitive"),
                () -> assertEquals(PLAN, request.scopeId(), "It names the plan scope"),
                () -> assertEquals(Map.of(LocaliseSweep.ARGUMENT_WORKTREE, detached,
                                LocaliseSweep.ARGUMENT_REVISION, commits.getLast(), LocaliseSweep.ARGUMENT_STEP, STEP),
                        request.arguments(), "The arguments are worktree, revision and step"));
    }

    @Test
    @DisplayName("a sweep that is green at the head when re-run is not_reproduced after one build")
    void greenHeadIsNotReproduced() {
        var commits = ExecuteTestData.commits(6);
        expectRemoval();
        replay(worktrees, starter);

        var settled = assertInstanceOf(Settled.class, LocaliseSweep.next(input(commits,
                        Map.of(commits.getLast(), ChangeLedgerRecord.Outcome.SUCCEEDED)), worktrees, starter),
                "The bisection settles");

        verify(worktrees, starter);
        assertAll("The green head",
                () -> assertEquals(Fact.NOT_REPRODUCED, settled.culprit().fact(), "The fact is not_reproduced"),
                () -> assertNull(settled.culprit().commit(), "No commit should be named"),
                () -> assertEquals(1, settled.culprit().builds(), "One build was judged"));
    }

    @Test
    @DisplayName("the compiled cap of eight builds ends the bisection indeterminate with cap_spent")
    void capSpentIsIndeterminate() {
        var commits = ExecuteTestData.commits(300);
        worktrees = EasyMock.createMock(PlanWorktrees.class);
        starter = EasyMock.createMock(JobStarter.class);
        expect(worktrees.detachedAt(eq(name()), anyString())).andReturn(new Outcome.Done<>(detached))
                .times(LocaliseSweep.BUILD_CAP);
        expect(starter.start(capture(requests))).andAnswer(
                () -> new StartResult.Started(ExecuteTestData.buildJobId())).times(LocaliseSweep.BUILD_CAP);
        expectRemoval();
        replay(worktrees, starter);

        var culprit = bisect(commits, 137);

        verify(worktrees, starter);
        assertAll("The spent cap",
                // eight is the compiled localisation cap of the timeouts specification
                () -> assertEquals(8, LocaliseSweep.BUILD_CAP, "The cap is eight builds"),
                () -> assertEquals(Fact.INDETERMINATE, culprit.fact(), "The fact is indeterminate"),
                () -> assertEquals(LocaliseSweep.CAP_SPENT, culprit.reason(), "The reason is the spent cap"),
                () -> assertEquals(LocaliseSweep.BUILD_CAP, culprit.builds(), "Eight builds were judged"),
                () -> assertNull(culprit.commit(), "No commit should be named"));
    }

    @ParameterizedTest
    @EnumSource(value = ChangeLedgerRecord.Outcome.class, names = {"SUCCEEDED", "FAILED"},
            mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a probe that could not be judged is named as skipped and never counted as a pass")
    void unjudgedProbeIsIndeterminate(ChangeLedgerRecord.Outcome unjudged) {
        var commits = ExecuteTestData.commits(4);
        var judged = new HashMap<String, ChangeLedgerRecord.Outcome>();
        judged.put(commits.getLast(), ChangeLedgerRecord.Outcome.FAILED);
        judged.put(commits.get(1), unjudged);
        expectRemoval();
        replay(worktrees, starter);

        var settled = assertInstanceOf(Settled.class, LocaliseSweep.next(input(commits, judged), worktrees,
                starter), "The bisection settles");

        verify(worktrees, starter);
        assertAll("The unjudged probe",
                () -> assertEquals(Fact.INDETERMINATE, settled.culprit().fact(), "The fact is indeterminate"),
                () -> assertEquals(LocaliseSweep.PROBE_UNJUDGED, settled.culprit().reason(),
                        "The reason is the unjudged probe"),
                () -> assertEquals(List.of(commits.get(1)), settled.culprit().skipped(),
                        "The skipped commit is named"));
    }

    @Test
    @DisplayName("a commit the detached worktree cannot reach ends indeterminate and still removes the worktree")
    void unreachableCommitIsIndeterminate() {
        var commits = ExecuteTestData.commits(3);
        expect(worktrees.detachedAt(name(), commits.getLast())).andReturn(new Outcome.Failed<>(
                ExecuteTestData.text()));
        expectRemoval();
        replay(worktrees, starter);

        var settled = assertInstanceOf(Settled.class, LocaliseSweep.next(input(commits, Map.of()), worktrees,
                starter), "The bisection settles");

        verify(worktrees, starter);
        assertAll("The unreachable commit",
                () -> assertEquals(Fact.INDETERMINATE, settled.culprit().fact(), "The fact is indeterminate"),
                () -> assertEquals(LocaliseSweep.REVISION_UNREACHABLE, settled.culprit().reason(),
                        "The reason is the unreachable revision"),
                () -> assertEquals(List.of(commits.getLast()), settled.culprit().skipped(),
                        "The unreachable commit is named"));
    }

    @Test
    @DisplayName("a build the runtime refuses to start ends indeterminate and removes the worktree")
    void refusedBuildIsIndeterminate() {
        var commits = ExecuteTestData.commits(3);
        expect(worktrees.detachedAt(name(), commits.getLast())).andReturn(new Outcome.Done<>(detached));
        expect(starter.start(capture(requests))).andReturn(new StartResult.Refused(ExecuteTestData.text()));
        expectRemoval();
        replay(worktrees, starter);

        var settled = assertInstanceOf(Settled.class, LocaliseSweep.next(input(commits, Map.of()), worktrees,
                starter), "The bisection settles");

        verify(worktrees, starter);
        assertAll("The refused build",
                () -> assertEquals(Fact.INDETERMINATE, settled.culprit().fact(), "The fact is indeterminate"),
                () -> assertEquals(LocaliseSweep.BUILD_REFUSED, settled.culprit().reason(),
                        "The reason is the refused build"));
    }

    @Test
    @DisplayName("a worktree that cannot be removed is reported in the fact, which is still returned")
    void failedRemovalIsReported() {
        var commits = ExecuteTestData.commits(2);
        expect(worktrees.removeDetached(name())).andReturn(new Outcome.Failed<>(ExecuteTestData.text()));
        replay(worktrees, starter);

        var settled = assertInstanceOf(Settled.class, LocaliseSweep.next(input(commits,
                        Map.of(commits.getLast(), ChangeLedgerRecord.Outcome.SUCCEEDED)), worktrees, starter),
                "The bisection settles");

        assertAll("The failed removal",
                () -> assertEquals(Fact.NOT_REPRODUCED, settled.culprit().fact(), "The fact is still returned"),
                () -> assertFalse(settled.culprit().worktreeRemoved(), "The removal is reported as failed"));
    }

    @Test
    @DisplayName("a plan with fewer than two commits is skipped with its reason, starts no build and leaves no worktree")
    void fewerThanTwoCommitsIsSkipped() {
        expectRemoval();
        replay(worktrees, starter);

        var settled = assertInstanceOf(Settled.class, LocaliseSweep.next(input(ExecuteTestData.commits(1),
                Map.of()), worktrees, starter), "The bisection settles");

        verify(worktrees, starter);
        assertAll("The skipped localisation",
                () -> assertEquals(Fact.INDETERMINATE, settled.culprit().fact(), "The fact is indeterminate"),
                () -> assertEquals(LocaliseSweep.TOO_FEW_COMMITS, settled.culprit().reason(),
                        "The reason is the commit count"),
                () -> assertEquals(0, settled.culprit().builds(), "No build should have run"));
    }
}
