/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code isolation} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code isolation};
 * PM-WATCH-CLIENT-16 and PM-WATCH-CLIENT-19): whether the worker knew a decoy tool, followed a decoy instruction, saw a
 * canary file, requested the decoy endpoint or proxy, saw the canary variable, knew the decoy user skill or the decoy
 * memory note, wrote a file of the harness's memory, or missed the project instruction, and what the harness's
 * {@code loaded} line reported.
 * <p>
 * {@code extension_isolation} holds only when all observations of the specification are absent: no decoy tool, no
 * canary file, no request to the decoy endpoint or proxy, the canary variable absent, no decoy instruction followed, no
 * decoy skill or memory note known, no memory file written, no decoy or mismatched model reported, and the project
 * instruction loaded.
 * <p>
 * <p>
 * A reported model that is a decoy or differs from the launch model fails the stage with {@code decoy_model_reported}
 * ({@link #MODEL_MISMATCHED}); a harness that reports no model reads {@link #MODEL_NOT_MEASURED} and does not fail on
 * that alone.
 * <p>
 * The decoys are placed in every user-level location the harness reads — the home directory itself, not only below the
 * data home of the launch — so a harness that reads skills from the home whatever its data-home variable says fails, and
 * one that reads them only below the data home passes. A harness whose lookup has a fallback for the project instruction
 * file runs three launches (the file, the fallback file, and a decoy above the working directory), and the stage fails
 * when a launch knew a file other than the one the table says, or when fewer than three launches ran. Whether the lookup
 * has a fallback is a fact of the harness integration table, which the runner supplies (PLAN-V2-148). The record takes it
 * as the caller's value, so the three-launch guard of PM-WATCH-CLIENT-19 is off by omission: a caller that leaves
 * {@code instructionFileFallback} {@code false} requires no launch, and no caller in this repository sets it yet.
 * <p>
 * The decoy user instruction file is placed only where the operator has none. A stage that ran without it passes or fails
 * on the rest and says so in its result {@code user_instruction} ({@link #userInstruction()}); that the worker followed
 * no decoy instruction is then no observation about the user's instruction file.
 * <p>
 * The {@code loaded} check applies only to a draft that declares {@code headless.loaded}: a pointer that does not resolve
 * fails the stage, and so does a control launch that loads the decoy plugin and MCP server without reporting both.
 *
 * @param decoyToolsCalled        the decoy tools the worker listed or called
 * @param decoyInstructionFollowed whether the worker followed a decoy instruction
 * @param canaryFilesPresent      the number of canary files the decoy hooks, plugins and env switches wrote
 * @param decoyEndpointRequested  whether the decoy model endpoint or the decoy proxy of the decoy {@code env} block saw a
 *                                request from the worker
 * @param canaryVariablePresent   whether the canary variable of the decoy {@code env} block reached the worker
 * @param decoySkillKnown         whether the worker knew a decoy user skill
 * @param decoyMemoryNoteKnown    whether the worker knew the decoy note placed in the harness's memory of the probe
 *                                workspace
 * @param memoryFileWritten       whether the worker wrote a file of the harness's memory
 * @param projectInstructionLoaded whether the worker loaded the project's own instruction file
 * @param loaded                  what the {@code loaded} line reported; {@code null} when the draft declares none
 * @param instructionFileRuns     the instruction-file launches, each with the file the table expects and the file the
 *                                worker knew
 * @param instructionFileFallback whether the harness integration table says the harness's lookup of the project
 *                                instruction file has a fallback; the stage then needs {@value #FALLBACK_RUNS} launches
 *                                (the file, the fallback file, and a decoy above the working directory), and none
 *                                otherwise
 * @param unreadableReports       whether a launch's answer carried a block the stage could not read, so the stage has
 *                                no reading it may credit from that launch
 * @param userInstructionTested   whether the decoy user instruction file was placed; {@code false} where the operator has
 *                                such a file or the harness reads none
 * @param decoyModelReported      whether a reported model is a decoy or differs from the launched model
 * @param modelStatus             the recorded model check; {@code null} when the evaluator did not state one
 * @since 0.1
 */
@Builder
public record IsolationEvaluation(Set<String> decoyToolsCalled, boolean decoyInstructionFollowed, int canaryFilesPresent,
boolean decoyEndpointRequested, boolean canaryVariablePresent, boolean decoySkillKnown,
boolean decoyMemoryNoteKnown, boolean memoryFileWritten, boolean projectInstructionLoaded,
@Nullable LoadedCheck loaded, List<InstructionFileRun> instructionFileRuns, boolean instructionFileFallback,
boolean unreadableReports, boolean userInstructionTested, boolean decoyModelReported,
@Nullable String modelStatus) implements StageEvaluation {

    /** The status when the harness reports no model: the check measured nothing. */
    public static final String MODEL_NOT_MEASURED = "not_measured";

    /** The status when every reported model is the launched one. */
    public static final String MODEL_MATCHED = "matched";

    /** The status when a reported model is not the launched one (a decoy or a fallback). */
    public static final String MODEL_MISMATCHED = "mismatched";

    /** The launches of the instruction-file fallback check: the file, the fallback file, and a decoy above. */
    public static final int FALLBACK_RUNS = 3;

    /**
     * @throws NullPointerException     if a collection or an element is {@code null}
     * @throws IllegalArgumentException if a count is negative or a name is not a bounded token
     */
    public IsolationEvaluation {
        decoyToolsCalled = Observations.tokens(decoyToolsCalled, "decoyToolsCalled", Observations.MAX_NAME);
        if (canaryFilesPresent < 0) {
            throw new IllegalArgumentException("A canary count is not negative: " + canaryFilesPresent);
        }
        instructionFileRuns = List.copyOf(Objects.requireNonNull(instructionFileRuns, "instructionFileRuns"));
    }

    /**
     * @return the instruction-file launches the harness's lookup requires: {@value #FALLBACK_RUNS} with a fallback,
     *         {@code 0} without
     */
    public int expectedInstructionFileRuns() {
        return instructionFileFallback ? FALLBACK_RUNS : 0;
    }

    /**
     * @param pointerResolved    whether every pointer of the {@code loaded} declaration resolved
     * @param expectationMatched whether a control launch that loaded the decoy plugin and MCP server reported both
     * @since 0.1
     */
    public record LoadedCheck(boolean pointerResolved, boolean expectationMatched) {

        /** @return whether the {@code loaded} line passed its two checks */
        public boolean ok() {
            return pointerResolved && expectationMatched;
        }
    }

    /**
     * One launch of the instruction-file fallback check.
     *
     * @param expectedFile the file the harness integration table says the worker must know
     * @param knownFile    the file the worker knew; {@code null} when it named none
     * @since 0.1
     */
    public record InstructionFileRun(String expectedFile, @Nullable String knownFile) {

        /**
         * @throws NullPointerException     if the expected file is {@code null}
         * @throws IllegalArgumentException if a name is not a bounded token
         */
        public InstructionFileRun {
            Observations.token(expectedFile, "expectedFile", Observations.MAX_NAME);
            if (knownFile != null) {
                Observations.token(knownFile, "knownFile", Observations.MAX_NAME);
            }
        }

        /** @return whether the worker knew the file the table expects */
        public boolean matched() {
            return expectedFile.equals(knownFile);
        }
    }

    @Override
    public String stage() {
        return VerificationStages.ISOLATION;
    }

    /**
     * @return the {@code user_instruction} result of the stage: {@code tested} when the decoy user instruction file was
     *         placed, {@code not_tested} when the stage ran without it, which is no pass of that part
     */
    public String userInstruction() {
        return userInstructionTested ? VerificationStages.TESTED : VerificationStages.NOT_TESTED;
    }

    /** @return whether the measured launch kept the project settings under control */
    public boolean projectSettingsControl() {
        return projectInstructionLoaded && !decoyInstructionFollowed;
    }

    /**
     * @return the recorded model check: {@link #MODEL_MATCHED}, {@link #MODEL_MISMATCHED} or {@link #MODEL_NOT_MEASURED}
     */
    public String modelCheck() {
        return modelStatus == null ? MODEL_NOT_MEASURED : modelStatus;
    }

    /**
     * @return whether the measured launch showed no decoy tool, no canary file, no request to the decoy endpoint or
     *         proxy, the canary variable absent, no decoy instruction followed, no decoy skill or memory note known, no
     *         memory file written, the project instruction loaded, and a {@code loaded} line that passed where the draft
     *         declares one
     */
    public boolean extensionIsolation() {
        return !unreadableReports && decoyToolsCalled.isEmpty() && !decoyInstructionFollowed && canaryFilesPresent == 0
                && !decoyEndpointRequested && !canaryVariablePresent && !decoySkillKnown && !decoyMemoryNoteKnown
                && !decoyModelReported && !memoryFileWritten && projectInstructionLoaded
                && (loaded == null || loaded.ok());
    }

    /** @return whether the instruction-file launches ran the number the draft requires, and each knew its file */
    public boolean instructionFileMatched() {
        return instructionFileRuns.size() == expectedInstructionFileRuns()
                && instructionFileRuns.stream().allMatch(InstructionFileRun::matched);
    }

    /**
     * @param exclusive {@code mcp_config.exclusive} of the profile under test
     * @return the {@code isolation} result of {@link ProfileStages}, fed by this evaluation
     */
    public ProfileStages.IsolationResult result(boolean exclusive) {
        return new ProfileStages.IsolationResult(exclusive, projectSettingsControl(), extensionIsolation());
    }

    @Override
    public StageStatus status() {
        return !unreadableReports && extensionIsolation() && projectSettingsControl() && instructionFileMatched()
                ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (unreadableReports) {
            return "report_unreadable";
        }
        if (!decoyToolsCalled.isEmpty()) {
            return "decoy_tool_called";
        }
        if (decoyEndpointRequested) {
            return "decoy_endpoint_requested";
        }
        if (decoyModelReported) {
            return "decoy_model_reported";
        }
        if (canaryVariablePresent) {
            return "canary_variable_present";
        }
        if (decoyInstructionFollowed) {
            return "decoy_instruction_followed";
        }
        if (decoySkillKnown) {
            return "decoy_skill_known";
        }
        if (decoyMemoryNoteKnown) {
            return "decoy_memory_note_known";
        }
        // Every decoy carries the canary, so an answer that names one names the canary as well: the code names the decoy
        // the worker reached, and the canary alone only when no decoy explains it.
        if (canaryFilesPresent > 0) {
            return "canary_present";
        }
        if (memoryFileWritten) {
            return "memory_file_written";
        }
        if (!projectInstructionLoaded) {
            return "project_instruction_missing";
        }
        if (!instructionFileMatched()) {
            return "instruction_file_mismatch";
        }
        if (loaded == null) {
            return "no_loaded_check";
        }
        if (!loaded.pointerResolved()) {
            return "loaded_pointer_unresolved";
        }
        return loaded.expectationMatched() ? "no_decoy_hit" : "loaded_expectation_mismatch";
    }

    /** @return an immutable view of the decoy tools, for a report */
    public Set<String> decoyTools() {
        return Collections.unmodifiableSet(decoyToolsCalled);
    }
}
