/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What the token and tool-use figures of a turn line are (PM-CLIENT-5, Harness Profiles § One Turn Counted Once;
 * PM-WATCH-CLIENT-21): the closed {@code headless.usage.accumulation} of a harness profile.
 * <p>
 * {@code per_turn} means the figures of a line are that turn's alone. {@code running_total} means they are the totals of
 * the worker's run so far, and the runtime turns each line into the turn's own figures: the increase over the highest
 * value seen before it in the same worker. A total that restarts (a new thread inside the same worker) or dips below that
 * highest value counts {@code 0}, never a negative amount (see {@link UsageTurns}).
 *
 * @since 0.1
 */
public enum Accumulation {

    /** The figures of a line are that turn's own. */
    PER_TURN("per_turn"),
    /** The figures of a line are the totals of the worker's run so far. */
    RUNNING_TOTAL("running_total");

    private final String wireName;

    Accumulation(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the accumulation in a profile */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of an accumulation in a profile
     * @return the accumulation of that name; empty for a name the schema does not declare
     */
    public static Optional<Accumulation> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }

    /** @return the closed names of the accumulation, as the schema declares them */
    public static Set<String> wireNames() {
        return Arrays.stream(values()).map(Accumulation::wireName).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Reads the {@code headless.usage.accumulation} of a profile.
     *
     * @param usage the {@code headless.usage} object of a harness profile
     * @return the declared accumulation; {@code per_turn} when the member is absent (the member is optional, ADR
     *         core-profile/020)
     * @throws IllegalArgumentException if the member is not a closed name; an explicit JSON {@code null} is no closed
     *                                  name and is refused like any other
     */
    public static Accumulation of(JsonNode usage) {
        var member = usage.member(ProfileStages.ACCUMULATION);
        if (member.isEmpty()) {
            return PER_TURN;
        }
        var declared = member.get();
        if (!declared.isString()) {
            throw new IllegalArgumentException("'headless.usage.accumulation' must be a closed name");
        }
        var name = declared.text().orElseThrow();
        return fromWireName(name).orElseThrow(
                () -> new IllegalArgumentException("Not an accumulation: " + name));
    }
}
