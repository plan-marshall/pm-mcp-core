/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import de.cuioss.tools.concurrent.Ticker;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.ProgressAwakeClock;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The detection of a stalled plan or epic (PM-ARCH-8): a scope is stalled when it has had no transition and no task
 * progress for at least the stalled threshold and awaits no event
 * (doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc, Stalled Plans).
 * <p>
 * The hold is derived on read and kept nowhere: the detector writes no store and adds no member to the status
 * document. The open episodes are kept in memory, keyed by project, scope type and scope id; the first detection of
 * an episode hands one {@code plan_stalled} record to the {@link AuditSink} and announces the hold on the
 * {@link OperatorPort}, every further detection of the episode appends nothing, and a detection that finds the scope
 * moved on ends the episode and announces the report {@link #HOLD_RELEASED}. Detection and announcement are
 * serialized on the detector, so two concurrent reads cannot announce one transition twice. The acts the hold offers
 * are {@code plan-and-epic-control}'s.
 *
 * @since 0.1
 */
public final class StalledScopeDetector {

    /** The classpath location of the limits of the stalled-scope detection. */
    static final String LIMITS = "/de/planmarshall/runtime/start/stalled-scope.properties";

    /** The key of the stalled threshold in seconds. */
    static final String THRESHOLD_KEY = "pm.runtime.stalled-threshold-seconds";

    /**
     * The stalled threshold, read from {@link #LIMITS} when the class loads
     * (doc/specification/timeouts/02-runtime-leases-operator-web.adoc, Stalled Threshold).
     */
    public static final Duration THRESHOLD = threshold(LIMITS);

    /** The report and event name of a hold that ended by itself. */
    public static final String HOLD_RELEASED = "plan.hold_released";

    /**
     * Reads the stalled threshold of a limits resource. It initialises {@link #THRESHOLD} and is called directly by
     * {@code StalledScopeDetectorTest.theSeamReadsTheResourceItIsGiven}; the isolated-loader test of that class proves
     * the constant follows the resource its class loads without calling this method (ADR runtime-start/025).
     *
     * @param resource the absolute classpath resource that holds the limit
     * @return the threshold of that resource
     */
    static Duration threshold(String resource) {
        return Duration.ofSeconds(LimitProperties.read(resource, THRESHOLD_KEY));
    }

    /** The phases a scope ends in; a scope that ended can never be stalled. */
    private static final Set<String> TERMINAL_PHASES = Set.of("completed", "aborted");

    private final AuditSink auditSink;
    private final OperatorPort operator;
    private final SleepSpanObserver observer;
    private final ProgressAwakeClock progress;
    private final Map<String, Episode> stalled = new ConcurrentHashMap<>();
    private final Map<String, Queue<EndedStall>> pendingReleases = new ConcurrentHashMap<>();
    private final Map<String, AwakeAnchor> anchors = new ConcurrentHashMap<>();

    /**
     * @param auditSink where the one {@code plan_stalled} record of an episode is handed over
     * @param operator  the port that announces the hold to the operator's clients
     */
    public StalledScopeDetector(AuditSink auditSink, OperatorPort operator) {
        this(auditSink, operator, new SleepSpanObserver(new Ticker(), BootTimeTicker.create().orElse(null)));
    }

    /**
     * @param auditSink where the one {@code plan_stalled} record of an episode is handed over
     * @param operator  the port that announces the hold to the operator's clients
     * @param observer  the observer of the sleep spans the idle span excludes
     */
    public StalledScopeDetector(AuditSink auditSink, OperatorPort operator, SleepSpanObserver observer) {
        this(auditSink, operator, observer, new ProgressAwakeStamps());
    }

    /**
     * @param auditSink where the one {@code plan_stalled} record of an episode is handed over
     * @param operator  the port that announces the hold to the operator's clients
     * @param observer  the observer of the sleep spans the idle span excludes
     * @param progress  the awake-clock stamps the workflow engine records at each progress
     */
    public StalledScopeDetector(AuditSink auditSink, OperatorPort operator, SleepSpanObserver observer,
            ProgressAwakeClock progress) {
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.operator = Objects.requireNonNull(operator, "operator");
        this.observer = Objects.requireNonNull(observer, "observer");
        this.progress = Objects.requireNonNull(progress, "progress");
    }

    /**
     * What the caller knows about a scope beside its stored status: the project it belongs to, whether it waits for the
     * operator, is held for another reason, or awaits an event the status does not carry (an open CI, merge-queue or
     * review-bot wait, a prerequisite wait). Whether the scope is paused is not the caller's fact: it is derived from the
     * plan's stored {@code pause} record (Runtime Lifecycle § Stalled Plans: a scope is stalled only when it is neither
     * paused nor pausing). Stalled is derived on read and never stored.
     *
     * @param projectId         the project the scope belongs to
     * @param status            the stored status of the scope
     * @param operatorWait      whether the scope rests in an operator wait
     * @param otherHold         whether a hold of another kind is shown for the scope
     * @param awaitsExternalEvent whether the scope awaits an event outside the store: an open CI, merge-queue or
     *                          review-bot wait, or a prerequisite wait
     */
    @Builder
    public record View(String projectId, WorkflowStatus status, boolean operatorWait, boolean otherHold,
    boolean awaitsExternalEvent) {

        /** @throws NullPointerException if a component is {@code null} */
        public View {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(status, "status");
        }

        /**
         * @param projectId the project the scope belongs to
         * @param status    a scope with no operator wait, no other hold and no external wait
         * @return the view of that scope
         */
        public static View of(String projectId, WorkflowStatus status) {
            return new View(projectId, status, false, false, false);
        }

        /**
         * Whether the operator paused the scope, derived from the stored status: a present {@code pause} record marks a
         * paused or pausing plan, and a scope is stalled only when it is neither paused nor pausing (Runtime Lifecycle
         * § Stalled Plans, Definition). Every other scope carries no pause record.
         *
         * @return whether the stored status carries the operator's pause record
         */
        public boolean paused() {
            return status.pauseRecord().isPresent();
        }
    }

    /**
     * Why a scope is stalled, a closed set.
     *
     * @since 0.1
     */
    public enum Cause {
        /** No transition and no task progress within the threshold. */
        NO_PROGRESS("no_progress");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the cause in a record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The hold {@code stalled} of a scope, derived on read with its cause, the idle span and the scope's position.
     *
     * @param scopeType       the type of the scope: plan or epic
     * @param scopeId         the id of the plan or epic
     * @param state           the state the scope rests in
     * @param cause           why the scope is stalled
     * @param idleSince       the instant of the last transition or task progress
     * @param idleSeconds     the awake seconds since that instant, net of the observed sleep spans
     * @param callPath        the call-site state ids of the scope's call stack, from the root frame outward; empty at
     *                        the root frame
     * @param instanceVersion the plan instance version in force; {@code null} for an epic and for a plan that composed
     *                        none
     * @param awaited         what the scope awaits; {@code null} for every hold this detector opens, whose scope awaits
     *                        nothing
     * @param correlationIds  the ids of the objects the scope awaits; {@code null} for every hold this detector opens,
     *                        whose status names none of them
     * @since 0.1
     */
    @Builder
    public record StalledHold(AuditRecord.Scope scopeType, String scopeId, String state, Cause cause, Instant idleSince,
    long idleSeconds, List<String> callPath, @Nullable Integer instanceVersion, @Nullable Awaited awaited,
    @Nullable CorrelationIds correlationIds) {

        /** @throws NullPointerException if a required component is {@code null} */
        public StalledHold {
            Objects.requireNonNull(scopeType, "scopeType");
            Objects.requireNonNull(scopeId, "scopeId");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(cause, "cause");
            Objects.requireNonNull(idleSince, "idleSince");
            callPath = List.copyOf(Objects.requireNonNull(callPath, "callPath"));
        }

        /** The kind of every hold this detector opens. */
        public static final String KIND = "stalled";

        /**
         * This stalled hold as the one hold record of its kind (PLAN-CL-17 D1), keeping every member it carries:
         * the position, the call path, the instance version, the awaited object and the correlation ids. The idle
         * span rides in the facts, where the record's own members have no place for it.
         *
         * @return this hold as a {@link Hold} of kind {@link HoldKind#STALLED}
         */
        public Hold toHold() {
            return Hold.builder()
                    .holdId(KIND + ":" + scopeType.wireName() + ":" + scopeId + ":" + idleSince.toEpochMilli())
                    .kind(HoldKind.STALLED)
                    .cause(Hold.Cause.NO_PROGRESS)
                    .since(idleSince)
                    .tried(List.of())
                    .awaited(awaited)
                    .scopeType(scopeType)
                    .scopeId(scopeId)
                    .state(state)
                    .callPath(callPath)
                    .instanceVersion(instanceVersion)
                    .correlationIds(correlationIds)
                    .facts(Map.of("idle_seconds", Long.toString(idleSeconds), "idle_since",
                            idleSince.toString()))
                    .build();
        }
    }

    /**
     * What the detection found: the hold, when the scope is stalled.
     *
     * @param hold the hold of a stalled scope; {@code null} otherwise
     */
    public record Activity(@Nullable StalledHold hold) {

        /** @return how many items of {@code needs_operator} the scope has */
        public int needsOperator() {
            return hold != null ? 1 : 0;
        }
    }

    /**
     * A stall that ended.
     *
     * @param hold    the hold that ended, as the one hold record
     * @param foundAt the instant of the read that found the hold; the scope made no progress up to it
     * @param endedAt the latest instant the hold can have ended at: the last progress the read that ended it saw, or
     *                that read where the scope made none and is held or waits otherwise
     * @since 0.1
     */
    public record EndedStall(Hold hold, Instant foundAt, Instant endedAt) {

        /** @throws NullPointerException if a component is {@code null} */
        public EndedStall {
            Objects.requireNonNull(hold, "hold");
            Objects.requireNonNull(foundAt, "foundAt");
            Objects.requireNonNull(endedAt, "endedAt");
        }
    }

    /**
     * The port that shows the hold to the operator and announces it: the event streams of the scope and, when the hold
     * ends by itself, the report {@link #HOLD_RELEASED} (the assembly wires the local API). The port speaks the one
     * hold record (PLAN-CL-17 D4): a stalled hold of this detector crosses it as a {@link Hold} of kind
     * {@code stalled}, through {@link StalledHold#toHold()}.
     */
    public interface OperatorPort {

        /**
         * @param hold the hold that was found stalled, as the one hold record
         */
        void holdOpened(Hold hold);

        /**
         * @param ended  the stall that ended by itself because the scope transitioned or made task progress
         * @param report the report the release writes: {@link #HOLD_RELEASED}
         */
        void holdReleased(EndedStall ended, String report);
    }

    /**
     * Detects whether the scope is stalled and keeps the episode. The stamp path needs no sleep clock, so a stamped
     * scope is judged from its stamp even when the sleep clock fails; a persistently failing clock is not logged per
     * read.
     *
     * @param view what the caller knows about the scope
     * @param now  the wall instant at which the status was read. The idle span uses it only at the scope's first
     *             sighting, and again when the anchor is re-derived because {@code updatedAt} changed, to derive the
     *             fallback anchor; a further read of the same episode counts awake time from the anchor, and the stamp
     *             path measures without it. It is also the instant an episode was found at, and the end of one that
     *             ended without progress
     * @return the hold, when the scope is stalled, with the idle span of this read
     */
    public synchronized Activity detect(View view, Instant now) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(now, "now");
        var status = view.status();
        var key = key(view.projectId(), status);
        var observation = observer.observation();
        var spans = observation.spans();
        announcePending(key);
        if (!stallable(status) || view.paused() || view.operatorWait() || view.otherHold()
                || view.awaitsExternalEvent() || !awaitsNoEvent(status)) {
            anchors.remove(key);
            release(key, status, now);
            return new Activity(null);
        }
        var stamped = stampedIdleSeconds(view.projectId(), status);
        if (observation.failed() && stamped.isEmpty()) {
            // the stamp path needs no sleep clock; only without a comparable stamp must an eligible scope keep its
            // open episode, neither opening a hold nor anchoring an incomplete baseline
            var episode = stalled.get(key);
            return new Activity(episode == null ? null : episode.hold());
        }
        var idleSeconds = stamped.isPresent() ? stamped.getAsLong()
                : idleSeconds(key, status, now, spans);
        if (idleSeconds < THRESHOLD.toSeconds()) {
            release(key, status, now);
            return new Activity(null);
        }
        var hold = StalledHold.builder()
                .scopeType(scopeType(status.scopeType()))
                .scopeId(status.scopeId())
                .state(status.state())
                .cause(Cause.NO_PROGRESS)
                .idleSince(status.updatedAt())
                .idleSeconds(idleSeconds)
                .callPath(callPath(status))
                .instanceVersion(status.instanceVersion())
                .build();
        stalled.compute(key, (ignored, previous) -> {
            if (previous != null && !status.updatedAt().isAfter(previous.hold().idleSince())) {
                return previous;
            }
            auditSink.append(stallRecord(hold));
            if (previous != null) {
                pendingReleases.computeIfAbsent(key, ignoredKey -> new ConcurrentLinkedQueue<>())
                        .add(previous.ended(status, now));
            }
            return new Episode(hold, now, false);
        });
        announcePending(key);
        return new Activity(hold);
    }

    /** Ends the episode of the scope, if one is open, and announces that the hold cleared by itself. */
    private synchronized void release(String key, WorkflowStatus status, Instant now) {
        var episode = stalled.remove(key);
        if (episode != null) {
            pendingReleases.computeIfAbsent(key, ignored -> new ConcurrentLinkedQueue<>())
                    .add(episode.ended(status, now));
        }
        announcePending(key);
    }

    /**
     * The idle span of the scope on awake time: the wall-clock idle at the scope's first sighting, less every observed
     * sleep span whose observation interval reaches into {@code [updatedAt, sighting]} (subtracted in full, bounded by
     * the wall idle), plus the awake time since the sighting
     * (doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc, Clock Gap). The anchor is kept per
     * scope and replaced when the scope moved on, and it is dropped when the scope becomes non-stallable (paused, in an
     * operator wait, ended), so a later episode re-derives its baseline; the wall clock only locates the first sighting
     * and the persisted instant, it never decides that the machine slept. The overlap is fixed at the sighting, so a
     * span that drops out of the observer's bounded ledger never un-subtracts itself while the anchor lives. Because a
     * kept span is placed at the start of its observation interval, the subtraction is conservative: the fallback may
     * mask a real stall the same observation interval covers, but it never opens a false one for a sleep that begins
     * after the last progress, and only for a sleep the observer saw. A platform with no sleep clock, a sleep before
     * the observer was built, a span evicted from the ledger before a late first sighting and a sleep below the
     * 30-second gap stay open; the subtraction can hide a real stall of up to the 600-second threshold, and the
     * recorded idle is then understated by up to the wall idle.
     */
    private long idleSeconds(String key, WorkflowStatus status, Instant now, List<SleepSpan> spans) {
        var awakeNow = observer.awakeNanos();
        var anchor = anchors.compute(key, (ignored, previous) ->
                previous != null && previous.updatedAt().equals(status.updatedAt())
                        ? previous
                        : new AwakeAnchor(status.updatedAt(), awakeNow,
                        Duration.between(status.updatedAt(), now).toNanos(),
                        overlapNanos(spans, status.updatedAt(), now)));
        var awakeSince = Math.max(0L, awakeNow - anchor.awakeNanos());
        var sleepNanos = Math.min(anchor.wallIdleNanos(), anchor.sleepNanos());
        var idleNanos = anchor.wallIdleNanos() - sleepNanos + awakeSince;
        return Duration.ofNanos(Math.max(0L, idleNanos)).toSeconds();
    }

    /**
     * @param projectId the project the scope belongs to
     * @param status    the stored status of the scope
     * @return the idle span from the progress stamp, when the scope has one comparable to the observer's clock; empty
     *         when there is no stamp or it lies outside the observer's awake lifetime
     */
    private OptionalLong stampedIdleSeconds(String projectId, WorkflowStatus status) {
        var stamp = progress.lastAwake(projectId, status.scopeType(), status.scopeId());
        if (stamp.isEmpty()) {
            return OptionalLong.empty();
        }
        var awakeStamp = stamp.getAsLong();
        var awakeNow = observer.awakeNanos();
        return awakeNow >= awakeStamp && awakeNow - awakeStamp <= observer.awakeLifetimeNanos()
                ? OptionalLong.of(Duration.ofNanos(awakeNow - awakeStamp).toSeconds())
                : OptionalLong.empty();
    }

    /**
     * @return the part of the kept spans that the fallback subtracts from {@code [from, to]}, in nanoseconds: a span
     *         whose whole observation interval {@code [start, observedAt]} reaches into the window is subtracted in full
     */
    private static long overlapNanos(List<SleepSpan> spans, Instant from, Instant to) {
        long total = 0;
        for (var span : spans) {
            if (span.start().isBefore(to) && span.observedAt().isAfter(from)) {
                total += span.duration().toNanos();
            }
        }
        return total;
    }

    /**
     * Announces what is still pending for the scope: the release of every ended episode first, then the hold of an
     * episode whose opening announcement has not returned yet. The release of the ended episode and the opening of the
     * new one are independent: an announcement that throws is kept pending and retried by the next read, and the
     * opening still runs in the same call.
     */
    private void announcePending(String key) {
        try {
            announceReleases(key);
        } finally {
            announceOpen(key);
        }
    }

    private void announceReleases(String key) {
        var releases = pendingReleases.get(key);
        if (releases == null) {
            return;
        }
        while (!releases.isEmpty()) {
            operator.holdReleased(releases.peek(), HOLD_RELEASED);
            releases.poll();
        }
        pendingReleases.remove(key, releases);
    }

    private void announceOpen(String key) {
        var episode = stalled.get(key);
        if (episode == null || episode.announced()) {
            return;
        }
        operator.holdOpened(episode.hold().toHold());
        stalled.computeIfPresent(key, (ignored, current) -> current == episode
                ? new Episode(current.hold(), current.foundAt(), true)
                : current);
    }

    /**
     * The anchor of a scope's idle span: the persisted instant it counts from, the awake-clock reading of its first
     * sighting, the wall-clock idle of that sighting and the part of it the sleep spans covered.
     *
     * @param updatedAt     the persisted instant of the last transition or task progress
     * @param awakeNanos    the awake clock at the first sighting
     * @param wallIdleNanos the wall-clock idle at the first sighting
     * @param sleepNanos    the sum of the whole kept-span durations of that sighting, capped by the wall idle at use
     */
    @Builder
    private record AwakeAnchor(Instant updatedAt, long awakeNanos, long wallIdleNanos, long sleepNanos) {
    }

    /**
     * An open episode: its hold and whether its opening announcement has returned.
     *
     * @param hold      the hold of the episode
     * @param foundAt   the instant of the read that found the hold
     * @param announced whether the operator port accepted the opening announcement
     */
    private record Episode(StalledHold hold, Instant foundAt, boolean announced) {

        /** @throws NullPointerException if the hold is {@code null} */
        private Episode {
            Objects.requireNonNull(hold, "hold");
            Objects.requireNonNull(foundAt, "foundAt");
        }

        /**
         * @param status the status the scope has now
         * @param now    the instant of the read
         * @return the ended stall: it ended with the last progress at the latest, or, where the scope made none and
         *         is held or waits otherwise, with the read that found that
         */
        private EndedStall ended(WorkflowStatus status, Instant now) {
            var progress = status.updatedAt();
            return new EndedStall(hold.toHold(), foundAt, progress.isAfter(hold.idleSince()) ? progress : now);
        }
    }

    /**
     * @return the one {@code plan_stalled} record of an episode, with the position the hold carries and without the
     *         correlation ids, which the status of a stalled scope names none of
     */
    private static AuditEvent stallRecord(StalledHold hold) {
        return AuditEvent.planStalled(hold.scopeType().wireName(), hold.scopeId(), hold.state(),
                hold.cause().wireName(), hold.idleSince(), hold.idleSeconds(), hold.callPath(),
                hold.instanceVersion(), null, null, null, null);
    }

    /** @return the call-site state ids of the scope's call stack, from the root frame outward */
    private static List<String> callPath(WorkflowStatus status) {
        return status.callStack().stream().map(WorkflowStatus.CallFrame::callerStateId).toList();
    }

    /** @return whether a scope of that type can stall at all: a plan or an epic, never the workspace */
    private static boolean stallable(WorkflowStatus status) {
        return status.scopeType() == JournalScopeType.PLAN || status.scopeType() == JournalScopeType.EPIC;
    }

    /** @return whether the scope awaits no event: no condition, no job, no task, and not ended */
    private static boolean awaitsNoEvent(WorkflowStatus status) {
        return status.condition().isEmpty()
                && status.activeJobBinding().isEmpty()
                && status.activeJobs().isEmpty()
                && status.activeTasks().isEmpty()
                && !TERMINAL_PHASES.contains(status.phase());
    }

    private static AuditRecord.Scope scopeType(JournalScopeType type) {
        return type == JournalScopeType.EPIC ? AuditRecord.Scope.EPIC : AuditRecord.Scope.PLAN;
    }

    private static String key(String projectId, WorkflowStatus status) {
        return projectId + "/" + status.scopeType().wireName() + "/" + status.scopeId();
    }
}
