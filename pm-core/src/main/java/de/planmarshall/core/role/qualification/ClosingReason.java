/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import java.util.Arrays;
import java.util.Optional;

/**
 * Why an offered item task closed without an answer (Model Work § Grading, An Item without an Answer; PM-WATCH-DISP-77).
 * <p>
 * The reason decides whether the close measured the configuration or the runtime. The enum carries exactly the six
 * reasons a grading weighs. A reason of the model — {@link #ATTEMPTS_SPENT}, {@link #INFEASIBLE}, {@link #ASKED},
 * {@link #INPUT_TOO_LARGE} — is the configuration's own failure and the item is scored {@code 0} and counted as not
 * agreeing. A reason of the runtime — {@link #ROLE_UNAVAILABLE}, {@link #WITHDRAWN} — measured nothing about it, and the
 * item stays ungraded.
 * <p>
 * The task protocol's other lost reasons — {@code role_undefined}, {@code class_mismatch}, {@code role_unqualified},
 * {@code deadline_expired} — have no member here: a grading item's close runs under a qualified role and no deadline. The
 * assembly's {@code ItemTaskOffers} implementation maps the protocol's outcome and lost reason onto these six
 * (owner-register E33); it decides what a reason outside them becomes, and no such decision is a grading close of this
 * enum.
 *
 * @since 0.1
 */
public enum ClosingReason {

    /** The worker asked and did not continue after its question. */
    ASKED("asked", true),

    /** The worker reported the task infeasible. */
    INFEASIBLE("infeasible", true),

    /** No attempt delivered a valid result: the task's re-offers are spent. */
    ATTEMPTS_SPENT("attempts_spent", true),

    /** The item's input did not fit the worker's context. */
    INPUT_TOO_LARGE("input_too_large", true),

    /** The model caller closed the task before any attempt: the role is unavailable. */
    ROLE_UNAVAILABLE("role_unavailable", false),

    /** The task's state or scope ended while the task was open. */
    WITHDRAWN("withdrawn", false);

    private final String wireName;
    private final boolean modelReason;

    ClosingReason(String wireName, boolean modelReason) {
        this.wireName = wireName;
        this.modelReason = modelReason;
    }

    /** @return the name of the reason in a record */
    public String wireName() {
        return wireName;
    }

    /**
     * @return whether the close is the configuration's own failure, so the item is scored {@code 0} and counted as not
     *         agreeing; {@code false} for a close that measured nothing about the configuration
     */
    public boolean modelReason() {
        return modelReason;
    }

    /**
     * @param wireName the name of a reason in a record
     * @return the reason of that name; empty if no reason has it
     */
    public static Optional<ClosingReason> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
