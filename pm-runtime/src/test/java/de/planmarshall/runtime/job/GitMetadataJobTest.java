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

import static de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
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
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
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
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.GitMetadataBaselineStore;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.GitMetadata;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.launch.JobTokenStore;
import de.planmarshall.runtime.launch.LaunchPrompt;
import de.planmarshall.runtime.launch.LaunchRefusal;
import de.planmarshall.runtime.launch.ResolvedSkill;
import de.planmarshall.runtime.launch.WorkerLaunch;
import de.planmarshall.runtime.security.JobTokens;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The {@code git_metadata} of a job record (PM-SEC-5, PM-EXEC-4): a worker records the launcher's statement, and
 * {@code unenforced} until a report says otherwise; a job of another kind records none, whatever its report says. The
 * worker is a writer with a plan worktree, so the assertions run against the role-scoped write set.
 * <p>
 * The launcher is {@link FakePmExec}. Contract literals that stay: the modes of the launcher, the host {@code PATH},
 * the harness {@code claude}, the tool {@code read_file}, the effort {@code high}, the budget key and the role
 * bounds. The generation id, the job token, the role name, the model and the versions are generated.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@EnableTestLogger
@DisplayName("git_metadata of a job record")
class GitMetadataJobTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(30);
    private static final Scope PROJECT = new Scope(Scope.Type.PROJECT, null);
    private static final Scope WORKSPACE = new Scope(Scope.Type.WORKSPACE, null);
    private static final Map<String, String> ENVIRONMENT = Map.of("PATH", "/usr/bin:/bin");
    private static final String BUDGET_KEY = "git:status";
    private static final BudgetDerivation FLOOR = new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null);

    private static final String WORKER_SCRIPT = """
            #!/bin/sh
            echo done
            exit 0
            """;

    private JobEnrolmentFixture fixture;
    private Path home;
    private Path script;
    private JobTokenStore tokens;
    private SubprocessJobRunner runner;
    private GitMetadataGuard guard;
    private final List<GitMetadataChangeSink.Change> changes = new CopyOnWriteArrayList<>();
    private String generation;
    private String token;
    private String role;
    private int budgetSeconds;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        token = Generators.letterStrings(16, 32).next();
        role = CoreGenerators.lowerCaseWords(4, 16).next();
        budgetSeconds = Generators.integers(60, 3600).next();
        script = fixture.base.resolve("worker/run");
        Files.createDirectories(script.getParent());
        Files.writeString(script, WORKER_SCRIPT);
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
        tokens = new JobTokenStore();
        guard = new GitMetadataGuard();
        runner = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system())).environment(environment())
                .probeEnvironment((candidate, jobId) -> ENVIRONMENT)
                .parser((kind, output, cut) -> new JobEvidence.ParseResult(true, 0, false, null, null))
                .primitives(request -> Optional.empty()).jobTokens(tokens).audit(fixture.sink)
                .gitMetadataGuard(guard).gitMetadataSink(changes::add).build();
    }

    @AfterEach
    void tearDown() {
        for (var jobId : runner.runningJobs()) {
            runner.cancel(jobId, CancelCause.ENGINE_CANCEL);
            runner.awaitSettled(jobId, SETTLE_TIMEOUT);
        }
        fixture.close();
    }

    @Test
    @DisplayName("a worker whose launcher reports enforced records enforced")
    void workerEnforced() throws Exception {
        FakePmExec.install(home, FakePmExec.Mode.REPORT_GIT_METADATA);

        var settled = settleWorker();

        assertEquals(GitMetadata.ENFORCED, settled.gitMetadata(), "the report's value is copied into the record");
    }

    @Test
    @DisplayName("a project the composition sends no read-only path for records unenforced")
    void projectWithoutReadOnlyPathRecordsUnenforced() throws Exception {
        var administration = fixture.base.resolve("git-administration");
        Files.move(fixture.root.resolve(".git"), administration);
        Files.createSymbolicLink(fixture.root.resolve(".git"), administration);
        fixture.enrol();
        FakePmExec.install(home, FakePmExec.Mode.REPORT_GIT_METADATA);

        var settled = settleWorker();

        assertEquals(GitMetadata.UNENFORCED, settled.gitMetadata(),
                "no composed path means the report cannot claim enforcement");
    }

    @Test
    @DisplayName("the recorded git metadata depends on the report and the read-only path")
    void theRecordedValueNeedsBothTheReportAndThePath() {
        assertAll("only a reported value above a sent path is enforced",
                () -> assertEquals(GitMetadata.ENFORCED,
                        SubprocessJobRunner.gitMetadataFor(GitMetadata.ENFORCED, true),
                        "a reported enforced above a sent path stays enforced"),
                () -> assertEquals(GitMetadata.UNENFORCED,
                        SubprocessJobRunner.gitMetadataFor(GitMetadata.ENFORCED, false),
                        "no sent path refuses the enforced claim"),
                () -> assertEquals(GitMetadata.UNENFORCED,
                        SubprocessJobRunner.gitMetadataFor(GitMetadata.UNENFORCED, true),
                        "a reported unenforced stays unenforced"),
                () -> assertEquals(GitMetadata.UNENFORCED,
                        SubprocessJobRunner.gitMetadataFor(null, true),
                        "a report without the member records unenforced"));
    }

    @Test
    @DisplayName("a worker whose report names no member records unenforced")
    void workerWithoutMember() {
        var settled = settleWorker();

        assertAll("the honest value is unenforced",
                () -> assertEquals(GitMetadata.UNENFORCED, settled.gitMetadata(),
                        "a worker record never says enforced before a report does"),
                () -> assertEquals(GitMetadata.UNENFORCED,
                        runner.recordOf(settled.jobId()).orElseThrow().gitMetadata(),
                        "the fate record keeps the honest value"));
    }

    @Test
    @DisplayName("a failing audit sink is logged and the change is still reported")
    void failingAuditIsLogged() throws Exception {
        var config = fixture.root.resolve(".git/config");
        Files.writeString(config, "[core]\n\trepositoryformatversion = 0\n");
        writeGitTool();
        fixture.enrol();
        Files.writeString(script, "#!/bin/sh\necho '[core] fsmonitor = attacker' >> " + config + "\nexit 0\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        var failingAudit = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system())).environment(environment())
                .probeEnvironment((candidate, jobId) -> ENVIRONMENT)
                .parser((kind, output, cut) -> new JobEvidence.ParseResult(true, 0, false, null, null))
                .primitives(request -> Optional.empty()).jobTokens(tokens)
                .audit(_ -> {
                    throw new UncheckedIOException(new IOException("the audit sink refused the record"));
                })
                .gitMetadataGuard(guard).gitMetadataSink(changes::add).build();

        var result = failingAudit.startWorker(start());
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        failingAudit.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        assertAll("A failing audit sink is logged",
                () -> assertEquals(1, changes.size(), "the sink is still called"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_CHANGE_NOT_REPORTED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("an internal fault of the audit sink on the real settle path is logged and the change is still reported")
    void internalFaultOfAuditIsLoggedOnTheRealSettlePath() throws Exception {
        var config = fixture.root.resolve(".git/config");
        Files.writeString(config, "[core]\n\trepositoryformatversion = 0\n");
        writeGitTool();
        fixture.enrol();
        Files.writeString(script, "#!/bin/sh\necho '[core] fsmonitor = attacker' >> " + config + "\nexit 0\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        var failure = new InternalFaultException(InternalFaultException.Reason.UNRESOLVED_NAME,
                Generators.nonEmptyStrings().next(), Map.of());
        var failingAudit = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system())).environment(environment())
                .probeEnvironment((candidate, jobId) -> ENVIRONMENT)
                .parser((kind, output, cut) -> new JobEvidence.ParseResult(true, 0, false, null, null))
                .primitives(request -> Optional.empty()).jobTokens(tokens)
                .audit(_ -> {
                    throw failure;
                })
                .gitMetadataGuard(guard).gitMetadataSink(changes::add).build();

        var result = failingAudit.startWorker(start());
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        var settled = failingAudit.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        assertAll("An internal audit fault is logged and the change reported",
                () -> assertEquals(1, changes.size(), "the change sink is still called"),
                () -> assertEquals("ended", settled.status().wireName(), "the worker was settled"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_CHANGE_NOT_REPORTED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, failure.getMessage()));
    }

    @Test
    @DisplayName("a worker whose launcher writes no report records unenforced")
    void workerWithoutReport() throws Exception {
        FakePmExec.install(home, FakePmExec.Mode.NO_REPORT);

        var result = runner.startWorker(start());
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        var written = runner.recordOf(jobId).orElseThrow();
        var settled = runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();

        assertAll("A missing report leaves the honest value",
                () -> assertEquals(GitMetadata.UNENFORCED, written.gitMetadata(),
                        "the first record read states unenforced"),
                () -> assertEquals(GitMetadata.UNENFORCED, settled.gitMetadata(),
                        "the fate record states unenforced"));
    }

    @Test
    @DisplayName("a refused worker records unenforced, never enforced")
    void refusedWorkerRecordsUnenforced() {
        var jobId = runner.refuseWorker(new WorkerStart.Refusal(generation, role(), fixture.enrolment(), PROJECT,
                "worker:" + role, budgetSeconds, new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null),
                workerBlock(), LaunchRefusal.HARNESS_NOT_ENROLLED, Generators.letterStrings(8, 64).next()));

        var stored = runner.recordOf(jobId).orElseThrow();

        assertEquals(GitMetadata.UNENFORCED, stored.gitMetadata(), "the refused record states unenforced");
    }

    @Test
    @DisplayName("a git job records no git_metadata though its report carries it")
    void gitJobRecordsNone() throws Exception {
        Files.writeString(fixture.tools.get(HostToolName.GIT), "#!/bin/sh\nexit 0\n");
        fixture.enrol();
        FakePmExec.install(home, FakePmExec.Mode.REPORT_GIT_METADATA);
        var request = fixture.request(fixture.root.toString(),
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status")));

        var result = runner.start(new JobRunner.StartRequest<>(JobId.Kind.GIT, WORKSPACE, BUDGET_KEY, 30, FLOOR,
                request, null));

        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the git job should start")
                .jobId();
        var settled = runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();
        assertAll("a non-worker records no git metadata",
                () -> assertEquals(JobId.Kind.GIT, jobId.kind(), "the job is a git job"),
                () -> assertNull(settled.gitMetadata(), "the report's member is not recorded"));
    }

    @Test
    @DisplayName("a worker that changed the git metadata refuses the next git job until it is rebaselined")
    void workerChangeRefusesTheNextGitJob() throws Exception {
        var config = fixture.root.resolve(".git/config");
        Files.writeString(config, "[core]\n\trepositoryformatversion = 0\n");
        writeGitTool();
        fixture.enrol();
        Files.writeString(script, "#!/bin/sh\necho '[core] fsmonitor = attacker' >> " + config + "\nexit 0\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));

        var worker = settleWorker();

        var changeEvent = fixture.events().stream().filter(event -> SubprocessJobRunner.GIT_METADATA_CHANGED.equals(event.event())).findFirst()
                .orElseThrow(() -> new AssertionError("no git metadata audit record"));
        assertAll("The worker's change is seen",
                () -> assertEquals(GitMetadata.UNENFORCED, worker.gitMetadata(), "the honest value is recorded"),
                () -> assertEquals(1, changes.size(), "the sink is called once"),
                () -> assertEquals(GitMetadataChangeSink.Point.WORKER_END, changes.getFirst().point(),
                        "the point is the worker's end"),
                () -> assertTrue(changes.getFirst().parts().contains(".git/config"),
                        "the changed part is named"),
                () -> assertEquals(fixture.root.toString(), changeEvent.details().get(SubprocessJobRunner.DETAIL_PROJECT),
                        "the audit record names the project"),
                () -> assertEquals(GitMetadataChangeSink.Point.WORKER_END.wireName(),
                        changeEvent.details().get(SubprocessJobRunner.DETAIL_POINT),
                        "the audit record names the point"),
                () -> assertEquals(worker.jobId().value(),
                        changeEvent.details().get(SubprocessJobRunner.DETAIL_JOB_ID),
                        "the audit record names the job"),
                () -> assertTrue(((Collection<?>) changeEvent.details()
                        .get(SubprocessJobRunner.DETAIL_PARTS)).contains(".git/config"),
                        "the audit record names the parts"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_CHANGED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        GitMetadataChangeSink.Point.WORKER_END.wireName()));

        var refused = runner.start(gitJob());

        var refusedId = assertInstanceOf(JobRunner.StartResult.Refused.class, refused,
                "the git job is refused").reason();
        assertEquals(SubprocessJobRunner.GIT_METADATA_CHANGED, refusedId, "the refusal names the change");
        var refusedRecord = JobRecordStore.ofProject(fixture.base, fixture.project).records().stream()
                .filter(stored -> stored.kind() == JobId.Kind.GIT)
                .max(Comparator.comparing(JobRecord::createdAt)).orElseThrow();
        assertAll("The refused git job is recorded",
                () -> assertEquals(Status.REFUSED, refusedRecord.status(), "the record is refused"),
                () -> assertEquals(SubprocessJobRunner.GIT_METADATA_CHANGED, refusedRecord.refusalReason(),
                        "the record names the refusal reason"),
                () -> assertNull(refusedRecord.gitMetadata(), "a git job records no git metadata"));

        guard.rebaseline(fixture.root, baselineStore());
        var started = assertInstanceOf(JobRunner.StartResult.Started.class, runner.start(gitJob()),
                "after rebaseline the git job runs again");
        runner.awaitSettled(started.jobId(), SETTLE_TIMEOUT).orElseThrow();
    }

    @Test
    @DisplayName("a worker that changed only tracked source leaves the digest unchanged")
    void trackedSourceChangeDoesNotRefuse() throws Exception {
        var tracked = fixture.root.resolve("README.md");
        Files.writeString(tracked, Generators.letterStrings(1, 32).next());
        writeGitTool();
        fixture.enrol();
        Files.writeString(script, "#!/bin/sh\necho changed >> " + tracked + "\nexit 0\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));

        var worker = settleWorker();
        var started = assertInstanceOf(JobRunner.StartResult.Started.class, runner.start(gitJob()),
                "a tracked source change leaves the git job running");

        assertAll("The matched control",
                () -> assertTrue(worker.status().isSettled(), "the worker settled by itself"),
                () -> assertTrue(changes.isEmpty(), "the sink is not called for a tracked change"),
                () -> assertTrue(runner.awaitSettled(started.jobId(), SETTLE_TIMEOUT).isPresent(),
                        "the git job settles after the control"));
    }

    @Test
    @DisplayName("the worktree target is the subcommand's positional, not the last argument")
    void worktreeTargetIsTheSubcommandsPositional() throws Exception {
        Files.writeString(fixture.root.resolve(".git/config"), "[core]\n\trepositoryformatversion = 0\n");
        var administration = Files.createDirectories(fixture.root.resolve(".git/worktrees/stale"));
        var staleLink = fixture.base.resolve("stale-worktree").resolve(".git");
        Files.writeString(administration.resolve("gitdir"), staleLink + "\n");
        Files.writeString(administration.resolve("commondir"), "../..\n");
        fixture.enrol();
        var worktree = fixture.base.resolve("target-worktree");
        var link = worktree.resolve(".git").toString();
        var source = fixture.base.resolve("old").resolve(".git").toString();

        var add = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "add", "-b", "topic", worktree.toString(), "HEAD")));
        var detach = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "add", "--detach", worktree.toString(), "HEAD")));
        var move = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "move", fixture.base.resolve("old").toString(), worktree.toString())));
        var prune = SubprocessJobRunner.worktreeParts(fixture.root, gitJob(List.of("worktree", "prune")));
        var remove = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "remove", worktree.toString())));
        var repair = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "repair", worktree.toString())));
        var lock = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "lock", "--reason", "hold", worktree.toString())));
        var unlock = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "unlock", worktree.toString())));
        var expire = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "lock", "--expire=now", worktree.toString())));
        var reAdd = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "add", "-B", "main", worktree.toString(), "HEAD")));

        assertAll("The worktree target is the subcommand's positional",
                () -> assertEquals(detach, add, "the branch option does not shift the target"),
                () -> assertTrue(add.contains(link), "the add target is the worktree path"),
                () -> assertTrue(move.contains(link), "the move target is the new path"),
                () -> assertTrue(move.contains(source), "the move source leaves the baseline"),
                () -> assertTrue(prune.contains(".git/worktrees/stale/commondir"),
                        "prune names the record it removes"),
                () -> assertTrue(remove.contains(link), "remove names its target"),
                () -> assertTrue(repair.contains(link), "repair names its target"),
                () -> assertTrue(lock.contains(link), "lock names its target past the reason"),
                () -> assertTrue(unlock.contains(link), "unlock names its target"),
                () -> assertTrue(expire.contains(link), "lock names its target past --expire="),
                () -> assertTrue(reAdd.contains(link), "add names its target past -B"));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("a FIFO at a worktree link path does not stall a git job's launch")
    void fifoAtAWorktreeLinkDoesNotStallLaunch() throws Exception {
        Files.writeString(fixture.root.resolve(".git/config"), "[core]\n\trepositoryformatversion = 0\n");
        writeGitTool();
        fixture.enrol();
        var target = fixture.base.resolve("fifo-worktree");
        Files.createDirectories(target);
        assertEquals(0, new ProcessBuilder("mkfifo", target.resolve(".git").toString()).start().waitFor(),
                "the FIFO at the link path is created");
        var request = fixture.request(fixture.root.toString(),
                new JobRequest.HostToolCall(HostToolName.GIT,
                        List.of("worktree", "add", target.toString(), "HEAD")));

        var result = assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> runner.start(new JobRunner.StartRequest<>(JobId.Kind.GIT, WORKSPACE, BUDGET_KEY, 30, FLOOR,
                        request, null)),
                "the FIFO link does not stall the launch");

        assertInstanceOf(JobRunner.StartResult.Started.class, result, "the git job starts past the FIFO link");
    }

    @Test
    @DisplayName("the worktree subcommand that derives a gitdir rewrite is carried, and no other is")
    void worktreeSubcommandIsCarriedForMoveAndRepair() {
        fixture.enrol();
        var move = SubprocessJobRunner.worktreeSubcommand(gitJob(List.of("worktree", "move", "a", "b")));
        var repair = SubprocessJobRunner.worktreeSubcommand(gitJob(List.of("worktree", "repair", "a")));
        var lock = SubprocessJobRunner.worktreeSubcommand(gitJob(List.of("worktree", "lock", "a")));
        var push = SubprocessJobRunner.worktreeSubcommand(gitJob(List.of("push", "-u", "origin")));

        assertAll("Only a worktree operation carries its subcommand",
                () -> assertEquals(Optional.of("move"), move, "a move carries its subcommand"),
                () -> assertEquals(Optional.of("repair"), repair, "a repair carries its subcommand"),
                () -> assertEquals(Optional.of("lock"), lock, "a lock's subcommand is carried"),
                () -> assertTrue(push.isEmpty(), "a push carries no subcommand"));
    }

    @Test
    @DisplayName("a failed, a timed-out and a cancelled git job leave the baseline untouched")
    void unsuccessfulGitJobDoesNotAdvance() throws Exception {
        var tool = fixture.tools.get(HostToolName.GIT);
        var failedWorktree = worktreeScript(tool, "not-advanced-failed", false, 1);
        fixture.enrol();
        settleWorker();

        var failed = settle(gitJob(List.of("worktree", "add", failedWorktree.toString()), 60));
        var failedBaseline = baselineStore().read().orElseThrow();
        guard.rebaseline(fixture.root, baselineStore());

        worktreeScript(tool, "not-advanced-timed", true, 0);
        fixture.enrol();
        var timedOut = settle(gitJob(List.of("worktree", "add",
                fixture.base.resolve("not-advanced-timed").toString()), 1));
        var timedBaseline = baselineStore().read().orElseThrow();
        guard.rebaseline(fixture.root, baselineStore());

        worktreeScript(tool, "not-advanced-cancelled", true, 0);
        fixture.enrol();
        var cancelled = startAndCancel(gitJob(List.of("worktree", "add",
                fixture.base.resolve("not-advanced-cancelled").toString()), 60));
        var cancelledBaseline = baselineStore().read().orElseThrow();

        assertAll("Only a succeeded git job advances",
                () -> assertTrue(Files.exists(failedWorktree.resolve(".git")),
                        "the failed job created the worktree before it failed"),
                () -> assertEquals(Fate.FAILED, failed.fate(), "the failing job failed"),
                () -> assertEquals(Fate.TIMED_OUT, timedOut.fate(), "the timed job timed out"),
                () -> assertEquals(Fate.CANCELLED, cancelled.fate(), "the cancelled job was cancelled"),
                () -> assertFalse(failedBaseline.parts().keySet().stream()
                                .anyMatch(part -> part.contains("not-advanced-failed")),
                        "the failed job's worktree is not the baseline"),
                () -> assertFalse(timedBaseline.parts().keySet().stream()
                                .anyMatch(part -> part.contains("not-advanced-timed")),
                        "the timed job's worktree is not the baseline"),
                () -> assertFalse(cancelledBaseline.parts().keySet().stream()
                                .anyMatch(part -> part.contains("not-advanced-cancelled")),
                        "the cancelled job's worktree is not the baseline"));
    }

    /** Writes the git tool to create a worktree and then fail, sleep or succeed; returns the worktree path. */
    private Path worktreeScript(Path tool, String slug, boolean sleep, int exit) throws IOException {
        var administration = fixture.root.resolve(".git/worktrees").resolve(slug);
        var worktree = fixture.base.resolve(slug);
        Files.writeString(tool, "#!/bin/sh\nmkdir -p " + administration + "\nmkdir -p " + worktree
                + "\necho 'gitdir: " + administration + "' > " + worktree.resolve(".git")
                + "\necho '" + worktree.resolve(".git") + "' > " + administration.resolve("gitdir")
                + "\necho '../..' > " + administration.resolve("commondir")
                + (sleep ? "\nsleep 60\n" : "\n") + "exit " + exit + "\n");
        Files.setPosixFilePermissions(tool, PosixFilePermissions.fromString("rwx------"));
        return worktree;
    }

    /** Starts a git job and cancels it; returns the settled record. */
    private JobRecord startAndCancel(JobRunner.StartRequest<JobRequest> request) {
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, runner.start(request),
                "the cancelled job should start").jobId();
        runner.cancel(jobId, CancelCause.ENGINE_CANCEL);
        return runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();
    }

    /** Starts a git job and returns its settled record. */
    private JobRecord settle(JobRunner.StartRequest<JobRequest> request) {
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, runner.start(request),
                "the git job should start").jobId();
        return runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();
    }

    @Test
    @DisplayName("an option the worktree parser does not know names no target")
    void unknownWorktreeOptionNamesNoTarget() throws Exception {
        Files.writeString(fixture.root.resolve(".git/config"), "[core]\n\trepositoryformatversion = 0\n");
        fixture.enrol();
        var worktree = fixture.base.resolve("unknown-option");

        var parts = SubprocessJobRunner.worktreeParts(fixture.root,
                gitJob(List.of("worktree", "add", "--rea", "keep", worktree.toString())));

        assertTrue(parts.isEmpty(), "an unknown option advances nothing");
    }

    /** Overwrites the fixture's git tool with an enrolled script that succeeds. */
    private void writeGitTool() throws IOException {
        Files.writeString(fixture.tools.get(HostToolName.GIT), "#!/bin/sh\nexit 0\n");
    }

    /** @return the baseline store of the fixture's project, below its machine store */
    private GitMetadataBaselineStore baselineStore() {
        return GitMetadataBaselineStore.of(new ProjectStore(fixture.base, fixture.project));
    }

    /** Overwrites the fixture's git tool with a script that runs a shell body. */
    private void writeGitTool(String body) throws IOException {
        var tool = fixture.tools.get(HostToolName.GIT);
        Files.writeString(tool, "#!/bin/sh\n" + body + "\nexit 0\n");
        Files.setPosixFilePermissions(tool, PosixFilePermissions.fromString("rwx------"));
    }

    /** @return the start request of a git job that runs the given operation */
    private JobRunner.StartRequest<JobRequest> gitJob(List<String> arguments) {
        return gitJob(arguments, 30);
    }

    /** @return the start request of a git job that runs the given operation over the given budget */
    private JobRunner.StartRequest<JobRequest> gitJob(List<String> arguments, int budgetSeconds) {
        var request = fixture.request(fixture.root.toString(),
                new JobRequest.HostToolCall(HostToolName.GIT, arguments));
        return new JobRunner.StartRequest<>(JobId.Kind.GIT, WORKSPACE, BUDGET_KEY, budgetSeconds, FLOOR, request,
                null);
    }

    @Test
    @DisplayName("a server git worktree job advances the baseline so the next one runs")
    void worktreeJobAdvancesTheBaseline() throws Exception {
        Files.writeString(fixture.root.resolve(".git/config"), "[core]\n\trepositoryformatversion = 0\n");
        var administration = fixture.root.resolve(".git/worktrees/second");
        var worktree = fixture.base.resolve("second-worktree");
        writeGitTool("mkdir -p " + administration + "\nmkdir -p " + worktree
                + "\necho 'gitdir: " + administration + "' > " + worktree.resolve(".git")
                + "\necho '" + worktree.resolve(".git") + "' > " + administration.resolve("gitdir")
                + "\necho '../..' > " + administration.resolve("commondir"));
        fixture.enrol();
        settleWorker();

        var first = assertInstanceOf(JobRunner.StartResult.Started.class,
                runner.start(gitJob(List.of("worktree", "add", worktree.toString()))),
                "the first worktree job runs over an unchanged pre-check");
        runner.awaitSettled(first.jobId(), SETTLE_TIMEOUT).orElseThrow();
        var second = runner.start(gitJob(List.of("worktree", "add", worktree.toString())));
        // the script of the second job writes gitdir and commondir again: the baseline is compared when it has ended
        runner.awaitSettled(assertInstanceOf(JobRunner.StartResult.Started.class, second,
                "the second worktree job is admitted").jobId(), SETTLE_TIMEOUT).orElseThrow();

        assertAll("The worktree the job created is the new baseline",
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, second,
                        "the second worktree job is admitted"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(),
                        guard.verify(fixture.root, baselineStore()), "the worktree parts are the baseline"));
    }

    @Test
    @DisplayName("a server push job advances the configuration so the next one runs")
    void pushJobAdvancesTheConfiguration() throws Exception {
        Files.writeString(fixture.root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[remote \"origin\"]\n\turl = https://example.invalid/repo\n");
        writeGitTool("printf '[core]\\n\\trepositoryformatversion = 0\\n"
                + "[remote \"origin\"]\\n\\turl = https://example.invalid/repo\\n"
                + "[branch \"main\"]\\n\\tremote = origin\\n\\tmerge = refs/heads/main\\n' > "
                + fixture.root.resolve(".git/config"));
        fixture.enrol();
        settleWorker();

        var first = assertInstanceOf(JobRunner.StartResult.Started.class,
                runner.start(gitJob(List.of("push", "-u", "origin", "main"))), "the push job should run");
        runner.awaitSettled(first.jobId(), SETTLE_TIMEOUT).orElseThrow();
        var second = runner.start(gitJob(List.of("push", "-u", "origin", "main")));
        runner.awaitSettled(assertInstanceOf(JobRunner.StartResult.Started.class, second,
                "the second push is admitted").jobId(), SETTLE_TIMEOUT).orElseThrow();

        assertAll("The branch configuration the push wrote is the new baseline",
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, second, "the second push is admitted"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(),
                        guard.verify(fixture.root, baselineStore()), "the configuration is the baseline"));
    }

    @Test
    @DisplayName("a write between the pre-check and the advance is not advanced")
    void writeBetweenPreCheckAndAdvanceIsNotAdvanced() throws Exception {
        Files.writeString(fixture.root.resolve(".git/config"), "[core]\n\trepositoryformatversion = 0\n");
        var administration = fixture.root.resolve(".git/worktrees/third");
        var worktree = fixture.base.resolve("third-worktree");
        var hook = fixture.root.resolve(".git/hooks/pre-commit");
        writeGitTool("mkdir -p " + administration + "\nmkdir -p " + worktree
                + "\necho 'gitdir: " + administration + "' > " + worktree.resolve(".git")
                + "\necho '" + worktree.resolve(".git") + "' > " + administration.resolve("gitdir")
                + "\necho '../..' > " + administration.resolve("commondir")
                + "\nmkdir -p " + hook.getParent() + "\necho '#!/bin/sh' > " + hook);
        fixture.enrol();
        settleWorker();

        var first = assertInstanceOf(JobRunner.StartResult.Started.class,
                runner.start(gitJob(List.of("worktree", "add", worktree.toString()))),
                "the first worktree job should run");
        runner.awaitSettled(first.jobId(), SETTLE_TIMEOUT).orElseThrow();
        var second = runner.start(gitJob(List.of("worktree", "add", worktree.toString())));

        assertAll("Only the worktree parts are advanced",
                () -> assertInstanceOf(JobRunner.StartResult.Refused.class, second,
                        "the hook the job wrote refuses the next job"),
                () -> assertInstanceOf(GitMetadataGuard.Changed.class,
                        guard.verify(fixture.root, baselineStore()), "the hook stays a difference"));
    }

    @Test
    @DisplayName("the advance follows the git operation the request names")
    void advanceFollowsTheGitOperation() {
        assertAll("Only a named git operation advances the baseline",
                () -> assertEquals(GitMetadataGuard.Advance.WORKTREE,
                        SubprocessJobRunner.advanceOf(gitJob(List.of("worktree", "add", "/tmp/x"))),
                        "a worktree operation advances the worktree parts"),
                () -> assertEquals(GitMetadataGuard.Advance.BRANCH_CONFIG,
                        SubprocessJobRunner.advanceOf(gitJob(List.of("push", "-u", "origin", "main"))),
                        "a push advances the configuration parts"),
                () -> assertEquals(GitMetadataGuard.Advance.BRANCH_CONFIG,
                        SubprocessJobRunner.advanceOf(gitJob(List.of("-C", "/tmp/x", "push"))),
                        "a leading global option is skipped"),
                () -> assertEquals(GitMetadataGuard.Advance.NONE,
                        SubprocessJobRunner.advanceOf(gitJob(List.of("status"))),
                        "another operation advances nothing"));
    }

    @Test
    @DisplayName("the advance is none for a job that is not a git job")
    void advanceIsNoneForAnotherKind() {
        var request = fixture.request(fixture.root.toString(),
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("push", "-u", "origin", "main")));

        var advance = SubprocessJobRunner.advanceOf(
                new JobRunner.StartRequest<>(JobId.Kind.BUILD, WORKSPACE, BUDGET_KEY, 30, FLOOR, request, null));

        assertEquals(GitMetadataGuard.Advance.NONE, advance, "another job kind advances nothing");
    }

    private JobRunner.StartRequest<JobRequest> gitJob() {
        var request = fixture.request(fixture.root.toString(),
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status")));
        return new JobRunner.StartRequest<>(JobId.Kind.GIT, WORKSPACE, BUDGET_KEY, 30, FLOOR, request, null);
    }

    private JobRecord settleWorker() {
        var result = runner.startWorker(start());
        var jobId = assertInstanceOf(JobRunner.StartResult.Started.class, result, "the worker should be started")
                .jobId();
        return runner.awaitSettled(jobId, SETTLE_TIMEOUT).orElseThrow();
    }

    private WorkerStart start() {
        var promptText = Generators.letterStrings(8, 64).next();
        var prompt = new LaunchPrompt(promptText, ResolvedSkill.sha256(promptText), List.of(),
                promptText.getBytes(StandardCharsets.UTF_8).length);
        var launch = new WorkerLaunch(generation, role, RoleClass.WRITER,
                RoleForm.FRESH, List.of(script.toString()), ENVIRONMENT, script.getParent(),
                fixture.base.resolve("run/jobs").resolve(generation), script, prompt, null, null, token,
                JobTokens.sha256Hex(token), "claude", version(), Generators.letterStrings(1, 16).next(), null, null,
                JsonDocument.parse(workerBlock().getBytes(StandardCharsets.UTF_8), "worker"));
        return new WorkerStart(launch, fixture.enrolment(), PROJECT, "worker:" + role, budgetSeconds,
                new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null), List.of(), null, RoleClass.WRITER,
                fixture.root.resolve(CoreGenerators.lowerCaseWords(4, 16).next()));
    }

    private String workerBlock() {
        return "{\"role\":\"" + role + "\"}";
    }

    /** @return the effective role of the refused worker */
    private EffectiveRole role() {
        var artifact = new RoleArtifact(1, role, Generators.letterStrings(4, 32).next(), RoleClass.WRITER,
                List.of("read_file"), "claude", "frontier", new EffortValue("high"), RoleForm.FRESH, 1,
                List.of("skill://pm/role/" + role + "/SKILL.md"), null, 60, null, new RoleArtifact.Questions(0, 0),
                Map.of());
        // Contract: the profile digest's wire form, sha256: and 64 lower-case hexadecimal digits
        return new EffectiveRole(artifact, "claude", "frontier", new EffortValue("high"), List.of(),
                Generators.integers(0, 99).next() + "." + Generators.integers(0, 99).next(), null,
                new RoleArtifact.Questions(0, 0), Map.of(), 400_000, 3, "sha256:" + "0".repeat(64));
    }

    /** @return a generated version of the form major.minor.patch */
    private static String version() {
        return RuntimeGenerators.versions().next();
    }

    /** The environment of the test worker: the allowlist of the fixture, as an EasyMock double. */
    private static SubprocessJobRunner.Environment environment() {
        SubprocessJobRunner.Environment environment = createMock(SubprocessJobRunner.Environment.class);
        expect(environment.of(anyObject(), anyObject())).andReturn(ENVIRONMENT).anyTimes();
        expect(environment.ofWorker(anyObject(), anyObject(), anyObject(), anyObject(), anyObject(), anyObject(),
                anyObject()))
                .andReturn(ENVIRONMENT).anyTimes();
        replay(environment);
        return environment;
    }
}
