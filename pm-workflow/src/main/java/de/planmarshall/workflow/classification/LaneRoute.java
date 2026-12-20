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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.AuditEvent;

/**
 * The route of the initial planning-lane router (Phase Workflows § Initial Planning-Lane Router): every signal the
 * router evaluated with its value and whether it fired, the team's minimum lane, and the lane the plan starts on.
 * <p>
 * The record is the content of the {@code lane_route} record in {@code audit.jsonl} ({@link #auditEvent()}), written
 * through the {@code AuditSink} port by the caller in {@code init.classify}. The {@code pm-workflow} classification
 * package holds the router and reads no store: the request texts, the source kinds, the recipe key, the effective
 * compatibility and the minimum lane arrive as values.
 *
 * @param signals       the three signals {@code S1}, {@code S4} and {@code S5}, in that order
 * @param minimumLane   the team's minimum lane
 * @param lane          the lane the router decided
 * @since 0.1
 */
public record LaneRoute(List<Signal> signals, Lane minimumLane, Lane lane) {

    /** The name of the {@code lane_route} record in {@code audit.jsonl}. */
    public static final String AUDIT_EVENT = "lane_route";

    /** The detail of the audit record that names the minimum lane. */
    public static final String DETAIL_MINIMUM_LANE = "minimum_lane";

    /** The detail of the audit record that names the decided lane. */
    public static final String DETAIL_LANE = "lane";

    /** The suffix of the detail key that names whether one signal fired. */
    public static final String FIRED_SUFFIX = "_fired";

    /**
     * The planning lane the router decides or the team sets as its minimum (Phase Workflows § Planning Lanes).
     *
     * @since 0.1
     */
    public enum Lane {

        /** The collapsed light lane. */
        LIGHT("light"),

        /** The full deep lane. */
        DEEP("deep");

        private final String wireName;

        Lane(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the lane on the wire and in the status metadata */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The three signals of the initial router (Phase Workflows § Initial Planning-Lane Router).
     *
     * @since 0.1
     */
    public enum SignalName {

        /** The source signal: no source is pre-specified and the request is not concrete. */
        S1_SOURCE("S1"),

        /** The compatibility signal: the effective compatibility is {@code breaking}. */
        S4_COMPATIBILITY("S4"),

        /** The concreteness signal: the request is not concrete. */
        S5_CONCRETENESS("S5");

        private final String wireName;

        SignalName(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the signal in the audit record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One evaluated signal.
     *
     * @param name  the signal
     * @param value the value the signal read
     * @param fired whether the signal fired
     * @since 0.1
     */
    public record Signal(SignalName name, String value, boolean fired) {

        /**
         * @throws NullPointerException     if the name or the value is {@code null}
         * @throws IllegalArgumentException if the value is blank
         */
        public Signal {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
            if (value.isBlank()) {
                throw new IllegalArgumentException("'signal.value' must not be blank");
            }
        }

        /**
         * @return the detail key that holds the signal's value in the audit record
         */
        public String valueDetail() {
            return name.wireName();
        }

        /**
         * @return the detail key that holds whether the signal fired in the audit record
         */
        public String firedDetail() {
            return name.wireName() + FIRED_SUFFIX;
        }
    }

    /**
     * @throws NullPointerException     if a component or a signal is {@code null}
     * @throws IllegalArgumentException if the signal list does not hold every signal once
     */
    public LaneRoute {
        signals = List.copyOf(Objects.requireNonNull(signals, "signals"));
        if (signals.size() != SignalName.values().length) {
            throw new IllegalArgumentException("'signals' holds every signal exactly once");
        }
        for (var index = 0; index < signals.size(); index++) {
            if (signals.get(index).name() != SignalName.values()[index]) {
                throw new IllegalArgumentException("'signals' keeps the specification order S1, S4, S5");
            }
        }
        Objects.requireNonNull(minimumLane, "minimumLane");
        Objects.requireNonNull(lane, "lane");
    }

    /**
     * The {@code lane_route} record in {@code audit.jsonl}: a transition record with outcome {@code succeeded}, the
     * details of every signal with its value and whether it fired, beside the minimum lane and the decided lane.
     *
     * @return the audit record the router hands to the {@code AuditSink}
     */
    public AuditEvent auditEvent() {
        var details = new LinkedHashMap<String, Object>();
        for (var signal : signals) {
            details.put(signal.valueDetail(), signal.value());
            details.put(signal.firedDetail(), signal.fired());
        }
        details.put(DETAIL_MINIMUM_LANE, minimumLane.wireName());
        details.put(DETAIL_LANE, lane.wireName());
        return new AuditEvent(AUDIT_EVENT, AuditEvent.CATEGORY_TRANSITION, AuditEvent.OUTCOME_SUCCEEDED, details);
    }
}
