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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.CiWaitRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The detection of the hold {@code overdue} of a stall-watched wait (PM-ARCH-8; Runtime Lifecycle Specification,
 * Overdue Waits): a scope resting in such a wait is overdue with cause {@code no_change} after no observed change for
 * the overdue factor times the expected duration recorded with the wait, or with cause {@code long_running} after the
 * wait lasted the long-wait factor times it, whatever changed. Time a provider deferred counts toward both spans.
 * <p>
 * The hold is derived on read and kept nowhere: the detector writes no store and adds no member to the status
 * document. The open episodes are kept in memory, keyed by project, scope type and scope id; the first detection of
 * an episode hands one {@code plan_overdue} record to the {@link AuditSink} and announces the hold on the
 * {@link OperatorPort}, every further detection of the episode appends nothing (a change of cause continues the same
 * episode), and a detection that finds the wait cleared ends the episode and announces the report
 * {@link #HOLD_RELEASED}. A paused or pausing plan, a scope in an operator wait and a scope under an integrity hold
 * are never overdue. The route of the wait is unchanged.
 * <p>
 * Three rules of the Runtime Lifecycle Specification, Overdue Waits (_Cause_): the value exactly at a threshold is
 * overdue, as with the stalled threshold; when both conditions hold, the cause is {@code long_running}; a change of
 * cause continues the same episode and appends no second {@code plan_overdue} record.
 *
 * @since 0.1
 */
public final class OverdueWaitDetector {

    /** The classpath location of the limits of the overdue detection. */
    static final String LIMITS = StalledScopeDetector.LIMITS;

    /** The key of the overdue factor in the limits resource. */
    static final String OVERDUE_FACTOR_KEY = "pm.runtime.overdue-factor";

    /** The key of the long-wait factor in the limits resource. */
    static final String LONG_WAIT_FACTOR_KEY = "pm.runtime.long-wait-factor";

    /** The overdue factor, read from {@link #LIMITS} when the class loads. */
    public static final long OVERDUE_FACTOR = LimitProperties.read(LIMITS, OVERDUE_FACTOR_KEY);

    /** The long-wait factor, read from {@link #LIMITS} when the class loads. */
    public static final long LONG_WAIT_FACTOR = LimitProperties.read(LIMITS, LONG_WAIT_FACTOR_KEY);

    /** The report and event name of a hold that ended by itself. */
    public static final String HOLD_RELEASED = "plan.hold_released";

    /** The phases a scope ends in; an ended scope can never be overdue. */
    private static final Set<String> TERMINAL_PHASES = Set.of("completed", "aborted");

    private static final String INTEGRITY_BREACH = "integrity_breach";
    private static final String WAIT_REASON = WaitReason.CI.wireName();

    private final AuditSink auditSink;
    private final OperatorPort operator;
    private final SleepSpanObserver observer;
    private final Map<String, Episode> overdue = new ConcurrentHashMap<>();
    private final Map<String, Queue<Hold>> pendingReleases = new ConcurrentHashMap<>();
    private final Map<String, Map<Instant, AwakeAnchor>> anchors = new ConcurrentHashMap<>();

    /**
     * @param auditSink where the one {@code plan_overdue} record of an episode is handed over
     * @param operator  the port that announces the hold to the operator's clients
     */
    public OverdueWaitDetector(AuditSink auditSink, OperatorPort operator) {
        this(auditSink, operator, new SleepSpanObserver(new Ticker(), BootTimeTicker.create().orElse(null)));
    }

    /**
     * @param auditSink where the one {@code plan_overdue} record of an episode is handed over
     * @param operator  the port that announces the hold to the operator's clients
     * @param observer  the observer of the sleep spans the awake span excludes
     */
    public OverdueWaitDetector(AuditSink auditSink, OperatorPort operator, SleepSpanObserver observer) {
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.operator = Objects.requireNonNull(operator, "operator");
        this.observer = Objects.requireNonNull(observer, "observer");
    }

    /**
     * What the caller knows about a scope beside its stored status: the project it belongs to and whether it rests in
     * an operator wait. Whether the scope is paused is derived from the plan's stored {@code pause} record, and
     * whether it is under an integrity hold from its stored {@code integrity_breach} condition.
     *
     * @param projectId   the project the scope belongs to
     * @param status      the stored status of the scope
     * @param operatorWait whether the scope rests in an operator wait
     */
    public record View(String projectId, WorkflowStatus status, boolean operatorWait) {

        /** @throws NullPointerException if a component is {@code null} */
        public View {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(status, "status");
        }

        /**
         * @param projectId the project the scope belongs to
         * @param status    a scope in no operator wait
         * @return the view of that scope
         */
        public static View of(String projectId, WorkflowStatus status) {
            return new View(projectId, status, false);
        }

        /**
         * @param projectId    the project the scope belongs to
         * @param status       the stored status of the scope
         * @param operatorWait whether the scope rests in an operator wait
         * @return the view of that scope
         */
        public static View of(String projectId, WorkflowStatus status, boolean operatorWait) {
            return new View(projectId, status, operatorWait);
        }

        /**
         * @return whether the stored status carries the operator's pause record (paused or pausing)
         */
        public boolean paused() {
            return status.pauseRecord().isPresent();
        }

        /**
         * @return whether the scope is under an integrity hold
         */
        public boolean integrityHeld() {
            return status.condition().filter(condition -> INTEGRITY_BREACH.equals(condition.kind())).isPresent();
        }
    }

    /**
     * The fixture of the wait a scope rests in: its expected duration, the span since the last observed change, the
     * span since the wait began and the time a provider deferred. The deferred time counts toward both spans.
     *
     * @param expectedDuration  the expected duration recorded with the wait
     * @param sinceLastChange   the span since the last observed change
     * @param sinceWaitBegan    the span since the wait began
     * @param deferredByProvider the time a provider deferred
     */
    @Builder
    public record Wait(Duration expectedDuration, Duration sinceLastChange, Duration sinceWaitBegan,
    Duration deferredByProvider) {

        /** @throws NullPointerException if a component is {@code null} */
        public Wait {
            Objects.requireNonNull(expectedDuration, "expectedDuration");
            Objects.requireNonNull(sinceLastChange, "sinceLastChange");
            Objects.requireNonNull(sinceWaitBegan, "sinceWaitBegan");
            Objects.requireNonNull(deferredByProvider, "deferredByProvider");
            if (expectedDuration.isNegative() || sinceLastChange.isNegative() || sinceWaitBegan.isNegative()
                    || deferredByProvider.isNegative()) {
                throw new IllegalArgumentException("A wait span and its expected duration are never negative");
            }
        }
    }

    /**
     * Why a scope is overdue, a closed set.
     *
     * @since 0.1
     */
    public enum Cause {
        /** No observed change of what the wait awaits within the overdue span. */
        NO_CHANGE("no_change"),
        /** The wait lasted the long-wait span, whatever changed. */
        LONG_RUNNING("long_running");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the cause in a record */
        public String wireName() {
            return wireName;
        }

        /** @return the hold cause of this detection cause */
        Hold.Cause holdCause() {
            return this == NO_CHANGE ? Hold.Cause.NO_CHANGE : Hold.Cause.LONG_RUNNING;
        }
    }

    /**
     * What the detection found: the hold, when the scope is overdue.
     *
     * @param hold the hold of an overdue scope; {@code null} otherwise
     */
    public record Activity(@Nullable Hold hold) {

        /** @return how many items of {@code needs_operator} the scope has */
        public int needsOperator() {
            return hold != null ? 1 : 0;
        }
    }

    /**
     * The port that shows the hold to the operator and announces it: the event streams of the scope and, when the hold
     * ends by itself, the report {@link #HOLD_RELEASED} (the assembly wires the local API).
     */
    public interface OperatorPort {

        /**
         * @param hold the hold that was found overdue, as the one hold record
         */
        void holdOpened(Hold hold);

        /**
         * @param hold   the hold that ended by itself because the wait cleared, as the one hold record
         * @param report the report the release writes: {@link #HOLD_RELEASED}
         */
        void holdReleased(Hold hold, String report);
    }

    /**
     * Detects whether the scope is overdue from the CI-wait record of its current state and the awake-clock seam, and
     * keeps the episode. The expected duration, the beginning, the last observed change and the deferral come from the
     * stored {@link CiWaitRecord}; the spans are counted on awake time through the {@link SleepSpanObserver} and the
     * progress sleep-span stamps; the deferred interval counts toward both spans.
     *
     * @param view what the caller knows about the scope
     * @param now  the instant of the read
     * @return the hold, when the scope is overdue
     */
    public synchronized Activity detect(View view, Instant now) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(now, "now");
        var status = view.status();
        var key = key(view.projectId(), status);
        var found = status.ciWait(status.state());
        if (found.isEmpty() || !eligible(view)) {
            release(key);
            return new Activity(null);
        }
        var waitRecord = found.get();
        pruneAnchors(key, waitRecord);
        var observation = observer.observation();
        var spans = observation.spans();
        var sinceLastChange = awakeSpan(view.projectId(), status, waitRecord.lastObservedChange(), now, spans);
        var sinceWaitBegan = awakeSpan(view.projectId(), status, waitRecord.since(), now, spans);
        var deferred = deferredSpan(view.projectId(), status, waitRecord, now, spans);
        var sinceLastChangeExclusive = nonNegative(sinceLastChange.minus(deferred));
        var sinceWaitBeganExclusive = nonNegative(sinceWaitBegan.minus(deferred));
        var wait = Wait.builder()
                .expectedDuration(waitRecord.expectedDuration())
                .sinceLastChange(sinceLastChangeExclusive)
                .sinceWaitBegan(sinceWaitBeganExclusive)
                .deferredByProvider(deferred)
                .build();
        return detect(view, wait, waitRecord.since(), waitRecord.lastObservedChange(), now,
                status.state() + "|" + waitRecord.since());
    }

    /**
     * Detects whether the scope is overdue from the wait fixture and keeps the episode.
     *
     * @param view what the caller knows about the scope
     * @param wait the fixture of the wait the scope rests in
     * @param now  the instant of the read
     * @return the hold, when the scope is overdue
     */
    public synchronized Activity detect(View view, Wait wait, Instant now) {
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(wait, "wait");
        Objects.requireNonNull(now, "now");
        var elapsed = wait.deferredByProvider();
        var waitedSince = now.minus(wait.sinceWaitBegan().plus(elapsed));
        var lastChange = now.minus(wait.sinceLastChange().plus(elapsed));
        return detect(view, wait, waitedSince, lastChange, now, view.status().state() + "|fixture");
    }

    private Activity detect(View view, Wait wait, Instant waitedSince, Instant lastChange, Instant now,
            String occurrence) {
        var status = view.status();
        var key = key(view.projectId(), status);
        announcePending(key);
        if (!eligible(view)) {
            release(key);
            return new Activity(null);
        }
        var expected = wait.expectedDuration();
        var effectiveNoChange = wait.sinceLastChange().plus(wait.deferredByProvider());
        var effectiveWait = wait.sinceWaitBegan().plus(wait.deferredByProvider());
        var longRunning = reached(effectiveWait, expected, LONG_WAIT_FACTOR);
        var noChange = reached(effectiveNoChange, expected, OVERDUE_FACTOR);
        if (!longRunning && !noChange) {
            release(key, false);
            return new Activity(null);
        }
        var cause = longRunning ? Cause.LONG_RUNNING : Cause.NO_CHANGE;
        var excess = Duration.ZERO;
        if (longRunning) {
            excess = effectiveWait.minus(expected.multipliedBy(LONG_WAIT_FACTOR));
        }
        if (noChange) {
            var noChangeExcess = effectiveNoChange.minus(expected.multipliedBy(OVERDUE_FACTOR));
            if (noChangeExcess.compareTo(excess) > 0) {
                excess = noChangeExcess;
            }
        }
        var crossing = now.minus(excess);
        var episode = overdue.get(key);
        if (episode != null && !episode.occurrence().equals(occurrence)) {
            release(key);
            episode = null;
        }
        var since = episode == null ? crossing : episode.hold().since();
        var hold = hold(view, wait, cause, waitedSince, lastChange, since,
                new Effective(effectiveNoChange, effectiveWait));
        if (episode == null) {
            auditSink.append(overdueRecord(hold));
            overdue.put(key, new Episode(hold, false, occurrence));
            announcePending(key);
        } else if (episode.cause() != cause || !episode.hold().equals(hold)) {
            overdue.put(key, new Episode(hold, episode.announced(), occurrence));
            announcePending(key);
        }
        return new Activity(hold);
    }

    private static boolean reached(Duration elapsed, Duration expected, long factor) {
        if (expected.isZero()) {
            return false;
        }
        return elapsed.dividedBy(factor).compareTo(expected) >= 0;
    }

    /**
     * Releases every overdue episode whose scope vanished from the sweep: the caller passes a predicate over the hold
     * that answers whether the scope was still in the sweep. A vanished scope's episode is released and announced as
     * {@link #HOLD_RELEASED}, so its hold does not stand for ever.
     *
     * @param stillInSweep whether the scope of the hold is still present in the sweep
     * @return the holds that were released, ordered by scope type and scope id
     */
    public synchronized List<Hold> retireVanished(Predicate<Hold> stillInSweep) {
        Objects.requireNonNull(stillInSweep, "stillInSweep");
        for (var key : List.copyOf(pendingReleases.keySet())) {
            announceReleases(key);
        }
        var released = new ArrayList<Hold>();
        for (var entry : overdue.entrySet()) {
            if (!stillInSweep.test(entry.getValue().hold())) {
                var episode = overdue.remove(entry.getKey());
                if (episode != null) {
                    anchors.remove(entry.getKey());
                    pendingReleases.computeIfAbsent(entry.getKey(), ignored -> new ConcurrentLinkedQueue<>())
                            .add(episode.hold());
                    announcePending(entry.getKey());
                    released.add(episode.hold());
                }
            }
        }
        released.sort(Comparator.comparing((Hold hold) -> hold.scopeType().wireName()).thenComparing(Hold::scopeId));
        return List.copyOf(released);
    }

    /**
     * @return the holds of the open overdue episodes, ordered by scope type and scope id
     */
    public List<Hold> currentHolds() {
        var holds = new ArrayList<Hold>();
        overdue.values().forEach(episode -> holds.add(episode.hold()));
        holds.sort(Comparator.comparing((Hold hold) -> hold.scopeType().wireName()).thenComparing(Hold::scopeId));
        return List.copyOf(holds);
    }

    private Duration deferredSpan(String projectId, WorkflowStatus status, CiWaitRecord waitRecord, Instant now,
            List<SleepSpan> spans) {
        var retryAfter = waitRecord.retryAfter();
        if (retryAfter == null || !retryAfter.isAfter(waitRecord.observedAt())) {
            return Duration.ZERO;
        }
        var end = now.isBefore(retryAfter) ? now : retryAfter;
        if (!end.isAfter(waitRecord.observedAt())) {
            return Duration.ZERO;
        }
        return awakeSpan(projectId, status, waitRecord.observedAt(), end, spans);
    }

    private static Duration nonNegative(Duration duration) {
        return duration.isNegative() ? Duration.ZERO : duration;
    }

    /**
     * The awake span between {@code from} and {@code now}: the wall-clock span less every observed sleep span whose
     * observation interval reaches into it, plus the awake time since the scope's first sighting of that instant. The
     * spawn of a scope at its stored {@code updated_at} uses the progress stamp when the clock seam carries one
     * comparable to this observer.
     */
    private Duration awakeSpan(String projectId, WorkflowStatus status, Instant from, Instant now, List<SleepSpan> spans) {
        var awakeNow = observer.awakeNanos();
        var scopeKey = key(projectId, status);
        var anchor = anchors.computeIfAbsent(scopeKey, ignored -> new ConcurrentHashMap<>())
                .compute(from, (ignored, previous) ->
                        previous != null && previous.from().equals(from)
                                ? previous
                                : new AwakeAnchor(from, awakeNow,
                                Math.max(0L, Duration.between(from, now).toNanos()),
                                overlapNanos(spans, from, now)));
        var awakeSince = Math.max(0L, awakeNow - anchor.awakeNanos());
        var sleepNanos = Math.min(anchor.wallElapsedNanos(), anchor.sleepNanos());
        var elapsedNanos = anchor.wallElapsedNanos() - sleepNanos + awakeSince;
        return Duration.ofNanos(Math.max(0L, elapsedNanos));
    }

    private static long overlapNanos(List<SleepSpan> spans, Instant from, Instant to) {
        long total = 0;
        for (var span : spans) {
            if (span.start().isBefore(to) && span.observedAt().isAfter(from)) {
                total += span.duration().toNanos();
            }
        }
        return total;
    }

    private void pruneAnchors(String key, CiWaitRecord waitRecord) {
        var scopeAnchors = anchors.get(key);
        if (scopeAnchors != null) {
            var keep = new HashSet<Instant>();
            keep.add(waitRecord.lastObservedChange());
            keep.add(waitRecord.since());
            keep.add(waitRecord.observedAt());
            scopeAnchors.keySet().retainAll(keep);
        }
    }

    /** Ends the episode of the scope, if one is open, and announces that the hold cleared by itself. */
    private synchronized void release(String key) {
        release(key, true);
    }

    private synchronized void release(String key, boolean dropAnchors) {
        if (dropAnchors) {
            anchors.remove(key);
        }
        var episode = overdue.remove(key);
        if (episode != null) {
            pendingReleases.computeIfAbsent(key, ignored -> new ConcurrentLinkedQueue<>()).add(episode.hold());
        }
        announcePending(key);
    }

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
        var episode = overdue.get(key);
        if (episode == null || episode.announced()) {
            return;
        }
        operator.holdOpened(episode.hold());
        overdue.computeIfPresent(key, (ignored, current) -> current == episode
                ? new Episode(current.hold(), true, current.occurrence())
                : current);
    }

    private static Hold hold(View view, Wait wait, Cause cause, Instant waitedSince, Instant lastChange,
            Instant since, Effective effective) {
        var status = view.status();
        var expected = wait.expectedDuration();
        var facts = new LinkedHashMap<String, String>();
        if (cause == Cause.NO_CHANGE) {
            facts.put("since_last_change_seconds", Long.toString(effective.noChange().toSeconds()));
        } else {
            facts.put("wait_seconds", Long.toString(effective.longRunning().toSeconds()));
        }
        facts.put("expected_duration_seconds", Long.toString(expected.toSeconds()));
        facts.put("deferred_seconds", Long.toString(wait.deferredByProvider().toSeconds()));
        var awaited = Awaited.builder()
                .kind(Awaited.Kind.WAIT)
                .id(status.state())
                .since(waitedSince)
                .duration(expected)
                .lastObservedChange(lastChange)
                .build();
        return Hold.builder()
                .holdId("overdue:" + scopeType(status).wireName() + ":" + status.scopeId() + ":"
                        + since.toEpochMilli())
                .kind(HoldKind.OVERDUE)
                .cause(cause.holdCause())
                .since(since)
                .tried(List.of())
                .awaited(awaited)
                .scopeType(scopeType(status))
                .scopeId(status.scopeId())
                .state(status.state())
                .callPath(status.callStack().stream().map(WorkflowStatus.CallFrame::callerStateId).toList())
                .instanceVersion(status.instanceVersion())
                .facts(facts)
                .build();
    }

    private static AuditEvent overdueRecord(Hold hold) {
        var awaited = hold.awaited();
        var awaitedDetails = new LinkedHashMap<String, Object>();
        awaitedDetails.put("kind", awaited.kind().wireName());
        awaitedDetails.put("id", awaited.id());
        awaitedDetails.put("since", awaited.since().toString());
        if (awaited.duration() != null) {
            awaitedDetails.put("duration", awaited.duration().toSeconds());
        }
        if (awaited.lastObservedChange() != null) {
            awaitedDetails.put("last_change", awaited.lastObservedChange().toString());
        }
        var ids = hold.correlationIds();
        return AuditEvent.planOverdue(hold.scopeType().wireName(), hold.scopeId(), hold.state(),
                hold.cause().wireName(), WAIT_REASON, awaitedDetails, hold.since(), null,
                ids == null ? null : ids.jobId(), ids == null ? null : ids.queueTaskId(),
                ids == null ? null : ids.generationId());
    }

    private static boolean eligible(View view) {
        var status = view.status();
        return isScope(status) && !TERMINAL_PHASES.contains(status.phase()) && !view.paused() && !view.operatorWait()
                && !view.integrityHeld();
    }

    private static boolean isScope(WorkflowStatus status) {
        return status.scopeType() == JournalScopeType.PLAN || status.scopeType() == JournalScopeType.EPIC;
    }

    private static AuditRecord.Scope scopeType(WorkflowStatus status) {
        return status.scopeType() == JournalScopeType.EPIC ? AuditRecord.Scope.EPIC : AuditRecord.Scope.PLAN;
    }

    private static String key(String projectId, WorkflowStatus status) {
        return projectId + "/" + status.scopeType().wireName() + "/" + status.scopeId();
    }

    private record Effective(Duration noChange, Duration longRunning) {
    }

    private record Episode(Hold hold, boolean announced, String occurrence) {

        private Episode {
            Objects.requireNonNull(hold, "hold");
        }

        Cause cause() {
            return hold.cause() == Hold.Cause.NO_CHANGE ? Cause.NO_CHANGE : Cause.LONG_RUNNING;
        }
    }

    @Builder
    private record AwakeAnchor(Instant from, long awakeNanos, long wallElapsedNanos, long sleepNanos) {
    }
}
