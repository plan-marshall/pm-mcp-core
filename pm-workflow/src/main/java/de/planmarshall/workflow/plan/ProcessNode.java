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
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.UnitOrigin;

/**
 * One node of a plan's process tree (Runtime &amp; Interaction Model § The Plan's Process as a Structure): a state of
 * the plan unit, a phase sub-workflow, a called sub-workflow, or a state inside one of them, with its path-derived
 * {@code node_id}, derived state and the runs the plan's history records.
 *
 * @param nodeId            the path of state ids from the plan unit
 * @param kind              whether the node is a phase, a sub-workflow or a state
 * @param unit              the workflow unit whose state this node is
 * @param unitLevel         the level the unit came from in the instance header
 * @param stateKind         the kind of the state when {@link #kind()} is {@link Kind#STATE}; {@code null} otherwise
 * @param state             the derived state
 * @param outcome           the outcome the node settled or failed with; {@code null} when it has none
 * @param reason            the prune reason of a {@code not_in_plan} node; {@code null} otherwise
 * @param runCount          how often the node was entered
 * @param currentRun        the 1-based run the plan is in, or {@code 0} when the plan is not in it
 * @param firstEnteredAt    the first entry instant; {@code null} when never entered
 * @param lastEnteredAt     the last entry instant; {@code null} when never entered
 * @param firstExitedAt     the first exit instant; {@code null} when never exited
 * @param lastExitedAt      the last exit instant; {@code null} when never exited
 * @param jobId             the job bound to a leaf job state; {@code null} when none is bound
 * @param tasks             the tasks of a leaf, each with its activity link, in order
 * @param children          the nodes below this node, in declaration order
 * @since 0.1
 */
@Builder
public record ProcessNode(String nodeId, Kind kind, String unit, UnitLevel unitLevel, @Nullable String stateKind,
        PlanProcessStates.State state, @Nullable String outcome, @Nullable String reason, int runCount,
        int currentRun, @Nullable Instant firstEnteredAt, @Nullable Instant lastEnteredAt,
        @Nullable Instant firstExitedAt, @Nullable Instant lastExitedAt, @Nullable String jobId,
        List<ActivityLink> tasks, List<ProcessNode> children) {

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the node id or unit is blank or the run counts are negative
     */
    public ProcessNode {
        Objects.requireNonNull(nodeId, "nodeId");
        if (nodeId.isBlank()) {
            throw new IllegalArgumentException("a node id must not be blank");
        }
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(unit, "unit");
        if (unit.isBlank()) {
            throw new IllegalArgumentException("a node unit must not be blank");
        }
        Objects.requireNonNull(unitLevel, "unitLevel");
        Objects.requireNonNull(state, "state");
        if (runCount < 0 || currentRun < 0) {
            throw new IllegalArgumentException("run counts must not be negative");
        }
        tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
        children = List.copyOf(Objects.requireNonNull(children, "children"));
    }

    /** The kind of a node of the process tree. */
    public enum Kind {

        /** A call of a phase sub-workflow. */
        PHASE("phase"),

        /** A call of another sub-workflow. */
        SUB_WORKFLOW("sub_workflow"),

        /** A state of a unit. */
        STATE("state");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value of the node kind in a representation */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the closed set
         * @return the kind of that value; empty if no kind has it
         */
        public static Optional<Kind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The level a workflow unit came from in the instance header (PM-IMPL-5; {@link UnitOrigin}): the project's copy,
     * the machine's copy or the compiled default.
     *
     * @since 0.1
     */
    public enum UnitLevel {

        /** The project's copy. */
        PROJECT("project"),

        /** The machine's copy. */
        MACHINE("machine"),

        /** The compiled default. */
        COMPILED("compiled");

        private final String wireName;

        UnitLevel(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value of the level in a representation */
        public String wireName() {
            return wireName;
        }

        /**
         * @param origin the origin the instance header records for the unit
         * @return the level of that origin
         */
        public static UnitLevel ofOrigin(UnitOrigin origin) {
            return switch (Objects.requireNonNull(origin, "origin")) {
                case PROJECT -> PROJECT;
                case MACHINE -> MACHINE;
                case DEFAULT -> COMPILED;
            };
        }

        /**
         * @param wireName a value of the closed set
         * @return the level of that value; empty if no level has it
         */
        public static Optional<UnitLevel> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(level -> level.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The activity link of one queue task of a leaf.
     *
     * @param queueTaskId the task
     * @param link        the URI of its activity
     * @since 0.1
     */
    public record ActivityLink(String queueTaskId, String link) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the task id is blank
         */
        public ActivityLink {
            Objects.requireNonNull(queueTaskId, "queueTaskId");
            Objects.requireNonNull(link, "link");
            if (queueTaskId.isBlank()) {
                throw new IllegalArgumentException("an activity link names its task");
            }
        }
    }
}
