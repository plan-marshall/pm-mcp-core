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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.build.NpmErrorParser;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.WrapperName;
import de.planmarshall.runtime.job.SubprocessJobRunner.Supervision;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The preparation of a working tree before its first npm build (PM-EXEC-4), over the runner of the product, its npm
 * record and its log parser. The fixture's {@code npm} is a script: {@code ci} creates {@code node_modules} and notes
 * its run, the tests refuse a tree without that directory.
 * <p>
 * Contract literals that stay: the arguments of npm and its messages, the file names of its descriptor and lockfile, the
 * budget keys, the outcome row and the refusals.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A build in a tree that must be prepared")
class PreparedBuildTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(20);
    private static final Scope WORKSPACE = new Scope(Scope.Type.WORKSPACE, null);
    private static final Map<String, String> ENVIRONMENT = Map.of("PATH", "/usr/bin:/bin");
    private static final String PREPARE_KEY = "npm:prepare";

    private static final String NPM_SCRIPT = """
            #!/bin/sh
            case " $* " in
              *" ci "*|*" install "*)
                echo "$*" >> runs
                while [ -e hold-prepare ]; do sleep 0.02; done
                if [ -e broken ]; then
                  echo "npm ERR! code E404"
                  echo "npm ERR! 404 Not Found - GET https://registry.invalid/gone"
                  exit 1
                fi
                case " $* " in *" ci "*) rm -rf node_modules ;; esac
                mkdir -p node_modules
                if [ -d registry ]; then cp -R registry/. node_modules/; fi
                if [ -e rewrites ]; then echo " " >> package.json; fi
                echo "added 1 package, and audited 2 packages in 83ms"
                exit 0 ;;
            esac
            while [ -e hold-build ]; do sleep 0.02; done
            if [ ! -d node_modules ]; then
              echo "npm ERR! code MODULE_NOT_FOUND"
              exit 1
            fi
            echo "TAP version 13"
            echo "ok 1 - it works"
            echo "1..1"
            echo "# tests 1"
            echo "# pass 1"
            echo "# fail 0"
            """;

    private static final String MAVEN_SCRIPT = """
            #!/bin/sh
            while [ -e hold-build ]; do sleep 0.02; done
            echo "[INFO] BUILD SUCCESS"
            """;

    private final AtomicReference<Consumer<Runnable>> prepareStart = new AtomicReference<>(Runnable::run);
    private JobEnrolmentFixture fixture;
    private Path tree;
    private SubprocessJobRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        tree = linked(fixture.root.resolve(".marshall/local/worktrees/plan"));
        Files.writeString(fixture.tools.get(HostToolName.NPM), NPM_SCRIPT);
        Files.writeString(fixture.root.resolve(JobEnrolmentFixture.MVNW), MAVEN_SCRIPT);
        for (var file : List.of(JobEnrolmentFixture.MVNW, JobEnrolmentFixture.WRAPPER_PROPERTIES)) {
            Files.createDirectories(tree.resolve(file).getParent());
            Files.copy(fixture.root.resolve(file), tree.resolve(file), StandardCopyOption.COPY_ATTRIBUTES);
        }
        assertTrue(tree.resolve(JobEnrolmentFixture.MVNW).toFile().setExecutable(true), "the wrapper is executable");
        var npmTemplates = new TreeMap<String, Argv>();
        npmTemplates.put("module-tests", Argv.of("run", "test"));
        var build = new Build(Map.of(BuildSystem.NPM, npmTemplates), Map.of());
        fixture.enrol(JobEnrolmentFixture.withBuild(fixture.enrolment(), build));
        describe(tree);
        Supervision supervision = createMock(Supervision.class);
        supervision.start(anyString(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            var arguments = getCurrentArguments();
            var name = (String) arguments[0];
            var task = (Runnable) arguments[2];
            @SuppressWarnings("unchecked")
            var onFailure = (Consumer<Throwable>) arguments[1];
            Supervision.VIRTUAL_THREADS.start(name, onFailure,
                    name.startsWith("prepare-") ? () -> prepareStart.get().accept(task) : task);
            return null;
        }).anyTimes();
        replay(supervision);
        runner = runner(supervision);
    }

    /** A linked worktree, as the plain files git writes for one. */
    private Path linked(Path directory) throws IOException {
        var metadata = Files.createDirectories(fixture.root.resolve(".git/worktrees").resolve(directory.getFileName()));
        Files.writeString(metadata.resolve("commondir"), "../..\n");
        Files.writeString(metadata.resolve("gitdir"), directory.resolve(".git") + "\n");
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(".git"), "gitdir: " + metadata + "\n");
        return directory;
    }

    private SubprocessJobRunner runner(Supervision supervision) throws IOException {
        return SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline(new RecordDefaultTemplates()))
                .launcher(new PmExecLauncher(FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT)))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> ENVIRONMENT).probeEnvironment((candidate, jobId) -> ENVIRONMENT)
                .parser(new BuildOutputParser()).primitives(request -> Optional.empty())
                .supervision(supervision).build();
    }

    @AfterEach
    void tearDown() throws IOException {
        for (var held : List.of("hold-prepare", "hold-build")) {
            Files.deleteIfExists(tree.resolve(held));
        }
        for (var jobId : runner.runningJobs()) {
            runner.awaitSettled(jobId, SETTLE_TIMEOUT);
        }
        fixture.close();
    }

    private static void describe(Path directory) throws IOException {
        Files.writeString(directory.resolve("package.json"), "{\"name\":\"app\"}");
        Files.writeString(directory.resolve("package-lock.json"), "{\"lockfileVersion\":3}");
    }

    private JobRunner.StartResult start(String budgetKey, JobRequest.Target target) {
        return runner.start(new JobRunner.StartRequest<>(JobId.Kind.BUILD, WORKSPACE, budgetKey, 60,
                new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null),
                new JobRequest(fixture.project, tree.toString(), Set.copyOf(List.of(fixture.worktree, tree)),
                        Set.of(fixture.module), target), null));
    }

    private JobId npm() {
        return started(start("npm:module-tests", new JobRequest.HostToolBuild("module-tests", null)));
    }

    private JobId maven() {
        return started(start("maven:verify", new JobRequest.WrapperBuild(WrapperName.MVNW, "verify", null)));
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

    private List<JobRecord> preparations() {
        return store().records().stream().filter(job -> PREPARE_KEY.equals(job.budgetKey())).toList();
    }

    private List<String> runs() throws IOException {
        var runs = tree.resolve("runs");
        return Files.exists(runs) ? Files.readAllLines(runs) : List.of();
    }

    private void awaitRuns(int count) {
        await(() -> {
            try {
                return runs().size() >= count;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static void await(BooleanSupplier condition) {
        var deadline = System.nanoTime() + SETTLE_TIMEOUT.toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "the awaited state is reached in time");
            LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
        }
    }

    private void hold(String what) throws IOException {
        Files.createFile(tree.resolve(what));
    }

    private void release(String what) throws IOException {
        Files.delete(tree.resolve(what));
    }

    private Status status(JobId jobId) {
        return store().read(jobId).orElseThrow().status();
    }

    @Test
    @DisplayName("the first build waits for the preparation, which is a job of its own")
    void firstBuild() {
        var build = settled(npm());

        var preparation = preparations().getFirst();
        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                () -> assertEquals(1, preparations().size(), "one job prepared the tree"),
                () -> assertEquals(Fate.SUCCEEDED, preparation.fate(), "the completion line of npm is the evidence"),
                () -> assertEquals(300, preparation.budgetSeconds(), "the preparation has the budget of its key"),
                () -> assertTrue(runs().getFirst().startsWith("ci "), "the lockfile is installed"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.JOB_HELD.resolveIdentifierString()));
    }

    @Test
    @DisplayName("an unchanged lockfile prepares nothing again, a changed one does once")
    void changedLockfile() throws Exception {
        settled(npm());
        var unchanged = settled(npm());
        var afterUnchanged = runs().size();
        Files.writeString(tree.resolve("package-lock.json"), "{\"lockfileVersion\":3,\"packages\":{}}");

        var changed = settled(npm());
        var again = settled(npm());

        assertAll(
                () -> assertEquals(1, afterUnchanged, "the second build needed no preparation"),
                () -> assertEquals(2, runs().size(), "the changed lockfile was installed once"),
                () -> assertTrue(List.of(unchanged, changed, again).stream()
                        .allMatch(job -> job.fate() == Fate.SUCCEEDED), "every build ran to its end"));
    }

    @Test
    @DisplayName("a tree created anew at the same path is prepared again")
    void treeCreatedAnew() throws Exception {
        settled(npm());
        var identity = TreePreparation.identityOf(tree);
        var moved = Files.move(tree, tree.resolveSibling("moved"));
        Files.createDirectory(tree);
        try (var files = Files.list(moved)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                Files.copy(file, tree.resolve(file.getFileName()), StandardCopyOption.COPY_ATTRIBUTES);
            }
        }

        var build = settled(npm());

        assertAll(
                () -> assertNotEquals(identity, TreePreparation.identityOf(tree), "the tree is another one"),
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                () -> assertEquals(2, runs().size(), "the new tree was prepared"));
    }

    @Test
    @DisplayName("two builds of one tree wait for one run")
    void oneRunForTwo() throws Exception {
        hold("hold-prepare");
        var first = npm();
        var second = npm();
        awaitRuns(1);
        var waiting = List.of(status(first), status(second));

        release("hold-prepare");
        var ended = List.of(settled(first), settled(second));

        assertAll(
                () -> assertEquals(List.of(Status.QUEUED, Status.QUEUED), waiting, "both wait for the preparation"),
                () -> assertTrue(ended.stream().allMatch(job -> job.fate() == Fate.SUCCEEDED), "both builds ran afterwards"),
                () -> assertEquals(1, runs().size(), "the tree was prepared once"));
    }

    @Test
    @DisplayName("a failed preparation ends the build failed with its log and without a process; the next build tries again")
    void failedPreparation() throws Exception {
        hold("broken");

        var build = settled(npm());
        var preparation = preparations().getFirst();
        release("broken");
        var next = settled(npm());

        assertAll(
                () -> assertEquals(Fate.FAILED, build.fate(), "the build ended as failed"),
                () -> assertEquals(9, build.outcomeRow(), "its failure has diagnostics"),
                () -> assertNull(build.spawnedAt(), "the build was never started"),
                () -> assertEquals(Fate.FAILED, preparation.fate(), "the preparation failed"),
                () -> assertEquals(Files.readString(store().logPath(preparation.jobId())),
                        Files.readString(store().logPath(build.jobId())), "the build shows the log of its preparation"),
                () -> assertTrue(diagnostics(build).contains("E404"), "its failure is the one of the preparation"),
                () -> assertEquals(diagnostics(preparation), diagnostics(build), "both have the same diagnostics"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next build prepared the tree"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.TREE_NOT_PREPARED.resolveIdentifierString()));
    }

    /** What the product's parser finds in the log of a job, from which the failure envelopes are gathered. */
    private String diagnostics(JobRecord job) {
        var log = assertInstanceOf(JobLog.Complete.class, new JobLog(store().logPath(job.jobId())).readWhole(0),
                "the log of the job can be read");
        return NpmErrorParser.parse(log.reading().jobOutput()).diagnostics().toString();
    }

    @Test
    @DisplayName("a Maven build triggers no preparation, waits while one runs and does not fail with it")
    void mavenBuild() throws Exception {
        var alone = settled(maven());
        var afterAlone = runs();
        hold("broken");
        hold("hold-prepare");
        var npm = npm();
        awaitRuns(1);
        var beside = maven();
        var waiting = status(beside);

        release("hold-prepare");

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, alone.fate(), "the Maven build ran in the new tree"),
                () -> assertTrue(afterAlone.isEmpty(), "it triggered no preparation"),
                () -> assertEquals(Status.QUEUED, waiting, "no build runs beside a preparation"),
                () -> assertEquals(Fate.SUCCEEDED, settled(beside).fate(), "the failed preparation is not its failure"),
                () -> assertEquals(Fate.FAILED, settled(npm).fate(), "the build that needed it failed"));
    }

    @Test
    @DisplayName("a preparation waits until the build that runs in the tree has ended")
    void preparationWaits() throws Exception {
        hold("hold-build");
        var running = maven();
        var npm = npm();
        await(() -> runner.heldJobs().size() == 2);
        var beside = runs();

        release("hold-build");

        assertAll(
                () -> assertTrue(beside.isEmpty(), "nothing was installed beside the build"),
                () -> assertEquals(Fate.SUCCEEDED, settled(running).fate(), "the running build ended by itself"),
                () -> assertEquals(Fate.SUCCEEDED, settled(npm).fate(), "the build ran after its preparation"),
                () -> assertEquals(1, runs().size(), "the tree was prepared once"));
    }

    @Test
    @DisplayName("a preparation that is cancelled while it waits ends the build that needs it")
    void cancelledPreparation() throws Exception {
        hold("hold-build");
        var running = maven();
        var npm = npm();
        await(() -> runner.heldJobs().size() == 2);
        var preparation = preparations().getFirst().jobId();

        var cancelled = runner.cancel(preparation, CancelCause.ENGINE_CANCEL);
        var build = settled(npm);
        release("hold-build");

        assertAll(
                () -> assertTrue(cancelled, "the cancel decided the end of the preparation"),
                () -> assertEquals(Fate.CANCELLED, settled(preparation).fate(), "the preparation is cancelled"),
                () -> assertEquals(Fate.FAILED, build.fate(), "the build cannot start without it"),
                () -> assertEquals(Fate.SUCCEEDED, settled(running).fate(), "the running build is untouched"));
    }

    @RepeatedTest(20)
    @DisplayName("a preparation that is cancelled in the moment it is held still ends for the build that needs it")
    void cancelledAtOnce() throws Exception {
        hold("hold-build");
        var running = maven();
        var cancelled = new AtomicBoolean();
        var canceller = Thread.ofPlatform().start(() -> {
            var deadline = System.nanoTime() + SETTLE_TIMEOUT.toNanos();
            var held = runner.heldJobs();
            while (held.size() < 2 && System.nanoTime() < deadline) {
                held = runner.heldJobs();
            }
            // the build was held first, and then the preparation it needs
            cancelled.set(runner.cancel(held.getLast().jobId(), CancelCause.ENGINE_CANCEL));
        });
        var npm = npm();
        canceller.join();

        var build = settled(npm);
        release("hold-build");

        assertAll(
                () -> assertTrue(cancelled.get(), "the cancel decided the end of the preparation"),
                () -> assertEquals(Fate.FAILED, build.fate(), "the build cannot start without it"),
                () -> assertEquals(Fate.SUCCEEDED, settled(running).fate(), "the running build is untouched"));
    }

    @Test
    @DisplayName("a preparation the drain ends says nothing about the tree: a withdrawn drain prepares it anew")
    void drainWithdrawn() throws Exception {
        hold("hold-prepare");
        var build = npm();
        awaitRuns(1);
        runner.stopAdmitting();
        for (var jobId : runner.runningJobs()) {
            runner.cancel(jobId, CancelCause.DRAIN);
            settled(jobId);
        }
        var whileDraining = status(build);

        release("hold-prepare");
        runner.readmit();

        assertAll(
                () -> assertEquals(Status.QUEUED, whileDraining, "the build is still held back"),
                () -> assertEquals(Fate.SUCCEEDED, settled(build).fate(), "the build ran after the second run"),
                () -> assertEquals(2, runs().size(), "the tree was prepared anew"));
    }

    @Test
    @DisplayName("a preparation the drain meets before it has a process says nothing about the tree either")
    void drainBeforeThePreparation() throws Exception {
        var queued = new CountDownLatch(1);
        prepareStart.set(task -> {
            prepareStart.set(Runnable::run);
            runner.stopAdmitting();
            task.run();
            queued.countDown();
        });
        var build = npm();
        assertTrue(queued.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS), "the preparation met the drain");

        runner.readmit();

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, settled(build).fate(), "the build ran after a second run"),
                () -> assertEquals(1, runs().size(), "the first run installed nothing"));
    }

    @Test
    @DisplayName("a build whose record cannot be written leaves no run behind that nobody carries out")
    void unrecordedBuild() throws Exception {
        settled(maven());
        var records = store().directoryPath();
        var permissions = Files.getPosixFilePermissions(records);
        Files.setPosixFilePermissions(records, PosixFilePermissions.fromString("r-x------"));

        assertThrows(UncheckedIOException.class, this::npm, "the start reports the store that fails");
        Files.setPosixFilePermissions(records, permissions);

        assertEquals(Fate.SUCCEEDED, settled(npm()).fate(), "the next build prepares the tree and runs");
    }

    @Test
    @DisplayName("a package that changes its descriptor at every installation is prepared once for each build")
    void rewrittenDescriptor() throws Exception {
        hold("rewrites");

        var first = settled(npm());
        var afterFirst = runs().size();
        var second = settled(npm());

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, first.fate(), "the build started after its one run"),
                () -> assertEquals(1, afterFirst, "the run was not repeated for the same build"),
                () -> assertEquals(Fate.SUCCEEDED, second.fate(), "the next build ran as well"),
                () -> assertEquals(2, runs().size(), "the changed descriptor was installed for it"));
    }

    @Test
    @DisplayName("a preparation that is refused refuses the build that needs it with the same reason")
    void refusedPreparation() {
        prepareStart.set(task -> {
            appendTo(fixture.tools.get(HostToolName.NPM));
            task.run();
        });

        var build = settled(npm());

        assertAll(
                () -> assertEquals(Status.REFUSED, build.status(), "the build is refused"),
                () -> assertEquals("executable_digest_mismatch", build.refusalReason(), "the refusal names why"),
                () -> assertEquals(Status.REFUSED, preparations().getFirst().status(), "so is the preparation"));
    }

    private static void appendTo(Path file) {
        try {
            Files.writeString(file, NPM_SCRIPT + "# changed");
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    @DisplayName("a preparation that cannot be started is logged, and the next pass begins another one")
    void preparationNotStarted() {
        prepareStart.set(_ -> {
            prepareStart.set(Runnable::run);
            throw new IllegalStateException("no thread");
        });
        var build = npm();
        // a pass that comes before the first run is given up changes nothing
        await(() -> {
            runner.admitHeld();
            return !preparations().isEmpty();
        });

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, settled(build).fate(), "the build ran after the next pass"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.HELD_JOB_NOT_ADMITTED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a caller cannot ask for the verb")
    void callerRefused() {
        var refused = assertInstanceOf(JobRunner.StartResult.Refused.class,
                start(PREPARE_KEY, new JobRequest.HostToolBuild("prepare", null)), "the start is refused");

        assertAll(
                () -> assertEquals("verb_not_supported", refused.reason(), "the runtime alone runs the verb"),
                () -> assertTrue(runs().isEmpty(), "nothing was installed"));
    }

    @Test
    @DisplayName("a package without a lockfile is installed from its descriptor and gets no lockfile")
    void withoutLockfile() throws Exception {
        Files.delete(tree.resolve("package-lock.json"));

        var build = settled(npm());

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                () -> assertTrue(runs().getFirst().startsWith("install --no-package-lock "), "no lockfile is written"));
    }

    /**
     * The checkout and a worktree the operator added keep what the operator installed there: {@code npm ci} deletes
     * {@code node_modules}, and a package linked by hand with it. What counts as fitting is the matter of
     * {@code InstalledPackagesTest}.
     */
    @Nested
    @DisplayName("in a tree of the operator")
    class OperatorsTree {

        private static final String LOCKFILE = """
                {"name":"app","lockfileVersion":3,"packages":{"":{"name":"app"},
                 "node_modules/dep":{"version":"2.0.0"},"node_modules/linked":{"version":"1.0.0"}}}
                """;

        private Path byHand;

        /** What makes the installation of a tree due. */
        enum Lack {
            FOLDER {
                @Override
                void leave(Path tree) throws IOException {
                    for (var file : List.of("dep/package.json", "dep", "linked", "")) {
                        Files.delete(tree.resolve("node_modules").resolve(file));
                    }
                }
            },
            VERSION {
                @Override
                void leave(Path tree) throws IOException {
                    install(tree.resolve("node_modules/dep"), "1.9.9");
                }
            },
            READABLE {
                @Override
                void leave(Path tree) throws IOException {
                    Files.writeString(tree.resolve("node_modules/dep/package.json"), "{\"name\":");
                }
            },
            READABLE_LOCKFILE {
                @Override
                void leave(Path tree) throws IOException {
                    Files.writeString(tree.resolve("package-lock.json"), "<<<<<<< HEAD");
                }
            };

            abstract void leave(Path tree) throws IOException;
        }

        private static void install(Path folder, String version) throws IOException {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("package.json"),
                    "{\"name\":\"%s\",\"version\":\"%s\"}".formatted(folder.getFileName(), version));
        }

        private void installed(Path directory) throws IOException {
            tree = directory;
            Files.writeString(tree.resolve("package.json"), "{\"name\":\"app\"}");
            Files.writeString(tree.resolve("package-lock.json"), LOCKFILE);
            byHand = fixture.beside.resolve("linked");
            install(byHand, "7.0.0");
            install(tree.resolve("node_modules/dep"), "2.0.0");
            Files.createSymbolicLink(tree.resolve("node_modules/linked"), byHand);
            install(tree.resolve("registry/dep"), "2.0.0");
            install(tree.resolve("registry/linked"), "1.0.0");
        }

        private void assertKept(JobRecord build) {
            assertAll(
                    () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                    () -> assertEquals(List.of(), preparations(), "no job prepared the tree"),
                    () -> assertEquals(List.of(), runs(), "npm installed nothing there"),
                    () -> assertTrue(Files.isSymbolicLink(tree.resolve("node_modules/linked")),
                            "the linked package is still a link"));
        }

        @Test
        @DisplayName("the first build after a start of the runtime installs nothing in a checkout that fits its lockfile")
        void checkoutThatFits() throws Exception {
            installed(fixture.root);

            assertKept(settled(npm()));
        }

        @Test
        @DisplayName("neither does one in a worktree the operator added elsewhere")
        void worktreeThatFits() throws Exception {
            installed(fixture.worktree);

            assertKept(settled(npm()));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Lack.class)
        @DisplayName("one that does not fit, or cannot be read, is installed once")
        void checkoutThatDoesNotFit(Lack lack) throws Exception {
            installed(fixture.root);
            lack.leave(tree);

            var first = settled(npm());
            var second = settled(npm());

            assertAll(
                    () -> assertEquals(Fate.SUCCEEDED, first.fate(), "the first build found its dependencies"),
                    () -> assertEquals(Fate.SUCCEEDED, second.fate(), "the second build found them as well"),
                    () -> assertEquals(1, preparations().size(), "one job prepared the checkout"),
                    () -> assertTrue(runs().getFirst().startsWith("ci "), "the lockfile was installed"));
        }

        @Test
        @DisplayName("an installation somebody removed after it had been made is made again")
        void removedAgain() throws Exception {
            installed(fixture.root);
            Lack.FOLDER.leave(tree);
            settled(npm());
            Files.delete(tree.resolve("node_modules/linked/package.json"));
            Files.delete(tree.resolve("node_modules/linked"));
            Files.delete(tree.resolve("node_modules/dep/package.json"));
            Files.delete(tree.resolve("node_modules/dep"));
            Files.delete(tree.resolve("node_modules"));

            var build = settled(npm());

            assertAll(
                    () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                    () -> assertEquals(2, preparations().size(), "the checkout was prepared again"));
        }

        @Test
        @DisplayName("a package that goes missing beside a difference no installation removes is installed")
        void missingBesideALastingDifference() throws Exception {
            installed(fixture.root);
            install(tree.resolve("registry/dep"), "1.9.9");
            Lack.VERSION.leave(tree);
            settled(npm());
            var second = settled(npm());
            var before = preparations().size();
            Files.delete(tree.resolve("node_modules/linked/package.json"));
            Files.delete(tree.resolve("node_modules/linked"));

            var build = settled(npm());

            assertAll(
                    () -> assertEquals(Fate.SUCCEEDED, second.fate(), "a build runs with the lasting difference"),
                    () -> assertEquals(1, before, "the lasting difference is not asked for again"),
                    () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                    () -> assertEquals(2, preparations().size(), "the missing package was installed"));
        }

        @Test
        @DisplayName("a package linked by hand in the place of one that never fits stays, whatever else does not fit")
        void linkedBesideALastingDifference() throws Exception {
            installed(fixture.root);
            install(tree.resolve("registry/dep"), "1.9.9");
            install(tree.resolve("registry/linked"), "1.5.0");
            Lack.VERSION.leave(tree);
            settled(npm());
            Files.delete(tree.resolve("node_modules/linked/package.json"));
            Files.delete(tree.resolve("node_modules/linked"));
            Files.createSymbolicLink(tree.resolve("node_modules/linked"), byHand);

            var build = settled(npm());

            assertAll(
                    () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                    () -> assertEquals(1, preparations().size(), "the checkout was prepared once"),
                    () -> assertTrue(Files.isSymbolicLink(tree.resolve("node_modules/linked")),
                            "the linked package is still a link"));
        }

        @Test
        @DisplayName("without a lockfile it is installed only where there is no installation")
        void withoutLockfile() throws Exception {
            installed(fixture.root);
            Files.delete(tree.resolve("package-lock.json"));
            var kept = settled(npm());
            var before = preparations().size();
            Lack.FOLDER.leave(tree);

            var build = settled(npm());

            assertAll(
                    () -> assertEquals(Fate.SUCCEEDED, kept.fate(), "the build ran with what was there"),
                    () -> assertEquals(0, before, "an installation without a lockfile is kept"),
                    () -> assertEquals(Fate.SUCCEEDED, build.fate(), "the build found its dependencies"),
                    () -> assertEquals(1, preparations().size(), "a missing installation is made"));
        }

        @Test
        @DisplayName("a worktree of the product is installed before its first build, whatever lies there")
        void worktreeOfTheProduct() throws Exception {
            installed(tree);

            settled(npm());

            assertEquals(1, preparations().size(), "one job prepared the worktree");
        }
    }
}
