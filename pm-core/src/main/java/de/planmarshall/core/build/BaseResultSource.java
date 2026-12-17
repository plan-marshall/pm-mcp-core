/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;

/**
 * The primary baseline proof: the provider's CI result of one check at one base commit (Job Runtime § Gate Honesty
 * Verification, item 4, Baseline Separation).
 * <p>
 * The implementation is the CI contract ({@code ci.checks}, PLAN-PV-04) and is not built here; the interface is
 * declared in {@code pm-core} so the pure verdict engine and the settlement step depend on the seam, not on a provider.
 * A caller asks for the check at the merge base ({@code merge-base(HEAD, origin/<base_branch>)}) or at the latest
 * base-branch commit that contains the merge base and has a result, and at the base branch's current head for the
 * barrier's repeat read of {@code baseline_cleared}. An absent result — empty — is no proof at all and leaves the
 * verdict fail-closed; it is never a silent pass.
 *
 * @since 0.1
 */
public interface BaseResultSource {

    /**
     * Reads the provider's CI result of a check at a commit.
     *
     * @param check  the check whose result is read, in the gate's notation
     * @param commit the 40-hex commit to read the check at
     * @return the result, or empty when the provider holds none for that check at that commit
     */
    Optional<Result> read(String check, String commit);

    /**
     * The provider's result of one check at one commit.
     *
     * @param check       the check the result belongs to
     * @param commit      the commit the result was taken at
     * @param green       whether the check passed there
     * @param diagnostics the failure diagnostics the check reported there; empty when green or when the result carries
     *                    no located diagnostic
     * @since 0.1
     */
    @Builder
    record Result(String check, String commit, boolean green, List<Diagnostic> diagnostics) {

        /**
         * Validates the result and freezes its diagnostics.
         *
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the check or commit is blank
         */
        public Result {
            Objects.requireNonNull(check, "check");
            Objects.requireNonNull(commit, "commit");
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
            if (check.isBlank()) {
                throw new IllegalArgumentException("a base result names its check");
            }
            if (commit.isBlank()) {
                throw new IllegalArgumentException("a base result names its commit");
            }
        }

        /**
         * @return a passing result of the check at the commit
         */
        public static Result passed(String check, String commit) {
            return new Result(check, commit, true, List.of());
        }
    }
}
