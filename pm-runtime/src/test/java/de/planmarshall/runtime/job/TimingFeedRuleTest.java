/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.BudgetDerivation.Kind;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.GitMetadata;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.core.store.WorkerStateCodec;
import de.planmarshall.runtime.job.TimingFeedDecision.Escalate;
import de.planmarshall.runtime.job.TimingFeedDecision.Feed;
import de.planmarshall.runtime.job.TimingFeedDecision.Ignore;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The feed rules of the adaptive timeout (Job Runtime § Adaptive Timeout Learning): which finished run feeds which
 * baseline of the build timings store, which one sets the one-shot escalation, and which one is ignored. One table row
 * per fate and kind covers the whole decision: a finished run of any exit code feeds, a killed, cancelled or refused
 * run is ignored, a timed-out run escalates, a worker feeds only successful work (a fresh worker with its run, a warm
 * worker with the attempt that closed its task), an in-process operation feeds its duration less the deferral of a
 * provider rate limit, and the keys of a fixed budget (a project script, a probe) are never learned or escalated.
 * <p>
 * Contract literals that stay: the budget keys of the table, the fate and attempt-end values that decide a row, the
 * value of the fixed-budget marker and the durations the rows compare. The job ids, the instants, the digests and the
 * refusal reasons are generated.
 */
@EnableGeneratorController
@DisplayName("Timing feed rule")
class TimingFeedRuleTest {

    /** The budget key of a build run: the canonical command of the fixture. */
    private static final String BUILD_KEY = "maven:verify";

    /** The budget key of a worker: one key per role, whatever the harness. */
    private static final String WORKER_KEY = "llm:implementer";

    /** The budget key of a project script: the key of a fixed budget. */
    private static final String SCRIPT_KEY = "project_script:release";

    /** The budget key of a probe: the key of a fixed budget. */
    private static final String PROBE_KEY = "probe:version";

