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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The unread reports of a project, newest first and grouped by project, then by epic, then by plan, with the count of
 * the unread reports (PM-WF-21, Runtime &amp; Interaction Model § Reports to the Operator).
 * <p>
 * The grouping is this view's; the journal contributes only {@code Fold.unread()}, the reports in the order their
 * {@code report} events were appended. The list sorts them newest first by {@code created_at}, the instant the
 * reported thing happened, and by the identity where two reports share that instant, so a page is stable between two
 * reads of the same journal.
 * <p>
 * A level a report does not name is one group with a {@code null} id: a report of the project names no epic and no
 * plan, and an epic's report names no plan. The groups are ordered by their id, the unnamed group first.
 *
 * @param unreadCount the number of unread reports the list holds
 * @param projects    the projects, each with its reports
 * @since 0.1
 */
@Builder
public record ReportList(int unreadCount, List<ProjectReports> projects) {

    /** The order of the group ids: the unnamed level first, then the ids in their natural order. */
    private static final Comparator<String> GROUP_ORDER = Comparator.nullsFirst(Comparator.naturalOrder());

    /** The order of two reports: newest first, and by the identity where the instants are equal. */
    private static final Comparator<ReportLinks> NEWEST_FIRST = Comparator
            .comparing((ReportLinks links) -> links.report().createdAt())
            .thenComparing(ReportLinks::reportId)
            .reversed();

    /**
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the count is negative
     */
    public ReportList {
        Objects.requireNonNull(projects, "projects");
        if (unreadCount < 0) {
            throw new IllegalArgumentException("A count of unread reports is not negative");
        }
        projects = List.copyOf(projects);
    }

    /**
     * @param reports the unread reports, in any order
     * @return the list, newest first and grouped by project, epic and plan, with its count
     */
    public static ReportList of(List<ReportLinks> reports) {
        Objects.requireNonNull(reports, "reports");
        var sorted = new ArrayList<>(reports);
        sorted.sort(NEWEST_FIRST);
        var projects = new ArrayList<ProjectReports>();
        groupedBy(sorted, links -> links.report().from().projectId()).forEach(
                (projectId, projectLinks) -> projects.add(new ProjectReports(projectId, epicsOf(projectLinks))));
        return new ReportList(sorted.size(), projects);
    }

    /** @return the epics of one project's reports, each with its plans, newest first */
    private static List<EpicReports> epicsOf(List<ReportLinks> projectLinks) {
        var epics = new ArrayList<EpicReports>();
        groupedBy(projectLinks, links -> links.report().from().epicId()).forEach(
                (epicId, epicLinks) -> epics.add(new EpicReports(epicId, plansOf(epicLinks))));
        return epics;
    }

    /** @return the plans of one epic's reports, each with its reports, newest first */
    private static List<PlanReports> plansOf(List<ReportLinks> epicLinks) {
        var plans = new ArrayList<PlanReports>();
        groupedBy(epicLinks, links -> links.report().from().planId()).forEach(
                (planId, planLinks) -> plans.add(new PlanReports(planId, planLinks)));
        return plans;
    }

    /** @return the reports grouped by one level's id, the groups in the group order, each list in input order */
    private static Map<String, List<ReportLinks>> groupedBy(List<ReportLinks> reports,
            Function<ReportLinks, String> dimension) {
        var groups = new TreeMap<String, List<ReportLinks>>(GROUP_ORDER);
        for (var links : reports) {
            groups.computeIfAbsent(dimension.apply(links), id -> new ArrayList<>()).add(links);
        }
        return groups;
    }

    /** @return every report of the list, in the order of the groups */
    public List<ReportLinks> reports() {
        var all = new ArrayList<ReportLinks>();
        projects.forEach(project -> project.epics().forEach(epic -> epic.plans().forEach(plan -> all.addAll(
                plan.reports()))));
        return List.copyOf(all);
    }

    /**
     * One project's reports.
     *
     * @param projectId the project; {@code null} for a report of the machine itself
     * @param epics     the project's epics, each with its plans
     * @since 0.1
     */
    @Builder
    public record ProjectReports(@Nullable String projectId, List<EpicReports> epics) {

        /** @throws NullPointerException if the epics are {@code null} */
        public ProjectReports {
            epics = List.copyOf(Objects.requireNonNull(epics, "epics"));
        }
    }

    /**
     * One epic's reports.
     *
     * @param epicId the epic; {@code null} for a report of the project itself
     * @param plans  the epic's plans, each with its reports
     * @since 0.1
     */
    @Builder
    public record EpicReports(@Nullable String epicId, List<PlanReports> plans) {

        /** @throws NullPointerException if the plans are {@code null} */
        public EpicReports {
            plans = List.copyOf(Objects.requireNonNull(plans, "plans"));
        }
    }

    /**
     * One plan's reports.
     *
     * @param planId  the plan; {@code null} for a report of the project or of its epic
     * @param reports the plan's reports, newest first
     * @since 0.1
     */
    @Builder
    public record PlanReports(@Nullable String planId, List<ReportLinks> reports) {

        /** @throws NullPointerException if the reports are {@code null} */
        public PlanReports {
            reports = List.copyOf(Objects.requireNonNull(reports, "reports"));
        }
    }
}
