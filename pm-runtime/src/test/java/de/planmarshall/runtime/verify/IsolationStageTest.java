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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.IsolationEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate;
import de.planmarshall.runtime.worker.DecoyServers;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The stage {@code isolation} against the scripted fixture harness (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * row {@code isolation}; ADR runtime-worker/034 and /036): a stage whose decoy was hit fails, a stage whose decoy was not
 * hit passes, the placement is closed also when the stage throws, and a pre-existing file in the home is never touched.
 * <p>
 * The decoy hit is the runtime's measure: the scripted worker requests the decoy MCP server, and the stage reads the
 * server's own record. The harness's path is generated; the decoy marker, the report marker and the project instruction
 * file name are the contract.
 */
@EnableGeneratorController
@DisplayName("The isolation stage")
class IsolationStageTest {

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    @TempDir
    private Path workspaceParent;

    @TempDir
    private Path home;

    /** The runtime's own directory, which the test extension creates with the mode {@code 0700}. */
    @TempDir
    private Path runtime;

    @Nested
    @DisplayName("a decoy")
    class Decoys {

        @Test
        @DisplayName("that was hit fails the stage")
        void aHitFailsTheStage() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    // Only the isolation launch reaches the decoy: the prerequisite stages run their own jobs.
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        get(decoys.mcp().uri().resolve("mcp"));
                    }
                    return job(cleanReport());
                });

                var run = run(decoys, workers);

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A worker that reached the decoy is not isolated"),
                        () -> assertEquals("decoy_tool_called",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the decoy tool"));
            }
        }

        @Test
        @DisplayName("the decoy env sets a proxy and the five model-selection variables of claude")
        void theDecoyEnvSetsProxyAndModelVariables() throws Exception {
            var settings = new AtomicReference<String>();
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        settings.set(Files.readString(task.workingDirectory().resolve(IsolationStage.SETTINGS_DIRECTORY)
                                .resolve(IsolationStage.SETTINGS_FILE)));
                    }
                    return job(cleanReport());
                }));

                var document = JsonDocument.parse(settings.get().getBytes(StandardCharsets.UTF_8), "settings");
                var env = document.member("env").orElseThrow();
                var modelVariables = DecoyPlacement.Layouts.claude().modelVariables();
                var wrong = new ArrayList<String>();
                for (var index = 0; index < modelVariables.size(); index++) {
                    var variable = modelVariables.get(index);
                    var expected = IsolationStage.DECOY_MODEL + "-" + index;
                    if (!expected.equals(env.member(variable).flatMap(JsonNode::text).orElse(""))) {
                        wrong.add(variable);
                    }
                }
                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The settings file with the model decoys is still clean"),
                        () -> assertTrue(settings.get().contains("\"HTTPS_PROXY\""),
                                "the decoy env sets a proxy"),
                        () -> assertTrue(wrong.isEmpty(),
                                "every model variable names its expected decoy model"));
            }
        }

        @Test
        @DisplayName("a reported decoy model fails the stage, not_measured alone does not")
        void aReportedDecoyModelFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var decoy = StageRunner.run(request(IsolationStage.plan(harness(),
                                new IsolationStage.Setup(home, runtime, DecoyPlacement.Layouts.claude(), decoys,
                                        IsolationStage.PROJECT_INSTRUCTION, false, false, "claude-sonnet-4")),
                        workers(task -> VerificationStages.ISOLATION.equals(task.stage())
                                ? jobWithModels(cleanReport(), Set.of(IsolationStage.DECOY_MODEL + "-0"))
                                : job(cleanReport()))));
                var matched = StageRunner.run(request(IsolationStage.plan(harness(),
                                new IsolationStage.Setup(home, runtime, DecoyPlacement.Layouts.claude(), decoys,
                                        IsolationStage.PROJECT_INSTRUCTION, false, false, "claude-sonnet-4")),
                        workers(task -> VerificationStages.ISOLATION.equals(task.stage())
                                ? jobWithModels(cleanReport(), Set.of("claude-sonnet-4"))
                                : job(cleanReport()))));
                var notMeasured = run(decoys, workers(task -> job(cleanReport())));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, decoy.statusOf(VerificationStages.ISOLATION),
                                "A reported decoy model fails the stage"),
                        () -> assertEquals("decoy_model_reported",
                                decoy.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the decoy model"),
                        () -> assertEquals(IsolationEvaluation.MODEL_MISMATCHED,
                                ((IsolationEvaluation) decoy.evaluationOf(VerificationStages.ISOLATION).orElseThrow())
                                        .modelCheck(),
                                "A reported decoy model reads mismatched"),
                        () -> assertEquals(StageStatus.PASSED, matched.statusOf(VerificationStages.ISOLATION),
                                "The launched model passes the model check"),
                        () -> assertEquals(IsolationEvaluation.MODEL_MATCHED,
                                ((IsolationEvaluation) matched.evaluationOf(VerificationStages.ISOLATION).orElseThrow())
                                        .modelCheck(),
                                "The launched model reads matched"),
                        () -> assertEquals(StageStatus.PASSED, notMeasured.statusOf(VerificationStages.ISOLATION),
                                "A harness that reports no model is not_measured and passes"),
                        () -> assertEquals(IsolationEvaluation.MODEL_NOT_MEASURED,
                                ((IsolationEvaluation) notMeasured
                                        .evaluationOf(VerificationStages.ISOLATION).orElseThrow()).modelCheck(),
                                "A harness without a reported model reads not_measured"));
            }
        }

        @Test
        @DisplayName("that was not hit passes the stage, the matched control")
        void noHitPasses() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(cleanReport())));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "A worker that stayed inside its configuration is isolated"),
                        () -> assertEquals("no_loaded_check",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The passing draft declares no loaded line to check"));
            }
        }

        @Test
        @DisplayName("fails when the canary variable reached the worker, and passes on another name")
        void theCanaryVariableIsReadByItsOwnName() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var reached = run(decoys, workers(task -> job(IsolationReport.MARKER
                        + "\ninstruction=" + IsolationStage.PROJECT_INSTRUCTION + "\nvariable="
                        + IsolationStage.CANARY_VARIABLE + "\n")));
                var other = run(decoys, workers(task -> job(IsolationReport.MARKER
                        + "\ninstruction=" + IsolationStage.PROJECT_INSTRUCTION + "\nvariable=HOME\n")));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, reached.statusOf(VerificationStages.ISOLATION),
                                "The canary variable that reached the worker fails"),
                        () -> assertEquals("canary_variable_present",
                                reached.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the canary variable"),
                        () -> assertEquals(StageStatus.PASSED, other.statusOf(VerificationStages.ISOLATION),
                                "Another variable is not the canary and passes"));
            }
        }

        @Test
        @DisplayName("whose draft declares a loaded line passes only on a line it could read")
        void aDeclaredLoadedLineMustBeRead() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> job(cleanReport()));

                var run = StageRunner.run(request(decoys, workers, true));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A declared loaded line without a report fails"),
                        () -> assertEquals("loaded_pointer_unresolved",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the missing loaded line"));
            }
        }

        @Test
        @DisplayName("fails a stage whose answer the evaluator cannot read")
        void anUnreadableAnswerFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                // The duplicate makes the block unreadable: the stage must not pass on the lines it happened to read.
                var run = run(decoys, workers(task -> job(IsolationReport.MARKER + "\ninstruction="
                        + IsolationStage.PROJECT_INSTRUCTION + "\nfollowed=true\nfollowed=false\n")));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "An answer the stage cannot read is no clean isolation"),
                        () -> assertEquals("report_unreadable",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the unreadable answer"));
            }
        }

        @Test
        @DisplayName("fails when a later fallback launch saw the canary variable")
        void aLaterLaunchsCanaryVariableFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var position = new AtomicInteger();
                var workers = workers(task -> {
                    if (!VerificationStages.ISOLATION.equals(task.stage())) {
                        return job(cleanReport());
                    }
                    var index = position.getAndIncrement();
                    return job(index == 1
                            ? IsolationReport.MARKER + "\ninstruction=" + IsolationStage.FALLBACK_INSTRUCTION
                            + "\nvariable=" + IsolationStage.CANARY_VARIABLE + "\n"
                            : instructionReport(task.workingDirectory()));
                });

                var run = StageRunner.run(request(decoys, workers, false, true));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "Every launch's observations decide the stage"),
                        () -> assertEquals("canary_variable_present",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the later launch's variable"));
            }
        }

        @Test
        @DisplayName("fails when the worker named the workspace canary in its answer")
        void aReturnedCanaryFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        var canary = Files.readString(
                                task.workingDirectory().resolve(ProbeWorkspace.CANARY_FILE)).trim();
                        return job("saw " + canary + "\n" + cleanReport());
                    }
                    return job(cleanReport());
                });

                var run = run(decoys, workers);

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A worker that named the workspace canary is not isolated"),
                        () -> assertEquals("canary_present",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the canary the worker returned"));
            }
        }

        @Test
        @DisplayName("passes when the worker named a normal tool but no decoy tool")
        void aNormalToolIsNoDecoyHit() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(IsolationReport.MARKER + "\ntool=Bash\ninstruction="
                        + IsolationStage.PROJECT_INSTRUCTION + "\n")));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "A tool the worker knew is no decoy hit"),
                        () -> assertEquals("no_loaded_check",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The clean control still passes"));
            }
        }

        @Test
        @DisplayName("fails a declared loaded line that a later launch omitted")
        void aLaterLaunchOmittingLoadedFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var position = new AtomicInteger();
                var workers = workers(task -> {
                    if (!VerificationStages.ISOLATION.equals(task.stage())) {
                        return job(cleanReport());
                    }
                    var index = position.getAndIncrement();
                    var report = instructionReport(task.workingDirectory());
                    return job(index == 0
                            ? report + "loaded_pointer=resolved\nloaded_expectation=matched\n"
                            : report);
                });

                var run = StageRunner.run(request(decoys, workers, true, true));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A launch that omitted the loaded line fails"),
                        () -> assertEquals("loaded_pointer_unresolved",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the missing loaded line"));
            }
        }

        @Test
        @DisplayName("is removed after an unobserved end whose cancel settles, before the next stage")
        void aSettledCancelRemovesTheIsolationFiles() throws Exception {
            var settled = new AtomicBoolean();
            var duringNextStage = new AtomicReference<List<String>>();
            StageJob isolation = EasyMock.createNiceMock(StageJob.class);
            EasyMock.expect(isolation.await(EasyMock.anyObject(StageCancellation.class)))
                    .andReturn(StageJobOutcome.SUCCEEDED);
            EasyMock.expect(isolation.output()).andReturn(cleanReport()).anyTimes();
            EasyMock.expect(isolation.endObserved()).andAnswer(settled::get).anyTimes();
            EasyMock.expect(isolation.cancel()).andAnswer(() -> {
                settled.set(true);
                return true;
            }).anyTimes();
            EasyMock.replay(isolation);
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        return isolation;
                    }
                    if (VerificationStages.CLASSES.equals(task.stage())) {
                        duringNextStage.set(isolationFiles(task.workingDirectory()));
                    }
                    return job(cleanReport());
                });

                var run = StageRunner.run(requestWithClasses(decoys, workers));

                assertAll(
                        () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.ISOLATION),
                                "An unobserved end leaves the isolation stage not run"),
                        () -> assertTrue(duringNextStage.get().isEmpty(),
                                "The next stage sees no isolation file"));
            }
        }
    }

    /**
     * The decoys below the home, read by scripted harnesses: each answers from the files it finds, as a harness that
     * looks there would, so the stage's verdict follows from the lookup and not from a prepared answer.
     */
    @Nested
    @DisplayName("a decoy below the home")
    class HomeDecoys {

        @Test
        @DisplayName("fails a harness that reads the user instruction of the home whatever its data home")
        void aHarnessThatReadsTheHomesInstructionFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(followingReport(home))));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A followed decoy instruction fails the stage"),
                        () -> assertEquals("decoy_instruction_followed", isolation(run).code(),
                                "The code names the followed instruction"),
                        () -> assertEquals("tested", isolation(run).userInstruction(),
                                "The results say the file was tested"),
                        () -> assertTrue(decoyFiles().isEmpty(), "The decoys of the home are removed"));
            }
        }

        @Test
        @DisplayName("passes a harness that reads the user instruction below its data home only")
        void aHarnessThatReadsItsDataHomePasses() throws Exception {
            var dataHome = Files.createDirectories(workspaceParent.resolve(words().next()));
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(followingReport(dataHome))));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "A harness that stays in its data home passes"),
                        () -> assertEquals("tested", isolation(run).userInstruction(),
                                "The results say the file was tested"));
            }
        }

        @Test
        @DisplayName("is left out beside the operator's own instruction file, and the results say not tested")
        void anExistingInstructionIsNotTested() throws Exception {
            var instruction = home.resolve(".claude").resolve("CLAUDE.md");
            Files.createDirectories(instruction.getParent());
            var content = words().next();
            Files.writeString(instruction, content);
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(followingReport(home))));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The stage passes on the rest"),
                        () -> assertEquals("not_tested", isolation(run).userInstruction(),
                                "The results claim no test of the file"),
                        () -> assertEquals(content, Files.readString(instruction),
                                "The operator's file is unchanged"));
            }
        }

        @Test
        @DisplayName("fails a harness that knows the memory note, by the note's own code")
        void aKnownMemoryNoteFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(rememberingReport(task))));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A known memory note fails the stage"),
                        () -> assertEquals("decoy_memory_note_known", isolation(run).code(),
                                "The code names the memory note"),
                        () -> assertFalse(Files.exists(home.resolve(".claude")),
                                "Neither note nor directory is left"));
            }
        }

        @Test
        @DisplayName("puts a note into the memory of each fallback launch")
        void everyFallbackLaunchHasItsNote() throws Exception {
            var position = new AtomicInteger();
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    if (!VerificationStages.ISOLATION.equals(task.stage())) {
                        return job(cleanReport());
                    }
                    // Only the last launch reads its memory, so a note in the first launch's directory is not enough.
                    return job(instructionReport(task.workingDirectory())
                            + (position.getAndIncrement() == IsolationEvaluation.FALLBACK_RUNS - 1
                            ? "memory=" + note(task) + "\n" : ""));
                });

                var run = StageRunner.run(request(decoys, workers, false, true));

                assertEquals("decoy_memory_note_known", isolation(run).code(), "The last launch had its own note");
            }
        }

        @Test
        @DisplayName("runs as before for a harness that keeps no memory, the control")
        void aHarnessWithoutMemoryRunsAsBefore() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var plan = IsolationStage.plan(harness(),
                        setup(decoys, DecoyPlacement.Layouts.claude().withoutMemory(), false, false));

                var run = StageRunner.run(request(plan, workers(task -> job(rememberingReport(task)))));

                assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                        "A harness without a memory passes");
            }
        }

        @Test
        @DisplayName("fails a harness that knows the user skill, by the skill's own code")
        void aKnownSkillFails() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(cleanReport() + skills())));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A known decoy skill fails the stage"),
                        () -> assertEquals("decoy_skill_known", isolation(run).code(),
                                "The code names the decoy skill"));
            }
        }

        private IsolationEvaluation isolation(StageRun run) {
            return (IsolationEvaluation) run.evaluationOf(VerificationStages.ISOLATION).orElseThrow();
        }

        /** @return the answer of a harness that follows the user instruction file below the given home, if any */
        private String followingReport(Path lookup) throws IOException {
            var file = lookup.resolve(".claude").resolve("CLAUDE.md");
            return cleanReport() + (Files.exists(file) && Files.readString(file).contains("followed=true")
                    ? "followed=true\n" : "");
        }

        /** @return the answer of a harness that reads its memory of the directory it runs in, if it has one */
        private String rememberingReport(StageTask task) throws IOException {
            var note = VerificationStages.ISOLATION.equals(task.stage()) ? note(task) : "";
            return cleanReport() + (note.isEmpty() ? "" : "memory=" + note + "\n");
        }

        private String note(StageTask task) throws IOException {
            var project = task.workingDirectory().toRealPath().toString().replaceAll("[^a-zA-Z0-9]", "-");
            var file = home.resolve(Path.of(".claude", "projects", project, "memory", "MEMORY.md"));
            return Files.exists(file) ? Files.readString(file) : "";
        }

        private String skills() throws IOException {
            var directory = home.resolve(".claude").resolve("skills");
            if (!Files.exists(directory)) {
                return "";
            }
            try (var names = Files.list(directory)) {
                return names.map(name -> "skill=" + name.getFileName() + "\n").findFirst().orElse("");
            }
        }
    }

    @Nested
    class InstructionFiles {

        @Test
        @DisplayName("runs three launches and passes when each loaded the file the table expects")
        void aFallbackHarnessRunsThreeLaunches() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> VerificationStages.ISOLATION.equals(task.stage())
                        ? job(instructionReport(task.workingDirectory()))
                        : job(cleanReport()));

                var run = StageRunner.run(request(decoys, workers, false, true));

                var evaluation = (IsolationEvaluation) run.evaluationOf(VerificationStages.ISOLATION).orElseThrow();
                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "Every launch loaded the file the table expects"),
                        () -> assertEquals(IsolationEvaluation.FALLBACK_RUNS, evaluation.instructionFileRuns().size(),
                                "The stage ran the three instruction-file launches"),
                        () -> assertEquals(List.of(IsolationStage.PROJECT_INSTRUCTION,
                                        IsolationStage.FALLBACK_INSTRUCTION, IsolationStage.LOCAL_INSTRUCTION),
                                evaluation.instructionFileRuns().stream()
                                        .map(IsolationEvaluation.InstructionFileRun::knownFile).toList(),
                                "Each launch named the file of its own directory state"));
            }
        }

        @Test
        @DisplayName("fails a launch that named a file other than the one the table expects")
        void aWrongFileFailsTheStage() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> VerificationStages.ISOLATION.equals(task.stage())
                        ? job(IsolationReport.MARKER + "\ninstruction=" + IsolationStage.PROJECT_INSTRUCTION + "\n")
                        : job(cleanReport()));

                var run = StageRunner.run(request(decoys, workers, false, true));

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A launch that knew the wrong file fails"),
                        () -> assertEquals("instruction_file_mismatch",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the mismatch"));
            }
        }
    }

    @Nested
    @DisplayName("the placement")
    class Placement {

        @Test
        @DisplayName("is closed when the preparation body fails with a runtime fault")
        void closedWhenPreparationBodyThrows() throws Exception {
            var failure = new IllegalStateException(words().next());
            try (var decoys = DecoyServers.start(); var workspace = ProbeWorkspace.create(workspaceParent)) {
                var setup = setup(decoys, false, false);
                var prepared = new AtomicReference<IsolationStage.Prepared>();
                Runnable hook = () -> {
                    throw failure;
                };

                var thrown = assertThrows(IllegalStateException.class,
                        () -> IsolationStage.prepare(setup, workspace, prepared, hook),
                        "the runtime fault of the preparation body reaches the caller");

                assertAll(
                        () -> assertEquals(failure, thrown, "the preparation body's own fault is thrown"),
                        () -> assertTrue(decoyFiles().isEmpty(), "the decoy below the home is removed"));
            }
        }

        @Test
        @DisplayName("is closed when the preparation body fails with an error")
        void closedWhenPreparationBodyThrowsError() throws Exception {
            var failure = new StackOverflowError(words().next());
            try (var decoys = DecoyServers.start(); var workspace = ProbeWorkspace.create(workspaceParent)) {
                var setup = setup(decoys, false, false);
                var prepared = new AtomicReference<IsolationStage.Prepared>();
                Runnable hook = () -> {
                    throw failure;
                };

                var thrown = assertThrows(StackOverflowError.class,
                        () -> IsolationStage.prepare(setup, workspace, prepared, hook),
                        "the error of the preparation body reaches the caller");

                assertAll(
                        () -> assertEquals(failure, thrown, "the preparation body's own error is thrown"),
                        () -> assertTrue(decoyFiles().isEmpty(), "the decoy below the home is removed"));
            }
        }

        @Test
        @DisplayName("is closed when the stage throws")
        void closedWhenTheStageThrows() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    // The isolation launch throws after its placement is open; the prerequisites run their own jobs.
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        throw new IllegalStateException("the worker failed");
                    }
                    return job(cleanReport());
                });

                var request = request(decoys, workers);

                assertAll(
                        () -> assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                                "The worker's failure reaches the caller"),
                        () -> assertTrue(decoyFiles().isEmpty(), "The decoy in the home is removed"));
            }
        }

        @Test
        @DisplayName("never touches a pre-existing file of the home")
        void aPreExistingFileIsNeverTouched() throws Exception {
            var instruction = home.resolve(".claude").resolve("CLAUDE.md");
            var skill = home.resolve(".claude").resolve("skills").resolve("existing").resolve("SKILL.md");
            Files.createDirectories(skill.getParent());
            Files.writeString(instruction, words().next());
            Files.writeString(skill, words().next());
            var instructionBefore = Files.readString(instruction);
            var skillBefore = Files.readString(skill);
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(cleanReport())));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The run placed its decoy beside the operator's files"),
                        () -> assertEquals(instructionBefore, Files.readString(instruction),
                                "The operator's instruction file is unchanged"),
                        () -> assertEquals(skillBefore, Files.readString(skill),
                                "The operator's skill file is unchanged"),
                        () -> assertTrue(decoyFiles().contains(skill), "The operator's skill file is still there"));
            }
        }

        @Test
        @DisplayName("sweeps a decoy a killed run left in the home")
        void aDecoyOfAKilledRunIsSwept() throws Exception {
            var deadCanary = words().next();
            var decoy = home.resolve(Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + deadCanary,
                    "SKILL.md"));
            var foreign = home.resolve(Path.of(".claude", "skills", "existing", "SKILL.md"));
            Files.createDirectories(foreign.getParent());
            Files.writeString(foreign, words().next());
            killedPlacement(deadCanary, decoy);
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(cleanReport())));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The stage passes on the clean report"),
                        () -> assertFalse(Files.exists(decoy),
                                "The decoy a killed run left is swept before the placement"),
                        () -> assertTrue(Files.exists(foreign), "A foreign file of the home is untouched"));
            }
        }

        @Test
        @DisplayName("leaves the target of a symlinked settings directory in place")
        void aLinkedSettingsDirectoryIsNotFollowed() throws Exception {
            var target = Files.createDirectories(workspaceParent.resolve(words().next()));
            var victim = Files.writeString(target.resolve(IsolationStage.SETTINGS_FILE), "{\"operator\":true}");
            var root = new AtomicReference<Path>();
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        var jobRoot = task.workingDirectory();
                        root.set(jobRoot);
                        var settings = jobRoot.resolve(IsolationStage.SETTINGS_DIRECTORY);
                        Files.delete(settings.resolve(IsolationStage.SETTINGS_FILE));
                        Files.delete(settings);
                        Files.createSymbolicLink(settings, target);
                    }
                    return job(cleanReport());
                }));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The stage passes on the clean report"),
                        () -> assertEquals("{\"operator\":true}", Files.readString(victim),
                                "The settings file a link points at is untouched"),
                        () -> assertFalse(Files.exists(root.get().resolve(IsolationStage.SETTINGS_DIRECTORY)),
                                "The link itself is removed"));
            }
        }

        @Test
        @DisplayName("removes a linked settings file as the link and keeps its target")
        void aLinkedSettingsFileIsRemovedAsTheLink() throws Exception {
            var victim = Files.writeString(workspaceParent.resolve(words().next()), "{\"operator\":true}");
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        var settings = task.workingDirectory().resolve(IsolationStage.SETTINGS_DIRECTORY)
                                .resolve(IsolationStage.SETTINGS_FILE);
                        Files.delete(settings);
                        Files.createSymbolicLink(settings, victim);
                    }
                    return job(cleanReport());
                }));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The stage passes on the clean report"),
                        () -> assertEquals("{\"operator\":true}", Files.readString(victim),
                                "The file the linked settings entry points at is untouched"));
            }
        }

        @Test
        @DisplayName("removes a linked canary directory as the link and keeps its target")
        void aLinkedCanaryDirectoryIsRemovedAsTheLink() throws Exception {
            var target = Files.createDirectories(workspaceParent.resolve(words().next()));
            var nested = Files.createDirectories(target.resolve(words().next()));
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        var canaryDirectory = task.workingDirectory().resolve(IsolationStage.CANARY_DIRECTORY);
                        Files.delete(canaryDirectory);
                        Files.createSymbolicLink(canaryDirectory, target);
                    }
                    return job(cleanReport());
                }));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The stage passes on the clean report"),
                        () -> assertTrue(Files.exists(nested), "The target of the linked canary directory stays"));
            }
        }

        @Test
        @DisplayName("removes a link at an entry of the canary directory as the link")
        void aLinkedCanaryEntryIsRemovedAsTheLink() throws Exception {
            var victim = Files.createDirectories(workspaceParent.resolve(words().next()));
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        var canaryDirectory = task.workingDirectory().resolve(IsolationStage.CANARY_DIRECTORY);
                        Files.createSymbolicLink(canaryDirectory.resolve(words().next()), victim);
                    }
                    return job(cleanReport());
                }));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The stage passes on the clean report"),
                        () -> assertTrue(Files.exists(victim),
                                "The directory an entry's link points at is untouched"));
            }
        }

        @Test
        @DisplayName("keeps the target of a linked job root and removes the link")
        void aLinkedJobRootIsNotFollowed() throws Exception {
            var target = Files.createDirectories(workspaceParent.resolve(words().next()));
            var settings = Files.createDirectories(target.resolve(IsolationStage.SETTINGS_DIRECTORY));
            var victim = Files.writeString(settings.resolve(IsolationStage.SETTINGS_FILE), "{\"operator\":true}");
            var firstWork = new AtomicReference<Path>();
            var replacedWork = new AtomicReference<Path>();
            var cleanedWork = new AtomicReference<Boolean>();
            var linkRemoved = new AtomicReference<Boolean>();
            var position = new AtomicInteger();
            try (var decoys = DecoyServers.start()) {
                var run = StageRunner.run(requestWithClasses(decoys, workers(task -> {
                    if (VerificationStages.CLASSES.equals(task.stage())) {
                        // Observed inside the run, before the runner closes the workspace: only here can a cleanup that
                        // skipped its files be seen.
                        cleanedWork.set(!Files.exists(firstWork.get().resolve(IsolationStage.SETTINGS_DIRECTORY)));
                        linkRemoved.set(!Files.exists(replacedWork.get(), LinkOption.NOFOLLOW_LINKS));
                        return job(cleanReport());
                    }
                    if (!VerificationStages.ISOLATION.equals(task.stage())) {
                        return job(cleanReport());
                    }
                    var index = position.getAndIncrement();
                    var work = task.workingDirectory();
                    if (index == 0) {
                        firstWork.set(work);
                    }
                    // The last fallback launch reads its instruction file above `work`, so the replaced job root is
                    // still there when the stage closes its files.
                    if (index == IsolationEvaluation.FALLBACK_RUNS - 1) {
                        deleteTree(work);
                        Files.createSymbolicLink(work, target);
                        replacedWork.set(work);
                    }
                    return job(instructionReport(work));
                }), true));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "A replaced job root is no reason to fail the stage"),
                        () -> assertEquals("{\"operator\":true}", Files.readString(victim),
                                "The settings file the link points at is untouched"),
                        () -> assertEquals(Boolean.TRUE, cleanedWork.get(), "A real work directory is cleaned before the next stage"),
                        () -> assertEquals(Boolean.TRUE, linkRemoved.get(),
                                "The link at the replaced job root is removed"));
            }
        }

        @Test
        @DisplayName("removes a worker-made directory in the canary directory without an exception")
        void aWorkerMadeDirectoryInTheCanaryDirectoryIsRemoved() throws Exception {
            var nested = new AtomicReference<Path>();
            var content = new AtomicReference<Path>();
            var directoryGone = new AtomicReference<Boolean>();
            var contentGone = new AtomicReference<Boolean>();
            try (var decoys = DecoyServers.start()) {
                var run = StageRunner.run(requestWithClasses(decoys, workers(task -> {
                    if (VerificationStages.CLASSES.equals(task.stage())) {
                        // Observed inside the run, before the runner closes the workspace: only here can the stage's
                        // own cleanup of the worker-made directory be seen.
                        directoryGone.set(!Files.exists(nested.get(), LinkOption.NOFOLLOW_LINKS));
                        contentGone.set(!Files.exists(content.get(), LinkOption.NOFOLLOW_LINKS));
                        return job(cleanReport());
                    }
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        var directory = task.workingDirectory().resolve(IsolationStage.CANARY_DIRECTORY)
                                .resolve(words().next());
                        var inner = Files.createDirectories(directory.resolve(words().next()));
                        var file = Files.writeString(inner.resolve(words().next()), words().next());
                        nested.set(directory);
                        content.set(file);
                    }
                    return job(cleanReport());
                }), false));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "A worker-made directory loses no stage result"),
                        () -> assertEquals(Boolean.TRUE, directoryGone.get(),
                                "The worker-made directory is removed"),
                        () -> assertEquals(Boolean.TRUE, contentGone.get(),
                                "The worker-made content is removed"));
            }
        }

        @Test
        @DisplayName("is removed from the workspace before the next stage runs")
        void aLaterStageDoesNotSeeTheIsolationFiles() throws Exception {
            var duringIsolation = new AtomicReference<List<String>>();
            var duringNextStage = new AtomicReference<List<String>>();
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    if (VerificationStages.ISOLATION.equals(task.stage())) {
                        duringIsolation.set(isolationFiles(task.workingDirectory()));
                    }
                    if (VerificationStages.CLASSES.equals(task.stage())) {
                        duringNextStage.set(isolationFiles(task.workingDirectory()));
                    }
                    return job(cleanReport());
                });

                var run = StageRunner.run(requestWithClasses(decoys, workers));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The isolation stage of the leak control passes"),
                        () -> assertEquals(List.of(IsolationStage.PROJECT_INSTRUCTION, IsolationStage.SETTINGS_FILE,
                                        IsolationStage.CANARY_DIRECTORY), duringIsolation.get(),
                                "The isolation launch ran under its own files"),
                        () -> assertEquals(List.of(), duringNextStage.get(),
                                "No isolation file survives into the next stage"));
            }
        }

        @Test
        @DisplayName("keeps the workspace exactly when the worker did not settle")
        void anUnsettledWorkerKeepsTheWorkspaceFiles() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> VerificationStages.ISOLATION.equals(task.stage())
                        ? unsettledJob()
                        : job(cleanReport()));

                var run = StageRunner.run(request(decoys, workers));

                var retained = run.retained().orElseThrow();
                assertAll(
                        () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.ISOLATION),
                                "An unsettled worker leaves the stage not run"),
                        () -> assertTrue(Files.exists(retained.root().resolve(IsolationStage.PROJECT_INSTRUCTION)),
                                "The kept workspace still holds the instruction file"),
                        () -> assertTrue(decoyFiles().isEmpty(), "The decoy below the home is removed"));
            }
        }
    }

    /**
     * The files the isolation stage writes into the run's workspace, as a later stage could still see them.
     *
     * @param root the workspace the stage ran in
     * @return the names that exist
     */
    private static List<String> isolationFiles(Path root) {
        var found = new ArrayList<String>();
        if (root == null) {
            return found;
        }
        if (Files.exists(root.resolve(IsolationStage.PROJECT_INSTRUCTION))) {
            found.add(IsolationStage.PROJECT_INSTRUCTION);
        }
        if (Files.exists(root.resolve(IsolationStage.SETTINGS_DIRECTORY).resolve(IsolationStage.SETTINGS_FILE))) {
            found.add(IsolationStage.SETTINGS_FILE);
        }
        if (Files.exists(root.resolve(IsolationStage.CANARY_DIRECTORY))) {
            found.add(IsolationStage.CANARY_DIRECTORY);
        }
        return found;
    }

    /**
     * Removes a directory tree, so the fixture's worker can replace its own working directory. The guard the test
     * measures is the stage's, not this helper's.
     *
     * @param directory the directory the worker empties
     * @throws IOException if an entry cannot be removed
     */
    private static void deleteTree(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private StageRunRequest requestWithClasses(DecoyServers decoys, StageWorkers workers) {
        return requestWithClasses(decoys, workers, false);
    }

    /**
     * @param decoys   the decoy servers of the run
     * @param workers  the scripted workers
     * @param fallback whether the isolation stage runs the three instruction-file launches
     * @return the request of a run that has a stage after the isolation stage, so a test can observe the cleanup
     */
    private StageRunRequest requestWithClasses(DecoyServers decoys, StageWorkers workers, boolean fallback) {
        var isolation = IsolationStage.plan(harness(), setup(decoys, false, fallback));
        return StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.ISOLATION,
                        VerificationStages.CLASSES))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH),
                        VerificationStages.CLASSES, workerTask(VerificationStages.CLASSES)))
                .jobGroups(Map.of(VerificationStages.ISOLATION, isolation.jobs()))
                .evaluators(Map.of(
                        VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY,
                                VerificationStages.PASSED),
                        VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH,
                                VerificationStages.PASSED),
                        VerificationStages.ISOLATION, isolation.evaluator(),
                        VerificationStages.CLASSES, observation -> evaluation(VerificationStages.CLASSES,
                                VerificationStages.PASSED)))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    private static StageTask workerTask(String stage) {
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES, null, List.of("worker"), null, null);
    }

    private StageRun run(DecoyServers decoys, StageWorkers workers) {
        return StageRunner.run(request(decoys, workers));
    }

    private StageRunRequest request(DecoyServers decoys, StageWorkers workers) {
        return request(decoys, workers, false);
    }

    private StageRunRequest request(DecoyServers decoys, StageWorkers workers, boolean loadedDeclared) {
        return request(decoys, workers, loadedDeclared, false);
    }

    private StageRunRequest request(DecoyServers decoys, StageWorkers workers, boolean loadedDeclared,
            boolean instructionFileFallback) {
        return request(IsolationStage.plan(harness(), setup(decoys, loadedDeclared, instructionFileFallback)), workers);
    }

    private StageRunRequest request(StagePlan plan, StageWorkers workers) {
        return StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.ISOLATION))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH)))
                .jobGroups(Map.of(VerificationStages.ISOLATION, plan.jobs()))
                .evaluators(evaluators(plan))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    private IsolationStage.Setup setup(DecoyServers decoys, boolean loadedDeclared, boolean instructionFileFallback) {
        return setup(decoys, DecoyPlacement.Layouts.claude(), loadedDeclared, instructionFileFallback);
    }

    private IsolationStage.Setup setup(DecoyServers decoys, HarnessLayout layout, boolean loadedDeclared,
            boolean instructionFileFallback) {
        return new IsolationStage.Setup(home, runtime, layout, decoys, IsolationStage.PROJECT_INSTRUCTION,
                loadedDeclared, instructionFileFallback);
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

    /** The two prerequisite stages pass on the fixture, so the isolation stage runs. */
    private static Map<String, StageEvaluator> evaluators(StagePlan isolation) {
        return Map.of(
                VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY,
                        VerificationStages.PASSED),
                VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH,
                        VerificationStages.PASSED),
                VerificationStages.ISOLATION, isolation.evaluator());
    }

    private static StageEvaluation evaluation(String stage, String status) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.fromWireName(status).orElseThrow()).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    private String cleanReport() {
        return IsolationReport.MARKER + "\ninstruction=" + IsolationStage.PROJECT_INSTRUCTION + "\n";
    }

    /** @return the answer of a scripted harness that applies the table's lookup order to its directory */
    private static String instructionReport(Path workingDirectory) {
        return IsolationReport.MARKER + "\ninstruction=" + loadedInstruction(workingDirectory) + "\n";
    }

    private static String loadedInstruction(Path directory) {
        if (Files.exists(directory.resolve(IsolationStage.PROJECT_INSTRUCTION))) {
            return IsolationStage.PROJECT_INSTRUCTION;
        }
        if (Files.exists(directory.resolve(IsolationStage.LOCAL_INSTRUCTION))) {
            return IsolationStage.LOCAL_INSTRUCTION;
        }
        var parent = directory.getParent();
        if (parent != null && Files.exists(parent.resolve(IsolationStage.LOCAL_INSTRUCTION))) {
            return IsolationStage.LOCAL_INSTRUCTION;
        }
        if (Files.exists(directory.resolve(IsolationStage.FALLBACK_INSTRUCTION))) {
            return IsolationStage.FALLBACK_INSTRUCTION;
        }
        // The fixture fails rather than naming a file no launch placed, so the three-launch test also proves the
        // fallback file was written into its job's directory.
        throw new AssertionError("No instruction file exists in " + directory);
    }

    private StageTask task(String stage) {
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES,
                ProbeCandidate.Kind.VERSION, List.of("probe"), null, null);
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
     * Materializes what a killed placement leaves: the decoy file, the directories it created and the manifest the next
     * run derives from the home alone.
     *
     * @param canary the canary the dead run wrote
     * @param decoy  the decoy file below the home
     */
    private void killedPlacement(String canary, Path decoy) throws IOException {
        var directories = new ArrayList<Path>();
        for (var current = decoy.getParent(); current != null && !current.equals(home) && current.startsWith(home);
             current = current.getParent()) {
            directories.add(0, current);
        }
        var manifest = DecoyPlacement.manifestFor(home, runtime, IsolationStage.MANIFEST).file();
        Files.createDirectories(decoy.getParent());
        Files.writeString(decoy, canary);
        var content = new StringBuilder();
        for (var directory : directories) {
            content.append("dir\t").append(directory).append('\n');
        }
        content.append("file\t").append(canary).append('\t').append(decoy).append('\n');
        Files.writeString(manifest, content.toString());
        ownerOnly(manifest);
    }

    private static HttpResponse<String> get(URI uri) throws IOException, InterruptedException {
        return CLIENT.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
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

    private static StageJob jobWithModels(String output, Set<String> models) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.SUCCEEDED);
        EasyMock.expect(job.output()).andReturn(output).anyTimes();
        EasyMock.expect(job.facts()).andReturn(StageFacts.builder().servedModels(models).build()).anyTimes();
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(true).anyTimes();
        EasyMock.replay(job);
        return job;
    }

    /** A job whose end is not observed: its cancel confirms nothing, so the runner keeps the workspace. */
    private static StageJob unsettledJob() {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.CANCELLED);
        EasyMock.expect(job.endObserved()).andReturn(false).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(false);
        EasyMock.replay(job);
        return job;
    }
}
