/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

import lombok.Builder;

import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.plan.PlanTime;
import de.planmarshall.workflow.plan.PlanTime.Span;
import de.planmarshall.workflow.plan.PlanTime.Split;
import de.planmarshall.workflow.plan.PlanTime.TimeSpan;

/**
 * Where the time of an epic went (Store Schemas § Where the Time Went): its own span, the time in which at least one
 * of its plans waited for the operator, and the split of every plan.
 * <p>
 * Plans of an epic run at the same time, so their times are never added up: two plans that wait for the operator in the
 * same hour cost the epic that hour once. The figure is computed from handed-in values and stored nowhere.
 *
 * @param span     the span of the epic, from its creation to its end, or to the instant of the answer while it runs
 * @param operator the time of the span in which at least one plan waited for the operator
 * @param atLeast  whether {@code operator} is a floor, because a plan was deleted and left no intervals
 * @param plans    the split of every plan that still has its records, by plan id
 * @since 0.1
 */
@Builder
public record EpicTime(Span span, Duration operator, boolean atLeast, List<PlanShare> plans) {

    /** @throws NullPointerException if a component is {@code null}; copies the plans */
    public EpicTime {
        Objects.requireNonNull(span, "span");
        Objects.requireNonNull(operator, "operator");
        plans = List.copyOf(plans);
    }

    /**
     * The time of one plan of the epic.
     *
     * @param planId the plan
     * @param total  the span of the plan
     * @param split  the split of that span
     * @since 0.1
     */
    public record PlanShare(String planId, Duration total, Split split) {

        /** @throws NullPointerException if a component is {@code null} */
        public PlanShare {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(total, "total");
            Objects.requireNonNull(split, "split");
        }
    }

    /**
     * Computes the figure.
     *
     * @param header  the epic
     * @param status  the epic's workflow status, which alone tells the end of an epic that ended without an archive (a
     *                release, an integrity abort); {@code null} where this machine holds none
     * @param plans   where the time of each plan of the epic went, by plan id, the archived plans included
     * @param deleted the plans of the epic the cleanup deleted
     * @param asOf    the instant of the answer
     * @return where the epic's time went
     */
    public static EpicTime of(EpicHeader header, @Nullable WorkflowStatus status, Map<String, PlanTime> plans,
            Set<String> deleted, Instant asOf) {
        Objects.requireNonNull(header, "header");
        Objects.requireNonNull(asOf, "asOf");
        var endedAt = endOf(header, status);
        var until = endedAt.orElse(asOf);
        var window = new TimeSpan(header.createdAt(), until.isBefore(header.createdAt()) ? header.createdAt() : until);
        var ordered = new TreeMap<>(plans);
        return EpicTime.builder()
                .span(Span.builder()
                        .startedAt(window.from())
                        .endedAt(endedAt.orElse(null))
                        .asOf(asOf)
                        .total(window.length())
                        .build())
                .operator(window.coveredBy(ordered.values().stream().flatMap(time -> time.operator().stream()).toList()))
                .atLeast(!deleted.isEmpty())
                .plans(ordered.entrySet().stream()
                        .map(plan -> new PlanShare(plan.getKey(), plan.getValue().span().total(),
                                plan.getValue().split()))
                        .toList())
                .build();
    }

    private static Optional<Instant> endOf(EpicHeader header, @Nullable WorkflowStatus status) {
        return Optional.ofNullable(header.archivedAt()).or(() -> Optional.ofNullable(status)
                .filter(current -> WorkflowStatus.TERMINAL_PHASES.contains(current.phase()))
                .map(WorkflowStatus::phaseEnteredAt));
    }
}
