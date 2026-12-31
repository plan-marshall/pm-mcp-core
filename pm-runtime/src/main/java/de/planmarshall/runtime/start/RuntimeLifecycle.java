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

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.api.runtime.RuntimeRecord;
import de.planmarshall.api.system.PostStopAction;

/**
 * The lifecycle state of the runtime and the installed version, as the runtime status reads them
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Drain, Stop &amp; Upgrade, Lifecycle state).
 * <p>
 * A runtime is {@code running}, {@code draining} or {@code stopping}. While draining the record names who asked the
 * drain ({@code operator}, {@code signal} or {@code service_manager}), whether it can still be withdrawn, what follows
 * the drain ({@code exit} or {@code restart}), when the drain started and when the drain timeout ends. The state
 * {@code upgrading} and the members of the version state stay absent until the runtime update exists.
 * <p>
 * The record is a pure value with accessors. {@link #installedVersion(Path)} reads the version of
 * {@code state/runtime.json} through {@link RuntimeRecord}, and {@link RuntimeDrain#lifecycle(String)} builds the
 * record from the drain's own state.
 *
 * @param version  the installed version, that of {@code state/runtime.json}
 * @param state    the lifecycle state
 * @param draining the drain details while {@link State#DRAINING}, {@code null} otherwise
 * @since 0.1
 */
public record RuntimeLifecycle(String version, State state, @Nullable Draining draining) {

    /**
     * Validates the record: a draining state carries its drain details, a non-draining state carries none.
     *
     * @throws NullPointerException     if the version or the state is {@code null}
     * @throws IllegalArgumentException if the drain details contradict the state
     */
    public RuntimeLifecycle {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(state, "state");
        if (state == State.DRAINING && draining == null) {
            throw new IllegalArgumentException("a draining lifecycle carries its drain details");
        }
        if (state != State.DRAINING && draining != null) {
            throw new IllegalArgumentException("a " + state.wireName() + " lifecycle carries no drain details");
        }
    }

    /** The three lifecycle states the runtime has until the runtime update exists. */
    public enum State {

        /** The runtime runs and admits work. */
        RUNNING("running"),
        /** The runtime drains, bounded by its drain timeout. */
        DRAINING("draining"),
        /** The drain wait has ended; the runtime terminates what still runs and exits. */
        STOPPING("stopping");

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

    /** Who asked the drain. */
    public enum AskedBy {

        /** The operator asked through the local API. */
        OPERATOR("operator"),
        /** A signal asked ({@code SIGTERM}, {@code SIGINT}, {@code pm-operator drain}). */
        SIGNAL("signal"),
        /** The service manager asked. */
        SERVICE_MANAGER("service_manager");

        private final String wireName;

        AskedBy(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the wire name of who asked
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The details of a running drain.
     *
     * @param askedBy           who asked the drain
     * @param withdrawable      whether the drain can still be withdrawn
     * @param then              what follows the drain: exit or restart
     * @param startedAt         the instant the drain started
     * @param deadline          the instant the drain timeout ends
     * @param running           what still runs, sorted by kind, scope and id, and cut at {@link #MAX_RUNNING} entries
     * @param runningTotal      the full count of what still runs, before the cut
     * @param runningIncomplete whether a participant could not be read, so the list is incomplete
     * @since 0.1
     */
    @Builder
    public record Draining(AskedBy askedBy, boolean withdrawable, PostStopAction then, Instant startedAt,
    Instant deadline, List<DrainParticipant.Running> running, int runningTotal, boolean runningIncomplete) {

        /** The largest number of running items the status carries; the full count rides beside the list. */
        public static final int MAX_RUNNING = 50;

        private static final Comparator<DrainParticipant.Running> ORDER =
                Comparator.comparingInt((DrainParticipant.Running item) -> item.kind().ordinal())
                        .thenComparing(DrainParticipant.Running::scope, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(DrainParticipant.Running::id);

        /**
         * Sorts the running list by its kind, scope and id, cuts it at {@link #MAX_RUNNING} entries and validates the
         * drain details.
         *
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the deadline lies before the start instant, a running item is null, or
         *                                  the full count is below the number of items given
         */
        public Draining {
            Objects.requireNonNull(askedBy, "askedBy");
            Objects.requireNonNull(then, "then");
            Objects.requireNonNull(startedAt, "startedAt");
            Objects.requireNonNull(deadline, "deadline");
            Objects.requireNonNull(running, "running");
            if (deadline.isBefore(startedAt)) {
                throw new IllegalArgumentException("the drain deadline lies before its start: " + deadline);
            }
            if (running.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("A running item is not null");
            }
            var items = List.copyOf(running);
            if (runningTotal < items.size()) {
                throw new IllegalArgumentException(
                        "The running total %d is below the %d items".formatted(runningTotal, items.size()));
            }
            running = items.stream().sorted(ORDER).limit(MAX_RUNNING).toList();
        }
    }

    /**
     * @param version the installed version
     * @return the running lifecycle record
     * @throws NullPointerException if the version is {@code null}
     */
    public static RuntimeLifecycle running(String version) {
        return new RuntimeLifecycle(version, State.RUNNING, null);
    }

    /**
     * Builds the draining record of a drain that just started: the deadline is the start instant plus the drain
     * timeout.
     *
     * @param version      the installed version
     * @param askedBy      who asked the drain
     * @param withdrawable whether the drain can still be withdrawn
     * @param then         what follows the drain: exit or restart
     * @param startedAt    the instant the drain started
     * @param timeout      the drain timeout
     * @return the draining lifecycle record
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the timeout is negative
     */
    public static RuntimeLifecycle draining(String version, AskedBy askedBy, boolean withdrawable,
            PostStopAction then, Instant startedAt, Duration timeout) {
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("negative drain timeout " + timeout);
        }
        Objects.requireNonNull(startedAt, "startedAt");
        var deadline = timeout.compareTo(Duration.between(startedAt, Instant.MAX)) > 0 ? Instant.MAX
                : startedAt.plus(timeout);
        return new RuntimeLifecycle(version, State.DRAINING,
                Draining.builder().askedBy(askedBy).withdrawable(withdrawable).then(then).startedAt(startedAt)
                        .deadline(deadline).running(List.of()).runningTotal(0).runningIncomplete(false).build());
    }

    /**
     * @param version the installed version
     * @return the stopping lifecycle record
     * @throws NullPointerException if the version is {@code null}
     */
    public static RuntimeLifecycle stopping(String version) {
        return new RuntimeLifecycle(version, State.STOPPING, null);
    }

    /**
     * Reads the installed version from {@code state/runtime.json} through {@link RuntimeRecord}.
     *
     * @param runtimeRecord the path of {@code state/runtime.json}
     * @return the recorded version, or empty when no readable runtime record records one
     * @throws NullPointerException if the path is {@code null}
     * @throws IOException          if the record cannot be read
     */
    public static Optional<String> installedVersion(Path runtimeRecord) throws IOException {
        Objects.requireNonNull(runtimeRecord, "runtimeRecord");
        return RuntimeRecord.read(runtimeRecord).map(RuntimeRecord::version);
    }
}
