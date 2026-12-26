/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;

/**
 * The server-owned section {@code ## Unplanned Changes} (PM-IMPL-7, PM-WF-30): every path the plan changed outside
 * its declared write intents, with its provenance — the task and its deliverable, the remediation or loop-back round, or
 * a finalize commit.
 * <p>
 * The unplanned changes with their provenance exist only in the persisted references record
 * ({@link ReferencesRecord#unplannedChanges()}), which the caller reads through that record's store and codec; the
 * footprint resolver answers the realized footprint alone, and the section reads from it only whether that footprint
 * is {@code measured}. The renderer is a pure function over those values. A plan with a
 * measured footprint and no unplanned change has no section. Where the realized footprint is not measured the list is
 * still what was recorded, and the section says that it may not be all, also where nothing was recorded.
 *
 * @since 0.1
 */
@UtilityClass
public final class UnplannedChangesSection {

    /** The heading of the section. */
    public static final String HEADING = "## Unplanned Changes";

    /** The text of a provenance task whose deliverable no task record names. */
    public static final String DELIVERABLE_NOT_RECORDED = "deliverable not recorded";

    /**
     * @param tasks the task records of the plan
     * @return the deliverable of each task by its task id
     * @throws NullPointerException if the list is {@code null}
     */
    public static Map<String, String> deliverables(List<PlanTaskRecord> tasks) {
        Objects.requireNonNull(tasks, "tasks");
        var deliverables = new LinkedHashMap<String, String>();
        tasks.forEach(task -> deliverables.put(task.taskId(), task.deliverableId()));
        return Map.copyOf(deliverables);
    }

    /**
     * @param changes      the unplanned changes of the persisted references record, in its order
     * @param deliverables the deliverable of each task by its task id ({@link #deliverables(List)})
     * @param footprint    the resolution of the realized footprint; only its {@code measured} state is read
     * @return the section with each path and its provenance; omitted for a measured footprint without an unplanned
     *         change; refused when a path holds a hidden character, naming the field as
     *         {@code unplanned_changes[<index>].path}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static BodySection render(List<UnplannedChange> changes, Map<String, String> deliverables,
            FootprintResolver.Resolution footprint) {
        Objects.requireNonNull(changes, "changes");
        Objects.requireNonNull(deliverables, "deliverables");
        Objects.requireNonNull(footprint, "footprint");
        if (changes.isEmpty() && footprint.measured()) {
            return new BodySection.Omitted();
        }
        var lines = new ArrayList<String>();
        lines.add(HEADING);
        lines.add("");
        if (changes.isEmpty()) {
            lines.add("No unplanned change is recorded.");
        }
        for (var index = 0; index < changes.size(); index++) {
            var change = changes.get(index);
            var field = "unplanned_changes[%d].".formatted(index);
            var refused = BodySection.check(field + "path", change.path())
                    .or(() -> BodySection.check(field + "task_id", change.taskId()));
            if (refused.isPresent()) {
                return refused.get();
            }
            lines.add("- " + BodySection.code(change.path()) + ": " + provenance(change, deliverables));
        }
        if (!footprint.measured()) {
            var refused = BodySection.check("realized_footprint.reason", footprint.reason());
            if (refused.isPresent()) {
                return refused.get();
            }
            lines.add("");
            lines.add("The realized footprint is not measured (" + BodySection.oneLine(footprint.reason())
                    + "): the list holds what was recorded and may not be all.");
        }
        return new BodySection.Rendered(HEADING, String.join("\n", lines));
    }

    private static String provenance(UnplannedChange change, Map<String, String> deliverables) {
        return switch (change.provenance()) {
            case TASK -> {
                var taskId = change.taskId();
                if (taskId == null) {
                    yield "task not recorded";
                }
                var deliverable = deliverables.get(taskId);
                yield "task `%s`, %s".formatted(taskId,
                        deliverable == null ? DELIVERABLE_NOT_RECORDED : "deliverable `" + deliverable + "`");
            }
            case LOOP_BACK -> {
                var remediation = change.remediation();
                if (remediation != null) {
                    yield "remediation round %d of `%s`".formatted(remediation.round(),
                            remediation.remediationClass().wireName());
                }
                var round = change.loopBackIteration();
                yield round == null ? "loop-back round not recorded" : "loop-back round " + round;
            }
            case FINALIZE -> "finalize commit";
        };
    }

    /**
     * @param changes      the unplanned changes of the persisted references record, in its order
     * @param deliverables the deliverable of each task by its task id
     * @return the same content as data: per change {@code path}, {@code provenance} and, where the record holds
     *         them, {@code task_id}, {@code deliverable_id}, {@code loop_back_iteration}, and {@code remediation_class}
     *         with {@code round}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static List<Map<String, Object>> asFacts(List<UnplannedChange> changes, Map<String, String> deliverables) {
        Objects.requireNonNull(changes, "changes");
        Objects.requireNonNull(deliverables, "deliverables");
        var facts = new ArrayList<Map<String, Object>>();
        for (var change : changes) {
            var fact = new LinkedHashMap<String, Object>();
            fact.put("path", change.path());
            fact.put("provenance", change.provenance().wireName());
            var taskId = change.taskId();
            if (taskId != null) {
                fact.put("task_id", taskId);
                var deliverable = deliverables.get(taskId);
                if (deliverable != null) {
                    fact.put("deliverable_id", deliverable);
                }
            }
            var round = change.loopBackIteration();
            if (round != null) {
                fact.put("loop_back_iteration", round);
            }
            var remediation = change.remediation();
            if (remediation != null) {
                fact.put("remediation_class", remediation.remediationClass().wireName());
                fact.put("round", remediation.round());
            }
            facts.add(fact);
        }
        return List.copyOf(facts);
    }
}
