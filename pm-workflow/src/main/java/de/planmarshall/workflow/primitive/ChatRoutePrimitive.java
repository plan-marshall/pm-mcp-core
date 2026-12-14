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

/**
 * {@code chat.route}: whether the chat has a proposal still open, answering {@code proposal_open} or
 * {@code no_proposal} (state-catalogue.adoc § Chatting with the Planning Role, {@code chat.route}).
 *
 * @since 0.1
 */
public final class ChatRoutePrimitive implements Primitive<ChatRoutePrimitive.Params, ChatRoutePrimitive.Outcome> {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "chat.route";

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
        return new PrimitiveResult<>(parameters.proposalOpen() ? Outcome.PROPOSAL_OPEN : Outcome.NO_PROPOSAL,
                Map.of(), null);
    }

    /**
     * The parameters of {@code chat.route}.
     *
     * @param proposalOpen whether the chat has a proposal still open
     * @since 0.1
     */
    public record Params(boolean proposalOpen) {
    }

    /**
     * The closed outcomes of {@code chat.route}.
     *
     * @since 0.1
     */
    public enum Outcome implements PrimitiveOutcome {
        /** A proposal is still open and awaits the operator's read-back. */
        PROPOSAL_OPEN("proposal_open", OutcomeClass.SUCCESS),
        /** No proposal is open; the chat waits for the next message. */
        NO_PROPOSAL("no_proposal", OutcomeClass.SKIP);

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
