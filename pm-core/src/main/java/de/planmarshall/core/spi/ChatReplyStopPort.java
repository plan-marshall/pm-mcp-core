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

import java.util.Objects;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;

/**
 * The engine port through which the implicit operator link {@code stop} of a running {@code chat.reply} withdraws the
 * reply's task from its worker and stops its job as a pause {@code now} does (Workflow DSL § Implicit Links; State
 * Catalogue § The Reply as It Is Written; PM-IMPL-5).
 * <p>
 * {@link JobStarter} has no cancel, so the stop is asked through this port instead. {@code pm-runtime} implements
 * the port; no class of {@code pm-core} does, and the assembly wires it to the worker stop. A stop the runtime
 * declines is a {@link StopResult.Refused} value, never an exception.
 *
 * @since 0.1
 */
public interface ChatReplyStopPort {

    /**
     * Stops the reply's job.
     *
     * @param request the chat and turn whose reply is stopped
     * @return whether the job was stopped or the request refused
     */
    StopResult stop(StopRequest request);

    /**
     * What the engine asks the port to stop: the chat reply's job of one chat and reply turn.
     *
     * @param chatId the chat's id
     * @param role   the routed planning role of the chat
     * @param turnId the turn the reply is written into
     * @since 0.1
     */
    record StopRequest(ChatId chatId, String role, TurnId turnId) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the role is blank
         */
        public StopRequest {
            Objects.requireNonNull(chatId, "chatId");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(turnId, "turnId");
            if (role.isBlank()) {
                throw new IllegalArgumentException("The role of a chat reply is not blank");
            }
        }
    }

    /**
     * What one stop returns: the job stopped, or the refusal.
     *
     * @since 0.1
     */
    sealed interface StopResult permits StopResult.Stopped, StopResult.Refused {

        /**
         * The reply's task was withdrawn and its job stopped.
         *
         * @since 0.1
         */
        record Stopped() implements StopResult {
        }

        /**
         * The runtime declined the stop; nothing was stopped.
         *
         * @param reason why the stop was refused
         * @since 0.1
         */
        record Refused(String reason) implements StopResult {

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Refused {
                Objects.requireNonNull(reason, "reason");
                if (reason.isBlank()) {
                    throw new IllegalArgumentException("A refused stop carries its reason");
                }
            }
        }
    }
}
