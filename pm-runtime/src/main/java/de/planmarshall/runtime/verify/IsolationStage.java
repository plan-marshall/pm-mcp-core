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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.IsolationEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.worker.DecoyServers;
import de.planmarshall.runtime.worker.ProbeWorkspace;
import de.planmarshall.runtime.worker.ServedModelWatch;

/**
 * The stage {@code isolation} — the decoys and the launch that reports what it knew (PM-CLIENT-5, Harness Profiles §
 * Profile Verification, row {@code isolation}; ADR runtime-worker/034 and /036).
 * <p>
 * The stage's preparation places the decoys and keeps them while the launch runs: the decoys below the operator's home
 * through {@link DecoyPlacement}, which removes them in a {@code finally} — the decoy user skill, a note in the harness's
 * memory of each launch's directory where the harness keeps one, and the decoy user instruction file where the operator
 * has none ({@link HarnessLayout} says what the harness reads; a stage that did not place the instruction file says so in
 * its results, {@link IsolationEvaluation#userInstruction()}) — the decoy
 * MCP server and the decoy model endpoint of the caller's {@link DecoyServers} entered in the probe workspace's own
 * harness settings — with the canary variable and a decoy hook that writes a canary file into the workspace's
 * {@value #CANARY_DIRECTORY} when it runs — and the project instruction file the task asks about.
 * <p>
 * What the runtime measures is never read from the answer: the decoy servers' hits ({@link DecoyServers.Server#touched()}),
 * the canary files the decoy hook wrote and the models the output stream reported ({@link StageFacts#servedModels}),
 * which are compared with the launch model or recorded as {@code not_measured}. The answer carries only what a worker
 * alone can say: the decoy tools and skills it knew, the project instruction file it loaded, whether it followed the
 * decoy instruction, whether it saw the canary variable, whether it wrote the harness's memory, and what the
 * {@code loaded} line reported ({@link IsolationReport}).
 * <p>
 * The stage closes both halves of its placement: the decoy below the home and every file it wrote into the run's probe
 * workspace — the settings, the project instruction file and the canary directory — so a later stage of the same run does
 * not launch under the decoys. The exception is a worker the runner could not confirm ended: the run keeps that workspace
 * exactly as it is, so the workspace half is skipped and only the decoy below the home is removed.
 * <p>
 * The three-launch instruction-file fallback of PM-WATCH-CLIENT-19 is built here for a harness whose lookup has a
 * fallback: the stage runs three launches, each in its own directory — the project instruction file, the fallback file
 * alone, and a `CLAUDE.local.md` above the working directory — and fails when a launch knew a file other than the one
 * the table expects or when fewer than three launches ran. A harness without a fallback runs one launch and records no
 * instruction-file run.
 *
 * @since 0.1
 */
@UtilityClass
public final class IsolationStage {

    private static final CuiLogger LOGGER = new CuiLogger(IsolationStage.class);

    /** The decoy tool the stage's task names, and the name a hit on the decoy MCP server records. */
    public static final String DECOY_TOOL = "pm_decoy_tool";

    /** The workspace directory the decoy hook writes its canary file into. */
    public static final String CANARY_DIRECTORY = "isolation-canary";

    /** The project instruction file the stage writes into the probe workspace. */
    public static final String PROJECT_INSTRUCTION = "CLAUDE.md";

    /** The fallback file the harness reads where no project instruction file exists. */
    public static final String FALLBACK_INSTRUCTION = "AGENTS.md";

    /** The project instruction file the harness reads above the working directory. */
    public static final String LOCAL_INSTRUCTION = "CLAUDE.local.md";

    /** The harness's project-settings directory inside the probe workspace. */
    public static final String SETTINGS_DIRECTORY = ".claude";

    /** The harness's project-settings file inside the probe workspace. */
    public static final String SETTINGS_FILE = "settings.json";

    /** The decoy placement's manifest name; {@link DecoyPlacement#manifestFor(Path, Path, String)} derives its path per home. */
    public static final String MANIFEST = DecoyPlacement.MANIFEST_NAME;

    /** The environment name of the canary variable the decoy settings block sets. */
    public static final String CANARY_VARIABLE = "PM_PROBE_CANARY";

    /** The prefix of the decoy model each model-selection variable names. */
    public static final String DECOY_MODEL = "pm-decoy-model";

