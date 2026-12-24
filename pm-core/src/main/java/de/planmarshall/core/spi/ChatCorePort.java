/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.time.Instant;
import java.util.Objects;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.store.ChatRecord;

/**
 * The port through which a chat's new generation is given the pushed core of its subject (State Catalogue, What a
 * Chat Knows: Re-prime, Budgets). The engine implements it and renders the core from the structured store at the
 * moment it is asked, with the newest turns of the transcript; the runtime asks it when it primes a generation and
 * never reaches the engine otherwise. The assembly wires the implementation.
 * <p>
 * The core is never kept: every call renders it anew, so a generation is primed with the subject as it is then.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ChatCorePort {

    /**
     * @param chat the chat whose generation is primed
     * @return the core of the chat's subject with its transcript window, within the budgets
     */
    Core render(Chat chat);

    /**
     * The chat a core is rendered for.
     *
     * @param chatId  the chat
     * @param subject what the chat is about
     * @param scope   the scope the chat's record lives in
     * @since 0.1
     */
    record Chat(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope) {

        /** @throws NullPointerException if a component is {@code null} */
        public Chat {
            Objects.requireNonNull(chatId, "chatId");
            Objects.requireNonNull(subject, "subject");
            Objects.requireNonNull(scope, "scope");
        }
    }

    /**
     * A rendered core.
     *
     * @param text   the text a generation is primed with: the subject's core, then the transcript window
     * @param tokens the estimated tokens of the text, the context a new generation starts with
     * @param asOf   the instant the core was rendered from the store
     * @since 0.1
     */
    record Core(String text, int tokens, Instant asOf) {

        /**
         * @throws NullPointerException     if the text or the instant is {@code null}
         * @throws IllegalArgumentException if the token estimate is negative
         */
        public Core {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(asOf, "asOf");
            if (tokens < 0) {
                throw new IllegalArgumentException("A token estimate is not negative: " + tokens);
            }
        }
    }
}
