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

import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The acts of the hold {@code overdue} (State Catalogue § Holds and Their Acts; PLAN-CL-19 D4): {@code observe_now}
 * makes the wait observe what it awaits at once through {@link WaitObservation}; {@code cancel_run} is confirmed
 * first and cancels the runs of the head through {@link RunCancelPort}. Both are offered beside the scope's cancel
 * and are audited with their channel and device by the shared act surface ({@link HoldActs}), which also answers with
 * the hold as it stands then. The route of the wait is unchanged until an act is taken.
 *
 * @since 0.1
 */
public final class OverdueActs {

    private enum Act {
        OBSERVE_NOW("observe_now"),
        CANCEL_RUN("cancel_run");

        private final String wireName;

        Act(String wireName) {
            this.wireName = wireName;
        }

        static Optional<Act> of(String name) {
            return Arrays.stream(values()).filter(act -> act.wireName.equals(name)).findFirst();
        }
    }

    /** The act name that makes the wait observe what it awaits at once. */
    public static final String OBSERVE_NOW = Act.OBSERVE_NOW.wireName;

    /** The act name that cancels the runs of the head. */
    public static final String CANCEL_RUN = Act.CANCEL_RUN.wireName;

    /** @return the acts of the hold {@code overdue}, in the order the catalogue lists them */
    static List<String> offeredActions() {
        return Arrays.stream(Act.values()).map(act -> act.wireName).toList();
    }

    private final WaitObservation observation;
    private final RunCancelPort cancel;

    /**
     * @param observation the port that observes what the wait awaits
     * @param cancel      the port that cancels the runs of the head
     * @throws NullPointerException if an argument is {@code null}
     */
    public OverdueActs(WaitObservation observation, RunCancelPort cancel) {
        this.observation = Objects.requireNonNull(observation, "observation");
        this.cancel = Objects.requireNonNull(cancel, "cancel");
    }

    /**
     * Runs one act of an overdue hold. A performed act answers {@link HoldActs.Outcome.Released}, the shared act
     * surface's marker to re-read the hold as it then stands; a refusal names its reason. A port failure is caught
     * here and answered with its own reason, {@code observation_failed} or {@code cancel_failed}, carrying the detail;
     * the route of the wait is unchanged.
     *
     * @param request   the act
     * @param presented the hold the operator acts on
     * @return the marker of a performed act or the refusal
     */
    public HoldActs.Outcome act(HoldActs.ActRequest request, Hold presented) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(presented, "presented");
        var act = Act.of(request.act());
        if (act.isEmpty()) {
            return new HoldActs.Outcome.Refused("act_not_offered",
                    "a hold of kind overdue offers " + String.join(" and ", offeredActions()) + ", not "
                            + request.act());
        }
        return switch (act.get()) {
            case OBSERVE_NOW -> observeNow(request, presented);
            case CANCEL_RUN -> cancelRun(request, presented);
        };
    }

    private HoldActs.Outcome observeNow(HoldActs.ActRequest request, Hold presented) {
        WaitObservation.Result result;
        try {
            result = observation.observeNow(WaitObservation.Request.builder()
                    .scopeType(presented.scopeType().wireName())
                    .scopeId(presented.scopeId())
                    .holdId(presented.holdId())
                    .waitId(waitId(presented))
                    .reason(request.reason())
                    .channel(request.channel())
                    .deviceId(request.deviceId())
                    .build());
        } catch (UncheckedIOException failure) {
            return new HoldActs.Outcome.Refused("observation_failed", detailOf(failure));
        }
        return switch (result) {
            case WaitObservation.Observed _ -> new HoldActs.Outcome.Released();
            case WaitObservation.Refused(var cause) -> new HoldActs.Outcome.Refused("observation_refused",
                    cause.wireName());
        };
    }

    private HoldActs.Outcome cancelRun(HoldActs.ActRequest request, Hold presented) {
        if (!request.confirmed()) {
            return new HoldActs.Outcome.Refused("unconfirmed", "cancel_run is confirmed first");
        }
        RunCancelPort.Result result;
        try {
            result = cancel.cancelRuns(RunCancelPort.Request.builder()
                    .scopeType(presented.scopeType().wireName())
                    .scopeId(presented.scopeId())
                    .holdId(presented.holdId())
                    .waitId(waitId(presented))
                    .reason(request.reason())
                    .channel(request.channel())
                    .deviceId(request.deviceId())
                    .build());
        } catch (UncheckedIOException failure) {
            return new HoldActs.Outcome.Refused("cancel_failed", detailOf(failure));
        }
        return switch (result) {
            case RunCancelPort.Cancelled _ -> new HoldActs.Outcome.Released();
            case RunCancelPort.Refused(var cause) -> new HoldActs.Outcome.Refused("cancel_refused",
                    cause.wireName());
        };
    }

    private static String waitId(Hold presented) {
        return presented.awaited() == null ? presented.state() : presented.awaited().id();
    }

    private static String detailOf(RuntimeException failure) {
        var message = failure.getMessage();
        return message == null ? failure.getClass().getSimpleName() : message;
    }
}
