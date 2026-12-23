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

import java.util.Objects;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;

/**
 * The origin of a change a chat led to (PM-WF-24): the chat and the turn of the accepted proposal. On a record it is
 * the member {@code origin: {kind: chat, chat_id, turn_id}} (a staged row, a change of a draft, an item's disposition
 * as its {@code disposition_origin}, a description stored as a source); a change no chat led to carries none.
 *
 * @param chatId the chat whose proposal the operator accepted
 * @param turnId the turn of that proposal
 * @since 0.1
 */
public record ChatOrigin(ChatId chatId, TurnId turnId) {

    /** The wire value of the member {@code kind}: the one kind of origin this record states. */
    public static final String KIND = "chat";

    /**
     * @throws NullPointerException if a member is {@code null}
     */
    public ChatOrigin {
        Objects.requireNonNull(chatId, "chatId");
        Objects.requireNonNull(turnId, "turnId");
    }

    /**
     * @param chatId the chat's id in its written form
     * @param turnId the turn's id in its written form
     * @return the origin
     * @throws IllegalArgumentException if an id is outside its grammar
     */
    public static ChatOrigin of(String chatId, String turnId) {
        return new ChatOrigin(new ChatId(chatId), new TurnId(turnId));
    }
}
