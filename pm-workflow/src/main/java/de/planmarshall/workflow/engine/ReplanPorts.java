/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.time.Instant;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The ports a re-planning crosses (PM-WF-17), wired by the caller: the engine of re-planning writes the plan's own
 * stores (status, outline, intent record, plan tasks) in the caller's transaction and reaches everything else through
 * these.
 *
 * @param decisionLog       the plan's decision log
 * @param amendments        the amendment appender of the status
 * @param declaredFootprint the re-derive entry of the declared files
 * @param gaps              the gap records of the status
 * @param instanceVersions  the composer of the plan instance at the event {@code replan}
 * @param waitRows          the wait rows of the plan's metrics
 * @param reports           the reports to the operator, written after the commit
 * @since 0.1
 */
@Builder
public record ReplanPorts(DecisionLogPort decisionLog, AmendmentPort amendments,
DeclaredFootprintPort declaredFootprint, GapPort gaps, InstanceVersionPort instanceVersions,
PrerequisiteWaitRowPort waitRows, ReportSink reports) {

    /**
     * @throws NullPointerException if a port is {@code null}
     */
    public ReplanPorts {
        Objects.requireNonNull(decisionLog, "decisionLog");
        Objects.requireNonNull(amendments, "amendments");
        Objects.requireNonNull(declaredFootprint, "declaredFootprint");
        Objects.requireNonNull(gaps, "gaps");
        Objects.requireNonNull(instanceVersions, "instanceVersions");
        Objects.requireNonNull(waitRows, "waitRows");
        Objects.requireNonNull(reports, "reports");
    }

    /**
     * The port through which a re-planning records why a plan did not deliver all of its outline: the gap of a
     * fallback, of a decided hand-back, of an expired wait and of every deliverable a revision moved out. The
     * engine hands in the members it knows; {@link StatusGapPort} stores them as a gap record of the plan's status.
     */
    @FunctionalInterface
    public interface GapPort {

        /**
         * Records one gap in the status of the transaction's scope.
         *
         * @param transaction the open transaction of the plan's scope
         * @param gap         the gap
         */
        void write(ScopeTransaction transaction, Gap gap);
    }

    /**
     * One gap a re-planning records.
     *
     * @param cause         the cause: {@code infeasible}, {@code exhausted}, {@code decided} or
     *                      {@code deliverable_removed}
     * @param phase         the phase of the state that recorded it
     * @param stateId       the state that recorded it
     * @param replanId      the re-planning whose decision or fallback recorded it
     * @param policy        the remediation policy of a spent budget; may be {@code null}
     * @param budget        the budget spent, for example {@code prerequisite_wait}; may be {@code null}
     * @param followUpId    the follow-up a deferred deliverable moved to; may be {@code null}
     * @param deliverableId the deliverable moved out; may be {@code null}
     * @param queueTaskId   the task whose decision or end recorded it; may be {@code null}
     * @param taskReason    why that task ended lost; may be {@code null}
     * @param recordedAt    when it was recorded
     */
    @Builder
    public record Gap(String cause, String phase, String stateId, String replanId, @Nullable String policy,
    @Nullable String budget, @Nullable String followUpId, @Nullable String deliverableId,
    @Nullable String queueTaskId, @Nullable String taskReason, Instant recordedAt) {

        /** The cause of a fallback over infeasible tasks. */
        public static final String INFEASIBLE = "infeasible";

        /** The cause of a spent budget. */
        public static final String EXHAUSTED = "exhausted";

        /** The cause of a hand-back the re-planning task decided. */
        public static final String DECIDED = "decided";

        /** The cause of a deliverable a revision removed or deferred. */
        public static final String DELIVERABLE_REMOVED = "deliverable_removed";

        /** The budget of a prerequisite wait that expired or ended unmerged. */
        public static final String PREREQUISITE_WAIT = "prerequisite_wait";

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Gap {
            Objects.requireNonNull(cause, "cause");
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(stateId, "stateId");
            Objects.requireNonNull(replanId, "replanId");
            Objects.requireNonNull(recordedAt, "recordedAt");
        }
    }

    /**
     * The port through which {@code replan.apply} composes the plan instance version of the composition event
     * {@code replan}: the composition reads the units, the configuration and the facts of the plan, which are the
     * caller's, so the caller wires the composer and its store.
     */
    @FunctionalInterface
    public interface InstanceVersionPort {

        /**
         * Composes and records the instance version of the event {@code replan} inside the apply transaction.
         *
         * @param transaction the open transaction of the plan's scope
         * @param replanId    the re-planning that causes the composition
         * @return the version composed, in force from the transition that enters the unit's next state
         */
        int compose(ScopeTransaction transaction, String replanId);
    }
}
