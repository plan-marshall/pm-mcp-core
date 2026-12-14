/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.util.Map;
import java.util.Objects;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.workflow.chat.ChatSubject;

/**
 * {@code chat.end}: closes the chat as ended (state-catalogue.adoc § Chatting with the Planning Role, {@code chat.end}).
 * The nested {@link Carried} primitive is {@code chat.carried}, which closes a called chat as {@code proposed} when it
 * carries an accepted proposal to its caller.
 *
 * @since 0.1
 */
public final class ChatEndPrimitive implements Primitive<ChatEndPrimitive.Params, ChatEndPrimitive.Outcome> {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "chat.end";

    /** The fact that carries the closed chat id. */
    public static final String CHAT_ID_FACT = "chat_id";

    private final ChatRecordStore store;

    /**
     * @param store the chat record store
     */
    public ChatEndPrimitive(ChatRecordStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    @Override
    public String id() {
        return PRIMITIVE_ID;
    }

    @Override
    public Class<Params> parameterType() {
        return Params.class;
    }

    @Override
    public Class<Outcome> outcomeType() {
        return Outcome.class;
    }

    @Override
    public AwaitedEvent awaitedEvent() {
        return AwaitedEvent.NONE;
    }

    @Override
    public PrimitiveResult<Outcome> execute(WorkflowExecutionContext context, Params parameters) {
        Objects.requireNonNull(parameters, "parameters");
        var closed = close(store, parameters.subject(), ChatRecord.State.ENDED);
        return new PrimitiveResult<>(Outcome.ENDED, Map.of(CHAT_ID_FACT, closed.chatId().value()), null);
    }

    private static ChatRecord close(ChatRecordStore store, ChatSubject subject, ChatRecord.State state) {
        var current = store.current(subject.recordSubject(), subject.recordScope())
                .orElseThrow(() -> new IllegalStateException("the chat is not open: " + subject.id()));
        if (!current.isOpen()) {
            throw new IllegalStateException("the chat is not open: " + subject.id());
        }
        var closed = current.toBuilder().state(state).build();
        store.write(closed);
        return closed;
    }

    /**
     * The parameters of {@code chat.end}.
     *
     * @param subject the chat's subject
     * @since 0.1
     */
    public record Params(ChatSubject subject) {

        /** @throws NullPointerException if the subject is {@code null} */
        public Params {
            Objects.requireNonNull(subject, "subject");
        }
    }

    /**
     * The closed outcomes of {@code chat.end}.
     *
     * @since 0.1
     */
    public enum Outcome implements PrimitiveOutcome {
        /** The chat closed as ended. */
        ENDED("ended", OutcomeClass.SUCCESS);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        Outcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /**
     * {@code chat.carried}: closes a called chat as {@code proposed}, carrying its accepted proposal to the caller.
     *
     * @since 0.1
     */
    public static final class Carried
            implements Primitive<Carried.Params, Carried.Outcome> {

        /** The id of the primitive. */
        public static final String PRIMITIVE_ID = "chat.carried";

        private final ChatRecordStore store;

        /**
         * @param store the chat record store
         */
        public Carried(ChatRecordStore store) {
            this.store = Objects.requireNonNull(store, "store");
        }

        @Override
        public String id() {
            return PRIMITIVE_ID;
        }

        @Override
        public Class<Params> parameterType() {
            return Params.class;
        }

        @Override
        public Class<Outcome> outcomeType() {
            return Outcome.class;
        }

        @Override
        public AwaitedEvent awaitedEvent() {
            return AwaitedEvent.NONE;
        }

        @Override
        public PrimitiveResult<Outcome> execute(WorkflowExecutionContext context, Params parameters) {
            Objects.requireNonNull(parameters, "parameters");
            var closed = close(store, parameters.subject(), ChatRecord.State.PROPOSED);
            return new PrimitiveResult<>(Outcome.PROPOSED, Map.of(CHAT_ID_FACT, closed.chatId().value()), null);
        }

        /**
         * The parameters of {@code chat.carried}.
         *
         * @param subject the chat's subject
         * @since 0.1
         */
        public record Params(ChatSubject subject) {

            /** @throws NullPointerException if the subject is {@code null} */
            public Params {
                Objects.requireNonNull(subject, "subject");
            }
        }

        /**
         * The closed outcomes of {@code chat.carried}.
         *
         * @since 0.1
         */
        public enum Outcome implements PrimitiveOutcome {
            /** The chat closed and its accepted proposal was carried to the caller. */
            PROPOSED("proposed", OutcomeClass.SUCCESS);

            private final String wireName;
            private final OutcomeClass outcomeClass;

            Outcome(String wireName, OutcomeClass outcomeClass) {
                this.wireName = wireName;
                this.outcomeClass = outcomeClass;
            }

            @Override
            public String wireName() {
                return wireName;
            }

            @Override
            public OutcomeClass outcomeClass() {
                return outcomeClass;
            }
        }
    }
}
