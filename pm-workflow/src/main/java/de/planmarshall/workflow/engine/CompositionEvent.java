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

import java.util.Arrays;
import java.util.Optional;

/**
 * The closed set of events that compose a new plan instance version (PM-IMPL-5); every version has exactly one. The
 * set equals the {@code composition_event} enumeration of the header schema, in its order.
 * <p>
 * The trigger of an event decides when its version is in force: a version of a {@linkplain Trigger#SERVER server}
 * event is composed in the transaction that enters its target state and is in force for the rest of its composing
 * chain, a version of an {@linkplain Trigger#OPERATOR operator or configuration} event is in force from the next
 * transition, never mid-state. {@link #START}, version 1, is composed in the transaction that creates the plan and is
 * in force from the plan's first state. The server events are {@link #START}, {@link #OUTLINE}, {@link #PLAN},
 * {@link #REALIZED}, {@link #FALLBACK}, {@link #EMPTY_HARVEST} and {@link #REPLAN}.
 *
 * @since 0.1
 */
public enum CompositionEvent {
    /** Version 1, composed when the plan is created: both lanes open, the posture prunes applied. */
    START("start", Trigger.SERVER),
    /**
     * The lane is known and recorded in the header ({@code lane}). From this event on, the states of the other lane
     * are pruned with the reason {@code other_lane}: exactly the states reachable from the entry of the other lane and
     * not from the entry of the chosen lane, the shared states before the split at {@code init.ready} never. A
     * {@code light} version keeps the deep route, the target of its escalation, and so prunes nothing by lane; a
     * {@code deep} version holds no state of the light route.
     */
    OUTLINE("outline", Trigger.SERVER),
    /** Steps and tasks are known: provider prunes, budgets bound. */
    PLAN("plan", Trigger.SERVER),
    /**
     * The plan's change is realized: composed in the transaction that enters {@code execute.verify-sweep} after the
     * last plan task committed, and again when a loop-back or a re-planning added tasks and the last of them committed.
     * Only this event reads the realized footprint as supplied, so the prunes that read the plan's change (reason
     * {@code no_code_delta}) are evaluated here; the operator and post-run events after it carry the footprint it read.
     */
    REALIZED("realized", Trigger.SERVER),
    /** An adopted configuration or template change. */
    CONFIG_ADOPTED("config_adopted", Trigger.OPERATOR),
    /** A {@code met} waiver, a {@code raise}, or an {@code unwaive}. */
    WAIVER("waiver", Trigger.OPERATOR),
    /** The operator set or changed one of the plan's own values in {@code overrides.json}. */
    OVERRIDE("override", Trigger.OPERATOR),
    /** The post-run-only form of the {@code returned} and {@code handed_back} routes. */
    FALLBACK("fallback", Trigger.SERVER),
    /** The post-run-only form of a harvest that yielded no targets. */
    EMPTY_HARVEST("empty_harvest", Trigger.SERVER),
    /**
     * A re-planning revised the outline or the plan tasks of a running plan; it evaluates no prune that reads the
     * plan's change.
     */
    REPLAN("replan", Trigger.SERVER);

    private final String wireName;
    private final Trigger trigger;

    CompositionEvent(String wireName, Trigger trigger) {
        this.wireName = wireName;
        this.trigger = trigger;
    }

    /**
     * @return the value of {@code event} in the instance header and the composition log
     */
    public String wireName() {
        return wireName;
    }

    /**
     * Whether a version composed for the event is a post-run-only form: the plan left its run without landing.
     *
     * @return {@code true} for {@link #FALLBACK} and {@link #EMPTY_HARVEST}
     */
    public boolean postRunOnly() {
        return this == FALLBACK || this == EMPTY_HARVEST;
    }

    /**
     * @return who triggers the event, which decides from when its version is in force
     */
    public Trigger trigger() {
        return trigger;
    }

    /**
     * @param wireName the value of {@code event} as written in a header or a log line
     * @return the event of that wire name, or empty if no event has it
     */
    public static Optional<CompositionEvent> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(event -> event.wireName.equals(wireName)).findFirst();
    }

    /**
     * Who triggers a composition event; the value of {@code trigger} in the composition log.
     *
     * @since 0.1
     */
    public enum Trigger {
        /** The server, in the transaction that enters the target state: in force for the rest of that chain. */
        SERVER("server"),
        /** The operator or a configuration change: in force from the next transition. */
        OPERATOR("operator");

        private final String wireName;

        Trigger(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the value of {@code trigger} in the composition log
         */
        public String wireName() {
            return wireName;
        }
    }
}
