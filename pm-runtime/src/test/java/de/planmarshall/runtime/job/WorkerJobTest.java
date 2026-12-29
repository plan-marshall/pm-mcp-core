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

import static de.planmarshall.runtime.test.ProcessLiveness.alive;
import static de.planmarshall.runtime.test.ProcessLiveness.awaitDead;
import static org.easymock.EasyMock.anyLong;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.spi.WithheldFilesPort;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.launch.JobTokenStore;
import de.planmarshall.runtime.launch.LaunchPrompt;
import de.planmarshall.runtime.launch.LaunchRefusal;
import de.planmarshall.runtime.launch.ResolvedSkill;
import de.planmarshall.runtime.launch.WorkerLaunch;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;
import de.planmarshall.runtime.security.JobTokens;
import de.planmarshall.runtime.security.Secrets;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * A worker started through the subprocess runner (PM-WORK-3, Job Record): the generation id is the job id, the record
 * carries the {@code worker} block, the job token is revoked with the fate, and a descendant that leaves the process
 * group is ended with the worker.
 * <p>
 * Contract literals that stay: the modes of the worker script with its sleeps, the host {@code PATH} the fake launcher
 * runs with, the harness {@code claude} with its model tier {@code frontier}, the tool {@code read_file}, the effort
 * {@code high} and the bounds of the role artifact. The generation id, the job token, the role name and description,
 * the prompt, the model, the versions and the budget are generated.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Worker jobs of SubprocessJobRunner")
class WorkerJobTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(30);
    private static final Scope PROJECT = new Scope(Scope.Type.PROJECT, null);
    private static final Map<String, String> ENVIRONMENT = Map.of("PATH", "/usr/bin:/bin");

    private static final String WORKER_SCRIPT = """
            #!/bin/sh
            case "$1" in
              ok) echo done; exit 0 ;;
              sleep) exec @SLEEP@ 120 ;;
              detach) @SETSID@ @SLEEP@ 120 & echo $! > @PIDFILE@; @SLEEP@ 1.5; exit 0 ;;
            esac
            exit 2
            """;

    private JobEnrolmentFixture fixture;
    private Path home;
    private Path script;
    private JobTokenStore tokens;
    private SubprocessJobRunner runner;
    private String generation;
    private String token;
    private String role;
    private int budgetSeconds;
    private Path planWorktree;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        planWorktree = fixture.root.resolve(CoreGenerators.lowerCaseWords(4, 16).next());
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        token = Generators.letterStrings(16, 32).next();
        role = CoreGenerators.lowerCaseWords(4, 16).next();
        budgetSeconds = Generators.integers(60, 3600).next();
        script = fixture.root.resolve("worker/run");
        Files.createDirectories(script.getParent());
        Files.writeString(script, WORKER_SCRIPT.replace("@SLEEP@", FakePmExec.tool("sleep").toString())
                .replace("@SETSID@", FakePmExec.tool("setsid").toString()).replace("@PIDFILE@", fixture.base.resolve(
                "detached.pid").toString()));
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
        tokens = new JobTokenStore();
        runner = runner(null);
    }

    private SubprocessJobRunner runner(@Nullable WithheldFilesPort withheldFiles) {
        return runner(withheldFiles, new TerminationProtocol(ProcessGroupSignals.system()));
    }

    private SubprocessJobRunner runner(@Nullable WithheldFilesPort withheldFiles, TerminationProtocol termination) {
        return builder(withheldFiles, termination, null);
    }

    private SubprocessJobRunner builder(@Nullable WithheldFilesPort withheldFiles, TerminationProtocol termination,
            @Nullable DiskSpace diskSpace) {
        return SubprocessJobRunner.builder().diskSpace(diskSpace).withheldFiles(withheldFiles).base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(termination).environment(new WorkerEnvironment())
                .probeEnvironment((candidate, jobId) -> ENVIRONMENT).parser((kind, output, cut) -> new JobEvidence.ParseResult(
                true, 0, false, null, null)).primitives(request -> Optional.empty()).jobTokens(tokens)
                .build();
    }

    @AfterEach
    void tearDown() {
        for (var jobId : runner.runningJobs()) {
            runner.cancel(jobId, CancelCause.ENGINE_CANCEL);
            runner.awaitSettled(jobId, SETTLE_TIMEOUT);
        }
        fixture.close();
    }

    private String workerBlock() {
        return "{\"role\":\"" + role + "\"}";
    }

    @Test
    @DisplayName("a worker is recorded as kind llm with its worker block and its token revoked")
    void startedWorker() {
        var result = runner.startWorker(start("ok"));
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        var settled = runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();
        assertAll(
                () -> assertEquals(JobId.Kind.LLM, jobId.kind(), "a worker is a job of kind llm"),
                () -> assertEquals(Status.ENDED, settled.status(), "the worker has ended"),
                () -> assertEquals(Fate.SUCCEEDED, settled.fate(), "the worker succeeded"),
                () -> assertTrue(settled.worker().contains(role), "the record carries the worker block"),
                () -> assertEquals(generation, tokens.resolve(Secrets.sha256(token)).orElseThrow().jobId(),
                        "the token resolves to the generation"),
                () -> assertTrue(tokens.revoked(generation), "the token is revoked with the fate"));
    }

    @Test
    @DisplayName("a writer worker is launched with its plan worktree writable and not the project root")
    void launchedConfinementIsRoleScoped() throws Exception {
        FakePmExec.install(home, FakePmExec.Mode.REPORT_ARGV);

        var result = runner.startWorker(start("ok"));
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        var log = Files.readString(JobRecordStore.ofProject(fixture.base, fixture.project).logPath(jobId));
        assertAll(
                () -> assertTrue(log.contains("ARGV:"), "the launcher reported its argument vector"),
                () -> assertTrue(log.contains("--write " + planWorktree + " "),
                        "the plan worktree is a write path"),
                () -> assertFalse(log.contains("--write " + fixture.root + " "),
                        "the project root is no write path"));
    }

    @Test
    @DisplayName("a worker is launched with the listed read set of its installation prefix and its host tools")
    void launchedWithListedReadSet() throws Exception {
        FakePmExec.install(home, FakePmExec.Mode.REPORT_ARGV);

        var result = runner.startWorker(start("ok"));
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        var log = Files.readString(JobRecordStore.ofProject(fixture.base, fixture.project).logPath(jobId));
        var tool = fixture.tools.get(HostToolName.GIT);
        assertAll(
                () -> assertTrue(log.contains("ARGV:--listed-read "), "the listed mode is the first option"),
                () -> assertTrue(log.contains("--read " + script.getParent().getParent() + " "),
                        "the installation prefix is a read path"),
                () -> assertTrue(log.contains("--read " + tool + " "),
                        "an enrolled host tool is a read path"),
                () -> assertFalse(log.contains("--read " + fixture.base.getParent() + " "),
                        "the prefix that contains the base is dropped"),
                () -> assertFalse(log.contains("--read " + fixture.base + " "),
                        "the runtime base is never a read path"),
                () -> assertFalse(log.contains("--deny-read"), "a listed read set carries no denied path"),
                () -> assertTrue(log.contains("--socket " + fixture.base.resolve("run/runtime.sock") + " "),
                        "the runtime socket is on the socket list"));
    }

    @Test
    @DisplayName("a descendant that left the process group is ended with the worker")
    void descendantOutsideTheGroupIsEnded() throws Exception {
        var pidFile = fixture.base.resolve("detached.pid");
        var result = runner.startWorker(start("detach"));
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        var settled = runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();
        var descendant = Long.parseLong(Files.readString(pidFile).trim());
        awaitDead(descendant);
        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, settled.fate(), "the detaching worker succeeded"),
                () -> assertFalse(alive(descendant), "the descendant is not left running"));
    }

    @Test
    @DisplayName("a refused worker records its fate, its refusal reason and its worker block")
    void refusedWorker() {
        var jobId = runner.refuseWorker(new WorkerStart.Refusal(generation, role(), fixture.enrolment(), PROJECT,
                "worker:" + role, budgetSeconds, new JobRecord.BudgetDerivation(
                        JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null), workerBlock(),
                LaunchRefusal.HARNESS_NOT_ENROLLED, Generators.letterStrings(8, 64).next()));
        var settled = runner.recordOf(jobId).orElseThrow();
        assertAll(
                () -> assertEquals(Status.REFUSED, settled.status(), "the refused worker's status is refused"),
                () -> assertEquals(Fate.REFUSED, settled.fate(), "the refused worker's fate is refused"),
                () -> assertEquals(LaunchRefusal.HARNESS_NOT_ENROLLED.code(), settled.refusalReason(),
                        "the record names the refusal reason"),
                () -> assertTrue(settled.worker().contains(role), "the record carries the worker block"));
    }

    private WorkerStart start(String mode) {
        return start(mode, List.of(), List.of());
    }

    private WorkerStart start(String mode, List<Path> bundleManagedFiles, List<Path> crossProjectGrants) {
        var promptText = Generators.letterStrings(8, 64).next();
        var prompt = new LaunchPrompt(promptText, ResolvedSkill.sha256(promptText), List.of(),
                promptText.getBytes(StandardCharsets.UTF_8).length);
        var launch = new WorkerLaunch(generation, role, RoleClass.WRITER,
                RoleForm.FRESH, List.of(script.toString(), mode), ENVIRONMENT, script
                        .getParent(), fixture.base.resolve("run/jobs").resolve(generation), script, prompt, null,
                null, token, JobTokens.sha256Hex(token), "claude", version(),
                Generators.letterStrings(1, 16).next(), null, null,
                JsonDocument.parse(workerBlock().getBytes(StandardCharsets.UTF_8), "worker"));
        return new WorkerStart(launch, fixture.enrolment(), PROJECT, "worker:" + role, budgetSeconds,
                new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null), List.of(),
                List.of(), bundleManagedFiles, crossProjectGrants, null, RoleClass.WRITER, planWorktree);
    }

    @Test
    @DisplayName("a worker's bundle-managed files and cross-project grant are read paths")
    void bundleAndGrantAreReadPaths() throws Exception {
        FakePmExec.install(home, FakePmExec.Mode.REPORT_ARGV);
        var bundleFile = Files.createDirectories(fixture.root.resolve("bundle"))
                .resolve(Generators.letterStrings(3, 8).next() + ".json");
        Files.writeString(bundleFile, "{}");
        var grant = Files.createDirectories(fixture.root.resolve("grant-" + Generators.letterStrings(3, 8).next()));

        var result = runner.startWorker(start("ok", List.of(bundleFile), List.of(grant)));
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        var log = Files.readString(JobRecordStore.ofProject(fixture.base, fixture.project).logPath(jobId));
        assertAll(
                () -> assertTrue(log.contains("--read " + bundleFile + " "),
                        "the bundle-managed file is a read path"),
                () -> assertTrue(log.contains("--read " + grant + " "),
                        "the cross-project grant is a read path"));
    }

    @Test
    @DisplayName("the ignored secret files of the project and of a granted project are withheld and logged by name")
    void ignoredSecretFilesAreWithheld() throws Exception {
        FakePmExec.install(home, FakePmExec.Mode.REPORT_ARGV);
        var grant = Files.createDirectories(fixture.root.resolve("grant-" + Generators.letterStrings(3, 8).next()));
        var secret = fixture.root.resolve(".env");
        WithheldFilesPort port = createMock(WithheldFilesPort.class);
        expect(port.withheldFiles(List.of(Path.of(fixture.enrolment().projectRoot()), grant)))
                .andReturn(List.of(secret)).once();
        replay(port);
        runner = runner(port);

        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class,
                runner.startWorker(start("ok", List.of(), List.of(grant))), "the worker should be started").jobId();
        runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        var log = Files.readString(JobRecordStore.ofProject(fixture.base, fixture.project).logPath(jobId));
        verify(port);
        assertAll(
                () -> LogAsserts.assertSingleLogMessagePresent(TestLogLevel.INFO,
                        RuntimeLogMessages.INFO.WORKER_FILES_WITHHELD.format(jobId, List.of(secret))),
                () -> assertFalse(log.contains(JobConfinement.WITHHOLD),
                        "the launcher gets no option it does not parse"));
    }

    @Test
    @DisplayName("a listing that fails fails the start: no worker is spawned and its token is revoked")
    void failedListingFailsTheStart() throws Exception {
        var reason = Generators.letterStrings(8, 32).next();
        WithheldFilesPort port = createMock(WithheldFilesPort.class);
        expect(port.withheldFiles(anyObject())).andThrow(new IOException(reason)).once();
        replay(port);
        runner = runner(port);
        var request = start("ok");

        var failure = assertThrows(WithheldFilesUnlistedException.class, () -> runner.startWorker(request),
                "the failed listing fails the start");

        var settled = runner.awaitSettled(new JobId(generation), SETTLE_TIMEOUT).orElseThrow();
        assertAll(
                () -> assertEquals(reason, failure.getCause().getMessage(), "the listing's own failure is the cause"),
                () -> assertEquals(Status.ENDED, settled.status(), "the job that never ran is settled"),
                () -> assertNotEquals(Fate.SUCCEEDED, settled.fate(), "a worker that never ran did not succeed"),
                () -> assertNull(settled.pid(), "no process was started for the worker"),
                () -> assertTrue(tokens.revoked(generation), "the token of the failed start is revoked"));
    }

    @Test
    @DisplayName("a runner without the listing starts the worker and reports that nothing is withheld")
    void missingListingIsReported() {
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, runner.startWorker(start("ok")),
                "the worker should be started").jobId();
        runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        LogAsserts.assertSingleLogMessagePresent(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.WITHHELD_FILES_NOT_LISTED.format(jobId));
    }

    @Test
    @DisplayName("a worker is refused tree_occupied without a record while a killed worker's group lives in its tree")
    void occupiedPlanWorktree() {
        var groupGone = new AtomicBoolean();
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(ProcessGroupSignals.Signal.class))).andAnswer(() -> {
            // the leader ends, the group answers on: a descendant is left
            ProcessHandle.of((Long) getCurrentArguments()[0]).ifPresent(ProcessHandle::destroyForcibly);
            return groupGone.get() ? new ProcessGroupSignals.NoSuchProcess() : new ProcessGroupSignals.Delivered();
        }).anyTimes();
        replay(signals);
        var now = new AtomicReference<>(Instant.now());
        runner = runner(null, new TerminationProtocol(signals, now::get,
                duration -> now.updateAndGet(instant -> instant.plus(duration))));
        var survived = started(runner.startWorker(start("sleep")));
        runner.cancel(survived, CancelCause.SUPERVISOR_END);
        runner.awaitSettled(survived, SETTLE_TIMEOUT).orElseThrow();
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();

        var refused = runner.startWorker(start("ok"));
        var recorded = runner.recordOf(new JobId(generation));
        groupGone.set(true);
        var next = runner.awaitSettled(started(runner.startWorker(start("ok"))), SETTLE_TIMEOUT).orElseThrow();

        assertAll(
                () -> assertEquals(new JobRunner.StartResult.Refused("tree_occupied"), refused,
                        "the worker is refused for the occupied tree"),
                () -> assertTrue(recorded.isEmpty(), "the start that is asked again leaves no record"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the same start succeeds in the freed tree"));
    }

    @Test
    @DisplayName("a worker whose tree was looked at before a killed worker's group was noted is refused as well")
    void occupiedWhileStarting() throws Exception {
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(ProcessGroupSignals.Signal.class))).andAnswer(() -> {
            ProcessHandle.of((Long) getCurrentArguments()[0]).ifPresent(ProcessHandle::destroyForcibly);
            return new ProcessGroupSignals.Delivered();
        }).anyTimes();
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        var onRead = new AtomicReference<Runnable>(() -> {
        });
        expect(reader.read(anyObject(Path.class))).andAnswer(() -> {
            onRead.getAndSet(() -> {
            }).run();
            return new DiskSpace.Reading("disk", 500L << 30, 1000L << 30);
        }).anyTimes();
        replay(signals, reader);
        var now = new AtomicReference<>(Instant.now());
        runner = builder(null, new TerminationProtocol(signals, now::get,
                        duration -> now.updateAndGet(instant -> instant.plus(duration))),
                new DiskSpace(fixture.base, Instant::now, reader, FreeDiskSpaceSink.NONE));
        var survived = started(runner.startWorker(start("sleep")));
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        onRead.set(() -> {
            runner.cancel(survived, CancelCause.SUPERVISOR_END);
            runner.awaitSettled(survived, SETTLE_TIMEOUT).orElseThrow();
        });

        var refused = runner.startWorker(start("ok"));

        assertEquals(new JobRunner.StartResult.Refused("tree_occupied"), refused,
                "the worker does not start beside the group");
    }

    @Test
    @DisplayName("a worker is refused disk_short without a record while the disk is short")
    void shortDisk() throws Exception {
        var gib = 1L << 30;
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        expect(reader.read(anyObject(Path.class))).andReturn(new DiskSpace.Reading("disk", gib, 1000 * gib)).times(2);
        expect(reader.read(anyObject(Path.class))).andReturn(new DiskSpace.Reading("disk", 500 * gib, 1000 * gib))
                .anyTimes();
        replay(reader);
        runner = builder(null, new TerminationProtocol(ProcessGroupSignals.system()),
                new DiskSpace(fixture.base, Instant::now, reader, FreeDiskSpaceSink.NONE));

        var refused = runner.startWorker(start("ok"));
        var recorded = runner.recordOf(new JobId(generation));
        var next = runner.awaitSettled(started(runner.startWorker(start("ok"))), SETTLE_TIMEOUT).orElseThrow();

        assertAll(
                () -> assertEquals(new JobRunner.StartResult.Refused("disk_short"), refused,
                        "the worker is refused for the short disk"),
                () -> assertTrue(recorded.isEmpty(), "the start that is asked again leaves no record"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the same start succeeds with space again"));
    }

    private static JobId started(JobRunner.StartResult result) {
        return assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started").jobId();
    }

    /** @return a generated version of the form major.minor.patch */
    private static String version() {
        return RuntimeGenerators.versions().next();
    }

    private EffectiveRole role() {
        var artifact = new RoleArtifact(1, role, Generators.letterStrings(4, 32).next(),
                RoleClass.WRITER, List.of("read_file"), "claude", "frontier",
                new EffortValue("high"), RoleForm.FRESH, 1,
                List.of("skill://pm/role/" + role + "/SKILL.md"), null, 60, null, new RoleArtifact
                        .Questions(0, 0), Map.of());
        // Contract: the profile digest's wire form, sha256: and 64 lower-case hexadecimal digits
        return new EffectiveRole(artifact, "claude", "frontier",
                new EffortValue("high"), List.of(), Generators.integers(0, 99).next() + "."
                + Generators.integers(0, 99).next(), null,
                new RoleArtifact.Questions(0, 0), Map.of(), 400_000, 3, "sha256:" + "0".repeat(64));
    }

    /** The environment of the test worker: the allowlist of the fixture. */
    private static final class WorkerEnvironment implements SubprocessJobRunner.Environment {

        @Override
        public Map<String, String> of(VerifiedJob job, JobId jobId) {
            return ENVIRONMENT;
        }

        @Override
        public Map<String, String> ofWorker(ProjectEnrolment enrolment, JobId jobId,
                Map<String, String> harnessSwitches, @Nullable String jobToken, @Nullable String workerDataVariable,
                @Nullable String egressProxy, @Nullable RoleClass roleClass) {
            return ENVIRONMENT;
        }
    }
}
