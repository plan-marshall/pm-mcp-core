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


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BuildLogText;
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

/**
 * The role's reply written into its turn while the {@code chat.reply} job runs (State Catalogue § The Reply as It Is
 * Written; Store Schemas § Chat Records, Chat Turn).
 * <p>
 * Each text entry of the worker's activity is a piece of the reply. The pieces are joined in memory; only complete
 * tokens (up to and including a whitespace delimiter) are masked like the activity over the joined text and released
 * to the turn and the {@code delta} announcement. The trailing token is held back until a delimiter closes it, and an
 * open credential (a quoted value, an authorization header, a private-key block) until it ends
 * ({@link SecretRedactor#redactGrowing(String)}), so no part of a secret is announced or stored, however the pieces cut
 * it. What is still held when the reply is stopped, fails or passes its bound is left out of the turn, since it may be
 * the start of a secret. Each step the reply derives from the activity (a
 * tool call, a tool result, a changed file) is a message key of the turn and never the model's words, announced as a
 * progress. A reference the role names is collected and, once the submit has checked every act against the acts its
 * subject offers ({@link ChatActReference}), stored on the answered turn; a submit naming an unoffered act is refused
 * {@code invalid_arguments} and writes nothing. At the end the submitted reply replaces the pieces.
 * <p>
 * The reply is bounded to {@value #REPLY_BOUND_BYTES} bytes of masked text and of raw text. A longer reply, or a
 * submitted reply over the bound, ends its job through the {@link ChatReplyStopPort} and fails the turn with the
 * reason {@code too_long}, keeping the text written so far. The implicit operator link {@code stop} asks the same
 * port to stop the job and keeps the text so far with the status {@code stopped}; an {@code infeasible} or
 * {@code lost} task ends the turn {@code failed} with its reason. A reply of no event stream ({@code headless.events:
 * null}) sends no pieces and appears whole at its end. The terminal state is persisted before its announcement and
 * every entry point is serialized on the reply, so an activity callback, a submission and a stop never interleave
 * or update a terminal turn.
 *
 * @since 0.1
 */
public final class ChatReply implements ChatReplySink {

    /** The chat reply bound: at most 64 KiB of text. */
    public static final int REPLY_BOUND_BYTES = 64 * 1024;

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
    private final ChatActReference.OfferedActs offered;
    private final List<ChatTurn.Ref> named = new ArrayList<>();
    private final StringBuilder raw = new StringBuilder();
    private String emitted = "";
    private @Nullable ChatTurn turn;
    private boolean finished;

    /** Whether a piece passed the bound: the reply has a hole then and takes no text behind it. */
    private boolean overflowed;

    /**
     * @param store     the transcript store the reply's turn is written to
     * @param chat      the chat record the reply belongs to
     * @param events    the announcements of the reply's progress
     * @param stopPort  the port that stops the reply's job
     * @param untrusted whether the reply's text is untrusted and stays plain
     * @param offered   the acts the clients offer on a subject, against which the reply's act references are checked
     */
    public ChatReply(ChatTranscriptStore store, ChatRecord chat, Events events, ChatReplyStopPort stopPort,
            boolean untrusted, ChatActReference.OfferedActs offered) {
        this.offered = Objects.requireNonNull(offered, "offered");
        this.store = Objects.requireNonNull(store, "store");
        this.chat = Objects.requireNonNull(chat, "chat");
        this.events = Objects.requireNonNull(events, "events");
        this.stopPort = Objects.requireNonNull(stopPort, "stopPort");
        this.untrusted = untrusted;
    }

    /**
     * Starts the reply's turn, or restarts the streaming reply turn when the task is offered to a new worker and its
     * text and steps so far are cleared and announced again.
     *
     * @return the streaming reply turn
     */
    public synchronized ChatTurn begin() {
        var streaming = turn != null && !finished ? store.restartReply(chat.chatId(), chat.subject(), chat.scope(),
                turn.turnId()) : store.startReply(chat.chatId(), chat.subject(), chat.scope(), untrusted);
        turn = streaming;
        named.clear();
        raw.setLength(0);
        emitted = "";
        finished = false;
        overflowed = false;
        events.started(chat.chatId(), turn.turnId());
        return turn;
    }

    /** @return the reply's turn; empty before it started */
    public synchronized Optional<ChatTurn> turn() {
        return Optional.ofNullable(turn);
    }

    @Override
    public synchronized void text(String piece) {
        Objects.requireNonNull(piece, "piece");
        if (finished) {
            return;
        }
        ensureStarted();
        appendText(piece);
    }

    @Override
    public synchronized void step(ActivityEntry.Kind kind) {
        Objects.requireNonNull(kind, "kind");
        if (finished) {
            return;
        }
        ensureStarted();
        switch (kind) {
            case TOOL_CALL -> deriveStep(STEP_TOOL_CALL);
            case TOOL_RESULT -> deriveStep(STEP_TOOL_RESULT);
            case FILE_CHANGED -> deriveStep(STEP_FILE_CHANGED);
            default -> {
                // Other activity kinds derive no step of the reply.
            }
        }
    }

    @Override
    public synchronized void referenced(ChatTurn.Ref ref) {
        Objects.requireNonNull(ref, "ref");
        if (finished) {
            return;
        }
        ensureStarted();
        named.add(ref);
    }

    /**
     * {@inheritDoc}
     * <p>
     * The references {@link #referenced(ChatTurn.Ref)} collected are checked as {@link #submit} checks them: a reply
     * that names an act its subject does not offer is not answered and its turn stays open.
     */
    @Override
    public synchronized void submitted(String reply, @Nullable String model) {
        submit(reply, model, List.of());
    }

