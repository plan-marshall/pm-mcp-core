/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.release;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.easymock.IAnswer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.LiveWork;
import de.planmarshall.core.service.LiveWork.Item;
import de.planmarshall.core.service.LiveWork.Kind;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.spi.EntryTaskEndPort;
import de.planmarshall.core.spi.EpicReleasePort;
import de.planmarshall.core.spi.InFlightLandingStatePort;
import de.planmarshall.core.spi.InFlightLandingStatePort.InFlightLanding;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.ScopeEnd.Channel;
import de.planmarshall.core.spi.ScopeEnd.Outcome;
import de.planmarshall.core.spi.ScopeEnd.PlanEnd;
import de.planmarshall.core.spi.SetupRunEndPort;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalReportSink;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LifecycleGate;
import de.planmarshall.core.store.LifecycleGate.Decision;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.ReleaseRecord.Ending;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.credentials.FileSecretStore;
import de.planmarshall.runtime.enrolment.EnrolmentCheck;
import de.planmarshall.runtime.enrolment.EnrolmentFileCheck;
import de.planmarshall.runtime.enrolment.EnrolmentKey;
import de.planmarshall.runtime.enrolment.Enrolments;
import de.planmarshall.runtime.enrolment.Enrolments.ReleaseAct;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.release.ProjectRelease.LandingPending;
import de.planmarshall.runtime.release.ProjectRelease.Released;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The release of a project (PM-MIG-5): the wait for a running short landing, the record, the ends, the report and the
 * resume after a stop. The enrolment, the project store and the report journal are the real ones in a temporary base;
 * what belongs to the engine is a mock of its port. The clock of the wait moves with each pause, so no test sleeps.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Project release")
class ProjectReleaseTest {

    @TempDir
    Path base;

    private final List<AuditEvent> events = new ArrayList<>();
    private final LifecycleGate gate = LifecycleGate.RELEASE;
    private final AtomicLong nanos = new AtomicLong();
    private final List<InFlightLanding> landings = new ArrayList<>();
    private final List<Item> live = new ArrayList<>();
    private Instant at;
    private String projectId;
    private String planId;
    private ReleaseAct act;
    private Runnable onPause;
    private @Nullable RuntimeException liveFailure;
    private Consumer<String> onEntryChatEnd = _ -> {
    };
    private final Set<String> deletedEntries = new HashSet<>();
    private boolean interrupted;
    private Enrolments enrolments;
    private EnrolmentCheck check;
    private EnrolmentStore enrolmentStore;
    private FileLockManager locks;
    private ProjectStore projectStore;
    private ReportJournal journal;
    private ScopeEnd plans;
    private SetupRunEndPort runs;

    @BeforeEach
    void enrolAProject() throws Exception {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        nanos.set(Generators.longs(Long.MIN_VALUE, Long.MAX_VALUE).next());
        projectId = RuntimeGenerators.projectIds().next();
        planId = RuntimeGenerators.planIds().next();
        act = new ReleaseAct(CoreGenerators.punctuatedTexts(3, 40).next(), Channel.CLI, null);
        onPause = () -> {
        };
        var clock = Clock.fixed(at, ZoneOffset.UTC);
        Files.createDirectories(base.resolve(EnrolmentStore.DIRECTORY_NAME));
        var state = Files.createDirectories(base.resolve("state"));
        locks = new FileLockManager(events::add);
        enrolmentStore = new EnrolmentStore(base);
        var user = System.getProperty("user.name");
        var key = new EnrolmentKey(new FileSecretStore(base.resolve("credentials")), state, user, new SecureRandom());
        check = new EnrolmentCheck(enrolmentStore, key, new EnrolmentFileCheck(user), events::add, _ -> {
        });
        enrolments = new Enrolments(enrolmentStore, key, new EnrolmentFileCheck(user), locks, _ -> List.of(),
                events::add, clock);
        enrolments.enrol(enrolment(), true);
        projectStore = new ProjectStore(base, projectId);
        try (var transaction = locks.openTransaction()) {
            projectStore.create(transaction, ProjectStoreIdentity.builder().projectId(projectId)
                    .projectRoot("/home/dev/git/" + projectId).displayName(projectId).createdAt(at).build());
        }
        Files.createDirectories(JournalScope.workspace(base, projectId).journalFile().getParent());
        journal = new ReportJournal(base, clock);
        plans = createMock(ScopeEnd.class);
        runs = createMock(SetupRunEndPort.class);
        events.clear();
    }

