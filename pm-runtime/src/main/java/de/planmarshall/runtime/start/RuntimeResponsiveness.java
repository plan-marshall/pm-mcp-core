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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.api.runtime.RuntimeRecord;
import de.planmarshall.runtime.start.RuntimeSelfWatch.LateHeartbeat;

/**
 * The status report "not responding" (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Runtime
 * Self-Watch and Drain, Stop &amp; Upgrade, {@code pm-operator status}).
 * <p>
 * The runtime's own status answer is {@link #statusOf(RuntimeSelfWatch)}: it carries {@code not responding} with the
 * age of the late heartbeat ({@link LateHeartbeat}) when the self-watch reports a late one, and {@code running} while
 * the heartbeats are fresh. {@link #classify(Optional, boolean, StatusCall)} is the pure classifier the client calls
 * with values it read: the record of {@code state/runtime.json} (pid and start instant), the liveness of that process,
 * and the outcome of its own status call (answered with the runtime's own status, or no answer within the runtime start
 * timeout). It yields:
 * <ul>
 * <li>{@code not running} when no live runtime is recorded; it starts nothing;</li>
 * <li>{@code not responding} with the recorded pid when a live process did not answer;</li>
 * <li>{@code not responding} with the heartbeat's age when an answer carries a late heartbeat;</li>
 * <li>{@code running} when an answer is free of late heartbeats.</li>
 * </ul>
 * The round trip itself — the status call, its timeout and the reading of {@code state/runtime.json} by the client —
 * is the client's and owed to {@code plan-marshall/pm-mcp-clients}.
 *
 * @since 0.1
 */
@UtilityClass
public final class RuntimeResponsiveness {

    /** The status the runtime answers while it runs with fresh heartbeats. */
    public static final String RUNNING = "running";

    /** The status when no live runtime is recorded. */
    public static final String NOT_RUNNING = "not_running";

    /** The status when a live runtime does not answer or answers with a late heartbeat. */
    public static final String NOT_RESPONDING = "not_responding";

    /** The three states the report can state. */
    public enum State {

        /** A recorded live runtime answered with fresh heartbeats. */
        RUNNING("running"),
        /** No live runtime is recorded. */
        NOT_RUNNING("not_running"),
        /** A live runtime did not answer, or answered with a late heartbeat. */
        NOT_RESPONDING("not_responding");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the wire name of the state
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The runtime's own status answer: {@code running} with fresh heartbeats, or {@code not responding} with the late
     * heartbeats and their age since the last stamp or touch.
     *
     * @param state          the answer's state
     * @param lateHeartbeats the late heartbeats with their age, empty when fresh
     * @since 0.1
     */
    public record StatusAnswer(State state, List<LateHeartbeat> lateHeartbeats) {

        /**
         * Validates and copies the list.
         *
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the state and the late heartbeats contradict each other
         */
        public StatusAnswer {
            Objects.requireNonNull(state, "state");
            lateHeartbeats = List.copyOf(lateHeartbeats);
            if (state == State.NOT_RESPONDING && lateHeartbeats.isEmpty()) {
                throw new IllegalArgumentException("not responding needs a late heartbeat");
            }
            if (state == State.RUNNING && !lateHeartbeats.isEmpty()) {
                throw new IllegalArgumentException("running carries no late heartbeat");
            }
        }
    }

    /**
     * The outcome of the caller's status call.
     *
     * @since 0.1
     */
    public sealed interface StatusCall permits Answered, NoAnswer {
    }

    /**
     * The caller's status call was answered with the runtime's own status.
     *
     * @param answer the runtime's status answer
     * @since 0.1
     */
    public record Answered(StatusAnswer answer) implements StatusCall {

        /**
         * @throws NullPointerException if the answer is {@code null}
         */
        public Answered {
            Objects.requireNonNull(answer, "answer");
        }
    }

    /** The caller's status call got no answer within the runtime start timeout. */
    public record NoAnswer() implements StatusCall {
    }

    /**
     * The classified answer of the runtime.
     *
     * @param state         the report state
     * @param pid           the recorded pid for a live process that did not answer, {@code null} otherwise
     * @param lateHeartbeat the late heartbeat with its age when an answer carried one, {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Answer(State state, @Nullable Long pid, @Nullable LateHeartbeat lateHeartbeat) {

        /**
         * Validates the answer.
         *
         * @throws NullPointerException     if the state is {@code null}
         * @throws IllegalArgumentException if the state and the details contradict each other
         */
        public Answer {
            Objects.requireNonNull(state, "state");
            if (state == State.NOT_RESPONDING && pid == null && lateHeartbeat == null) {
                throw new IllegalArgumentException("not responding names the pid or the late heartbeat");
            }
            if (state != State.NOT_RESPONDING && (pid != null || lateHeartbeat != null)) {
                throw new IllegalArgumentException("only not responding carries a pid or a late heartbeat");
            }
        }
    }

    /**
     * Builds the runtime's own status answer from the self-watch: {@code not responding} with the late heartbeats and
     * their age when one is late, {@code running} with fresh heartbeats.
     *
     * @param selfWatch the self-watch whose late heartbeats the answer carries
     * @return the status answer
     * @throws NullPointerException if the self-watch is {@code null}
     */
    public static StatusAnswer statusOf(RuntimeSelfWatch selfWatch) {
        Objects.requireNonNull(selfWatch, "selfWatch");
        var late = selfWatch.late();
        return late.isEmpty() ? new StatusAnswer(State.RUNNING, List.of())
                : new StatusAnswer(State.NOT_RESPONDING, late);
    }

    /**
     * Classifies the runtime's responsiveness from the values the caller read.
     *
     * @param recorded    the record of {@code state/runtime.json}, empty when no readable record exists
     * @param processLive whether the process recorded by {@code runtime.json} is alive
     * @param call        the outcome of the caller's status call
     * @return the classified answer
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Answer classify(Optional<RuntimeRecord> recorded, boolean processLive, StatusCall call) {
        Objects.requireNonNull(recorded, "recorded");
        Objects.requireNonNull(call, "call");
        if (recorded.isEmpty() || !processLive) {
            return Answer.builder().state(State.NOT_RUNNING).build();
        }
        var record = recorded.get();
        if (call instanceof NoAnswer) {
            return Answer.builder().state(State.NOT_RESPONDING).pid(record.pid()).build();
        }
        var answer = ((Answered) call).answer();
        if (!answer.lateHeartbeats().isEmpty()) {
            return Answer.builder().state(State.NOT_RESPONDING).lateHeartbeat(answer.lateHeartbeats().getFirst())
                    .build();
        }
        return Answer.builder().state(State.RUNNING).build();
    }
}
