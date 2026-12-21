/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The port onto {@code PLAN-CL-32}'s decision-log writer for the base-retarget record of the merge path: when
 * {@code finalize.adopt-pr} or {@code merge.gate-entry} follows a pull request retargeted to another base, the record
 * names both bases (Phase Workflows § Merge Path item 1; State Catalogue § {@code finalize.adopt-pr}). The caller
 * wires the writer; this plan declares only the append.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface DecisionLogPort {

    /**
     * One base-retarget record: the plan, the base it carried and the observed base.
     *
     * @param planId        the plan
     * @param oldBaseBranch the plan's base branch before the adoption
     * @param newBaseBranch the observed base branch
     * @param mainSha       the base head stamped as {@code main_sha}; {@code null} when not read
     * @since 0.1
     */
    @Builder
    record BaseRetarget(String planId, String oldBaseBranch, String newBaseBranch, @Nullable String mainSha) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public BaseRetarget {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(oldBaseBranch, "oldBaseBranch");
            Objects.requireNonNull(newBaseBranch, "newBaseBranch");
        }
    }

    /**
     * Appends one base-retarget record to the decision log.
     *
     * @param record the record naming both bases
     */
    void appendBaseRetarget(BaseRetarget record);
}
