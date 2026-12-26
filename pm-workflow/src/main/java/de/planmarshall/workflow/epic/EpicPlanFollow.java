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
 * {@code epic.next-work} ({@link EpicReconciliation}) then gives the row the status of this table and appends the
 * missing record, and its caller runs the reaction on the end; for a live plan the pass sets the row to the plan's
 * activity, and the record of an untold pause, start or settings change is made up by nothing. An orchestrated plan
 * gets one server record in the epic's inbox of the
 * kind the act names (the activity kinds, the cancelled and abandoned outcomes, revisions and settings changes); a
 * plan of any other linkage appends nothing and moves no row. The record and the row are written under one hold of the
 * epic's lock, the record first, so a pass never sees the one without the other while an act tells the epic; where the
 * row has the outcome's status already, a pass has told the epic of the end and nothing is appended. The linkage read and
 * the inbox append go through {@link EpicToldPort}.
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

    /** The characters of the reason a one-line summary holds. */
    private static final int SUMMARY_LENGTH = 200;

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
        if (!orchestrated(planId)) {
            return;
        }
        var kind = activity == WorkflowStatus.Activity.RUNNING
                ? MessageEvent.Kind.STARTED
                : MessageEvent.Kind.PAUSED;
        follow(planId, statusFor(activity), at,
                () -> append(planId, kind, activity.wireName(), channel, deviceId, at));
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
        if (status.isEmpty() || !orchestrated(planId)) {
            return;
        }
        var kind = inboxKindFor(outcome);
        follow(planId, status.get(), at,
                () -> kind.ifPresent(told -> append(planId, told, reason, channel, deviceId, at)));
        if (status.get().partition() == EpicQueueRow.Partition.TERMINAL_SHIPPED) {
            PrerequisiteHolds.lift(rows, at);
        }
    }

    /**
     * Tells the epic and moves a live row under one hold of the epic's lock; without a row the epic is told alone.
     *
     * @param tell appends the record; not called where the row is terminal with this status already
     */
    private void follow(String planId, EpicQueueRow.Status status, Instant at, Runnable tell) {
        var row = rows.update(planId, stored -> {
            var live = stored.status().partition() == EpicQueueRow.Partition.LIVE;
            if (live || stored.status() != status) {
                tell.run();
            }
            return live ? stored.withStatus(status, at) : stored;
        });
        if (row.isEmpty()) {
            tell.run();
        }
    }

    private boolean orchestrated(String planId) {
        return port.linkage(planId) == EpicLinkage.State.ORCHESTRATED;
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
        if (orchestrated(planId)) {
            append(planId, kind, reason, channel, deviceId, at);
        }
    }

    private void append(String planId, MessageEvent.Kind kind, String reason, String channel,
            @Nullable String deviceId, Instant at) {
        port.appendMessage(at, new MessageEvent.Sender(MessageEvent.Scope.PLAN, planId), kind,
                boundedSummary(reason), body(reason, channel, deviceId), null);
    }

    /** The body of a server record of an act: its channel, its device and the reason, cut to the length of a body. */
    static String body(String reason, String channel, @Nullable String deviceId) {
        return cut("channel=" + channel + (deviceId == null ? "" : " device=" + deviceId) + " reason=" + reason,
                MessageEvent.BODY_MAX_LENGTH);
    }

    /** The one-line summary of a server record of an act: the reason, cut to the length a summary admits. */
    static String boundedSummary(String reason) {
        var normalized = reason.strip();
        return cut(normalized.isEmpty() ? "epic follow record" : normalized, SUMMARY_LENGTH);
    }

    private static String cut(String text, int codePoints) {
        return text.codePointCount(0, text.length()) <= codePoints ? text
                : text.substring(0, text.offsetByCodePoints(0, codePoints));
    }
}
