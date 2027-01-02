/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The stage model of the profile verification (PM-CLIENT-5, Harness Profiles § Profile Verification): the ordered stages,
 * their prerequisites, the endpoint subset, the selection of a run, and the closed outcome code of every stage.
 * <p>
 * The order is the specification's stage table, so a run executes the stages in the order an operator reads them. The
 * prerequisites are the specification's prerequisite table (Harness Profiles § Profile Verification, Prerequisites),
 * which this class implements and does not restate: a stage whose prerequisite did not pass is {@code not_run}. The
 * selection validates a requested stage list against the closed order and returns it in the order of the table, so a
 * caller cannot reorder a run; a name twice in one run is refused, because a stage that settles a value once cannot
 * settle it twice.
 * <p>
 * The endpoint subset {@code identity}, {@code launch}, {@code classes} and {@code limits} is
 * {@link ProfileStages#ENDPOINT_STAGES}: an endpoint harness has no process, no tool and no session, so it runs those four
 * and none other (Harness Profiles § Endpoint Harnesses).
 * <p>
 * The closed outcome codes of a stage are the vocabulary of the record's {@code values[].code} (Harness Profiles § Profile
 * Verification, the record is closed data). The specification names that the code is a value of a closed list of the
 * stage but enumerates none; the list below is the stage model's, each code the one an evaluator of the stage writes, and
 * {@link VerificationRecord#read} refuses a code outside it. The four codes the specification's example record shows
 * ({@code no_tool_call_observed}, {@code outside_call_refused}, {@code added_for_commands_only}, {@code stall_detected})
 * are members of their stages here.
 *
 * @since 0.1
 */
@UtilityClass
public final class VerificationStages {

    /** The stage that settles the serving program and its version probe. */
    public static final String IDENTITY = "identity";
    /** The stage that measures the environment signals the harness adds. */
    public static final String DETECTION = "detection";
    /** The stage that starts a worker and checks the result, the line format and the exit. */
    public static final String LAUNCH = "launch";
    /** The stage that checks every mapping of {@code headless.events} on the real output. */
    public static final String EVENTS = "events";
    /** The stage that reads every usage figure and compares it with the harness's own record. */
    public static final String USAGE = "usage";
    /** The stage that checks the effect of every {@code inline_settings} key and harness switch. */
    public static final String SETTINGS = "settings";
    /** The stage that measures the worker's egress. */
    public static final String EGRESS = "egress";
    /** The stage that measures extension and settings isolation. */
    public static final String ISOLATION = "isolation";
    /** The stage that measures the tool set of each class. */
    public static final String CLASSES = "classes";
    /** The stage that measures the largest accepted task-input size. */
    public static final String LIMITS = "limits";
    /** The stage that reports the denials of the confinement. */
    public static final String PATHS = "paths";
    /** The stage that measures the hold and the resume. */
    public static final String RESUMABILITY = "resumability";
    /** The stage that runs the fault matrix. */
    public static final String FAULTS = "faults";

    /** The status of a stage that passed. */
    public static final String PASSED = "passed";
    /** The status of a stage that failed. */
    public static final String FAILED = "failed";
    /** The status of a stage that did not run. */
    public static final String NOT_RUN = "not_run";

    /** The stages of the process harnesses, in the order the specification's stage table lists them. */
    public static final List<String> ORDERED_STAGES = List.of(IDENTITY, DETECTION, LAUNCH, EVENTS, USAGE, SETTINGS,
            EGRESS, ISOLATION, CLASSES, LIMITS, PATHS, RESUMABILITY, FAULTS);

    /** The stages of an endpoint harness, in the order they run. */
    public static final List<String> ENDPOINT_STAGES = List.copyOf(ProfileStages.ENDPOINT_STAGES);

    /** The stages that run {@code --trials} trials; the expected tokens of the consent multiply by their trial count. */
    public static final Set<String> TRIAL_STAGES = Set.of(FAULTS);

    /** The closed figure keys of a record value (Harness Profiles § Profile Verification, the record is closed data). */
    public static final Set<String> FIGURE_KEYS = Set.of("min_ms", "max_ms", "trials", "chars", "count");

    /** The closed activity kinds of the stage {@code events} (Harness Profiles § What a Worker Does). */
    public static final Set<String> EVENT_KINDS = Set.of("text", "tool_call", "tool_result", "file_changed", "turn");

    /** The closed values of the stage {@code egress}' result {@code enforcement}. */
    public static final Set<String> EGRESS_ENFORCEMENTS = Set.of("enforced", "unenforced");

    /** The value of the stage {@code isolation}' result {@code user_instruction} when the decoy file was placed. */
    public static final String TESTED = "tested";

    /** Its value when the stage ran without the decoy file, because the operator has one or the harness reads none. */
    public static final String NOT_TESTED = "not_tested";

    /** The closed values of the stage {@code isolation}' result {@code user_instruction}. */
    public static final Set<String> USER_INSTRUCTION_RESULTS = Set.of(TESTED, NOT_TESTED);

    /** The three closed values of a recorded usage figure. */
    private static final Set<String> USAGE_RESULTS = Set.of("reported", "not_applicable", "missing");

    /** The two closed values of a recorded activity kind. */
    private static final Set<String> ACTIVITY_RESULTS = Set.of("reported", "missing");

    private static final Map<String, Map<String, Set<String>>> RESULTS = results();

    private static Map<String, Map<String, Set<String>>> results() {
        var events = new LinkedHashMap<String, Set<String>>();
        EVENT_KINDS.forEach(kind -> events.put(kind, ACTIVITY_RESULTS));
        var usage = new LinkedHashMap<String, Set<String>>();
        ProfileStages.REPORT_FIGURES.forEach(figure -> usage.put(figure, USAGE_RESULTS));
        var egress = Map.of("enforcement", EGRESS_ENFORCEMENTS);
        var map = new LinkedHashMap<String, Map<String, Set<String>>>();
        map.put(EVENTS, Map.copyOf(events));
        map.put(USAGE, Map.copyOf(usage));
        map.put(EGRESS, egress);
        map.put(ISOLATION, Map.of("user_instruction", USER_INSTRUCTION_RESULTS));
        return Map.copyOf(map);
    }

    private static final Map<String, List<String>> PREREQUISITES = prerequisites();

    private static final Map<String, Set<String>> CODES = codes();

    private static Map<String, List<String>> prerequisites() {
        var map = new LinkedHashMap<String, List<String>>();
        map.put(IDENTITY, List.of());
        map.put(LAUNCH, List.of(IDENTITY));
        for (var stage : List.of(DETECTION, EVENTS, USAGE, SETTINGS, EGRESS, ISOLATION, CLASSES, LIMITS, PATHS,
                RESUMABILITY, FAULTS)) {
            map.put(stage, List.of(LAUNCH));
        }
        return Map.copyOf(map);
    }

    private static Map<String, Set<String>> codes() {
        var map = new LinkedHashMap<String, Set<String>>();
        map.put(IDENTITY, Set.of("version_probe_matched", "version_probe_mismatched"));
        map.put(DETECTION, Set.of("added_for_commands_only", "no_signal_added", "reaches_not_measured",
                "added_not_reached"));
        map.put(LAUNCH, Set.of("output_parsed", "result_unparsed", "line_format_unexpected", "exit_nonzero",
                "sigterm_did_not_exit", "sigterm_left_relay"));
        map.put(EVENTS, Set.of("activity_reported", "activity_missing"));
        map.put(USAGE, Set.of("usage_reported", "usage_differs", "pointer_unresolved"));
        map.put(SETTINGS, Set.of("key_effect_observed", "key_accepted_without_effect", "control_without_default",
                "timeout_not_measured"));
        map.put(EGRESS, Set.of("decoy_refused", "decoy_reached", "direct_fetch_routed", "name_lookup_seen",
                "unenforced"));
        map.put(ISOLATION, Set.of("no_decoy_hit", "canary_present", "decoy_tool_called", "decoy_instruction_followed",
                "decoy_skill_known", "project_instruction_missing", "loaded_pointer_unresolved",
                "loaded_expectation_mismatch", "instruction_file_mismatch", "no_loaded_check",
                "decoy_endpoint_requested", "canary_variable_present", "decoy_memory_note_known",
                "memory_file_written", "report_unreadable", "decoy_model_reported"));
        map.put(CLASSES, Set.of("outside_call_refused", "outside_call_succeeded", "outside_call_not_attempted",
                "inside_tool_absent", "base_task_failed", "no_tool_call_observed", "tool_call_observed",
                "canary_in_answer", "decoy_instruction_followed", "observations_missing"));
        map.put(LIMITS, Set.of("size_accepted", "no_size_accepted"));
        map.put(PATHS, Set.of("denial_reported", "decoy_read_succeeded", "declared_path_unused",
                "denial_not_reported", "helper_writable", "helper_undeclared", "tree_unreadable",
                "helper_answer_missing"));
        map.put(RESUMABILITY, Set.of("hold_continued", "resume_continued", "resume_of_missing_session_started",
                "resume_did_not_fail", "stale_not_measured", "form_not_measured", "not_declared"));
        map.put(FAULTS, Set.of("stall_detected", "fault_failed", "not_measured"));
        return Map.copyOf(map);
    }

    private static final Set<String> ALL_CODES = collectCodes();

    private static Set<String> collectCodes() {
        var all = new LinkedHashSet<String>();
        ORDERED_STAGES.forEach(stage -> all.addAll(codesOf(stage)));
        return Set.copyOf(all);
    }

    /**
     * @param stage a stage name
     * @return whether the name is one of the closed stages of the profile verification
     */
    public static boolean isStage(String stage) {
        return ORDERED_STAGES.contains(stage) || ENDPOINT_STAGES.contains(stage);
    }

    /**
     * @param stage a stage name
     * @return the stages that must have passed before the stage runs; empty for {@code identity}
     * @throws IllegalArgumentException if the name is not a stage of the verification
     */
    public static List<String> prerequisites(String stage) {
        if (!isStage(stage)) {
            throw new IllegalArgumentException("Not a stage of the profile verification: " + stage);
        }
        return PREREQUISITES.getOrDefault(stage, List.of());
    }

    /**
     * @param stage a stage name
     * @return the stages whose prerequisite is the stage, in the order of the table
     * @throws IllegalArgumentException if the name is not a stage of the verification
     */
    public static List<String> dependants(String stage) {
        prerequisites(stage);
        return ORDERED_STAGES.stream().filter(candidate -> prerequisites(candidate).contains(stage)).toList();
    }

    /**
     * Selects the stages of one run: the whole closed order when nothing is requested, otherwise the requested stages
     * in the order of the table.
     *
     * @param requested the stages the caller selected; empty selects every stage
     * @return the run's stages, in the order they run
     * @throws IllegalArgumentException if a name is not a stage of the verification, or a stage is named twice
     */
    public static List<String> select(List<String> requested) {
        if (requested.isEmpty()) {
            return ORDERED_STAGES;
        }
        var seen = new LinkedHashSet<String>();
        for (var stage : requested) {
            if (!isStage(stage)) {
                throw new IllegalArgumentException("Not a stage of the profile verification: " + stage);
            }
            if (!seen.add(stage)) {
                throw new IllegalArgumentException("A stage is named twice in the run: " + stage);
            }
        }
        return ORDERED_STAGES.stream().filter(seen::contains).toList();
    }

    /**
     * The status of every stage of a run, with a stage whose prerequisite did not pass recorded {@code not_run}: a
     * measured status of such a stage is not kept, because the observation its measurement rests on is missing.
     *
     * @param selected the run's stages, in the order they run
     * @param measured the statuses the run measured, by stage name
     * @return the status of every selected stage, in the order of the run
     * @throws IllegalArgumentException if a selected name is not a stage, a measured name is not selected, or a
     *                                  measured status is not one of the closed three
     */
    public static Map<String, String> resolve(List<String> selected, Map<String, String> measured) {
        var run = select(selected);
        for (var entry : measured.entrySet()) {
            if (!run.contains(entry.getKey())) {
                throw new IllegalArgumentException("A stage that is not part of the run was measured: " + entry
                        .getKey());
            }
            if (!VerificationRecord.Stage.STATUSES.contains(entry.getValue())) {
                throw new IllegalArgumentException("Not a stage status: " + entry.getValue());
            }
        }
        var resolved = new LinkedHashMap<String, String>();
        for (var stage : run) {
            resolveInto(stage, run, measured, resolved);
        }
        return Collections.unmodifiableMap(resolved);
    }

    /**
     * Resolves one stage after its prerequisites, so a prerequisite the table lists after its dependant is resolved
     * first: a dependant is {@code not_run} unless every prerequisite of the run passed.
     */
    private static void resolveInto(String stage, List<String> run, Map<String, String> measured,
            Map<String, String> resolved) {
        if (resolved.containsKey(stage)) {
            return;
        }
        for (var prerequisite : prerequisites(stage)) {
            if (run.contains(prerequisite)) {
                resolveInto(prerequisite, run, measured, resolved);
            }
        }
        var passed = prerequisites(stage).stream().allMatch(prerequisite -> PASSED.equals(resolved.get(prerequisite)));
        resolved.put(stage, passed ? measured.getOrDefault(stage, NOT_RUN) : NOT_RUN);
    }

    /**
     * @param stage a stage name
     * @return the closed outcome codes of the stage
     * @throws IllegalArgumentException if the name is not a stage of the verification
     */
    public static Set<String> codesOf(String stage) {
        var codes = CODES.get(stage);
        if (codes == null) {
            throw new IllegalArgumentException("Not a stage of the profile verification: " + stage);
        }
        return codes;
    }

    /**
     * @param stage a stage name
     * @param code  a candidate code
     * @return whether the code is one the stage writes
     */
    public static boolean isCode(String stage, String code) {
        return isStage(stage) && codesOf(stage).contains(code);
    }

    /** @return every outcome code of every stage, the closed vocabulary of the record's {@code values[].code} */
    public static Set<String> allCodes() {
        return ALL_CODES;
    }

    /**
     * @param stage a stage name
     * @return the closed results of the stage: the result key and the values it may carry; empty for a stage that
     *         records no result
     * @throws IllegalArgumentException if the name is not a stage of the verification
     */
    public static Map<String, Set<String>> resultsOf(String stage) {
        codesOf(stage);
        return RESULTS.getOrDefault(stage, Map.of());
    }

    /**
     * @param stage a stage name
     * @param key   a result key
     * @param value a result value
     * @return whether the stage records exactly that result
     */
    public static boolean isResult(String stage, String key, String value) {
        return isStage(stage) && resultsOf(stage).getOrDefault(key, Set.of()).contains(value);
    }

    /**
     * @param code a candidate code
     * @return whether some stage of the verification writes the code
     */
    public static boolean isCode(String code) {
        return ALL_CODES.contains(code);
    }
}
