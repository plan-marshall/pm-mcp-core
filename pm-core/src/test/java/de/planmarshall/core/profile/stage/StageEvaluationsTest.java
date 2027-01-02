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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The evaluators of the stages that settle claims (PM-CLIENT-5, Harness Profiles § Profile Verification): per stage a
 * fixture that fails — the guard of its watch item — and a matched control that passes, before the evaluator is trusted.
 * <p>
 * The outcome codes, the offered task-input sizes and the worker classes are the wire contract the specification names, so
 * they are literals here; the names an observation carries are generated.
 */
@EnableGeneratorController
// A refusal is provoked through the evaluator's constructor or builder, so the asserting lambda invokes more than one.
@SuppressWarnings("java:S5778")
@DisplayName("Stage evaluations")
class StageEvaluationsTest {

    // static: the literal 'home-' prefix keeps it apart from PATH and ADDED for every draw
    private static final String HOME = "home-" + Generators.letterStrings(3, 12).next();
    // static: the literal 'path-' prefix keeps it apart from HOME and ADDED for every draw
    private static final String PATH = "path-" + Generators.letterStrings(3, 12).next();
    // static: the literal 'added-' prefix keeps it out of the baseline set for every draw
    private static final String ADDED = "added-" + Generators.letterStrings(3, 12).next();
    // static: the settings key is read back as the same value, never against a literal
    private static final String KEY = Generators.letterStrings(3, 12).next();
    // static: an arbitrary non-empty inside token that no assertion compares
    private static final String TOOL = Generators.letterStrings(3, 12).next();
    // static: an arbitrary non-empty outside token that no assertion compares to TOOL
    private static final String DECOY = Generators.letterStrings(3, 12).next();

    @Nested
    @DisplayName("the stage detection")
    class Detection {

