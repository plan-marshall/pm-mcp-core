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


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The seam through which the plan acts tell the epic of an operator act or outcome (Model Work § The Epic Is Told).
 * {@link EpicPlanFollow} is the production owner; a plan act calls it with its act's outcome, reason, channel and
 * device.
 *
 * @since 0.1
 */
public interface PlanFollow {

    /**
     * Records the plan's activity change.
     *
     * @param planId   the plan
     * @param activity the new activity
     * @param channel  the act's channel
     * @param deviceId the paired device, or {@code null}
     * @param at       the instant
     */
    void onActivity(String planId, WorkflowStatus.Activity activity, String channel, @Nullable String deviceId,
            Instant at);

    /**
     * Records the plan's outcome.
     *
     * @param planId  the plan
     * @param outcome the outcome
     * @param reason  the operator's reason
     * @param channel the act's channel
     * @param deviceId the paired device, or {@code null}
     * @param at      the instant
     */
    void onOutcome(String planId, PlanOutcome outcome, String reason, String channel, @Nullable String deviceId,
            Instant at);

    /**
     * Records an accepted revision of the plan.
     *
     * @param planId   the plan
     * @param reason   the reason of the revision
     * @param channel  the act's channel
     * @param deviceId the paired device, or {@code null}
     * @param at       the instant
     */
    void onRevision(String planId, String reason, String channel, @Nullable String deviceId, Instant at);

    /**
     * Records a change of the plan's settings.
     *
     * @param planId   the plan
     * @param reason   the reason of the change
     * @param channel  the act's channel
     * @param deviceId the paired device, or {@code null}
     * @param at       the instant
     */
    void onSettingsChanged(String planId, String reason, String channel, @Nullable String deviceId, Instant at);
}
