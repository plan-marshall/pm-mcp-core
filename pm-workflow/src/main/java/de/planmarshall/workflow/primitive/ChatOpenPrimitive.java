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
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.workflow.chat.ChatRouting;
import de.planmarshall.workflow.chat.ChatSubject;

/**
 * {@code chat.open}: resolves the routed planning role and mints the chat, answering {@code opened} or {@code refused}
 * with the reason when the routed role does not qualify or no role exists (state-catalogue.adoc § Chatting with the
 * Planning Role, {@code chat.open}). The primitive starts no worker and renders no core; it records the chat record
 * only when the route is qualified.
 *
 * @since 0.1
 */
public final class ChatOpenPrimitive implements Primitive<ChatOpenPrimitive.Params, ChatOpenPrimitive.Outcome> {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "chat.open";

    /** The fact that carries the minted chat id. */
    public static final String CHAT_ID_FACT = "chat_id";

    /** The fact that carries the routed role. */
    public static final String ROLE_FACT = "role";

    /** The fact that carries the disabled reason code of a refusal. */
    public static final String REASON_FACT = "reason";

    private final ChatRouting routing;
    private final ChatRecordStore store;

    /**
     * @param routing the routing of chat subjects to their planning role
     * @param store   the chat record store
     */
    public ChatOpenPrimitive(ChatRouting routing, ChatRecordStore store) {
        this.routing = Objects.requireNonNull(routing, "routing");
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
        var route = routing.route(parameters.subject());
        return switch (route) {
            case ChatRouting.Route.Disabled disabled -> new PrimitiveResult<>(Outcome.REFUSED,
                    Map.of(REASON_FACT, disabled.reason().wireName()), null);
            case ChatRouting.Route.Enabled enabled -> {
                var record = store.open(parameters.subject().recordSubject(),
                        parameters.subject().recordScope(), enabled.role());
                yield new PrimitiveResult<>(Outcome.OPENED,
                        Map.of(CHAT_ID_FACT, record.chatId().value(), ROLE_FACT, enabled.role()), null);
            }
        };
    }

    /**
     * The parameters of {@code chat.open}.
     *
     * @param subject the subject the chat is about
     * @since 0.1
     */
    public record Params(ChatSubject subject) {

        /** @throws NullPointerException if the subject is {@code null} */
        public Params {
            Objects.requireNonNull(subject, "subject");
        }
    }

    /**
     * The closed outcomes of {@code chat.open}.
     *
     * @since 0.1
     */
    public enum Outcome implements PrimitiveOutcome {
        /** The chat was routed to a qualified role and minted. */
        OPENED("opened", OutcomeClass.SUCCESS),
        /** The routed role does not qualify or no role exists; the reason is shown. */
        REFUSED("refused", OutcomeClass.FAILURE);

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
