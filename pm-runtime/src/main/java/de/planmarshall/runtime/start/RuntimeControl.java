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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.api.event.EventName;
import de.planmarshall.api.system.PostStopAction;
import de.planmarshall.api.system.StopAction;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;

/**
 * The logic the operator's three acts call: stop, withdraw and restart (doc/specification/runtime-lifecycle/
 * 01-startup-recovery-drain.adoc, Drain, Stop &amp; Upgrade; Store Schemas § Machine State Records; Event Catalogue).
 * Each act checks the caller's privilege through the operator-channel check of the runtime, a port the assembly
 * implements ({@link OperatorChannelCheck}); an unprivileged caller is refused and nothing is appended and no state
 * changes.
 * <p>
 * A privileged stop appends the {@code operator} audit record {@code runtime_stop_requested} with the channel and
 * {@code when} and {@code then}, starts the drain with that ask and announces the matching event ({@code runtime.
 * draining} for {@code drain}, {@code runtime.stopping} for {@code now}). A privileged restart is the stop with
 * {@code then: restart}: the same record and event, and {@link RuntimeRestart} finishes the restart once the drain has
 * ended. A privileged withdrawal appends {@code runtime_stop_withdrawn} with the channel and announces
 * {@code runtime.drain_withdrawn}; a drain that cannot be withdrawn is refused with the drain's own reason and appends
 * nothing. A withdrawal whose participant failed to readmit returns the runtime to {@code running} as the accepted
 * withdrawal it is, and both its audit record and its announcement name the failed participant under
 * {@value #FAILED_PARTICIPANTS}. Each accepted act announces its event once.
 *
 * @since 0.1
 */
public final class RuntimeControl {

    /** The refusal of a caller that the operator-channel check did not admit. */
    public static final String NOT_PRIVILEGED = "not_privileged";

    /** The refusal of a stop or restart whose post-stop action conflicts with the running drain. */
    public static final String DRAIN_CONFLICT = "drain_conflict";

    /** The detail name of the participants whose readmission failed on a withdrawal. */
    public static final String FAILED_PARTICIPANTS = "failed_participants";

    private final RuntimeDrain drain;
    private final AuditSink audit;
    private final EventAnnouncer events;
    private final OperatorChannelCheck privilege;

    /**
     * The caller of an operator act: the channel and, on the {@code web} channel, the paired device.
     *
     * @param channel  the channel of the act: {@code cli} or {@code web}
     * @param deviceId the paired device of a {@code web} act, {@code null} on the other channels
     * @since 0.1
     */
    public record Caller(String channel, @Nullable String deviceId) {

        /**
         * Validates the channel.
         *
         * @throws NullPointerException     if the channel is {@code null}
         * @throws IllegalArgumentException if the channel is blank
         */
        public Caller {
            Objects.requireNonNull(channel, "channel");
            if (channel.isBlank()) {
                throw new IllegalArgumentException("the channel must not be blank");
            }
        }
    }

