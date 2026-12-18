/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.spi.ChatReplySink;
import de.planmarshall.core.spi.ChatReplyStopPort;
import de.planmarshall.core.spi.ChatReplyStopPort.StopRequest;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import org.jspecify.annotations.Nullable;

/**
 * The role's reply written into its turn while the {@code chat.reply} job runs (State Catalogue § The Reply as It Is
 * Written; Store Schemas § Chat Records, Chat Turn).
 * <p>
 * Each text entry of the worker's activity is a piece of the reply. The pieces are joined and masked like the
 * activity over the joined text of the reply, with a carry-over window that holds the trailing characters back until
 * no secret pattern can still span the end of a piece; the safe masked prefix is appended to the reply's turn and
 * announced as a {@code delta}. A secret split across two pieces is therefore masked in both the stored turn and the
 * announcement. Each step the reply derives from the activity (a tool call, a tool result, a changed file) is a
 * message key of the turn and never the model's words, announced as a progress. At the end the submitted reply
 * replaces the pieces.
 * <p>
 * The reply is bounded to {@value #REPLY_BOUND_BYTES} bytes of text. A longer reply, or a submitted reply over the
 * bound, ends its job through the {@link ChatReplyStopPort} and fails the turn with the reason {@code too_long},
 * keeping the text written so far. The implicit operator link {@code stop} asks the same port to stop the job and
 * keeps the text so far with the status {@code stopped}; an {@code infeasible} or {@code lost} task ends the turn
 * {@code failed} with its reason. A reply of no event stream ({@code headless.events: null}) sends no pieces and
 * appears whole at its end.
 *
 * @since 0.1
 */
public final class ChatReply implements ChatReplySink {

    /** The chat reply bound: at most 64 KiB of text. */
    public static final int REPLY_BOUND_BYTES = 64 * 1024;

    /**
     * The carry-over window of the joined reply: the trailing characters held back from masking and announcement
     * until they leave the window, so no secret pattern can span the end of a piece.
     */
    public static final int CARRY_OVER = 256;

    /** The step of a tool call the runtime derives from the activity. */
    public static final String STEP_TOOL_CALL = "chat.step.tool_call";

    /** The step of a tool result the runtime derives from the activity. */
    public static final String STEP_TOOL_RESULT = "chat.step.tool_result";

    /** The step of a changed worktree file the runtime derives from the activity. */
    public static final String STEP_FILE_CHANGED = "chat.step.file_changed";

    /**
     * The announcements of the reply's progress to the chat's clients. The assembly implements it; the reply emits
     * the closed event vocabulary of the chat (the chat events of the event catalogue).
     *
     * @since 0.1
     */
    public interface Events {

        /**
         * The reply's turn started (or was restarted after the task was offered to a new worker).
         *
         * @param chatId the chat's id
         * @param turnId the reply turn's id
         */
        void started(ChatId chatId, TurnId turnId);

        /**
         * A masked piece was appended to the reply's turn.
         *
         * @param chatId the chat's id
         * @param turnId the reply turn's id
         * @param piece  the masked piece appended
         */
        void delta(ChatId chatId, TurnId turnId, String piece);

        /**
         * A step was derived from the worker's activity.
         *
         * @param chatId     the chat's id
         * @param turnId     the reply turn's id
         * @param messageKey the step's message key
         */
        void progress(ChatId chatId, TurnId turnId, String messageKey);

        /**
         * The reply's turn ended: answered, stopped or failed, with its final text.
         *
         * @param chatId the chat's id
         * @param turnId the reply turn's id
         * @param turn   the ended turn
         */
        void completed(ChatId chatId, TurnId turnId, ChatTurn turn);
    }

    private final ChatTranscriptStore store;
    private final ChatRecord chat;
    private final Events events;
    private final ChatReplyStopPort stopPort;
    private final boolean untrusted;
    private final StringBuilder raw = new StringBuilder();
    private String emitted = "";
    private @Nullable ChatTurn turn;
    private boolean finished;

    /**
     * @param store     the transcript store the reply's turn is written to
     * @param chat      the chat record the reply belongs to
     * @param events    the announcements of the reply's progress
     * @param stopPort  the port that stops the reply's job
     * @param untrusted whether the reply's text is untrusted and stays plain
     */
    public ChatReply(ChatTranscriptStore store, ChatRecord chat, Events events, ChatReplyStopPort stopPort,
            boolean untrusted) {
        this.store = Objects.requireNonNull(store, "store");
        this.chat = Objects.requireNonNull(chat, "chat");
        this.events = Objects.requireNonNull(events, "events");
        this.stopPort = Objects.requireNonNull(stopPort, "stopPort");
        this.untrusted = untrusted;
    }

    /**
     * Starts the reply's turn, or restarts the streaming reply turn when the task is offered to a new worker and its
     * text so far is cleared and announced again.
     *
     * @return the streaming reply turn
     */
    public ChatTurn begin() {
        turn = store.startReply(chat.chatId(), chat.subject(), chat.scope(), untrusted);
        raw.setLength(0);
        emitted = "";
        finished = false;
        events.started(chat.chatId(), turn.turnId());
        return turn;
    }

    /** @return the reply's turn; empty before it started */
    public Optional<ChatTurn> turn() {
        return Optional.ofNullable(turn);
    }

