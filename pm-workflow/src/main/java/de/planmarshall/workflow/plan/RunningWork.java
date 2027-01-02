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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.NeedsOperator;
import de.planmarshall.core.spi.InFlightLandingStatePort;
import de.planmarshall.core.spi.InFlightLandingStatePort.InFlightLanding;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * Running work of the enrolled projects (Runtime &amp; Interaction Model § The Overview Resource and Its Events): the
 * projects that have running work, in the one stable order, each with its running plans (phase, state, activity,
 * {@code needs_operator} and tokens so far), its running epics and the in-flight short landings of the three kinds
 * ({@code git.land-removal}, {@code git.land-unit}, {@code git.land-setup}). A project with nothing running is absent.
 * <p>
 * The order is: what needs the operator first, then the newest started by {@code created_at}; projects by
 * {@code oldestActiveAt} descending (newest oldest-active-work start first) after what needs the operator, landings by
 * {@code startedAt} descending; a null activity is refused, never defaulted to running. Nothing is stored; every value
 * is derived on read from the facts and from {@link InFlightLandingStatePort}.
 *
 * @since 0.1
 */
public final class RunningWork {

    private static final String NEEDS_OPERATOR = "needsOperator";

    /**
     * What is read for one plan.
     *
     * @param planId         the plan id
     * @param title          the plan's title
     * @param phase          the plan's phase
     * @param state          the plan's state
     * @param activity       the plan's activity; never {@code null} for a running plan
     * @param needsOperator  the plan's {@code needs_operator} summary
     * @param tokens         the plan's tokens so far
     * @param createdAt      when the plan was created
     * @param phaseEnteredAt when the plan entered its current phase
     * @param now            where the plan stands, from {@link PlanTime#nowOf}; {@code null} for a plan that ended
     * @since 0.1
     */
    @Builder
    public record PlanFacts(String planId, String title, String phase, String state,
    WorkflowStatus.Activity activity, NeedsOperator.Summary needsOperator, PlanTokens tokens,
    Instant createdAt, Instant phaseEnteredAt, PlanTime.@Nullable Now now) {

        /** @throws NullPointerException if a required component is {@code null} */
        public PlanFacts {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(activity, "activity");
            Objects.requireNonNull(needsOperator, NEEDS_OPERATOR);
            Objects.requireNonNull(tokens, "tokens");
            Objects.requireNonNull(createdAt, "createdAt");
            Objects.requireNonNull(phaseEnteredAt, "phaseEnteredAt");
        }

        /** @return whether the plan is still running (not in a terminal phase) */
        public boolean running() {
            return !WorkflowStatus.TERMINAL_PHASES.contains(phase);
        }
    }

    /**
     * What is read for one epic.
     *
     * @param epicId        the epic id
     * @param title         the epic's title
     * @param createdAt     when the epic was created
     * @param needsOperator the epic's {@code needs_operator} summary
     * @param runningPlans  how many of its plans run
     * @param stagedPlans   how many of its plans are staged
     * @since 0.1
     */
    @Builder
    public record EpicFacts(String epicId, String title, Instant createdAt, NeedsOperator.Summary needsOperator,
    int runningPlans, int stagedPlans) {

        /** @throws NullPointerException if a required component is {@code null} */
        public EpicFacts {
            Objects.requireNonNull(epicId, "epicId");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(createdAt, "createdAt");
            Objects.requireNonNull(needsOperator, NEEDS_OPERATOR);
        }
    }

    /**
     * The facts read for one enrolled project.
     *
     * @param projectId     the project id
     * @param displayName   the project's display name
     * @param plans         the project's active plans
     * @param epics         the project's active epics
     * @param needsOperator the project's {@code needs_operator} summary
     * @since 0.1
     */
    @Builder
    public record ProjectFacts(String projectId, String displayName, List<PlanFacts> plans,
    List<EpicFacts> epics, NeedsOperator.Summary needsOperator) {

        /** @throws NullPointerException if a required component is {@code null} */
        public ProjectFacts {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(displayName, "displayName");
            plans = List.copyOf(Objects.requireNonNull(plans, "plans"));
            epics = List.copyOf(Objects.requireNonNull(epics, "epics"));
            Objects.requireNonNull(needsOperator, NEEDS_OPERATOR);
        }
    }

