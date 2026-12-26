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

import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/**
 * The engine port that ends and fences the workers of a plan or an epic and cancels its running jobs (Runtime Lifecycle
 * § Pausing and Starting a Plan, the pause point {@code now}; PM-WORK-2; Model Work § An Epic's Actions). The
 * operator's act on a plan or epic lives in {@code pm-workflow}; the workers, their jobs and the fencing belong to
 * {@code pm-runtime}, so the act asks this port once rather than reaching into the runtime's supervisor.
 * <p>
 * A request names its scope ({@link EndRequest.Scope#PLAN} or {@link EndRequest.Scope#EPIC}), its kind and its
 * instant, so a later act that ends workers for another reason adds a kind here without changing the method:
 * {@link #PAUSE_AT_ONCE} is the pause of a plan at once, which maps onto the runtime's {@code EndCause.PAUSE_AT_ONCE}
 * and its {@code JobRunner.CancelCause.PLAN_PAUSED_NOW}; {@link #CANCEL} is the epic cancel's worker end and
 * {@link #RELEASED} that of a plan or epic the release of its project ends. The runtime of {@code pm-runtime}
 * implements the port; no class of {@code pm-core} does, and the assembly wires the implementation. A kind the
 * implementation maps onto no end cause is a {@link EndResult.Refused} value with a named reason, never an exception
 * and never a silently ignored request.
 *
 * @since 0.1
 */
public interface WorkerEndPort {

    /** The kind of a request that ends the workers of a plan at once, as the operator's pause with the point now. */
    String PAUSE_AT_ONCE = "pause_at_once";

    /** The kind of a request that ends the workers and jobs of a plan because the plan itself ends. */
    String PLAN_ENDED = "plan_ended";

    /**
     * The kind of a request that ends the workers and jobs of an epic because the operator cancelled it, or because the
     * resolution of an integrity hold aborted it.
     */
    String CANCEL = "cancel";

    /** The kind of a request that ends the workers and jobs of a plan or an epic because its project is released. */
    String RELEASED = "released";

    /**
     * Ends and fences the workers of the plan or epic and cancels its running jobs.
     *
     * @param request the scope and the kind of end the act asks for
     * @return what the runtime ended, or the refusal of a kind it cannot map
     */
    EndResult end(EndRequest request);

    /**
     * What the engine asks the port to end: the workers and the jobs of one scope, for one kind of end.
     *
     * @param planId the plan or epic id named by the request; the plan-scoped port's accessor carries the scope id
     * @param kind   the kind of end, one of the constants of this port
     * @param at     the instant of the act
     * @param scope  whether the id names a plan or an epic
     * @since 0.1
     */
    @Builder
    record EndRequest(String planId, String kind, Instant at, Scope scope) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the scope id or the kind is blank
         */
        public EndRequest {
            requireNonBlank(planId, "planId");
            requireNonBlank(kind, "kind");
            Objects.requireNonNull(at, "at");
            Objects.requireNonNull(scope, "scope");
        }

        /**
         * The plan-scope request.
         *
         * @param planId the plan whose workers and jobs end
         * @param kind   the kind of end
         * @param at     the instant of the act
         */
        public EndRequest(String planId, String kind, Instant at) {
            this(planId, kind, at, Scope.PLAN);
        }

        /**
         * @param epicId the epic whose workers and jobs end
         * @param kind   the kind of end
         * @param at     the instant of the act
         * @return an epic-scope request
         */
        public static EndRequest epic(String epicId, String kind, Instant at) {
            return new EndRequest(epicId, kind, at, Scope.EPIC);
        }

        /**
         * What scope a request names.
         *
         * @since 0.1
         */
        public enum Scope {
            /** The id names a plan. */
            PLAN,
            /** The id names an epic. */
            EPIC
        }
    }

    /**
     * What one request returns: what ended, or the refusal of the kind.
     *
     * @since 0.1
     */
    sealed interface EndResult permits EndResult.Ended, EndResult.Refused {

        /**
         * The runtime ended the scope's workers and jobs; a plan or epic with none ends nothing and is no refusal. A
         * worker runs as a job, so an ended worker counts like a cancelled job.
         *
         * @param jobsCancelled the number of the scope's workers and other jobs the request ended
         * @since 0.1
         */
        record Ended(int jobsCancelled) implements EndResult {

            /**
             * @throws IllegalArgumentException if the count is negative
             */
            public Ended {
                if (jobsCancelled < 0) {
                    throw new IllegalArgumentException("jobsCancelled must be at least 0: " + jobsCancelled);
                }
            }
        }

        /**
         * The runtime maps the kind onto no end cause; nothing was ended, fenced or cancelled.
         *
         * @param reason why the request was refused, a lower-case snake-case word
         * @since 0.1
         */
        record Refused(String reason) implements EndResult {

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Refused {
                requireNonBlank(reason, "reason");
            }
        }
    }

    private static void requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
