/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.workflow.classification.LaneRoute.Lane;

/**
 * The light gate's deterministic budget trigger {@code lane.budget-check} of the state {@code outline.light-gate}
 * (Phase Workflows § Light Gate: Deterministic Budget Trigger).
 * <p>
 * The check is a pure function over the affected files {@code A} of the accepted light outline and the one-hop
 * neighbours the {@link FileNeighbourSource} port resolves for each of them: {@code neighbours} is the resolved set
 * minus {@code A}. The plan escalates to {@code deep} when {@code |A| + |neighbours|} exceeds {@value #CAP} or
 * {@code |A|} exceeds {@value #BAND}, and whenever the neighbours of any file cannot be resolved, because an
 * unresolved neighbour set is never counted as empty. When several triggers hold, the recorded one is
 * {@code neighbours_indeterminate} before {@code budget_cap} before {@code budget_band}: an unresolved set leaves the
 * neighbour count unknown, and the cap is the wider measure.
 * <p>
 * The result carries {@code A}, the neighbours, both counts and the outcome, and returns the content of the
 * {@value #AUDIT_EVENT} record of {@code audit.jsonl} and of the {@value #DECISION_POINT} decision-log record. The
 * check appends neither: the caller holds the audit sink and the decision-log writer.
 *
 * @since 0.1
 */
@UtilityClass
public class LightGate {

    /** The neighbourhood cap: the plan goes {@code deep} when {@code |A| + |neighbours|} exceeds it. */
    public static final int CAP = 25;

    /** The declared-file band: the plan goes {@code deep} when {@code |A|} exceeds it. */
    public static final int BAND = 8;

    /** The name of the gate's record in {@code audit.jsonl}. */
    public static final String AUDIT_EVENT = "lane_budget";

    /** The decision point of the gate's decision-log record. */
    public static final String DECISION_POINT = "lane.budget";

    /** The server rule that decides the decision-log record. */
    public static final String SERVER_RULE = "lane.budget-check";

    /** The track a ratcheted plan is locked to. */
    public static final String TRACK_COMPLEX = "complex";

    /** The detail of the audit record that holds the affected files. */
    public static final String DETAIL_AFFECTED_FILES = "affected_files";

    /** The detail of the audit record that holds the neighbours. */
    public static final String DETAIL_NEIGHBOURS = "neighbours";

    /** The detail of the audit record that holds {@code |A|}. */
    public static final String DETAIL_AFFECTED_COUNT = "affected_count";

    /** The detail of the audit record that holds {@code |neighbours|}. */
    public static final String DETAIL_NEIGHBOUR_COUNT = "neighbour_count";

    /** The detail of the audit record that holds the lane the gate decided. */
    public static final String DETAIL_OUTCOME = "outcome";

    /** The detail of the audit record that holds the escalation trigger. */
    public static final String DETAIL_ESCALATION_TRIGGER = "escalation_trigger";

    /** The detail of the audit record that holds the unresolved files with their reasons. */
    public static final String DETAIL_UNRESOLVED = "unresolved";

    /** The trigger that sends a light plan {@code deep} in the gate. */
    public enum Trigger {

        /** {@code |A| + |neighbours|} exceeds the cap. */
        BUDGET_CAP("budget_cap"),

        /** {@code |A|} exceeds the band. */
        BUDGET_BAND("budget_band"),

        /** The neighbours of a file of {@code A} cannot be resolved. */
        NEIGHBOURS_INDETERMINATE("neighbours_indeterminate");

        private final String wireName;

