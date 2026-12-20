/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.List;
import java.util.Objects;
import lombok.Builder;

import de.planmarshall.core.service.NeedsOperator;

/**
 * The detail of one project for the overview's project resource (Runtime &amp; Interaction Model § The Overview
 * Resource and Its Events): its active plans, active epics, onboarding state and {@code needs_operator} summary. It is
 * derived on read from the project's stores and never stored; it lists only what is written, so a project whose plan
 * ended lists no such plan.
 *
 * @param projectId       the project id
 * @param displayName     the project's display name
 * @param onboardingState the state of the project's onboarding, or {@code n/a} where none is recorded
 * @param plans           the project's active plans, in the stable order
 * @param epics           the project's active epics, in the stable order
 * @param needsOperator   the project's {@code needs_operator} summary
 * @since 0.1
 */
@Builder
public record ProjectDetail(String projectId, String displayName, String onboardingState,
List<RunningWork.PlanEntry> plans, List<RunningWork.EpicEntry> epics, NeedsOperator.Summary needsOperator) {

    /** @throws NullPointerException if a required component is {@code null} */
    public ProjectDetail {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(onboardingState, "onboardingState");
        plans = List.copyOf(Objects.requireNonNull(plans, "plans"));
        epics = List.copyOf(Objects.requireNonNull(epics, "epics"));
        Objects.requireNonNull(needsOperator, "needsOperator");
    }

    /**
     * Derives the detail of one project from its facts and onboarding state.
     *
     * @param facts           the facts read for the project
     * @param onboardingState the onboarding state, or {@code n/a} where none is recorded
     * @param port            the in-flight landing state port
     * @return the detail
     * @throws NullPointerException if a component is {@code null}
     */
    public static ProjectDetail of(RunningWork.ProjectFacts facts, String onboardingState,
            de.planmarshall.core.spi.InFlightLandingStatePort port) {
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(onboardingState, "onboardingState");
        var work = RunningWork.list(List.of(facts), port);
        if (work.isEmpty()) {
            return new ProjectDetail(facts.projectId(), facts.displayName(), onboardingState, List.of(), List.of(),
                    facts.needsOperator());
        }
        var entry = work.getFirst();
        return new ProjectDetail(facts.projectId(), facts.displayName(), onboardingState, entry.runningPlans(),
                entry.runningEpics(), facts.needsOperator());
    }
}
