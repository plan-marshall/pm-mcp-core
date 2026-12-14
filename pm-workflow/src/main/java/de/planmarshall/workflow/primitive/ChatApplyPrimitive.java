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
import de.planmarshall.workflow.chat.ChatSubject;
import org.jspecify.annotations.Nullable;

/**
 * {@code chat.apply}: hands an accepted change to the subject's apply path through the {@link ApplyPort} the subject
 * plans implement, answering {@code queued}, {@code applied} or {@code refused} with the finding (state-catalogue.adoc
 * § Chatting with the Planning Role, {@code chat.apply}). Nothing changes without an accepted proposal; the primitive
 * receives the accepted change and never interprets an operator message.
 *
 * @since 0.1
 */
public final class ChatApplyPrimitive implements Primitive<ChatApplyPrimitive.Params, ChatApplyPrimitive.Outcome> {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "chat.apply";

    /** The fact that carries the finding of a refused apply. */
    public static final String FINDING_FACT = "finding";

    private final ApplyPort port;

    /**
     * @param port the subject's apply path
     */
    public ChatApplyPrimitive(ApplyPort port) {
        this.port = Objects.requireNonNull(port, "port");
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
        var applied = port.apply(parameters.subject(), parameters.proposalId(), parameters.change());
        Objects.requireNonNull(applied, "applied");
        return switch (applied.status()) {
            case QUEUED -> new PrimitiveResult<>(Outcome.QUEUED, Map.of(), null);
            case APPLIED -> new PrimitiveResult<>(Outcome.APPLIED, Map.of(), null);
            case REFUSED -> new PrimitiveResult<>(Outcome.REFUSED,
                    Map.of(FINDING_FACT, Objects.requireNonNull(applied.finding(), FINDING_FACT)), null);
        };
    }

    /**
     * The port through which the subject's apply path accepts an accepted change.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ApplyPort {

        /**
         * @param subject    the chat's subject
         * @param proposalId the accepted proposal
         * @param change     the accepted change as structured data
         * @return what the subject's apply path did
         */
        ApplyResult apply(ChatSubject subject, String proposalId, String change);
    }

    /**
     * What the subject's apply path did with an accepted change.
     *
     * @param status  the closed outcome
     * @param finding the finding of a refusal; {@code null} for the other outcomes
     * @since 0.1
     */
    public record ApplyResult(Status status, @Nullable String finding) {

        /**
         * @throws NullPointerException     if the status is {@code null}
         * @throws IllegalArgumentException if a refusal carries no finding or another outcome carries one
         */
        public ApplyResult {
            Objects.requireNonNull(status, "status");
            if ((status == Status.REFUSED) != (finding != null)) {
                throw new IllegalArgumentException("A refused result carries its finding, and only it does");
            }
            if (finding != null && finding.isBlank()) {
                throw new IllegalArgumentException("The finding of a refusal is not blank");
            }
        }

        /** @return a queued result */
        public static ApplyResult queued() {
            return new ApplyResult(Status.QUEUED, null);
        }

        /** @return an applied result */
        public static ApplyResult applied() {
            return new ApplyResult(Status.APPLIED, null);
        }

        /**
         * @param finding why a check of the apply path failed
         * @return a refused result carrying the finding
         */
        public static ApplyResult refused(String finding) {
            return new ApplyResult(Status.REFUSED, finding);
        }

        /**
         * The closed status of an apply path.
         *
         * @since 0.1
         */
        public enum Status {
            /** The change is accepted and waits for its boundary. */
            QUEUED,
            /** The change was applied at once. */
            APPLIED,
            /** A check of the path failed. */
            REFUSED
        }
    }

    /**
     * The parameters of {@code chat.apply}.
     *
     * @param subject    the chat's subject
     * @param proposalId the accepted proposal
     * @param change     the accepted change as structured data
     * @since 0.1
     */
    public record Params(ChatSubject subject, String proposalId, String change) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Params {
            Objects.requireNonNull(subject, "subject");
            Objects.requireNonNull(proposalId, "proposalId");
            Objects.requireNonNull(change, "change");
        }
    }

    /**
     * The closed outcomes of {@code chat.apply}.
     *
     * @since 0.1
     */
    public enum Outcome implements PrimitiveOutcome {
        /** The change is queued for the subject's next boundary. */
        QUEUED("queued", OutcomeClass.SUCCESS),
        /** The change was applied at once. */
        APPLIED("applied", OutcomeClass.SUCCESS),
        /** A check of the apply path failed; the finding is shown. */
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
