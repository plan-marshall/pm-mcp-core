/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The operator's pause of a plan, the {@code pause} member of the workflow state store (PM-WF-23: the operator's acts
 * on plans; Runtime Lifecycle § Pausing and Starting a Plan).
 * <p>
 * The record says where the plan holds and whether it has reached that point: while {@code reached_at} is {@code null}
 * the plan is <em>pausing</em> (it runs until its point), and from the instant the transition at its point sets
 * {@code reached_at} it is <em>paused</em>. A plan without the record runs. The activity itself is derived on read and
 * never stored ({@link WorkflowStatus#activity()}).
 * <p>
 * The record is written by the operator's pause and cleared by the operator's start, and it survives a restart of the
 * runtime. Its schema is {@code de/planmarshall/core/store/status.schema.json}; the closed values and the device
 * grammar are checked when it is built, so a record outside the schema cannot be written.
 *
 * @param point       where the plan holds: {@code now}, {@code after_task} or {@code after_phase}
 * @param requestedAt the instant the operator asked for the pause
 * @param reachedAt   the instant the transition at the point was reached; {@code null} while the plan is pausing
 * @param channel     the channel of the act that requested the pause: {@code cli} or {@code web}
 * @param deviceId    the paired device of a {@code web} act, {@code ^dev-[0-9a-f]{12}$}; {@code null} on the
 *                    {@code cli} channel
 * @since 0.1
 */
@Builder
public record PlanPauseRecord(String point, Instant requestedAt, @Nullable Instant reachedAt, String channel,
        @Nullable String deviceId) {

    /** The point at which the plan holds at once. */
    public static final String NOW = "now";

    /** The point at which the plan holds after the current task (the default of the contract). */
    public static final String AFTER_TASK = "after_task";

    /** The point at which the plan holds after the current phase. */
    public static final String AFTER_PHASE = "after_phase";

    /** The points the schema admits, the default first. */
    public static final Set<String> POINTS = Set.of(NOW, AFTER_TASK, AFTER_PHASE);

    /** The channel of an act taken in a terminal or a local client. */
    public static final String CLI = "cli";

    /** The channel of an act taken in the web client. */
    public static final String WEB = "web";

    /** The channels the schema admits. */
    public static final Set<String> CHANNELS = Set.of(CLI, WEB);

    /** The grammar of a paired device, {@code ^dev-[0-9a-f]{12}$}. */
    static final Pattern DEVICE_ID = Pattern.compile("^dev-[0-9a-f]{12}$");

    /**
     * @throws NullPointerException     if the point, the request instant or the channel is {@code null}
     * @throws IllegalArgumentException if a value lies outside the schema: a point or a channel outside its closed
     *                                  values, a device id on the {@code cli} channel or outside its grammar, or a
     *                                  {@code reached_at} before the {@code requested_at}
     */
    public PlanPauseRecord {
        Objects.requireNonNull(point, "point");
        requireOneOf(POINTS, point, "pause.point");
        Objects.requireNonNull(requestedAt, "requestedAt");
        Objects.requireNonNull(channel, "channel");
        requireSource(channel, deviceId);
        if (reachedAt != null && reachedAt.isBefore(requestedAt)) {
            throw new IllegalArgumentException(
                    "'pause.reached_at' is before 'pause.requested_at': %s < %s".formatted(reachedAt, requestedAt));
        }
    }

    /**
     * The channel-and-device rule an operator act on a plan shares with its pause record: the channel is one of
     * {@link #CHANNELS}, and a device id is the {@code web} channel's alone and follows its grammar. Both acts apply
     * it, so a start that writes no record is checked by the same rule as the pause that writes one.
     *
     * @param channel  the channel of the act
     * @param deviceId the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @throws NullPointerException     if the channel is {@code null}
     * @throws IllegalArgumentException if the channel lies outside the schema, or the device is on another channel or
     *                                  outside its grammar
     */
    public static void requireSource(String channel, @Nullable String deviceId) {
        requireOneOf(CHANNELS, Objects.requireNonNull(channel, "channel"), "pause.channel");
        if (deviceId != null) {
            if (!WEB.equals(channel)) {
                throw new IllegalArgumentException("'pause.device_id' is the web channel's, not the %s channel's"
                        .formatted(channel));
            }
            if (!DEVICE_ID.matcher(deviceId).matches()) {
                throw new IllegalArgumentException("'pause.device_id' does not match %s: %s"
                        .formatted(DEVICE_ID, deviceId));
            }
        }
    }

    /** @return the instant the plan reached the point; empty while it is pausing */
    public Optional<Instant> reached() {
        return Optional.ofNullable(reachedAt);
    }

    private static void requireOneOf(Set<String> allowed, String value, String name) {
        if (!allowed.contains(value)) {
            throw new IllegalArgumentException("'%s' has the undeclared value '%s'".formatted(name, value));
        }
    }
}