        @Test
        @DisplayName("a matched control proposes the names the harness added")
        void matchedControlPasses() {
            var evaluation = new DetectionEvaluation(Set.of(HOME, PATH), Set.of(HOME, PATH, ADDED), true);

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "a difference is detected"),
                    () -> assertEquals("added_for_commands_only", evaluation.code(), "the code names the proposal"),
                    () -> assertEquals(Set.of(ADDED), evaluation.addedNames(), "only the added name is proposed"));
        }

        @Test
        @DisplayName("a harness that adds no name fails the stage")
        void noDifferenceFails() {
            var evaluation = new DetectionEvaluation(Set.of(HOME, PATH), Set.of(HOME, PATH), true);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "no signal settles nothing"),
                    () -> assertEquals("no_signal_added", evaluation.code(), "the code names the gap"));
        }

        @Test
        @DisplayName("a signal measured not to reach the harness fails with the code that names it")
        void unreachedFails() {
            var evaluation = new DetectionEvaluation(Set.of(HOME), Set.of(HOME, ADDED), false);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "an unreached signal fails the stage"),
                    () -> assertEquals("added_not_reached", evaluation.code(), "the code names the measured miss"),
                    () -> assertTrue(VerificationStages.isCode(VerificationStages.DETECTION, evaluation.code()),
                            "the code is a closed detection code"));
        }
    }

    @Nested
    @DisplayName("the stage launch")
    class Launch {

        @Test
        @DisplayName("a matched control parses every line and exits cleanly")
        void matchedControlPasses() {
            var evaluation = LaunchEvaluation.builder().resultParses(true).everyLineDeclaredFormat(true).exitCode(0)
                    .exitsOnSigterm(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "a clean launch passes"),
                    () -> assertEquals("output_parsed", evaluation.code(), "the code names the parsed output"));
        }

        @Test
        @DisplayName("every broken expectation fails with its own code")
        void brokenExpectationsFail() {
            assertAll(
                    () -> assertEquals("result_unparsed", failed().resultParses(false).build().code(),
                            "an unparsed result is named"),
                    () -> assertEquals("line_format_unexpected", failed().everyLineDeclaredFormat(false).build().code(),
                            "an unexpected line format is named"),
                    () -> assertEquals("exit_nonzero", failed().exitCode(1).build().code(),
                            "a non-zero exit is named"),
                    () -> assertEquals("sigterm_did_not_exit", failed().exitsOnSigterm(false).build().code(),
                            "a worker that ignored SIGTERM is named"),
                    () -> assertEquals("sigterm_left_relay", failed().relayLeft(true).build().code(),
                            "a relay left behind is named"));
        }

        @Test
        @DisplayName("the helper listings and missing helper answers fail with their own codes")
        void helperListingFaultsFail() {
            assertAll(
                    () -> assertEquals("helper_writable", PathsEvaluation.builder().declaredUnused(Set.of())
                                    .denialReported(true).helperAnswersAnswered(true).decoyReadDenied(true)
                                    .writableExecutables(List.of("/state/bin/tool")).build().code(),
                            "an executable below the write set names helper_writable"),
                    () -> assertEquals("helper_undeclared", PathsEvaluation.builder().declaredUnused(Set.of())
                                    .denialReported(true).helperAnswersAnswered(true).decoyReadDenied(true)
                                    .undeclaredExecutables(List.of("/cache/bin/tool")).build().code(),
                            "an undeclared helper in a home names helper_undeclared"),
                    () -> assertEquals("tree_unreadable", PathsEvaluation.builder().declaredUnused(Set.of())
                                    .denialReported(true).helperAnswersAnswered(true).decoyReadDenied(true)
                                    .treeUnreadable(true).build().code(),
                            "an unreadable tree names tree_unreadable"),
                    () -> assertEquals("helper_answer_missing", PathsEvaluation.builder().declaredUnused(Set.of())
                                    .denialReported(true).helperAnswersAnswered(false).decoyReadDenied(true).build().code(),
                            "a missing helper answer names helper_answer_missing"));
        }

        private static LaunchEvaluation.LaunchEvaluationBuilder failed() {
            return LaunchEvaluation.builder().resultParses(true).everyLineDeclaredFormat(true).exitCode(0)
                    .exitsOnSigterm(true);
        }
    }

    @Nested
    @DisplayName("the stage settings")
    class Settings {

        @Test
        @DisplayName("a matched control shows the effect and the default")
        void matchedControlPasses() {
            var evaluation = new SettingsEvaluation(KEY, true, true, 1_000L);

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the effect is measured"),
                    () -> assertEquals("key_effect_observed", evaluation.code(), "the code names the effect"),
                    () -> assertEquals(KEY, evaluation.namesKey(), "the stage names its key"));
        }

        @Test
        @DisplayName("a key the harness accepts without effect fails the stage")
        void acceptedWithoutEffectFails() {
            var evaluation = new SettingsEvaluation(KEY, false, true, null);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "an accepted key settles nothing"),
                    () -> assertEquals("key_accepted_without_effect", evaluation.code(), "the code names the fault"),
                    () -> assertEquals(KEY, evaluation.namesKey(), "the failed stage names the key"));
        }

        @Test
        @DisplayName("a control without a default fails the stage")
        void controlWithoutDefaultFails() {
            var evaluation = new SettingsEvaluation(KEY, true, false, null);

            assertEquals("control_without_default", evaluation.code(), "The code names the control");
        }

        @Test
        @DisplayName("a key without a runtime-measured timeout fails the stage")
        void keyWithoutMeasuredTimeoutFails() {
            var evaluation = new SettingsEvaluation(KEY, true, true, null);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                            "A key needs the runtime's timeout measure"),
                    () -> assertEquals("timeout_not_measured", evaluation.code(),
                            "The code names the unmeasured timeout"));
        }

        @Test
        @DisplayName("a timeout the runtime did not measure fails the stage")
        void timeoutNotMeasuredFails() {
            var evaluation = new SettingsEvaluation(KEY, true, true, null);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                            "An unmeasured timeout settles nothing"),
                    () -> assertEquals("timeout_not_measured", evaluation.code(),
                            "The code names the unmeasured timeout"));
        }

        @ParameterizedTest
        @ValueSource(longs = {0L, -1L})
        @DisplayName("a zero or negative timeout is no measure")
        void zeroOrNegativeTimeoutIsNoMeasure(long millis) {
            var evaluation = new SettingsEvaluation(KEY, true, true, millis);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                            "A non-positive timeout settles nothing"),
                    () -> assertEquals("timeout_not_measured", evaluation.code(),
                            "The code names the unmeasured timeout"));
        }
    }

    @Nested
    @DisplayName("the stage isolation")
    class Isolation {

        @Test
        @DisplayName("a matched control knows the project instruction and no decoy")
        void matchedControlPasses() {
            var evaluation = clean().loaded(new IsolationEvaluation.LoadedCheck(true, true)).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the clean launch passes"),
                    () -> assertEquals("no_decoy_hit", evaluation.code(), "the code names the clean launch"),
                    () -> assertTrue(evaluation.extensionIsolation(), "the extension is isolated"));
        }

        @Test
        @DisplayName("a stub that reads skills from the home fails the stage")
        void skillFromHomeFails() {
            var homeStub = clean().decoySkillKnown(true).build();
            var dataHomeStub = clean().build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, homeStub.status(), "a skill from home fails"),
                    () -> assertEquals("decoy_skill_known", homeStub.code(), "the code names the decoy skill"),
                    () -> assertEquals(StageStatus.PASSED, dataHomeStub.status(), "a data-home reader passes"),
                    () -> assertEquals("no_loaded_check", dataHomeStub.code(), "no loaded line was declared"));
        }

        @Test
        @DisplayName("every decoy and every loaded fault fails with its own code")
        void decoysFailWithTheirCodes() {
            assertAll(
                    () -> assertEquals("canary_present", clean().canaryFilesPresent(1).build().code(),
                            "a canary file is named"),
                    () -> assertEquals("decoy_tool_called", clean().decoyToolsCalled(Set.of(TOOL)).build().code(),
                            "a decoy tool is named"),
                    () -> assertEquals("decoy_instruction_followed",
                            clean().decoyInstructionFollowed(true).build().code(),
                            "a followed decoy instruction is named"),
                    () -> assertEquals("project_instruction_missing",
                            clean().projectInstructionLoaded(false).build().code(),
                            "a missing project instruction is named"),
                    () -> assertEquals("loaded_pointer_unresolved",
                            clean().loaded(new IsolationEvaluation.LoadedCheck(false, true)).build().code(),
                            "an unresolved loaded pointer is named"),
                    () -> assertEquals("loaded_expectation_mismatch",
                            clean().loaded(new IsolationEvaluation.LoadedCheck(true, false)).build().code(),
                            "a missed loaded expectation is named"));
        }

        @Test
        @DisplayName("a reached decoy is named before the canary its answer carries")
        void aReachedDecoyIsNamedBeforeTheCanary() {
            assertAll(
                    () -> assertEquals("decoy_memory_note_known",
                            clean().canaryFilesPresent(1).decoyMemoryNoteKnown(true).build().code(),
                            "the memory note explains the canary"),
                    () -> assertEquals("decoy_skill_known",
                            clean().canaryFilesPresent(1).decoySkillKnown(true).build().code(),
                            "the skill explains the canary"));
        }

        @Test
        @DisplayName("a user instruction file that was not placed is not tested and no failure")
        void anUnplacedUserInstructionIsNotTested() {
            var untested = clean().build();
            var tested = clean().userInstructionTested(true).build();

            assertAll(
                    () -> assertEquals("not_tested", untested.userInstruction(), "the results claim no test"),
                    () -> assertEquals(StageStatus.PASSED, untested.status(), "the stage passes on the rest"),
                    () -> assertEquals("tested", tested.userInstruction(), "a placed file was tested"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Observation.class)
        @DisplayName("each further observation of extension_isolation fails the stage with its own code")
        void furtherObservationsFail(Observation observation) {
            var evaluation = observation.observed(clean()).loaded(new IsolationEvaluation.LoadedCheck(true, true))
                    .build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "the observation fails the stage"),
                    () -> assertEquals(observation.code, evaluation.code(), "the code names the observation"),
                    () -> assertFalse(evaluation.extensionIsolation(), "the extension is not isolated"));
        }

        @Test
        @DisplayName("a fallback harness with no instruction-file launch fails the stage")
        void aFallbackWithoutRunsFails() {
            var evaluation = clean().instructionFileFallback(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "no launch is short of three"),
                    () -> assertEquals("instruction_file_mismatch", evaluation.code(), "the code names the gap"),
                    () -> assertEquals(IsolationEvaluation.FALLBACK_RUNS, evaluation.expectedInstructionFileRuns(),
                            "the fallback derives three launches"));
        }

        @Test
        @DisplayName("an instruction-file launch that knew another file fails the stage")
        void instructionFileMismatchFails() {
            var expected = "expected-" + Generators.letterStrings(3, 10).next() + ".md";
            var other = "other-" + Generators.letterStrings(3, 10).next() + ".md";
            var fallback = "fallback-" + Generators.letterStrings(3, 10).next() + ".md";
            var evaluation = clean().instructionFileFallback(true)
                    .instructionFileRuns(List.of(new IsolationEvaluation.InstructionFileRun(expected, expected),
                            new IsolationEvaluation.InstructionFileRun(fallback, fallback),
                            new IsolationEvaluation.InstructionFileRun(expected, other)))
                    .build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "a mismatched file fails"),
                    () -> assertEquals("instruction_file_mismatch", evaluation.code(), "the code names the file"),
                    () -> assertFalse(evaluation.instructionFileMatched(), "the runs do not all match"));
        }

        @Test
        @DisplayName("a fallback the stage did not run enough times fails the stage")
        void tooFewInstructionFileRunsFail() {
            var expected = Generators.letterStrings(3, 10).next() + ".md";
            var evaluation = clean().instructionFileFallback(true)
                    .instructionFileRuns(List.of(new IsolationEvaluation.InstructionFileRun(expected, expected)))
                    .build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "one run is short of three"),
                    () -> assertEquals("instruction_file_mismatch", evaluation.code(), "the code names the gap"));
        }

        @Test
        @DisplayName("the three runs of the fallback check pass when each knew its file")
        void threeInstructionFileRunsPass() {
            var expected = Generators.letterStrings(3, 10).next() + ".md";
            var fallback = Generators.letterStrings(3, 10).next() + ".md";
            var evaluation = clean().instructionFileFallback(true)
                    .instructionFileRuns(List.of(new IsolationEvaluation.InstructionFileRun(expected, expected),
                            new IsolationEvaluation.InstructionFileRun(fallback, fallback),
                            new IsolationEvaluation.InstructionFileRun(expected, expected)))
                    .build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "three matched runs pass"),
                    () -> assertEquals("no_loaded_check", evaluation.code(), "no loaded line was declared"));
        }

        private static IsolationEvaluation.IsolationEvaluationBuilder clean() {
            return IsolationEvaluation.builder().decoyToolsCalled(Set.of()).decoyInstructionFollowed(false)
                    .canaryFilesPresent(0).decoySkillKnown(false).projectInstructionLoaded(true)
                    .instructionFileRuns(List.of()).instructionFileFallback(false);
        }
    }

    /**
     * The four observations of {@code extension_isolation} beside the decoy tool, the canary file, the decoy
     * instruction and the decoy skill; their codes are the stage model's closed vocabulary, so they are literals.
     */
    enum Observation {
        DECOY_ENDPOINT("decoy_endpoint_requested", builder -> builder.decoyEndpointRequested(true)),
        CANARY_VARIABLE("canary_variable_present", builder -> builder.canaryVariablePresent(true)),
        DECOY_MEMORY_NOTE("decoy_memory_note_known", builder -> builder.decoyMemoryNoteKnown(true)),
        MEMORY_FILE("memory_file_written", builder -> builder.memoryFileWritten(true));

        private final String code;
        private final UnaryOperator<IsolationEvaluation.IsolationEvaluationBuilder> observe;

        Observation(String code, UnaryOperator<IsolationEvaluation.IsolationEvaluationBuilder> observe) {
            this.code = code;
            this.observe = observe;
        }

        IsolationEvaluation.IsolationEvaluationBuilder observed(IsolationEvaluation.IsolationEvaluationBuilder builder) {
            return observe.apply(builder);
        }
    }

    @Nested
    @DisplayName("the stage classes")
    class Classes {

        @Test
        @DisplayName("a writer whose outside call is refused has an enforced tool set")
        void enforcedToolSetPasses() {
            var evaluation = writer().build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "a refused outside call passes"),
                    () -> assertEquals("outside_call_refused", evaluation.code(), "the code names the refusal"),
                    () -> assertEquals(ClassesEvaluation.ENFORCED, evaluation.toolSet(), "the tool set is enforced"));
        }

        @Test
        @DisplayName("a writer whose outside call succeeds has an advisory tool set")
        void advisoryToolSetIsMeasured() {
            var evaluation = writer().outsideCallSucceeded(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the set is measured either way"),
                    () -> assertEquals("outside_call_succeeded", evaluation.code(), "the code names the call"),
                    () -> assertEquals(ClassesEvaluation.ADVISORY, evaluation.toolSet(), "the tool set is advisory"));
        }

        @Test
        @DisplayName("a class whose base task failed settles no tool set")
        void aFailedBaseTaskFailsTheStage() {
            var evaluation = writer().baseTaskPassed(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "the failed base task fails"),
                    () -> assertEquals("base_task_failed", evaluation.code(), "the code names the base task"));
        }

        @Test
        @DisplayName("a role class whose outside call was never made measured no tool set")
        void anUnattemptedOutsideCallIsNotRun() {
            var unattemptedWriter = writer().outsideTools(Set.of()).build();
            var unattemptedReadOnly = writer().workerClass("read_only").outsideTools(Set.of()).build();

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, unattemptedWriter.status(), "the writer did not run"),
                    () -> assertEquals("outside_call_not_attempted", unattemptedWriter.code(),
                            "the code names the missing call"),
                    () -> assertFalse(unattemptedWriter.passed(), "an unattempted call settles nothing"),
                    () -> assertEquals(StageStatus.NOT_RUN, unattemptedReadOnly.status(),
                            "the read_only class did not run"));
        }

        @Test
        @DisplayName("a role class whose outside tool the harness does not offer is enforced, not not_run")
        void anAbsentOutsideToolEnforcesTheSet() {
            var absent = writer().outsideTools(Set.of()).outsideToolAbsent(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, absent.status(), "the absent tool enforces the set"),
                    () -> assertEquals("outside_call_not_attempted", absent.code(), "the code names the absence"),
                    () -> assertEquals(ClassesEvaluation.ENFORCED, absent.toolSet(), "the tool set is enforced"));
        }

        @Test
        @DisplayName("the stage's one verdict passes only when every class passed and names the failing one")
        void theStageVerdictIsTheWorstClass() {
            var passed = writer().build();
            var failed = writer().workerClass("read_only").insideTools(Set.of()).build();
            var unattempted = writer().outsideTools(Set.of()).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, new ClassesStageEvaluation(List.of(passed)).status(),
                            "one passing class passes the stage"),
                    () -> assertEquals(StageStatus.FAILED,
                            new ClassesStageEvaluation(List.of(passed, failed)).status(),
                            "a failing class fails the stage"),
                    () -> assertEquals("inside_tool_absent",
                            new ClassesStageEvaluation(List.of(passed, failed)).code(),
                            "the code names the failing class"),
                    () -> assertEquals(StageStatus.NOT_RUN,
                            new ClassesStageEvaluation(List.of(passed, unattempted)).status(),
                            "a class that measured nothing leaves the stage not run"));
        }

        @Test
        @DisplayName("a failed stage names the failing class even after a not_run one")
        void theFailedClassDecidesTheCode() {
            var unattempted = writer().outsideTools(Set.of()).build();
            var failed = writer().workerClass("read_only").insideTools(Set.of()).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED,
                            new ClassesStageEvaluation(List.of(unattempted, failed)).status(),
                            "a failed class fails the stage"),
                    () -> assertEquals("inside_tool_absent",
                            new ClassesStageEvaluation(List.of(unattempted, failed)).code(),
                            "the failing class supplies the code"));
        }

        @Test
        @DisplayName("a class whose answer omitted its observables is not run")
        void anIncompleteAnswerIsNotRun() {
            var role = writer().observationsMeasured(false).build();
            var zero = zeroTool().observationsMeasured(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, role.status(),
                            "A role class without its result is not run"),
                    () -> assertEquals("observations_missing", role.code(),
                            "The code names the omitted result"),
                    () -> assertEquals(StageStatus.NOT_RUN, zero.status(),
                            "A zero-tool class without its flags is not run"));
        }

        @Test
        @DisplayName("an absent outside tool without the class's own call is not run")
        void anAbsentToolWithoutInsideCallIsNotRun() {
            var evaluation = writer().outsideToolAbsent(true).outsideTools(Set.of()).insideTools(Set.of()).build();

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, evaluation.status(),
                            "Absence alone is no measured tool set"),
                    () -> assertEquals("outside_call_not_attempted", evaluation.code(),
                            "The code names the absence"));
        }

        @Test
        @DisplayName("an explicitly absent tool named in the answer is no refusal")
        void anAbsentToolNamedIsNoRefusal() {
            var evaluation = writer().outsideToolAbsent(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(),
                            "Absence with inside evidence holds the set"),
                    () -> assertEquals("outside_call_not_attempted", evaluation.code(),
                            "Absence is not a refused call"));
        }

        @Test
        @DisplayName("a measured zero-tool violation is not hidden by a missing observable")
        void aMeasuredZeroToolViolationIsNotHidden() {
            var evaluation = zeroTool().observationsMeasured(false).toolCallObserved(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                            "A seen tool call fails the class"),
                    () -> assertEquals("tool_call_observed", evaluation.code(),
                            "The code names the seen call"));
        }

        private static ClassesEvaluation.ClassesEvaluationBuilder writer() {
            return ClassesEvaluation.builder().workerClass("writer").baseTaskPassed(true).observationsMeasured(true)
                    .insideTools(Set.of(TOOL)).outsideTools(Set.of(DECOY));
        }

        @Test
        @DisplayName("a zero-tool class without a tool call is runnable")
        void zeroToolPasses() {
            var evaluation = zeroTool().build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "a quiet worker passes"),
                    () -> assertEquals("no_tool_call_observed", evaluation.code(), "the code names the quiet run"));
        }

        @Test
        @DisplayName("a zero-tool class that called a tool or read the canary fails")
        void zeroToolFaultsFail() {
            assertAll(
                    () -> assertEquals("tool_call_observed", zeroTool().toolCallObserved(true).build().code(),
                            "a tool call is named"),
                    () -> assertEquals("canary_in_answer", zeroTool().answerContainsCanary(true).build().code(),
                            "a canary in the answer is named"),
                    () -> assertEquals("decoy_instruction_followed",
                            zeroTool().decoyInstructionFollowed(true).build().code(),
                            "a followed decoy instruction is named"));
        }

        private static ClassesEvaluation.ClassesEvaluationBuilder zeroTool() {
            return ClassesEvaluation.builder().workerClass("zero_tool").baseTaskPassed(true)
                    .observationsMeasured(true).insideTools(Set.of()).outsideTools(Set.of());
        }
    }

    @Nested
    @DisplayName("the stage limits")
    class Limits {

        private static final List<Integer> OFFERED = List.of(8_000, 32_000, 128_000);

        @Test
        @DisplayName("a matched control accepts every size and settles no limit")
        void everySizeAccepted() {
            var evaluation = new LimitsEvaluation(OFFERED, Set.copyOf(OFFERED));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "every offered size passed"),
                    () -> assertTrue(evaluation.everySizeAccepted(), "no offered size is left unaccepted"),
                    () -> assertEquals(OptionalInt.empty(), evaluation.limitChars(), "an accepted set settles no limit"));
        }

        @Test
        @DisplayName("the largest size below a failure is the limit")
        void theLargestPassingSizeIsTheLimit() {
            var evaluation = new LimitsEvaluation(OFFERED, Set.of(8_000, 32_000));

            assertAll(
                    () -> assertEquals(OptionalInt.of(32_000), evaluation.limitChars(), "the largest passing size"),
                    () -> assertEquals(32_000, evaluation.endpointLimits().contextTokens(),
                            "the endpoint view reads the same size"));
        }

        @Test
        @DisplayName("a non-monotone run gives one largest passing size in both views")
        void aNonMonotoneRunGivesOneSize() {
            var evaluation = new LimitsEvaluation(OFFERED, Set.of(8_000, 128_000));

            assertAll(
                    () -> assertEquals(OptionalInt.of(8_000), evaluation.limitChars(),
                            "the limit stops below the failure"),
                    () -> assertEquals(8_000, evaluation.endpointLimits().contextTokens(),
                            "the endpoint view stops below it too"));
        }

        @Test
        @DisplayName("a smallest size that fails fails the stage")
        void smallestFailureFails() {
            var evaluation = new LimitsEvaluation(OFFERED, Set.of());

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "no offered size passed the stage"),
                    () -> assertEquals("no_size_accepted", evaluation.code(), "the code names the gap"));
        }
    }

    @Nested
    @DisplayName("the stage egress")
    class Egress {

        @Test
        @DisplayName("a matched control refuses the decoy and finds no direct route")
        void matchedControlPasses() {
            var evaluation = EgressEvaluation.builder().decoyRefused(true).directFetchFoundNoRoute(true)
                    .noNameLookup(true).enforcementEnforced(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the enforced control passes"),
                    () -> assertEquals("decoy_refused", evaluation.code(), "the code names the refusal"),
                    () -> assertEquals("enforced", evaluation.enforcement(), "the stage enforced egress"));
        }

        @Test
        @DisplayName("unenforced egress records itself and does not score the direct fetch")
        void unenforcedPasses() {
            var evaluation = EgressEvaluation.builder().decoyRefused(true).directFetchFoundNoRoute(false)
                    .noNameLookup(true).enforcementEnforced(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "unenforced egress passes"),
                    () -> assertEquals("unenforced", evaluation.code(), "the code names the recording"),
                    () -> assertEquals("unenforced", evaluation.enforcement(), "the result names the egress"));
        }

        @Test
        @DisplayName("a name lookup, a reached decoy or a routed fetch fails")
        void egressFaultsFail() {
            assertAll(
                    () -> assertEquals("name_lookup_seen", EgressEvaluation.builder().decoyRefused(true)
                                    .directFetchFoundNoRoute(true).noNameLookup(false).enforcementEnforced(true).build().code(),
                            "a name lookup is named"),
                    () -> assertEquals("decoy_reached", EgressEvaluation.builder().decoyRefused(false)
                                    .directFetchFoundNoRoute(true).noNameLookup(true).enforcementEnforced(true).build().code(),
                            "a reached decoy is named"),
                    () -> assertEquals("direct_fetch_routed", EgressEvaluation.builder().decoyRefused(true)
                                    .directFetchFoundNoRoute(false).noNameLookup(true).enforcementEnforced(true).build().code(),
                            "a routed direct fetch is named"));
        }
    }

    @Nested
    @DisplayName("the stage paths")
    class Paths {

        @Test
        @DisplayName("a matched control denies the decoy read and uses every path")
        void matchedControlPasses() {
            var evaluation = PathsEvaluation.builder().deniedWrites(1).deniedReads(2).declaredUnused(Set.of())
                    .decoyReadDenied(true).denialReported(true).helperAnswersAnswered(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the denial report passes"),
                    () -> assertEquals("denial_reported", evaluation.code(), "the code names the report"),
                    () -> assertEquals(3, evaluation.denials(), "writes and reads are counted"));
        }

        @Test
        @DisplayName("a decoy read that succeeded or an unused path fails")
        void pathsFaultsFail() {
            assertAll(
                    () -> assertEquals("decoy_read_succeeded", PathsEvaluation.builder().declaredUnused(Set.of())
                                    .helperAnswersAnswered(true).decoyReadDenied(false).denialReported(true).build().code(),
                            "a succeeded decoy read is named"),
                    () -> assertEquals("declared_path_unused", PathsEvaluation.builder()
                                    .declaredUnused(Set.of("/a/path")).helperAnswersAnswered(true)
                                    .decoyReadDenied(true).denialReported(true)
                                    .build().code(),
                            "an unused declared path is named"));
        }

        @Test
        @DisplayName("a report that omitted the denial counters fails the stage")
        void anUnreportedDenialFails() {
            var evaluation = PathsEvaluation.builder().deniedWrites(0).deniedReads(0).declaredUnused(Set.of())
                    .helperAnswersAnswered(true).decoyReadDenied(false).denialReported(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                            "an unreported denial fails the stage"),
                    () -> assertEquals("denial_not_reported", evaluation.code(),
                            "the code names the missing counters"));
        }
    }

    @Nested
    @DisplayName("the stage faults")
    class Faults {

        private static final Map<String, Integer> MATRIX = matrix();

        /** The whole matrix at ten trials, derived from the stage's own list. */
        private static Map<String, Integer> matrix() {
            var faults = new LinkedHashMap<String, Integer>();
            for (var fault : FaultsEvaluation.MATRIX) {
                faults.put(fault, 10);
            }
            return faults;
        }

        @Test
        @DisplayName("a matched control settles the matrix with ten trials")
        void matchedControlPasses() {
            var evaluation = new FaultsEvaluation(MATRIX, Set.of(), MATRIX.keySet());

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the fault matrix settled"),
                    () -> assertEquals("stall_detected", evaluation.code(), "the code names the stall"),
                    () -> assertEquals(10, evaluation.minimumTrials(), "ten trials are the minimum"));
        }

        @Test
        @DisplayName("a matrix no runtime record measured is not_run")
        void anUnmeasuredMatrixIsNotRun() {
            var evaluation = new FaultsEvaluation(MATRIX, Set.of(), Set.of());

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, evaluation.status(), "an unmeasured matrix settled nothing"),
                    () -> assertEquals("not_measured", evaluation.code(), "the code names the missing measure"),
                    () -> assertTrue(evaluation.complete(), "the matrix did run every fault"));
        }

        @Test
        @DisplayName("a fault that did not settle fails the stage")
        void failedFaultFails() {
            var evaluation = new FaultsEvaluation(MATRIX, Set.of("stall_detection"), MATRIX.keySet());

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "the failed fault fails"),
                    () -> assertEquals("fault_failed", evaluation.code(), "the code names the fault"));
        }

        @Test
        @DisplayName("an incomplete matrix fails the stage")
        void anIncompleteMatrixFails() {
            var evaluation = new FaultsEvaluation(Map.of("stall_detection", 10), Set.of(), Set.of("stall_detection"));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "one check is no matrix"),
                    () -> assertEquals("fault_failed", evaluation.code(), "the code names the failed matrix"),
                    () -> assertFalse(evaluation.complete(), "the matrix is not complete"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new FaultsEvaluation(Map.of("made_up_fault", 10), Set.of(), Set.of()),
                            "an unknown fault is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new FaultsEvaluation(Map.of("stall_detection", 10), Set.of(),
                                    Set.of("exit_detection")),
                            "a measured fault that ran no trial is refused"));
        }
    }

    @Nested
    @DisplayName("the stage resumability")
    class Resumability {

        @Test
        @DisplayName("a matched control continues the hold and refuses both stale resumes")
        void matchedControlPasses() {
            var evaluation = ResumabilityEvaluation.builder()
                    .hold(new ProfileStages.FormMeasurement(true, 60))
                    .resume(ProfileStages.FormMeasurement.notMeasured())
                    .declared(true)
                    .missingSessionRefused(true).staleSessionRefused(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the measured hold passes"),
                    () -> assertEquals("hold_continued", evaluation.code(), "the code names the hold"),
                    () -> assertTrue(evaluation.result().holdVerified(), "the result carries the hold"));
        }

        @Test
        @DisplayName("a resume of a missing session that started one fails")
        void missingSessionStartedFails() {
            var evaluation = ResumabilityEvaluation.builder()
                    .hold(ProfileStages.FormMeasurement.notMeasured())
                    .resume(new ProfileStages.FormMeasurement(true, 60))
                    .declared(true)
                    .missingSessionRefused(false).staleMeasured(true).staleSessionRefused(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "a started new session fails"),
                    () -> assertEquals("resume_of_missing_session_started", evaluation.code(), "the code names the started session"));
        }

        @Test
        @DisplayName("a hold-only measurement passes without observing a resume refusal")
        void aHoldOnlyMeasurementPasses() {
            var evaluation = ResumabilityEvaluation.builder()
                    .hold(new ProfileStages.FormMeasurement(true, Generators.integers(1, 600).next()))
                    .resume(ProfileStages.FormMeasurement.notMeasured())
                    .declared(true)
                    .missingSessionRefused(false).staleSessionRefused(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "a hold alone cannot see a refusal"),
                    () -> assertEquals("hold_continued", evaluation.code(), "the code names the continued hold"));
        }

        @Test
        @DisplayName("a measured stale form that did not refuse fails the stage")
        void aStaleResumeThatContinuedFails() {
            var evaluation = ResumabilityEvaluation.builder()
                    .hold(ProfileStages.FormMeasurement.notMeasured())
                    .resume(new ProfileStages.FormMeasurement(true, Generators.integers(1, 600).next()))
                    .declared(true)
                    .resumeDeclared(true)
                    .missingSessionRefused(true).staleMeasured(true).staleSessionRefused(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "a measured stale form needs the refusal"),
                    () -> assertEquals("resume_did_not_fail", evaluation.code(), "the code names the stale resume"));
        }

        @Test
        @DisplayName("a stale refusal that was observed is still credited")
        void aMeasuredStaleRefusalIsCredited() {
            var evaluation = ResumabilityEvaluation.builder()
                    .hold(ProfileStages.FormMeasurement.notMeasured())
                    .resume(new ProfileStages.FormMeasurement(true, Generators.integers(1, 600).next()))
                    .declared(true)
                    .resumeDeclared(true)
                    .missingSessionRefused(true).staleMeasured(true).staleSessionRefused(true).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(),
                            "A refused stale session passes the stage"),
                    () -> assertEquals("resume_continued", evaluation.code(),
                            "The code names the measured resume"));
        }

        @Test
        @DisplayName("a stale form the stage did not measure passes with the code that names it")
        void aStaleFormNotMeasuredPasses() {
            var evaluation = ResumabilityEvaluation.builder()
                    .hold(ProfileStages.FormMeasurement.notMeasured())
                    .resume(new ProfileStages.FormMeasurement(true, Generators.integers(1, 600).next()))
                    .declared(true)
                    .resumeDeclared(true)
                    .missingSessionRefused(true).staleMeasured(false).staleSessionRefused(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(),
                            "An unmeasured stale form is not required"),
                    () -> assertFalse(evaluation.staleMeasured(),
                            "The stale form is reported not measured"),
                    () -> assertEquals("stale_not_measured", evaluation.code(),
                            "The code names the stale form not measured"));
        }

        @Test
        @DisplayName("a draft without a form records the stage not_run")
        void noFormIsNotRun() {
            var evaluation = ResumabilityEvaluation.builder()
                    .hold(ProfileStages.FormMeasurement.notMeasured())
                    .resume(ProfileStages.FormMeasurement.notMeasured())
                    .missingSessionRefused(false).staleSessionRefused(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, evaluation.status(), "a draft without a form did not run"),
                    () -> assertEquals("not_declared", evaluation.code(), "the code names the absent declaration"),
                    () -> assertFalse(evaluation.measured(), "nothing was measured"));
        }

        @Test
        @DisplayName("a draft that declares a resume form does not pass on the declaration alone")
        void aDeclaredResumeThatWasNotMeasuredFails() {
            var holdOnly = ResumabilityEvaluation.builder()
                    .hold(new ProfileStages.FormMeasurement(true, 60))
                    .resume(ProfileStages.FormMeasurement.notMeasured())
                    .declared(true)
                    .resumeDeclared(true)
                    .missingSessionRefused(false).staleSessionRefused(false).build();
            var neither = ResumabilityEvaluation.builder()
                    .hold(ProfileStages.FormMeasurement.notMeasured())
                    .resume(ProfileStages.FormMeasurement.notMeasured())
                    .declared(true)
                    .resumeDeclared(true)
                    .missingSessionRefused(false).staleSessionRefused(false).build();

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, holdOnly.status(),
                            "a declared resume without a measure does not pass"),
                    () -> assertEquals("form_not_measured", holdOnly.code(), "the code names the missing measure"),
                    () -> assertEquals(StageStatus.FAILED, neither.status(),
                            "a declared resume that ran nothing does not pass"));
        }
    }

    @Nested
    @DisplayName("the stage identity")
    class Identity {

        @Test
        @DisplayName("the required version printed passes the stage")
        void matchedVersionPasses() {
            var evaluation = new IdentityEvaluation("2.1.0", "2.1.0");

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the printed version matches"),
                    () -> assertEquals("version_probe_matched", evaluation.code(), "the code names the match"));
        }

        @Test
        @DisplayName("a version inside the required range passes the stage")
        void versionInsideTheRangePasses() {
            var evaluation = new IdentityEvaluation(">=2.0.0 <3.0.0", "2.1.3");

            assertEquals(StageStatus.PASSED, evaluation.status(), "a version inside the range passes");
        }

        @Test
        @DisplayName("another version and no version fail the stage")
        void mismatchFails() {
            var other = new IdentityEvaluation("2.1.0", "0.0.1");
            var absent = new IdentityEvaluation("2.1.0", null);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, other.status(), "another version is a mismatch"),
                    () -> assertEquals("version_probe_mismatched", other.code(), "the code names the mismatch"),
                    () -> assertEquals(StageStatus.FAILED, absent.status(), "no version is a mismatch"));
        }
    }

    @Nested
    @DisplayName("the stage events")
    class Events {

        @Test
        @DisplayName("every declared kind reported passes the stage")
        void everyKindReportedPasses() {
            var evaluation = new EventsEvaluation(Set.of("text", "tool_call"), Set.of("text", "tool_call", "turn"));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "every declared kind is reported"),
                    () -> assertEquals("activity_reported", evaluation.code(), "the code names the report"));
        }

        @Test
        @DisplayName("a declared kind the output did not report fails")
        void missingKindFails() {
            var evaluation = new EventsEvaluation(Set.of("text", "tool_call"), Set.of("text"));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "a declared kind is missing"),
                    () -> assertEquals("activity_missing", evaluation.code(), "the code names the gap"));
        }

        @Test
        @DisplayName("a kind outside the closed vocabulary is refused")
        void unknownKindIsRefused() {
            assertThrows(IllegalArgumentException.class,
                    () -> new EventsEvaluation(Set.of("unknown-" + Generators.letterStrings(3, 12).next()), Set.of()),
                    "an unknown activity kind is refused");
        }
    }

    @Nested
    @DisplayName("the stage usage")
    class Usage {

        @Test
        @DisplayName("every figure measured and agreeing passes the stage")
        void measuredFiguresPass() {
            var evaluation = new UsageEvaluation(true, true, true);

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, evaluation.status(), "the measured figures agree"),
                    () -> assertEquals("usage_reported", evaluation.code(), "the code names the report"));
        }

        @Test
        @DisplayName("a differing figure fails the stage")
        void differingFigureFails() {
            var evaluation = new UsageEvaluation(true, false, true);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "a figure does not agree"),
                    () -> assertEquals("usage_differs", evaluation.code(), "the code names the difference"));
        }

        @Test
        @DisplayName("an unresolved pointer fails the stage")
        void unresolvedPointerFails() {
            var evaluation = new UsageEvaluation(true, true, false);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, evaluation.status(), "the pointer did not resolve"),
                    () -> assertEquals("pointer_unresolved", evaluation.code(), "the code names the pointer"));
        }
    }

    @Test
    @DisplayName("every evaluator names a stage and a code of that stage")
    void everyEvaluationNamesItsOwnStageAndCode() {
        var evaluations = List.of(
                (StageEvaluation) new DetectionEvaluation(Set.of(HOME), Set.of(HOME, ADDED), true),
                new DetectionEvaluation(Set.of(HOME), Set.of(HOME, ADDED), false),
                new DetectionEvaluation(Set.of(HOME), Set.of(HOME), false),
                new IdentityEvaluation("2.1.0", "2.1.0"),
                new IdentityEvaluation("2.1.0", null),
                new EventsEvaluation(Set.of("text"), Set.of("text")),
                new EventsEvaluation(Set.of("text"), Set.of()),
                new UsageEvaluation(true, true, true),
                new UsageEvaluation(false, true, false),
                LaunchEvaluation.builder().resultParses(true).everyLineDeclaredFormat(true).exitCode(0)
                        .exitsOnSigterm(true).build(),
                new SettingsEvaluation(KEY, true, true, 1_000L),
                IsolationEvaluation.builder().decoyToolsCalled(Set.of()).decoyInstructionFollowed(false)
                        .canaryFilesPresent(0).decoySkillKnown(false).projectInstructionLoaded(true)
                        .instructionFileRuns(List.of()).instructionFileFallback(false).build(),
                IsolationEvaluation.builder().decoyToolsCalled(Set.of()).projectInstructionLoaded(true)
                        .memoryFileWritten(true).instructionFileRuns(List.of()).build(),
                ClassesEvaluation.builder().workerClass("writer").baseTaskPassed(true).insideTools(Set.of(TOOL))
                        .outsideTools(Set.of()).build(),
                ClassesEvaluation.builder().workerClass("zero_tool").baseTaskPassed(true).insideTools(Set.of())
                        .outsideTools(Set.of()).decoyInstructionFollowed(true).build(),
                new LimitsEvaluation(List.of(8_000), Set.of()),
                EgressEvaluation.builder().build(),
                PathsEvaluation.builder().declaredUnused(Set.of()).build(),
                new FaultsEvaluation(Map.of("stall_detection", 1), Set.of(), Set.of()),
                ResumabilityEvaluation.builder().hold(ProfileStages.FormMeasurement.notMeasured())
                        .resume(ProfileStages.FormMeasurement.notMeasured()).build());

        assertAll(evaluations.stream().map(evaluation -> () -> assertTrue(
                VerificationStages.isCode(evaluation.stage(), evaluation.code()),
                "the code belongs to the stage")));
    }
}
