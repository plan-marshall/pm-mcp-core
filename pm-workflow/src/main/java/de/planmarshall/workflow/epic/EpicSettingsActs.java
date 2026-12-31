/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIdentityStore;
import de.planmarshall.core.store.EpicMark;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * The operator's settings acts on an epic (Model Work § An Epic's Actions; PM-WF-23): the automatic toggle, a change of
 * {@code overlap_max_files}, and a change or a raise by one of {@code parallelization_scope}. Each act is one audited
 * header write through {@link EpicHeader#withSettings} inside the single read-modify-write
 * {@link EpicHeaderStore#update}, so every other header member stays unchanged and two acts in a row never lose one
 * another (R14).
 * <p>
 * Each act is refused on an ended epic by {@link EpicActGuard}: the guard is checked on the stored header inside the
 * transaction, so a concurrent archive cannot slip between the check and the write. An applied act answers the epic's
 * new header, the audit record of the write and the {@code operator_action} event value that re-enters
 * {@code epic.next-work}.
 * <p>
 * The identity mark act {@link #setIdentityMark} is not a header write: it delegates to
 * {@link EpicIdentityActs#changeInSettings}, which holds the epic lock, reads and guards the header and writes the
 * epic's machine-side identity record under that same lock.
 *
 * @since 0.1
 */
public final class EpicSettingsActs {

    /** The event value that re-enters {@code epic.next-work} after an operator act. */
    public static final String OPERATOR_ACTION = "operator_action";

    /** The audit event name of an epic settings write. */
    public static final String AUDIT_EVENT = "epic_settings_changed";

    /** The refusal of a value outside the bounds EffectiveConfigKeys declares. */
    public static final String VALUE_OUT_OF_BOUNDS = "value_out_of_bounds";

    private final EpicHeaderStore store;
    @Nullable
    private final String machineTerminalReason;
    private final boolean projectReleased;

    /**
     * @param store                 the header store of the epic
     * @param machineTerminalReason the machine scope's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     */
    public EpicSettingsActs(EpicHeaderStore store, @Nullable String machineTerminalReason, boolean projectReleased) {
        this.store = Objects.requireNonNull(store, "store");
        this.machineTerminalReason = machineTerminalReason;
        this.projectReleased = projectReleased;
    }

    /**
     * Toggles {@code auto_start}.
     *
     * @param channel  the act's channel
     * @param deviceId the paired device; {@code null} on the cli channel
     * @param at       the instant of the act
     * @return the applied write or the refusal
     */
    public Result toggleAuto(String channel, @Nullable String deviceId, Instant at) {
        return apply(EpicAct.AUTOMATIC_SWITCH, "toggle_auto", channel, deviceId, at,
                header -> header.withSettings(header.parallelizationScope(), !header.autoStart(),
                        header.overlapMaxFiles()));
    }

    /**
     * Changes {@code overlap_max_files}.
     *
     * @param value    the new limit, 0 to 20
     * @param channel  the act's channel
     * @param deviceId the paired device; {@code null} on the cli channel
     * @param at       the instant of the act
     * @return the applied write or the refusal
     */
    public Result changeOverlapMaxFiles(int value, String channel, @Nullable String deviceId, Instant at) {
        if (value < 0 || value > EpicSettings.OVERLAP_MAX_FILES_BOUND) {
            return new Refused(VALUE_OUT_OF_BOUNDS);
        }
        return apply(EpicAct.SETTINGS, "overlap_max_files", channel, deviceId, at,
                header -> header.withSettings(header.parallelizationScope(), header.autoStart(), value));
    }

    /**
     * Changes {@code parallelization_scope} to the given value.
     *
     * @param value    the new scope, at least 1
     * @param channel  the act's channel
     * @param deviceId the paired device; {@code null} on the cli channel
     * @param at       the instant of the act
     * @return the applied write or the refusal
     */
    public Result changeScope(int value, String channel, @Nullable String deviceId, Instant at) {
        if (value < 1) {
            return new Refused(VALUE_OUT_OF_BOUNDS);
        }
        return apply(EpicAct.SETTINGS, "parallelization_scope", channel, deviceId, at,
                header -> header.withSettings(value, header.autoStart(), header.overlapMaxFiles()));
    }

    /**
     * Raises {@code parallelization_scope} by one.
     *
     * @param channel  the act's channel
     * @param deviceId the paired device; {@code null} on the cli channel
     * @param at       the instant of the act
     * @return the applied write or the refusal
     */
    public Result raiseScope(String channel, @Nullable String deviceId, Instant at) {
        return apply(EpicAct.SETTINGS, "raise_scope", channel, deviceId, at,
                header -> header.withSettings(header.parallelizationScope() + 1, header.autoStart(),
                        header.overlapMaxFiles()));
    }

    /**
     * Changes the epic's identity mark in its settings. The guard of an ended epic (its header lifecycle terminal or
     * its machine scope recording a terminal reason), the pair check among the active epics of the project and the
     * write of the epic's machine-side record are one atomic step under the epic lock in
     * {@link EpicIdentityActs#changeInSettings}; an ended epic refuses with {@code epic_ended}, a released project with
     * {@code project_released} before it, and keeps its stored mark.
     *
     * @param identity    the store of the epic's machine-side identity record
     * @param requested   the new identity mark
     * @param epics       the epics of the project, this epic and ended ones included
     * @param events      where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     * @throws StoreRefusal         if the epic's header is absent or unreadable
     */
    public EpicIdentityActs.Result setIdentityMark(EpicIdentityStore identity, EpicMark requested,
            List<EpicIdentityActs.ProjectEpic> epics, IdentityMarkAnnouncer events) {
        Objects.requireNonNull(identity, "identity");
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(epics, "epics");
        Objects.requireNonNull(events, "events");
        return EpicIdentityActs.changeInSettings(identity, store, machineTerminalReason, projectReleased, requested,
                epics, events);
    }

    private Result apply(EpicAct act, String operation, String channel, @Nullable String deviceId, Instant at,
            UnaryOperator<EpicHeader> change) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(at, "at");
        try {
            var updated = store.update(current -> {
                var refusal = EpicActGuard.refusal(current, machineTerminalReason, projectReleased, act);
                if (refusal.isPresent()) {
                    throw new ActRefused(refusal.get());
                }
                return change.apply(current);
            });
            var details = new LinkedHashMap<String, Object>();
            details.put("epic_id", updated.epicId());
            details.put("operation", operation);
            details.put("parallelization_scope", updated.parallelizationScope());
            details.put("auto_start", updated.autoStart());
            details.put("overlap_max_files", updated.overlapMaxFiles());
            details.put("channel", channel);
            if (deviceId != null) {
                details.put("device_id", deviceId);
            }
            details.put("at", at.toString());
            var audit = AuditEvent.builder()
                    .event(AUDIT_EVENT)
                    .category(AuditEvent.CATEGORY_TRANSITION)
                    .outcome(AuditEvent.OUTCOME_SUCCEEDED)
                    .details(Map.copyOf(details))
                    .build();
            return new Applied(updated, audit, OPERATOR_ACTION);
        } catch (ActRefused refused) {
            return new Refused(refused.refusal.wireName());
        }
    }

    /** What one settings act answers: the applied write or the refusal. */
    public sealed interface Result permits EpicSettingsActs.Applied, EpicSettingsActs.Refused {
    }

    /**
     * The act was written.
     *
     * @param header         the epic's new header
     * @param audit          the audit record of the write
     * @param operatorAction the event value that re-enters {@code epic.next-work}
     * @since 0.1
     */
    public record Applied(EpicHeader header, AuditEvent audit, String operatorAction) implements Result {

        /** @throws NullPointerException if a component is {@code null} */
        public Applied {
            Objects.requireNonNull(header, "header");
            Objects.requireNonNull(audit, "audit");
            Objects.requireNonNull(operatorAction, "operatorAction");
        }
    }

    /**
     * The act was refused.
     *
     * @param refusal the refusal code
     * @since 0.1
     */
    public record Refused(String refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    private static final class ActRefused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final PlanActRefusal refusal;

        private ActRefused(PlanActRefusal refusal) {
            super(null, null, false, false);
            this.refusal = refusal;
        }
    }
}