    /**
     * One running plan of the overview.
     *
     * @param planId         the plan id
     * @param title          the plan's title
     * @param phase          the plan's phase
     * @param state          the plan's state
     * @param activity       the plan's activity
     * @param needsOperator  the plan's {@code needs_operator} summary
     * @param tokens         the plan's tokens so far
     * @param createdAt      when the plan was created
     * @param phaseEnteredAt when the plan entered its current phase
     * @param stateEnteredAt when the plan entered its current state; {@code null} when its history does not name it
     * @param unmeasured     whether the plan waits for something no writer recorded, which tells it apart from one that
     *                       works
     * @param firstWait      the plan's first open wait; {@code null} while nothing waits, and while the plan waits
     *                       {@code unmeasured}
     * @since 0.1
     */
    @Builder
    public record PlanEntry(String planId, String title, String phase, String state,
    WorkflowStatus.Activity activity, NeedsOperator.Summary needsOperator, PlanTokens tokens, Instant createdAt,
    Instant phaseEnteredAt, @Nullable Instant stateEnteredAt, boolean unmeasured,
    PlanTime.@Nullable OpenWait firstWait) {
    }

    /**
     * One running epic of the overview.
     *
     * @param epicId        the epic id
     * @param title         the epic's title
     * @param createdAt     when the epic was created
     * @param needsOperator the epic's {@code needs_operator} summary
     * @param runningPlans  how many of its plans run
     * @param stagedPlans   how many of its plans are staged
     * @since 0.1
     */
    @Builder
    public record EpicEntry(String epicId, String title, Instant createdAt, NeedsOperator.Summary needsOperator,
    int runningPlans, int stagedPlans) {
    }

    /**
     * One project with running work.
     *
     * @param projectId         the project id
     * @param displayName       the project's display name
     * @param runningPlans      its running plans, in the stable order
     * @param runningEpics      its running epics, in the stable order
     * @param inFlightLandings  its in-flight short landings, in the stable order
     * @param needsOperator     the project's {@code needs_operator} summary
     * @param oldestActiveAt    the start of its oldest active work
     * @since 0.1
     */
    @Builder
    public record ProjectEntry(String projectId, String displayName, List<PlanEntry> runningPlans,
    List<EpicEntry> runningEpics, List<InFlightLanding> inFlightLandings, NeedsOperator.Summary needsOperator,
    Instant oldestActiveAt) {
    }

    private RunningWork() {
    }

    /** The reason code of a read of the in-flight landing port that failed. */
    public static final String PORT_UNREADABLE = "in_flight_landing_unreadable";

    /** The port read that failed, carrying the closed reason code and the port's failure as cause. */
    public static final class PortRefused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        PortRefused(RuntimeException cause) {
            super(PORT_UNREADABLE, cause);
        }

