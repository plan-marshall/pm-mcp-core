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
 * The port through which the act {@code observe_now} of the hold {@code overdue} makes the wait observe what it awaits
 * at once, within the provider's re-poll cadence (PLAN-CL-19 D4). The runtime calls it; the assembly
 * {@code plan-marshall-mcp} adapts the observation of PLAN-PV-02's check runs to it, because a provider module may not
 * depend on {@code pm-runtime} (owed outside).
 *
 * @since 0.1
 */
public interface WaitObservation {

    /**
     * Asks the wait to observe what it awaits now.
     *
     * @param request the scope, the wait and the operator's act
     * @return {@link Result#observed()}, or the refusal with its cause
     */
    Result observeNow(Request request);

    /**
     * One observation request.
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
    sealed interface Result permits Observed, Refused {

        /** @return the observed answer */
        static Result observed() {
            return new Observed();
        }

        /**
         * @param cause why the observation did not run
         * @return the refusal with its cause
         */
        static Result refused(Cause cause) {
            return new Refused(cause);
        }
    }

    /** The observation was taken. */
    record Observed() implements Result {
    }

    /**
     * The observation was not taken.
     *
     * @param cause why the observation was refused
     * @since 0.1
     */
    record Refused(Cause cause) implements Result {

        /** @throws NullPointerException if the cause is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * Why an observation was refused.
     *
     * @since 0.1
     */
    enum Cause {
        /** No scope or wait with the id. */
        UNKNOWN_SCOPE("unknown_scope"),
        /** The scope rests in no stall-watched wait. */
        NOT_OFFERED("not_offered"),
        /** The provider's cadence does not admit another observation now. */
        CADENCE_REFUSED("cadence_refused");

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
