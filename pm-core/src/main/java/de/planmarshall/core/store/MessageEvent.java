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

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One event of the epic inbox {@code inbox.jsonl} or of a plan mailbox {@code mcp/mailbox.jsonl} (Store Schemas § Epic
 * Inbox &amp; Plan Mailbox Records): a strictly append-only event log in which a message's current state is the fold of
 * its events.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/message-event.schema.json} in that
 * file's order, with the bounds the file states; {@code MessageEventSchemaParityTest} holds the record and the file
 * together. The four members {@code format_version}, {@code event}, {@code message_id} and {@code at} are required;
 * every other member is optional and is omitted from the document while it is unset.
 * <p>
 * The record's one invariant group is the schema's "message events only" and its siblings: a member that belongs to one
 * event only is refused on every other event. {@code sender}, {@code kind}, {@code summary}, {@code body} and
 * {@code payload} belong to a {@code message} event; {@code outcome} belongs to {@code processed}; {@code note}
 * belongs to {@code annotation}; and {@code by} belongs to the four events that name the scope which appended them
 * ({@code claimed}, {@code processed}, {@code consumed} and {@code annotation}). A {@code claimed} event with a
 * {@code kind}, or a {@code message} event with a {@code by}, is therefore refused before it can be written.
 * <p>
 * The type carries no writer: {@code EpicInbox} and {@code PlanMailbox} append it through {@link MessageLog}, which
 * allocates the {@code message_id} of a {@code message} event and refuses a transition for an unknown or
 * already-folded-terminal message.
 *
 * @param formatVersion the format version of the document; 1
 * @param event         the event of the message
 * @param messageId     the store-assigned identity, {@code msg-} and at least four digits; never supplied by a caller
 * @param at            when the event was appended
 * @param sender        who wrote the message; {@code message} events only
 * @param kind          the message's kind; {@code message} events only
 * @param summary       the one-line summary, 1 to 200 characters; {@code message} events only
 * @param body          the message's body, at most 16384 characters; {@code message} events only
 * @param payload       the kind-specific structured payload as the raw JSON object it was read with; {@code message}
 *                      events only
 * @param by            the scope id that appended the event; every event but {@code message}
 * @param outcome       what the consumer did; {@code processed} events only
 * @param note          a correction; {@code annotation} events only
 * @since 0.1
 */
