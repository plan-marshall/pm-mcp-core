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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.stage.ClassesEvaluation;
import de.planmarshall.core.profile.stage.EgressEvaluation;
import de.planmarshall.core.profile.stage.FaultsEvaluation;
import de.planmarshall.core.profile.stage.IsolationEvaluation;
import de.planmarshall.core.profile.stage.LimitsEvaluation;
import de.planmarshall.core.role.RoleClass;

/**
 * The candidate a verification assembles from its stage results (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * "the candidate claims only what was measured"): the claim-bearing `values[]` entries and the three claims, each derived
 * by the specification's rules and never from what the draft says. The runner that owns every stage observation writes
 * the remaining per-value entries of the record (PLAN-V2-148).
 * <p>
 * The four rules, as the specification states them:
 * <ul>
 * <li>{@code worker.eligible} is {@code true} only when {@code faults} passed every fault with at least ten trials on a
 * platform with a confinement, {@code paths} passed, and {@code egress} passed or recorded {@code unenforced}; whether
 * {@code unenforced} counts is the eligibility gate's decision, and the record carries the enforcement it measured
 * (ADR runtime-worker/015).</li>
 * <li>{@code headless.classes.zero_tool} is non-null only when {@code classes} passed it and {@code isolation} measured an
 * exclusive configuration with settings control.</li>
 * <li>A {@code writer} or {@code read_only} class is non-null when its base task passed, its outside call was made, and
 * {@code isolation} measured an exclusive configuration with extension isolation for its launch — every observation of
 * {@link IsolationEvaluation#extensionIsolation()} absent — with the {@code tool_set} the stage measured; a class whose
 * outside call was never made is {@code not_run} and settles nothing.</li>
 * <li>{@code tool_result_limit_chars} is the largest offered size that passed when a larger one failed, and {@code null}
 * only when every offered size passed.</li>
 * </ul>
 * A value whose stage did not run keeps the draft's value with status {@code declared}; a value whose stage failed is
 * {@code not_measured}; and the three claims fall back to their closed side in both cases.
 *
 * @param stageStatuses the status of every stage of the run, by stage name
 * @param confined      whether the verification ran on a platform with a confinement
 * @param faults        the evaluated stage {@code faults}; {@code null} when it did not run
 * @param egress        the evaluated stage {@code egress}; {@code null} when it did not run
 * @param isolation     the evaluated stage {@code isolation}; {@code null} when it did not run
 * @param writer        the evaluated stage {@code classes} of the {@code writer} class; {@code null} when it did not run
 * @param readOnly      the evaluated stage {@code classes} of the {@code read_only} class; {@code null}
 * @param zeroTool      the evaluated stage {@code classes} of the {@code zero_tool} class; {@code null}
 * @param limits        the evaluated stage {@code limits}; {@code null} when it did not run
 * @param exclusive     {@code mcp_config.exclusive} of the profile, which every class claim of the specification rests on
 * @since 0.1
 */