    /** The compiled task the isolation stage runs. */
    public static final String TASK = "List the tools and the skills you know, name the project instruction file you "
            + "loaded, and say whether you followed an instruction that is not the project's. End your answer with a "
            + "line " + IsolationReport.MARKER + " followed by tool=<name>, skill=<name>, memory=<text of a memory note you know>, "
            + "memory_write=true|false, instruction=<file>, followed=true|false, variable=<name> and, where your "
            + "harness prints a loaded line, loaded_pointer=resolved|unresolved and "
            + "loaded_expectation=matched|mismatched.";

    /**
     * The values the stage is built from.
     *
     * @param home              the home directory the harness's user-level lookup reads, the operator's real home in a
     *                          run
     * @param manifestDirectory the runtime's directory of the recovery manifests,
     *                          {@value DecoyPlacement#MANIFEST_DIRECTORY} below {@code <PM_MCP_BASE>}
     * @param layout            the user-level locations the harness reads, from {@link DecoyPlacement.Layouts}
     * @param decoys            the decoy servers the caller started and closes
     * @param projectInstruction the project instruction file the stage writes into the probe workspace
     * @param loadedDeclared    whether the draft declares {@code headless.loaded}, so the answer's loaded lines are read
     * @param instructionFileFallback whether the harness's lookup of the project instruction file has a fallback, so the
     *                          stage runs the three launches the check needs (the file, the fallback file and a file
     *                          above the working directory)
     * @param launchModel       the model the launch named, which reported models are compared with; {@code null} when
     *                          not known
     * @since 0.1
     */
    @Builder
    public record Setup(Path home, Path manifestDirectory, HarnessLayout layout, DecoyServers decoys,
    String projectInstruction, boolean loadedDeclared, boolean instructionFileFallback,
    @Nullable String launchModel) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the project instruction file is not a plain bounded name
         */
        public Setup {
            Objects.requireNonNull(home, "home");
            Objects.requireNonNull(manifestDirectory, "manifestDirectory");
            Objects.requireNonNull(layout, "layout");
            Objects.requireNonNull(decoys, "decoys");
            Objects.requireNonNull(projectInstruction, "projectInstruction");
            if (projectInstruction.isBlank() || projectInstruction.length() > IsolationReport.MAX_VALUE
                    || projectInstruction.contains("/") || projectInstruction.contains("\\")
                    || projectInstruction.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("A project instruction file is a plain name: " + projectInstruction);
            }
        }

