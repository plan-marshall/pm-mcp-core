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
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.LockKey;

/**
 * The engine port through which the runtime steps a scope now (PLAN-CL-17 D2): the act {@code retry_now} of the
 * hold {@code stalled} runs the scope's next server step at once through it. The runtime calls it; the engine's own
 * implementation is the step, and the assembly adapts that implementation to this port (the wiring is owed to
 * {@code plan-marshall-mcp}; the runtime may not depend on the engine).
 *
 * @since 0.1
 */
public interface ScopeStepNow {

    /**
     * Steps the scope now.
     *
     * @param request the scope, the reason and the operator's channel
     * @return {@link Result#stepped()}, or the refusal and its cause
     */
    Result stepNow(StepNow request);

    /**
     * What the port answers.
     *
     * @since 0.1
     */
    sealed interface Result permits Stepped, Refused {

        /** @return the {@code stepped} answer */
        static Result stepped() {
            return new Stepped();
        }

        /**
         * @param cause why the scope was not stepped
         * @return the refusal with its cause
         */
        static Result refused(Cause cause) {
            return new Refused(cause);
        }
    }

    /** The scope was stepped. */
    record Stepped() implements Result {
    }

    /**
     * The scope was not stepped.
     *
     * @param cause why it was not stepped
     * @since 0.1
     */
    record Refused(Cause cause) implements Result {

        /** @throws NullPointerException if the cause is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * Why a step was refused.
     *
     * @since 0.1
     */
    enum Cause {
        /** No plan or epic has the id. */
        UNKNOWN_SCOPE("unknown_scope"),
        /** The scope ended already; there is no next step. */
        ALREADY_ENDED("already_ended"),
        /** The scope's state offers no step now. */
        NOT_OFFERED("not_offered");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the cause in a representation */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The step of one scope.
     *
     * @param scopeType the type of the scope: {@code plan} or {@code epic}
     * @param scopeId   the id of the plan or epic
     * @param reason    why the step runs now; the operator's reason of the act
     * @param channel   the client of the act
     * @param deviceId  the paired device of the web app; {@code null} where there is none
     * @since 0.1
     */
    @Builder
    record StepNow(String scopeType, String scopeId, String reason, ScopeEnd.Channel channel,
    @Nullable String deviceId) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the scope type is neither plan nor epic, the id is outside its
         *                                  grammar or is the entry form, or the reason is blank
         */
        public StepNow {
            Objects.requireNonNull(scopeType, "scopeType");
            if (!"plan".equals(scopeType) && !"epic".equals(scopeType)) {
                throw new IllegalArgumentException("Not a scope type for a step now: %s".formatted(scopeType));
            }
            Objects.requireNonNull(scopeId, "scopeId");
            if (!LockKey.isIdentifier(scopeId) || EntryId.parse(scopeId).isPresent()) {
                throw new IllegalArgumentException("Not an identifier for a step now: %s".formatted(scopeId));
            }
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("A step now is the operator's act and needs a reason");
            }
            Objects.requireNonNull(channel, "channel");
        }
    }
}
