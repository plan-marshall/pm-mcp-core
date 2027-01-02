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

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.spi.HoldIntervals.HoldInterval;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.plan.TimePieces.Interval;

/**
 * Where the time of a plan went (Store Schemas § Where the Time Went): its span, split into the groups of
 * {@link TimeGroup}, with the seconds of every wait reason, the split of every phase, and for a running plan its state and
 * its open waits.
 * <p>
 * Each instant of the span counts once, in the first group that covers it, so the groups and the unmeasured part add up
 * to the span to the millisecond. Time in a wait nobody recorded is {@linkplain Unmeasured unmeasured} and never the
 * runtime's. The answer is computed from handed-in values each time it is asked for and is stored nowhere.
 *
 * @param span     the span of the plan
 * @param now      where a running plan stands; {@code null} for an ended plan
 * @param split    the split of the span
 * @param reasons  the time of every wait reason that occurred, in the order of {@link WaitReason}; the reasons may
 *                 overlap and are never added
 * @param phases   the split of every phase the plan's history names, in the order of the phases; empty for a plan
 *                 without a history
 * @param operator the time that counted in the group {@link TimeGroup#OPERATOR}, in time order
 * @since 0.1
 */
@Builder
public record PlanTime(Span span, @Nullable Now now, Split split, List<ReasonTime> reasons, List<PhaseTime> phases,
List<TimeSpan> operator) {

    /** @throws NullPointerException if a component other than {@code now} is {@code null}; copies the lists */
    public PlanTime {
        Objects.requireNonNull(span, "span");
        Objects.requireNonNull(split, "split");
        reasons = List.copyOf(reasons);
        phases = List.copyOf(phases);
        operator = List.copyOf(operator);
    }

    /**
     * Computes the answer.
     *
     * @param inputs the records of the plan
     * @return where its time went
     */
    public static PlanTime of(Inputs inputs) {
        return new PlanTimeReading(Objects.requireNonNull(inputs, "inputs")).time();
    }

    /**
     * Reads where a running plan stands, without splitting its time.
     *
     * @param inputs the records of the plan; the wait rows and the queue tasks are not read
     * @return its state and open waits, empty for an ended plan
     */
    public static Optional<Now> nowOf(Inputs inputs) {
        return new PlanTimeReading(Objects.requireNonNull(inputs, "inputs")).now();
    }

    /** @return where a running plan stands; empty for an ended plan */
    public Optional<Now> current() {
        return Optional.ofNullable(now);
    }

    /**
     * The values the answer is computed from.
     *
     * @param status     the workflow status of the plan
     * @param history    the plan's history
     * @param waitRows   the wait rows of the plan's metrics store
     * @param queueTasks the queue task records of the plan; empty where they are gone, which makes the queue time
     *                   unmeasured
     * @param sleepSpans the sleep spans the runtime observed
     * @param holds      the hold and condition intervals of the plan; the closed ones are not read
     * @param stateWaits what the plan's states wait for
     * @param awaitedReviewers the names of the reviewers whose review the plan waits for now; empty where nobody handed
     *                   them in
     * @param asOf       the instant of the answer
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Inputs(WorkflowStatus status, List<PlanHistoryLine> history, List<WaitRow> waitRows,
    List<QueueTaskRecord> queueTasks, List<SleepSpan> sleepSpans, List<HoldInterval> holds,
    StateWaits stateWaits, List<String> awaitedReviewers, Instant asOf) {

        /** @throws NullPointerException if a component is {@code null}; copies the lists */
        public Inputs {
            Objects.requireNonNull(status, "status");
            history = List.copyOf(history);
            waitRows = List.copyOf(waitRows);
            queueTasks = List.copyOf(queueTasks);
            sleepSpans = List.copyOf(sleepSpans);
            holds = List.copyOf(holds);
            Objects.requireNonNull(stateWaits, "stateWaits");
            awaitedReviewers = List.copyOf(awaitedReviewers);
            Objects.requireNonNull(asOf, "asOf");
        }
    }

    /**
     * The span of the plan.
     *
     * @param startedAt the instant the plan was created
     * @param endedAt   the instant it entered its terminal phase; {@code null} while it runs
     * @param asOf      the instant of the answer
     * @param total     the time between the start and the end, or the instant of the answer while it runs
     * @since 0.1
     */
    @Builder
    public record Span(Instant startedAt, @Nullable Instant endedAt, Instant asOf, Duration total) {

        /** @throws NullPointerException if a component other than {@code endedAt} is {@code null} */
        public Span {
            Objects.requireNonNull(startedAt, "startedAt");
            Objects.requireNonNull(asOf, "asOf");
            Objects.requireNonNull(total, "total");
        }

        /** @return the instant the plan ended; empty while it runs */
        public Optional<Instant> end() {
            return Optional.ofNullable(endedAt);
        }
    }

    /**
     * Where a running plan stands.
     *
     * @param nodeId     the node id of the state
     * @param enteredAt  the instant the state was entered; {@code null} when the history does not name it
     * @param unmeasured whether the state waits for something no writer recorded, while no wait is open above it: the
     *                   present second counts as unmeasured, and the plan does not work
     * @param waits      the open waits in the order of their groups and then of their beginning, so that the first is the
     *                   one whose group counts the present second; a hold that stops nothing ({@code overdue}) and a
     *                   condition the server remedies are not among them
     * @since 0.1
     */
    @Builder
    public record Now(String nodeId, @Nullable Instant enteredAt, boolean unmeasured, List<OpenWait> waits) {

        /** @throws NullPointerException if the node id or the waits are {@code null}; copies the waits */
        public Now {
            Objects.requireNonNull(nodeId, "nodeId");
            waits = List.copyOf(waits);
        }

        /** @return the instant the state was entered; empty when the history does not name it */
        public Optional<Instant> entered() {
            return Optional.ofNullable(enteredAt);
        }

        /** @return the first open wait; empty while nothing waits, and while the plan waits {@link #unmeasured} */
        public Optional<OpenWait> firstWait() {
            return waits.stream().findFirst();
        }
    }

    /**
     * Something a running plan waits for now.
     *
     * @param group      the group of the reason
     * @param reason     the wire name of the wait reason
     * @param since      the instant the wait began
     * @param expected   the expected duration; {@code null} when not known
     * @param lastChange the last instant a watched system changed; {@code null} when not known
     * @param subject    what the plan waits for
     * @since 0.1
     */
    @Builder
    public record OpenWait(TimeGroup group, String reason, Instant since, @Nullable Duration expected,
    @Nullable Instant lastChange, Subject subject) {

        /** @throws NullPointerException if the group, the reason, the instant or the subject is {@code null} */
        public OpenWait {
            Objects.requireNonNull(group, "group");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(since, "since");
            Objects.requireNonNull(subject, "subject");
        }
    }

    /**
     * What an open wait waits for.
     *
     * @param kind    the kind of the subject
     * @param address the path of its resource in the local API or its link at the provider, never an identifier alone;
     *                {@code null} where neither applies
     * @param label   a name to show; {@code null} where there is none
     * @since 0.1
     */
    public record Subject(Kind kind, @Nullable String address, @Nullable String label) {

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if the address is neither a path of the local API nor a link
         */
        public Subject {
            Objects.requireNonNull(kind, "kind");
            if (address != null && !address.startsWith(PlanAddresses.LOCAL_API) && !address.startsWith("https://")
                    && !address.startsWith("http://")) {
                throw new IllegalArgumentException(
                        "the address is neither a path of the local API nor a link: " + address);
            }
        }

        /**
         * @param kind the kind
         * @return a subject that has neither an address nor a name
         */
        static Subject of(Kind kind) {
            return new Subject(kind, null, null);
        }

        /**
         * @param kind    the kind
         * @param address the path of the subject's resource
         * @return the subject at the address
         */
        static Subject at(Kind kind, String address) {
            return new Subject(kind, address, null);
        }

        /**
         * @param kind  the kind
         * @param label the name to show
         * @return the subject with a name and no address
         */
        static Subject named(Kind kind, String label) {
            return new Subject(kind, null, label);
        }

        /**
         * The kinds of what a plan can wait for, the closed list of the runtime's local API (Where the Time Went).
         *
         * @since 0.1
         */
        public enum Kind {
            /** A model task of the queue. */
            TASK("task"),
            /** A job of the runtime. */
            JOB("job"),
            /** A question to the operator, a waiver request included. */
            DECISION("decision"),
            /** A hold that only the operator lifts. */
            HOLD("hold"),
            /** A pull request. */
            PR("pr"),
            /** A reviewer of a pull request. */
            REVIEWER("reviewer"),
            /** A plan. */
            PLAN("plan"),
            /** A lease another plan holds. */
            LEASE("lease"),
            /** A provider. */
            PROVIDER("provider"),
            /** The state itself, where nothing closer is known. */
            STATE("state"),
            /** The machine. */
            MACHINE("machine");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the kind in a representation */
            public String wireName() {
                return wireName;
            }
        }
    }

    /**
     * The split of a time. The groups and the unmeasured part add up to it exactly.
     *
     * @param groups       the time of every group, zero for one that did not occur
     * @param modelsQueued the part of the group {@link TimeGroup#MODELS} in which a model task stood in the queue without
     *                     an attempt; {@code null} when a model wait has no queue record left; a wait of several
     *                     tasks of which one record is gone counts the others
     * @param unmeasured   the time in waits nobody recorded; {@code null} when there is none
     * @since 0.1
     */
    public record Split(Map<TimeGroup, Duration> groups, @Nullable Duration modelsQueued,
    @Nullable Unmeasured unmeasured) {

        /** @throws NullPointerException if the groups are {@code null}; copies them in the order of the groups */
        public Split {
            var ordered = new EnumMap<TimeGroup, Duration>(TimeGroup.class);
            ordered.putAll(groups);
            groups = Collections.unmodifiableMap(ordered);
        }

        /**
         * @param group a group
         * @return the time that counted in it
         */
        public Duration time(TimeGroup group) {
            return groups.getOrDefault(Objects.requireNonNull(group, "group"), Duration.ZERO);
        }

        /** @return the time a model task stood in the queue; empty when it was not measured */
        public Optional<Duration> queued() {
            return Optional.ofNullable(modelsQueued);
        }

        /** @return the time in waits nobody recorded; empty when there is none */
        public Optional<Unmeasured> unmeasuredPart() {
            return Optional.ofNullable(unmeasured);
        }
    }

    /**
     * Time in waits nobody recorded.
     *
     * @param time    the time
     * @param reasons the reasons of these waits, as far as the states tell them
     * @param nodeIds the states whose wait has no known reason
     * @since 0.1
     */
    public record Unmeasured(Duration time, Set<WaitReason> reasons, Set<String> nodeIds) {

        /** @throws NullPointerException if a component is {@code null}; copies the sets in their natural order */
        public Unmeasured {
            Objects.requireNonNull(time, "time");
            var ordered = EnumSet.noneOf(WaitReason.class);
            ordered.addAll(reasons);
            reasons = Collections.unmodifiableSet(ordered);
            nodeIds = Collections.unmodifiableSet(new TreeSet<>(nodeIds));
        }
    }

    /**
     * The time of one wait reason, whatever else was waited for at the same time.
     *
     * @param reason the reason
     * @param time   the sum of its waits; for {@link WaitReason#ASLEEP} the time the machine slept, counted once
     * @param count  the number of its waits; a wait a sleep of the machine cut is one
     * @since 0.1
     */
    public record ReasonTime(WaitReason reason, Duration time, int count) {

        /** @throws NullPointerException if the reason or the time is {@code null} */
        public ReasonTime {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(time, "time");
        }
    }

    /**
     * The time of one phase.
     *
     * @param phase the phase
     * @param runs  how often the plan entered it
     * @param total the time the plan spent in it, over all its runs
     * @param split the split of that time
     * @since 0.1
     */
    @Builder
    public record PhaseTime(MetricsRow.Phase phase, int runs, Duration total, Split split) {

        /** @throws NullPointerException if the phase, the total or the split is {@code null} */
        public PhaseTime {
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(total, "total");
            Objects.requireNonNull(split, "split");
        }
    }

    /**
     * A time between two instants.
     *
     * @param from the beginning
     * @param to   the end, never before the beginning
     * @since 0.1
     */
    public record TimeSpan(Instant from, Instant to) {

        /** @throws IllegalArgumentException if the end lies before the beginning */
        public TimeSpan {
            if (to.isBefore(from)) {
                throw new IllegalArgumentException("the time span ends before it begins: %s < %s".formatted(to, from));
            }
        }

        /** @return its length in whole milliseconds, the unit every figure counts in */
        public Duration length() {
            return Duration.ofMillis(Interval.of(from, to).length());
        }

        /**
         * @param spans time spans in any order, which may overlap
         * @return the time of this span that at least one of them covers
         */
        public Duration coveredBy(List<TimeSpan> spans) {
            var window = Interval.of(from, to);
            var covered = TimePieces.union(spans.stream()
                    .map(span -> Interval.of(span.from(), span.to()).clipped(window)).toList());
            return Duration.ofMillis(covered.stream().mapToLong(Interval::length).sum());
        }
    }
}
