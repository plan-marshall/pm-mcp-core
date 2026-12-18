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

import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.store.ChatTurn;

/**
 * The port through which the assembly feeds a running {@code chat.reply} task's worker activity to the reply written
 * into its turn (State Catalogue § The Reply as It Is Written; PM-IMPL-5): {@code pm-workflow}'s chat reply
 * implements it, and the assembly wires the worker's mapped activity (from the activity pump and event mapper) to it.
 * <p>
 * A reply's text is never logged; the sink appends a text entry's piece through the masking carry-over window and
 * derives a step from every other activity kind it reads. The reply's end arrives as {@link #submitted}, {@link
 * #failed} or {@link #stop}; each keeps or replaces the turn's text as the specification states.
 *
 * @since 0.1
 */
public interface ChatReplySink {

    /**
     * Feeds one mapped activity entry of the chat-reply task to the reply being written.
     *
     * @param entry the activity entry
     */
    void accept(ActivityEntry entry);

    /**
     * Ends the reply as answered: the submitted reply replaces the streamed pieces and becomes the turn's text.
     *
     * @param reply the reply the role submitted
     * @param model the model that wrote it, or {@code null} when unknown
     */
    void submitted(String reply, @Nullable String model);

    /**
     * Records a reference the role's reply names (an operator act or a hold) on the reply's turn.
     *
     * @param ref the reference
     */
    void referenced(ChatTurn.Ref ref);

    /**
     * Ends the reply as failed ({@code infeasible} or {@code lost}), keeping the text written so far with the reason.
     *
     * @param reason the failure reason, {@code infeasible} or {@code lost}
     */
    void failed(String reason);

    /**
     * Ends the reply by the operator's implicit link {@code stop}: the reply's job is stopped and the text written so
     * far is kept with the status {@code stopped}.
     */
    void stop();
}