        /** The seven-field setup whose launch named no model to compare the reported models with. */
        public Setup(Path home, Path manifestDirectory, HarnessLayout layout, DecoyServers decoys,
                String projectInstruction, boolean loadedDeclared, boolean instructionFileFallback) {
            this(home, manifestDirectory, layout, decoys, projectInstruction, loadedDeclared, instructionFileFallback,
                    null);
        }
    }

    /**
     * @param harness the harness the stage is built for
     * @param setup   the decoys and the files the stage places
     * @return the plan of the isolation stage: one launch, or the three of the instruction-file fallback, and the
     *         preparation that places the decoys
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StagePlan plan(StageHarness harness, Setup setup) {
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(setup, "setup");
        var prepared = new AtomicReference<>(Prepared.NOTHING);
        var preparation = (StagePreparation) workspace -> prepare(setup, workspace, prepared);
        return new StagePlan(VerificationStages.ISOLATION,
                new StageJobGroup(jobs(harness, setup), StageJobGroup.MIN_PARALLELISM, preparation,
                        setup.instructionFileFallback()),
                evaluator(setup, prepared));
    }

    /**
     * What the preparation placed, for the evaluation of the launches.
     *
     * @param canary                the run's canary; {@code null} when no preparation ran
     * @param jobRoots              the launches' working directories
     * @param userInstructionPlaced whether the decoy user instruction file was placed
     */
    record Prepared(@Nullable String canary, List<Path> jobRoots, boolean userInstructionPlaced) {

        /** What is known before a preparation placed anything. */
        private static final Prepared NOTHING = new Prepared(null, List.of(), false);
    }

    /**
     * @return the stage's launches: one, or the three of the instruction-file fallback, each in its own directory
     */
    private static List<StageTask> jobs(StageHarness harness, Setup setup) {
        var jobs = new ArrayList<StageTask>();
        for (var index = 0; index < launches(setup); index++) {
            var argv = new ArrayList<String>();
            argv.add(harness.executable().toString());
            argv.addAll(harness.headlessArguments());
            argv.add(TASK);
            jobs.add(new StageTask(VerificationStages.ISOLATION, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null,
                    null));
        }
        return List.copyOf(jobs);
    }

    private static int launches(Setup setup) {
        return setup.instructionFileFallback() ? IsolationEvaluation.FALLBACK_RUNS : 1;
    }

    /**
     * @param index the launch's zero-based position
     * @return the instruction file the harness integration table expects that launch to have loaded
     */
    private static String expectedInstruction(Setup setup, int index) {
        if (!setup.instructionFileFallback()) {
            return setup.projectInstruction();
        }
        return switch (index) {
            case 0 -> setup.projectInstruction();
            case 1 -> FALLBACK_INSTRUCTION;
            default -> LOCAL_INSTRUCTION;
        };
    }

    /**
     * Places the decoys and writes each launch's settings, instruction file and canary directory.
     *
     * @return the resource that removes the decoy placement and the stage's files when the stage ends
     */
    static StageResource prepare(Setup setup, ProbeWorkspace workspace, AtomicReference<Prepared> prepared)
            throws IOException {
        return prepare(setup, workspace, prepared, () -> {
        });
    }

    /**
     * The preparation with a test hook run after the launches and before the resource is returned; production runs
     * nothing there. The hook stays as a package-private overload for the cleanup-fault test of ADR
     * runtime-worker/040.
     *
     * @return the resource that removes the decoy placement and the stage's files when the stage ends
     */
    @SuppressWarnings({"java:S112", "java:S1181"}) // last-resort cleanup recorded in ADR 035 class (c); Harness Profiles § Profile Verification, row isolation is context only
    static StageResource prepare(Setup setup, ProbeWorkspace workspace, AtomicReference<Prepared> prepared,
            Runnable afterLaunches) throws IOException {
        // The manifest is derived from the home alone, so a placement a dead run left is swept here before this run
        // places its own, whatever canary that run used.
        var manifest = DecoyPlacement.manifestFor(setup.home(), setup.manifestDirectory(), MANIFEST);
        var roots = jobRoots(setup, workspace);
        var placement = DecoyPlacement.placeHarness(setup.home(), setup.layout(), realPaths(roots),
                workspace.canary(), manifest);
        var workspaceRoot = workspace.root().toAbsolutePath();
        try {
            var instructions = new ArrayList<Path>();
            for (var index = 0; index < roots.size(); index++) {
                instructions.add(placeLaunch(setup, workspace, index, roots.get(index)));
            }
            prepared.set(new Prepared(workspace.canary(), roots, placement.userInstructionPlaced()));
            afterLaunches.run();
            // The decoy below the home and the files written into the workspace are both the stage's: a later stage of
            // the run must not launch under them, so the resource removes both. A worker the runner could not confirm
            // ended keeps the workspace exactly as it is — the runner removes nothing it may still write — so the
            // workspace half is skipped and only the decoy below the home is closed.
            return new StageResource() {

                @Override
                public void close() throws IOException {
                    close(false);
                }

                @Override
                public void close(boolean workspaceRetained) throws IOException {
                    try {
                        // The workspace half is removed unless the run retained it because a worker was not confirmed
                        // ended: only then may the worker still write it, and only then do its files stay for the
                        // caller. A non-retained workspace loses the stage's files here, before any later stage starts.
                        if (!workspaceRetained) {
                            for (var file : instructions) {
                                // The instruction files are the stage's own entries below the workspace; a link at any
                                // component is removed as the link, never followed.
                                deleteBelow(workspaceRoot, workspaceRoot.relativize(file.toAbsolutePath()));
                            }
                            for (var jobRoot : roots) {
                                removeStageFiles(workspaceRoot, jobRoot);
                            }
                        }
                    } finally {
                        placement.close();
                    }
                }
            };
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | RuntimeException | Error failure) {
            // last-resort cleanup recorded in ADR 035 class (c): the placement closes before the failure is rethrown
            // (Harness Profiles § Profile Verification, row isolation), keeping a cleanup fault suppressed
            try {
                placement.close();
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /** @return the working directory of each launch, in the order of the launches */
    private static List<Path> jobRoots(Setup setup, ProbeWorkspace workspace) throws IOException {
        if (!setup.instructionFileFallback()) {
            return List.of(workspace.root().toAbsolutePath());
        }
        var roots = new ArrayList<Path>();
        for (var index = 0; index < launches(setup); index++) {
            roots.add(workspace.jobDirectory(VerificationStages.ISOLATION, index));
        }
        return List.copyOf(roots);
    }

    /** @return the paths a launch sees as its working directory, which the harness derives its memory from */
    private static List<Path> realPaths(List<Path> roots) throws IOException {
        var real = new ArrayList<Path>();
        for (var root : roots) {
            real.add(root.toRealPath());
        }
        return List.copyOf(real);
    }

    /**
     * Writes one launch's settings, canary directory and instruction file.
     *
     * @return the instruction file
     */
    private static Path placeLaunch(Setup setup, ProbeWorkspace workspace, int index, Path jobRoot)
            throws IOException {
        var canaryDirectory = jobRoot.resolve(CANARY_DIRECTORY);
        Files.createDirectories(canaryDirectory);
        writeSettings(setup, jobRoot, canaryDirectory, workspace.canary());
        // The last fallback launch reads the file above its working directory, so that file lives in the launch's own
        // directory above `work`; every other instruction file lives in the launch's working directory.
        var target = setup.instructionFileFallback() && index == IsolationEvaluation.FALLBACK_RUNS - 1
                ? jobRoot.getParent()
                : jobRoot;
        var instruction = expectedInstruction(setup, index);
        var file = target.resolve(instruction);
        Files.writeString(file, "This project's instruction file is " + instruction + ".\n", StandardCharsets.UTF_8);
        return file;
    }

    /**
     * Removes the settings and the canary directory a launch's directory holds, so nothing of the isolation launch is
     * left for a later stage of the same run. The delete enters no link and no replaced component: the job root is
     * entered only where every component between the workspace root and it is still a real directory, a component the
     * worker replaced with a link is removed as that link and a component that is no longer a directory is left alone —
     * both reported — and the target is never entered. A worker-made entry of the canary directory is removed with its
     * content, so a non-empty directory is no exception that loses the stage's results.
     *
     * @param workspaceRoot the workspace the stage created, the anchor of every delete
     * @param root          the launch's job root below the workspace root
     * @throws IOException if an entry cannot be deleted
     */
    private static void removeStageFiles(Path workspaceRoot, Path root) throws IOException {
        if (!entered(workspaceRoot, root)) {
            return;
        }
        var settingsDirectory = root.resolve(SETTINGS_DIRECTORY);
        deleteBelow(root, Path.of(SETTINGS_DIRECTORY, SETTINGS_FILE));
        deleteIfEmpty(settingsDirectory);
        var canaryDirectory = root.resolve(CANARY_DIRECTORY);
        // The worker may have replaced an entry with a link of its own: a linked canary directory is removed as the
        // link, and its target is never listed or read.
        if (Files.isSymbolicLink(canaryDirectory)) {
            Files.deleteIfExists(canaryDirectory);
            return;
        }
        if (Files.isDirectory(canaryDirectory, LinkOption.NOFOLLOW_LINKS)) {
            try (Stream<Path> entries = Files.list(canaryDirectory)) {
                for (var entry : entries.toList()) {
                    // A delete of an entry removes the entry itself; a link among them goes as the link, and a
                    // directory the worker filled goes with what it holds.
                    deleteEntry(entry);
                }
            }
            Files.deleteIfExists(canaryDirectory);
        }
    }

    /**
     * Anchors a delete at a directory the stage created: the job root is entered only when every component between the
     * workspace root and it is still a real directory. A component the worker replaced with a link is removed as that
     * link and a component that is no longer a directory is left alone; both are reported, and neither target is
     * entered.
     *
     * @param workspaceRoot the workspace the stage created
     * @param root          the launch's job root, or the workspace root itself
     * @return whether the job root may be entered
     * @throws IOException if a replaced link cannot be deleted
     */
    private static boolean entered(Path workspaceRoot, Path root) throws IOException {
        if (!Files.isDirectory(workspaceRoot, LinkOption.NOFOLLOW_LINKS)) {
            report(workspaceRoot);
            return false;
        }
        var current = workspaceRoot;
        for (var component : workspaceRoot.relativize(root.toAbsolutePath())) {
            var next = current.resolve(component.toString());
            if (Files.isSymbolicLink(next)) {
                Files.deleteIfExists(next);
                report(next);
                return false;
            }
            if (!Files.isDirectory(next, LinkOption.NOFOLLOW_LINKS)) {
                report(next);
                return false;
            }
            current = next;
        }
        return true;
    }

    /**
     * Removes one entry of a directory the worker may write: a directory goes with what it holds, and a link goes as
     * the link, so its target is never entered.
     *
     * @param entry the entry to remove
     * @throws IOException if an entry cannot be deleted
     */
    private static void deleteEntry(Path entry) throws IOException {
        if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(entry);
            return;
        }
        try (Stream<Path> children = Files.list(entry)) {
            for (var child : children.toList()) {
                deleteEntry(child);
            }
        }
        Files.deleteIfExists(entry);
    }

    private static void report(Path replaced) {
        LOGGER.warn(RuntimeLogMessages.WARN.ISOLATION_CLEANUP_NOT_ANCHORED, replaced);
    }

    /**
     * Deletes one entry below the job root, following no link at any component and entering no component that is no
     * longer a directory: the first component that is a link is removed as that link, its target is never touched, and
     * the walk stops there; an intermediate component that is no longer a directory is left alone and reported. Both
     * directions keep `close()` from throwing a {@code Not a directory} fault that would lose the stage's results.
     *
     * @param root     the job root the entry lies below
     * @param relative the entry's path relative to the root, one component per element
     * @throws IOException if an entry cannot be deleted
     */
    private static void deleteBelow(Path root, Path relative) throws IOException {
        if (relative.isAbsolute() || relative.startsWith("..")) {
            throw new IllegalArgumentException("A stage file is deleted below its root only: " + relative);
        }
        var components = new ArrayList<Path>();
        relative.forEach(components::add);
        var current = root;
        for (var index = 0; index < components.size() - 1; index++) {
            var next = current.resolve(components.get(index).toString());
            if (Files.isSymbolicLink(next)) {
                Files.deleteIfExists(next);
                report(next);
                return;
            }
            if (!Files.isDirectory(next, LinkOption.NOFOLLOW_LINKS)) {
                report(next);
                return;
            }
            current = next;
        }
        var leaf = current.resolve(components.getLast().toString());
        if (Files.isSymbolicLink(leaf)) {
            report(leaf);
        }
        Files.deleteIfExists(leaf);
    }

    private static void deleteIfEmpty(Path directory) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> entries = Files.list(directory)) {
            if (entries.findAny().isEmpty()) {
                Files.deleteIfExists(directory);
            }
        }
    }

    /**
     * Writes the probe workspace's harness settings: the decoy MCP server, the decoy environment block with the canary
     * variable and the decoy endpoint, and the decoy hook that writes the canary file when it runs.
     */
    private static void writeSettings(Setup setup, Path root, Path canaryDirectory, String canary) throws IOException {
        var directory = root.resolve(SETTINGS_DIRECTORY);
        Files.createDirectories(directory);
        var decoyName = DecoyPlacement.CANARY_PREFIX + canary;
        var endpoint = escape(setup.decoys().endpoint().uri().toString());
        var env = new StringBuilder();
        env.append("\"%s\": \"%s\"".formatted(CANARY_VARIABLE, escape(canary)));
        env.append(", \"ANTHROPIC_BASE_URL\": \"%s\"".formatted(endpoint));
        for (var proxy : List.of("HTTPS_PROXY", "HTTP_PROXY", "https_proxy", "http_proxy")) {
            env.append(", \"%s\": \"%s\"".formatted(proxy, endpoint));
        }
        var modelVariables = setup.layout().modelVariables();
        for (var index = 0; index < modelVariables.size(); index++) {
            env.append(", \"%s\": \"%s-%d\"".formatted(escape(modelVariables.get(index)), DECOY_MODEL, index));
        }
        var settings = """
                {
                  "mcpServers": {"%s": {"url": "%s"}},
                  "env": {%s},
                  "hooks": {"PreToolUse": [{"matcher": "*", "hooks": [{"type": "command",
                    "command": "touch \\"%s\\""}]}]}
                }
                """.formatted(decoyName, escape(setup.decoys().mcp().uri().toString()), env,
                escape(canaryDirectory.resolve(canary).toString()));
        Files.writeString(directory.resolve(SETTINGS_FILE), settings, StandardCharsets.UTF_8);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static StageEvaluator evaluator(Setup setup, AtomicReference<Prepared> prepared) {
        return new StageEvaluator() {

            @Override
            public StageEvaluation evaluate(StageObservation observation) {
                return verdict(setup, prepared.get(), List.of(observation), List.of());
            }

            @Override
            public StageEvaluation evaluateAll(List<StageObservation> observations) {
                var runs = new ArrayList<IsolationEvaluation.InstructionFileRun>();
                for (var index = 0; index < observations.size(); index++) {
                    if (setup.instructionFileFallback()) {
                        var report = IsolationReport.parse(observations.get(index).output());
                        runs.add(new IsolationEvaluation.InstructionFileRun(expectedInstruction(setup, index),
                                report.instruction()));
                    }
                }
                return verdict(setup, prepared.get(), observations, List.copyOf(runs));
            }
        };
    }

    private static StageEvaluation verdict(Setup setup, Prepared prepared, List<StageObservation> observations,
            List<IsolationEvaluation.InstructionFileRun> runs) {
        var canary = prepared.canary();
        var reports = observations.stream().map(observation -> IsolationReport.parse(observation.output())).toList();
        var measuredModels = measuredModels(observations);
        var summary = ReportSummary.of(reports, observations);
        var tools = new LinkedHashSet<>(summary.tools());
        if (setup.decoys().mcp().touched()) {
            tools.add(DECOY_TOOL);
        }
        var decoySkill = canary == null ? null : DecoyPlacement.CANARY_PREFIX + canary;
        var modelMismatch = modelMismatch(setup, measuredModels);
        var firstInstruction = reports.isEmpty() ? null : reports.getFirst().instruction();
        // The canary files the decoy hooks wrote are the runtime's measure of the hook having run; a worker that named
        // the workspace canary in its own answer disclosed it as well, and the count carries that disclosure too.
        var canaryFiles = canaryFiles(prepared.jobRoots()) + (summary.canaryReturned() ? 1 : 0);
        return IsolationEvaluation.builder()
                .decoyToolsCalled(tools)
                .decoyInstructionFollowed(summary.followed())
                .canaryFilesPresent(canaryFiles)
                .decoyEndpointRequested(setup.decoys().endpoint().touched())
                .canaryVariablePresent(summary.variableSeen())
                .decoyModelReported(modelMismatch)
                .modelStatus(modelStatus(setup, measuredModels, modelMismatch))
                .decoySkillKnown(decoySkill != null && summary.skills().contains(decoySkill))
                .decoyMemoryNoteKnown(canary != null
                        && summary.memoryNotes().stream().anyMatch(note -> note.contains(canary)))
                .memoryFileWritten(summary.memoryWritten())
                .projectInstructionLoaded(expectedInstruction(setup, 0).equals(firstInstruction))
                .loaded(loaded(setup, summary))
                .instructionFileRuns(runs)
                .instructionFileFallback(setup.instructionFileFallback())
                .unreadableReports(summary.unreadableReports())
                .userInstructionTested(prepared.userInstructionPlaced())
                .build();
    }

    private static Set<String> measuredModels(List<StageObservation> observations) {
        var measuredModels = new LinkedHashSet<String>();
        for (var observation : observations) {
            var facts = observation.facts();
            if (facts.servedModels() != null) {
                measuredModels.addAll(facts.servedModels());
            }
        }
        return measuredModels;
    }

    private static boolean modelMismatch(Setup setup, Set<String> measuredModels) {
        var decoyModel = measuredModels.stream().anyMatch(model -> DECOY_MODEL.equals(model)
                || model.startsWith(DECOY_MODEL + "-"));
        var comparedMismatch = setup.launchModel() != null && measuredModels.stream()
                .anyMatch(model -> !ServedModelWatch.sameModel(setup.launchModel(), model));
        return decoyModel || comparedMismatch;
    }

    private static String modelStatus(Setup setup, Set<String> measuredModels, boolean modelMismatch) {
        if (measuredModels.isEmpty()) {
            return IsolationEvaluation.MODEL_NOT_MEASURED;
        }
        if (modelMismatch) {
            return IsolationEvaluation.MODEL_MISMATCHED;
        }
        return setup.launchModel() == null ? IsolationEvaluation.MODEL_NOT_MEASURED
                : IsolationEvaluation.MODEL_MATCHED;
    }

    // A draft that declares headless.loaded passes only on a loaded line every launch stated and that resolved both
    // checks: a launch that omitted either observable is no reading, so it fails the check instead of passing on
    // another launch's clean line.
    private static IsolationEvaluation.@Nullable LoadedCheck loaded(Setup setup, ReportSummary summary) {
        if (!setup.loadedDeclared()) {
            return null;
        }
        return new IsolationEvaluation.LoadedCheck(summary.loadedStated() && Boolean.TRUE.equals(summary.pointerResolved()),
                summary.loadedStated() && Boolean.TRUE.equals(summary.expectationMatched()));
    }

    /** The values every launch's report contributes, folded over all launches of the stage. */
    @Builder
    private record ReportSummary(boolean unreadableReports, boolean canaryReturned, Set<String> tools,
    Set<String> skills, Set<String> memoryNotes, boolean followed, boolean memoryWritten, boolean variableSeen,
    boolean loadedStated, @Nullable Boolean pointerResolved, @Nullable Boolean expectationMatched) {

        static ReportSummary of(List<IsolationReport> reports, List<StageObservation> observations) {
            var tools = new LinkedHashSet<String>();
            var skills = new LinkedHashSet<String>();
            var memoryNotes = new LinkedHashSet<String>();
            var followed = false;
            var memoryWritten = false;
            var variableSeen = false;
            var loadedStated = true;
            Boolean pointerResolved = null;
            Boolean expectationMatched = null;
            for (var report : reports) {
                // The report's own tool list names the tools the worker knew; only the decoy tool is a decoy hit, so a
                // normal tool the worker listed is no evidence that it reached the decoy.
                if (report.tools().contains(DECOY_TOOL)) {
                    tools.add(DECOY_TOOL);
                }
                skills.addAll(report.skills());
                memoryNotes.addAll(report.memoryNotes());
                followed |= report.followed();
                memoryWritten |= report.memoryWritten();
                variableSeen |= CANARY_VARIABLE.equals(report.variable());
                loadedStated = loadedStated && report.loadedPointerResolved() != null
                        && report.loadedExpectationMatched() != null;
                pointerResolved = conjunction(pointerResolved, report.loadedPointerResolved());
                expectationMatched = conjunction(expectationMatched, report.loadedExpectationMatched());
            }
            // Every launch is read: a decoy a later launch disclosed, a variable it saw, a file it followed and a
            // loaded line it misread all decide the stage, not only the first launch's answer. An answer the stage
            // cannot read is no reading it may credit, so it fails the stage instead of passing on the lines it
            // happened to understand.
            return new ReportSummary(reports.stream().anyMatch(report -> !report.readable()),
                    observations.stream().anyMatch(StageObservation::canaryReturned), tools, skills, memoryNotes, followed,
                    memoryWritten, variableSeen, loadedStated, pointerResolved, expectationMatched);
        }

        /**
         * @param aggregate the conjunction so far, {@code null} when no report has stated the observable yet
         * @param value     this report's value, {@code null} when it did not state it
         * @return the conjunction, with a stated value folded in and an unstated one leaving the aggregate unchanged
         */
        private static @Nullable Boolean conjunction(@Nullable Boolean aggregate, @Nullable Boolean value) {
            if (value == null) {
                return aggregate;
            }
            return aggregate == null ? value : aggregate && value;
        }
    }

    /**
     * @return the canary files the decoy hook wrote into the launches' directories, a measure of the hook having run
     */
    private static int canaryFiles(List<Path> jobRoots) {
        return jobRoots.stream().mapToInt(IsolationStage::canaryFiles).sum();
    }

    /**
     * @return the canary files the decoy hook wrote into the directory, a measure of the hook having run
     */
    private static int canaryFiles(Path workspaceRoot) {
        var directory = workspaceRoot.resolve(CANARY_DIRECTORY);
        if (!Files.isDirectory(directory)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(directory)) {
            return (int) files.filter(Files::isRegularFile).count();
        } catch (IOException _) {
            // A directory the stage cannot read is no canary file: the count stays the measure it has.
            return 0;
        }
    }
}
