/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.ScopeEnd;

/**
 * The port through which the act {@code cancel_run} of the hold {@code overdue} cancels the runs of the head on the
 * provider (PLAN-CL-19 D4). The runtime calls it; the assembly {@code plan-marshall-mcp} adapts PLAN-PV-04
 * deliverable 4's {@code ci.cancel-run} operation to it, because a provider module may not depend on
 * {@code pm-runtime} (owed outside). The wait then observes the cancelled run and routes it as any other failed run;
 * the route of the wait is unchanged until the act is taken.
 *
 * @since 0.1
 */
public interface RunCancelPort {

    /**
     * Cancels the runs of the head the wait awaits.
     *
     * @param request the scope, the wait and the operator's act
     * @return {@link Result#cancelled()}, or the refusal with its cause
     */
    Result cancelRuns(Request request);

    /**
     * One cancel request.
     *
     * @param scopeType the type of the scope: {@code plan} or {@code epic}
     * @param scopeId   the id of the plan or epic
     * @param holdId    the id of the hold episode the operator acted on
     * @param waitId    the state id of the wait
     * @param reason    the operator's reason of the act
     * @param channel   the client of the act
     * @param deviceId  the paired device of a web act; {@code null} on the cli channel
     * @since 0.1
     */
    @Builder
    record Request(String scopeType, String scopeId, String holdId, String waitId, String reason,
    ScopeEnd.Channel channel, @Nullable String deviceId) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Request {
            Objects.requireNonNull(scopeType, "scopeType");
            Objects.requireNonNull(scopeId, "scopeId");
            Objects.requireNonNull(holdId, "holdId");
            Objects.requireNonNull(waitId, "waitId");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(channel, "channel");
        }
    }

    /**
     * What the port answers.
     *
     * @since 0.1
     */
    sealed interface Result permits Cancelled, Refused {

        /** @return the cancelled answer */
        static Result cancelled() {
            return new Cancelled();
        }

        /**
         * @param cause why the runs were not cancelled
         * @return the refusal with its cause
         */
        static Result refused(Cause cause) {
            return new Refused(cause);
        }
    }

    /** The runs of the head were cancelled. */
    record Cancelled() implements Result {
    }

    /**
     * The runs were not cancelled.
     *
     * @param cause why the cancellation was refused
     * @since 0.1
     */
    record Refused(Cause cause) implements Result {

        /** @throws NullPointerException if the cause is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * Why a cancel was refused.
     *
     * @since 0.1
     */
    enum Cause {
        /** No scope or wait with the id. */
        UNKNOWN_SCOPE("unknown_scope"),
        /** The scope rests in no stall-watched wait. */
        NOT_OFFERED("not_offered"),
        /** The head whose runs are to be cancelled could not be resolved. */
        HEAD_UNKNOWN("head_unknown");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the cause in a refusal detail */
        public String wireName() {
            return wireName;
        }
    }
}
