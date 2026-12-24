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

import java.util.Optional;

/**
 * The port through which the task protocol asks which generation a chat's turn belongs to (Model Work, Offer; The
 * Chat Worker): a {@code chat-reply} task of an open chat is offered only to the generation bound to its chat while
 * one lives, and that generation is offered no other task. The runtime's chat worker binding implements it; the
 * engine only asks.
 * <p>
 * The engine asks inside the queue transaction of an offer, so it holds the queue lock while an implementation takes its
 * own locks. The queue lock comes first: an implementation neither takes it nor waits for a thread that does, and no
 * thread takes the queue lock while it holds a lock that these answers need.
 *
 * @since 0.1
 */
public interface ChatOfferBinding {

    /** A binding that binds nothing: every chat-reply task is offered as a task of its role. */
    ChatOfferBinding NONE = new ChatOfferBinding() {

        @Override
        public Optional<String> generationOf(String queueTaskId) {
            return Optional.empty();
        }

        @Override
        public boolean isChatGeneration(String generationId) {
            return false;
        }

        @Override
        public boolean bindsChats() {
            return false;
        }
    };

    /**
     * @return whether chats are bound to generations at all. Where they are, a {@code chat-reply} task is offered to
     *         the generation bound to it and to no other worker, and waits while none is bound: a worker of the role
     *         that is not the chat's would answer with another task's context and, for a {@code writer} role, with
     *         its write tools. Where they are not ({@link #NONE}), the task is a task of its role
     */
    default boolean bindsChats() {
        return true;
    }

    /**
     * @param queueTaskId a {@code chat-reply} task
     * @return the live generation bound to the task's chat; empty while none lives
     */
    Optional<String> generationOf(String queueTaskId);

    /**
     * @param generationId a generation
     * @return whether the generation is bound to a chat, and so takes that chat's turns alone
     */
    boolean isChatGeneration(String generationId);
}
