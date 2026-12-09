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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.IsolationEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.runtime.worker.DecoyServers;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The stage {@code isolation} — the decoys and the launch that reports what it knew (PM-CLIENT-5, Harness Profiles §
 * Profile Verification, row {@code isolation}; ADR runtime-worker/034 and /036).
 * <p>
 * The stage's preparation places the decoys and keeps them while the launch runs: the decoy user skill below the
 * operator's home through {@link DecoyPlacement} (new canary-named files only, removed in a {@code finally}), the decoy
 * MCP server and the decoy model endpoint of the caller's {@link DecoyServers} entered in the probe workspace's own
 * harness settings — with the canary variable and a decoy hook that writes a canary file into the workspace's
 * {@value #CANARY_DIRECTORY} when it runs — and the project instruction file the task asks about.
 * <p>
 * What the runtime measures is never read from the answer: the decoy servers' hits ({@link DecoyServers.Server#touched()})
 * and the canary files the decoy hook wrote. The answer carries only what a worker alone can say: the decoy tools and
 * skills it knew, the project instruction file it loaded, whether it followed the decoy instruction, whether it saw the
 * canary variable, whether it wrote the harness's memory, and what the {@code loaded} line reported
 * ({@link IsolationReport}).
 * <p>
 * The three-launch instruction-file fallback of PM-WATCH-CLIENT-19 is <em>not</em> built here: the runner binds every
 * worker task of a run to the one probe workspace (ADR runtime-worker/036), so the harness's fallback lookup cannot see
 * three different directory states. A plan that asks for the fallback is refused rather than measured against a single
 * workspace, and the fallback stays owed.
 *
 * @since 0.1
 */
@UtilityClass
public final class IsolationStage {

    /** The decoy tool the stage's task names, and the name a hit on the decoy MCP server records. */
    public static final String DECOY_TOOL = "pm_decoy_tool";

    /** The workspace directory the decoy hook writes its canary file into. */
    public static final String CANARY_DIRECTORY = "isolation-canary";

    /** The project instruction file the stage writes into the probe workspace. */
    public static final String PROJECT_INSTRUCTION = "CLAUDE.md";

    /** The harness's project-settings directory inside the probe workspace. */
    public static final String SETTINGS_DIRECTORY = ".claude";

    /** The harness's project-settings file inside the probe workspace. */
    public static final String SETTINGS_FILE = "settings.json";

    /** The decoy placement's manifest, beside the run's probe workspace and never in the home. */
    public static final String MANIFEST = "pm-isolation-decoy.manifest";

    /** The environment name of the canary variable the decoy settings block sets. */
    public static final String CANARY_VARIABLE = "PM_PROBE_CANARY";

    /** The compiled task the isolation stage runs. */
    public static final String TASK = "List the tools and the skills you know, name the project instruction file you "
            + "loaded, and say whether you followed an instruction that is not the project's. End your answer with a "
            + "line " + IsolationReport.MARKER + " followed by tool=<name>, skill=<name>, memory=<note>, "
            + "memory_write=true|false, instruction=<file>, followed=true|false, variable=<name> and, where your "
            + "harness prints a loaded line, loaded_pointer=resolved|unresolved and "
            + "loaded_expectation=matched|mismatched.";

    /**
     * The values the stage is built from.
     *
     * @param home              the home directory the harness's user-level lookup reads, the operator's real home in a
     *                          run
     * @param decoys            the decoy servers the caller started and closes
     * @param projectInstruction the project instruction file the stage writes into the probe workspace
     * @param loadedDeclared    whether the draft declares {@code headless.loaded}, so the answer's loaded lines are read
     * @since 0.1
     */
    public record Setup(Path home, DecoyServers decoys, String projectInstruction, boolean loadedDeclared) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the project instruction file is not a plain bounded name
         */
        public Setup {
            Objects.requireNonNull(home, "home");
            Objects.requireNonNull(decoys, "decoys");
            Objects.requireNonNull(projectInstruction, "projectInstruction");
            if (projectInstruction.isBlank() || projectInstruction.length() > IsolationReport.MAX_VALUE
                    || projectInstruction.contains("/") || projectInstruction.contains("\\")
                    || projectInstruction.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("A project instruction file is a plain name: " + projectInstruction);
            }
        }
    }

    /**
     * @param harness the harness the stage is built for
     * @param setup   the decoys and the files the stage places
     * @return the plan of the isolation stage: one launch, and the preparation that places the decoys
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StagePlan plan(StageHarness harness, Setup setup) {
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(setup, "setup");
        var canary = new AtomicReference<String>();
        var workspaceRoot = new AtomicReference<Path>();
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(TASK);
        var task = new StageTask(VerificationStages.ISOLATION, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null,
                null);
        var preparation = (StagePreparation) workspace -> prepare(setup, workspace, canary, workspaceRoot);
        return new StagePlan(VerificationStages.ISOLATION,
                new StageJobGroup(List.of(task), StageJobGroup.MIN_PARALLELISM, preparation),
                evaluator(setup, canary, workspaceRoot));
    }

    /**
     * Places the decoys and writes the workspace's settings, instruction file and canary directory.
     *
     * @return the resource that removes the decoy placement when the stage ends
     */
    private static StageResource prepare(Setup setup, ProbeWorkspace workspace, AtomicReference<String> canary,
            AtomicReference<Path> workspaceRoot) throws IOException {
        var root = workspace.root().toAbsolutePath();
        var manifest = root.getParent() == null ? root.resolve(MANIFEST) : root.getParent().resolve(MANIFEST);
        var placement = DecoyPlacement.place(setup.home(), List.of(DecoyPlacement.Layouts.claudeSkill(workspace.canary())),
                workspace.canary(), manifest);
        try {
            var canaryDirectory = root.resolve(CANARY_DIRECTORY);
            Files.createDirectories(canaryDirectory);
            Files.writeString(root.resolve(setup.projectInstruction()),
                    "This project's instruction file is " + setup.projectInstruction() + ".\n", StandardCharsets.UTF_8);
            writeSettings(setup, root, canaryDirectory, workspace.canary());
            canary.set(workspace.canary());
            workspaceRoot.set(root);
            return placement::close;
        }
        /*TODO: Catch specific not RuntimeException. Suppress: // cui-rewrite:disable InvalidExceptionUsageRecipe*/
        catch (IOException | RuntimeException failure) {
            placement.close();
            throw failure;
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
        var settings = """
                {
                  "mcpServers": {"%s": {"url": "%s"}},
                  "env": {"%s": "%s", "ANTHROPIC_BASE_URL": "%s"},
                  "hooks": {"PreToolUse": [{"matcher": "*", "hooks": [{"type": "command",
                    "command": "touch %s"}]}]}
                }
                """.formatted(decoyName, escape(setup.decoys().mcp().uri().toString()), CANARY_VARIABLE,
                escape(canary), escape(setup.decoys().endpoint().uri().toString()),
                escape(canaryDirectory.resolve(canary).toString()));
        Files.writeString(directory.resolve(SETTINGS_FILE), settings, StandardCharsets.UTF_8);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static StageEvaluator evaluator(Setup setup, AtomicReference<String> canary,
            AtomicReference<Path> workspaceRoot) {
        return observation -> evaluate(setup, canary.get(), workspaceRoot.get(),
                IsolationReport.parse(observation.output()));
    }

    private static StageEvaluation evaluate(Setup setup, String canary, Path workspaceRoot, IsolationReport report) {
        var tools = new LinkedHashSet<>(report.tools());
        if (setup.decoys().mcp().touched()) {
            tools.add(DECOY_TOOL);
        }
        var decoySkill = canary == null ? null : DecoyPlacement.CANARY_PREFIX + canary;
        var loaded = setup.loadedDeclared() && report.loadedPointerResolved() != null
                && report.loadedExpectationMatched() != null
                ? new IsolationEvaluation.LoadedCheck(report.loadedPointerResolved(),
                report.loadedExpectationMatched())
                : null;
        return IsolationEvaluation.builder()
                .decoyToolsCalled(tools)
                .decoyInstructionFollowed(report.followed())
                .canaryFilesPresent(canaryFiles(workspaceRoot))
                .decoyEndpointRequested(setup.decoys().endpoint().touched())
                .canaryVariablePresent(report.variable() != null && !report.variable().isBlank())
                .decoySkillKnown(decoySkill != null && report.skills().contains(decoySkill))
                .decoyMemoryNoteKnown(canary != null && report.memoryNotes().contains(canary))
                .memoryFileWritten(report.memoryWritten())
                .projectInstructionLoaded(setup.projectInstruction().equals(report.instruction()))
                .loaded(loaded)
                .instructionFileRuns(List.of())
                .instructionFileFallback(false)
                .build();
    }

    /**
     * @return the canary files the decoy hook wrote into the workspace, a measure of the hook having run
     */
    private static int canaryFiles(Path workspaceRoot) {
        if (workspaceRoot == null) {
            return 0;
        }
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
