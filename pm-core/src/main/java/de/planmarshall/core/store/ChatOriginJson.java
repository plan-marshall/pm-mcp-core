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

import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import lombok.experimental.UtilityClass;

/**
 * The one written form of a {@link ChatOrigin}, {@code {kind: chat, chat_id, turn_id}}, shared by the codecs of the
 * records that carry one, so the member is read and written the same way on every record (PM-WF-24).
 * <p>
 * The form is closed: an undeclared member, a missing one, a {@code kind} other than {@code chat} and an id outside its
 * grammar are refused.
 *
 * @since 0.1
 */
@UtilityClass
class ChatOriginJson {

    static final String FIELD_KIND = "kind";
    static final String FIELD_CHAT_ID = "chat_id";
    static final String FIELD_TURN_ID = "turn_id";

    /** The members of the object, in the order they are written; all are required. */
    static final List<String> MEMBERS = List.of(FIELD_KIND, FIELD_CHAT_ID, FIELD_TURN_ID);

    /**
     * Writes the origin as the object member {@code field}.
     *
     * @param generator the generator, positioned inside an object
     * @param field     the member's name
     * @param origin    the origin
     * @throws IOException if the generator cannot write
     */
    static void write(JsonGenerator generator, String field, ChatOrigin origin) throws IOException {
        generator.writeObjectFieldStart(field);
        generator.writeStringField(FIELD_KIND, ChatOrigin.KIND);
        generator.writeStringField(FIELD_CHAT_ID, origin.chatId().value());
        generator.writeStringField(FIELD_TURN_ID, origin.turnId().value());
        generator.writeEndObject();
    }

    /**
     * Reads the origin the parser stands on.
     *
     * @param parser the parser, on the start of the object
     * @param name   the member's name, for the refusal
     * @return the origin
     * @throws IOException if the parser cannot read
     */
    static ChatOrigin read(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String kind = null;
        String chatId = null;
        String turnId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = string(parser, field);
                case FIELD_CHAT_ID -> chatId = string(parser, field);
                case FIELD_TURN_ID -> turnId = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, MEMBERS.toArray(String[]::new));
        if (!ChatOrigin.KIND.equals(kind)) {
            throw unreadable("'%s.kind' has the undeclared value '%s'".formatted(name, kind));
        }
        try {
            return ChatOrigin.of(chatId, turnId);
        } catch (IllegalArgumentException e) {
            throw unreadable("'%s' names no chat and turn: %s".formatted(name, e.getMessage()), e);
        }
    }
}
