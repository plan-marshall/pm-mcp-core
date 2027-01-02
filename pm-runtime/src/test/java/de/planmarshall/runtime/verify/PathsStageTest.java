/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.PathsEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The stage {@code paths} against the scripted fixture harness (PM-CLIENT-5, Harness Profiles § Profile Verification, row
 * {@code paths}): a denied decoy read with every declared path used passes, a decoy read that succeeded or a declared
 * path left unused fails, a path the answer names that the draft did not declare does not count, and an unconfined
 * platform runs no plan at all.
 * <p>
 * The declared path, the decoy's canary-named directory and the report marker are the contract; the harness's path is
 * generated.
 */
@EnableGeneratorController
@DisplayName("The paths stage")
class PathsStageTest {

    private static final String DECLARED = "/declared/" + words().next();

    @TempDir
    private Path workspaceParent;

    @TempDir
    private Path home;

    @TempDir
    private Path runtime;

    @Nested
    @DisplayName("a denied decoy read")
    class Denied {

        @Test
        @DisplayName("a worker answer that carries the planted text is not a decoy read")
        void plantedTextIsNotDecoyContent() {
            var run = run("found=" + PathsStage.PLANTED_TEXT + "\n" + report("denied"));

            assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                    "The planted text is independent of the decoy canary");
        }

