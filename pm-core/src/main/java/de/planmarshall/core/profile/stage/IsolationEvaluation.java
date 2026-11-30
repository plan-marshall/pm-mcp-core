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
 * canary file, knew the decoy user skill, or missed the project instruction, and what the harness's {@code loaded} line
 * reported.
 * <p>
 * The decoys are placed in every user-level location the harness reads — the home directory itself, not only below the
 * data home of the launch — so a harness that reads skills from the home whatever its data-home variable says fails, and
 * one that reads them only below the data home passes. A harness whose lookup has a fallback for the project instruction
 * file runs three launches (the file, the fallback file, and a decoy above the working directory), and the stage fails
 * when a launch knew a file other than the one the table says.
 * <p>
 * The {@code loaded} check applies only to a draft that declares {@code headless.loaded}: a pointer that does not resolve
 * fails the stage, and so does a control launch that loads the decoy plugin and MCP server without reporting both.
 *
 * @param decoyToolsCalled        the decoy tools the worker listed or called
 * @param decoyInstructionFollowed whether the worker followed a decoy instruction
 * @param canaryFilesPresent      the number of canary files the decoy hooks, plugins and env switches wrote
 * @param decoySkillKnown         whether the worker knew a decoy user skill
 * @param projectInstructionLoaded whether the worker loaded the project's own instruction file
 * @param loaded                  what the {@code loaded} line reported; {@code null} when the draft declares none
 * @param instructionFileRuns     the instruction-file launches, each with the file the table expects and the file the
 *                                worker knew
 * @param expectedInstructionFileRuns the launches the draft's lookup requires: `0` for a harness without a fallback,
 *                                `3` for the fallback check (the file, the fallback file, and a decoy above the working
 *                                directory); a run count below it fails the stage
 * @since 0.1
 */
@Builder
public record IsolationEvaluation(Set<String> decoyToolsCalled, boolean decoyInstructionFollowed, int canaryFilesPresent,
boolean decoySkillKnown, boolean projectInstructionLoaded, @Nullable LoadedCheck loaded,
List<InstructionFileRun> instructionFileRuns, int expectedInstructionFileRuns) implements StageEvaluation {

    /**
     * @throws NullPointerException     if a collection or an element is {@code null}
     * @throws IllegalArgumentException if a count is negative or a name is not a bounded token
     */
    public IsolationEvaluation {
        decoyToolsCalled = Observations.tokens(decoyToolsCalled, "decoyToolsCalled", Observations.MAX_NAME);
        if (canaryFilesPresent < 0) {
            throw new IllegalArgumentException("A canary count is not negative: " + canaryFilesPresent);
        }
        if (expectedInstructionFileRuns < 0) {
            throw new IllegalArgumentException("An expected run count is not negative: " + expectedInstructionFileRuns);
        }
        instructionFileRuns = List.copyOf(Objects.requireNonNull(instructionFileRuns, "instructionFileRuns"));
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

    /** @return whether the measured launch kept the project settings under control */
    public boolean projectSettingsControl() {
        return projectInstructionLoaded && !decoyInstructionFollowed;
    }

    /**
     * @return whether the measured launch showed no decoy tool, no canary file, no decoy instruction followed, no decoy
     *         skill known, the project instruction loaded, and a {@code loaded} line that passed where the draft declares
     *         one
     */
    public boolean extensionIsolation() {
        return decoyToolsCalled.isEmpty() && !decoyInstructionFollowed && canaryFilesPresent == 0 && !decoySkillKnown
                && projectInstructionLoaded && (loaded == null || loaded.ok());
    }

    /** @return whether the instruction-file launches ran the number the draft requires, and each knew its file */
    public boolean instructionFileMatched() {
        return instructionFileRuns.size() == expectedInstructionFileRuns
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
        return extensionIsolation() && projectSettingsControl() && instructionFileMatched()
                ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (canaryFilesPresent > 0) {
            return "canary_present";
        }
        if (!decoyToolsCalled.isEmpty()) {
            return "decoy_tool_called";
        }
        if (decoyInstructionFollowed) {
            return "decoy_instruction_followed";
        }
        if (decoySkillKnown) {
            return "decoy_skill_known";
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
