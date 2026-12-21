/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.envelope.EnvelopeEntity.State;

/**
 * The link vocabulary of the envelope entity unit ({@code envelope.task.active},
 * {@code envelope.task.awaiting_answer} and {@code envelope.completed}): the identifiers offered by each state and the
 * parsing of an offered identifier into its action and entity qualifier.
 * <p>
 * The link schema declarations live in {@code pm-runtime} ({@code LinkSchema}, {@code LinkParameter}); this type
 * carries the pure link vocabulary of the envelope unit in {@code pm-workflow}, so the state machine can decide which
 * link a state offers without importing the runtime. The declaration of the unit's links as data in the runtime is owed
 * outside.
 *
 * @since 0.1
 */
@UtilityClass
public class EnvelopeLinks {

    /** The acknowledgement of a delivered answer or an offer. */
    public static final String ACK_ACTION = "ack";

    /** The action of completing the current plan task. */
    public static final String SUBMIT_ACTION = "submit";

    /** The action of asking a question for the current plan task. */
    public static final String ASK_ACTION = "ask";

    /** The action of reporting the current plan task infeasible. */
    public static final String INFEASIBLE_ACTION = "infeasible";

    /** The action of yielding the remaining plan tasks. */
    public static final String YIELD_ACTION = "yield";

    private static final String ARG_TASK_ID = "taskId";

    /**
     * A parsed link identifier: the action and its optional qualifier.
     *
     * @param action    the action name
     * @param qualifier the task id or envelope id, or {@code null} for a scope-wide link
     * @since 0.1
     */
    public record Link(String action, @Nullable String qualifier) {

        /**
         * @param action    the action name
         * @param qualifier the qualifier, or {@code null} for a scope-wide link
         * @throws NullPointerException     if the action is {@code null}
         * @throws IllegalArgumentException if the action is blank or the qualifier is blank
         */
        public Link {
            Objects.requireNonNull(action, "action");
            if (action.isBlank()) {
                throw new IllegalArgumentException("A link action must not be blank");
            }
            if (qualifier != null && qualifier.isBlank()) {
                throw new IllegalArgumentException("A link qualifier must not be blank");
            }
        }

        /** @return the link identifier */
        public String identifier() {
            return qualifier == null ? action : action + ":" + qualifier;
        }
    }

    /**
     * @param taskId the current plan task
     * @return the {@code submit:TASK-NNN} link
     */
    public static String submit(String taskId) {
        return SUBMIT_ACTION + ":" + Objects.requireNonNull(taskId, ARG_TASK_ID);
    }

    /**
     * @param taskId the current plan task
     * @return the {@code ask:TASK-NNN} link
     */
    public static String ask(String taskId) {
        return ASK_ACTION + ":" + Objects.requireNonNull(taskId, ARG_TASK_ID);
    }

    /**
     * @param taskId the current plan task
     * @return the {@code infeasible:TASK-NNN} link
     */
    public static String infeasible(String taskId) {
        return INFEASIBLE_ACTION + ":" + Objects.requireNonNull(taskId, ARG_TASK_ID);
    }

    /**
     * @param envelopeId the envelope entity id, for example {@code envelope-1}
     * @return the {@code yield:envelope-M} link
     */
    public static String yieldEnvelope(String envelopeId) {
        return YIELD_ACTION + ":" + Objects.requireNonNull(envelopeId, "envelopeId");
    }

    /**
     * @return the {@code ack} link
     */
    public static String ack() {
        return ACK_ACTION;
    }

    /**
     * Returns the links a state offers.
     *
     * @param state           the envelope entity state
     * @param currentTaskId   the current plan task, named by {@code facts.task_id}
     * @param envelopeId      the envelope id
     * @param answerAvailable whether an answer is delivered in {@code envelope.task.awaiting_answer}
     * @return the offered links in the state's order
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static List<String> offered(State state, String currentTaskId, String envelopeId, boolean answerAvailable) {
        Objects.requireNonNull(state, "state");
        return switch (state) {
            case TASK_ACTIVE -> List.of(submit(currentTaskId), ask(currentTaskId), infeasible(currentTaskId),
                    yieldEnvelope(envelopeId));
            case TASK_AWAITING_ANSWER -> answerAvailable ? List.of(ack()) : List.of();
            case COMPLETED -> List.of();
        };
    }

    /**
     * Parses a link identifier of the form {@code action} or {@code action:qualifier}.
     *
     * @param identifier the link identifier
     * @return the parsed link, or empty when the identifier is malformed
     */
    public static Optional<Link> parse(String identifier) {
        Objects.requireNonNull(identifier, "identifier");
        if (identifier.isBlank()) {
            return Optional.empty();
        }
        var separator = identifier.indexOf(':');
        if (separator < 0) {
            return identifier.isBlank() ? Optional.empty() : Optional.of(new Link(identifier, null));
        }
        if (separator == 0 || separator == identifier.length() - 1 || identifier.indexOf(':', separator + 1) >= 0) {
            return Optional.empty();
        }
        var action = identifier.substring(0, separator);
        var qualifier = identifier.substring(separator + 1);
        if (action.isBlank() || qualifier.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new Link(action, qualifier));
    }
}
