/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The outcome of answering a finding on its provider: the closed transmission outcome and, unless the outcome is
 * {@link TransmitOutcome#SENT} or {@link TransmitOutcome#PENDING}, the closed reason the transmission did not fully
 * succeed (PM-IMPL-1). The record is provider-neutral; a provider's own failure text is never carried in it.
 *
 * @param outcome the outcome of the transmission
 * @param reason  the reason the transmission did not fully succeed; {@code null} exactly when the outcome is
 *                {@link TransmitOutcome#SENT} or {@link TransmitOutcome#PENDING}
 * @since 0.1
 */
public record Transmission(TransmitOutcome outcome, @Nullable TransmitReason reason) {

    private static final String REASON_NULL_MESSAGE =
            "transmit_reason must be null when transmit_outcome is pending or sent";

    /**
     * @throws NullPointerException     if the outcome is {@code null}
     * @throws IllegalArgumentException if a reason accompanies {@link TransmitOutcome#SENT} or
     *                                  {@link TransmitOutcome#PENDING}, or a transmission that did not fully succeed
     *                                  carries no reason
     */
    public Transmission {
        Objects.requireNonNull(outcome, "outcome");
        boolean notAttemptedOrSent = outcome == TransmitOutcome.PENDING || outcome == TransmitOutcome.SENT;
        if (notAttemptedOrSent && reason != null) {
            throw new IllegalArgumentException(REASON_NULL_MESSAGE);
        }
        if (!notAttemptedOrSent && reason == null) {
            throw new IllegalArgumentException(
                    "transmit_reason must be set when transmit_outcome is neither pending nor sent");
        }
    }
}
