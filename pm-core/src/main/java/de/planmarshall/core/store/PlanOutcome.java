/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;
import java.util.Optional;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * The closed plan outcome of the status document {@code mcp/status.json} (PM-WF-23; State Catalogue § Plan Terminal
 * States, § Cancelling and Abandoning Archive; Store Schemas § Workflow State Store {@code outcome}).
 * <p>
 * The outcome is set exactly once the plan is in a terminal phase, and the phase follows the kind of end: the plan that
 * ran to its end ({@link #MERGED}, {@link #HANDED_BACK}, {@link #RETURNED}, {@link #NO_CHANGE}) is {@code completed},
 * the plan that ended early through {@code plan.aborted} ({@link #CANCELLED}, {@link #ABANDONED}, {@link #RELEASED},
 * {@link #ABORTED}) is {@code aborted}. The status schema states eight values and no reason member for a plan: the
 * operator's reason of an end travels in the act's audit record and in its report, never in {@code terminal_reason},
 * which is the epic's alone.
 * <p>
 * {@link #classify(WorkflowStatus)} is the one classification of an end, read from the plan's activity and its pending
 * condition: a running, pausing, waiting or held plan is cancelled, a paused one is abandoned, and a plan held by an
 * integrity hold is aborted. The operator's cancel and abandon are one end, named by the state the plan was in; the
 * classification keeps no table of its own, so the end act and the cancel of an integrity hold ask it alike.
 *
 * @since 0.1
 */
@Getter
@Accessors(fluent = true)
public enum PlanOutcome {

    /** The plan's work landed. */
    MERGED("merged", Kind.COMPLETED),

    /** The plan handed its work back as an open pull request, a branch or local files. */
    HANDED_BACK("handed_back", Kind.COMPLETED),

    /** Only the planning result exists. */
    RETURNED("returned", Kind.COMPLETED),

    /** A recipe's plan found nothing to change. */
    NO_CHANGE("no_change", Kind.COMPLETED),

    /** The operator cancelled the plan. */
    CANCELLED("cancelled", Kind.ABORTED),

    /** The operator abandoned the paused plan. */
    ABANDONED("abandoned", Kind.ABORTED),

    /** The release of the plan's project ended the plan. */
    RELEASED("released", Kind.ABORTED),

    /** The integrity resolution aborted the plan. */
    ABORTED("aborted", Kind.ABORTED);

    /** The condition kind of an integrity breach, the one hold whose end is the abort. */
    static final String INTEGRITY_BREACH = "integrity_breach";

    private final String wireName;
    private final Kind kind;

    PlanOutcome(String wireName, Kind kind) {
        this.wireName = wireName;
        this.kind = kind;
    }

    /**
     * @return the phase value the status carries beside this outcome: {@code completed} or {@code aborted}
     */
    public String phase() {
        return kind.phase();
    }

    /**
     * @param wireName the value of the status's {@code outcome} member
     * @return the outcome of that name; empty for a value the closed list does not admit
     */
    public static Optional<PlanOutcome> of(String wireName) {
        Objects.requireNonNull(wireName, "wireName");
        for (var outcome : values()) {
            if (outcome.wireName.equals(wireName)) {
                return Optional.of(outcome);
            }
        }
        return Optional.empty();
    }

    /**
     * The classification of an end the operator chooses or an integrity hold cancels: the activity of the plan decides
     * between cancelled and abandoned, its pending condition between those and the abort. A terminal plan has no end to
     * classify and is refused, so a caller that forgot its own ended check never classifies one.
     *
     * @param status the status of the plan to end
     * @return {@link #CANCELLED}, {@link #ABANDONED} or {@link #ABORTED}
     * @throws NullPointerException     if the status is {@code null}
     * @throws IllegalArgumentException if the plan has ended already
     */
    public static PlanOutcome classify(WorkflowStatus status) {
        Objects.requireNonNull(status, "status");
        if (status.condition().filter(condition -> INTEGRITY_BREACH.equals(condition.kind())).isPresent()) {
            return ABORTED;
        }
        var activity = status.activity().orElseThrow(() -> new IllegalArgumentException(
                "The plan %s has ended, so no end is classified for it".formatted(status.scopeId())));
        return activity == WorkflowStatus.Activity.PAUSED ? ABANDONED : CANCELLED;
    }

    /**
     * The kind of end an outcome names, and with it the phase value the status carries.
     *
     * @since 0.1
     */
    public enum Kind {

        /** A plan that ran to its end; the phase is {@code completed}. */
        COMPLETED("completed"),

        /** A plan that ended early through {@code plan.aborted}; the phase is {@code aborted}. */
        ABORTED("aborted");

        private final String phase;

        Kind(String phase) {
            this.phase = phase;
        }

        /** @return the phase value the status carries for this kind of end */
        public String phase() {
            return phase;
        }
    }
}
