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
import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.bool;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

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

import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Kind;
import de.planmarshall.core.store.ChatTurn.Reason;
import de.planmarshall.core.store.ChatTurn.Ref;
import de.planmarshall.core.store.ChatTurn.Status;

/**
 * Reads and writes one chat turn of a transcript (Store Schemas § Chat Records, Chat Turn; PM-IMPL-2): a
 * {@link ChatTurn} as one JSON object of a line of the transcript file.
 * <p>
 * The reader checks the {@code format_version} first, then reads every member strictly: each at most once, only the
 * declared members, every required member, one JSON type per member and the rules of the turn. Whatever does not
 * parse is a {@link StoreRefusal} naming the file. The writer writes every member in the order of the schema,
 * including a {@code null} for the optional members that are absent.
 *
 * @since 0.1
 */
@UtilityClass
public class ChatTurnCodec {

    private static final String TURN_ID = "turn_id";
    private static final String KIND = "kind";
    private static final String STATUS = "status";
    private static final String FORMAT = "format";
    private static final String UNTRUSTED = "untrusted";
    private static final String MODEL = "model";
    private static final String TEXT = "text";
    private static final String REASON = "reason";
    private static final String STEPS = "steps";
    private static final String REFS = "refs";
    private static final String CLIENT_TURN_ID = "client_turn_id";
    private static final String ACT = "act";
    private static final String SUBJECT = "subject";
    private static final String ID = "id";
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of the turn, in the order of the schema. */
    static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, TURN_ID, KIND, STATUS, FORMAT, UNTRUSTED, MODEL,
            TEXT, REASON, STEPS, REFS, CLIENT_TURN_ID);

    /** The members of a reference, in the order of the schema. */
    static final List<String> REF_MEMBERS = List.of(KIND, ACT, SUBJECT, ID);

    /**
     * @param turn a chat turn
     * @return the turn as one JSON object, UTF-8 encoded
     */
    public static byte[] write(ChatTurn turn) {
        Objects.requireNonNull(turn, "turn");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, ChatTurn.FORMAT_VERSION);
            generator.writeStringField(TURN_ID, turn.turnId().value());
            generator.writeStringField(KIND, turn.kind().wireName());
            generator.writeStringField(STATUS, turn.status().wireName());
            generator.writeStringField(FORMAT, turn.format().wireName());
            generator.writeBooleanField(UNTRUSTED, turn.untrusted());
            writeNullable(generator, MODEL, turn.model());
            generator.writeStringField(TEXT, turn.text());
            writeNullable(generator, REASON, turn.reason() == null ? null : turn.reason().wireName());
            writeSteps(generator, turn.steps());
            writeRefs(generator, turn.refs());
            writeNullable(generator, CLIENT_TURN_ID, turn.clientTurnId());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Chat turn cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the transcript file the turn was read from, named by a refusal
     * @param document a chat turn, UTF-8 encoded
     * @return the turn
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a turn
     */
    public static ChatTurn read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, ChatTurn.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(e.getMessage(), e);
            }
        });
    }

    private static ChatTurn readDocument(JsonParser parser) throws IOException {
        var builder = ChatTurn.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> parser.skipChildren();
                case TURN_ID -> builder.turnId(new TurnId(string(parser, field)));
                case KIND -> builder.kind(kind(string(parser, field)));
                case STATUS -> builder.status(status(string(parser, field)));
                case FORMAT -> builder.format(format(string(parser, field)));
                case UNTRUSTED -> builder.untrusted(bool(parser, field));
                case MODEL -> builder.model(nullableString(parser, field).orElse(null));
                case TEXT -> builder.text(string(parser, field));
                case REASON -> nullableString(parser, field).flatMap(ChatTurnCodec::reason)
                        .ifPresent(builder::reason);
                case STEPS -> builder.steps(stringList(parser, field));
                case REFS -> builder.refs(array(parser, field, ChatTurnCodec::readRef));
                case CLIENT_TURN_ID -> builder.clientTurnId(nullableString(parser, field).orElse(null));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "chat turn", MEMBERS.toArray(String[]::new));
        return builder.build();
    }

    private static Ref readRef(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Ref.Kind kind = null;
        @Nullable String act = null;
        @Nullable String subject = null;
        @Nullable String id = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> kind = refKind(string(parser, field));
                case ACT -> act = nullableString(parser, field).orElse(null);
                case SUBJECT -> subject = nullableString(parser, field).orElse(null);
                case ID -> id = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, REF_MEMBERS.toArray(String[]::new));
        return new Ref(kind, act, subject, id);
    }

    private static void writeSteps(JsonGenerator generator, List<String> steps) throws IOException {
        generator.writeArrayFieldStart(STEPS);
        for (var step : steps) {
            generator.writeString(step);
        }
        generator.writeEndArray();
    }

    private static void writeRefs(JsonGenerator generator, List<Ref> refs) throws IOException {
        generator.writeArrayFieldStart(REFS);
        for (var ref : refs) {
            generator.writeStartObject();
            generator.writeStringField(KIND, ref.kind().wireName());
            writeNullable(generator, ACT, ref.act());
            writeNullable(generator, SUBJECT, ref.subject());
            writeNullable(generator, ID, ref.id());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static Kind kind(String wireName) {
        return Kind.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(KIND, wireName)));
    }

    private static Status status(String wireName) {
        return Status.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(STATUS, wireName)));
    }

    private static Format format(String wireName) {
        return Format.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(FORMAT, wireName)));
    }

    private static Optional<Reason> reason(String wireName) {
        return Optional.of(Reason.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(REASON, wireName))));
    }

    private static Ref.Kind refKind(String wireName) {
        return Ref.Kind.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(KIND, wireName)));
    }

    private static void writeNullable(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }
}