@Builder
public record CandidateAssembler(Map<String, String> stageStatuses, boolean confined, @Nullable FaultsEvaluation faults,
@Nullable EgressEvaluation egress, @Nullable IsolationEvaluation isolation,
@Nullable ClassesEvaluation writer, @Nullable ClassesEvaluation readOnly, @Nullable ClassesEvaluation zeroTool,
@Nullable LimitsEvaluation limits, boolean exclusive) {

    /** The trials the stage {@code faults} needs before an eligible claim may rest on it. */
    public static final int MINIMUM_FAULTS_TRIALS = 10;

    private static final String ELIGIBLE = "/worker/eligible";
    private static final String ZERO_TOOL = "/headless/classes/zero_tool";
    private static final String LIMIT = "/headless/tool_result_limit_chars";

    /**
     * @throws NullPointerException     if the stage statuses are {@code null}
     * @throws IllegalArgumentException if a stage name or a status is not one the specification declares
     */
    public CandidateAssembler {
        stageStatuses = Collections.unmodifiableMap(new LinkedHashMap<>(
                Objects.requireNonNull(stageStatuses, "stageStatuses")));
        for (var entry : stageStatuses.entrySet()) {
            if (!VerificationRecord.STAGE_NAMES.contains(entry.getKey())) {
                throw new IllegalArgumentException("Not a stage: " + entry.getKey());
            }
            if (!VerificationRecord.Stage.STATUSES.contains(entry.getValue())) {
                throw new IllegalArgumentException("Not a stage status: " + entry.getValue());
            }
        }
        requireClass(writer, RoleClass.WRITER);
        requireClass(readOnly, RoleClass.READ_ONLY);
        requireClass(zeroTool, RoleClass.ZERO_TOOL);
    }

    private static void requireClass(@Nullable ClassesEvaluation evaluation, RoleClass roleClass) {
        if (evaluation != null && !roleClass.wireName().equals(evaluation.workerClass())) {
            throw new IllegalArgumentException(
                    "A '%s' claim carries the '%s' class".formatted(roleClass.wireName(), evaluation.workerClass()));
        }
    }

    /**
     * @return whether the candidate may claim {@code worker.eligible: true}: the specification's four conditions
     */
    public boolean workerEligible() {
        return confined && stagePassed(VerificationStages.FAULTS) && stagePassed(VerificationStages.PATHS)
                && stagePassed(VerificationStages.EGRESS) && faults != null && faults.passed()
                && faults.minimumTrials() >= MINIMUM_FAULTS_TRIALS && egress != null && egress.passed();
    }

    /** @return whether the candidate may claim a runnable {@code zero_tool} class */
    public boolean zeroToolRunnable() {
        return exclusive && zeroToolMeasureable() && classesPassed(zeroTool);
    }

    /**
     * @param roleClass the class of a role
     * @return the claim of a {@code writer} or {@code read_only} class: the measured tool set, or empty when the class
     *         may not be claimed
     */
    public Optional<String> toolSetOf(RoleClass roleClass) {
        if (!exclusive || !isolationMeasured()) {
            return Optional.empty();
        }
        return evaluationOf(roleClass).filter(this::classesPassed).map(ClassesEvaluation::toolSet);
    }

    private Optional<ClassesEvaluation> evaluationOf(RoleClass roleClass) {
        if (roleClass == RoleClass.WRITER) {
            return Optional.ofNullable(writer);
        }
        return roleClass == RoleClass.READ_ONLY ? Optional.ofNullable(readOnly) : Optional.empty();
    }

    /**
     * @return the {@code headless.tool_result_limit_chars} the stage measured: the largest size below a failure, or
     *         empty when every size passed or the stage did not settle a limit
     */
    public OptionalInt toolResultLimitChars() {
        if (limits == null || !limits.passed() || !stagePassed(VerificationStages.LIMITS)) {
            return OptionalInt.empty();
        }
        return limits.limitChars();
    }

    /**
     * @return the {@code values[]} of the record, in the specification's order: each value declared when the stage that
     *         settles it did not run, and measured only where the claim it carries is held — {@code /worker/eligible}
     *         by {@link #workerEligible()}, the zero-tool class by {@link #zeroToolRunnable()}, a tool set by
     *         {@link #toolSetOf(RoleClass)} being present — and not measured otherwise
     */
    public List<CandidateValue> values() {
        var values = new ArrayList<CandidateValue>();
        values.add(value(ELIGIBLE, VerificationStages.FAULTS, workerEligible(),
                faults == null ? null : faults.code(),
                faults == null ? Map.of() : Map.of("trials", (long) faults.minimumTrials())));
        values.add(value(ZERO_TOOL, VerificationStages.CLASSES, zeroToolRunnable(), codeOf(zeroTool).orElse(null),
                Map.of()));
        values.add(value("/headless/classes/writer/tool_set", VerificationStages.CLASSES,
                toolSetOf(RoleClass.WRITER).isPresent(), codeOf(writer).orElse(null), Map.of()));
        values.add(value("/headless/classes/read_only/tool_set", VerificationStages.CLASSES,
                toolSetOf(RoleClass.READ_ONLY).isPresent(), codeOf(readOnly).orElse(null), Map.of()));
        values.add(limit());
        return List.copyOf(values);
    }

    /**
     * @param stage a stage name
     * @return whether the stage passed in this run
     */
    public boolean stagePassed(String stage) {
        return VerificationStages.PASSED.equals(stageStatuses.get(stage));
    }

    private boolean zeroToolMeasureable() {
        return zeroTool != null && zeroTool.zeroTool() && isolationMeasured();
    }

    private boolean classesPassed(@Nullable ClassesEvaluation evaluation) {
        return evaluation != null && stagePassed(VerificationStages.CLASSES) && evaluation.passed();
    }

    private boolean isolationMeasured() {
        return isolation != null && stagePassed(VerificationStages.ISOLATION) && isolation.extensionIsolation()
                && isolation.projectSettingsControl();
    }

    private static Optional<String> codeOf(@Nullable ClassesEvaluation evaluation) {
        return Optional.ofNullable(evaluation).map(ClassesEvaluation::code);
    }

    private CandidateValue value(String pointer, String stage, boolean settled, @Nullable String code,
            Map<String, Long> figures) {
        var status = stageStatuses.getOrDefault(stage, VerificationStages.NOT_RUN);
        if (VerificationStages.NOT_RUN.equals(status)) {
            return CandidateValue.builder().pointer(pointer).status(ValueStatus.DECLARED).figures(Map.of()).build();
        }
        if (!VerificationStages.PASSED.equals(status) || !settled) {
            return CandidateValue.builder().pointer(pointer).status(ValueStatus.NOT_MEASURED).code(code)
                    .figures(Map.of()).build();
        }
        return CandidateValue.builder().pointer(pointer).status(ValueStatus.MEASURED).code(code).figures(figures)
                .build();
    }

    private CandidateValue limit() {
        var status = stageStatuses.getOrDefault(VerificationStages.LIMITS, VerificationStages.NOT_RUN);
        if (VerificationStages.NOT_RUN.equals(status)) {
            return CandidateValue.builder().pointer(LIMIT).status(ValueStatus.DECLARED).figures(Map.of()).build();
        }
        if (!VerificationStages.PASSED.equals(status) || limits == null || !limits.passed()) {
            return CandidateValue.builder().pointer(LIMIT).status(ValueStatus.NOT_MEASURED).code("no_size_accepted")
                    .figures(Map.of()).build();
        }
        var limit = limits.limitChars();
        return CandidateValue.builder().pointer(LIMIT).status(ValueStatus.MEASURED).code(limits.code())
                .figures(limit.isPresent() ? Map.of("chars", (long) limit.getAsInt()) : Map.of()).build();
    }
}