        Trigger(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value of {@code escalation_trigger} */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The one-way ratchet of a failed gate: the values the engine locks for the plan (Phase Workflows § One-Way
     * Escalation).
     *
     * @param planningLane      the lane the plan is locked to, {@code deep}
     * @param track             the track the plan is locked to, {@value LightGate#TRACK_COMPLEX}
     * @param laneEscalated     {@code true}
     * @param escalationTrigger the trigger that fired
     * @since 0.1
     */
    @Builder
    public record Ratchet(Lane planningLane, String track, boolean laneEscalated, Trigger escalationTrigger) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Ratchet {
            Objects.requireNonNull(planningLane, "planningLane");
            Objects.requireNonNull(track, "track");
            Objects.requireNonNull(escalationTrigger, "escalationTrigger");
        }
    }

    /**
     * The content of the {@value LightGate#DECISION_POINT} decision-log record (Model Work § Decision Points): the
     * lane is the choice, both counts against the compiled cap and band are its evidence, and the decider is the
     * server rule {@value LightGate#SERVER_RULE}.
     *
     * @param choice         the lane the gate decided
     * @param affectedCount  {@code |A|}
     * @param neighbourCount {@code |neighbours|}; the count of the resolved neighbours when some are unresolved
     * @param cap            the compiled cap
     * @param band           the compiled band
     * @since 0.1
     */
    @Builder
    public record BudgetDecision(Lane choice, int affectedCount, int neighbourCount, int cap, int band) {

        /**
         * @throws NullPointerException if the choice is {@code null}
         */
        public BudgetDecision {
            Objects.requireNonNull(choice, "choice");
        }
    }

    /**
     * The result of the gate.
     *
     * @param affectedFiles     {@code A}: the distinct affected files of the accepted outline, sorted
     * @param neighbours        the resolved one-hop neighbours minus {@code A}, sorted
     * @param affectedCount     {@code |A|}
     * @param neighbourCount    {@code |neighbours|}
     * @param outcome           {@code light} on a pass, {@code deep} on an escalation
     * @param escalationTrigger the trigger of an escalation; {@code null} on a pass
     * @param unresolved        the files whose neighbours cannot be resolved, each with the reason, in path order
     * @since 0.1
     */
    @Builder
    public record Result(List<String> affectedFiles, List<String> neighbours, int affectedCount, int neighbourCount,
    Lane outcome, @Nullable Trigger escalationTrigger, Map<String, String> unresolved) {

        /**
         * @throws NullPointerException if a required value is {@code null}
         */
        public Result {
            affectedFiles = List.copyOf(Objects.requireNonNull(affectedFiles, "affectedFiles"));
            neighbours = List.copyOf(Objects.requireNonNull(neighbours, DETAIL_NEIGHBOURS));
            Objects.requireNonNull(outcome, DETAIL_OUTCOME);
            unresolved = Collections.unmodifiableMap(
                    new LinkedHashMap<>(Objects.requireNonNull(unresolved, DETAIL_UNRESOLVED)));
        }

        /** @return whether the plan stays light and continues to {@code outline.gate} */
        public boolean passed() {
            return outcome == Lane.LIGHT;
        }

        /** @return the ratchet of a failed gate; empty on a pass */
        public Optional<Ratchet> ratchet() {
            return Optional.ofNullable(escalationTrigger)
                    .map(trigger -> new Ratchet(Lane.DEEP, TRACK_COMPLEX, true, trigger));
        }

        /**
         * The {@value LightGate#AUDIT_EVENT} record of {@code audit.jsonl}: {@code A}, the neighbours, both counts and
         * the outcome, with the trigger and the unresolved files of an escalation.
         *
         * @return the content of the audit record the caller appends
         */
        public AuditEvent auditEvent() {
            var details = new LinkedHashMap<String, Object>();
            details.put(DETAIL_AFFECTED_FILES, affectedFiles);
            details.put(DETAIL_NEIGHBOURS, neighbours);
            details.put(DETAIL_AFFECTED_COUNT, affectedCount);
            details.put(DETAIL_NEIGHBOUR_COUNT, neighbourCount);
            details.put(DETAIL_OUTCOME, outcome.wireName());
            if (escalationTrigger != null) {
                details.put(DETAIL_ESCALATION_TRIGGER, escalationTrigger.wireName());
            }
            if (!unresolved.isEmpty()) {
                details.put(DETAIL_UNRESOLVED, unresolved);
            }
            return new AuditEvent(AUDIT_EVENT, AuditEvent.CATEGORY_TRANSITION, AuditEvent.OUTCOME_SUCCEEDED,
                    details);
        }

        /** @return the content of the {@value LightGate#DECISION_POINT} decision-log record the caller appends */
        public BudgetDecision decision() {
            return new BudgetDecision(outcome, affectedCount, neighbourCount, CAP, BAND);
        }
    }

    /**
     * Runs the budget check over the affected files of the accepted light outline.
     *
     * @param affectedFiles the paths of the {@code Affected files} of the accepted outline record, every intent
     *                      included; a path that occurs twice counts once
     * @param source        the port of the one-hop neighbours
     * @return the result of the gate
     * @throws NullPointerException if an argument, a path or an answer of the port is {@code null}
     */
    public static Result check(Collection<String> affectedFiles, FileNeighbourSource source) {
        Objects.requireNonNull(affectedFiles, "affectedFiles");
        Objects.requireNonNull(source, "source");
        var affected = new TreeSet<String>();
        for (var path : affectedFiles) {
            affected.add(Objects.requireNonNull(path, "path"));
        }
        var neighbours = new TreeSet<String>();
        var unresolved = new LinkedHashMap<String, String>();
        for (var path : affected) {
            switch (Objects.requireNonNull(source.neighbours(path), DETAIL_NEIGHBOURS)) {
                case FileNeighbourSource.Resolved(var paths) -> neighbours.addAll(paths);
                case FileNeighbourSource.Indeterminate(var reason) -> unresolved.put(path, reason);
            }
        }
        neighbours.removeAll(affected);
        var trigger = trigger(affected.size(), neighbours.size(), !unresolved.isEmpty());
        return Result.builder()
                .affectedFiles(new ArrayList<>(affected))
                .neighbours(new ArrayList<>(neighbours))
                .affectedCount(affected.size())
                .neighbourCount(neighbours.size())
                .outcome(trigger.isPresent() ? Lane.DEEP : Lane.LIGHT)
                .escalationTrigger(trigger.orElse(null))
                .unresolved(unresolved)
                .build();
    }

    private static Optional<Trigger> trigger(int affected, int neighbours, boolean indeterminate) {
        if (indeterminate) {
            return Optional.of(Trigger.NEIGHBOURS_INDETERMINATE);
        }
        if (affected + neighbours > CAP) {
            return Optional.of(Trigger.BUDGET_CAP);
        }
        if (affected > BAND) {
            return Optional.of(Trigger.BUDGET_BAND);
        }
        return Optional.empty();
    }
}