@Builder
public record MessageEvent(int formatVersion, Event event, String messageId, Instant at, @Nullable Sender sender,
@Nullable Kind kind, @Nullable String summary, @Nullable String body, @Nullable String payload,
@Nullable String by, @Nullable String outcome, @Nullable String note) {

    /** The one format version of the message-event document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of a message id, the schema file's pattern. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern MESSAGE_ID = Pattern.compile("^msg-[0-9]{4,}$");

    /** The grammar of a sender or scope id, the schema file's pattern. */
    static final Pattern SCOPE_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /** The greatest length of a summary. */
    public static final int SUMMARY_MAX_LENGTH = 200;

    /** The greatest length of a body. */
    public static final int BODY_MAX_LENGTH = 16384;

    /** The greatest length of a note. */
    public static final int NOTE_MAX_LENGTH = 2000;

    /**
     * @throws IllegalArgumentException if a member is out of its bound or a member of one event is set on another
     * @throws NullPointerException     if a non-nullable value is {@code null}
     */
    public MessageEvent {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(messageId, "messageId");
        if (!MESSAGE_ID.matcher(messageId).matches()) {
            throw new IllegalArgumentException("'message_id' is not a message id: " + messageId);
        }
        Objects.requireNonNull(at, "at");
        if (sender != null && !SCOPE_ID.matcher(sender.id()).matches()) {
            throw new IllegalArgumentException("the sender id is not a scope id: " + sender.id());
        }
        requireLength("summary", summary, 1, SUMMARY_MAX_LENGTH);
        requireLength("body", body, 0, BODY_MAX_LENGTH);
        requireLength("note", note, 0, NOTE_MAX_LENGTH);
        requireEventOnly(event == Event.MESSAGE, "sender", sender);
        requireEventOnly(event == Event.MESSAGE, "kind", kind);
        requireEventOnly(event == Event.MESSAGE, "summary", summary);
        requireEventOnly(event == Event.MESSAGE, "body", body);
        requireEventOnly(event == Event.MESSAGE, "payload", payload);
        requireEventOnly(event == Event.PROCESSED, "outcome", outcome);
        requireEventOnly(event == Event.ANNOTATION, "note", note);
        requireEventOnly(event != Event.MESSAGE, "by", by);
    }

    /**
     * @return whether this event begins a message: only a {@code message} event allocates the identity
     */
    public boolean beginsMessage() {
        return event == Event.MESSAGE;
    }

    /**
     * @return whether this event closes its message in the inbox vocabulary
     */
    public boolean closesInbox() {
        return event == Event.PROCESSED;
    }

    /**
     * @return whether this event closes its message in the mailbox vocabulary
     */
    public boolean closesMailbox() {
        return event == Event.CONSUMED;
    }

    private static void requireLength(String member, @Nullable String value, int minimum, int maximum) {
        if (value == null) {
            return;
        }
        var length = value.codePointCount(0, value.length());
        if (length < minimum || length > maximum) {
            throw new IllegalArgumentException("'%s' is %d to %d characters: %d".formatted(member, minimum, maximum,
                    length));
        }
    }

    private static void requireEventOnly(boolean allowed, String member, @Nullable Object value) {
        if (!allowed && value != null) {
            throw new IllegalArgumentException("'%s' belongs to another event".formatted(member));
        }
    }

    /**
     * Who wrote a message (Store Schemas § Epic Inbox &amp; Plan Mailbox Records, {@code sender}).
     *
     * @param scope the sender's scope
     * @param id      the plan or epic id of the sender
     * @since 0.1
     */
    public record Sender(Scope scope, String id) {

        /**
         * @throws IllegalArgumentException if the id is not a scope id
         * @throws NullPointerException     if a value is {@code null}
         */
        public Sender {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(id, "id");
            if (!SCOPE_ID.matcher(id).matches()) {
                throw new IllegalArgumentException("the sender id is not a scope id: " + id);
            }
        }
    }

    /**
     * The scope a sender belongs to (Store Schemas § Epic Inbox &amp; Plan Mailbox Records, {@code sender.scope}).
     *
     * @since 0.1
     */
    public enum Scope {
        /** A plan of the epic. */
        PLAN("plan"),
        /** The epic itself. */
        EPIC("epic");

        private final String wireName;

        Scope(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the scope; empty for an undeclared value
         */
        public static Optional<Scope> of(String wireName) {
            return Arrays.stream(values()).filter(scope -> scope.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The event of a message (Store Schemas § Epic Inbox &amp; Plan Mailbox Records, {@code event}).
     *
     * @since 0.1
     */
    public enum Event {
        /** The message itself; the store allocates its {@code message_id}. */
        MESSAGE("message"),
        /** The epic claimed the message. */
        CLAIMED("claimed"),
        /** The epic processed the message. */
        PROCESSED("processed"),
        /** The plan consumed the mailbox message. */
        CONSUMED("consumed"),
        /** A correction referencing the original message, which is never rewritten. */
        ANNOTATION("annotation");

        private final String wireName;

        Event(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the event; empty for an undeclared value
         */
        public static Optional<Event> of(String wireName) {
            return Arrays.stream(values()).filter(event -> event.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The kind of a message (Store Schemas § Epic Inbox &amp; Plan Mailbox Records, {@code kind}): the inbox kinds the
     * plans send and the server appends, the mailbox kinds the epic sends, and the kinds another epic sends.
     *
     * @since 0.1
     */
    public enum Kind {
        /** An inbox message: the plan is blocked. */
        BLOCKER_REPORT("blocker_report"),
        /** An inbox message: a process finding of the plan. */
        PROCESS_FINDING("process_finding"),
        /** An inbox message: the plan landed. */
        LANDING_NOTIFICATION("landing_notification"),
        /** An inbox message: another epic offers a plan for intake. */
        TRANSFER_OFFER("transfer_offer"),
        /** An inbox message: the target epic confirmed the intake. */
        INTAKE_CONFIRMED("intake_confirmed"),
        /** An inbox message: the plan refuted an open hypothesis. */
        HYPOTHESIS_REFUTED("hypothesis_refuted"),
        /** An inbox message: the operator paused the plan. */
        PAUSED("paused"),
        /** An inbox message: the operator started the plan. */
        STARTED("started"),
        /** An inbox message: the operator cancelled the plan. */
        CANCELLED("cancelled"),
        /** An inbox message: the operator abandoned the paused plan. */
        ABANDONED("abandoned"),
        /** An inbox message: the operator accepted a revision of the plan. */
        REVISED("revised"),
        /** An inbox message: the plan's settings changed. */
        SETTINGS_CHANGED("settings_changed"),
        /** A mailbox message: advice for the plan. */
        ADVISORY("advisory"),
        /** A mailbox message: the epic amended the plan's specification. */
        SPEC_AMENDMENT("spec_amendment"),
        /** A mailbox message: coordination from the epic. */
        COORDINATION("coordination");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the kind; empty for an undeclared value
         */
        public static Optional<Kind> of(String wireName) {
            return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
        }
    }
}
