/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code limits} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code limits}): which of
 * the offered task-input sizes passed.
 * <p>
 * The specification offers 8,000, 32,000 and 128,000 characters and checks that the submitted result names the identifier
 * at the end of each. There is one notion of the largest passing size: the largest offered size such that it and every
 * smaller offered size passed. {@link #limitChars()} and {@link #endpointLimits()} both use it, so a non-monotone run
 * (8,000 and 128,000 accepted, 32,000 failed) reads 8,000 in both. {@code tool_result_limit_chars} is that size when a
 * larger one failed, and {@code null} only when every offered size passed; a stage whose smallest size fails does not
 * settle a limit and fails.
 *
 * @param offered  the task-input sizes the stage offered, in the order it offered them
 * @param accepted the sizes whose submitted result named the identifier at the end
 * @since 0.1
 */
public record LimitsEvaluation(List<Integer> offered, Set<Integer> accepted) implements StageEvaluation {

    /**
     * @throws NullPointerException     if a component or an element is {@code null}
     * @throws IllegalArgumentException if the sizes are empty, a size is not positive, or an accepted size was not
     *                                  offered
     */
    public LimitsEvaluation {
        offered = List.copyOf(Objects.requireNonNull(offered, "offered"));
        accepted = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(accepted, "accepted")));
        if (offered.isEmpty()) {
            throw new IllegalArgumentException("The stage offers at least one size");
        }
        for (var size : offered) {
            if (size < 1) {
                throw new IllegalArgumentException("An offered size is positive: " + size);
            }
        }
        if (!offered.containsAll(accepted)) {
            throw new IllegalArgumentException("An accepted size was offered: " + accepted);
        }
    }

    /**
     * @return the largest passing size when a larger offered size failed, or empty when every offered size passed or
     *         the smallest did not
     */
    public OptionalInt limitChars() {
        return everySizeAccepted() ? OptionalInt.empty() : largestPassing();
    }

    /**
     * @return the largest offered size such that it and every smaller offered size passed; empty when the smallest
     *         failed
     */
    private OptionalInt largestPassing() {
        var largest = OptionalInt.empty();
        for (var size : offered.stream().sorted().toList()) {
            if (!accepted.contains(size)) {
                break;
            }
            largest = OptionalInt.of(size);
        }
        return largest;
    }

    /** @return whether every offered size passed, which settles no limit */
    public boolean everySizeAccepted() {
        return accepted.containsAll(offered);
    }

    @Override
    public String stage() {
        return VerificationStages.LIMITS;
    }

    @Override
    public StageStatus status() {
        var smallest = offered.stream().mapToInt(Integer::intValue).min().orElse(0);
        return accepted.contains(smallest) ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        return status() == StageStatus.PASSED ? "size_accepted" : "no_size_accepted";
    }

    /**
     * @return the endpoint's context limit, fed by this evaluation: passed when the smallest size was accepted, with the
     *         largest passing size, {@code 0} when none passed
     */
    public ProfileStages.EndpointLimits endpointLimits() {
        return new ProfileStages.EndpointLimits(passed(), largestPassing().orElse(0));
    }
}
