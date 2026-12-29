/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Arrays;
import java.util.Optional;

/**
 * The closed set of the wait reasons of a plan (Job Runtime Specification § Wait Attribution, and the {@code wait_reason}
 * enum of {@code metrics.schema.json}): every interval a plan spends waiting carries exactly one of them, and every value
 * is the reason of at least one wait.
 * <p>
 * This is the one enum of the reasons. The typed {@code wait} row of the metrics store, the {@code kind} label of the
 * registry's {@code work.waits} figure and the writer seam of the workflow engine all use it, so a reason can neither be
 * misspelt nor invented at a call site (ADR {@code core-store/107}). The operator's pause and a sleep span of the machine
 * are two reasons, {@code paused} and {@code asleep}: only the first is the operator's own act.
 *
 * @since 0.1
 */
public enum WaitReason {

    /** A build or {@code project_script} job, its wait for a build slot included. */
    BUILD("build"),
    /** A {@code git} job or operation. */
    GIT("git"),
    /** A {@code ci} job or operation and a CI wait. */
    CI("ci"),
    /** The tasks of a {@code job llm} state and the wait of its workers for a model slot. */
    MODEL_JOB("model_job"),
    /** A review-bot rate window or re-review wait. */
    REVIEW_BOT_WINDOW("review_bot_window"),
    /** Every operator wait of the plan: a decision, a waiver request, a consent, a choice. */
    OPERATOR_WAIT("operator_wait"),
    /** The operator's pause, and nothing else. */
    PAUSED("paused"),
    /** A sleep span of the machine the runtime observed; no poll was missed. */
    ASLEEP("asleep"),
    /** The merge-queue landing wait. */
    MERGE_QUEUE("merge_queue"),
    /** The admission wait of the cross-plan merge mutex. */
    MERGE_MUTEX("merge_mutex"),
    /** The backoff before a server retry. */
    SERVER_RETRY("server_retry"),
    /** The time a provider's API rate limit deferred the next observation; never a timeout. */
    PROVIDER_RATE_LIMIT("provider_rate_limit"),
    /** The time a plan holds for a named prerequisite to land. */
    PREREQUISITE("prerequisite"),
    /** The scope held by an integrity breach, recorded not deliberate (the schema's description of the reason). */
    INTEGRITY_HOLD("integrity_hold"),
    /** The plan held by a condition only an act of the operator clears ({@code PendingCondition.awaitsOperator}). */
    CONDITION_HOLD("condition_hold"),
    /** The plan held as stalled, from its last progress to the next one. */
    STALLED("stalled");

    private final String wireName;

    WaitReason(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the reason in a store or a figure's label */
    public String wireName() {
        return wireName;
    }

    /**
     * @return whether an interval of this reason is deliberate — true for the operator wait, the pause, the sleep of
     *         the machine, the prerequisite wait and the review-bot rate window, and false for every poll miss (Job Runtime
     *         Specification § Wait Attribution; the {@code deliberate} member of the {@code wait} row of
     *         {@code metrics.schema.json})
     */
    public boolean deliberate() {
        return switch (this) {
            case OPERATOR_WAIT, PAUSED, ASLEEP, PREREQUISITE, REVIEW_BOT_WINDOW -> true;
            case BUILD, GIT, CI, MODEL_JOB, MERGE_QUEUE, MERGE_MUTEX, SERVER_RETRY, PROVIDER_RATE_LIMIT,
                INTEGRITY_HOLD, CONDITION_HOLD, STALLED -> false;
        };
    }

    /**
     * @param wireName the name of a reason in a store or a label
     * @return the reason of that name; empty if no reason has it
     */
    public static Optional<WaitReason> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