        /** @return the closed reason code {@value #PORT_UNREADABLE} */
        public String reasonCode() {
            return PORT_UNREADABLE;
        }
    }

    /**
     * @param projects the facts read for the enrolled projects
     * @param port     the in-flight landing state port the short landings are read from
     * @return the projects with running work, in the stable order
     * @throws PortRefused             if the port read fails
     * @throws NullPointerException    if the list, the port or an entry is {@code null}
     */
    public static List<ProjectEntry> list(List<ProjectFacts> projects, InFlightLandingStatePort port) {
        Objects.requireNonNull(projects, "projects");
        Objects.requireNonNull(port, "port");
        List<InFlightLanding> inFlight;
        try {
            inFlight = List.copyOf(port.inFlight());
        }
        // cui-rewrite:disable InvalidExceptionUsageRecipe
        catch (RuntimeException failure) {
            throw new PortRefused(failure);
        }
        var entries = new ArrayList<ProjectEntry>();
        for (var facts : projects) {
            Objects.requireNonNull(facts, "projects[]");
            var plans = activePlans(facts);
            var epics = activeEpics(facts);
            var landings = inFlight.stream()
                    .filter(landing -> landing.projectId().equals(facts.projectId()))
                    .sorted(Comparator.comparing(InFlightLanding::startedAt, Comparator.reverseOrder())
                            .thenComparing(InFlightLanding::kind)
                            .thenComparing(InFlightLanding::state)
                            .thenComparing(InFlightLanding::landingId))
                    .toList();
            if (plans.isEmpty() && epics.isEmpty() && landings.isEmpty()) {
                continue;
            }
            var oldest = oldestActiveAt(plans, epics, landings);
            entries.add(ProjectEntry.builder()
                    .projectId(facts.projectId())
                    .displayName(facts.displayName())
                    .runningPlans(plans)
                    .runningEpics(epics)
                    .inFlightLandings(landings)
                    .needsOperator(facts.needsOperator())
                    .oldestActiveAt(oldest)
                    .build());
        }
        entries.sort(Comparator.comparing((ProjectEntry entry) -> entry.needsOperator().empty())
                .thenComparing(ProjectEntry::oldestActiveAt, Comparator.reverseOrder())
                .thenComparing(ProjectEntry::projectId));
        return List.copyOf(entries);
    }

    static List<PlanEntry> activePlans(ProjectFacts facts) {
        return facts.plans().stream()
                .filter(PlanFacts::running)
                .sorted(Comparator.comparing((PlanFacts plan) -> plan.needsOperator().empty())
                        .thenComparing(PlanFacts::createdAt, Comparator.reverseOrder())
                        .thenComparing(PlanFacts::planId))
                .map(RunningWork::planEntry)
                .toList();
    }

    static List<EpicEntry> activeEpics(ProjectFacts facts) {
        return facts.epics().stream()
                .sorted(Comparator.comparing((EpicFacts epic) -> epic.needsOperator().empty())
                        .thenComparing(EpicFacts::createdAt, Comparator.reverseOrder())
                        .thenComparing(EpicFacts::epicId))
                .map(RunningWork::epicEntry)
                .toList();
    }

    private static PlanEntry planEntry(PlanFacts plan) {
        var now = Optional.ofNullable(plan.now());
        return PlanEntry.builder()
                .planId(plan.planId())
                .title(plan.title())
                .phase(plan.phase())
                .state(plan.state())
                .activity(plan.activity())
                .needsOperator(plan.needsOperator())
                .tokens(plan.tokens())
                .createdAt(plan.createdAt())
                .phaseEnteredAt(plan.phaseEnteredAt())
                .stateEnteredAt(now.flatMap(PlanTime.Now::entered).orElse(null))
                .unmeasured(now.map(PlanTime.Now::unmeasured).orElse(false))
                .firstWait(now.flatMap(PlanTime.Now::firstWait).orElse(null))
                .build();
    }

    private static EpicEntry epicEntry(EpicFacts epic) {
        return EpicEntry.builder()
                .epicId(epic.epicId())
                .title(epic.title())
                .createdAt(epic.createdAt())
                .needsOperator(epic.needsOperator())
                .runningPlans(epic.runningPlans())
                .stagedPlans(epic.stagedPlans())
                .build();
    }

    private static Instant oldestActiveAt(List<PlanEntry> plans, List<EpicEntry> epics,
            List<InFlightLanding> landings) {
        var instants = new LinkedHashSet<Instant>();
        plans.forEach(plan -> instants.add(plan.createdAt()));
        epics.forEach(epic -> instants.add(epic.createdAt()));
        landings.forEach(landing -> instants.add(landing.startedAt()));
        return instants.stream().min(Comparator.naturalOrder()).orElse(Instant.EPOCH);
    }
}