    private static final Instant START = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());

    /**
     * The rows of the feed table: the description, the settled record, the facts of the run, and the decision the rule
     * takes.
     */
    static Stream<Arguments> table() {
        var ended = START.plusSeconds(60);
        return Stream.of(
                Arguments.of("a succeeded build run feeds its duration",
                        processRun(JobId.Kind.BUILD, Fate.SUCCEEDED, BUILD_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)), Feed.of(Duration.ofSeconds(60))),
                Arguments.of("a failed build run feeds the duration of its exit",
                        processRun(JobId.Kind.BUILD, Fate.FAILED, BUILD_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)), Feed.of(Duration.ofSeconds(60))),
                Arguments.of("a build run whose log could not be parsed feeds too",
                        processRun(JobId.Kind.BUILD, Fate.FAILED_UNPARSED, BUILD_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)), Feed.of(Duration.ofSeconds(60))),
                Arguments.of("an indeterminate run feeds the duration it measured",
                        processRun(JobId.Kind.CI, Fate.INDETERMINATE, "ci:checks", START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)), Feed.of(Duration.ofSeconds(60))),
                Arguments.of("a killed run never feeds the baseline",
                        processRun(JobId.Kind.BUILD, Fate.KILLED, BUILD_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("a killed run never feeds a baseline")),
                Arguments.of("a cancelled run never feeds the baseline",
                        processRun(JobId.Kind.BUILD, Fate.CANCELLED, BUILD_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("a cancelled run never feeds a baseline")),
                Arguments.of("a refused job never ran and feeds nothing",
                        refusedRun(),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("a refused job never ran")),
                Arguments.of("a timed-out build run sets the one-shot escalation",
                        processRun(JobId.Kind.BUILD, Fate.TIMED_OUT, BUILD_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)), new Escalate()),
                Arguments.of("an in-process operation feeds the time it took",
                        inProcessRun(Fate.SUCCEEDED, ended),
                        TimingFeedFacts.ofInProcess(Duration.ofSeconds(60), Duration.ZERO),
                        Feed.of(Duration.ofSeconds(60))),
                Arguments.of("an in-process operation feeds its time less the rate-limit deferral",
                        inProcessRun(Fate.SUCCEEDED, ended),
                        TimingFeedFacts.ofInProcess(Duration.ofSeconds(60), Duration.ofSeconds(20)),
                        Feed.of(Duration.ofSeconds(40))),
                Arguments.of("a deferral that covers the whole run feeds nothing",
                        inProcessRun(Fate.SUCCEEDED, ended),
                        TimingFeedFacts.ofInProcess(Duration.ofSeconds(60), Duration.ofSeconds(60)),
                        new Ignore("the deferral covers the whole run")),
                Arguments.of("a timed-out in-process operation escalates",
                        inProcessRun(Fate.TIMED_OUT, ended),
                        TimingFeedFacts.ofInProcess(Duration.ofSeconds(60), Duration.ZERO), new Escalate()),
                Arguments.of("a fresh worker that succeeded feeds its run",
                        workerRun(Fate.SUCCEEDED, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)), Feed.of(Duration.ofSeconds(60))),
                Arguments.of("a fresh worker that failed feeds nothing",
                        workerRun(Fate.FAILED, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("a worker feeds only successful work")),
                Arguments.of("a warm worker feeds the attempt that closed its task",
                        workerRun(Fate.SUCCEEDED, START, ended),
                        TimingFeedFacts.ofWarmAttempt(attempt(AttemptEnd.CLOSED, ended.minusSeconds(45), ended)),
                        Feed.of(Duration.ofSeconds(45))),
                Arguments.of("a warm worker feeds every attempt that closed its task",
                        workerRun(Fate.SUCCEEDED, START, ended),
                        TimingFeedFacts.ofWarmAttempts(List.of(
                                attempt(AttemptEnd.CLOSED, ended.minusSeconds(50), ended.minusSeconds(30)),
                                attempt(AttemptEnd.BUDGET, ended.minusSeconds(25), ended.minusSeconds(10)),
                                attempt(AttemptEnd.CLOSED, ended.minusSeconds(9), ended))),
                        Feed.of(Duration.ofSeconds(20), Duration.ofSeconds(9))),
                Arguments.of("a warm worker whose attempt also failed feeds nothing",
                        workerRun(Fate.SUCCEEDED, START, ended),
                        TimingFeedFacts.ofWarmAttempt(attempt(AttemptEnd.BUDGET, ended.minusSeconds(45), ended)),
                        new Ignore("the attempt ended without closing the task")),
                Arguments.of("a timed-out worker escalates its role key",
                        workerRun(Fate.TIMED_OUT, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)), new Escalate()),
                Arguments.of("a killed worker never feeds the baseline",
                        workerRun(Fate.KILLED, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("a killed run never feeds a baseline")),
                Arguments.of("a project script has a fixed budget and feeds nothing",
                        processRun(JobId.Kind.PROJECT_SCRIPT, Fate.SUCCEEDED, SCRIPT_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("the budget of the key is fixed by its kind")),
                Arguments.of("a probe has a fixed budget and feeds nothing",
                        probeRun(Fate.SUCCEEDED, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("the budget of the key is fixed by its kind")),
                Arguments.of("a timed-out project script never escalates its fixed budget",
                        processRun(JobId.Kind.PROJECT_SCRIPT, Fate.TIMED_OUT, SCRIPT_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofSeconds(60)),
                        new Ignore("the budget of the key is fixed by its kind")),
                Arguments.of("a process run without a measured duration feeds nothing",
                        processRun(JobId.Kind.BUILD, Fate.SUCCEEDED, BUILD_KEY, START, ended),
                        TimingFeedFacts.none(), new Ignore("the run measured no duration")),
                Arguments.of("an in-process run without a measured duration feeds nothing",
                        inProcessRun(Fate.SUCCEEDED, ended),
                        TimingFeedFacts.none(), new Ignore("the run measured no duration")),
                Arguments.of("an in-process run whose deferral exceeds its duration feeds nothing",
                        inProcessRun(Fate.SUCCEEDED, ended),
                        TimingFeedFacts.ofInProcess(Duration.ofSeconds(20), Duration.ofSeconds(40)),
                        new Ignore("the deferral covers the whole run")),
                Arguments.of("a warm worker whose closed attempt is shorter than a second feeds nothing",
                        workerRun(Fate.SUCCEEDED, START, ended),
                        TimingFeedFacts.ofWarmAttempt(attempt(AttemptEnd.CLOSED, ended.minusMillis(500), ended)),
                        new Ignore("the run measured less than a second")),
                Arguments.of("a run shorter than a second feeds nothing",
                        processRun(JobId.Kind.BUILD, Fate.SUCCEEDED, BUILD_KEY, START, ended),
                        TimingFeedFacts.of(Duration.ofMillis(500)),
                        new Ignore("the run measured less than a second")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    @DisplayName("decides one row of the feed table")
    void rows(String description, JobRecord job, TimingFeedFacts facts, TimingFeedDecision expected) {
        var decision = TimingFeedRule.decide(job, facts);

        assertEquals(expected, decision, "the row decides as the table states");
    }

    @Test
    @DisplayName("refuses a record without a fate")
    void refusesARecordWithoutAFate() {
        var running = processRun(JobId.Kind.BUILD, Fate.SUCCEEDED, BUILD_KEY, START, START.plusSeconds(1))
                .toBuilder().status(Status.RUNNING).fate(null).outcomeRow(null).endedAt(null).build();
        var facts = TimingFeedFacts.none();

        assertThrows(IllegalArgumentException.class, () -> TimingFeedRule.decide(running, facts),
                "a record without a fate is no finished run");
    }

    @Test
    @DisplayName("refuses a negative rate-limit deferral")
    void refusesANegativeDeferral() {
        var elapsed = Duration.ofSeconds(60);
        var negative = Duration.ofSeconds(-1);

        assertThrows(IllegalArgumentException.class, () -> TimingFeedFacts.ofInProcess(elapsed, negative),
                "a deferral of a rate limit is never negative");
    }

    @Test
    @DisplayName("refuses a measured duration of zero")
    void refusesAZeroDuration() {
        assertThrows(IllegalArgumentException.class, () -> TimingFeedFacts.of(Duration.ZERO),
                "a measured duration is positive");
    }

    @Test
    @DisplayName("refuses a negative measured duration")
    void refusesANegativeDuration() {
        var negative = Duration.ofSeconds(-1);
        assertThrows(IllegalArgumentException.class, () -> TimingFeedFacts.of(negative),
                "a measured duration is positive");
    }

    @Test
    @DisplayName("refuses a feed without a duration")
    void refusesAnEmptyFeed() {
        assertThrows(IllegalArgumentException.class, Feed::of, "a feed carries at least one duration");
    }

    @Test
    @DisplayName("refuses a fed duration below one second")
    void refusesAFedDurationBelowOneSecond() {
        var belowOneSecond = Duration.ofMillis(500);
        assertThrows(IllegalArgumentException.class, () -> Feed.of(belowOneSecond),
                "a fed duration is at least one second");
    }

    /** @return the settled record of a process run of that kind, fate and key */
    private static JobRecord processRun(JobId.Kind kind, Fate fate, String key, Instant spawnedAt, Instant endedAt) {
        var pid = Generators.longs(2, 4_000_000).next();
        return runRecord(kind, fate, Execution.PROCESS, key, spawnedAt, endedAt)
                .pid(pid).processStartedAt(spawnedAt).argvDigest(RuntimeGenerators.sha256Digests().next())
                .exitCode(Fate.SUCCEEDED == fate ? 0L : 1L).build();
    }

    /** @return the settled record of a probe run: a process of the machine scope with its own fixed key */
    private static JobRecord probeRun(Fate fate, Instant spawnedAt, Instant endedAt) {
        return processRun(JobId.Kind.PROBE, fate, PROBE_KEY, spawnedAt, endedAt).toBuilder()
                .scope(new Scope(Scope.Type.MACHINE, null)).build();
    }

    /** @return the record of a job refused before it ran */
    private static JobRecord refusedRun() {
        return JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()))
                .execution(Execution.PROCESS).scope(new Scope(Scope.Type.PROJECT, null)).budgetKey(BUILD_KEY)
                .budgetSeconds(Generators.longs(1, 3600).next())
                .budgetDerivation(new BudgetDerivation(Kind.FLOOR_DEFAULT, null)).status(Status.REFUSED)
                .fate(Fate.REFUSED).outcomeRow(Generators.integers(1, 13).next()).refusalReason(words().next())
                .confinement(Confinement.UNAVAILABLE).egress(JobRecord.Egress.UNENFORCED).createdAt(START)
                .clampedValues(List.of()).build();
    }

    /** @return the settled record of an in-process operation, which carries no process field */
    private static JobRecord inProcessRun(Fate fate, Instant endedAt) {
        return runRecord(JobId.Kind.CI, fate, Execution.IN_PROCESS, "ci:checks", null, endedAt)
                .confinement(Confinement.NOT_APPLICABLE).build();
    }

    /** @return the settled record of a worker: a process of the project scope with its worker block */
    private static JobRecord workerRun(Fate fate, Instant spawnedAt, Instant endedAt) {
        return runRecord(JobId.Kind.LLM, fate, Execution.PROCESS, WORKER_KEY, spawnedAt, endedAt)
                .worker(WorkerStateCodec.write(workerState()))
                .egress(Egress.UNENFORCED).gitMetadata(GitMetadata.UNENFORCED)
                .pid(Generators.longs(2, 4_000_000).next()).processStartedAt(spawnedAt).build();
    }

    /** @return the builder of a settled record of that kind, fate, execution and key */
    private static JobRecord.JobRecordBuilder runRecord(JobId.Kind kind, Fate fate, Execution execution, String key,
            @Nullable Instant spawnedAt, Instant endedAt) {
        var build = kind == JobId.Kind.BUILD || kind == JobId.Kind.PROJECT_SCRIPT;
        return JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(kind).next())).execution(execution)
                .scope(new Scope(kind == JobId.Kind.PROBE ? Scope.Type.MACHINE : Scope.Type.PROJECT, null))
                .budgetKey(key).budgetSeconds(Generators.longs(1, 3600).next())
                .budgetDerivation(new BudgetDerivation(Kind.FLOOR_DEFAULT, null)).status(Status.ENDED).fate(fate)
                .outcomeRow(Generators.integers(1, 13).next()).confinement(Confinement.UNAVAILABLE)
                .egress(build ? Egress.UNENFORCED : null)
                .createdAt(spawnedAt == null ? endedAt.minusSeconds(60) : spawnedAt).spawnedAt(spawnedAt)
                .endedAt(endedAt).clampedValues(List.of());
    }

    /** @return an attempt of a warm worker that ended at that instant in that way */
    private static Attempt attempt(AttemptEnd end, Instant offeredAt, Instant endedAt) {
        var worker = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        return Attempt.builder().attempt(1).generationId(worker).jobId(worker)
                .configurationDigest(RuntimeGenerators.sha256Digests().next()).offeredAt(offeredAt)
                .endedAt(endedAt).end(end).counts(end.counts()).build();
    }

    /** @return the worker block of a fresh worker of the fixture */
    private static WorkerState workerState() {
        var digest = RuntimeGenerators.sha256Digests().next();
        return WorkerState.builder().role("implementer").configurationDigest(digest)
                .roleClass(WorkerState.RoleClass.WRITER).form(WorkerState.Form.FRESH).harness("claude")
                .harnessVersion("1.5.0").profileSource(WorkerState.ProfileSource.RELEASE)
                .profileDigest("sha256:" + digest).model("claude-sonnet-4")
                .generationId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next()))
                .workdir(new WorkerState.Workdir(WorkerState.Workdir.Kind.PROJECT_CHECKOUT, null)).promptDigest(digest)
                .jobTokenSha256(digest).connectedAt(START).state(WorkerState.State.EXECUTING).stateAt(START)
                .servedTasks(List.of()).idleWakeups(0L).contextTokens(WorkerState.ContextTokens.NOT_MEASURED)
                .deliveredSkills(List.of()).startFailure(false).build();
    }
}
