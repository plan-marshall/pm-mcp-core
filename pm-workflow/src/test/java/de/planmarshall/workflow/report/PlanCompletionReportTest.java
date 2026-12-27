/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.FixBalance.Size;
import de.planmarshall.core.findings.FixDiffReader;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedgerCodec;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.PlanFixBalance;
import de.planmarshall.core.store.PlanHistoryCodec;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReferencesCodec;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.testing.generators.OwnCallGenerator;
import de.planmarshall.workflow.finalize.ChangeMap;
import de.planmarshall.workflow.finalize.ChangeMapDelta;
import de.planmarshall.workflow.finalize.ChangeSize;
import de.planmarshall.workflow.finalize.OwnCallsSection.Listed;
import de.planmarshall.workflow.plan.PlanTime;
import de.planmarshall.workflow.plan.PlanTime.ReasonTime;
import de.planmarshall.workflow.plan.StateWaits.StateWait;
import de.planmarshall.workflow.plan.TimeGroup;
import de.planmarshall.workflow.report.CompletionSections.Decision;
import de.planmarshall.workflow.report.CompletionSections.Deliverables;
import de.planmarshall.workflow.report.CompletionSections.PullRequest;
import de.planmarshall.workflow.report.CompletionSections.Replanning;
import de.planmarshall.workflow.report.PlanCompletionReport.CompletionSection;
import de.planmarshall.workflow.report.PlanCompletionReport.Outcome;

/**
 * The completion report of an ended plan (PM-WF-13, Runtime &amp; Interaction Model § Completion Report): a view built
 * read-only from the plan's archive entry and its records. Each of the eight outcomes yields its report with its
 * reason; the port-read sections and the fix-balance seam show their content from an EasyMock-filled port and are
 * shown as not built while nothing stands behind them; an archived plan yields the same report as when it ended; an
 * unended plan is refused with its state; a deleted plan answers its tombstone; and the split of the plan's time, with the
 * pause as one of its groups, comes from the metrics {@code wait} rows and is never a zero without one.
 * <p>
 * The status members, the phases, the tombstone and the history's event names are contract literals of the store
 * schemas; the ids, the state and the texts are generated or fixture values.
 */
@EnableGeneratorController
@DisplayName("Plan completion report")
class PlanCompletionReportTest {

    private static final Instant CREATED = Instant.parse("2026-12-04T08:00:00Z");

    private static final Instant ENDED = CREATED.plus(Duration.ofHours(2));

    private static final String STATE = "finalize.archived";

    private static final String TOMBSTONE = "{\"format_version\":1,\"plan_id\":\"%s\",\"title\":\"t\","
            + "\"outcome\":\"merged\",\"ended_at\":\"%s\",\"deleted_at\":\"%s\","
            + "\"job_id\":\"l-0123456789abcdef\"}";

    private static final String BASE = "0".repeat(40);
    private static final String FIX = "1".repeat(40);
    private static final String HEAD = "f".repeat(40);
    private static final RemediationRound FIX_ROUND = new RemediationRound(RemediationClass.CI_FAILURE, 1);

    @TempDir
    Path base;

    private ProjectStore store;

    @BeforeEach
    void createStore() {
        store = new ProjectStore(base, identifier("project"));
    }

    @Nested
    @DisplayName("An ended plan")
    class EndedPlan {

        @ParameterizedTest
        @EnumSource(Outcome.Value.class)
        @DisplayName("yields its report with its outcome and the reason the history states")
        void eachOutcomeYieldsItsReport(Outcome.Value value) {
            var planId = identifier("plan");
            writePlan(planId, phaseOf(value), value.wireName(), value.wireName(), List.of());

            var built = built(read(planId));

            assertAll("the outcome",
                    () -> assertEquals(planId, built.planId(), "the report names its plan"),
                    () -> assertSame(value, built.outcome().value(), "the outcome is the one the plan ended with"),
                    () -> assertEquals(value.wireName(), built.outcome().reason(),
                            "the reason is the one the history states"));
        }

        @Test
        @DisplayName("carries the duration from the creation to the end instant")
        void carriesTheDuration() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of());

            var built = built(read(planId));