    private ProjectEnrolment enrolment() {
        return ProjectEnrolment.builder().projectId(projectId).projectRoot("/home/dev/git/" + projectId)
                .enrolledAt(at).pilot(true).wrappers(List.of()).hostTools(List.of()).build(Build.defaults())
                .providers(Map.of()).projectScripts(new TreeMap<>()).languageServers(new TreeMap<>())
                .commandBudgets(new TreeMap<>()).writePaths(List.of()).egressHosts(List.of())
                .buildCredentialFiles(List.of()).buildEnvironment(new TreeMap<>()).build();
    }

    private ProjectEnrolment stored() {
        try (var transaction = locks.openTransaction()) {
            return check.verify(transaction, projectId);
        }
    }

    private ReportSink journalSink() {
        return new JournalReportSink(journal, locks, events::add);
    }

    /** A release as a start of the runtime builds it: nothing of an earlier instance is known to it. */
    private ProjectRelease release(ReportSink reports) {
        EpicReleasePort epics = createMock(EpicReleasePort.class);
        EntryChatEndPort chats = createMock(EntryChatEndPort.class);
        expect(chats.end(anyObject())).andAnswer(() -> {
            onEntryChatEnd.accept(((EntryChatEndPort.EndRequest) getCurrentArguments()[0]).entryId().value());
            return new EntryChatEndPort.EndResult.Ended(0);
        }).anyTimes();
        EntryTaskEndPort tasks = createMock(EntryTaskEndPort.class);
        expect(tasks.endEntry(anyObject(), anyObject())).andReturn(0).anyTimes();
        replay(epics, chats, tasks);
        LiveWork liveWork = createMock(LiveWork.class);
        expect(liveWork.of(projectId)).andAnswer(() -> {
            if (liveFailure != null) {
                throw liveFailure;
            }
            return List.copyOf(live);
        }).anyTimes();
        InFlightLandingStatePort inFlight = createMock(InFlightLandingStatePort.class);
        expect(inFlight.inFlight()).andAnswer(() -> List.copyOf(landings)).anyTimes();
        replay(inFlight, liveWork);
        return new ProjectRelease(projectStore, ProjectRelease.Parts.builder().enrolments(enrolments).check(check)
                .gate(gate).landings(inFlight).ends(new ReleaseEnds(liveWork, plans, epics))
                .entries(new ReleaseEntries(JournalScope.workspace(base, projectId), locks, events::add,
                        Clock.fixed(at, ZoneOffset.UTC), chats, tasks, runs))
                .locks(locks).reports(reports).journal(journal).audit(events::add).nanoTime(nanos::get)
                .pause(duration -> {
                    if (interrupted) {
                        throw new InterruptedException();
                    }
                    nanos.addAndGet(duration.toNanos());
                    onPause.run();
                }).build());
    }

    /** A pending entry; its state and the empty JSON objects are contract literals. */
    private void createEntry(String id) {
        var workspace = JournalScope.workspace(base, projectId);
        try (var lock = locks.openTransaction()) {
            Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, events::add, Clock.fixed(at, ZoneOffset.UTC));
            new PendingEntryStore(workspace).create(transaction, PendingEntryRecord.builder().entryId(new EntryId(id))
                    .kind(PendingEntryRecord.Kind.PLAN).createdAt(at).updatedAt(at)
                    .bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.choose").callStack(List.of())
                            .facts("{}").options("{}").build())
                    .build());
            transaction.commit();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Longer than every reason of the act, so never the same. */
    private static String anotherReason() {
        return CoreGenerators.punctuatedTexts(41, 80).next();
    }

    private SetupRunEndPort.EndRequest run() {
        return new SetupRunEndPort.EndRequest(projectId, at, act.reason());
    }

    private void runs(SetupRunEndPort.EndResult result) {
        expect(runs.end(run())).andReturn(result).anyTimes();
        replay(runs);
    }

