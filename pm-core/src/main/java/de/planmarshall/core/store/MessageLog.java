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

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Refused;
import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Sender;

/**
 * The one append-and-fold type of the epic inbox {@code inbox.jsonl} and of a plan mailbox {@code mcp/mailbox.jsonl}
 * (Store Schemas § Epic Inbox &amp; Plan Mailbox Records, PM-IMPL-7, PM-WATCH-STORE-32).
 * <p>
 * The log appends through {@link JsonlStoreFile}: a torn tail is repaired before an append, a malformed complete line
 * stays in place and is reported with its line number while the other lines stay readable, and the read is lock-free
 * ({@link #fold()}). An append never takes an identity from its caller: a {@code message} event's {@code message_id} is
 * allocated by {@link EpicLedgerIds} as the next number above the highest ever written, ids of lines the codec cannot
 * parse included.
 * <p>
 * The fold answers the states of the specification. In the inbox vocabulary a message is {@code pending},
 * {@code claimed} or {@code processed}; in the mailbox vocabulary it is {@code unconsumed} or {@code consumed}, or
 * {@code unknown} when a referencing line is unreadable. The log states {@code no_file}, {@code empty_file},
 * {@code all_processed} and {@code unreadable} (with the failing line) are distinct results and are never read as each
 * other. An event of {@code claimed}, {@code processed}, {@code consumed} or {@code annotation} for an unknown message,
 * for one whose fold is unreadable, or for one whose fold is terminal is refused and writes nothing; the one exception
 * is the operator's narrowest reading of 2026-10-29, that an {@code annotation} corrects a {@code processed} inbox
 * message, so an annotation on a processed message is allowed (ADR {@code doc/adr/core-store/102}). A second
 * {@code message} event whose {@code message_id} is already known makes the log {@code unreadable} with the duplicate's
 * line as the failing line, and the message folds to {@code unknown}, so a {@code processed} event never closes two
 * messages (ADR {@code doc/adr/core-store/112}).
 *
 * @since 0.1
 */
public final class MessageLog {

    /** The pattern of a message id inside a line, whatever else the line says. */
    private static final Pattern MESSAGE_ID = Pattern.compile("\"message_id\"\\s*:\\s*\"(msg-\\d{4,})\"");

    private final JsonlStoreFile store;
    private final Direction direction;

    /**
     * @param store     the store file and the key of the lock that guards it
     * @param direction the vocabulary the fold speaks
     */
    public MessageLog(JsonlStoreFile store, Direction direction) {
        this.store = Objects.requireNonNull(store, "store");
        this.direction = Objects.requireNonNull(direction, "direction");
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return store.store();
    }

    /** @return the vocabulary the fold speaks */
    public Direction direction() {
        return direction;
    }

    /**
     * Reads the log without a lock, as it is at the moment of the read. An append in progress shows as a torn tail and
     * never as a line; nothing is repaired.
     *
     * @return the fold of the readable lines, the refused lines and the log state
     */
    public Fold fold() {
        if (!Files.exists(store.store(), LinkOption.NOFOLLOW_LINKS)) {
            return new Fold(LogState.NO_FILE, List.of(), List.of(), null);
        }
        return fold(store.snapshot());
    }

