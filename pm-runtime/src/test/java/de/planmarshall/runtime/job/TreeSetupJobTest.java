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

import static org.easymock.EasyMock.anyLong;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.makeThreadSafe;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.TreeRenewalPort;
import de.planmarshall.core.spi.TreeStatusPort;
import de.planmarshall.core.spi.TreeStatusPort.TreeStatus;
import de.planmarshall.core.store.GitMetadataBaselineStore;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordCodec;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.ArgumentSchema;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.Binding;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.Interpreter;
import de.planmarshall.core.store.ProjectEnrolment.ProjectScript;
import de.planmarshall.core.store.ProjectEnrolment.WorkerKind;
import de.planmarshall.core.store.ProjectEnrolment.WrapperName;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.launch.LaunchPrompt;
import de.planmarshall.runtime.launch.ResolvedSkill;
import de.planmarshall.runtime.launch.WorkerLaunch;
import de.planmarshall.runtime.log.RuntimeLogMessages.ERROR;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;
import de.planmarshall.runtime.security.JobTokens;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The project script that sets a new tree up (PM-EXEC-4, PM-EXT-5), over the runner of the product. The interpreter of
 * the fixture is a shell, and the script does what the file {@code mode} beside the project says; git is a mock of the two
 * ports that looks at the files of the tree and creates it again.
 * <p>
 * Contract literals that stay: the names of the files a script leaves, the members of its answer, the budget keys, the
 * outcome rows and the refusals.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The script that sets a new working tree up")
class TreeSetupJobTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(20);
    private static final Scope WORKSPACE = new Scope(Scope.Type.WORKSPACE, null);
    private static final Map<String, String> ENVIRONMENT = Map.of("PATH", "/usr/bin:/bin");
    private static final String TRACKED = "tracked.txt";
    private static final String SUCCEEDED =
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"done\",\"facts\":{},\"findings\":[]}";

    private static final String SCRIPT = """
            cat > @BESIDE@/input
            echo run >> @BESIDE@/runs
            mkdir -p generated
            while [ -e @BESIDE@/hold ]; do sleep 0.02; done
            case "$(cat @ROOT@/mode)" in
              escape) echo x > @ROOT@/escaped || exit 3 ;;
              tracked) echo more >> tracked.txt ;;
              secret) echo TOKEN=1 > .env ;;
              untracked) echo new > new.txt ;;
              killed) kill -9 $$ ;;
              broken) echo "no such fixture"; exit 1 ;;
              straggler) sleep 60 & echo $! > @BESIDE@/straggler; exit 1 ;;
              detached) setsid sleep 60 & echo $! > @BESIDE@/straggler; sleep 2; exit 1 ;;
              silent) exit 0 ;;
            esac
            echo "generated the sources"
            echo '@ANSWER@'
            """.replace("@ANSWER@", SUCCEEDED);

    private static final String BUILD = """
            #!/bin/sh
            echo build >> @BESIDE@/runs
            echo "[INFO] BUILD SUCCESS"
            """;

    /** A launcher that applies the write set with bubblewrap, in the shape of the real one. */
    private static final String CONFINING_LAUNCHER = """
            #!/bin/bash
            writes=(); only=()
            while [ "$1" != "--" ]; do
              case "$1" in
                --write) writes+=(--dev-bind-try "$2" "$2"); shift 2 ;;
                --read-only) only+=(--ro-bind-try "$2" "$2"); shift 2 ;;
                --read|--deny-read|--socket) shift 2 ;;
                *) shift ;;
              esac
            done
            shift
            exec setsid /bin/bash -c 'printf "{\\"pm_exec\\":\\"launched\\",\\"pid\\":%s,\\"process_started_at\\":\\"%s\\",\
            \\"confinement\\":\\"unavailable\\",\\"landlock_abi\\":null,\\"no_new_privs\\":true}\\n" "$$" \
            "$(date -u +%Y-%m-%dT%H:%M:%SZ)" >&2; exec "$@"' pm-exec bwrap --ro-bind / / "${writes[@]}" "${only[@]}" --chdir "$PWD" -- "$@"
            """;

    private final AtomicInteger renewals = new AtomicInteger();
    private final AtomicReference<List<TreeRenewalPort.Span>> written = new AtomicReference<>(List.of());
    private final AtomicReference<Path> asideIn = new AtomicReference<>();
    private final AtomicLong free = new AtomicLong(1000L << 30);
    private final AtomicReference<CountDownLatch> renewal = new AtomicReference<>(new CountDownLatch(0));
    private JobEnrolmentFixture fixture;
    private ProjectEnrolment enrolment;
    private Path tree;
    private Set<Path> live;
    private SubprocessJobRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        Files.writeString(fixture.tools.get(HostToolName.PYTHON3), "#!/bin/sh\nexec /bin/sh \"$1\"\n");
        Files.writeString(fixture.tools.get(HostToolName.GIT),
                inFixture("#!/bin/sh\nwhile [ -e @BESIDE@/hold-git ]; do sleep 0.02; done\n"));
        Files.writeString(fixture.root.resolve(JobEnrolmentFixture.SCRIPT_PATH), inFixture(SCRIPT));
        Files.writeString(fixture.root.resolve(JobEnrolmentFixture.MVNW), inFixture(BUILD));
        tree = fixture.root.resolve(".marshall/local/worktrees/plan");
        live = Set.of(tree);
        createTree(tree);
        enrolment = fixture.enrolment();
        mode("ok");
        enrol(WorkerKind.TREE_SETUP);
        runner = runner(git(), renewing());
    }

    @AfterEach
    void tearDown() throws IOException {
        Files.deleteIfExists(fixture.beside.resolve("hold"));
        Files.deleteIfExists(fixture.beside.resolve("hold-git"));
        renewal.get().countDown();
        for (var jobId : runner.runningJobs()) {
            runner.awaitSettled(jobId, SETTLE_TIMEOUT);
        }
        fixture.close();
    }

    private String inFixture(String script) {
        return script.replace("@BESIDE@", fixture.beside.toString()).replace("@ROOT@", fixture.root.toString());
    }

    private void createTree(Path directory) throws IOException {
        for (var file : List.of(JobEnrolmentFixture.MVNW, JobEnrolmentFixture.WRAPPER_PROPERTIES,
                JobEnrolmentFixture.SCRIPT_PATH)) {
            Files.createDirectories(directory.resolve(file).getParent());
            Files.copy(fixture.root.resolve(file), directory.resolve(file), StandardCopyOption.COPY_ATTRIBUTES);
        }
        assertTrue(directory.resolve(JobEnrolmentFixture.MVNW).toFile().setExecutable(true), "the wrapper is executable");
        Files.writeString(directory.resolve(TRACKED), TRACKED);
        Files.writeString(directory.resolve(".git"), "gitdir: " + createRecord(directory) + "\n");
    }

    private Path createRecord(Path directory) throws IOException {
        var metadata = Files.createDirectories(fixture.root.resolve(".git/worktrees").resolve(directory.getFileName()));
        Files.writeString(metadata.resolve("commondir"), "../..\n");
        Files.writeString(metadata.resolve("gitdir"), directory.resolve(".git") + "\n");
        return metadata;
    }

    private void mode(String mode) throws IOException {
        Files.writeString(fixture.root.resolve("mode"), mode);
    }

    private void enrol(WorkerKind kind) {
        var script = new ProjectScript(JobEnrolmentFixture.SCRIPT_PATH,
                JobEnrolmentFixture.sha256(fixture.root.resolve(JobEnrolmentFixture.SCRIPT_PATH)), Interpreter.PYTHON3,
                new Binding(kind, kind == WorkerKind.TREE_SETUP ? WorkerKind.TREE : "maven"), ArgumentSchema.any(), 60);
        enrolment = fixture.enrol(enrolment.toBuilder().projectScripts(new TreeMap<>(Map.of(fixture.scriptId, script)))
                .build());
    }

    /** As {@link #git()}, with a commit of the tree that the test moves. */
    private static TreeStatusPort git(AtomicReference<String> commit) throws IOException {
        TreeStatusPort port = createMock(TreeStatusPort.class);
        expect(port.read(anyObject())).andAnswer(() -> {
            var read = status((Path) getCurrentArguments()[0]);
            return new TreeStatus(commit.get() + read.worktreeSha(), read.changed(), read.untracked(), read.secrets());
        }).anyTimes();
        replay(port);
        return port;
    }

    private static TreeStatusPort git() throws IOException {
        TreeStatusPort port = createMock(TreeStatusPort.class);
        expect(port.read(anyObject())).andAnswer(() -> status((Path) getCurrentArguments()[0])).anyTimes();
        replay(port);
        return port;
    }

    private static TreeStatus status(Path directory) throws IOException {
        var changed = Files.readString(directory.resolve(TRACKED)).equals(TRACKED) ? List.<String>of() : List.of(TRACKED);
        var untracked = Stream.of("new.txt").filter(name -> Files.exists(directory.resolve(name))).toList();
        var secrets = Stream.of(".env").filter(name -> Files.exists(directory.resolve(name))).toList();
        return new TreeStatus("" + changed + untracked + secrets, changed, untracked, secrets);
    }

    private TreeRenewalPort renewing() throws IOException {
        TreeRenewalPort port = createMock(TreeRenewalPort.class);
        makeThreadSafe(port, false);
        port.renew(anyObject(), anyObject(), anyObject(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            var directory = (Path) getCurrentArguments()[1];
            asideIn.set(getCurrentArgument(2));
            written.set(getCurrentArgument(3));
            delete(directory);
            renewals.incrementAndGet();
            assertTrue(renewal.get().await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS), "the test releases it");
            createTree(directory);
            return null;
        }).anyTimes();
        replay(port);
        return port;
    }

    private static void delete(Path directory) throws IOException {
        try (var files = Files.walk(directory)) {
            for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }

    private SubprocessJobRunner runner(@Nullable TreeStatusPort status, @Nullable TreeRenewalPort renewing)
            throws IOException {
        return runner(status, renewing, Map.of(), new TerminationProtocol(ProcessGroupSignals.system()),
                SubprocessJobRunner.Supervision.VIRTUAL_THREADS);
    }

    private SubprocessJobRunner runner(@Nullable TreeStatusPort status, @Nullable TreeRenewalPort renewing,
            Map<SettlementStep.Name, SettlementStep> steps, TerminationProtocol termination,
            SubprocessJobRunner.Supervision supervision) throws IOException {
        return SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline(new RecordDefaultTemplates()))
                .launcher(new PmExecLauncher(FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT)))
                .termination(termination).supervision(supervision).settlementSteps(steps)
                .environment(environment()).probeEnvironment((candidate, jobId) -> ENVIRONMENT)
                .parser(new BuildOutputParser()).primitives(request -> Optional.empty())
                .treeStatus(status).treeRenewal(renewing).diskSpace(space()).build();
    }

    private DiskSpace space() throws IOException {
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        makeThreadSafe(reader, false);
        expect(reader.read(anyObject())).andAnswer(() -> new DiskSpace.Reading("disk", free.get(), 1000L << 30))
                .anyTimes();
        replay(reader);
        return new DiskSpace(fixture.base, InstantSource.system(), reader, FreeDiskSpaceSink.NONE);
    }

    private static SubprocessJobRunner.Environment environment() {
        SubprocessJobRunner.Environment environment = createMock(SubprocessJobRunner.Environment.class);
        expect(environment.of(anyObject(), anyObject())).andReturn(ENVIRONMENT).anyTimes();
        expect(environment.ofWorker(anyObject(), anyObject(), anyObject(), anyObject(), anyObject(), anyObject(),
                anyObject())).andReturn(ENVIRONMENT).anyTimes();
        replay(environment);
        return environment;
    }

    private JobRunner.StartResult start(JobId.Kind kind, String budgetKey, Path directory, JobRequest.Target target) {
        return runner.start(new JobRunner.StartRequest<>(kind, WORKSPACE, budgetKey, 60,
                new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null),
                new JobRequest(fixture.project, directory.toString(), live, Set.of(), target), null));
    }

    private JobId build(Path directory) {
        return started(start(JobId.Kind.BUILD, "maven:verify", directory,
                new JobRequest.WrapperBuild(WrapperName.MVNW, "verify", null)));
    }

    private static JobId started(JobRunner.StartResult result) {
        return assertInstanceOf(JobRunner.StartResult.Started.class, result, "the start answers a job").jobId();
    }

    private JobRecord settled(JobId jobId) {
        return runner.awaitSettled(jobId, SETTLE_TIMEOUT)
                .orElseThrow(() -> new AssertionError("job %s did not settle".formatted(jobId)));
    }

    private JobRecordStore store() {
        return JobRecordStore.ofProject(fixture.base, fixture.project);
    }

    private List<JobRecord> setups() {
        return store().records().stream().filter(job -> job.kind() == JobId.Kind.PROJECT_SCRIPT)
                .sorted(Comparator.comparing(JobRecord::createdAt)).toList();
    }

    private String log(JobRecord job) throws IOException {
        return Files.readString(store().logPath(job.jobId()));
    }

    private List<String> runs() throws IOException {
        var runs = fixture.beside.resolve("runs");
        return Files.exists(runs) ? Files.readAllLines(runs) : List.of();
    }

    private static void await(BooleanSupplier condition) {
        var deadline = System.nanoTime() + SETTLE_TIMEOUT.toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "the awaited state is reached in time");
            LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
        }
    }

    private WorkerStart worker() throws IOException {
        return worker(tree);
    }

    private WorkerStart worker(Path directory) throws IOException {
        var generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        var role = CoreGenerators.lowerCaseWords(4, 16).next();
        var token = Generators.letterStrings(16, 32).next();
        var program = fixture.beside.resolve("worker");
        Files.writeString(program, inFixture("#!/bin/sh\necho worker >> @BESIDE@/runs\n"));
        assertTrue(program.toFile().setExecutable(true), "the worker is executable");
        var promptText = Generators.letterStrings(3, 12).next();
        var prompt = new LaunchPrompt(promptText, ResolvedSkill.sha256(promptText), List.of(),
                promptText.getBytes(StandardCharsets.UTF_8).length);
        var launch = new WorkerLaunch(generation, role, RoleClass.WRITER, RoleForm.FRESH, List.of(program.toString()),
                ENVIRONMENT, directory, fixture.base.resolve("run/jobs").resolve(generation), program,
                prompt, null, null, token, JobTokens.sha256Hex(token), "claude",
                RuntimeGenerators.versions().next(), Generators.letterStrings(1, 16).next(), null, null,
                JsonDocument.parse("{}".getBytes(StandardCharsets.UTF_8), "worker"));
        return new WorkerStart(launch, enrolment, new Scope(Scope.Type.PROJECT, null), "worker:" + role, 60,
                new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null), List.of(), List.of(), List.of(),
                List.of(), null, RoleClass.WRITER, directory);
    }

    private static JobRunner.StartResult refused(String reason) {
        return new JobRunner.StartResult.Refused(reason);
    }

    /** Asks for a worker until its tree is ready, as the supervisor does at each of its passes. */
    private JobRunner.StartResult workerOnceReady() {
        var last = new AtomicReference<JobRunner.StartResult>();
        await(() -> {
            try {
                last.set(runner.startWorker(worker()));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            return !refused("tree_preparing").equals(last.get());
        });
        return last.get();
    }

    @Test
    @DisplayName("it runs once before the first build of the tree, as a job of its own, also after a start of the runtime")
    void runsOnce() throws Exception {
        var first = settled(build(tree));
        var second = settled(build(tree));
        runner = runner(git(), renewing());
        var afterStart = settled(build(tree));

        var setup = setups().getFirst();
        assertAll(
                () -> assertTrue(Stream.of(first, second, afterStart).allMatch(job -> job.fate() == Fate.SUCCEEDED),
                        "every build ran to its end"),
                () -> assertEquals(List.of("run", "build", "build", "build"), runs(), "the script ran once and first"),
                () -> assertEquals(Fate.SUCCEEDED, setup.fate(), "its answer is the evidence of its success"),
                () -> assertEquals(7, setup.outcomeRow(), "the table decided its success"),
                () -> assertEquals("project_script:" + fixture.scriptId, setup.budgetKey(), "it has its own budget key"),
                () -> assertEquals(60, setup.budgetSeconds(), "its budget is the enrolled maximum"),
                () -> assertEquals(tree.toString(), setup.tree(), "its record names the tree"),
                () -> assertEquals(tree.toString(), first.tree(), "the record of the build names the tree"));
    }

    @Test
    @DisplayName("it reads the payload of the input schema for its tree")
    void readsItsInput() throws Exception {
        settled(build(tree));

        var input = Files.readString(fixture.beside.resolve("input"));
        assertAll(
                () -> assertTrue(input.contains("\"worker_kind\":\"tree_setup\""), "the input names the worker kind"),
                () -> assertTrue(input.contains("\"worktree_path\":\"" + tree + "\""), "the input names the tree"),
                () -> assertTrue(input.contains("\"worktree_sha\":\"[][][]\""), "the input has the digest git gave"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"tracked, 9, changed the tracked file: tracked.txt", "secret, 9, whose name marks a secret: .env",
            "untracked, 9, git does not ignore: new.txt", "killed, 10, ''", "broken, 10, no such fixture"})
    @DisplayName("a run that leaves more than ignored files, or does not end, fails; the next attempt has a tree created anew")
    void failedRun(String mode, int row, String said) throws Exception {
        mode(mode);
        var identity = TreePreparation.identityOf(tree);

        var build = settled(build(tree));
        var renewedBefore = renewals.get();
        mode("ok");
        var next = settled(build(tree));

        var setup = setups().getFirst();
        assertAll(
                () -> assertEquals(Fate.FAILED, setup.fate(), "the run of the script failed"),
                () -> assertEquals(row, setup.outcomeRow(), "the row names the kind of the failure"),
                () -> assertTrue(log(setup).contains(said), "the log of the script names the cause"),
                () -> assertEquals(Fate.FAILED, build.fate(), "the build that needed it failed"),
                () -> assertNull(build.spawnedAt(), "the build was never started"),
                () -> assertTrue(log(build).contains(said), "the build has the log of the script"),
                () -> assertEquals(0, renewedBefore, "nothing is removed before the next attempt"),
                () -> assertEquals(1, renewals.get(), "the next attempt created the tree anew"),
                () -> assertNotEquals(identity, TreePreparation.identityOf(tree), "the tree is another one"),
                () -> assertFalse(Files.exists(tree.resolve(".env")), "nothing of the failed run is left"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next build ran to its end"),
                () -> assertEquals(List.of("run", "run", "build"), runs(), "the script ran again before the build"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.TREE_RENEWED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("the confinement refuses a write into the checkout, and the script still writes its tree")
    void writesIntoCheckout() throws Exception {
        assumeTrue(new ProcessBuilder("/bin/sh", "-c", "bwrap --ro-bind / / true").start().waitFor() == 0,
                "bubblewrap confines a process on this machine");
        Files.writeString(fixture.base.resolve("home/bin/pm-exec"), CONFINING_LAUNCHER);
        mode("escape");

        settled(build(tree));
        mode("ok");
        settled(build(tree));

        var setups = setups();
        assertAll(
                () -> assertEquals(List.of(Fate.FAILED, Fate.SUCCEEDED), setups.stream().map(JobRecord::fate).toList(),
                        "the write into the checkout ended the run"),
                () -> assertTrue(log(setups.getFirst()).contains("escaped: Read-only file system"),
                        "the system refused the write"),
                () -> assertFalse(Files.exists(fixture.root.resolve("escaped")), "the checkout has no new file"),
                () -> assertTrue(Files.isDirectory(tree.resolve("generated")), "the script wrote into its tree"));
    }

    @Test
    @DisplayName("a script that gives no answer set nothing up, and a start of the runtime does not forget it")
    void noAnswer() throws Exception {
        mode("silent");
        var build = settled(build(tree));
        var setup = setups().getFirst();
        mode("ok");
        runner = runner(git(), renewing());

        var next = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.INDETERMINATE, setup.fate(), "an exit code alone is no success"),
                () -> assertEquals(Fate.FAILED, build.fate(), "the build that needed it failed"),
                () -> assertEquals(1, renewals.get(), "the record made the new runtime create the tree anew"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next build ran to its end"));
    }

    /** Writes the record a start of the runtime leaves of a job that had no process yet, in one step. */
    private void cutOffByRestart(JobRecord job) {
        var killed = job.toBuilder().status(Status.ENDED).fate(Fate.KILLED).outcomeRow(4).signal("runtime_restart")
                .pid(null).processStartedAt(null).spawnedAt(null).exitCode(null).childWallMs(null)
                .endedAt(Instant.now()).build();
        try {
            var cutOff = Files.write(fixture.beside.resolve(job.jobId().value()), JobRecordCodec.write(killed));
            Files.move(cutOff, store().recordPath(job.jobId()), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("a build that waited for a failed script is no work, also when the runtime ends before its record")
    void endedBeforeTheRecord() throws Exception {
        var waited = new AtomicReference<JobRecord>();
        SettlementStep step = createMock(SettlementStep.class);
        makeThreadSafe(step, true);
        expect(step.name()).andReturn(SettlementStep.Name.METRICS_ROW).anyTimes();
        expect(step.run(anyObject())).andAnswer(() -> {
            if (waited.get() == null) {
                // the script has its record, and that of the build cannot be written any more
                var build = store().records().stream().filter(job -> job.status() == Status.QUEUED).findFirst();
                Files.writeString(store().recordPath(build.orElseThrow().jobId()), "{");
                waited.set(build.get());
            }
            return new SettlementStep.Outcome.Done("done");
        }).anyTimes();
        replay(step);
        runner = runner(git(), renewing(), Map.of(SettlementStep.Name.METRICS_ROW, step),
                new TerminationProtocol(ProcessGroupSignals.system()), SubprocessJobRunner.Supervision.VIRTUAL_THREADS);
        mode("broken");
        build(tree);
        await(() -> !TestLoggerFactory.getTestHandler().resolveLogMessagesContaining(TestLogLevel.ERROR,
                ERROR.JOB_SETTLEMENT_STEP_FAILED.resolveIdentifierString()).isEmpty());
        cutOffByRestart(waited.get());
        mode("ok");
        runner = runner(git(), renewing());

        var next = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next build ran to its end"),
                () -> assertEquals(1, renewals.get(), "the tree was created anew before it"),
                () -> assertEquals(List.of("run", "run", "build"), runs(), "the script ran again before the build"));
    }

    @Test
    @DisplayName("a build a stop of the runtime cut off at its launch keeps its tree: its log is there with the process")
    void cutOffAtLaunch() throws Exception {
        enrol(WorkerKind.LOG_PARSER);
        cutOffByRestart(settled(build(tree)));
        enrol(WorkerKind.TREE_SETUP);
        runner = runner(git(), renewing());

        settled(build(tree));

        assertAll(
                () -> assertEquals(List.of("build", "build"), runs(), "the script never ran in the tree"),
                () -> assertEquals(0, renewals.get(), "the tree was not removed"));
    }

    @Test
    @DisplayName("a tree that is created anew leaves its files where no worker and no upstream server may read")
    void asideIsClosed() throws Exception {
        mode("broken");
        settled(build(tree));
        mode("ok");
        settled(build(tree));

        var secret = asideIn.get().resolve("plan-1").resolve(".env");
        var composer = JobConfinementComposer.standard(fixture.base);
        var home = fixture.beside.resolve("home");
        var worker = composer.forJob(enrolment, new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), RoleClass.WRITER, tree, false);
        var server = composer.forUpstreamServer(enrolment,
                new UpstreamServerScope(Generators.letterStrings(3, 9).next(), null, tree), List.of(), home);
        var granted = Stream.of(worker, server)
                .flatMap(confinement -> Stream.concat(confinement.readPaths().stream(), confinement.writePaths().stream()))
                .filter(secret::startsWith).toList();
        assertAll(
                () -> assertEquals(List.of(), granted, "no grant reaches a file of the tree"),
                () -> assertTrue(asideIn.get().endsWith(fixture.project), "the place names the project"));
    }

    @Test
    @DisplayName("a tree whose commit has no such script is used as it is, and one WARN says so")
    void commitWithoutScript() throws Exception {
        Files.delete(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH));

        var first = settled(build(tree));
        var worker = settled(started(runner.startWorker(worker())));
        var second = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, first.fate(), "the build ran to its end"),
                () -> assertEquals(Status.ENDED, worker.status(), "a worker starts there as well"),
                () -> assertEquals(Fate.SUCCEEDED, second.fate(), "the next build ran to its end"),
                () -> assertEquals(List.of("build", "worker", "build"), runs(), "no script ran in the tree"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_SET_UP.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a tree whose commit has another version of the script is refused")
    void commitWithOtherScript() throws Exception {
        Files.writeString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH), "exit 0\n");

        var build = settled(build(tree));

        assertAll(
                () -> assertEquals("executable_digest_mismatch", build.refusalReason(), "the build is refused"),
                () -> assertEquals(List.of(), runs(), "nothing ran in the tree"));
    }

    @Test
    @DisplayName("a plan that took the present base after its script was refused is set up, without a start of the runtime")
    void presentBaseTaken() throws Exception {
        var commit = new AtomicReference<>("old");
        runner = runner(git(commit), renewing());
        var enrolled = Files.readString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH));
        Files.writeString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH), "exit 0\n");
        var refused = settled(build(tree));
        // a merge of the base: another commit, with the script the operator confirmed
        Files.writeString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH), enrolled);
        commit.set("new");

        var build = settled(build(tree));

        assertAll(
                () -> assertEquals("executable_digest_mismatch", refused.refusalReason(), "the old version is refused"),
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build of the new commit ran"),
                () -> assertEquals(List.of("run", "build"), runs(), "the script ran before it"));
    }

    @Test
    @DisplayName("what was installed for the old commit is installed again for the new one, before its script runs")
    void installedForTheNewCommit() throws Exception {
        withNpm();
        var commit = new AtomicReference<>("old");
        runner = runner(git(commit), renewing());
        var enrolled = Files.readString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH));
        Files.writeString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH), "exit 0\n");
        settled(build(tree));
        var before = runs();
        Files.writeString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH), enrolled);
        Files.writeString(tree.resolve("package-lock.json"), "{\"lockfileVersion\":3,\"packages\":{}}");
        commit.set("new");

        var build = settled(build(tree));

        assertAll(
                () -> assertEquals(List.of("install"), before, "the script of the old commit was refused"),
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build of the new commit ran"),
                () -> assertEquals(List.of("install", "install", "run", "build"), runs(),
                        "the script ran after the new installation"));
    }

    @Test
    @DisplayName("a commit that moves right before the script starts has its dependencies installed first")
    void movedRightBeforeTheScript() throws Exception {
        withNpm();
        var commit = new AtomicReference<>("old");
        TreeStatusPort moving = createMock(TreeStatusPort.class);
        makeThreadSafe(moving, false);
        expect(moving.read(anyObject())).andAnswer(() -> {
            // the thread of a preparation reads the tree for the first time right before it starts the script
            if (Thread.currentThread().getName().startsWith("prepare-")) {
                commit.set("new");
            }
            return new TreeStatus(commit.get(), List.of(), List.of(), List.of());
        }).anyTimes();
        replay(moving);
        runner = runner(moving, renewing());

        var build = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build of the new commit ran"),
                () -> assertEquals(List.of("install", "install", "run", "build"), runs(),
                        "the script ran after the new installation"));
    }

    @Test
    @DisplayName("a renewal asks no file system whether a surviving process still lives in its tree")
    void renewalBesideASurvivor() throws Exception {
        mode("broken");
        settled(build(tree));
        mode("ok");
        var survives = new AtomicBoolean();
        var renewing = new CountDownLatch(1);
        var given = new CountDownLatch(1);
        var passed = new CountDownLatch(1);
        runner = runner(git(), renewing(), Map.of(), outliving(survives), holding(renewing, given, passed));
        Files.createFile(fixture.beside.resolve("hold-git"));
        var git = started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var build = build(tree);
        survives.set(true);
        runner.cancel(git, JobRunner.CancelCause.ENGINE_CANCEL);
        settled(git);
        // the end of the git job asks for a pass over the held jobs, which looks for the tree at its path
        assertTrue(passed.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS), "the pass after the git job ended");
        // a look at the file system would now lead to another path, on which nobody is known to live
        var worktrees = tree.getParent();
        var elsewhere = fixture.beside.resolve("elsewhere");
        Files.move(worktrees, elsewhere);
        Files.createSymbolicLink(worktrees, elsewhere);

        renewing.countDown();
        assertTrue(given.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS), "the renewal was asked for");
        var beside = renewals.get();
        Files.delete(worktrees);
        Files.move(elsewhere, worktrees);
        survives.set(false);
        Files.delete(fixture.beside.resolve("hold-git"));
        await(() -> !runner.occupied(tree));
        runner.admitHeld();

        var ended = settled(build);
        assertAll(
                () -> assertEquals(0, beside, "the tree of the surviving process was not created anew"),
                () -> assertEquals(Fate.SUCCEEDED, ended.fate(), "the build ran once the process was gone"),
                () -> assertEquals(1, renewals.get(), "the tree was created anew before it"));
    }

    /** A protocol whose signals reach no process while the switch is on; its grace period passes on a clock of its own. */
    private static TerminationProtocol outliving(AtomicBoolean survives) {
        var system = ProcessGroupSignals.system();
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        makeThreadSafe(signals, false);
        expect(signals.signalGroup(anyLong(), anyObject(ProcessGroupSignals.Signal.class))).andAnswer(
                () -> survives.get() ? new ProcessGroupSignals.Delivered()
                        : system.signalGroup(getCurrentArgument(0), getCurrentArgument(1))).anyTimes();
        replay(signals);
        var now = new AtomicReference<>(Instant.now());
        return new TerminationProtocol(signals, now::get, pause -> now.updateAndGet(instant -> instant.plus(pause)),
                Duration.ofMillis(300));
    }

    /**
     * Holds each preparation until the first latch opens, opens the second when one has ended and the third when a pass
     * over the held jobs has.
     */
    private static SubprocessJobRunner.Supervision holding(CountDownLatch until, CountDownLatch ended,
            CountDownLatch passed) {
        SubprocessJobRunner.Supervision supervision = createMock(SubprocessJobRunner.Supervision.class);
        makeThreadSafe(supervision, false);
        supervision.start(anyString(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            String name = getCurrentArgument(0);
            Runnable task = getCurrentArgument(2);
            SubprocessJobRunner.Supervision.VIRTUAL_THREADS.start(name, getCurrentArgument(1), () -> {
                var prepares = name.startsWith("prepare-");
                if (prepares) {
                    awaitOpen(until);
                }
                task.run();
                if (prepares) {
                    ended.countDown();
                } else if ("admit-held".equals(name)) {
                    passed.countDown();
                }
            });
            return null;
        }).anyTimes();
        replay(supervision);
        return supervision;
    }

    private static void awaitOpen(CountDownLatch latch) {
        try {
            assertTrue(latch.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS), "the test lets the preparation go");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    @Test
    @DisplayName("a tree that moved to a commit without the script has none to run, and a WARN says why")
    void movedToCommitWithoutScript() throws Exception {
        var commit = new AtomicReference<>("old");
        runner = runner(git(commit), renewing());
        Files.writeString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH), "exit 0\n");
        settled(build(tree));
        Files.delete(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH));
        commit.set("new");

        var build = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the tree is used as it is"),
                () -> assertEquals(List.of("build"), runs(), "no script ran before the build"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "its commit has no file at the enrolled path"));
    }

    @Test
    @DisplayName("a tree in which a build ran before the script was enrolled is left alone, also after a start")
    void enrolledLater() throws Exception {
        enrol(WorkerKind.LOG_PARSER);
        settled(build(tree));
        enrol(WorkerKind.TREE_SETUP);

        settled(build(tree));
        runner = runner(git(), renewing());
        settled(build(tree));

        assertEquals(List.of("build", "build", "build"), runs(), "the script never ran in the tree");
    }

    @Test
    @DisplayName("a tree in which a worker ran before the script was enrolled is left alone")
    void enrolledAfterWorker() throws Exception {
        enrol(WorkerKind.LOG_PARSER);
        settled(started(runner.startWorker(worker())));
        enrol(WorkerKind.TREE_SETUP);

        settled(build(tree));
        var worker = started(runner.startWorker(worker()));
        settled(worker);
        runner = runner(git(), renewing());
        settled(build(tree));

        assertEquals(List.of("worker", "build", "worker", "build"), runs(), "the script never ran in the tree");
    }

    @Test
    @DisplayName("the record of a worker alone keeps the script out of its tree after a start of the runtime")
    void enrolledAfterWorkerAndStart() throws Exception {
        enrol(WorkerKind.LOG_PARSER);
        settled(started(runner.startWorker(worker())));
        enrol(WorkerKind.TREE_SETUP);
        runner = runner(git(), renewing());

        settled(build(tree));

        assertEquals(List.of("worker", "build"), runs(), "the script never ran in the tree");
    }

    @Test
    @DisplayName("a tree that differs from its commit is somebody's work: nothing runs there and nothing is removed")
    void changedTree() throws Exception {
        Files.writeString(tree.resolve("new.txt"), Generators.nonBlankStrings().next());

        var build = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build ran without the script"),
                () -> assertEquals(List.of("build"), runs(), "the script did not run"),
                () -> assertEquals(0, renewals.get(), "the tree was not removed"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_SET_UP.resolveIdentifierString()));
    }

    @Test
    @DisplayName("it never runs in the checkout")
    void notInCheckout() {
        assertTrue(fixture.root.resolve(JobEnrolmentFixture.MVNW).toFile().setExecutable(true),
                "the wrapper of the checkout is executable");
        var build = settled(build(fixture.root));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build ran in the checkout"),
                () -> assertEquals(List.of("build"), runs(), "the script did not run"));
    }

    @Test
    @DisplayName("the first worker of a tree waits for it, and the one after a failure starts in a tree created anew")
    void firstWorker() throws Exception {
        mode("broken");
        var asked = runner.startWorker(worker());
        await(() -> setups().stream().anyMatch(job -> job.status() == Status.ENDED) && runner.runningJobs().isEmpty());
        var second = worker();
        var failure = assertThrows(TreeNotSetUpException.class, () -> runner.startWorker(second),
                "the failure is the refusal of the next start");
        mode("ok");
        var again = runner.startWorker(worker());

        settled(started(workerOnceReady()));

        assertAll(
                () -> assertEquals(refused("tree_preparing"), asked, "the first start waits for the script"),
                () -> assertTrue(failure.getMessage().contains("no such fixture"), "the refusal has the script's output"),
                () -> assertEquals(refused("tree_preparing"), again, "the start after the failure tries again"),
                () -> assertEquals(1, renewals.get(), "the tree was created anew once"),
                () -> assertEquals(List.of("run", "run", "worker"), runs(), "the worker ran after the script"));
    }

    @Test
    @DisplayName("two builds wait for one run, and a job of the runtime alone runs the script")
    void oneRun() throws Exception {
        Files.createFile(fixture.beside.resolve("hold"));
        var first = build(tree);
        var second = build(tree);
        await(() -> !setups().isEmpty());
        var waiting = List.of(store().read(first).orElseThrow().status(), store().read(second).orElseThrow().status());
        var call = start(JobId.Kind.PROJECT_SCRIPT, "project_script:" + fixture.scriptId, tree,
                new JobRequest.ProjectScriptCall(fixture.scriptId, new Binding(WorkerKind.TREE_SETUP, WorkerKind.TREE),
                        new JobRequest.Fields(new TreeMap<>())));
        Files.delete(fixture.beside.resolve("hold"));

        settled(first);
        settled(second);

        assertAll(
                () -> assertEquals(List.of(Status.QUEUED, Status.QUEUED), waiting, "both builds wait for the script"),
                () -> assertEquals(refused("verb_not_supported"), call, "a caller cannot ask for the script"),
                () -> assertEquals(List.of("run", "build", "build"), runs(), "the script ran once and first"));
    }

    @Test
    @DisplayName("while a tree is created anew a build waits, and a removal of the tree is refused")
    void duringRenewal() throws Exception {
        mode("broken");
        settled(build(tree));
        mode("ok");
        renewal.set(new CountDownLatch(1));
        var first = build(tree);
        await(() -> renewals.get() == 1);

        var removal = start(JobId.Kind.GIT, "git:worktree-remove", fixture.root, new JobRequest.HostToolCall(
                HostToolName.GIT, List.of("worktree", "remove", tree.toString())));
        var occupied = runner.occupied(tree);
        var worker = runner.startWorker(worker());
        renewal.get().countDown();

        var ended = settled(first);
        assertAll(
                () -> assertEquals(refused("tree_occupied"), removal, "the removal is refused"),
                () -> assertTrue(occupied, "the tree counts as occupied"),
                () -> assertEquals(refused("tree_preparing"), worker, "a worker waits for the tree"),
                () -> assertEquals(Fate.SUCCEEDED, ended.fate(), "the waiting build ran afterwards"),
                () -> assertFalse(runner.occupied(tree), "the tree is free again"));
    }

    @Test
    @DisplayName("a tree that cannot be created anew ends what waits for it with that reason")
    void notRenewed() throws Exception {
        TreeRenewalPort failing = createMock(TreeRenewalPort.class);
        failing.renew(anyObject(), anyObject(), anyObject(), anyObject(), anyObject());
        expectLastCall().andThrow(new IOException("the tree is locked")).anyTimes();
        replay(failing);
        runner = runner(git(), failing);
        mode("broken");
        settled(build(tree));

        var build = settled(build(tree));
        var worker = runner.startWorker(worker());
        var refusal = workerOnceReady();

        assertAll(
                () -> assertEquals(Fate.REFUSED, build.fate(), "the build is refused"),
                () -> assertEquals("tree_not_renewed", build.refusalReason(), "its record names the reason"),
                () -> assertEquals(refused("tree_preparing"), worker, "the worker asks for the renewal first"),
                () -> assertEquals(refused("tree_not_renewed"), refusal, "the worker learns the reason"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_RENEWED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("without an answer of git nothing starts in a tree of a project with such a script")
    void unreadTree() throws Exception {
        TreeStatusPort failing = createMock(TreeStatusPort.class);
        expect(failing.read(anyObject())).andThrow(new IOException("no index")).anyTimes();
        replay(failing);
        var build = new JobRequest.WrapperBuild(WrapperName.MVNW, "verify", null);
        runner = runner(failing, renewing());
        var unread = start(JobId.Kind.BUILD, "maven:verify", tree, build);
        var worker = runner.startWorker(worker());
        runner = runner(null, null);
        var unwired = start(JobId.Kind.BUILD, "maven:verify", tree, build);

        assertAll(
                () -> assertEquals(refused("tree_not_read"), unread, "the build is refused"),
                () -> assertEquals(refused("tree_not_read"), worker, "the worker is refused"),
                () -> assertEquals(refused("tree_not_read"), unwired, "without the ports the build is refused"),
                () -> assertEquals(List.of(), runs(), "nothing ran in the tree"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_READ.resolveIdentifierString()));
    }

    @Test
    @DisplayName("where the files of a tree went that was moved aside is logged")
    void movedAside() throws Exception {
        var place = fixture.root.resolve("aside");
        TreeRenewalPort port = createMock(TreeRenewalPort.class);
        port.renew(anyObject(), anyObject(), anyObject(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            Consumer<Path> setAside = getCurrentArgument(4);
            setAside.accept(place);
            throw new IOException("no space left");
        });
        replay(port);
        runner = runner(git(), port);
        mode("broken");
        settled(build(tree));

        settled(build(tree));

        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, WARN.TREE_SET_ASIDE.format(tree, place));
    }

    /** A renewal that deletes the tree and stops before it is there again, the first {@code times} times. */
    private TreeRenewalPort stopping(int times) throws IOException {
        TreeRenewalPort port = createMock(TreeRenewalPort.class);
        makeThreadSafe(port, false);
        port.renew(anyObject(), anyObject(), anyObject(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            var directory = (Path) getCurrentArguments()[1];
            delete(directory);
            Files.createDirectories(directory);
            if (renewals.incrementAndGet() <= times) {
                throw new IOException("no space left");
            }
            createTree(directory);
            return null;
        }).anyTimes();
        replay(port);
        return port;
    }

    @ParameterizedTest(name = "after a start of the runtime: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("a renewal that stopped halfway is done again by the next build, and nothing runs in what it left")
    void stoppedRenewal(boolean restarted) throws Exception {
        var port = stopping(1);
        runner = runner(git(), port);
        mode("broken");
        settled(build(tree));
        mode("ok");
        var stopped = settled(build(tree));
        var left = Files.exists(tree.resolve(".git"));
        if (restarted) {
            runner = runner(git(), port);
        }

        var next = settled(build(tree));

        assertAll(
                () -> assertEquals("tree_not_renewed", stopped.refusalReason(), "the renewal stopped halfway"),
                () -> assertFalse(left, "it left a directory that is no working tree"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next build ran to its end"),
                () -> assertEquals(2, renewals.get(), "the tree was created anew before it"),
                () -> assertEquals(List.of("run", "run", "build"), runs(), "the script ran before the build"));
    }

    @Test
    @DisplayName("a worker starts in no tree whose creation was stopped, and the renewal is done again first")
    void stoppedAddition() throws Exception {
        runner = runner(git(), stopping(0));
        mode("broken");
        settled(build(tree));
        mode("ok");
        Files.writeString(fixture.root.resolve(".git/worktrees/plan/locked"), "initializing\n");
        Files.delete(tree.resolve(TRACKED));
        var asked = runner.startWorker(worker());
        Files.deleteIfExists(fixture.root.resolve(".git/worktrees/plan/locked"));

        settled(started(workerOnceReady()));

        assertAll(
                () -> assertEquals(refused("tree_preparing"), asked, "the worker waits for the renewal"),
                () -> assertEquals(1, renewals.get(), "the tree was created anew"),
                () -> assertEquals(List.of("run", "run", "worker"), runs(), "the worker ran after the script"));
    }

    @Test
    @DisplayName("a directory that is no complete tree and that no script failed in is refused")
    void incompleteTree() throws Exception {
        Files.delete(tree.resolve(".git"));

        var build = start(JobId.Kind.BUILD, "maven:verify", tree,
                new JobRequest.WrapperBuild(WrapperName.MVNW, "verify", null));

        assertAll(
                () -> assertEquals(refused("tree_not_read"), build, "nothing starts there"),
                () -> assertEquals(0, renewals.get(), "nothing of the tree is removed"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_READ.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a file of its entry that cannot be read while a tree is created anew holds no other job")
    void unreadableDuringRenewal() throws Exception {
        var root = fixture.root.toRealPath();
        var baseline = GitMetadataBaselineStore.of(new ProjectStore(fixture.base, fixture.project));
        new GitMetadataGuard().rebaseline(root, baseline);
        var during = new AtomicReference<JobRunner.StartResult>();
        TreeRenewalPort port = createMock(TreeRenewalPort.class);
        makeThreadSafe(port, false);
        port.renew(anyObject(), anyObject(), anyObject(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            // a directory in its place cannot be read as the file, like one that is deleted after it was listed
            var file = root.resolve(".git/worktrees/plan/commondir");
            Files.delete(file);
            Files.createDirectory(file);
            during.set(gitStatus());
            Files.delete(file);
            delete((Path) getCurrentArguments()[1]);
            createTree((Path) getCurrentArguments()[1]);
            return null;
        });
        replay(port);
        runner = runner(git(), port);
        mode("broken");
        settled(build(tree));
        mode("ok");

        settled(build(tree));

        assertAll(
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, during.get(), "a git job beside it starts"),
                () -> assertInstanceOf(GitMetadataGuard.Unchanged.class, new GitMetadataGuard().verify(root, baseline),
                        "nothing is a difference after it"));
    }

    @Test
    @DisplayName("the files of a tree whose renewal stopped are no change of the git metadata")
    void metadataDuringRenewal() throws Exception {
        var root = fixture.root.toRealPath();
        var baseline = GitMetadataBaselineStore.of(new ProjectStore(fixture.base, fixture.project));
        new GitMetadataGuard().rebaseline(root, baseline);
        runner = runner(git(), stopping(1));
        mode("broken");
        settled(build(tree));
        settled(build(tree));
        var git = new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"));

        var during = start(JobId.Kind.GIT, "git:status", fixture.root, git);
        Files.writeString(fixture.root.resolve(".git/config"), Generators.nonBlankStrings().next());
        var changed = start(JobId.Kind.GIT, "git:status", fixture.root, git);

        assertAll(
                () -> assertEquals(1, renewals.get(), "the renewal stopped halfway"),
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, during, "a git job of the project starts"),
                () -> assertEquals(refused("git_metadata_changed"), changed, "another change still holds the project"));
    }

    @Test
    @DisplayName("a renewal moves the baseline over the files of its tree")
    void baselineAfterRenewal() throws Exception {
        var root = fixture.root.toRealPath();
        var baseline = GitMetadataBaselineStore.of(new ProjectStore(fixture.base, fixture.project));
        var link = tree.resolve(".git");
        var kept = Files.readString(link);
        var entry = fixture.root.resolve(".git/worktrees/plan");
        mode("broken");
        settled(build(tree));
        delete(entry);
        Files.delete(link);
        new GitMetadataGuard().rebaseline(root, baseline);
        createRecord(tree);
        Files.writeString(link, kept);
        // the parts of this tree are the only difference; the renewal is what makes them known
        Files.delete(link);
        mode("ok");

        settled(build(tree));

        assertInstanceOf(GitMetadataGuard.Unchanged.class, new GitMetadataGuard().verify(root, baseline),
                "the baseline has the files of the new tree");
    }

    @Test
    @DisplayName("a worktree this process creates and removes is no change of the git metadata, before or after it")
    void changeInTheProcess() throws Exception {
        var root = fixture.root.toRealPath();
        var baseline = GitMetadataBaselineStore.of(new ProjectStore(fixture.base, fixture.project));
        new GitMetadataGuard().rebaseline(root, baseline);
        var planning = root.resolve(".marshall/local/worktrees/planning-plan");
        var during = new AtomicReference<JobRunner.StartResult>();

        var created = runner.changingWorktree(enrolment, planning, () -> {
            createdTree(planning);
            during.set(gitStatus());
            return new PlanWorktrees.Outcome.Done<>(true);
        });
        var afterCreation = gitStatus();
        var removed = runner.changingWorktree(enrolment, planning, () -> {
            deletedTree(planning);
            return new PlanWorktrees.Outcome.Done<>(true);
        });
        var afterRemoval = gitStatus();

        assertAll(
                () -> assertEquals(new PlanWorktrees.Outcome.Done<>(true), created, "the creation is carried out"),
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, during.get(), "a job beside it starts"),
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, afterCreation, "a job after it starts"),
                () -> assertEquals(new PlanWorktrees.Outcome.Done<>(true), removed, "the removal is carried out"),
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, afterRemoval, "a job starts then as well"));
    }

    @Test
    @DisplayName("an entry git has not written yet holds no job and no baseline while the process creates its worktree")
    void halfAnEntryInTheProcess() throws Exception {
        var root = fixture.root.toRealPath();
        var baseline = GitMetadataBaselineStore.of(new ProjectStore(fixture.base, fixture.project));
        var entries = root.resolve(".git/worktrees");
        var planning = root.resolve(".marshall/local/worktrees/planning-plan");
        settled(build(tree));
        // the first worker of the project: its start takes the baseline
        var worker = worker();
        var first = new AtomicReference<JobRunner.StartResult>();
        var own = new AtomicReference<JobRunner.StartResult>();
        var foreign = new AtomicReference<JobRunner.StartResult>();

        runner.changingWorktree(enrolment, planning, () -> {
            createdDirectory(entries.resolve("planning-plan"));
            first.set(runner.startWorker(worker));
            own.set(gitStatus());
            createdDirectory(entries.resolve("foreign"));
            foreign.set(gitStatus());
            deletedDirectory(entries.resolve("foreign"));
            createdTree(planning);
            return new PlanWorktrees.Outcome.Done<>(true);
        });
        var afterwards = gitStatus();

        assertAll(
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, first.get(), "the worker starts beside it"),
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, own.get(), "a git job starts beside it"),
                () -> assertEquals(refused("git_metadata_changed"), foreign.get(), "another entry holds the project"),
                () -> assertInstanceOf(JobRunner.StartResult.Started.class, afterwards, "a job starts after it as well"),
                () -> assertInstanceOf(GitMetadataGuard.Unchanged.class, new GitMetadataGuard().verify(root, baseline),
                        "the baseline has the files of the tree"));
    }

    @Test
    @DisplayName("a changed git metadata refuses the change of a worktree, and a failed change moves no baseline")
    void changeInTheProcessRefused() throws Exception {
        var root = fixture.root.toRealPath();
        var baseline = GitMetadataBaselineStore.of(new ProjectStore(fixture.base, fixture.project));
        new GitMetadataGuard().rebaseline(root, baseline);
        var planning = root.resolve(".marshall/local/worktrees/planning-plan");
        var reason = Generators.nonBlankStrings().next();
        var calls = new AtomicInteger();

        var failed = runner.changingWorktree(enrolment, planning, () -> {
            createdTree(planning);
            return new PlanWorktrees.Outcome.Failed<>(reason);
        });
        var refused = runner.changingWorktree(enrolment, planning,
                () -> new PlanWorktrees.Outcome.Done<>(calls.incrementAndGet()));

        assertAll(
                () -> assertEquals(new PlanWorktrees.Outcome.Failed<>(reason), failed, "the failure is passed on"),
                () -> assertEquals(new PlanWorktrees.Outcome.Failed<>("git_metadata_changed"), refused,
                        "what the failure left is a difference"),
                () -> assertEquals(0, calls.get(), "the refused change is not carried out"));
    }

    private JobRunner.StartResult gitStatus() {
        return start(JobId.Kind.GIT, "git:status", fixture.root,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status")));
    }

    private void createdTree(Path directory) {
        try {
            createTree(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void createdDirectory(Path directory) {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void deletedDirectory(Path directory) {
        try {
            delete(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void deletedTree(Path directory) {
        try {
            delete(fixture.root.resolve(".git/worktrees").resolve(directory.getFileName()));
            delete(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("a tree that is older than a record nobody can read may be in use: the script does not run there")
    void unreadableRecord() throws Exception {
        enrol(WorkerKind.LOG_PARSER);
        var first = settled(build(tree));
        Files.writeString(store().recordPath(first.jobId()), "{");
        enrol(WorkerKind.TREE_SETUP);
        runner = runner(git(), renewing());

        settled(build(tree));

        assertAll(
                () -> assertEquals(List.of("build", "build"), runs(), "the script never ran in the tree"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_SET_UP.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a tree in which the script failed is not deleted while a later record cannot be read")
    void unreadableRecordAfterFailure() throws Exception {
        mode("broken");
        var build = settled(build(tree));
        Files.writeString(store().recordPath(build.jobId()), "{");
        runner = runner(git(), renewing());

        var next = start(JobId.Kind.BUILD, "maven:verify", tree,
                new JobRequest.WrapperBuild(WrapperName.MVNW, "verify", null));

        assertAll(
                () -> assertEquals(refused("tree_not_read"), next, "the build is refused"),
                () -> assertEquals(0, renewals.get(), "the tree is still there"));
    }

    @Test
    @DisplayName("a tree somebody changed after the script was found due is left alone")
    void changedWhileDue() throws Exception {
        TreeStatusPort port = createMock(TreeStatusPort.class);
        var reads = new AtomicInteger();
        expect(port.read(anyObject())).andAnswer(() -> {
            var directory = (Path) getCurrentArguments()[0];
            if (reads.incrementAndGet() == 2) {
                Files.writeString(directory.resolve("new.txt"), TRACKED);
            }
            return status(directory);
        }).anyTimes();
        replay(port);
        runner = runner(port, renewing());

        var build = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build ran without the script"),
                () -> assertEquals(List.of("build"), runs(), "the script did not run"),
                () -> assertTrue(Files.exists(tree.resolve("new.txt")), "the new file is still there"),
                () -> assertEquals(0, renewals.get(), "the tree was not removed"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {".marshall/local/worktrees/_epics", "hotfix"})
    @DisplayName("it never runs in a worktree the product did not create for a plan")
    void foreignWorktree(String place) throws Exception {
        var foreign = fixture.root.resolve(place);
        createTree(foreign);
        live = Set.of(tree, foreign);
        mode("broken");

        var build = settled(build(foreign));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build ran without the script"),
                () -> assertEquals(List.of("build"), runs(), "the script did not run"));
    }

    @Test
    @DisplayName("a git job in the tree waits for the end of the script")
    void gitBesideScript() throws Exception {
        Files.createFile(fixture.beside.resolve("hold"));
        var build = build(tree);
        await(() -> !setups().isEmpty());

        var git = started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var waiting = store().read(git).orElseThrow().status();
        Files.delete(fixture.beside.resolve("hold"));
        settled(build);

        assertAll(
                () -> assertEquals(Status.QUEUED, waiting, "the git job waits for the script"),
                () -> assertEquals(Status.ENDED, settled(git).status(), "it runs after the script"));
    }

    @Test
    @DisplayName("a git job that moves into the tree by its arguments waits for the script as well")
    void gitFromCheckoutBesideScript() throws Exception {
        Files.createFile(fixture.beside.resolve("hold"));
        var build = build(tree);
        await(() -> !setups().isEmpty());

        var git = started(start(JobId.Kind.GIT, "git:status", fixture.root,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("-C", tree.toString(), "status"))));
        var waiting = store().read(git).orElseThrow().status();
        var beside = started(start(JobId.Kind.GIT, "git:status", fixture.root,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var inCheckout = store().read(beside).orElseThrow().status();
        Files.delete(fixture.beside.resolve("hold"));
        settled(build);

        assertAll(
                () -> assertEquals(Status.QUEUED, waiting, "the git job waits for the script"),
                () -> assertNotEquals(Status.QUEUED, inCheckout, "one that stays in the checkout does not wait"),
                () -> assertEquals(Status.ENDED, settled(git).status(), "it runs after the script"));
    }

    /** Makes the project one of npm as well, whose installation runs before the script. */
    private void withNpm() throws IOException {
        Files.writeString(fixture.tools.get(HostToolName.NPM), inFixture("""
                #!/bin/sh
                echo install >> @BESIDE@/runs
                while [ -e @BESIDE@/hold ]; do sleep 0.02; done
                echo "added 1 package, and audited 2 packages in 83ms"
                """));
        enrolment = fixture.enrolment();
        enrol(WorkerKind.TREE_SETUP);
        for (var directory : List.of(fixture.root, tree)) {
            Files.writeString(directory.resolve("package.json"), "{\"name\":\"app\"}");
            Files.writeString(directory.resolve("package-lock.json"), "{\"lockfileVersion\":3}");
        }
    }

    /** Makes the project one of npm, with a script that would note an installation in {@code runs}. */
    private void npmInstalled() throws IOException {
        Files.writeString(fixture.tools.get(HostToolName.NPM), inFixture("""
                #!/bin/sh
                echo install >> @BESIDE@/runs
                echo "added 1 package, and audited 2 packages in 83ms"
                """));
        enrolment = fixture.enrolment();
        enrol(WorkerKind.TREE_SETUP);
    }

    private void assertNpmStopsAlone(String packageJson, @Nullable String lockfile) throws IOException {
        npmInstalled();
        for (var directory : List.of(fixture.root, tree)) {
            Files.writeString(directory.resolve("pom.xml"), "<project/>");
            Files.writeString(directory.resolve("package.json"), packageJson);
            if (lockfile != null) {
                Files.writeString(directory.resolve(lockfile), "");
            }
        }

        var build = settled(build(tree));
        var worker = settled(started(runner.startWorker(worker())));
        var npm = start(JobId.Kind.BUILD, "npm:module-tests", tree,
                new JobRequest.HostToolBuild("module-tests", null));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the Maven build runs to its end"),
                () -> assertEquals(Status.ENDED, worker.status(), "the worker starts to its end"),
                () -> assertEquals(List.of("run", "build", "worker"), runs(), "the script, build and worker run"),
                () -> assertEquals(refused("verb_not_supported"), npm, "the npm build is refused"),
                () -> assertTrue(store().records().stream().noneMatch(job -> "npm:prepare".equals(job.budgetKey())),
                        "no npm preparation is due"));
    }

    // Contract: the yarn lockfile of the specification names another package manager.
    @Test
    @DisplayName("a Yarn package at the root stops npm alone: script, Maven build and worker run, npm is refused")
    void yarnRootStopsNpmAlone() throws Exception {
        assertNpmStopsAlone("{\"name\":\"app\"}", "yarn.lock");
    }

    @Test
    @DisplayName("an uncheckable package.json at the root stops npm alone: script, Maven build and worker run")
    void uncheckablePackageJsonStopsNpmAlone() throws Exception {
        assertNpmStopsAlone("{\"packageManager\":", null);
    }

    // Contract: the canonical budget key grammar and the TAP lines of the npm parser.
    @Test
    @DisplayName("an npm job scoped to the root package records the module and runs without --workspace")
    void npmRootRecordNamesModule() throws Exception {
        Files.writeString(fixture.tools.get(HostToolName.NPM), inFixture("""
                #!/bin/sh
                case "$1" in
                  ci|install) echo "added 1 package, and audited 2 packages in 83ms"; exit 0 ;;
                esac
                echo "$*" >> @BESIDE@/npm-args
                echo "TAP version 13"
                echo "ok 1 - it works"
                echo "1..1"
                echo "# tests 1"
                echo "# pass 1"
                echo "# fail 0"
                """));
        enrolment = fixture.enrolment();
        enrol(WorkerKind.TREE_SETUP);
        var npmTemplate = new Argv(List.of(new Argv.Literal("run"), new Argv.Literal("test"),
                new Argv.ModuleGroup(List.of("--workspace", "{module}"))));
        enrolment = fixture.enrol(JobEnrolmentFixture.withBuild(enrolment,
                new Build(Map.of(BuildSystem.NPM, new TreeMap<>(Map.of("module-tests", npmTemplate))), Map.of())));
        Files.writeString(tree.resolve("package.json"), "{\"name\":\"app\"}");

        var root = settled(started(runner.start(new JobRunner.StartRequest<>(JobId.Kind.BUILD, WORKSPACE,
                "npm:module-tests@app", 60, new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null),
                new JobRequest(fixture.project, tree.toString(), live, Set.of("app", "child"),
                        new JobRequest.HostToolBuild("module-tests", "app")), null))));
        var member = settled(started(runner.start(new JobRunner.StartRequest<>(JobId.Kind.BUILD, WORKSPACE,
                "npm:module-tests@child", 60, new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null),
                new JobRequest(fixture.project, tree.toString(), live, Set.of("app", "child"),
                        new JobRequest.HostToolBuild("module-tests", "child")), null))));
        var calls = Files.readAllLines(fixture.beside.resolve("npm-args"));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, root.fate(), "the root npm job runs to its end"),
                () -> assertEquals("npm:module-tests@app", root.budgetKey(),
                        "the root job record names the module"),
                () -> assertEquals(Fate.SUCCEEDED, member.fate(), "the member npm job runs to its end"),
                () -> assertEquals("npm:module-tests@child", member.budgetKey(),
                        "the member job record names the module"),
                () -> assertEquals(2, calls.size(), "the two npm jobs record their arguments"),
                () -> assertTrue(calls.stream().anyMatch(line -> ("run test".equals(line)
                                || line.startsWith("run test ")) && !line.contains("--workspace")),
                        "the root job ran without the workspace flag"),
                () -> assertTrue(calls.stream().anyMatch(line -> "run test --workspace child".equals(line)
                                || line.startsWith("run test --workspace child ")),
                        "the member job keeps the workspace flag"));
    }

    @Test
    @DisplayName("a git job waits for the installation before the script, whose files would otherwise hide what it wrote")
    void gitBesideInstallation() throws Exception {
        withNpm();
        Files.createFile(fixture.beside.resolve("hold"));
        var build = build(tree);
        await(() -> Files.exists(fixture.beside.resolve("runs")));

        var git = started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var waiting = store().read(git).orElseThrow().status();
        Files.delete(fixture.beside.resolve("hold"));

        var ended = settled(build);
        assertAll(
                () -> assertEquals(Status.QUEUED, waiting, "the git job waits for the installation"),
                () -> assertEquals(Status.ENDED, settled(git).status(), "it runs to its end afterwards"),
                () -> assertEquals(Fate.SUCCEEDED, ended.fate(), "the build ran to its end"),
                () -> assertEquals(List.of("install", "run", "build"), runs(), "the script ran after the installation"));
    }

    @Test
    @DisplayName("the installation waits for a git job that works in a tree in which the script is due")
    void installationBesideGit() throws Exception {
        withNpm();
        Files.createFile(fixture.beside.resolve("hold-git"));
        var git = started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var build = build(tree);
        await(() -> Files.exists(fixture.beside.resolve("runs")) || store().records().stream()
                .anyMatch(job -> "npm:prepare".equals(job.budgetKey()) && job.status() == Status.QUEUED));
        var before = runs();

        Files.delete(fixture.beside.resolve("hold-git"));
        settled(git);

        assertEquals(Fate.SUCCEEDED, settled(build).fate(), "the build ran to its end");
        assertEquals(List.of(), before, "the installation waited for the git job");
    }

    @Test
    @DisplayName("a fault of the git port after the installation does not keep the tree from the jobs that wait for it")
    void faultAfterInstallation() throws Exception {
        withNpm();
        var faulty = new AtomicBoolean(true);
        TreeStatusPort port = createMock(TreeStatusPort.class);
        expect(port.read(anyObject())).andAnswer(() -> {
            if (Files.exists(fixture.beside.resolve("runs")) && faulty.getAndSet(false)) {
                throw new IllegalStateException(TRACKED);
            }
            return status((Path) getCurrentArguments()[0]);
        }).anyTimes();
        replay(port);
        runner = runner(port, renewing());

        var build = settled(build(tree));

        assertAll(
                () -> assertFalse(faulty.get(), "the port failed once after the installation"),
                () -> assertEquals(Status.ENDED, build.status(), "the build did not wait for ever"));
    }

    @Test
    @DisplayName("the script waits for a git job that works in the tree")
    void scriptBesideGit() throws Exception {
        Files.createFile(fixture.beside.resolve("hold-git"));
        var git = started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var build = build(tree);
        await(() -> Files.exists(fixture.beside.resolve("runs"))
                || setups().stream().anyMatch(job -> job.status() == Status.QUEUED));

        Files.delete(fixture.beside.resolve("hold-git"));
        settled(build);

        var end = Objects.requireNonNull(settled(git).endedAt());
        assertFalse(Objects.requireNonNull(setups().getFirst().spawnedAt()).isBefore(end), "the script ran after it");
    }

    @Test
    @DisplayName("a tree somebody began to work in while the script waited is left alone, and the build runs without it")
    void changedWhileHeld() throws Exception {
        Files.createFile(fixture.beside.resolve("hold-git"));
        var git = started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var build = build(tree);
        await(() -> setups().stream().anyMatch(job -> job.status() == Status.QUEUED));
        Files.writeString(tree.resolve("new.txt"), Generators.nonBlankStrings().next());

        Files.delete(fixture.beside.resolve("hold-git"));
        settled(git);

        var ended = settled(build);
        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, ended.fate(), "the build ran without the script"),
                () -> assertEquals(List.of("build"), runs(), "the script did not run"),
                () -> assertTrue(Files.exists(tree.resolve("new.txt")), "the new file is still there"),
                () -> assertEquals(0, renewals.get(), "the tree was not removed"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_SET_UP.resolveIdentifierString()));
    }

    @Test
    @DisplayName("the end of a CI job in the tree starts the script that waited for it")
    void scriptAfterCiJob() throws Exception {
        Files.createFile(fixture.beside.resolve("hold-git"));
        var ci = started(start(JobId.Kind.CI, "ci:checks", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var build = build(tree);
        await(() -> setups().stream().anyMatch(job -> job.status() == Status.QUEUED));

        Files.delete(fixture.beside.resolve("hold-git"));
        settled(ci);

        assertEquals(Fate.SUCCEEDED, settled(build).fate(), "the build ran after the script");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = JobRunner.CancelCause.class, names = {"ENGINE_CANCEL", "BUDGET_EXPIRED", "DRAIN"})
    @DisplayName("a script that is ended while it runs keeps that fate, and the next attempt has a tree created anew")
    void endedWhileRunning(JobRunner.CancelCause cause) throws Exception {
        Files.createFile(fixture.beside.resolve("hold"));
        var build = build(tree);
        await(() -> Files.exists(tree.resolve("generated")));
        var setup = setups().getFirst().jobId();

        var cancelled = runner.cancel(setup, cause);
        var ended = settled(setup);
        settled(build);
        Files.delete(fixture.beside.resolve("hold"));
        var next = settled(build(tree));

        assertAll(
                () -> assertTrue(cancelled, "the cause ends the run"),
                () -> assertEquals(cause.fate(), ended.fate(), "the cause decides the fate of the run"),
                () -> assertEquals(1, renewals.get(), "the tree was created anew once"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next build ran to its end"),
                () -> assertEquals(List.of("run", "run", "build"), runs(), "the script ran again before the build"));
    }

    @Test
    @DisplayName("what is removed with a tree was written while an installation or the script ran there")
    void writtenInTree() throws Exception {
        mode("broken");
        settled(build(tree));
        var setup = setups().getFirst();
        var spawned = Objects.requireNonNull(setup.spawnedAt());
        var installation = setup.toBuilder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()))
                .budgetKey("npm:prepare").spawnedAt(spawned.minusSeconds(5)).endedAt(spawned.minusSeconds(3)).build();
        var older = installation.toBuilder().spawnedAt(spawned.minusSeconds(100)).build();
        var cutOff = installation.toBuilder().spawnedAt(null).childWallMs(null).signal("SIGKILL")
                .createdAt(spawned.minusSeconds(5)).build();
        var born = spawned.minusSeconds(50);
        var spans = List.of(new TreeRenewalPort.Span(spawned.minusSeconds(5), spawned.minusSeconds(3)),
                new TreeRenewalPort.Span(spawned, Objects.requireNonNull(setup.endedAt())));

        assertAll(
                () -> assertEquals(spans, TreeSetup.writtenIn(tree, born, List.of(setup, installation, older)),
                        "each job of the setup in this tree has its span"),
                () -> assertEquals(List.of(), TreeSetup.writtenIn(tree, born, List.of(setup, cutOff)),
                        "a job without its start says nothing"));
    }

    @Test
    @DisplayName("the renewal is told when the installation and the script ran")
    void spansOfRenewal() throws Exception {
        withNpm();
        mode("broken");
        settled(build(tree));
        var jobs = store().records().stream().filter(job -> job.spawnedAt() != null)
                .sorted(Comparator.comparing(JobRecord::spawnedAt)).toList();

        settled(build(tree));

        assertEquals(jobs.stream().map(job -> new TreeRenewalPort.Span(Objects.requireNonNull(job.spawnedAt()),
                Objects.requireNonNull(job.endedAt()))).toList(), written.get(), "each of the two jobs has its span");
        assertEquals(2, jobs.size(), "an installation and the script ran");
    }

    @Test
    @DisplayName("a script that is refused when its wait ends ends the build that waits for it with the same reason")
    void refusedWhileHeld() throws Exception {
        Files.createFile(fixture.beside.resolve("hold-git"));
        var git = started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status"))));
        var build = build(tree);
        await(() -> setups().stream().anyMatch(job -> job.status() == Status.QUEUED));
        Files.writeString(tree.resolve(JobEnrolmentFixture.SCRIPT_PATH), "exit 0\n");

        Files.delete(fixture.beside.resolve("hold-git"));
        settled(git);

        var ended = settled(build);
        assertAll(
                () -> assertEquals("executable_digest_mismatch", setups().getFirst().refusalReason(),
                        "the changed script is refused"),
                () -> assertEquals("executable_digest_mismatch", ended.refusalReason(), "the build is refused as well"),
                () -> assertEquals(List.of(), runs(), "nothing ran in the tree"));
    }

    /** Leaves a build that waits for the script, and the script held by a disk that is full since the tree was renewed. */
    private JobId buildBesideHeldScript() throws IOException {
        var filled = new AtomicBoolean();
        TreeStatusPort port = createMock(TreeStatusPort.class);
        expect(port.read(anyObject())).andAnswer(() -> {
            if (renewals.get() == 1 && !filled.getAndSet(true)) {
                // the disk is full once the build has asked for the script
                free.set(0);
            }
            return status((Path) getCurrentArguments()[0]);
        }).anyTimes();
        replay(port);
        runner = runner(port, renewing());
        mode("broken");
        settled(build(tree));
        mode("ok");
        var build = build(tree);
        await(() -> setups().stream().anyMatch(job -> job.status() == Status.QUEUED));
        return build;
    }

    @Test
    @DisplayName("a held script whose tree is emptied does not wait for itself, and the next build has a tree created anew")
    void emptiedWhileHeld() throws Exception {
        var build = buildBesideHeldScript();
        // what somebody does who needs the space
        delete(tree);
        Files.createDirectories(tree);
        free.set(1000L << 30);
        runner.admitHeld();

        var waited = settled(build);
        var next = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.REFUSED, waited.fate(), "the build ends with the script it waited for"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next build ran to its end"),
                () -> assertEquals(2, renewals.get(), "the tree was created anew before it"));
    }

    @Test
    @DisplayName("a build that waits for the script of others does not take over its refusal and renews the tree itself")
    void refusalOfOthers() throws Exception {
        buildBesideHeldScript();
        delete(tree);
        Files.createDirectories(tree);
        var other = new FutureTask<>(() -> build(tree));
        var starter = Thread.ofPlatform().start(other);
        await(() -> starter.getState() == Thread.State.TIMED_WAITING);

        free.set(1000L << 30);
        runner.admitHeld();

        assertEquals(Fate.SUCCEEDED, settled(other.get()).fate(), "the build ran in a tree created anew");
        assertEquals(2, renewals.get(), "the build began the renewal");
    }

    @Test
    @DisplayName("a build that finds the tree half empty itself is refused with the reason its renewal has")
    void renewalFailsAgain() throws Exception {
        runner = runner(git(), stopping(2));
        mode("broken");
        settled(build(tree));
        settled(build(tree));

        var again = start(JobId.Kind.BUILD, "maven:verify", tree,
                new JobRequest.WrapperBuild(WrapperName.MVNW, "verify", null));

        assertAll(
                () -> assertEquals(2, renewals.get(), "the renewal was tried a second time"),
                () -> assertEquals(refused("tree_not_renewed"), again, "the refusal names the renewal"));
    }

    @Test
    @DisplayName("a failure a worker has not learnt says nothing once the tree is set up")
    void failureIsOver() throws Exception {
        mode("broken");
        runner.startWorker(worker());
        await(() -> setups().stream().anyMatch(job -> job.status() == Status.ENDED) && runner.runningJobs().isEmpty());
        mode("ok");
        settled(build(tree));

        var worker = started(runner.startWorker(worker()));

        assertEquals(Status.ENDED, settled(worker).status(), "the worker starts at its first attempt");
    }

    @Test
    @DisplayName("a script that a stop of the runtime cut off makes the tree due for a renewal")
    void cutOffByStop() throws Exception {
        mode("broken");
        settled(build(tree));
        var setup = setups().getFirst();
        var running = setup.toBuilder().status(Status.RUNNING).fate(null).outcomeRow(null).endedAt(null).exitCode(null)
                .signal(null).childWallMs(null).build();
        var born = TreePreparation.addedAt(tree).orElseThrow();

        var state = new TreeSetup().read(tree, TreePreparation.identityOf(tree).orElseThrow(), born,
                new TreeSetup.History(List.of(running), null), git(),
                JobEnrolmentFixture.SCRIPT_PATH);

        assertAll(
                () -> assertEquals(TreeSetup.State.RENEW, state, "the tree is created anew"),
                () -> assertTrue(TreeSetup.failedSetup(tree, List.of(running)).isPresent(),
                        "also when it is no tree any more"));
    }

    @Test
    @DisplayName("a git job does not run in the directory a stopped renewal left, and waits for the next one")
    void gitAfterStoppedRenewal() throws Exception {
        runner = runner(git(), stopping(1));
        mode("broken");
        settled(build(tree));
        settled(build(tree));
        var before = renewals.get();

        var git = settled(started(start(JobId.Kind.GIT, "git:status", tree,
                new JobRequest.HostToolCall(HostToolName.GIT, List.of("status")))));

        assertAll(
                () -> assertEquals(1, before, "the renewal stopped halfway"),
                () -> assertEquals(2, renewals.get(), "the tree was created anew for it"),
                () -> assertEquals(0L, git.exitCode(), "it ran in a complete tree"),
                () -> assertTrue(Files.exists(tree.resolve(".git")), "the tree has its link file"));
    }

    @Test
    @DisplayName("a build a short disk holds begins the renewal its tree lacks once there is space")
    void heldBuildRenews() throws Exception {
        runner = runner(git(), stopping(1));
        mode("broken");
        settled(build(tree));
        free.set(0);
        mode("ok");
        var held = build(tree);
        // what a renewal leaves that stopped while the build was held
        delete(tree);
        Files.createDirectories(tree);
        renewals.incrementAndGet();
        free.set(1000L << 30);

        await(() -> {
            runner.admitHeld();
            return store().read(held).orElseThrow().status() == Status.ENDED;
        });

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, settled(held).fate(), "the held build ran to its end"),
                () -> assertEquals(List.of("run", "run", "build"), runs(), "the script ran again before it"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"straggler", "detached"})
    @DisplayName("what the script left running is ended before its result counts, also outside its process group")
    void straggler(String mode) throws Exception {
        mode(mode);

        settled(build(tree));

        var left = Long.parseLong(Files.readString(fixture.beside.resolve("straggler")).strip());
        assertAll(
                () -> assertEquals(Fate.FAILED, setups().getFirst().fate(), "the script counts as failed"),
                () -> assertFalse(ProcessHandle.of(left).filter(ProcessHandle::isAlive).isPresent(),
                        "its background process has ended"));
    }

    @Test
    @DisplayName("what a failed script left is no tree to build in, also when the script is not enrolled any more")
    void noLongerEnrolled() throws Exception {
        mode("broken");
        settled(build(tree));
        enrol(WorkerKind.LOG_PARSER);
        runner = runner(git(), renewing());

        var next = settled(build(tree));

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the build ran to its end"),
                () -> assertEquals(1, renewals.get(), "the tree was created anew before it"),
                () -> assertEquals(List.of("run", "build"), runs(), "the script did not run again"));
    }

    @Test
    @DisplayName("an incomplete tree is not deleted while a record written after the failure cannot be read")
    void unreadableRecordOfIncompleteTree() throws Exception {
        runner = runner(git(), stopping(1));
        mode("broken");
        settled(build(tree));
        var stopped = settled(build(tree));
        Files.writeString(store().recordPath(stopped.jobId()), "{");

        var next = start(JobId.Kind.BUILD, "maven:verify", tree,
                new JobRequest.WrapperBuild(WrapperName.MVNW, "verify", null));

        assertAll(
                () -> assertInstanceOf(JobRunner.StartResult.Refused.class, next, "the build is refused"),
                () -> assertEquals(1, renewals.get(), "nothing more was deleted"));
    }

    @Test
    @DisplayName("a job that was held before the tree was created anew worked in the new one")
    void heldBeforeTheTree() throws Exception {
        enrol(WorkerKind.LOG_PARSER);
        var born = TreePreparation.addedAt(tree).orElseThrow();
        var build = settled(build(tree)).toBuilder().createdAt(born.minusSeconds(60)).build();

        var state = new TreeSetup().read(tree, TreePreparation.identityOf(tree).orElseThrow(), born,
                new TreeSetup.History(List.of(build), null), git(),
                JobEnrolmentFixture.SCRIPT_PATH);

        assertEquals(TreeSetup.State.SETTLED, state, "the build began in this tree");
    }

    @Test
    @DisplayName("an entry of git belongs to a tree by the link file it names, or by its name when it names none")
    void entryOfTree() throws Exception {
        var entries = fixture.root.resolve(".git/worktrees");
        var numbered = Files.createDirectories(entries.resolve("plan1"));
        Files.writeString(numbered.resolve("gitdir"), tree.resolve(".git") + "\n");
        var other = Files.createDirectories(entries.resolve("plan2"));
        Files.writeString(other.resolve("gitdir"), fixture.root.resolve("plan/.git") + "\n");

        assertAll(
                () -> assertTrue(TreePreparation.isEntryOf(entries.resolve("plan"), tree), "the entry of its name"),
                () -> assertTrue(TreePreparation.isEntryOf(numbered, tree), "a numbered entry that names the tree"),
                () -> assertFalse(TreePreparation.isEntryOf(other, tree), "the entry of another tree of that name"),
                () -> assertTrue(TreePreparation.isEntryOf(entries.resolve("plan3"), tree), "an entry that is gone"),
                () -> assertFalse(TreePreparation.isEntryOf(entries.resolve("planner"), tree), "an entry of another name"));
    }
}
