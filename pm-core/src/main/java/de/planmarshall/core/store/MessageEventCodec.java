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
import static de.planmarshall.core.store.StrictJson.nextField;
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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageEvent.Sender;

/**
 * Reads and writes one {@link MessageEvent} of the epic inbox or of a plan mailbox (Store Schemas § Epic Inbox &amp; Plan
 * Mailbox Records).
 * <p>
 * The reader follows {@link EpicHeaderCodec}: it checks the {@code format_version} first through
 * {@link StrictJson#read}, then reads every member strictly — each at most once, only the declared members, every
 * required member, one JSON type per member, and the bounds and the event coupling of {@link MessageEvent}. Whatever
 * does not parse is a {@link StoreRefusal} naming the file and the member. The writer writes every set member in the
 * order of the schema and omits an unset optional member, so a document reads back byte for byte.
 * <p>
 * The {@code payload} is the raw text of its JSON object, kept exactly as it was read, because the schema declares it
 * as a free object whose members belong to the message's kind; the same pattern carries the raw members of
 * {@link JobRecordCodec}.
 *
 * @since 0.1
 */
@UtilityClass
public class MessageEventCodec {

    private static final String FIELD_EVENT = "event";
    private static final String FIELD_MESSAGE_ID = "message_id";
    private static final String FIELD_AT = "at";
    private static final String FIELD_SENDER = "sender";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_SUMMARY = "summary";
    private static final String FIELD_BODY = "body";
    private static final String FIELD_PAYLOAD = "payload";
    private static final String FIELD_BY = "by";
    private static final String FIELD_OUTCOME = "outcome";
    private static final String FIELD_NOTE = "note";
    private static final String FIELD_SCOPE = "scope";
    private static final String FIELD_ID = "id";

    /** The refusal of an enumeration value the file does not declare; the member and the value are its two holes. */
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of a message event, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_EVENT, FIELD_MESSAGE_ID, FIELD_AT,
            FIELD_SENDER, FIELD_KIND, FIELD_SUMMARY, FIELD_BODY, FIELD_PAYLOAD, FIELD_BY, FIELD_OUTCOME, FIELD_NOTE);

    /** The members a message event requires: the four the schema requires. */
    public static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, FIELD_EVENT, FIELD_MESSAGE_ID, FIELD_AT);

    /** The members of a sender, in the order of the schema. */
    public static final List<String> SENDER_MEMBERS = List.of(FIELD_SCOPE, FIELD_ID);

    /**
     * @param event the event
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(MessageEvent event) {
        Objects.requireNonNull(event, FIELD_EVENT);
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, MessageEvent.FORMAT_VERSION);
            generator.writeStringField(FIELD_EVENT, event.event().wireName());
            generator.writeStringField(FIELD_MESSAGE_ID, event.messageId());
            writeInstant(generator, FIELD_AT, event.at());
            writeSender(generator, event.sender());
            writeOptional(generator, FIELD_KIND, event.kind() == null ? null : event.kind().wireName());
            writeOptional(generator, FIELD_SUMMARY, event.summary());
            writeOptional(generator, FIELD_BODY, event.body());
            writePayload(generator, event.payload());
            writeOptional(generator, FIELD_BY, event.by());
            writeOptional(generator, FIELD_OUTCOME, event.outcome());
            writeOptional(generator, FIELD_NOTE, event.note());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("A message event cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document a message event, UTF-8 encoded
     * @return the event
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a message
     *                      event
     */
    public static MessageEvent read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, MessageEvent.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser, document);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static void writeSender(JsonGenerator generator, @Nullable Sender sender) throws IOException {
        if (sender == null) {
            return;
        }
        generator.writeObjectFieldStart(FIELD_SENDER);
        generator.writeStringField(FIELD_SCOPE, sender.scope().wireName());
        generator.writeStringField(FIELD_ID, sender.id());
        generator.writeEndObject();
    }

    private static void writePayload(JsonGenerator generator, @Nullable String payload) throws IOException {
        if (payload == null) {
            return;
        }
        generator.writeFieldName(FIELD_PAYLOAD);
        generator.writeRawValue(payload);
    }

    private static void writeOptional(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value != null) {
            generator.writeStringField(field, value);
        }
    }

    private static MessageEvent readDocument(JsonParser parser, byte[] document) throws IOException {
        var event = MessageEvent.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> event.formatVersion(MessageEvent.FORMAT_VERSION);
                case FIELD_EVENT -> event.event(declared(Event.of(string(parser, field)), field, parser.getText()));
                case FIELD_MESSAGE_ID -> event.messageId(string(parser, field));
                case FIELD_AT -> event.at(StrictJson.instant(parser, field));
                case FIELD_SENDER -> event.sender(readSender(parser, field));
                case FIELD_KIND -> event.kind(declared(Kind.of(string(parser, field)), field, parser.getText()));
                case FIELD_SUMMARY -> event.summary(string(parser, field));
                case FIELD_BODY -> event.body(string(parser, field));
                case FIELD_PAYLOAD -> event.payload(payload(parser, field, document));
                case FIELD_BY -> event.by(string(parser, field));
                case FIELD_OUTCOME -> event.outcome(string(parser, field));
                case FIELD_NOTE -> event.note(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "message event", REQUIRED.toArray(String[]::new));
        return event.build();
    }

    private static Sender readSender(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String scope = null;
        String id = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_SCOPE -> scope = string(parser, field);
                case FIELD_ID -> id = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, SENDER_MEMBERS.toArray(String[]::new));
        return new Sender(declared(Scope.of(scope), FIELD_SCOPE, String.valueOf(scope)), id);
    }

    private static String payload(JsonParser parser, String field, byte[] document) throws IOException {
        requireObject(parser, field);
        return WorkflowStatusCodec.raw(parser, document);
    }

    private static <E> E declared(Optional<E> value, String field, String wireName) {
        return value.orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(field, wireName)));
    }
}
