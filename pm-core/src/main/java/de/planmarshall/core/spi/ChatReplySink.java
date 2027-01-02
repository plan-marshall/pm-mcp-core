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

import java.util.List;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.store.ChatTurn;

/**
 * The port through which a running {@code chat.reply} task's worker activity is fed to the reply written into its turn
 * (State Catalogue § The Reply as It Is Written; PM-IMPL-5): {@code pm-workflow}'s chat reply implements it, and the
 * activity pump of the task's worker ({@code pm-runtime}, {@code WorkerActivityPump}) calls {@link #text} and
 * {@link #step} for the lines it reads, in their order; the assembly names the sink of a task to the pump.
 * <p>
 * The sink takes values and no {@link ActivityEntry}: the text of an entry is cut to the activity's bound
 * ({@link ActivityEntry#TEXT_BOUND}) and masked, and a reply is kept whole and masks its own text. So the caller of
 * {@link #text} and {@link #textBlocks} is the one that holds the line of the worker as it was written: a mask laid on a
 * piece first can break the line's document or leave the continuation of a split credential unrecognizable, and the
 * piece would be lost. A reply's text is never logged; the sink appends a piece once no secret can span its end any
 * more, keeping a line's text blocks in their raw pieces until it has applied both the separator-free and line-end
 * masking views over its accumulated text, and derives a step from an activity kind. The reply's end arrives as
 * {@link #submitted}, {@link #failed} or {@link #stop}; each keeps or replaces the turn's text as the specification
 * states.
 *
 * @since 0.1
 */
public interface ChatReplySink {

    /**
     * Feeds one raw piece of the text the model writes, as the harness reported it: neither cut nor masked.
     *
     * @param piece the piece; an empty one changes nothing
     */
    void text(String piece);

    /**
     * Feeds the raw text blocks of one worker line, in their order, as the harness reported them: neither cut nor
     * masked. The sink keeps the boundaries between the blocks, displays them with a line end, and masks the
     * separator-free and line-end views before adding the line ends.
     *
     * @param blocks the raw text blocks of one line; one or more, none null
     */
    void textBlocks(List<String> blocks);

    /**
     * Feeds one activity of the worker that is no text of the reply.
     *
     * @param kind the kind of the activity; a kind that is no step of a reply changes nothing
     */
    void step(ActivityEntry.Kind kind);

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
