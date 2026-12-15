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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReviewBotWindowStore.Document;
import de.planmarshall.core.store.ReviewBotWindows.AttemptKey;
import de.planmarshall.core.store.ReviewBotWindows.ResetDecision;
import de.planmarshall.core.store.ReviewBotWindows.Window;
import de.planmarshall.core.store.ReviewBotWindows.WindowKey;

/**
 * Reads and writes {@code state/review-bot-windows.json}: {@code {"format_version": 1, "windows":
 * {"<org>/<bot_kind>": {"owner", "claimed_at", "reset_at", "attempts": {"<repository>#<pr_number>#<bot_kind>":
 * count}, "answers_trigger_id", "wait_started_at", "processed_refusals": {"<trigger_id>": {"reset_at", "marker"}}}}}.
 * <p>
 * The reader accepts exactly that shape and nothing else: every required member, only the declared members, each at
 * most once, the current format version, canonical instants and valid keys; a refusal is a {@link StoreRefusal}
 * naming the store file. The writer emits the windows and attempts in their key order, so the same document is
 * written byte for byte.
 *
 * @since 0.1
 */
@UtilityClass
public class ReviewBotWindowCodec {

    private static final String FIELD_WINDOWS = "windows";
    private static final String FIELD_OWNER = "owner";
    private static final String FIELD_CLAIMED_AT = "claimed_at";
    private static final String FIELD_RESET_AT = "reset_at";
    private static final String FIELD_ATTEMPTS = "attempts";
    private static final String FIELD_ANSWERS_TRIGGER_ID = "answers_trigger_id";
    private static final String FIELD_WAIT_STARTED_AT = "wait_started_at";
    private static final String FIELD_PROCESSED_REFUSALS = "processed_refusals";
    private static final String FIELD_MARKER = "marker";

