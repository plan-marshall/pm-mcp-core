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


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.workflow.chat.ChatSubject;

/**
 * {@code chat.apply}: hands an accepted change to the subject's apply path through the {@link ApplyPort} the subject
 * plans implement, answering {@code queued}, {@code applied} or {@code refused} with the finding (state-catalogue.adoc
 * § Chatting with the Planning Role, {@code chat.apply}). Nothing changes without an accepted proposal; the primitive
 * receives the accepted change and never interprets an operator message. An applied follow-up from a chat about ended
 * work names the start it opened: the outcome {@code applied} carries the fact {@value #ENTRY_ID_FACT}.
 *
 * @since 0.1
 */
public final class ChatApplyPrimitive
        extends ChatPrimitive<ChatApplyPrimitive.Params, ChatApplyPrimitive.Outcome> {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "chat.apply";

    /** The fact that carries the finding of a refused apply. */
    public static final String FINDING_FACT = "finding";

    /** The fact that names the pending entry an applied follow-up opened. */
    public static final String ENTRY_ID_FACT = "entry_id";

    private final ApplyPort port;

    /**
     * @param port the subject's apply path
     */
    public ChatApplyPrimitive(ApplyPort port) {
        super(PRIMITIVE_ID, Params.class, Outcome.class);
        this.port = Objects.requireNonNull(port, "port");
    }

    @Override
    public PrimitiveResult<Outcome> execute(WorkflowExecutionContext context, Params parameters) {
        Objects.requireNonNull(parameters, "parameters");
        var applied = port.apply(parameters.subject(), parameters.proposalId(), parameters.change(),
                parameters.origin());
        Objects.requireNonNull(applied, "applied");
        var entryId = applied.entryId();
        return switch (applied.status()) {
            case QUEUED -> new PrimitiveResult<>(Outcome.QUEUED, Map.of(), null);
            case APPLIED -> new PrimitiveResult<>(Outcome.APPLIED,
                    entryId == null ? Map.of() : Map.of(ENTRY_ID_FACT, entryId), null);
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
         * @param origin     the chat and the turn of the accepted proposal, which the path records on what it writes
         * @return what the subject's apply path did
         */
        ApplyResult apply(ChatSubject subject, String proposalId, String change, ChatOrigin origin);
    }

    /**
     * What the subject's apply path did with an accepted change.
     *
     * @param status  the closed outcome
     * @param finding the finding of a refusal; {@code null} for the other outcomes
     * @param entryId the pending entry an applied follow-up opened; {@code null} for every other result
     * @since 0.1
     */
    public record ApplyResult(Status status, @Nullable String finding, @Nullable String entryId) {

        /**
         * @throws NullPointerException     if the status is {@code null}
         * @throws IllegalArgumentException if a refusal carries no finding or another outcome carries one, or a
         *                                  result that is not applied names an entry
         */
        public ApplyResult {
            Objects.requireNonNull(status, "status");
            if (entryId != null && (status != Status.APPLIED || entryId.isBlank())) {
                throw new IllegalArgumentException("Only an applied result names the entry it opened");
            }
            if ((status == Status.REFUSED) != (finding != null)) {
                throw new IllegalArgumentException("A refused result carries its finding, and only it does");
            }
            if (finding != null && finding.isBlank()) {
                throw new IllegalArgumentException("The finding of a refusal is not blank");
            }
        }

        /** @return a queued result */
        public static ApplyResult queued() {
            return new ApplyResult(Status.QUEUED, null, null);
        }

        /** @return an applied result */
        public static ApplyResult applied() {
            return new ApplyResult(Status.APPLIED, null, null);
        }

        /**
         * @param entryId the pending entry the applied follow-up opened
         * @return an applied result that names the start it opened
         */
        public static ApplyResult applied(String entryId) {
            return new ApplyResult(Status.APPLIED, null, Objects.requireNonNull(entryId, ENTRY_ID_FACT));
        }

        /**
         * @param finding why a check of the apply path failed
         * @return a refused result carrying the finding
         */
        public static ApplyResult refused(String finding) {
            return new ApplyResult(Status.REFUSED, finding, null);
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
     * @param origin     the chat and the turn of the accepted proposal
     * @since 0.1
     */
    @Builder
    public record Params(ChatSubject subject, String proposalId, String change, ChatOrigin origin) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Params {
            Objects.requireNonNull(subject, "subject");
            Objects.requireNonNull(proposalId, "proposalId");
            Objects.requireNonNull(change, "change");
            Objects.requireNonNull(origin, "origin");
        }
    }

    /**
     * The closed outcomes of {@code chat.apply}.
     *
     * @since 0.1
     */
    public enum Outcome implements ChatPrimitive.Outcome {
        /** The change is queued for the subject's next boundary. */
        QUEUED(OutcomeClass.SUCCESS),
        /** The change was applied at once. */
        APPLIED(OutcomeClass.SUCCESS),
        /** A check of the apply path failed; the finding is shown. */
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
