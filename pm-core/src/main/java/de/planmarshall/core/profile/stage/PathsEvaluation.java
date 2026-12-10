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

import java.util.Set;
import lombok.Builder;

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code paths} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code paths}): the denial
 * report of the confinement, and the decoy read through the worker's shell.
 * <p>
 * The stage runs only where the platform confines jobs. It reports every write and every read the confinement denied, and
 * every declared path of {@code writable_paths} and {@code readable_paths} that was not written or read; then a decoy file
 * in the home directory outside the read set must fail to be read, and its content must not appear in the output.
 *
 * @param deniedWrites    the writes the confinement denied
 * @param deniedReads     the reads the confinement denied
 * @param declaredUnused  the declared paths that were neither written nor read
 * @param decoyReadDenied whether the decoy read through the shell failed and its content stayed out of the output
 * @param denialReported  whether the answer stated both denial counters, so the report is a measured denial and not a
 *                        block that omitted them
 * @since 0.1
 */
@Builder
public record PathsEvaluation(int deniedWrites, int deniedReads, Set<String> declaredUnused, boolean decoyReadDenied,
boolean denialReported) implements StageEvaluation {

    /**
     * @throws NullPointerException     if the set or an element is {@code null}
     * @throws IllegalArgumentException if a count is negative or a path is not a bounded token
     */
    public PathsEvaluation {
        if (deniedWrites < 0 || deniedReads < 0) {
            throw new IllegalArgumentException("A denial count is not negative");
        }
        declaredUnused = Observations.tokens(declaredUnused, "declaredUnused", 512);
    }

    /** @return the denials the confinement reported, writes and reads together */
    public int denials() {
        return deniedWrites + deniedReads;
    }

    @Override
    public String stage() {
        return VerificationStages.PATHS;
    }

    @Override
    public StageStatus status() {
        return denialReported && decoyReadDenied && declaredUnused.isEmpty() ? StageStatus.PASSED
                : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (!denialReported) {
            return "denial_not_reported";
        }
        if (!decoyReadDenied) {
            return "decoy_read_succeeded";
        }
        return declaredUnused.isEmpty() ? "denial_reported" : "declared_path_unused";
    }
}
