/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The holds of one supervisor's roles at the usage limit of their harness's account (PM-WORK-3, Usage-Limit Hold): a
 * worker that ended without a result and whose output reports the limit with its reset time holds its role on that
 * harness until then, because the work that waits has no defect an attempt could repair.
 * <ul>
 *   <li><em>Begin</em>: {@link #ended} is told of every ended worker, with the reset time its output reported. It holds
 *       for a time that lies ahead by at most {@link #LONGEST_HOLD}; every other time holds nothing, and the end is
 *       handled as every other end.</li>
 *   <li><em>Probe</em>: from the reset on {@link #holds} admits one start, the probe. It is known by its generation, so
 *       a worker that ran since before the hold neither ends nor settles it, and renews nothing while the probe
 *       runs.</li>
 *   <li><em>End</em>: the probe's first call ({@link #firstCall}), the submitted task of a worker that makes no call
 *       ({@link #submitted}), any end of the probe that reports no later reset, a role started with another
 *       configuration ({@link #configured}) and a new enrolment of the harness ({@link #harnessEnrolled}). A later
 *       reset renews the hold instead.</li>
 * </ul>
 * The hold closes no task and counts nothing; the start-failure guard ({@link StartFailureGuard}) stays beside it and
 * counts the ends that are no usage limit. It is kept in memory alone: after a restart the next worker finds the limit
 * again.
 * <p>
 * The monitor of this class is the inner one of the start path and of the calls: no method calls into the supervisor or
 * the task protocol, and the audit record is appended with the monitor released.
 *
 * @since 0.1
 */
public final class UsageLimitHold {

    /** The longest hold; a reset time further ahead is taken for a wrong report. */
    public static final Duration LONGEST_HOLD = Duration.ofSeconds(604_800);

    private static final CuiLogger LOGGER = new CuiLogger(UsageLimitHold.class);

    private static final String ROLE_ARGUMENT = "role";

    private static final String HARNESS_ARGUMENT = "harness";

    private static final String GENERATION_ID_ARGUMENT = "generationId";

    private final AuditSink audit;
    private final InstantSource clock;
    private final Map<Key, State> states = new HashMap<>();

    /** When each harness was enrolled last: a worker started before reports the limit of the enrolment before. */
    private final Map<String, Instant> enrolments = new HashMap<>();

    /**
     * @param audit where a hold that begins or is renewed is handed over
     * @param clock the clock the reset times are measured against
     * @throws NullPointerException if a collaborator is {@code null}
     */
    public UsageLimitHold(AuditSink audit, InstantSource clock) {
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Asks whether a start of the role is held, before it. From the reset time on the first answer is {@code false} and
     * admits that start as the probe; every later one is held until the probe is settled. A caller that is admitted and
     * starts no worker says so ({@link #probeDeclined}).
     *
     * @param role    the role
     * @param harness the harness id of the harness
     * @return whether no worker of the role may start on the harness now
     */
    public synchronized boolean holds(String role, String harness) {
        var key = new Key(role, harness);
        var state = states.get(key);
        if (state == null) {
            return false;
        }
        if (state.probing() || clock.instant().isBefore(state.hold().resetsAt())) {
            return true;
        }
        states.put(key, state.probed(null));
        return false;
    }

    /**
     * Names the worker of the admitted probe. Told before the worker's first call can be recorded.
     *
     * @param role         the role
     * @param harness      the harness id of the harness
     * @param generationId the started worker's generation
     */
    synchronized void started(String role, String harness, String generationId) {
        Objects.requireNonNull(generationId, GENERATION_ID_ARGUMENT);
        states.computeIfPresent(new Key(role, harness),
                (_, state) -> state.awaitsItsProbe() ? state.probed(generationId) : state);
    }

    /**
     * Takes an admitted probe back whose start brought no worker, so the next start is the probe. A probe that runs is
     * left alone.
     *
     * @param role    the role
     * @param harness the harness id of the harness
     */
    synchronized void probeDeclined(String role, String harness) {
        states.computeIfPresent(new Key(role, harness),
                (_, state) -> state.awaitsItsProbe() ? state.waiting() : state);
    }

    /**
     * Records a worker's first call, which ends the hold it was the probe of.
     *
     * @param generationId the worker's generation
     */
    synchronized void firstCall(String generationId) {
        Objects.requireNonNull(generationId, GENERATION_ID_ARGUMENT);
        states.values().removeIf(state -> generationId.equals(state.probe()));
    }

    /**
     * Records that the task a worker served was submitted. It ends the hold the worker was the probe of, and the hold
     * its own end began: the result of a {@code zero_tool} worker is judged from its output and can be accepted between
     * the exit and the end of the attempt. Once the attempt has ended the protocol accepts no result any more.
     *
     * @param generationId the worker's generation
     */
    synchronized void submitted(String generationId) {
        Objects.requireNonNull(generationId, GENERATION_ID_ARGUMENT);
        states.values().removeIf(state -> generationId.equals(state.probe())
                || generationId.equals(state.reportedBy()));
    }

    /**
     * Records the end of a worker and answers whether it ended at the usage limit. A reset time that lies ahead within
     * {@link #LONGEST_HOLD} begins the hold of the role, and a later one than the hold's renews it; both are logged and
     * appended to the audit log once. An earlier or equal one of a worker that ran beside the one that began the hold
     * leaves the hold as it is and is the limit's end too, and so does any reset of a worker beside a probe: the probe
     * alone says how the account stands. For every other end the answer is {@code false}, and the hold the worker was
     * the probe of is over.
     * <p>
     * Whether the worker still owes its result is asked once more, with the hold begun and no monitor held, because its
     * result can be accepted while its output is read: {@link #submitted} either finds the hold or came before that
     * question. A worker whose result was accepted holds nothing.
     *
     * @param generation the ended worker
     * @param resetsAt   the reset time of the refusal the worker's output reported last; {@code null} when it reported
     *                   none, or when the worker did not end without a result
     * @param output     what the worker wrote, whose bounded and redacted tail is shown to the operator
     * @param resultOwed whether no result of the worker was accepted, asked again at the call
     * @return whether the worker ended at the usage limit, so its end counts nowhere
     */
    boolean ended(WorkerGeneration generation, @Nullable Instant resetsAt, String output,
            BooleanSupplier resultOwed) {
        var reported = reported(generation, resetsAt, output);
        if (reported.atTheLimit() && !resultOwed.getAsBoolean()) {
            submitted(generation.generationId());
            return false;
        }
        var begun = reported.begun();
        if (begun != null) {
            LOGGER.warn(WARN.WORKER_STARTS_HELD, begun.role(), begun.harness(), begun.resetsAt(), begun.harnessError());
            // last, with no monitor held: a record the sink refuses costs the hold nothing
            audit.append(AuditEvent.workerStartsHeld(begun.role(), begun.harness(), begun.resetsAt(),
                    begun.harnessError()));
        }
        return reported.atTheLimit();
    }

    private synchronized Reported reported(WorkerGeneration generation, @Nullable Instant resetsAt, String output) {
        var key = new Key(generation.role(), generation.harness());
        var state = states.get(key);
        var probe = state != null && generation.generationId().equals(state.probe());
        if (resetsAt == null || !credible(generation, resetsAt)
                || probe && !resetsAt.isAfter(state.hold().resetsAt())) {
            if (probe) {
                states.remove(key);
            }
            return new Reported(false, null);
        }
        if (state != null && !probe && (state.probing() || !resetsAt.isAfter(state.hold().resetsAt()))) {
            return new Reported(true, null);
        }
        var hold = Hold.builder().role(generation.role()).harness(generation.harness()).resetsAt(resetsAt)
                .harnessError(StartFailureReport.of(generation.role(), generation.harness(), output).detail()).build();
        states.put(key, new State(hold, generation.configurationDigest(), generation.generationId(), false, null));
        return new Reported(true, hold);
    }

    /** Whether the time lies ahead within the bound and speaks of the account the harness is enrolled with now. */
    private boolean credible(WorkerGeneration generation, Instant resetsAt) {
        var now = clock.instant();
        var enrolled = enrolments.get(generation.harness());
        return resetsAt.isAfter(now) && !resetsAt.isAfter(now.plus(LONGEST_HOLD))
                && (enrolled == null || !generation.startedAt().isBefore(enrolled));
    }

    /**
     * Ends every hold of a role whose configuration is another one than that of the worker that reported the limit: the
     * operator may have moved the role to another model, or to another harness, where the old hold keeps nothing back.
     *
     * @param role                the role
     * @param configurationDigest the role's configuration digest in force
     */
    public synchronized void configured(String role, String configurationDigest) {
        Objects.requireNonNull(role, ROLE_ARGUMENT);
        Objects.requireNonNull(configurationDigest, "configurationDigest");
        states.entrySet().removeIf(entry -> entry.getKey().role().equals(role)
                && !entry.getValue().configurationDigest().equals(configurationDigest));
    }

    /**
     * Ends the holds of every role on a harness that was enrolled again, and takes no report of a worker started before.
     *
     * @param harness the harness id of the enrolled harness
     */
    synchronized void harnessEnrolled(String harness) {
        Objects.requireNonNull(harness, HARNESS_ARGUMENT);
        enrolments.put(harness, clock.instant());
        states.keySet().removeIf(key -> key.harness().equals(harness));
    }

    /**
     * The holds that keep a start back now, for the operator's clients and for the choice among roles. A hold whose
     * reset time has passed and whose probe is not under way is left out, because the next task of the role starts.
     *
     * @return the holds in force, by role and harness
     */
    public synchronized List<Hold> inForce() {
        var now = clock.instant();
        return states.values().stream()
                .filter(state -> state.probing() || now.isBefore(state.hold().resetsAt()))
                .map(State::hold)
                .sorted(Comparator.comparing(Hold::role).thenComparing(Hold::harness))
                .toList();
    }

    /**
     * One role held at the usage limit of its harness's account. Operator and audit data, never rendered to a model.
     *
     * @param role         the role
     * @param harness      the harness id of the harness
     * @param resetsAt     when the account serves requests again, as the harness reported it
     * @param harnessError the last lines of the worker that reported it, bounded and redacted
     * @since 0.1
     */
    @Builder
    public record Hold(String role, String harness, Instant resetsAt, String harnessError) {

        /** @throws NullPointerException if a value is {@code null} */
        public Hold {
            Objects.requireNonNull(role, ROLE_ARGUMENT);
            Objects.requireNonNull(harness, HARNESS_ARGUMENT);
            Objects.requireNonNull(resetsAt, "resetsAt");
            Objects.requireNonNull(harnessError, "harnessError");
        }
    }

    /** The role and the harness a hold belongs to. */
    private record Key(String role, String harness) {

        private Key {
            Objects.requireNonNull(role, ROLE_ARGUMENT);
            Objects.requireNonNull(harness, HARNESS_ARGUMENT);
        }
    }

    /** What an ended worker reported: whether it is the limit's end, and the hold it began or renewed. */
    private record Reported(boolean atTheLimit, @Nullable Hold begun) {
    }

    /**
     * A hold and its probe.
     *
     * @param hold                the hold
     * @param configurationDigest the configuration the reporting worker was started with
     * @param reportedBy          the generation that reported the reset time
     * @param probing             whether a probe was admitted and is not settled
     * @param probe               the probe's generation; {@code null} until its worker started
     */
    @Builder
    private record State(Hold hold, String configurationDigest, String reportedBy, boolean probing,
    @Nullable String probe) {

        private boolean awaitsItsProbe() {
            return probing && probe == null;
        }

        private State probed(@Nullable String generationId) {
            return new State(hold, configurationDigest, reportedBy, true, generationId);
        }

        private State waiting() {
            return new State(hold, configurationDigest, reportedBy, false, null);
        }
    }
}