    /**
     * The operator-channel privilege check of the runtime, implemented by the assembly.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface OperatorChannelCheck {

        /**
         * @param caller the caller of the operator act
         * @return {@code true} when the caller is privileged for the act
         */
        boolean permitted(Caller caller);
    }

    /**
     * The port that announces a runtime-wide event to every open event stream, implemented by the assembly.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface EventAnnouncer {

        /**
         * Announces an event with its details, such as the failed participants of a withdrawal; this is the one
         * abstract method, so every implementation carries the details of an event. An implementation may fail with
         * any runtime exception; when the drain's listener announces {@code runtime.draining} and throws, the drain
         * logs the fault and announces the changed running list again on a later poll, never stopping the watcher.
         *
         * @param event   the event to announce
         * @param details the details of the event, by name
         */
        void announce(EventName event, Map<String, Object> details);

        /**
         * Announces an event without details.
         *
         * @param event the event to announce
         */
        default void announce(EventName event) {
            announce(event, Map.of());
        }
    }

    /**
     * The result of an operator act.
     *
     * @param accepted whether the act was accepted
     * @param refusal  the refusal reason when the act was not accepted, {@code null} otherwise
     * @since 0.1
     */
    public record Result(boolean accepted, @Nullable String refusal) {

        /**
         * @return an accepted act
         */
        public static Result ok() {
            return new Result(true, null);
        }

        /**
         * @param reason why the act was refused
         * @return a refused act
         */
        public static Result refused(String reason) {
            return new Result(false, Objects.requireNonNull(reason, "reason"));
        }
    }

    /**
     * @param drain     the runtime drain the acts control
     * @param audit     where the operator records are handed over
     * @param events    the port that announces the runtime-wide events
     * @param privilege the operator-channel check of the runtime
     * @throws NullPointerException if an argument is {@code null}
     */
    public RuntimeControl(RuntimeDrain drain, AuditSink audit, EventAnnouncer events,
            OperatorChannelCheck privilege) {
        this.drain = Objects.requireNonNull(drain, "drain");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.events = Objects.requireNonNull(events, "events");
        this.privilege = Objects.requireNonNull(privilege, "privilege");
        // a changed list of what still runs is announced again under the same runtime.draining event
        drain.setListener(_ -> events.announce(EventName.RUNTIME_DRAINING));
    }

    /**
     * The operator's stop: drains by {@code when} and does {@code then} after the drain.
     *
     * @param caller the caller of the act
     * @param when   {@link StopAction#DRAIN} or {@link StopAction#NOW}
     * @param then   {@link PostStopAction#EXIT} or {@link PostStopAction#RESTART}
     * @return the result of the act
     * @throws NullPointerException if an argument is {@code null}
     */
    public Result stop(Caller caller, StopAction when, PostStopAction then) {
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(when, "when");
        Objects.requireNonNull(then, "then");
        if (!privilege.permitted(caller)) {
            return Result.refused(NOT_PRIVILEGED);
        }
        var ask = RuntimeDrain.Ask.operator(when, then);
        if (!drain.accepts(ask)) {
            return Result.refused(DRAIN_CONFLICT);
        }
        audit.append(stopRequested(caller, when, then));
        events.announce(when == StopAction.NOW ? EventName.RUNTIME_STOPPING : EventName.RUNTIME_DRAINING);
        drain.begin(ask);
        return Result.ok();
    }

    /**
     * The operator's restart: the stop with {@code then: restart}.
     *
     * @param caller the caller of the act
     * @param when   {@link StopAction#DRAIN} or {@link StopAction#NOW}
     * @return the result of the act
     * @throws NullPointerException if an argument is {@code null}
     */
    public Result restart(Caller caller, StopAction when) {
        return stop(caller, when, PostStopAction.RESTART);
    }

    /**
     * The operator's withdrawal of a drain the operator asked while its wait runs.
     *
     * @param caller the caller of the act
     * @return the result of the act; refused with {@link RuntimeDrain#NOT_WITHDRAWABLE} when the drain cannot be
     *         withdrawn
     * @throws NullPointerException if the caller is {@code null}
     */
    public Result withdraw(Caller caller) {
        Objects.requireNonNull(caller, "caller");
        if (!privilege.permitted(caller)) {
            return Result.refused(NOT_PRIVILEGED);
        }
        var withdrawal = drain.withdraw();
        if (!withdrawal.withdrawn()) {
            return Result.refused(withdrawal.reason());
        }
        audit.append(stopWithdrawn(caller, withdrawal));
        if (withdrawal.failedReadmit().isEmpty()) {
            events.announce(EventName.RUNTIME_DRAIN_WITHDRAWN);
        } else {
            events.announce(EventName.RUNTIME_DRAIN_WITHDRAWN,
                    Map.of(FAILED_PARTICIPANTS, List.copyOf(withdrawal.failedReadmit())));
        }
        return Result.ok();
    }

    private static AuditEvent stopRequested(Caller caller, StopAction when, PostStopAction then) {
        var details = channelDetails(caller);
        details.put("when", when.value());
        details.put("then", then.value());
        return new AuditEvent("runtime_stop_requested", AuditEvent.CATEGORY_OPERATOR, AuditEvent.OUTCOME_SUCCEEDED,
                details);
    }

    private static AuditEvent stopWithdrawn(Caller caller, RuntimeDrain.Withdrawal withdrawal) {
        var details = channelDetails(caller);
        if (!withdrawal.failedReadmit().isEmpty()) {
            details.put(FAILED_PARTICIPANTS, List.copyOf(withdrawal.failedReadmit()));
        }
        return new AuditEvent("runtime_stop_withdrawn", AuditEvent.CATEGORY_OPERATOR, AuditEvent.OUTCOME_SUCCEEDED,
                details);
    }

    private static LinkedHashMap<String, Object> channelDetails(Caller caller) {
        var details = new LinkedHashMap<String, Object>();
        details.put(AuditEvent.DETAIL_CHANNEL, caller.channel());
        if (caller.deviceId() != null) {
            details.put(AuditEvent.DETAIL_DEVICE_ID, caller.deviceId());
        }
        return details;
    }
}
