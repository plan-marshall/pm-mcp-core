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
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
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
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.store.ChatRecord.Scope;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.State;
import de.planmarshall.core.store.ChatRecord.Subject;
import de.planmarshall.core.store.ChatRecord.SubjectKind;

/**
 * Reads and writes the chat record of a subject's chat directory (Store Schemas § Chat Records).
 * <p>
 * The reader checks the {@code format_version} first, then reads every member strictly: each at most once, only the
 * declared members, every required member, one JSON type per member, and the rules of the record. Whatever does not
 * parse is a {@link StoreRefusal} naming the file. The writer writes every member in the order of the schema.
 *
 * @since 0.1
 */
@UtilityClass
public class ChatRecordCodec {

    private static final String CHAT_ID = "chat_id";
    private static final String SUBJECT = "subject";
    private static final String ROLE = "role";
    private static final String SCOPE = "scope";
    private static final String STATE = "state";
    private static final String KIND = "kind";
    private static final String ID = "id";
    private static final String TYPE = "type";
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of the record, in the order of the schema. */
    static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, CHAT_ID, SUBJECT, ROLE, SCOPE, STATE);

    /** The members of the subject object, in the order of the schema. */
    static final List<String> SUBJECT_MEMBERS = List.of(KIND, ID);

    /** The members of the scope object, in the order of the schema. */
    static final List<String> SCOPE_MEMBERS = List.of(TYPE, ID);

    /**
     * @param chatRecord a chat record
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(ChatRecord chatRecord) {
        Objects.requireNonNull(chatRecord, "chatRecord");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, ChatRecord.FORMAT_VERSION);
            generator.writeStringField(CHAT_ID, chatRecord.chatId().value());
            generator.writeObjectFieldStart(SUBJECT);
            generator.writeStringField(KIND, chatRecord.subject().kind().wireName());
            generator.writeStringField(ID, chatRecord.subject().id());
            generator.writeEndObject();
            generator.writeStringField(ROLE, chatRecord.role());
            generator.writeObjectFieldStart(SCOPE);
            generator.writeStringField(TYPE, chatRecord.scope().type().wireName());
            writeNullable(generator, ID, chatRecord.scope().id());
            generator.writeEndObject();
            generator.writeStringField(STATE, chatRecord.state().wireName());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Chat record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the record file the document was read from, named by a refusal
     * @param document a chat record, UTF-8 encoded
     * @return the record
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a chat
     *                      record
     */
    public static ChatRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, ChatRecord.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(e.getMessage(), e);
            }
        });
    }

    private static ChatRecord readDocument(JsonParser parser) throws IOException {
        var chatRecord = ChatRecord.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> parser.skipChildren();
                case CHAT_ID -> chatRecord.chatId(new ChatId(string(parser, field)));
                case SUBJECT -> chatRecord.subject(readSubject(parser));
                case ROLE -> chatRecord.role(string(parser, field));
                case SCOPE -> chatRecord.scope(readScope(parser));
                case STATE -> chatRecord.state(state(string(parser, field)));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "chat record", MEMBERS.toArray(String[]::new));
        return chatRecord.build();
    }

    private static Subject readSubject(JsonParser parser) throws IOException {
        requireObject(parser, SUBJECT);
        SubjectKind kind = null;
        String id = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> kind = subjectKind(string(parser, field));
                case ID -> id = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, SUBJECT, SUBJECT_MEMBERS.toArray(String[]::new));
        return new Subject(kind, id);
    }

    private static Scope readScope(JsonParser parser) throws IOException {
        requireObject(parser, SCOPE);
        ScopeType type = null;
        @Nullable String id = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case TYPE -> type = scopeType(string(parser, field));
                case ID -> id = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, SCOPE, SCOPE_MEMBERS.toArray(String[]::new));
        return new Scope(type, id);
    }

    private static SubjectKind subjectKind(String wireName) {
        return SubjectKind.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(KIND, wireName)));
    }

    private static ScopeType scopeType(String wireName) {
        return ScopeType.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(TYPE, wireName)));
    }

    private static State state(String wireName) {
        return State.fromWireName(wireName)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(STATE, wireName)));
    }

    private static void writeNullable(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }
}