    /**
     * @param document the document to write
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(Document document) {
        Objects.requireNonNull(document, "document");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, ReviewBotWindowStore.FORMAT_VERSION);
            generator.writeObjectFieldStart(FIELD_WINDOWS);
            var windows = document.windows().entrySet().stream()
                    .sorted(Comparator.comparing(entry -> entry.getKey().wireName()));
            for (var window : (Iterable<Map.Entry<WindowKey, Window>>) windows::iterator) {
                generator.writeFieldName(window.getKey().wireName());
                writeWindow(generator, window.getValue());
            }
            generator.writeEndObject();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Review-bot windows document cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the store file the document was read from, named by a refusal
     * @param document a review-bot windows document, UTF-8 encoded
     * @return the document
     * @throws StoreRefusal if the document declares another format version or is unreadable
     */
    public static Document read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, ReviewBotWindowStore.FORMAT_VERSION,
                ReviewBotWindowCodec::readDocument);
    }

    private static void writeWindow(JsonGenerator generator, Window window) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FIELD_OWNER, window.owner());
        writeInstant(generator, FIELD_CLAIMED_AT, window.claimedAt());
        writeInstant(generator, FIELD_RESET_AT, window.resetAt());
        generator.writeObjectFieldStart(FIELD_ATTEMPTS);
        var attempts = window.attempts().entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getKey().wireName()));
        for (var attempt : (Iterable<Map.Entry<AttemptKey, Integer>>) attempts::iterator) {
            generator.writeNumberField(attempt.getKey().wireName(), attempt.getValue());
        }
        generator.writeEndObject();
        if (window.answersTriggerId() == null) {
            generator.writeNullField(FIELD_ANSWERS_TRIGGER_ID);
        } else {
            generator.writeStringField(FIELD_ANSWERS_TRIGGER_ID, window.answersTriggerId());
        }
        if (window.waitStartedAt() == null) {
            generator.writeNullField(FIELD_WAIT_STARTED_AT);
        } else {
            writeInstant(generator, FIELD_WAIT_STARTED_AT, window.waitStartedAt());
        }
        generator.writeObjectFieldStart(FIELD_PROCESSED_REFUSALS);
        var processed = window.processedRefusals().entrySet().stream()
                .sorted(Comparator.comparing(Map.Entry<String, ResetDecision>::getKey));
        for (var entry : (Iterable<Map.Entry<String, ResetDecision>>) processed::iterator) {
            generator.writeFieldName(entry.getKey());
            generator.writeStartObject();
            writeInstant(generator, FIELD_RESET_AT, entry.getValue().resetAt());
            if (entry.getValue().marker() == null) {
                generator.writeNullField(FIELD_MARKER);
            } else {
                generator.writeStringField(FIELD_MARKER, entry.getValue().marker());
            }
            generator.writeEndObject();
        }
        generator.writeEndObject();
        generator.writeEndObject();
    }

    private static Document readDocument(JsonParser parser) throws IOException {
        requireObject(parser, "review-bot windows document");
        Map<WindowKey, Window> windows = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> StrictJson.integer(parser, field);
                case FIELD_WINDOWS -> windows = readWindows(parser);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "review-bot windows document", FIELD_FORMAT_VERSION, FIELD_WINDOWS);
        return new Document(windows);
    }

    private static Map<WindowKey, Window> readWindows(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_WINDOWS);
        var windows = new LinkedHashMap<WindowKey, Window>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            var key = WindowKey.parse(field)
                    .orElseThrow(() -> unreadable("'%s' is not a window key: %s".formatted(FIELD_WINDOWS, field)));
            windows.put(key, readWindow(parser, field));
        }
        return windows;
    }

    private static Window readWindow(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String owner = null;
        @Nullable Instant claimedAt = null;
        @Nullable Instant resetAt = null;
        Map<AttemptKey, Integer> attempts = null;
        @Nullable String answersTriggerId = null;
        @Nullable Instant waitStartedAt = null;
        Map<String, ResetDecision> processedRefusals = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_OWNER -> owner = string(parser, field);
                case FIELD_CLAIMED_AT -> claimedAt = instant(parser, field);
                case FIELD_RESET_AT -> resetAt = instant(parser, field);
                case FIELD_ATTEMPTS -> attempts = readAttempts(parser);
                case FIELD_ANSWERS_TRIGGER_ID -> answersTriggerId = nullableString(parser, field).orElse(null);
                case FIELD_WAIT_STARTED_AT -> waitStartedAt = StrictJson.nullableInstant(parser, field).orElse(null);
                case FIELD_PROCESSED_REFUSALS -> processedRefusals = StrictJson.map(parser, FIELD_PROCESSED_REFUSALS,
                        ReviewBotWindowCodec::readProcessedRefusal);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_OWNER, FIELD_CLAIMED_AT, FIELD_RESET_AT, FIELD_ATTEMPTS,
                FIELD_ANSWERS_TRIGGER_ID, FIELD_WAIT_STARTED_AT, FIELD_PROCESSED_REFUSALS);
        try {
            return Window.builder().owner(owner).claimedAt(claimedAt).resetAt(resetAt).attempts(attempts)
                    .answersTriggerId(answersTriggerId).waitStartedAt(waitStartedAt)
                    .processedRefusals(processedRefusals).build();
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static ResetDecision readProcessedRefusal(JsonParser parser, String triggerId) throws IOException {
        requireObject(parser, triggerId);
        @Nullable Instant resetAt = null;
        @Nullable String marker = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_RESET_AT -> resetAt = instant(parser, field);
                case FIELD_MARKER -> marker = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, triggerId, FIELD_RESET_AT, FIELD_MARKER);
        if (triggerId.isBlank()) {
            throw unreadable("a processed refusal trigger id must not be blank");
        }
        try {
            return new ResetDecision(resetAt, marker);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static Map<AttemptKey, Integer> readAttempts(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_ATTEMPTS);
        var attempts = new LinkedHashMap<AttemptKey, Integer>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            var key = AttemptKey.parse(field).orElseThrow(
                    () -> unreadable("'%s' is not an attempt key: %s".formatted(FIELD_ATTEMPTS, field)));
            var count = StrictJson.integer(parser, field);
            if (count < 0 || count > Integer.MAX_VALUE) {
                throw unreadable("'%s' is not a valid attempt count: %d".formatted(field, count));
            }
            if (attempts.containsKey(key)) {
                throw unreadable("duplicate attempt key after parsing: %s".formatted(field));
            }
            attempts.put(key, (int) count);
        }
        return attempts;
    }
}
