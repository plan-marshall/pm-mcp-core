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

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.workflow.chat.ChatCore;
import de.planmarshall.workflow.chat.ChatRouting;
import de.planmarshall.workflow.chat.ChatSubject;

/**
 * {@code chat.open}: resolves the routed planning role and mints the chat, answering {@code opened} or {@code refused}
 * with the reason when the routed role does not qualify or no role exists (state-catalogue.adoc § Chatting with the
 * Planning Role, {@code chat.open}). The primitive starts no worker and calls nothing of the runtime; when the route
 * is qualified it reads the chat's context summary from the store, what the role will be given at its first turn,
 * and records the chat record. The core itself is rendered when a generation is primed, never kept from here.
 *
 * @since 0.1
 */
public final class ChatOpenPrimitive
        extends ChatPrimitive<ChatOpenPrimitive.Params, ChatOpenPrimitive.Outcome> {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "chat.open";

    /** The fact that carries the minted chat id. */
    public static final String CHAT_ID_FACT = "chat_id";

    /** The fact that carries the routed role. */
    public static final String ROLE_FACT = "role";

    /** The fact that carries the disabled reason code of a refusal. */
    public static final String REASON_FACT = "reason";

    /** The fact that carries the detail of a refusal, which names the harness where the harness is the cause. */
    public static final String DETAIL_FACT = "detail";

    /**
     * The fact that carries the chat's context summary, {@code {knows: [{key, args}], as_of}}: what the role will be
     * given at its first turn, read from the store when the chat is opened.
     */
    public static final String CONTEXT_FACT = "context";

    private final ChatRouting routing;
    private final ChatRecordStore store;
    private final ChatCore core;

    /**
     * @param routing the routing of chat subjects to their planning role
     * @param store   the chat record store
     * @param core    the reader of a subject's core, which renders the context summary from the store
     */
    public ChatOpenPrimitive(ChatRouting routing, ChatRecordStore store, ChatCore core) {
        super(PRIMITIVE_ID, Params.class, Outcome.class);
        this.routing = Objects.requireNonNull(routing, "routing");
        this.store = Objects.requireNonNull(store, "store");
        this.core = Objects.requireNonNull(core, "core");
    }

    @Override
    public PrimitiveResult<Outcome> execute(WorkflowExecutionContext context, Params parameters) {
        Objects.requireNonNull(parameters, "parameters");
        var route = routing.route(parameters.subject());
        return switch (route) {
            case ChatRouting.Route.Disabled disabled -> new PrimitiveResult<>(Outcome.REFUSED,
                    Map.of(REASON_FACT, disabled.reason().wireName(), DETAIL_FACT, disabled.detail()), null);
            case ChatRouting.Route.Enabled enabled -> {
                var subject = parameters.subject().recordSubject();
                var scope = parameters.subject().recordScope();
                var summary = core.summary(subject, scope);
                var opened = store.open(subject, scope, enabled.role());
                yield new PrimitiveResult<>(Outcome.OPENED, Map.of(CHAT_ID_FACT, opened.chatId().value(),
                        ROLE_FACT, opened.role(), CONTEXT_FACT, summary.toFacts()), null);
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
    public enum Outcome implements ChatPrimitive.Outcome {
        /** The chat was routed to a qualified role and minted. */
        OPENED(OutcomeClass.SUCCESS),
        /** The routed role does not qualify or no role exists; the reason is shown. */
        REFUSED(OutcomeClass.FAILURE);

        private final OutcomeClass outcomeClass;

        Outcome(OutcomeClass outcomeClass) {
            this.outcomeClass = outcomeClass;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }
}