            assertAll("the duration",
                    () -> assertEquals(Duration.ofHours(2), built.duration(),
                            "the duration runs from the creation to the end"),
                    () -> assertEquals(Duration.ofHours(2), built.tokens().wallTime(),
                            "the tokens section carries the same wall time"));
        }

        @Test
        @DisplayName("shows deliverables, pull request, re-planning and decisions from their ports, not built without one")
        void sectionsFromPortsAndNotBuilt() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of());
            var deliverables = new CompletionSections.Deliverables(2, 3, null);
            var pullRequest = new CompletionSections.PullRequest("#" + Generators.integers(1, 999).next(),
                    new ChangeSize("a".repeat(40), 4, 40, 2), 1);
            var replanning = List.of(new CompletionSections.Replanning(
                    "RP-" + Generators.integers(1, 99).next(), prose(), prose()));
            var decisions = List.of(new CompletionSections.Decision(
                    "D-" + Generators.integers(1, 99).next(), prose(), prose()));

            var wired = built(read(planId, wiredSections(deliverables, pullRequest, replanning, decisions)));
            var unwired = built(read(planId));

            assertAll("the port-read sections",
                    () -> assertEquals(new CompletionSection.Built<>(deliverables), wired.deliverables(),
                            "the deliverables come from their port"),
                    () -> assertEquals(new CompletionSection.Built<>(pullRequest), wired.pullRequest(),
                            "the pull request comes from its port"),
                    () -> assertEquals(new CompletionSection.Built<>(replanning), wired.replanning(),
                            "the re-planning records come from their port"),
                    () -> assertEquals(new CompletionSection.Built<>(decisions), wired.decisions(),
                            "the decisions come from their port"),
                    () -> assertEquals(notBuilt(), unwired.deliverables(),
                            "an unwired deliverables port is not built"),
                    () -> assertEquals(notBuilt(), unwired.pullRequest(),
                            "an unwired pull request port is not built"),
                    () -> assertEquals(notBuilt(), unwired.replanning(),
                            "an unwired re-planning port is not built"),
                    () -> assertEquals(notBuilt(), unwired.decisions(),
                            "an unwired decisions port is not built"));
        }

        @Test
        @DisplayName("carries the own calls, shortcuts first, and the change map, or says not built without a reader")
        void ownCallsAndChangeMap() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of());
            var design = new Listed("TASK-001", new OwnCall.Recorded("D-0001", OwnCallGenerator.design().build()));
            var shortcut = new Listed("TASK-002",
                    new OwnCall.Recorded("D-0002", OwnCallGenerator.shortcut("pkg/__init__.py").build()));
            var later = new Listed("TASK-002", new OwnCall.Recorded("D-0003", OwnCallGenerator.design().build()));
            var map = new ChangeMap(ChangeMap.State.INDETERMINATE,
                    ChangeMapDelta.withoutTrees(ChangeMapDelta.ThirdParty.unchanged()),
                    ChangeMap.Reach.builder().notComputed("no map").touched(List.of()).dependents(List.of()).build(),
                    List.of(), "the footprint is not measured", null);
            CompletionSections.OwnCallsReader ownCalls = createMock(CompletionSections.OwnCallsReader.class);
            expect(ownCalls.read(anyObject(Path.class))).andReturn(List.of(later, design, shortcut));
            CompletionSections.ChangeMapReader changeMap = createMock(CompletionSections.ChangeMapReader.class);
            expect(changeMap.read(anyObject(Path.class))).andReturn(map);
            replay(ownCalls, changeMap);

            var wired = built(read(planId,
                    CompletionSections.builder().ownCalls(ownCalls).changeMap(changeMap).build()));
            var unwired = built(read(planId));

            assertAll("the own calls and the change map",
                    () -> assertEquals(new CompletionSection.Built<>(List.of(shortcut, design, later)),
                            wired.ownCalls(), "the three own calls stand shortcuts first"),
                    () -> assertEquals(new CompletionSection.Built<>(map), wired.changeMap(),
                            "the change map comes from its port"),
                    () -> assertEquals(notBuilt(), wired.decisions(), "the own calls are no decisions"),
                    () -> assertEquals(notBuilt(), unwired.ownCalls(), "own calls without a reader are not built"),
                    () -> assertEquals(notBuilt(), unwired.changeMap(), "a map without a reader is not built"));
        }

        @Test
        @DisplayName("shows the fix balance its reader derives from the plan's stores, or as not built without one")
        void fixBalanceFromTheStores() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of());
            writeFix(planId);
            var withoutFix = identifier("plan");
            writePlan(withoutFix, "completed", "merged", "merged", List.of());

            var wired = built(read(planId, fixBalanceSections()));
            var noFix = built(read(withoutFix, fixBalanceSections()));
            var unwired = built(read(planId));

            assertAll("the fix balance",
                    () -> assertEquals(List.of(FixBalance.Round.builder().remediation(FIX_ROUND).commitSha(FIX)
                                    .findingsIntroduced(0).size(new Size(12, 3)).build()), balance(wired).rounds(),
                            "the round of the fix is a row, its count unknown"),
                    () -> assertEquals(new Size(40, 5), balance(wired).sizeAtLanding(),
                            "the size at the landing is the capture's"),
                    () -> assertEquals(List.of(), balance(noFix).rounds(), "a plan without a fix has no row"),
                    () -> assertEquals(notBuilt(), unwired.fixBalance(),
                            "a seam with nothing behind it is not built"));
        }

        @Test
        @DisplayName("carries where the time went, and a sleep inside two overlapping waits counts once")
        void carriesWhereTheTimeWent() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged",
                    List.of(waitRow(WaitReason.CI, 0, 2_000), waitRow(WaitReason.ASLEEP, 2_000, 1_000),
                            waitRow(WaitReason.CI, 3_000, 4_000),
                            waitRow(WaitReason.PROVIDER_RATE_LIMIT, 1_000, 1_000),
                            waitRow(WaitReason.ASLEEP, 2_000, 1_000),
                            waitRow(WaitReason.PROVIDER_RATE_LIMIT, 3_000, 500)));

            var time = time(built(read(planId)));

            assertAll("where the time went",
                    () -> assertEquals(Duration.ofHours(2), time.span().total(),
                            "the span runs from the creation to the end"),
                    () -> assertTrue(time.current().isEmpty(), "an ended plan has no open wait"),
                    () -> assertEquals(Duration.ofMillis(1_000), time.split().time(TimeGroup.ASLEEP),
                            "the sleep both waits contain counts once"),
                    () -> assertEquals(Duration.ofMillis(6_000), time.split().time(TimeGroup.EXTERNAL),
                            "the overlapping external waits count once"),
                    () -> assertEquals(Duration.ofHours(2).minusMillis(7_000), time.split().time(TimeGroup.RUNTIME),
                            "the rest of the span is the runtime's"),
                    () -> assertTrue(time.reasons().contains(
                                    new ReasonTime(WaitReason.ASLEEP, Duration.ofMillis(1_000), 1)),
                            "the sleep is one wait in the sum per reason"));
        }

        @Test
        @DisplayName("a sleep inside two overlapping pauses is taken off the pause once")
        void overlappingWaitsShareOneSleep() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged",
                    List.of(waitRow(WaitReason.PAUSED, 0, 2_000), waitRow(WaitReason.ASLEEP, 2_000, 1_000),
                            waitRow(WaitReason.PAUSED, 3_000, 1_000), waitRow(WaitReason.CI, 0, 2_000),
                            waitRow(WaitReason.ASLEEP, 2_000, 1_000), waitRow(WaitReason.CI, 3_000, 1_000)));

            var built = built(read(planId));

            assertAll("the pause",
                    () -> assertEquals(new CompletionSection.Built<>(Duration.ofMillis(3_000)), built.pause(),
                            "the pause is the time the operator held the plan"),
                    () -> assertEquals(new CompletionSection.Built<>(time(built).split().time(TimeGroup.PAUSED)),
                            built.pause(), "the pause is the group of the split"));
        }

        @Test
        @DisplayName("ends at the entry of the terminal phase, not at a later write of the status")
        void endsWithTheTerminalPhase() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of(waitRow(WaitReason.CI, 0, 500)));
            writeStatus(planId, "completed", "merged", "merged", ENDED.plusSeconds(30));

            var built = built(read(planId));

            assertAll("the end instant",
                    () -> assertEquals(Duration.ofHours(2), built.duration(), "a later write does not lengthen it"),
                    () -> assertEquals(ENDED, time(built).span().endedAt(), "the span ends with the phase"));
        }

        @Test
        @DisplayName("a sleep span inside a wait is no pause of the operator")
        void sleepIsNoPause() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of(waitRow(WaitReason.CI, 0, 2_000)));
            var spans = List.of(new SleepSpan(CREATED.plusMillis(500), Duration.ofMillis(800),
                    CREATED.plusMillis(2_000)));

            var sliced = built(read(planId, CompletionSections.unwired(), spans));

            assertEquals(new CompletionSection.Built<>(Duration.ZERO), sliced.pause(),
                    "the sleep span inside a CI wait is no pause");
        }

        @Test
        @DisplayName("shows the pause the wait rows sum to, and as not built without a wait row")
        void pauseFromWaitRows() {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged",
                    List.of(waitRow(WaitReason.PAUSED, 0, 1_000), waitRow(WaitReason.PAUSED, 5_000, 2_000),
                            waitRow(WaitReason.CI, 8_000, 500)));
            var withoutWaits = identifier("plan");
            writePlan(withoutWaits, "completed", "merged", "merged", List.of());

            var held = built(read(planId));
            var notBuilt = built(read(withoutWaits));

            assertAll("the pause",
                    () -> assertEquals(new CompletionSection.Built<>(Duration.ofMillis(3_000)), held.pause(),
                            "the pause is the sum of the paused wait rows"),
                    () -> assertEquals(new CompletionSection.NotBuilt<>(PlanCompletionReport.NO_WAIT_ROW),
                            notBuilt.pause(), "a plan without a wait row reports the pause as not built"),
                    () -> assertEquals(new CompletionSection.NotBuilt<>(PlanCompletionReport.NO_WAIT_ROW),
                            notBuilt.time(), "a plan without a wait row has no split"));
        }
    }

    @Nested
    @DisplayName("The plan's location")
    class Location {

        @Test
        @DisplayName("an archived plan yields the same report as when it ended")
        void archivedPlanYieldsTheSameReport() throws Exception {
            var planId = identifier("plan");
            writePlan(planId, "completed", "returned", "returned", List.of(waitRow(WaitReason.PAUSED, 0, 1_000)));
            var live = read(planId);

            var archive = store.directory(ProjectStore.Directory.ARCHIVE);
            Files.createDirectories(archive);
            Files.move(store.directory(ProjectStore.Directory.PLANS).resolve(planId), archive.resolve(planId));

            assertEquals(live, read(planId), "the archived plan yields the same report as when it ended");
        }

        @Test
        @DisplayName("an archived plan yields the same fix balance as when it ended")
        void archivedPlanYieldsTheSameFixBalance() throws Exception {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of());
            writeFix(planId);
            var live = built(read(planId, fixBalanceSections()));

            var archive = store.directory(ProjectStore.Directory.ARCHIVE);
            Files.createDirectories(archive);
            Files.move(store.directory(ProjectStore.Directory.PLANS).resolve(planId), archive.resolve(planId));

            var archived = built(read(planId, fixBalanceSections()));
            assertAll("the archived balance",
                    () -> assertEquals(1, balance(archived).rounds().size(), "the archived plan has the row of its fix"),
                    () -> assertEquals(live.fixBalance(), archived.fixBalance(),
                            "the archived plan shows the same section"));
        }

        @Test
        @DisplayName("an unended plan is refused with its phase and state")
        void unendedPlanIsRefused() {
            var planId = identifier("plan");
            writeStatus(planId, "phase-5-execute", null, null);

            var refused = assertInstanceOf(PlanCompletionReport.NotEnded.class, read(planId),
                    "a plan that has not ended is refused");

            assertAll("the refusal",
                    () -> assertEquals("phase-5-execute", refused.phase(), "the refusal names the phase"),
                    () -> assertEquals(STATE, refused.state(), "the refusal names the state"));
        }

        @Test
        @DisplayName("a plan the cleanup deleted answers its tombstone")
        void deletedPlanAnswersItsTombstone() throws Exception {
            var planId = identifier("plan");
            var deletedAt = ENDED.plusSeconds(86_400);
            var directory = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
            Files.createDirectories(directory);
            Files.writeString(directory.resolve(ReportLinks.TOMBSTONE),
                    TOMBSTONE.formatted(planId, ENDED, deletedAt), StandardCharsets.UTF_8);

            var deleted = assertInstanceOf(PlanCompletionReport.DeletedReport.class, read(planId),
                    "a deleted plan answers its tombstone");

            assertEquals(deletedAt, deleted.deletedAt(), "the tombstone answers the instant of the deletion");
        }

        @Test
        @DisplayName("a plan under both locations is refused as a fault")
        void faultyPlanIsRefused() throws Exception {
            var planId = identifier("plan");
            writePlan(planId, "completed", "merged", "merged", List.of());
            writeStatus(planId, "completed", "merged", "merged");
            var archived = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId).resolve("mcp");
            Files.createDirectories(archived);
            Files.copy(store.directory(ProjectStore.Directory.PLANS).resolve(planId).resolve("mcp/status.json"),
                    archived.resolve("status.json"));

            var refused = assertInstanceOf(PlanCompletionReport.Refused.class, read(planId),
                    "a plan under both locations is refused");

            assertSame(PlanCompletionReport.Refusal.FAULT, refused.reason(), "the refusal is the double presence");
        }

        @Test
        @DisplayName("a plan whose status cannot be read is refused as unreadable")
        void unreadablePlanIsRefused() throws Exception {
            var planId = identifier("plan");
            var directory = store.directory(ProjectStore.Directory.PLANS).resolve(planId).resolve("mcp");
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("status.json"), "{ not a status", StandardCharsets.UTF_8);

            var refused = assertInstanceOf(PlanCompletionReport.Refused.class, read(planId),
                    "a plan whose status cannot be read is refused");

            assertSame(PlanCompletionReport.Refusal.UNREADABLE, refused.reason(),
                    "the refusal is the unreadable status");
        }

        @Test
        @DisplayName("an absent plan is refused as absent")
        void absentPlanIsRefused() {
            var refused = assertInstanceOf(PlanCompletionReport.Refused.class, read(identifier("plan")),
                    "a plan that does not exist is refused");

            assertAll("the absence",
                    () -> assertSame(PlanCompletionReport.Refusal.ABSENT, refused.reason(),
                            "the refusal is the absence"),
                    () -> assertNull(refused.detail(), "an absent plan names no file"));
        }
    }

    /** @return the report of the plan, with no port wired */
    private PlanCompletionReport read(String planId) {
        return read(planId, CompletionSections.unwired());
    }

    /**
     * @param planId   the plan
     * @param sections the ports of the report
     * @return the report of the plan
     */
    private PlanCompletionReport read(String planId, CompletionSections sections) {
        return read(planId, sections, List.of());
    }

    /**
     * @param planId   the plan
     * @param sections the ports of the report
     * @param spans    the sleep spans the runtime observed
     * @return the report of the plan
     */
    private PlanCompletionReport read(String planId, CompletionSections sections, List<SleepSpan> spans) {
        return PlanCompletionReport.read(planId, new PlanLocation(store), sections,
                new TimeSources(spans, _ -> List.of(), _ -> _ -> StateWait.NONE));
    }

    /** @return where the time of the plan went, which the caller expects to be built */
    private static PlanTime time(PlanCompletionReport.Built report) {
        return assertInstanceOf(CompletionSection.Built.class, report.time(), "the split of the time is built")
                .content() instanceof PlanTime time ? time : fail("the section holds the plan's time");
    }

    /** @return the built report of the value, which the caller expects to be built */
    private static PlanCompletionReport.Built built(PlanCompletionReport report) {
        return assertInstanceOf(PlanCompletionReport.Built.class, report, "an ended plan yields its report");
    }

    /** @return the section of a report whose port stands behind nothing */
    private static CompletionSection<Object> notBuilt() {
        return new CompletionSection.NotBuilt<>(PlanCompletionReport.NOT_WIRED);
    }

    /**
     * @param deliverables the value of the deliverables port, or {@code null} for an unwired port
     * @param pullRequest  the value of the pull request port, or {@code null} for an unwired port
     * @param replanning   the value of the re-planning port, or {@code null} for an unwired port
     * @param decisions    the value of the decisions port, or {@code null} for an unwired port
     * @return the ports, each wired one an EasyMock double that answers its value
     */
    private static CompletionSections wiredSections(@Nullable Deliverables deliverables,
            @Nullable PullRequest pullRequest,
            @Nullable List<Replanning> replanning,
            @Nullable List<Decision> decisions) {
        var builder = CompletionSections.builder();
        if (deliverables != null) {
            CompletionSections.DeliverablesReader reader = createMock(CompletionSections.DeliverablesReader.class);
            expect(reader.read(anyObject(Path.class))).andReturn(deliverables);
            replay(reader);
            builder.deliverables(reader);
        }
        if (pullRequest != null) {
            CompletionSections.PullRequestReader reader = createMock(CompletionSections.PullRequestReader.class);
            expect(reader.read(anyObject(Path.class))).andReturn(pullRequest);
            replay(reader);
            builder.pullRequest(reader);
        }
        if (replanning != null) {
            CompletionSections.ReplanningReader reader = createMock(CompletionSections.ReplanningReader.class);
            expect(reader.read(anyObject(Path.class))).andReturn(replanning);
            replay(reader);
            builder.replanning(reader);
        }
        if (decisions != null) {
            CompletionSections.DecisionsReader reader = createMock(CompletionSections.DecisionsReader.class);
            expect(reader.read(anyObject(Path.class))).andReturn(decisions);
            replay(reader);
            builder.decisions(reader);
        }
        return builder.build();
    }

    /**
     * Writes a plan with a status, a history line that states its outcome and the given records, under
     * {@code plans/<plan_id>/}.
     *
     * @param planId  the plan
     * @param phase   the phase it ended in
     * @param outcome the outcome it ended with, or {@code null} while it runs
     * @param reason  the reason of the outcome, or {@code null} when the history states none
     * @param waits   the plan's {@code wait} rows
     */
    private void writePlan(String planId, String phase, @Nullable String outcome, @Nullable String reason,
            List<WaitRow> waits) {
        writeStatus(planId, phase, outcome, reason);
        writeMetrics(planId, waits);
    }

    /**
     * Writes the status and the history line of a plan under {@code plans/<plan_id>/}.
     *
     * @param planId  the plan
     * @param phase   the phase the plan is in
     * @param outcome the outcome it ended with, or {@code null} while it runs
     * @param reason  the reason of the outcome, or {@code null} when the history states none
     */
    private void writeStatus(String planId, String phase, @Nullable String outcome, @Nullable String reason) {
        writeStatus(planId, phase, outcome, reason, ENDED);
    }

    /**
     * Writes the status and the history line of a plan whose status was last written at the instant.
     *
     * @param planId    the plan
     * @param phase     the phase the plan is in
     * @param outcome   the outcome it ended with, or {@code null} while it runs
     * @param reason    the reason of the outcome, or {@code null} when the history states none
     * @param updatedAt the last write of the status
     */
    private void writeStatus(String planId, String phase, @Nullable String outcome, @Nullable String reason,
            Instant updatedAt) {
        var directory = store.directory(ProjectStore.Directory.PLANS).resolve(planId);
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase(phase)
                .state(STATE)
                .callStack(List.of())
                .loopBackIteration(0)
                .outlineLoopBacks(0)
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .createdAt(CREATED)
                .phaseEnteredAt(ENDED)
                .updatedAt(updatedAt)
                .outcome(outcome == null ? null : PlanOutcome.of(outcome).orElseThrow(
                        () -> new IllegalArgumentException("not a plan outcome: " + outcome)))
                .retained(Map.of())
                .build();
        write(directory.resolve("mcp/status.json"), WorkflowStatusCodec.write(status));
        if (outcome != null) {
            var line = new PlanHistoryLine(PlanHistoryLine.FORMAT_VERSION, 1, PlanHistoryLine.Event.LEFT, STATE,
                    List.of("finalize"), null, phase, outcome, reason, 1, ENDED);
            write(directory.resolve("mcp/history.jsonl"), withNewline(PlanHistoryCodec.write(line)));
        }
    }

    /**
     * Writes the metrics document of a plan under {@code plans/<plan_id>/metrics.json}.
     *
     * @param planId the plan
     * @param waits  the {@code wait} rows of the plan
     */
    private void writeMetrics(String planId, List<WaitRow> waits) {
        var directory = store.directory(ProjectStore.Directory.PLANS).resolve(planId);
        write(directory.resolve("metrics.json"),
                MetricsCodec.write(new MetricsCodec.Document(List.of(), List.of(), waits, List.of())));
    }

    /** @return the ports with the shipped reader of the fix balance over the plan's stores and a git double */
    private CompletionSections fixBalanceSections() {
        FixDiffReader git = createMock(FixDiffReader.class);
        expect(git.mergeBase(FIX, FIX)).andReturn(new Read<>(FIX)).anyTimes();
        expect(git.mergeBase(FIX, HEAD)).andReturn(new Read<>(FIX)).anyTimes();
        expect(git.mergeBase(BASE, HEAD)).andReturn(new Read<>(BASE)).anyTimes();
        expect(git.mergeBase(BASE, FIX + "^")).andReturn(new Read<>(BASE)).anyTimes();
        expect(git.diff(FIX + "^", FIX, List.of())).andReturn(changed(12, 3)).anyTimes();
        expect(git.diff(BASE, FIX + "^", List.of())).andReturn(changed(30, 2)).anyTimes();
        expect(git.diff(BASE, HEAD, List.of())).andReturn(changed(40, 5)).anyTimes();
        replay(git);
        return CompletionSections.builder().fixBalance(new PlanFixBalance(store, git, _ -> false)::read).build();
    }

    private static FixDiffReader.Answer<List<ChangedFile>> changed(int added, int removed) {
        return new Read<>(List.of(ChangedFile.builder().path("a.txt").changeKind(ChangeKind.MODIFIED).linesAdded(added)
                .linesRemoved(removed).build()));
    }

    private static FixBalance balance(PlanCompletionReport.Built report) {
        return assertInstanceOf(CompletionSection.Built.class, report.fixBalance(), "the fix balance is built")
                .content() instanceof FixBalance balance ? balance : fail("the section holds a fix balance");
    }

    /** Writes the change ledger with one fix commit and the capture of the landing. */
    private void writeFix(String planId) {
        var directory = store.directory(ProjectStore.Directory.PLANS).resolve(planId);
        write(directory.resolve("change-ledger.jsonl"), withNewline(ChangeLedgerCodec.write(ChangeLedgerRecord.builder()
                .kind(ChangeLedgerRecord.Kind.COMMIT).worktreeSha("a".repeat(64))
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).commitSha(FIX)
                .changedPaths(List.of("a.txt")).changeOrigin(ChangeLedgerRecord.ChangeOrigin.REMEDIATION_FIX)
                .remediation(FIX_ROUND).recordedAt(CREATED).build())));
        write(directory.resolve("references.json"), ReferencesCodec.write(ReferencesRecord.builder()
                .declaredFiles(List.of()).derivedFiles(ReferencesRecord.Derived.empty()).unplannedChanges(List.of())
                .realizedFiles(List.of()).realizedRenames(List.of())
                .realizedState(ReferencesRecord.RealizedState.builder().state(ReferencesRecord.State.MEASURED)
                        .baseRef(BASE).baseCommitsBehind(0).capturedAt(ENDED).head(HEAD).filesTotal(1)
                        .insertionsTotal(40).deletionsTotal(5).build())
                .build()));
    }

    /** @return a wait row of the given duration, started the given milliseconds after the plan's creation */
    private static WaitRow waitRow(WaitReason reason, long afterMs, long durationMs) {
        return WaitRow.builder().phase(MetricsRow.Phase.PHASE_5_EXECUTE).waitReason(reason)
                .deliberate(reason.deliberate())
                .durationMs(durationMs).startedAt(CREATED.plusMillis(afterMs)).build();
    }

    private static void write(Path file, byte[] document) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, document);
        } catch (IOException e) {
            throw new UncheckedIOException("The record cannot be written: " + file, e);
        }
    }

    /** @return the document with a line break after it, the shape of an append-only journal */
    private static byte[] withNewline(byte[] document) {
        var line = new byte[document.length + 1];
        System.arraycopy(document, 0, line, 0, document.length);
        line[document.length] = '\n';
        return line;
    }

    /** @return the phase a plan ending with the outcome reaches, from the store schema's terminal phases */
    private static String phaseOf(Outcome.Value value) {
        return switch (value) {
            case MERGED, NO_CHANGE, HANDED_BACK, RETURNED -> "completed";
            case CANCELLED, ABANDONED, RELEASED, ABORTED -> "aborted";
        };
    }

    /** @return a short text of the fixtures, generated */
    private static String prose() {
        return Generators.letterStrings(8, 20).next();
    }

    /** @return an identifier of the store's grammar, generated */
    private static String identifier(String prefix) {
        return prefix + "-" + Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
    }
}