    /**
     * The reply's submit: its act references are checked against the acts their subjects offer, and only then the
     * submitted reply replaces the streamed pieces and the references are stored on the answered turn. A refused
     * submit writes nothing, so the turn stays open and the role may submit again; the act itself is never carried
     * out (State Catalogue, The Role Names an Act).
     *
     * @param reply the reply the role submitted
     * @param model the model that wrote it, or {@code null} when unknown
     * @param refs  the references the submit names, beside those the sink collected
     * @return accepted when the reply is the turn's answer, the refusal {@code invalid_arguments}, or not answered
     *         when the reply passed the reply bound or the turn had ended
     */
    public synchronized ChatActReference.Verdict submit(String reply, @Nullable String model,
            List<ChatTurn.Ref> refs) {
        Objects.requireNonNull(reply, "reply");
        Objects.requireNonNull(refs, "refs");
        if (finished) {
            return new ChatActReference.Verdict.NotAnswered(ChatActReference.Verdict.NotAnswered.TURN_ENDED);
        }
        var all = new ArrayList<>(named);
        all.addAll(refs);
        var verdict = ChatActReference.check(all, offered);
        if (verdict instanceof ChatActReference.Verdict.Refused) {
            named.clear();
            return verdict;
        }
        ensureStarted();
        return answer(reply, model, all) ? verdict
                : new ChatActReference.Verdict.NotAnswered(ChatActReference.Verdict.NotAnswered.TOO_LONG);
    }

    /** @return whether the reply was stored as the turn's answer; {@code false} when it failed {@code too_long} */
    private boolean answer(String reply, @Nullable String model, List<ChatTurn.Ref> refs) {
        var masked = mask(reply);
        if (masked.getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES
                || reply.getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES) {
            failTooLong();
            return false;
        }
        var next = turn.toBuilder().text(masked).status(ChatTurn.Status.ANSWERED).reason(null)
                .refs(List.copyOf(refs)).model(model == null ? turn.model() : model).build();
        persist(next);
        finished = true;
        events.completed(chat.chatId(), next.turnId(), next);
        return true;
    }

    @Override
    public synchronized void failed(String reason) {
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
        var next = turn.toBuilder().status(ChatTurn.Status.FAILED).reason(failure).build();
        persist(next);
        finished = true;
        events.completed(chat.chatId(), next.turnId(), next);
    }

    @Override
    public synchronized void stop() {
        if (finished) {
            return;
        }
        ensureStarted();
        askStop();
        var next = turn.toBuilder().status(ChatTurn.Status.STOPPED).reason(null).build();
        persist(next);
        finished = true;
        events.completed(chat.chatId(), next.turnId(), next);
    }

    private void ensureStarted() {
        if (turn == null) {
            begin();
        }
    }

    private void appendText(String piece) {
        if (piece.isEmpty()) {
            return;
        }
        var prospective = raw + piece;
        overflowed = overflowed || prospective.getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES
                || mask(prospective).getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES;
        if (overflowed) {
            failTooLong();
            return;
        }
        raw.append(piece);
        emitStable();
    }

    private void deriveStep(String messageKey) {
        var steps = new ArrayList<>(turn.steps());
        steps.add(messageKey);
        var next = turn.toBuilder().steps(List.copyOf(steps)).build();
        persist(next);
        events.progress(chat.chatId(), next.turnId(), messageKey);
    }

    /**
     * Writes and announces what no later piece can make a part of a secret any more. The redactor and the stripper say
     * how far that is, so the reply holds back exactly what they may still change. Should a longer text be masked
     * differently all the same, the turn takes the new text and the announcement goes on where the two part.
     */
    private void emitStable() {
        var text = raw.toString();
        var stable = SecretRedactor.redactGrowing(
                BuildLogText.stripAnsi(text.substring(0, BuildLogText.incompleteEscapeStart(text))));
        if (stable.equals(emitted)) {
            return;
        }
        var piece = stable.substring(commonLength(stable, emitted));
        persist(turn.toBuilder().text(stable).build());
        emitted = stable;
        if (!piece.isEmpty()) {
            events.delta(chat.chatId(), turn.turnId(), piece);
        }
    }

    /** The length of the start two texts share, never splitting a surrogate pair. */
    private static int commonLength(String one, String other) {
        var length = 0;
        while (length < one.length() && length < other.length() && one.charAt(length) == other.charAt(length)) {
            length++;
        }
        return length > 0 && Character.isHighSurrogate(one.charAt(length - 1)) ? length - 1 : length;
    }

    private void failTooLong() {
        askStop();
        var next = turn.toBuilder().status(ChatTurn.Status.FAILED).reason(ChatTurn.Reason.TOO_LONG).build();
        persist(next);
        finished = true;
        events.completed(chat.chatId(), next.turnId(), next);
    }

    private void persist(ChatTurn next) {
        store.writeTurn(chat.chatId(), chat.subject(), chat.scope(), next);
        turn = next;
    }

    private void askStop() {
        var refusal = switch (stopPort.stop(new StopRequest(chat.chatId(), chat.role(), turn.turnId()))) {
            case ChatReplyStopPort.StopResult.Stopped _ -> "";
            case ChatReplyStopPort.StopResult.Refused(String reason) -> reason;
        };
        if (!refusal.isEmpty()) {
            throw new IllegalStateException("The reply's stop was refused: " + refusal);
        }
    }

    private static String mask(String value) {
        var normalized = Objects.requireNonNull(BuildLogText.stripAnsi(value), "value");
        return Objects.requireNonNull(SecretRedactor.redactText(normalized).orElse(normalized), "masked");
    }
}
