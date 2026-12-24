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
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicToldPort;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The single owner of the mapping of a plan's activity and outcome onto its queue row, and of telling the epic (Model
 * Work § The Epic Is Told; watch PM-WATCH-DISP-37, first half). One table maps every outcome of {@link PlanOutcome} to a
 * row status, and a completeness test derives its expected set from the enum at run time, so a new outcome without a
 * row fails the test (R15 (4)).
 * <p>
 * The activity {@code pausing}, {@code paused} and back to {@code running} on start moves the row to the same status;
 * the outcome {@code released} changes no row. Only a row of the live partition is moved, by an activity and by an
 * outcome alike: a row that is already terminal keeps its status and its {@code updated_at}, so a late act on a plan
 * whose row has been settled does not reopen it.
 * <p>
 * Every plan act calls this seam as its last step, after its own commit and outside its transaction
 * ({@code PlanActivityActs}, {@code PlanEndActs}, and {@code PlanSettingsChange} through the transaction's
 * after-commit actions, which run while the plan's lock is still held). The epic is therefore told only of an act
 * that is durable, and a call that fails leaves the act carried out and the epic untold; a settings change whose call
 * fails on I/O is logged by the commit and reaches no caller. For an ended plan the reconciliation pass of
 * {@code epic.next-work} ({@link EpicReconciliation}) then gives the row the status of this table, and its caller
 * runs the reaction on the end; an untold pause, start or settings change is told by nothing. An orchestrated plan
 * gets one server record in the epic's inbox of the
 * kind the act names (the activity kinds, the cancelled and abandoned outcomes, revisions and settings changes); a
 * detached or non-orchestrated plan appends nothing. The linkage read and the inbox append go through
 * {@link EpicToldPort}.
 *
 * @since 0.1
 */
public final class EpicPlanFollow implements PlanFollow {

    private static final String PLAN_ID_ARGUMENT = "planId";
    private static final String OUTCOME_ARGUMENT = "outcome";
    private static final String ACTIVITY_ARGUMENT = "activity";
    private static final String REASON_ARGUMENT = "reason";
    private static final String CHANNEL_ARGUMENT = "channel";
    private static final String AT_ARGUMENT = "at";

    private final EpicQueueStore rows;
    private final EpicToldPort port;

    /**
     * @param rows the epic's queue store
     * @param port the epic-told port
     */
    public EpicPlanFollow(EpicQueueStore rows, EpicToldPort port) {
        this.rows = Objects.requireNonNull(rows, "rows");
        this.port = Objects.requireNonNull(port, "port");
    }

    /**
     * Maps a plan outcome onto its queue row status; {@link PlanOutcome#RELEASED} changes no row.
     *
     * @param outcome the plan outcome
     * @return the row status, or empty for {@code released}
     */
    public static Optional<EpicQueueRow.Status> statusFor(PlanOutcome outcome) {
        Objects.requireNonNull(outcome, OUTCOME_ARGUMENT);
        return switch (outcome) {
            case MERGED -> Optional.of(EpicQueueRow.Status.MERGED);
            case HANDED_BACK -> Optional.of(EpicQueueRow.Status.HANDED_BACK);
            case NO_CHANGE -> Optional.of(EpicQueueRow.Status.COMPLETED);
            case ABORTED, ABANDONED -> Optional.of(EpicQueueRow.Status.ABANDONED);
            case CANCELLED -> Optional.of(EpicQueueRow.Status.CANCELLED);
            case RETURNED -> Optional.of(EpicQueueRow.Status.RETURNED);
            case RELEASED -> Optional.empty();
        };
    }

    /**
     * Maps a plan activity onto its queue row status.
     *
     * @param activity the plan activity
     * @return the row status
     */
    public static EpicQueueRow.Status statusFor(WorkflowStatus.Activity activity) {
        Objects.requireNonNull(activity, ACTIVITY_ARGUMENT);
        return switch (activity) {
            case RUNNING -> EpicQueueRow.Status.RUNNING;
            case PAUSING -> EpicQueueRow.Status.PAUSING;
            case PAUSED -> EpicQueueRow.Status.PAUSED;
        };
    }

    /**
     * Maps an outcome onto the inbox record kind it tells the epic, if any.
     *
     * @param outcome the outcome
     * @return the message kind, or empty when the outcome tells no epic
     */
    public static Optional<MessageEvent.Kind> inboxKindFor(PlanOutcome outcome) {
        Objects.requireNonNull(outcome, OUTCOME_ARGUMENT);
        return switch (outcome) {
            case CANCELLED -> Optional.of(MessageEvent.Kind.CANCELLED);
            case ABANDONED, ABORTED -> Optional.of(MessageEvent.Kind.ABANDONED);
            case MERGED, HANDED_BACK, NO_CHANGE, RETURNED, RELEASED -> Optional.empty();
        };
    }

    @Override
    public void onActivity(String planId, WorkflowStatus.Activity activity, String channel,
            @Nullable String deviceId, Instant at) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(activity, ACTIVITY_ARGUMENT);
        Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        Objects.requireNonNull(at, AT_ARGUMENT);
        var status = statusFor(activity);
        rows.read(planId).ifPresent(row -> {
            if (row.status().partition() == EpicQueueRow.Partition.LIVE) {
                rows.replace(row.withStatus(status, at));
            }
        });
        var kind = activity == WorkflowStatus.Activity.RUNNING
                ? MessageEvent.Kind.STARTED
                : MessageEvent.Kind.PAUSED;
        appendIfOrchestrated(planId, kind, activity.wireName(), channel, deviceId, at);
    }

    @Override
    public void onOutcome(String planId, PlanOutcome outcome, String reason, String channel,
            @Nullable String deviceId, Instant at) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(outcome, OUTCOME_ARGUMENT);
        Objects.requireNonNull(reason, REASON_ARGUMENT);
        Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        Objects.requireNonNull(at, AT_ARGUMENT);
        var status = statusFor(outcome);
        if (status.isPresent()) {
            rows.read(planId).ifPresent(row -> {
                if (row.status().partition() == EpicQueueRow.Partition.LIVE) {
                    rows.replace(row.withStatus(status.get(), at));
                }
            });
        }
        var kind = inboxKindFor(outcome);
        if (kind.isPresent()) {
            appendIfOrchestrated(planId, kind.get(), reason, channel, deviceId, at);
        }
    }

    @Override
    public void onRevision(String planId, String reason, String channel, @Nullable String deviceId, Instant at) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(reason, REASON_ARGUMENT);
        Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        Objects.requireNonNull(at, AT_ARGUMENT);
        appendIfOrchestrated(planId, MessageEvent.Kind.REVISED, reason, channel, deviceId, at);
    }

    @Override
    public void onSettingsChanged(String planId, String reason, String channel, @Nullable String deviceId,
            Instant at) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(reason, REASON_ARGUMENT);
        Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        Objects.requireNonNull(at, AT_ARGUMENT);
        appendIfOrchestrated(planId, MessageEvent.Kind.SETTINGS_CHANGED, reason, channel, deviceId, at);
    }

    private void appendIfOrchestrated(String planId, MessageEvent.Kind kind, String reason, String channel,
            @Nullable String deviceId, Instant at) {
        if (port.linkage(planId) != EpicLinkage.State.ORCHESTRATED) {
            return;
        }
        var sender = new MessageEvent.Sender(MessageEvent.Scope.PLAN, planId);
        var body = "channel=" + channel + (deviceId == null ? "" : " device=" + deviceId)
                + " reason=" + reason;
        port.appendMessage(at, sender, kind, boundedSummary(reason), body, null);
    }

    private static String boundedSummary(String reason) {
        var normalized = reason.strip();
        var text = normalized.isEmpty() ? "epic follow record" : normalized;
        if (text.codePointCount(0, text.length()) <= 200) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, 200));
    }
}
