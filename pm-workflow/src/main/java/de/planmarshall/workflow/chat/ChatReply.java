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
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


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
 * to the turn and the {@code delta} announcement, and the trailing non-whitespace token is held back until a
 * delimiter closes it, so an unbounded credential-shaped token (a URL's user information, a token value, a quoted
 * credential) is masked before any part of it can be announced or stored. A secret split across two pieces is
 * therefore masked in both the stored turn and the announcement. Each step the reply derives from the activity (a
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

    /** The credential labels and flags right before a quote, so only credential quotes hold back the stream. */
    private static final Set<String> CREDENTIAL_LABELS = Set.of(
            "password", "passwd", "passphrase", "passcode", "passkey", "pass", "secret", "token", "apikey",
            "accesskey", "privatekey", "auth", "authorization", "bearer");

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
        events.started(chat.chatId(), turn.turnId());
        return turn;
    }

    /** @return the reply's turn; empty before it started */
    public synchronized Optional<ChatTurn> turn() {
        return Optional.ofNullable(turn);
    }

    @Override
    public synchronized void accept(ActivityEntry entry) {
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
        var next = turn.toBuilder().status(ChatTurn.Status.FAILED).reason(failure).text(flushMasked()).build();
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
        var next = turn.toBuilder().status(ChatTurn.Status.STOPPED).reason(null).text(flushMasked()).build();
        persist(next);
        finished = true;
        events.completed(chat.chatId(), next.turnId(), next);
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
        if (prospective.getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES
                || mask(prospective).getBytes(StandardCharsets.UTF_8).length > REPLY_BOUND_BYTES) {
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

    private void emitStable() {
        var rawText = raw.toString();
        var incompleteEscape = incompleteEscapeStart(rawText);
        var release = incompleteEscape < 0
                ? rawText
                : rawText.substring(0, lastWhitespace(rawText.substring(0, incompleteEscape)));
        var normalized = BuildLogText.stripAnsi(release);
        var boundary = normalized.length();
        if (boundary > 0) {
            boundary = Math.min(boundary, lastWhitespace(normalized));
            boundary = Math.min(boundary, credentialQuoteStart(normalized));
        }
        if (boundary <= 0) {
            return;
        }
        var stable = mask(normalized.substring(0, boundary));
        if (!stable.startsWith(emitted) || stable.length() <= emitted.length()) {
            return;
        }
        var piece = stable.substring(emitted.length());
        var next = turn.toBuilder().text(stable).build();
        persist(next);
        emitted = stable;
        events.delta(chat.chatId(), next.turnId(), piece);
    }

    private void failTooLong() {
        askStop();
        var next = turn.toBuilder().status(ChatTurn.Status.FAILED).reason(ChatTurn.Reason.TOO_LONG)
                .text(flushMasked()).build();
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

    private String flushMasked() {
        if (raw.isEmpty()) {
            return emitted;
        }
        var masked = mask(raw.toString());
        return SecretRedactor.redactCutTokenTail(SecretRedactor.redactCutUrlHead(
                SecretRedactor.redactKeyBlockTail(masked)));
    }

    private static String mask(String value) {
        var normalized = Objects.requireNonNull(BuildLogText.stripAnsi(value), "value");
        return Objects.requireNonNull(SecretRedactor.redactText(normalized).orElse(normalized), "masked");
    }

    /** The length of the raw text up to and including its final whitespace delimiter; 0 when it holds none. */
    private static int lastWhitespace(String rawText) {
        for (var index = rawText.length() - 1; index >= 0; index--) {
            if (SecretRedactor.isWhiteSpace(rawText.charAt(index))) {
                return index + 1;
            }
        }
        return 0;
    }

    private static boolean isCredentialOpener(String beforeQuote) {
        var end = beforeQuote.length();
        while (end > 0 && (Character.isWhitespace(beforeQuote.charAt(end - 1))
                || beforeQuote.charAt(end - 1) == ':' || beforeQuote.charAt(end - 1) == '=')) {
            end--;
        }
        var start = end;
        while (start > 0 && !Character.isWhitespace(beforeQuote.charAt(start - 1))
                && beforeQuote.charAt(start - 1) != ':' && beforeQuote.charAt(start - 1) != '=') {
            start--;
        }
        var label = beforeQuote.substring(start, end).toLowerCase(Locale.ROOT)
                .replace("-", "").replace("_", "");
        while (label.startsWith("-")) {
            label = label.substring(1);
        }
        return CREDENTIAL_LABELS.contains(label);
    }

    /**
     * The index of the first ANSI escape sequence the text leaves incomplete, or {@code -1} when every escape is
     * complete (or the text holds none), so a piece split inside an escape stays held and normalizing never removes a
     * delimiter the release boundary relied on.
     */
    private static int incompleteEscapeStart(String text) {
        var index = 0;
        while (index < text.length()) {
            if (text.charAt(index) == '\u001B') {
                var end = escapeEnd(text, index);
                if (end < 0) {
                    return index;
                }
                index = end;
            } else {
                index++;
            }
        }
        return -1;
    }

    private static int escapeEnd(String text, int index) {
        var next = index + 1;
        if (next >= text.length()) {
            return -1;
        }
        var kind = text.charAt(next);
        if (kind == ']') {
            return oscEnd(text, next + 1);
        }
        if (kind == '[') {
            return csiEnd(text, next + 1);
        }
        if (kind >= '@' && kind <= 'Z' || kind == '\\' || kind >= '^' && kind <= '_') {
            return next + 1;
        }
        return -1;
    }

    private static int oscEnd(String text, int from) {
        for (var scan = from; scan < text.length(); scan++) {
            var candidate = text.charAt(scan);
            if (candidate == '\u0007') {
                return scan + 1;
            }
            if (candidate == '\u001B') {
                if (scan + 1 < text.length() && text.charAt(scan + 1) == '\\') {
                    return scan + 2;
                }
                return -1;
            }
        }
        return -1;
    }

    private static int csiEnd(String text, int from) {
        var scan = from;
        while (scan < text.length() && text.charAt(scan) >= 0x30 && text.charAt(scan) <= 0x3F) {
            scan++;
        }
        while (scan < text.length() && text.charAt(scan) >= 0x20 && text.charAt(scan) <= 0x2F) {
            scan++;
        }
        if (scan >= text.length() || text.charAt(scan) < 0x40 || text.charAt(scan) > 0x7E) {
            return -1;
        }
        return scan + 1;
    }

    /**
     * The index of the last unclosed credential quote of the normalized text, so a quoted credential that spans a
     * newline stays held back until its closing quote arrives; the length of the text when none is open. Only a quote
     * that opens right after a credential label or flag is tracked, so prose apostrophes never hold the stream.
     */
    private static int credentialQuoteStart(String text) {
        var open = 0;
        var openedAt = -1;
        var index = 0;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (character == '\\') {
                index += 2;
            } else if (open != 0) {
                if (character == open) {
                    open = 0;
                    openedAt = -1;
                }
                index++;
            } else if (character == '"' || character == '\'') {
                var lineStart = Math.max(text.lastIndexOf('\n', index - 1) + 1, index - 128);
                if (isCredentialOpener(text.substring(lineStart, index))) {
                    open = character;
                    openedAt = index;
                }
                index++;
            } else {
                index++;
            }
        }
        return openedAt < 0 ? text.length() : openedAt;
    }
}
