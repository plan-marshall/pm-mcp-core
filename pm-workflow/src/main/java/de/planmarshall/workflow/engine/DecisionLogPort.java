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
import java.util.List;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Event;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The port through which a re-planning appends its lines to the plan's decision log (PM-WF-17, PM-WF-19): the
 * {@code replan.trigger}, {@code replan.budget}, {@code replan.review}, {@code replan.conservative} and
 * {@code replan.prerequisite} records and the corrections of cause {@code replanned}.
 * <p>
 * The engine depends on no writer: the caller wires the port to the decision log of the plan's scope, which allocates
 * the decision id of each decided line and appends the lines as one append target of the transaction. A log takes one
 * append per transaction, and each function of a re-planning hands its lines to the port in one call, in their order.
 * The engine chains automatic states in one transaction ({@code replan.gather} and {@code replan.conservative}, a
 * submit and {@code replan.apply}, a checkpoint and the unit it enters), so one transaction can call the port more
 * than once: the implementation gathers the lines of a transaction in the order of the calls and appends them once,
 * before the commit. It never appends to the log per call.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface DecisionLogPort {

    /**
     * Appends the lines to the decision log of the transaction's scope, in their order, as one append target.
     *
     * @param transaction the open transaction of the plan's scope
     * @param lines       the lines, at least one
     */
    void append(ScopeTransaction transaction, List<Line> lines);

    /** One line of the decision log, still without the id the log allocates for a decided line. */
    sealed interface Line permits Decided, Corrected {
    }

    /**
     * A decision a re-planning took, to be appended as a {@code decided} record under the next decision id.
     *
     * @param decisionPoint the decision point, for example {@code replan.trigger}
     * @param stateId       the state that decided
     * @param subject       what was decided on: the trigger with its evidence key
     * @param decisionKind  the kind of the decision
     * @param decider       who decided
     * @param measurements  the measured values against their thresholds
     * @param options       the choices the point offers
     * @param confidence    the confidence of a role's decision; may be {@code null}
     * @param choice        the choice taken
     * @param reason        the reason code of a fallback; may be {@code null}
     * @param rationale     the rationale of a role's decision; may be {@code null}
     * @param headSha       the head the decision was taken at; may be {@code null}
     * @param at            when it was decided
     */
    @Builder
    record Decided(String decisionPoint, String stateId, Subject subject, DecisionKind decisionKind, Decider decider,
    List<Measurement> measurements, List<String> options, @Nullable Integer confidence, String choice,
    @Nullable String reason, @Nullable String rationale, @Nullable String headSha, Instant at) implements Line {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Decided {
            Objects.requireNonNull(decisionPoint, "decisionPoint");
            Objects.requireNonNull(stateId, "stateId");
            Objects.requireNonNull(subject, "subject");
            Objects.requireNonNull(decisionKind, "decisionKind");
            Objects.requireNonNull(decider, "decider");
            measurements = List.copyOf(measurements);
            options = List.copyOf(options);
            Objects.requireNonNull(choice, "choice");
            Objects.requireNonNull(at, "at");
        }

        /**
         * @param decisionId the id the log allocated
         * @return the decided record of the line, as the log's schema takes it
         * @throws IllegalArgumentException if the record breaks an invariant of the decision record
         */
        public DecisionRecord toRecord(String decisionId) {
            return DecisionRecord.builder().event(Event.DECIDED).decisionId(decisionId).decisionPoint(decisionPoint)
                    .stateId(stateId).subject(subject).decisionKind(decisionKind).decider(decider)
                    .evidence(new Evidence(null, List.of())).options(options).confidence(confidence)
                    .measurements(measurements).choice(choice).reason(reason).rationale(rationale).headSha(headSha)
                    .at(at).build();
        }
    }

    /**
     * A correction of cause {@code replanned}: the re-planning departs from a decision of the plan. It names the
     * re-planning record as its reference and carries no new choice, because a revision holds no choice among the
     * decision's options.
     *
     * @param decisionId the decision the re-planning departs from
     * @param replanId   the re-planning record
     * @param decider    who decided the re-planning
     * @param at         when the re-planning was applied
     */
    @Builder
    record Corrected(String decisionId, String replanId, Decider decider, Instant at) implements Line {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Corrected {
            Objects.requireNonNull(decisionId, "decisionId");
            Objects.requireNonNull(replanId, "replanId");
            Objects.requireNonNull(decider, "decider");
            Objects.requireNonNull(at, "at");
        }

        /**
         * @return the corrected record of the line, as the log's schema takes it
         * @throws IllegalArgumentException if the record breaks an invariant of the decision record
         */
        public DecisionRecord toRecord() {
            return DecisionRecord.builder().event(Event.CORRECTED).decisionId(decisionId).decider(decider)
                    .cause(Cause.REPLANNED).ref(replanId).at(at).build();
        }
    }

    /**
     * @param rule the rule that decided: the checkpoint or the state of the unit
     * @return the decider of a decision the server took by a rule
     */
    static Decider serverRule(String rule) {
        return Decider.builder().kind(DeciderKind.SERVER_RULE).rule(rule).build();
    }
}