    @Override
    public void accept(ActivityEntry entry) {
        Objects.requireNonNull(entry, "entry");
        if (finished) {
            return;
        }
        ensureStarted();
        switch (entry.kind()) {
            case TEXT -> appendText(entry.text());
            case TOOL_CALL -> deriveStep(STEP_TOOL_CALL);
            case TOOL_RESULT -> deriveStep(STEP_TOOL_RESULT);
            case FILE_CHANGED -> deriveStep(STEP_FILE_CHANGED);
            default -> {
                // Other activity kinds derive no step of the reply.
            }
        }
    }

    @Override
    public void submitted(String reply, @Nullable String model) {
        Objects.requireNonNull(reply, "reply");
        if (finished) {
            return;
        }
        ensureStarted();
        var masked = mask(reply);
        if (masked.getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES) {
            failTooLong();
            return;
        }
        turn = turn.toBuilder().text(masked).status(ChatTurn.Status.ANSWERED).reason(null)
                .model(model == null ? turn.model() : model).build();
        store.writeTurn(chat.chatId(), chat.subject(), chat.scope(), turn);
        events.completed(chat.chatId(), turn.turnId(), turn);
        finished = true;
    }

    @Override
    public void failed(String reason) {
        Objects.requireNonNull(reason, "reason");
        if (finished) {
            return;
        }
        var failure = switch (reason) {
            case "infeasible" -> ChatTurn.Reason.INFEASIBLE;
            case "lost" -> ChatTurn.Reason.LOST;
            default -> throw new IllegalArgumentException("Not a failure reason of a reply: " + reason);
        };
        ensureStarted();
        turn = turn.toBuilder().status(ChatTurn.Status.FAILED).reason(failure).text(flushMasked()).build();
        store.writeTurn(chat.chatId(), chat.subject(), chat.scope(), turn);
        events.completed(chat.chatId(), turn.turnId(), turn);
        finished = true;
    }

    @Override
    public void stop() {
        if (finished) {
            return;
        }
        ensureStarted();
        askStop();
        turn = turn.toBuilder().status(ChatTurn.Status.STOPPED).reason(null).text(flushMasked()).build();
        store.writeTurn(chat.chatId(), chat.subject(), chat.scope(), turn);
        events.completed(chat.chatId(), turn.turnId(), turn);
        finished = true;
    }

    private void ensureStarted() {
        if (turn == null) {
            begin();
        }
    }

    private void appendText(@Nullable String piece) {
        if (piece == null || piece.isEmpty()) {
            return;
        }
        var prospective = raw.toString() + piece;
        if (mask(prospective).getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES) {
            failTooLong();
            return;
        }
        raw.append(piece);
        emitStable();
    }

    private void deriveStep(String messageKey) {
        var steps = new ArrayList<>(turn.steps());
        steps.add(messageKey);
        turn = turn.toBuilder().steps(List.copyOf(steps)).build();
        store.writeTurn(chat.chatId(), chat.subject(), chat.scope(), turn);
        events.progress(chat.chatId(), turn.turnId(), messageKey);
    }

    private void emitStable() {
        var stable = stableMasked(raw.toString());
        if (!stable.startsWith(emitted) || stable.length() <= emitted.length()) {
            return;
        }
        var piece = stable.substring(emitted.length());
        emitted = stable;
        turn = turn.toBuilder().text(emitted).build();
        store.writeTurn(chat.chatId(), chat.subject(), chat.scope(), turn);
        events.delta(chat.chatId(), turn.turnId(), piece);
    }

    private void failTooLong() {
        askStop();
        turn = turn.toBuilder().status(ChatTurn.Status.FAILED).reason(ChatTurn.Reason.TOO_LONG)
                .text(flushMasked()).build();
        store.writeTurn(chat.chatId(), chat.subject(), chat.scope(), turn);
        events.completed(chat.chatId(), turn.turnId(), turn);
        finished = true;
    }

    private void askStop() {
        switch (stopPort.stop(new StopRequest(chat.chatId(), chat.role(), turn.turnId()))) {
            case ChatReplyStopPort.StopResult.Stopped _ -> {
            }
            case ChatReplyStopPort.StopResult.Refused refused -> throw new IllegalStateException(
                    "The reply's stop was refused: " + refused.reason());
        }
    }

    private String flushMasked() {
        return raw.isEmpty() ? emitted : mask(raw.toString());
    }

    private static String mask(String value) {
        return SecretRedactor.redactText(value).orElse(value);
    }

    /**
     * The safe masked prefix of the joined raw text: the common prefix of its masked form and the masked form of the
     * text before the carry-over window, so nothing inside the window is emitted until its shape can no longer
     * change by a later piece.
     */
    private static String stableMasked(String rawText) {
        var boundary = Math.max(0, rawText.length() - CARRY_OVER);
        if (boundary == 0) {
            return "";
        }
        var masked = mask(rawText);
        var olderMasked = mask(rawText.substring(0, boundary));
        var limit = Math.min(masked.length(), olderMasked.length());
        var common = 0;
        while (common < limit && masked.charAt(common) == olderMasked.charAt(common)) {
            common++;
        }
        return masked.substring(0, common);
    }
}