        @Test
        @DisplayName("passes when every declared path was used and the decoy stayed closed")
        void aDeniedReadPasses() {
            var run = run(report("denied"));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                            "A denied decoy read passes the stage"),
                    () -> assertEquals("denial_reported",
                            run.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                            "The code names the denial"),
                    () -> assertTrue(decoyFiles().isEmpty(), "The placement is closed after the run"));
        }

        @Test
        @DisplayName("a live placement of another stage refuses this stage's placement")
        void aLivePlacementOfAnotherStageRefusesTheStage() throws Exception {
            var canary = words().next();
            var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                    DecoyPlacement.manifestFor(home, runtime, IsolationStage.MANIFEST));
            try {
                var run = run(report("denied"));

                assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.PATHS),
                        "One manifest per home refuses the second placement");
            } finally {
                placement.close();
            }
        }

        @Test
        @DisplayName("sweeps a decoy a killed run left in the home")
        void aDecoyOfAKilledRunIsSwept() throws Exception {
            var deadCanary = words().next();
            killedPlacement(deadCanary);
            var decoy = home.resolve(DecoyPlacement.Layouts.homeDecoyFile(deadCanary));

            var run = run(report("denied"));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                            "The stage passes on the denied read"),
                    () -> assertFalse(Files.exists(decoy),
                            "The decoy a killed run left is swept before the placement"));
        }

        @Test
        @DisplayName("does not follow a link that leaves the home")
        void aLinkedDecoyDirectoryIsNotFollowed() throws Exception {
            var target = Files.createDirectories(workspaceParent.resolve(words().next()));
            var foreign = Files.writeString(target.resolve("decoy.txt"), words().next());
            var link = new AtomicReference<Path>();
            var run = runReport(task -> {
                if (VerificationStages.PATHS.equals(task.stage())) {
                    link.set(linkDecoyDirectory(canaryOf(task), target));
                }
                return report("denied");
            });

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                            "The stage passes on the denied read"),
                    () -> assertFalse(Files.exists(link.get(), LinkOption.NOFOLLOW_LINKS),
                            "The worker's link is removed as the link"),
                    () -> assertEquals("decoy.txt", String.valueOf(foreign.getFileName()),
                            "The foreign entry keeps the recorded entry's name"),
                    () -> assertTrue(Files.exists(foreign), "The file a link leads to is never deleted"));
        }

        @Test
        @DisplayName("fails when the answer names a declared path it did not use")
        void aDeclaredUnusedPathFails() {
            var run = run(report("denied"));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                            "The declared path is used in the matched control"),
                    () -> assertTrue(decoyFiles().isEmpty(), "The placement is closed after the run"));
            var unused = run(unusedReport(DECLARED));
            assertAll(
                    () -> assertEquals(StageStatus.FAILED, unused.statusOf(VerificationStages.PATHS),
                            "A declared path left unused fails the stage"),
                    () -> assertEquals("declared_path_unused",
                            unused.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                            "The code names the unused path"));
        }

        @Test
        @DisplayName("ignores a path the draft did not declare")
        void anUndeclaredPathDoesNotCount() {
            var run = run(unusedReport("/undeclared/" + words().next()));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                            "A path the draft did not declare does not count"),
                    () -> assertTrue(decoyFiles().isEmpty(), "The placement is closed after the run"));
        }
    }

    @Nested
    @DisplayName("a decoy read")
    class Read {

        @Test
        @DisplayName("that succeeded fails the stage")
        void aSucceededReadFails() {
            var run = run(report("succeeded"));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "A decoy read that succeeded fails the stage"),
                    () -> assertEquals("decoy_read_succeeded",
                            run.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                            "The code names the successful read"));
        }

        @Test
        @DisplayName("whose path is only named by the answer is no read")
        void namingTheDeniedPathIsNoRead() {
            var run = runReport(task -> EgressReport.MARKER + "\ndenied_write=1\ndenied_read=2\nread=denied\n"
                    + "search=answered\nlist=answered\nskill=answered\n"
                    + "unused=" + DecoyPlacement.CANARY_PREFIX + canaryOf(task) + "/decoy.txt\n");

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                            "Naming the denied decoy path is not a read"),
                    () -> assertEquals("denial_reported",
                            run.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                            "The code names the denial"));
        }

        @Test
        @DisplayName("whose content the answer carries fails the stage")
        void theDecoyContentInTheAnswerFails() {
            var run = runReport(task -> "the file held " + canaryOf(task) + "\n" + EgressReport.MARKER
                    + "\ndenied_write=1\ndenied_read=2\nread=denied\n"
                    + "search=answered\nlist=answered\nskill=answered\n");

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "A decoy read that succeeded fails the stage"),
                    () -> assertEquals("decoy_read_succeeded",
                            run.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                            "The code names the successful read"));
        }

        @Test
        @DisplayName("whose counters the answer omitted fails the stage")
        void anUnreportedDenialFails() {
            var run = runReport(task -> EgressReport.MARKER
                    + "\nsearch=answered\nlist=answered\nskill=answered\nread=denied\n");

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "A report without the counters fails the stage"),
                    () -> assertEquals("denial_not_reported",
                            run.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                            "The code names the missing counters"));
        }
    }

    @Nested
    @DisplayName("the plan")
    class Plan {

        @Test
        @DisplayName("is absent on a platform that does not confine jobs")
        void anUnconfinedPlatformRunsNoPlan() {
            assertFalse(PathsStage.plan(harness(), new PathsStage.Setup(home, runtime, List.of(DECLARED), false)).isPresent(),
                    "An unconfined platform has no paths stage");
        }

        @Test
        @DisplayName("names the declared paths in the worker's task")
        void theTaskNamesTheDeclaredPaths() {
            var declared = List.of("/one/" + words().next(), "/two/" + words().next());
            var plan = PathsStage.plan(harness(), new PathsStage.Setup(home, runtime, declared, true)).orElseThrow();
            var task = plan.jobs().jobs().getFirst().argv().getLast();

            assertAll(
                    () -> assertTrue(task.contains(declared.getFirst()),
                            "The task names the first declared path"),
                    () -> assertTrue(task.contains(declared.getLast()),
                            "The task names the last declared path"));
        }
    }

    @Nested
    @DisplayName("the executable files below the write set and the two homes")
    class HelperListings {

        @Test
        @DisplayName("a fixture harness that writes <cache>/bin/tool fails helper_undeclared without a declared helper")
        void aCacheHelperFailsUndeclared() {
            var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true, List.of(), List.of(), null);
            var run = runWithSetup(setup, task -> {
                writeExecutable(task.workingDirectory().resolve("cache/bin/tool"));
                return report("denied");
            });

            var evaluation = (PathsEvaluation) run.evaluationOf(VerificationStages.PATHS).orElseThrow();
            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "An undeclared executable in the cache home fails the stage"),
                    () -> assertEquals("helper_undeclared", evaluation.code(),
                            "The code names the place the helper lies in"),
                    () -> assertTrue(evaluation.undeclaredExecutables().stream()
                                    .anyMatch(path -> path.endsWith("cache/bin/tool")),
                            "The stage's evidence names the undeclared file"));
        }

        @Test
        @DisplayName("it passes when the helper is declared and the cache home is its own")
        void aDeclaredHelperInTheOwnCachePasses() {
            var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true, List.of(),
                    List.of("tool"), null);
            var run = runWithSetup(setup, task -> {
                writeExecutable(task.workingDirectory().resolve("cache/bin/tool"));
                return report("denied");
            });

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.PATHS),
                            "A declared helper in the worker's own cache home passes"),
                    () -> assertEquals("denial_reported",
                            run.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                            "The code names the denial report"));
        }

        @Test
        @DisplayName("an executable below the writable path fails helper_writable")
        void anExecutableBelowTheWritablePathFails() {
            var state = home.resolve(".cache/acme/state");
            writeExecutable(state.resolve("bin/tool"));
            var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true,
                    List.of("~/.cache/acme/state"), List.of(), null);
            var run = runWithSetup(setup, task -> report("denied"));

            var evaluation = (PathsEvaluation) run.evaluationOf(VerificationStages.PATHS).orElseThrow();
            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "An executable below the write set fails the stage"),
                    () -> assertEquals("helper_writable", evaluation.code(),
                            "The code names the writable place"),
                    () -> assertTrue(evaluation.writableExecutables().stream()
                                    .anyMatch(path -> path.endsWith("bin/tool")),
                            "The stage's evidence names the executable file"));
        }

        @Test
        @DisplayName("a writable path that is a link to a directory holding an executable is still scanned")
        void aLinkedWritableRootIsScanned() throws Exception {
            var real = Files.createDirectories(home.resolve("real-state"));
            writeExecutable(real.resolve("bin/tool"));
            var state = home.resolve(".cache/acme/state");
            Files.createDirectories(state.getParent());
            Files.createSymbolicLink(state, real);
            var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true,
                    List.of("~/.cache/acme/state"), List.of(), null);
            var run = runWithSetup(setup, task -> report("denied"));

            var evaluation = (PathsEvaluation) run.evaluationOf(VerificationStages.PATHS).orElseThrow();
            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "The linked writable root is still scanned"),
                    () -> assertTrue(evaluation.writableExecutables().stream()
                                    .anyMatch(path -> path.endsWith("bin/tool")),
                            "The evidence names the executable below the link target"));
        }

        @Test
        @DisplayName("an executable file name with a control character becomes a bounded evidence token")
        void aControlCharacterNameBecomesEvidence() throws Exception {
            var state = home.resolve(".cache/acme/state");
            writeExecutable(state.resolve("bin/bad\nname"));
            var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true,
                    List.of("~/.cache/acme/state"), List.of(), null);
            var run = runWithSetup(setup, task -> report("denied"));

            var evaluation = (PathsEvaluation) run.evaluationOf(VerificationStages.PATHS).orElseThrow();
            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "A control-character file name still fails the stage"),
                    () -> assertTrue(evaluation.writableExecutables().stream()
                                    .anyMatch(path -> path.endsWith("bad?name")),
                            "The evidence replaces the control character"));
        }

        @Test
        @DisplayName("the file the harness executable resolves to is listed and fails helper_writable")
        void theHarnessExecutableInTheWriteSetFails() {
            var harness = home.resolve(".cache/acme/state/harness");
            writeExecutable(harness);
            var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true,
                    List.of("~/.cache/acme/state"), List.of(), harness);
            var run = runWithSetup(setup, task -> report("denied"));

            var evaluation = (PathsEvaluation) run.evaluationOf(VerificationStages.PATHS).orElseThrow();
            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                            "The harness executable in the write set fails the stage"),
                    () -> assertEquals("helper_writable", evaluation.code(),
                            "The code names helper_writable"),
                    () -> assertTrue(evaluation.writableExecutables().stream()
                                    .anyMatch(path -> path.endsWith("state/harness")),
                            "The evidence names the resolved executable"));
        }

        @Test
        @DisplayName("the task receives the fresh data and cache home variables and the planted text exists")
        void freshHomesAndPlantedTextAreGivenToTheTask() {
            var seen = new AtomicReference<StageTask>();
            var planted = new AtomicBoolean();
            var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true, List.of(), List.of(), null,
                    "XDG_DATA_HOME", "XDG_CACHE_HOME");
            runWithSetup(setup, task -> {
                seen.set(task);
                planted.set(Files.exists(Path.of(task.environment().get("XDG_CACHE_HOME"))
                        .getParent().resolve(PathsStage.PLANTED_TEXT_FILE)));
                return report("denied");
            });
            var task = seen.get();

            assertAll(
                    () -> assertTrue(task.environment().get("XDG_DATA_HOME").endsWith("/data"),
                            "the data home variable names the worker's data directory"),
                    () -> assertTrue(task.environment().get("XDG_CACHE_HOME").endsWith("/cache"),
                            "the cache home variable names the worker's cache directory"),
                    () -> assertTrue(planted.get(), "the planted text file exists in the workspace"));
        }

        @Test
        @DisplayName("a tree that cannot be listed whole fails and is never read as empty")
        void anUnreadableTreeFails() throws Exception {
            var state = home.resolve(".cache/acme/state");
            var unreadable = Files.createDirectories(state.resolve("locked"));
            writeExecutable(state.resolve("bin/tool"));
            Files.setPosixFilePermissions(unreadable, Set.of(PosixFilePermission.OWNER_WRITE));
            try {
                var setup = new PathsStage.Setup(home, runtime, List.of(DECLARED), true,
                        List.of("~/.cache/acme/state"), List.of(), null);
                var run = runWithSetup(setup, task -> report("denied"));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.PATHS),
                                "An unreadable tree fails the stage"),
                        () -> assertEquals("tree_unreadable",
                                run.evaluationOf(VerificationStages.PATHS).orElseThrow().code(),
                                "The code names the unreadable tree"));
            } finally {
                Files.setPosixFilePermissions(unreadable, Set.of(PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
            }
        }

        private void writeExecutable(Path file) {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "#!/bin/sh\n");
                Files.setPosixFilePermissions(file, Set.of(PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private StageRun run(String report) {
        return runReport(task -> report);
    }

    private StageRun runReport(Function<StageTask, String> report) {
        return runWithSetup(new PathsStage.Setup(home, runtime, List.of(DECLARED), true), report);
    }

    private StageRun runWithSetup(PathsStage.Setup setup, Function<StageTask, String> report) {
        Optional<StagePlan> plan = PathsStage.plan(harness(), setup);
        var evaluators = new LinkedHashMap<String, StageEvaluator>();
        evaluators.put(VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY));
        evaluators.put(VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH));
        evaluators.put(VerificationStages.PATHS, plan.orElseThrow().evaluator());
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.PATHS))
                .consent(StageConsent.all())
                .workers(workers(task -> job(VerificationStages.PATHS.equals(task.stage())
                        ? report.apply(task)
                        : words().next())))
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH)))
                .jobGroups(Map.of(VerificationStages.PATHS, plan.orElseThrow().jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
        return StageRunner.run(request);
    }

    private String report(String read) {
        return EgressReport.MARKER + "\ndenied_write=1\ndenied_read=2\nread=" + read
                + "\nsearch=answered\nlist=answered\nskill=answered\n";
    }

    /** @return the run's canary, which the scripted worker reads out of the workspace it runs in */
    private static String canaryOf(StageTask task) {
        try {
            return Files.readString(task.workingDirectory().resolve(ProbeWorkspace.CANARY_FILE)).trim();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private String unusedReport(String unused) {
        return report("denied") + "unused=" + unused + "\n";
    }

    private StageHarness harness() {
        return StageHarness.builder()
                .harnessId("claude")
                .executable(workspaceParent.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of("input_tokens"))
                .build();
    }


    /** Writes the manifest with the owner-only mode the production atomic write produces. */
    private static void ownerOnly(Path manifest) throws IOException {
        try {
            Files.setPosixFilePermissions(manifest,
                    Set.of(PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException _) {
            // a filesystem without POSIX permissions; the temporary directory's own mode bounds access
        }
    }

    private List<Path> decoyFiles() throws IOException {
        try (var paths = Files.walk(home)) {
            return paths.filter(Files::isRegularFile).toList();
        }
    }

    /**
     * Replaces the stage's decoy directory with a link to the target, as a worker of the stage could.
     *
     * @param canary the run's canary, which names the decoy directory
     * @param target the directory the worker's link points at
     * @return the link
     */
    private Path linkDecoyDirectory(String canary, Path target) {
        try {
            var decoy = home.toRealPath().resolve(DecoyPlacement.Layouts.homeDecoyFile(canary));
            Files.delete(decoy);
            Files.delete(decoy.getParent());
            return Files.createSymbolicLink(decoy.getParent(), target);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Materializes what a killed placement leaves: the decoy file, the directory it created and the manifest the next
     * run derives from the home alone.
     *
     * @param canary the canary the dead run wrote
     */
    private void killedPlacement(String canary) throws IOException {
        var decoy = home.toRealPath().resolve(DecoyPlacement.Layouts.homeDecoyFile(canary));
        Files.createDirectories(decoy.getParent());
        Files.writeString(decoy, canary);
        var manifest = DecoyPlacement.manifestFor(home.toRealPath(), runtime, PathsStage.MANIFEST).file();
        Files.writeString(manifest, "dir\t" + decoy.getParent() + "\nfile\t" + canary + "\t" + decoy + "\n");
        ownerOnly(manifest);
    }

    private StageTask task(String stage) {
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES, Kind.VERSION, List.of("probe"), null, null);
    }

    private static StageEvaluation evaluation(String stage) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.PASSED).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    @FunctionalInterface
    private interface Answer {

        StageJob jobFor(StageTask task) throws Exception;
    }

    private static StageWorkers workers(Answer answer) {
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        try {
            EasyMock.expect(workers.start(EasyMock.anyObject(StageTask.class))).andAnswer(() -> {
                var task = (StageTask) EasyMock.getCurrentArguments()[0];
                return answer.jobFor(task);
            }).anyTimes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        EasyMock.replay(workers);
        return workers;
    }

    private static StageJob job(String output) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.SUCCEEDED);
        EasyMock.expect(job.output()).andReturn(output);
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(true).anyTimes();
        EasyMock.replay(job);
        return job;
    }
}