    /**
     * Appends a {@code message} event under the store's lock. The store allocates the {@code message_id}; the caller
     * supplies none.
     *
     * @param transaction an open transaction that holds the key of the store
     * @param auditSink   where the record of a tail repair is handed over
     * @param at          when the message was sent
     * @param sender      who sent it
     * @param kind        the message's kind
     * @param summary     the one-line summary
     * @param body        the body, or {@code null}
     * @param payload     the raw JSON object of a kind-specific payload, or {@code null}
     * @return the event as it was written, with the allocated {@code message_id}
     * @throws IllegalStateException if the log holds an id too large for the next identity
     */
    @SuppressWarnings("java:S107") // one parameter per member of the message the schema declares
    public MessageEvent appendMessage(LockTransaction transaction, AuditSink auditSink, Instant at, Sender sender,
            Kind kind, String summary, @Nullable String body, @Nullable String payload) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(summary, "summary");
        store.read(transaction);
        var event = MessageEvent.builder()
                .formatVersion(MessageEvent.FORMAT_VERSION)
                .event(Event.MESSAGE)
                .messageId(EpicLedgerIds.nextMessageId(store))
                .at(at)
                .sender(sender)
                .kind(kind)
                .summary(summary)
                .body(body)
                .payload(compactPayload(payload))
                .build();
        store.append(transaction, WaiverLog.line(MessageEventCodec.write(event)), auditSink);
        return event;
    }

    /**
     * Appends a transition event — {@code claimed}, {@code processed}, {@code consumed} or {@code annotation} — under
     * the store's lock, after checking it against the fold of its message.
     *
     * @param transaction an open transaction that holds the key of the store
     * @param auditSink   where the record of a tail repair is handed over
     * @param event       the transition; its {@code message_id} names the message it references
     * @throws IllegalArgumentException if the event is no transition, references no readable message, or its event does
     *                                  not belong to this direction's vocabulary
     * @throws IllegalStateException    if the message's fold is terminal and the event is not the one exception
     */
    public void appendTransition(LockTransaction transaction, AuditSink auditSink, MessageEvent event) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(event, "event");
        if (event.beginsMessage()) {
            throw new IllegalArgumentException("A message event allocates its identity: " + event.messageId());
        }
        requireVocabulary(event);
        var fold = fold(store.read(transaction));
        var message = fold.message(event.messageId())
                .orElseThrow(() -> new IllegalArgumentException("The message is not in this log: "
                        + event.messageId()));
        if (message.state() == MessageState.UNKNOWN) {
            throw new IllegalStateException("The fold of the message is unreadable: " + event.messageId());
        }
        if (isTerminal(message.state()) && !correctsProcessed(message.state(), event.event())) {
            throw new IllegalStateException("The fold of the message is terminal: " + event.messageId());
        }
        store.append(transaction, WaiverLog.line(MessageEventCodec.write(event)), auditSink);
    }

    private void requireVocabulary(MessageEvent event) {
        var allowed = switch (direction) {
            case INBOX -> event.event() != Event.CONSUMED;
            case MAILBOX -> event.event() != Event.CLAIMED && event.event() != Event.PROCESSED;
        };
        if (!allowed) {
            throw new IllegalArgumentException("A %s event belongs to the other vocabulary: %s".formatted(
                    event.event().wireName(), direction.wireName()));
        }
    }

    private static boolean isTerminal(MessageState state) {
        return state == MessageState.PROCESSED || state == MessageState.CONSUMED;
    }

    /** The operator's narrowest reading: an annotation corrects a processed inbox message and nothing else. */
    private static boolean correctsProcessed(MessageState state, Event event) {
        return state == MessageState.PROCESSED && event == Event.ANNOTATION;
    }

    @SuppressWarnings("java:S3776") // one state per line kind and vocabulary, in the fold's one pass by design
    private Fold fold(JsonlStoreFile.Content content) {
        var lines = content.lines();
        var entries = content.decode(MessageEvent.FORMAT_VERSION,
                line -> MessageEventCodec.read(store.store(), line));
        var refused = new ArrayList<Refused<MessageEvent>>();
        var messages = new LinkedHashMap<String, List<MessageEvent>>();
        var known = new HashSet<String>();
        var refusedIds = new HashSet<String>();
        var firstFailing = -1L;
        for (var index = 0; index < entries.size(); index++) {
            var entry = entries.get(index);
            if (entry instanceof Refused<MessageEvent> refusedLine) {
                refused.add(refusedLine);
                firstFailing = firstFailing < 0 ? refusedLine.line() : firstFailing;
                messageIdOf(lines.get(index).content()).ifPresent(refusedIds::add);
                continue;
            }
            var event = ((Accepted<MessageEvent>) entry).value();
            if (event.beginsMessage()) {
                if (!known.add(event.messageId())) {
                    firstFailing = firstFailing < 0 ? entry.line() : firstFailing;
                    refusedIds.add(event.messageId());
                }
            } else {
                if (!belongsToVocabulary(event.event())) {
                    firstFailing = firstFailing < 0 ? entry.line() : firstFailing;
                    refusedIds.add(event.messageId());
                }
                if (!known.contains(event.messageId())) {
                    firstFailing = firstFailing < 0 ? entry.line() : firstFailing;
                }
            }
            messages.computeIfAbsent(event.messageId(), id -> new ArrayList<>()).add(event);
        }
        var folded = new ArrayList<Message>();
        for (var entry : messages.entrySet()) {
            folded.add(new Message(entry.getKey(), state(entry.getKey(), entry.getValue(), refusedIds),
                    entry.getValue()));
        }
        if (firstFailing > 0) {
            return new Fold(LogState.UNREADABLE, folded, refused, firstFailing);
        }
        if (folded.isEmpty()) {
            return new Fold(LogState.EMPTY_FILE, folded, refused, null);
        }
        var allTerminal = folded.stream().allMatch(message -> isTerminal(message.state()));
        return new Fold(allTerminal ? LogState.ALL_PROCESSED : LogState.MESSAGES, folded, refused, null);
    }

    /** Folds one message; a message an unreadable line references folds to {@code unknown}, never to a guess. */
    private MessageState state(String messageId, List<MessageEvent> events, Set<String> refusedIds) {
        var state = direction.initial();
        var begins = false;
        for (var event : events) {
            if (event.beginsMessage()) {
                begins = true;
            } else if (state != MessageState.UNKNOWN && !isTerminal(state)) {
                state = next(state, event.event());
            }
        }
        if (!begins || refusedIds.contains(messageId)) {
            return MessageState.UNKNOWN;
        }
        return state;
    }

    private MessageState next(MessageState state, Event event) {
        return switch (event) {
            case MESSAGE, ANNOTATION -> state;
            case CLAIMED -> direction == Direction.INBOX ? MessageState.CLAIMED : MessageState.UNKNOWN;
            case PROCESSED -> direction == Direction.INBOX ? MessageState.PROCESSED : MessageState.UNKNOWN;
            case CONSUMED -> direction == Direction.MAILBOX ? MessageState.CONSUMED : MessageState.UNKNOWN;
        };
    }

    /** Whether a transition belongs to this direction's vocabulary; a foreign one makes the log unreadable. */
    private boolean belongsToVocabulary(Event event) {
        return switch (event) {
            case MESSAGE, ANNOTATION -> true;
            case CLAIMED, PROCESSED -> direction == Direction.INBOX;
            case CONSUMED -> direction == Direction.MAILBOX;
        };
    }

    private static Optional<String> messageIdOf(byte[] line) {
        return EpicLedgerIds.topLevelId(line, "message_id").or(() -> {
            Matcher matcher = MESSAGE_ID.matcher(new String(line, StandardCharsets.UTF_8));
            return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
        });
    }

    /**
     * Frames a payload as the one line the store holds: the caller's object is parsed and written again compactly, so a
     * pretty-printed object can never split a record into several JSONL lines. The codec keeps the raw-text contract;
     * only the log boundary compacts.
     *
     * @param payload the caller's JSON object, or {@code null}
     * @return the compact object text, or {@code null}
     * @throws IllegalArgumentException if the payload is no single JSON object
     */
    private static @Nullable String compactPayload(@Nullable String payload) {
        if (payload == null) {
            return null;
        }
        var out = new ByteArrayOutputStream();
        try (var parser = StrictJson.factory().createParser(payload);
             var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("The payload is a JSON object: " + payload);
            }
            generator.copyCurrentStructure(parser);
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("The payload holds one JSON object: " + payload);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("The payload is no JSON object: " + payload, e);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * The vocabulary a log folds in (Store Schemas § Epic Inbox &amp; Plan Mailbox Records).
     *
     * @since 0.1
     */
    public enum Direction {
        /** The epic inbox, written by plans, the server and other epics. */
        INBOX("inbox"),
        /** The plan mailbox, written by the epic and consumed by the plan. */
        MAILBOX("mailbox");

        private final String wireName;

        Direction(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the direction */
        public String wireName() {
            return wireName;
        }

        private MessageState initial() {
            return this == INBOX ? MessageState.PENDING : MessageState.UNCONSUMED;
        }
    }

    /**
     * The state of a whole log (Store Schemas § Epic Inbox &amp; Plan Mailbox Records): the three empty states and the
     * unreadable one are distinct results.
     *
     * @since 0.1
     */
    public enum LogState {
        /** The store file does not exist. */
        NO_FILE,
        /** The store file exists and holds no complete line. */
        EMPTY_FILE,
        /** The log holds at least one message, and at least one is not terminal. */
        MESSAGES,
        /** The log holds messages, and every one is terminal in its vocabulary. */
        ALL_PROCESSED,
        /** At least one complete line is refused, a transition references no message, or a transition belongs to the
         * other vocabulary. */
        UNREADABLE
    }

    /**
     * The folded state of one message.
     *
     * @since 0.1
     */
    public enum MessageState {
        /** An inbox message no event has claimed or processed. */
        PENDING,
        /** An inbox message the epic claimed. */
        CLAIMED,
        /** An inbox message the epic processed: its terminal inbox state. */
        PROCESSED,
        /** A mailbox message the plan has not consumed. */
        UNCONSUMED,
        /** A mailbox message the plan consumed: its terminal mailbox state. */
        CONSUMED,
        /** A message a referencing line cannot establish. */
        UNKNOWN
    }

    /**
     * One folded message.
     *
     * @param messageId the identity
     * @param state     the folded state
     * @param events    the readable events of the message, in the order of the log
     * @since 0.1
     */
    public record Message(String messageId, MessageState state, List<MessageEvent> events) {

        /** @throws NullPointerException if a value is {@code null} */
        public Message {
            Objects.requireNonNull(messageId, "messageId");
            Objects.requireNonNull(state, "state");
            events = List.copyOf(Objects.requireNonNull(events, "events"));
        }
    }

    /**
     * What a fold found.
     *
     * @param state       the state of the whole log
     * @param messages    every folded message, in the order of its first line
     * @param refused     the refused lines, in the order of the log
     * @param failingLine the line that makes the log unreadable; {@code null} when it is readable
     * @since 0.1
     */
    @Builder
    public record Fold(LogState state, List<Message> messages, List<Refused<MessageEvent>> refused,
    @Nullable Long failingLine) {
        /** @throws NullPointerException if a value is {@code null} */
        public Fold {
            Objects.requireNonNull(state, "state");
            messages = List.copyOf(Objects.requireNonNull(messages, "messages"));
            refused = List.copyOf(Objects.requireNonNull(refused, "refused"));
        }

        /**
         * @param messageId a message
         * @return the message's fold; empty if the log holds no line that establishes it
         */
        public Optional<Message> message(String messageId) {
            Objects.requireNonNull(messageId, "messageId");
            return messages.stream().filter(message -> message.messageId().equals(messageId)).findFirst();
        }
    }
}
