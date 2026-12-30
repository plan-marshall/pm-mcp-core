/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.FinalizePipelineValidator;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.plan.PlanInstanceHeader;

/**
 * The finalize steps as the quality report sees them (PM-WF-30, Phase Workflows § Quality Chain): in their order, with
 * the step of the report as the end of the window it measures.
 *
 * @param roster the registered steps in their order
 */
record ReportWindow(List<FinalizeStepDescriptor> roster) {

    /** The step that computes the report. */
    static final String REPORT_STEP = "default:plan-retrospective";

    /**
     * @throws IllegalArgumentException if the step of the report is not registered
     */
    ReportWindow {
        roster = roster.stream().sorted(Comparator.comparingInt(FinalizeStepDescriptor::order)).toList();
        if (roster.stream().noneMatch(step -> REPORT_STEP.equals(step.name()))) {
            throw new IllegalArgumentException("The step of the report is not registered: " + REPORT_STEP);
        }
    }

    /** The steps that file findings, derived from what they declare. */
    List<FinalizeStepDescriptor> filing() {
        var names = FinalizePipelineValidator.findingSources(roster);
        return roster.stream().filter(step -> names.contains(step.name())).toList();
    }

    /** Whether a step runs with the report or after it. */
    boolean isOutside(FinalizeStepDescriptor step) {
        return roster.stream().filter(each -> REPORT_STEP.equals(each.name()))
                .anyMatch(report -> step.order() >= report.order());
    }

    /**
     * The records of a plan as far as they lie in the window. The archive of a landed plan also holds what came after
     * the report: the usage of its own step and the later ones, and what those found. The report of the plan did not
     * have them, so that of a corpus leaves them out.
     */
    QualityInputs inside(QualityInputs inputs) {
        var until = current(REPORT_STEP, inputs).map(Firing::firedAt)
                .filter(at -> at.isBefore(inputs.measuredUntil())).orElse(inputs.measuredUntil());
        var tasks = roster.stream().filter(this::isOutside)
                .map(step -> inputs.steps().orElse(Map.of()).get(step.name())).filter(Objects::nonNull)
                .flatMap(step -> step.firings().stream()).flatMap(firing -> firing.queueTaskIds().stream())
                .collect(Collectors.toSet());
        return inputs.toBuilder().measuredUntil(until)
                .findings(inputs.findings().map(findings -> findings.stream()
                        .filter(finding -> !finding.createdAt().isAfter(until))
                        .filter(finding -> finding.queueTaskId() == null || !tasks.contains(finding.queueTaskId()))
                        .toList()))
                .usage(new QualityInputs.Usage(inputs.usage().rows().map(rows -> rows.stream()
                                .filter(row -> !row.recordedAt().isAfter(until))
                                .filter(row -> row.queueTaskId() == null || !tasks.contains(row.queueTaskId())).toList()),
                        inputs.usage().reEntered())).build();
    }

    /** Whether a step runs before every one that files the findings of a review. */
    boolean isBeforeReview(FinalizeStepDescriptor step) {
        return roster.stream().filter(each -> each.filesFindings().contains(FindingSourceKind.REVIEW.wireName()))
                .allMatch(review -> step.order() < review.order());
    }

    private static Optional<Firing> current(String step, QualityInputs inputs) {
        return Optional.ofNullable(inputs.steps().orElse(Map.of()).get(step)).flatMap(StepRecord::currentFiring);
    }

    /** The steps whose usage the report cannot hold: its own and those after it, as far as the plan has them. */
    List<String> outside(QualityInputs inputs) {
        var headers = inputs.instances().orElse(List.of());
        var admitted = headers.isEmpty() ? roster.stream().map(FinalizeStepDescriptor::name).toList()
                : headers.getLast().steps().phase6();
        return roster.stream().filter(this::isOutside).map(FinalizeStepDescriptor::name)
                .filter(name -> REPORT_STEP.equals(name) || admitted.contains(name)).toList();
    }

    /**
     * The version of the plan instance that was in force when a step that did not run would have: the one of the next
     * step that did, or the last one. The plan has an instance.
     */
    PlanInstanceHeader inForce(FinalizeStepDescriptor step, QualityInputs inputs) {
        var next = roster.stream().filter(other -> other.order() > step.order())
                .map(other -> current(other.name(), inputs)).flatMap(Optional::stream).map(Firing::firedAt)
                .findFirst();
        var headers = inputs.instances().orElse(List.of());
        return next.map(at -> before(headers, at)).orElse(headers.getLast());
    }

    private static PlanInstanceHeader before(List<PlanInstanceHeader> headers, Instant at) {
        return headers.reversed().stream().filter(header -> !header.composedAt().isAfter(at)).findFirst()
                .orElse(headers.getFirst());
    }
}