    private void endsThePlan() {
        live.add(new Item(Kind.PLAN, planId));
        expect(plans.endPlan(new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andAnswer(() -> {
                    live.clear();
                    return ScopeEnd.Result.ended();
                }).once();
        replay(plans);
    }

    private InFlightLanding landing(String ofProject) {
        return InFlightLanding.builder().landingId("landing-" + CoreGenerators.lowerCaseWords(3, 12).next())
                .projectId(ofProject).kind("git.land-unit").state("git.land-unit.checks").pullRequest(null)
                .startedAt(at).build();
    }

    private List<ReportJournal.Report> releasedReports() {
        return journal.fold().reports().stream()
                .filter(report -> report.kind() == ReportKind.PROJECT_RELEASED).toList();
    }

    @Test
    @DisplayName("records the release, ends the work and reports it once; the lifecycle stays closed until enrolled")
    void releasesAProject() {
        endsThePlan();
        runs(new SetupRunEndPort.EndResult.Ended(0));
        var admittedBefore = gate.decide(stored());

        var outcome = release(journalSink()).release(act);

        var released = stored();
        var report = releasedReports().getFirst();
        assertAll("the released project",
                () -> assertEquals(Decision.ADMITTED, admittedBefore, "control: a start was admitted"),
                () -> assertEquals(new Released(at, true, List.of()), outcome, "everything of it ended"),
                () -> assertEquals(at, released.releasedAt(), "the enrolment holds the instant"),
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, gate.decide(released), "no start is admitted"),
                () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.PROJECT_RELEASED.equals(event.event())
                        && act.reason().equals(event.details().get("reason"))), "the act is audited with its reason"),
                () -> assertEquals(1, releasedReports().size(), "the release is reported once"),
                () -> assertEquals(ReportFrom.project(projectId), report.from(), "the report names the project"),
                () -> assertEquals(Map.of("reason", act.reason()), report.body().args(), "it has the reason of the act"),
                () -> assertEquals(Optional.empty(), projectStore.openRelease(), "nothing is owed any more"));
        verify(plans);
    }

    @ParameterizedTest
    @ValueSource(strings = {"workspace/findings.jsonl", "workspace/questions.jsonl", "workspace/metrics.json"})
    @DisplayName("the workspace scope of a released project is written as before")
    void keepsTheWorkspaceScope(String store) throws Exception {
        runs(new SetupRunEndPort.EndResult.Ended(0));
        release(journalSink()).release(act);
        var workspace = JournalScope.workspace(base, projectId);
        var content = (CoreGenerators.lowerCaseWords(3, 40).next() + "\n").getBytes(StandardCharsets.UTF_8);

        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, events::add, Clock.fixed(at, ZoneOffset.UTC));
            transaction.replace(store, content);
            transaction.commit();
        }

        assertArrayEquals(content, Files.readAllBytes(workspace.resolve(store)),
                "a store of the workspace scope is written");
    }

    @Test
    @DisplayName("waits for a running short landing; starts and landings are refused meanwhile, another project's not")
    void waitsForARunningLanding() {
        runs(new SetupRunEndPort.EndResult.Ended(0));
        landings.add(landing(projectId));
        landings.add(landing(projectId + "-2"));
        var other = enrolment().toBuilder().projectId(projectId + "-2").build();
        var during = new ArrayList<Decision>();
        onPause = () -> {
            during.add(gate.decide(stored()));
            during.add(gate.decideLanding(projectId, this::stored));
            during.add(gate.decide(other));
            assertNull(stored().releasedAt(), "nothing should be recorded while it waits");
            landings.removeFirst();
        };

        var outcome = release(journalSink()).release(act);

        assertAll("the release after the landing",
                () -> assertEquals(new Released(at, true, List.of()), outcome, "the release goes through"),
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, during.get(0), "a start is refused meanwhile"),
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, during.get(1), "a landing is refused"),
                () -> assertEquals(Decision.ADMITTED, during.get(2),
                        "control: another project goes on"),
                () -> assertEquals(3, during.size(), "it looked again after one pause"));
    }

    @Test
    @DisplayName("refuses release_landing_pending after 600 s, ends nothing and admits starts again")
    void refusesWhenTheLandingOutlastsTheBound() {
        replay(plans, runs);
        live.add(new Item(Kind.PLAN, planId));
        var running = landing(projectId);
        landings.add(running);
        ReportSink reports = createMock(ReportSink.class);
        replay(reports);
        var start = nanos.get();

        var outcome = release(reports).release(act);

        var pending = assertInstanceOf(LandingPending.class, outcome, "the release is refused");
        assertAll("the refused release",
                () -> assertEquals("release_landing_pending", pending.refusal(), "the refusal has its code"),
                () -> assertEquals(running, pending.landing(), "the refusal names the landing"),
                () -> assertEquals(Duration.ofSeconds(600), Duration.ofNanos(nanos.get() - start),
                        "it waited the compiled bound"),
                () -> assertNull(stored().releasedAt(), "no release is recorded"),
                () -> assertTrue(events.isEmpty(), "no audit record is written"),
                () -> assertEquals(Decision.ADMITTED, gate.decide(stored()),
                        "the project admits starts again"),
                () -> assertEquals(Decision.ADMITTED, gate.decideLanding(projectId, this::stored),
                        "it admits short landings again"));
        verify(plans, runs, reports);
    }

    /** Lets the end of the plan run {@code during}, behind which the first release goes on. */
    private void blocksInTheEndOfThePlan(IAnswer<ScopeEnd.Result> during) {
        live.add(new Item(Kind.PLAN, planId));
        expect(plans.endPlan(new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andAnswer(during).once();
        replay(plans);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    @DisplayName("a second release behind an end that blocks is refused when a landing outlasts its own 600 s")
    void secondReleaseWaitsNoLongerThanItsBound(boolean interrupt) {
        interrupted = interrupt;
        var release = release(journalSink());
        var kept = new AtomicBoolean();
        var second = new FutureTask<>(() -> {
            var outcome = release.release(act);
            kept.set(Thread.interrupted());
            return outcome;
        });
        var refused = new AtomicReference<ProjectRelease.Outcome>();
        blocksInTheEndOfThePlan(() -> {
            enrolments.enrol(enrolment(), true);
            landings.add(landing(projectId));
            Thread.ofPlatform().start(second);
            try {
                refused.set(second.get(10, TimeUnit.SECONDS));
            } catch (TimeoutException _) {
                // the assertion below names the missing answer
            }
            return ScopeEnd.Result.ended();
        });
        replay(runs);

        var first = release.release(act);

        assertAll("two releases with an enrolment and a landing between them",
                () -> assertEquals(new LandingPending(landings.getFirst()), refused.get(),
                        "the second is refused beside the end"),
                () -> assertEquals(interrupt, kept.get(), "an interrupt is kept for the caller"),
                () -> assertEquals(new Released(at, true, List.of(
                        new NotEnded("project", projectId, "enrolled_again"))), first, "the first names the enrolment"),
                () -> assertNull(stored().releasedAt(), "the second recorded no release"));
    }

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    @DisplayName("a second release waits on behind the ends of the first when no landing runs at its bound")
    void secondReleaseWaitsForTheEnds() throws Exception {
        var release = release(journalSink());
        var second = new FutureTask<>(() -> release.release(act));
        var pauses = new CountDownLatch(601);
        onPause = pauses::countDown;
        blocksInTheEndOfThePlan(() -> {
            Thread.ofPlatform().start(second);
            assertTrue(pauses.await(10, TimeUnit.SECONDS), "the second release outlasts its 600 s");
            live.clear();
            return ScopeEnd.Result.ended();
        });
        runs(new SetupRunEndPort.EndResult.Ended(0));

        var first = release.release(act);
        var waited = second.get();

        assertAll("two releases without a landing",
                () -> assertEquals(new Released(at, true, List.of()), first, "the first ends the work"),
                () -> assertEquals(new Released(at, false, List.of()), waited, "the second finds it released"),
                () -> assertEquals(1, releasedReports().size(), "the release is reported once"));
    }

    @Test
    @DisplayName("an interrupt ends the wait as a refusal and stays set for the caller")
    void interruptedWait() {
        replay(plans, runs);
        landings.add(landing(projectId));
        ReportSink reports = createMock(ReportSink.class);
        replay(reports);
        interrupted = true;

        var outcome = release(reports).release(act);

        var kept = Thread.interrupted();
        assertAll(
                () -> assertInstanceOf(LandingPending.class, outcome, "the release is refused"),
                () -> assertTrue(kept, "the interrupt is kept for the caller"),
                () -> assertNull(stored().releasedAt(), "no release is recorded"));
    }

    @Test
    @DisplayName("a stop during the wait leaves an ordinary project: nothing recorded, ended or resumed")
    void stopDuringTheWait() {
        replay(plans, runs);
        landings.add(landing(projectId));
        onPause = () -> {
            throw new InternalError("the process stops in the wait");
        };
        var stopped = release(journalSink());
        assertThrows(InternalError.class, () -> stopped.release(act), "the release stops in the wait");

        var resumed = release(journalSink()).resume();

        assertAll("the project after the stop",
                () -> assertEquals(Optional.empty(), resumed, "there is nothing to resume"),
                () -> assertNull(stored().releasedAt(), "the project is not released"),
                () -> assertEquals(Decision.ADMITTED, gate.decide(stored()), "the project admits starts"));
        verify(plans, runs);
    }

    @Test
    @DisplayName("a stop after the record resumes to the same end state, with the reason of the act")
    void stopAfterTheRecord() {
        live.add(new Item(Kind.PLAN, planId));
        var end = new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null);
        expect(plans.endPlan(end)).andThrow(new InternalError("the process stops at the first end"));
        expect(plans.endPlan(end)).andAnswer(() -> {
            live.clear();
            return ScopeEnd.Result.ended();
        });
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        var stopped = release(journalSink());
        assertThrows(InternalError.class, () -> stopped.release(act), "the release stops after the record");
        var reportedBefore = releasedReports().size();

        var resumed = release(journalSink()).resume();
        var again = release(journalSink()).resume();

        assertAll("the resumed release",
                () -> assertEquals(0, reportedBefore, "a release with an open end is not reported"),
                () -> assertEquals(Optional.of(new Released(at, false, List.of())), resumed, "the rest of the ends is made up"),
                () -> assertEquals(at, stored().releasedAt(), "the instant is the one of the act"),
                () -> assertEquals(1, releasedReports().size(), "the release is reported once"),
                () -> assertEquals(Optional.empty(), again, "a finished release is not resumed"));
        verify(plans);
    }

    @Test
    @DisplayName("a stop behind the end of a plan asks for that plan again, although it lives no more")
    void stopBehindAnEnd() {
        live.add(new Item(Kind.PLAN, planId));
        var end = new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null);
        expect(plans.endPlan(end)).andAnswer(() -> {
            live.clear();
            throw new InternalError("the process stops behind the commit of the end");
        });
        expect(plans.endPlan(end)).andReturn(ScopeEnd.Result.ended());
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        var stopped = release(journalSink());
        assertThrows(InternalError.class, () -> stopped.release(act), "the release stops behind an end");
        var open = projectStore.openRelease().orElseThrow();

        var resumed = release(journalSink()).resume();

        assertAll("the release resumed behind an end",
                () -> assertEquals(List.of(new Ending(ReleaseRecord.Kind.PLAN, planId)), open.ending(),
                        "the record names the plan"),
                () -> assertEquals(Optional.of(new Released(at, false, List.of())), resumed,
                        "nothing of the project is left"),
                () -> assertEquals(1, releasedReports().size(), "the release is reported once"));
        verify(plans);
    }

    @Test
    @DisplayName("ends a plan that a creation commits while the entries are deleted, and an entry written meanwhile")
    void endsWhatAppearsBehindThePlans() {
        var straggler = planId + "-late";
        expect(plans.endPlan(new PlanEnd(straggler, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andAnswer(() -> {
                    live.clear();
                    createEntry("ent-0000000000000002");
                    return ScopeEnd.Result.ended();
                }).once();
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        createEntry("ent-0000000000000001");
        onEntryChatEnd = entryId -> {
            if ("ent-0000000000000001".equals(entryId) && deletedEntries.add(entryId)) {
                live.add(new Item(Kind.PLAN, straggler));
            }
        };

        var outcome = release(journalSink()).release(act);

        assertAll("the late work",
                () -> assertEquals(new Released(at, true, List.of()), outcome, "nothing of the project is left"),
                () -> assertTrue(new PendingEntryStore(JournalScope.workspace(base, projectId)).entryIds().isEmpty(),
                        "no entry of the project is left"));
        verify(plans);
    }

    @Test
    @DisplayName("a plan whose end fails does not keep the others, and leaves the release open")
    void aFailingEndKeepsNoOther() {
        var other = planId + "-2";
        live.add(new Item(Kind.PLAN, planId));
        live.add(new Item(Kind.PLAN, other));
        expect(plans.endPlan(new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andThrow(new IllegalStateException("target_exists"));
        expect(plans.endPlan(new PlanEnd(other, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andReturn(ScopeEnd.Result.ended());
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));

        var outcome = release(journalSink()).release(act);

        assertAll("the release beside a failing end",
                () -> assertEquals(new Released(at, true, List.of(new NotEnded("plan", planId, "target_exists"))),
                        outcome, "the plan that failed is named"),
                () -> assertEquals(List.of(new Ending(ReleaseRecord.Kind.PLAN, planId)),
                        projectStore.openRelease().orElseThrow().ending(),
                        "the release stays open for the failed plan alone"),
                () -> assertTrue(releasedReports().isEmpty(), "the release is not reported"));
        verify(plans);
    }

    @Test
    @DisplayName("an enrolment written while the ends run ends the release: nothing further is ended or reported")
    void stopsBehindANewEnrolment() {
        var during = new ArrayList<Decision>();
        live.add(new Item(Kind.PLAN, planId));
        live.add(new Item(Kind.PLAN, planId + "-2"));
        expect(plans.endPlan(new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andAnswer(() -> {
                    during.add(gate.decide(stored()));
                    enrolments.enrol(enrolment(), true);
                    during.add(gate.decide(stored()));
                    return ScopeEnd.Result.ended();
                }).once();
        replay(plans, runs);

        var outcome = release(journalSink()).release(act);
        var resumed = release(journalSink()).resume();

        assertAll("the overtaken release",
                () -> assertEquals(new Released(at, true, List.of(
                                new NotEnded("project", projectId, "enrolled_again"))), outcome,
                        "the new enrolment is named as the reason"),
                () -> assertEquals(List.of(Decision.LIFECYCLE_CLOSED, Decision.ADMITTED), during,
                        "the enrolment opens the lifecycle beside the ends"),
                () -> assertEquals(Decision.ADMITTED, gate.decide(stored()), "the lifecycle is open again"),
                () -> assertEquals(Optional.empty(), resumed, "the release does not go on"),
                () -> assertTrue(releasedReports().isEmpty(), "no release is reported"));
        verify(plans, runs);
    }

    @Test
    @DisplayName("an enrolment written behind the last item keeps its own run, and the release is not reported")
    void stopsBeforeTheRunOfANewEnrolment() {
        live.add(new Item(Kind.PLAN, planId));
        expect(plans.endPlan(new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andAnswer(() -> {
                    live.clear();
                    enrolments.enrol(enrolment(), true);
                    return ScopeEnd.Result.ended();
                }).once();
        replay(plans, runs);

        var outcome = release(journalSink()).release(act);

        assertAll("the release overtaken behind its last item",
                () -> assertEquals(new Released(at, true, List.of(
                        new NotEnded("project", projectId, "enrolled_again"))), outcome, "the reason is the enrolment"),
                () -> assertTrue(releasedReports().isEmpty(), "no release is reported"));
        verify(plans, runs);
    }

    @Test
    @DisplayName("an enrolment written while the run ends leaves the release unreported")
    void stopsBeforeTheReportOfANewEnrolment() {
        replay(plans);
        expect(runs.end(run())).andAnswer(() -> {
            enrolments.enrol(enrolment(), true);
            return new SetupRunEndPort.EndResult.Ended(1);
        });
        replay(runs);

        var outcome = release(journalSink()).release(act);

        assertAll("the release overtaken behind the run",
                () -> assertEquals(new Released(at, true, List.of(
                        new NotEnded("project", projectId, "enrolled_again"))), outcome, "the reason is the enrolment"),
                () -> assertTrue(releasedReports().isEmpty(), "no release is reported"));
        verify(runs);
    }

    @Test
    @DisplayName("a listing of the live work that fails is named, and the entries are ended all the same")
    void aFailingLiveListingKeepsNoEntry() {
        createEntry("ent-0000000000000001");
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        liveFailure = new IllegalStateException("status.json cannot be read");

        var outcome = release(journalSink()).release(act);

        assertAll("the release beside the failing listing",
                () -> assertEquals(new Released(at, true, List.of(
                                new NotEnded("live_work", projectId, "status.json cannot be read"))), outcome,
                        "the listing is named once"),
                () -> assertTrue(new PendingEntryStore(JournalScope.workspace(base, projectId)).entryIds().isEmpty(),
                        "the entry is deleted all the same"),
                () -> assertTrue(projectStore.openRelease().isPresent(), "the release stays open"));
    }

    @Test
    @DisplayName("a directory of entries that cannot be listed is named, and the plans are ended all the same")
    void aFailingEntryListingKeepsNoPlan() throws Exception {
        var entries = JournalScope.workspace(base, projectId).resolve(PendingEntryStore.DIRECTORY);
        Files.deleteIfExists(entries);
        Files.writeString(entries, "no directory");
        live.add(new Item(Kind.PLAN, planId));
        expect(plans.endPlan(new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null)))
                .andReturn(ScopeEnd.Result.ended()).once();
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));

        var outcome = assertInstanceOf(Released.class, release(journalSink()).release(act), "the project is released");

        assertAll("the release beside the failing listing",
                () -> assertEquals(List.of("entries"), outcome.left().stream().map(NotEnded::subject).toList(),
                        "the listing is named once"),
                () -> assertTrue(projectStore.openRelease().isPresent(), "the release stays open"));
        verify(plans);
    }

    @Test
    @DisplayName("a report a stopped writer left owed is written by the resume, and not a second time")
    void owedReportIsNotRepeated() {
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        var sink = journalSink();
        var stopped = release((kind, from, subject, body, detail) -> {
            sink.report(kind, from, subject, body, detail);
            leaveOwed();
            throw new InternalError("the process stops before the journal has the report");
        });
        assertThrows(InternalError.class, () -> stopped.release(act), "the release stops in its report");

        release(journalSink()).resume();

        assertEquals(1, releasedReports().size(), "the journal has the owed report alone");
    }

    @Test
    @DisplayName("the report of an earlier release does not stand for this one, although the clock was set back")
    void anotherReleasesReportDoesNotCount() {
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        journalSink().report(ReportKind.PROJECT_RELEASED, ReportFrom.project(projectId),
                Map.of("project_id", projectId), Map.of("reason", anotherReason()),
                ReportKind.PROJECT_RELEASED.detailPath(null));
        var stopped = release((_, _, _, _, _) -> {
            throw new InternalError("the process stops before it reports");
        });
        assertThrows(InternalError.class, () -> stopped.release(act), "the release stops before its report");

        release(journalSink()).resume();

        assertEquals(List.of(Map.of("reason", act.reason())), releasedReports().stream().skip(1)
                .map(report -> report.body().args()).toList(), "the resume reports this release");
    }

    /** Puts the journal's one report where a write stopped behind its intent leaves it; the name is the contract. */
    private void leaveOwed() {
        try {
            Files.move(journal.file(), journal.file().resolveSibling("reports.jsonl.report-intent"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("a stop between the report and the close of the release does not report it twice")
    void stopAfterTheReport() {
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        var sink = journalSink();
        var stopped = release((kind, from, subject, body, detail) -> {
            sink.report(kind, from, subject, body, detail);
            throw new InternalError("the process stops behind the report");
        });
        assertThrows(InternalError.class, () -> stopped.release(act), "the release stops behind its report");
        var open = projectStore.openRelease();

        var resumed = release(journalSink()).resume();

        assertAll("the release resumed behind its report",
                () -> assertTrue(open.isPresent(), "control: the release was still open"),
                () -> assertTrue(resumed.isPresent(), "the open release is resumed"),
                () -> assertEquals(1, releasedReports().size(), "the report is not repeated"),
                () -> assertEquals(Optional.empty(), projectStore.openRelease(), "the release is closed"));
    }

    @Test
    @DisplayName("a second release of a released project changes nothing and reports nothing")
    void secondReleaseChangesNothing() {
        endsThePlan();
        runs(new SetupRunEndPort.EndResult.Ended(0));
        var release = release(journalSink());
        release.release(act);
        var enrolment = stored();
        events.clear();
        // a landing in flight shows that the second release does not even wait
        landings.add(landing(projectId));

        var second = release.release(new ReleaseAct(anotherReason(), Channel.CLI, null));

        assertAll("the second release",
                () -> assertEquals(new Released(at, false, List.of()), second, "it answers the first release"),
                () -> assertEquals(enrolment, stored(), "the enrolment stays as it is"),
                () -> assertTrue(events.isEmpty(), "no audit record is written"),
                () -> assertEquals(1, releasedReports().size(), "nothing is reported again"));
        verify(plans);
    }

    @Test
    @DisplayName("names what did not end, stays open and unreported, and is finished by the next call")
    void staysOpenForWhatIsLeft() {
        replay(plans);
        expect(runs.end(run())).andReturn(new SetupRunEndPort.EndResult.Refused("busy"));
        expect(runs.end(run())).andReturn(new SetupRunEndPort.EndResult.Ended(1));
        replay(runs);
        var release = release(journalSink());

        var first = release.release(act);
        var reportedFirst = releasedReports().size();
        var open = projectStore.openRelease();
        var second = release.release(new ReleaseAct(anotherReason(), Channel.CLI, null));

        assertAll("the release with something left",
                () -> assertEquals(new Released(at, true, List.of(new NotEnded("setup_run", projectId, "busy"))),
                        first, "the run that goes on is named"),
                () -> assertEquals(0, reportedFirst, "an incomplete release is not reported"),
                () -> assertEquals(Optional.of(act.at(at)), open, "the release stays open"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.RELEASE_INCOMPLETE.resolveIdentifierString()),
                () -> assertEquals(new Released(at, false, List.of()), second, "the next call finishes it"),
                () -> assertEquals(Map.of("reason", act.reason()), releasedReports().getFirst().body().args(),
                        "with the reason the release was recorded with"));
        verify(runs);
    }

    @Test
    @DisplayName("discards the record of a release that was never recorded in the enrolment")
    void discardsAStaleRecord() {
        replay(plans, runs);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(projectStore.lockKey());
            projectStore.openRelease(transaction, act.at(at));
        }

        var resumed = release(journalSink()).resume();

        assertAll("the stale record",
                () -> assertEquals(Optional.empty(), resumed, "there is no release to resume"),
                () -> assertEquals(Optional.empty(), projectStore.openRelease(), "the record is discarded"),
                () -> assertNull(stored().releasedAt(), "the project stays enrolled"));
        verify(plans, runs);
    }

    /** A release of two plans that stops behind the commit of the first end. */
    private void expectAStopBehindTheFirstEnd() {
        live.add(new Item(Kind.PLAN, planId));
        live.add(new Item(Kind.PLAN, planId + "-2"));
        expect(plans.endPlan(planEnd())).andAnswer(() -> {
            live.removeFirst();
            throw new InternalError("the process stops behind the commit of the end");
        });
    }

    private PlanEnd planEnd() {
        return new PlanEnd(planId, Outcome.RELEASED, act.reason(), Channel.CLI, null);
    }

    private void stopAndEnrolAgain() {
        var stopped = release(journalSink());
        assertThrows(InternalError.class, () -> stopped.release(act), "the release stops behind an end");
        enrolments.enrol(enrolment(), true);
    }

    @Test
    @DisplayName("a project enrolled again behind a stop: what follows an end is made up, and no living plan is ended")
    void makesUpAnEndUnderANewEnrolment() {
        expectAStopBehindTheFirstEnd();
        expect(plans.endPlan(planEnd())).andReturn(ScopeEnd.Result.ended());
        replay(plans, runs);
        stopAndEnrolAgain();

        var resumed = release(journalSink()).resume();

        assertAll("the overtaken release at the next start",
                () -> assertEquals(Optional.empty(), resumed, "the release does not go on"),
                () -> assertEquals(Optional.empty(), projectStore.openRelease(), "nothing is owed any more"),
                () -> assertNull(stored().releasedAt(), "the project stays enrolled"),
                () -> assertTrue(releasedReports().isEmpty(), "no release is reported"));
        verify(plans, runs);
    }

    @Test
    @DisplayName("what cannot be made up under a new enrolment stays owed, and the next release takes it along")
    void theNextReleaseTakesTheOwedEndAlong() {
        expectAStopBehindTheFirstEnd();
        var failure = "the task queue cannot be read";
        expect(plans.endPlan(planEnd())).andThrow(new IllegalStateException(failure)).times(2);
        var owed = new ArrayList<ReleaseRecord>();
        expect(plans.endPlan(planEnd())).andAnswer(() -> {
            owed.add(projectStore.openRelease().orElseThrow());
            return ScopeEnd.Result.ended();
        });
        replay(plans);
        runs(new SetupRunEndPort.EndResult.Ended(0));
        stopAndEnrolAgain();

        var resumed = release(journalSink()).resume();
        var kept = projectStore.openRelease().orElseThrow();
        live.clear();
        var outcome = release(journalSink()).release(act);

        var plan = List.of(new Ending(ReleaseRecord.Kind.PLAN, planId));
        assertAll("the owed end of an overtaken release",
                () -> assertEquals(Optional.empty(), resumed, "the release does not go on"),
                () -> assertEquals(plan, kept.ending(), "the ended plan alone stays owed"),
                () -> assertEquals(plan, owed.getFirst().ending(), "the next release names the plan"),
                () -> assertEquals(new Released(at, true, List.of()), outcome, "the next release is complete"),
                () -> assertEquals(Optional.empty(), projectStore.openRelease(), "nothing is owed any more"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, failure));
        verify(plans);
    }

    @Test
    @DisplayName("without a listing of the living work nothing is made up under a new enrolment, and all stays owed")
    void keepsTheOwedEndsWithoutAListing() {
        expectAStopBehindTheFirstEnd();
        replay(plans, runs);
        stopAndEnrolAgain();
        liveFailure = new IllegalStateException("status.json cannot be read");

        var resumed = release(journalSink()).resume();

        assertAll("the overtaken release beside the failing listing",
                () -> assertEquals(Optional.empty(), resumed, "the release does not go on"),
                () -> assertEquals(List.of(new Ending(ReleaseRecord.Kind.PLAN, planId),
                                new Ending(ReleaseRecord.Kind.PLAN, planId + "-2")),
                        projectStore.openRelease().orElseThrow().ending(), "both plans stay owed"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.RELEASE_INCOMPLETE.resolveIdentifierString()));
        verify(plans, runs);
    }

    @Test
    @DisplayName("the release makes no other call: the ports of an empty project stay silent but for the run")
    void emptyProject() {
        replay(plans);
        expect(runs.end(anyObject())).andReturn(new SetupRunEndPort.EndResult.Ended(0)).once();
        replay(runs);

        var outcome = release(journalSink()).release(act);

        assertEquals(new Released(at, true, List.of()), outcome, "an empty project is released");
        verify(plans, runs);
    }
}
