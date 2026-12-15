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

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The store-assigned identities of the epic ledger's append-only records (Store Schemas § Epic Inbox &amp; Plan Mailbox
 * Records, § Findings and Watches Registers; PM-WATCH-STORE-32).
 * <p>
 * The next number is one above the highest ever written in the file, so an identity is never reused. A line the codec
 * reads contributes the identity it decoded — so a JSON escape such as {@code msg-000\u0031} counts as the id it
 * spells — and a line the codec refuses contributes its top-level identity member, read from the JSON tokens when the
 * line parses as a JSON object and otherwise from the member's pattern in the raw text. A parsed JSON object without a
 * top-level identity member contributes no identity, and a value nested in another member (a message's {@code payload})
 * is never an identity. A torn last line is not a record — the next append cuts it off — so it holds no identity. The
 * allocation runs under the lock of the store, before its append, and refuses a number too large for the next identity
 * rather than wrapping it.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicLedgerIds {

    /** The pattern of a message id in the raw text of a line that does not parse; the id is its first group. */
    private static final Pattern MESSAGE_NUMBER = Pattern.compile("\"message_id\"\\s*:\\s*\"(msg-\\d{4,})\"");

    /** The pattern of an item id in the raw text of a line that does not parse; the id is its first group. */
    private static final Pattern ITEM_NUMBER = Pattern.compile("\"item_id\"\\s*:\\s*\"(EI-\\d+)\"");

    /** The pattern of a failure id in the raw text of a line a codec cannot read; the number is its first group. */
    private static final Pattern FAILURE_NUMBER = Pattern.compile("\"failure_id\"\\s*:\\s*\"FL-(\\d+)\"");

    /** The prefix of a message id. */
    public static final String MESSAGE_PREFIX = "msg-";

    /** The prefix of a register item id. */
    public static final String ITEM_PREFIX = "EI-";

    /** The prefix of a failure envelope id. */
    public static final String FAILURE_PREFIX = "FL-";

    /**
     * @param store a message log
     * @return the next message id, one above the highest ever written in the store
     * @throws IllegalStateException if a line holds a number too large for the next identity
     */
    public static String nextMessageId(JsonlStoreFile store) {
        var highest = highest(store, MessageEventCodec::read, MessageEvent::messageId, "message_id", MESSAGE_NUMBER);
        return MESSAGE_PREFIX + String.format(Locale.ROOT, "%04d", next(highest));
    }

    /**
     * @param store a register store
     * @return the next item id, one above the highest ever written in the store
     * @throws IllegalStateException if a line holds a number too large for the next identity
     */
    public static String nextItemId(JsonlStoreFile store) {
        var highest = highest(store, EpicRegisterItemCodec::read, EpicRegisterItem::itemId, "item_id", ITEM_NUMBER);
        return ITEM_PREFIX + next(highest);
    }

    /**
     * @param store a failure ledger store
     * @return the next numeric suffix above the highest failure id ever written in the store
     * @throws IllegalStateException if a line holds a number too large for the next identity
     */
    static long nextFailureSequence(JsonlStoreFile store) {
        var highest = highest(store, FailureEnvelopeCodec::read, FailureEnvelope::failureId, "failure_id",
                FAILURE_NUMBER);
        return next(highest);
    }

    private static <T> long highest(JsonlStoreFile store, Reader<T> reader, Function<T, String> identity,
            String member, Pattern fallback) {
        var highest = 0L;
        for (var line : store.snapshot().lines()) {
            var bytes = line.content();
            var identityOfLine = decodedIdentity(store.store(), bytes, reader, identity)
                    .or(() -> lineIdentity(bytes, member, fallback).flatMap(EpicLedgerIds::numberOf));
            if (identityOfLine.isPresent()) {
                highest = Math.max(highest, number(identityOfLine.get()));
            }
        }
        return highest;
    }

    /**
     * Reads the identity of a line: its top-level identity member when the line parses as a JSON object, the raw-text
     * pattern only when the line does not parse, and no identity when a parsed object holds no such member. Both
     * callers — {@link #highest} and {@link MessageLog#messageIdOf} — share this one reader.
     *
     * @param line     the line, UTF-8 encoded
     * @param member   the identity member, such as {@code message_id}
     * @param fallback the raw-text pattern of a line that does not parse
     * @return the identity, such as {@code msg-0001}; empty for a parsed object without the member
     */
    static Optional<String> lineIdentity(byte[] line, String member, Pattern fallback) {
        return switch (topLevelId(line, member)) {
            case TopLevelId.Found(var identity) -> Optional.of(identity);
            case TopLevelId.Missing _ -> Optional.empty();
            case TopLevelId.Unparseable _ -> rawIdentity(line, fallback);
        };
    }

    /**
     * Reads the message id of a refused line, shared by the fold and the allocator's fallback.
     *
     * @param line the line, UTF-8 encoded
     * @return the message id; empty for a parsed object without a top-level {@code message_id}
     */
    static Optional<String> messageIdOf(byte[] line) {
        return lineIdentity(line, "message_id", MESSAGE_NUMBER);
    }

    private static <T> Optional<String> decodedIdentity(Path file, byte[] line, Reader<T> reader,
            Function<T, String> identity) {
        try {
            return numberOf(identity.apply(reader.read(file, line)));
        } catch (StoreRefusal _) {
            return Optional.empty();
        }
    }

    /**
     * Reads the top-level identity member of a line that still parses as JSON, whatever member made its codec refuse
     * it. A member nested in an object the identity does not belong to is skipped, so a payload's {@code message_id}
     * is never taken for the record's. The outcome distinguishes a line that parses as a JSON object and holds no such
     * member ({@link TopLevelId.Missing}) from a line that does not parse ({@link TopLevelId.Unparseable}); only the
     * latter takes the raw-text fallback.
     *
     * @param line   the line, UTF-8 encoded
     * @param member the identity member, such as {@code message_id}
     * @return the identity when found, or that a parsed object holds no such member or the line does not parse
     */
    static TopLevelId topLevelId(byte[] line, String member) {
        try (JsonParser parser = StrictJson.factory().createParser(line)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return new TopLevelId.Unparseable();
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var name = parser.currentName();
                var token = parser.nextToken();
                if (member.equals(name) && token == JsonToken.VALUE_STRING) {
                    return new TopLevelId.Found(parser.getText());
                }
                parser.skipChildren();
            }
            if (parser.nextToken() != null) {
                return new TopLevelId.Unparseable();
            }
            return new TopLevelId.Missing();
        } catch (IOException _) {
            return new TopLevelId.Unparseable();
        }
    }

    /**
     * The outcome of reading a line's top-level identity member.
     *
     * @since 0.1
     */
    sealed interface TopLevelId permits TopLevelId.Found, TopLevelId.Missing, TopLevelId.Unparseable {

        /**
         * The line holds the top-level identity member.
         *
         * @param value the identity, such as {@code msg-0001}
         */
        record Found(String value) implements TopLevelId {

            /** @throws NullPointerException if the value is {@code null} */
            public Found {
                Objects.requireNonNull(value, "value");
            }
        }

        /** The line parses as a JSON object and holds no such member. */
        record Missing() implements TopLevelId {
        }

        /** The line does not parse as a JSON object. */
        record Unparseable() implements TopLevelId {
        }
    }

    private static Optional<String> rawIdentity(byte[] line, Pattern pattern) {
        Matcher matcher = pattern.matcher(new String(line, StandardCharsets.UTF_8));
        return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    /** The number of an id: the digits after its last hyphen, so the prefix's letters never reach the number. */
    private static Optional<String> numberOf(String identity) {
        var digits = identity.substring(identity.lastIndexOf('-') + 1);
        return digits.matches("\\d+") ? Optional.of(digits) : Optional.empty();
    }

    private static long next(long highest) {
        if (highest == Long.MAX_VALUE) {
            throw new IllegalStateException("The store's ids are exhausted at the largest representable number");
        }
        return highest + 1;
    }

    /**
     * Reads the number of an id. A number the log's own grammar allows but a {@code long} cannot hold is refused rather
     * than wrapped: the next identity must stay above every id ever written, and an id beyond the representable range
     * leaves no such identity.
     */
    private static long number(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException _) {
            throw new IllegalStateException("The store holds an id too large to allocate after: " + digits);
        }
    }

    /** Reads one record of a line; the codec refuses a line that is not its one shape. */
    @FunctionalInterface
    interface Reader<T> {

        T read(Path file, byte[] document);
    }
}
