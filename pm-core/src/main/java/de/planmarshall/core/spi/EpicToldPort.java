/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.MessageEvent;

/**
 * The port through which the epic-follow logic reads a plan's epic linkage and appends one server record to the epic's
 * inbox (Model Work § The Epic Is Told). The assembly fills it from the linkage resolver and from the epic inbox in the
 * resolved ledger directory, so the workflow engine holds no hard edge to either.
 *
 * @since 0.1
 */
public interface EpicToldPort {

    /**
     * @param planId the plan
     * @return the plan's epic linkage
     */
    EpicLinkage.State linkage(String planId);

    /**
     * Appends one server record to the plan's epic inbox. The caller calls this only for an orchestrated linkage.
     *
     * @param at      when the record was created
     * @param sender  who sent the record
     * @param kind    the message kind
     * @param summary the one-line summary, carrying the reason
     * @param body    the body, carrying the channel and the device; {@code null} when none
     * @param payload the raw payload; {@code null} when none
     * @return the appended event
     */
    MessageEvent appendMessage(Instant at, MessageEvent.Sender sender, MessageEvent.Kind kind, String summary,
            @Nullable String body, @Nullable String payload);
}
