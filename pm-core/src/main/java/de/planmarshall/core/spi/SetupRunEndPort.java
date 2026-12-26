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

import java.util.Objects;

/**
 * The engine port through which the release of a project ends the project's running onboarding or setup run (PM-MIG-5;
 * State Catalogue § Project Onboarding). The runs belong to the engine ({@code pm-workflow}); the
 * runtime calls the port, and the assembly owes the adapter that ends the runs through it.
 * <p>
 * A run is ended where it stands: what it wrote stays, and nothing of the repository is touched. A project without a
 * running run is {@link EndResult.Ended} with none, so a repeated call changes nothing.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface SetupRunEndPort {

    /**
     * Ends the running onboarding and setup runs of the project.
     *
     * @param projectId the released project
     * @param reason    the operator's reason of the release
     * @return whether no run of the project goes on any more
     */
    EndResult end(String projectId, String reason);

    /**
     * Whether the project's runs are ended.
     *
     * @since 0.1
     */
    sealed interface EndResult permits EndResult.Ended, EndResult.Refused {

        /**
         * No onboarding and no setup run of the project goes on.
         *
         * @param runs the number of runs this call ended; 0 where none was running
         * @since 0.1
         */
        record Ended(int runs) implements EndResult {

            /** @throws IllegalArgumentException if the number is negative */
            public Ended {
                if (runs < 0) {
                    throw new IllegalArgumentException("The number of ended runs is not negative");
                }
            }
        }

        /**
         * A run goes on.
         *
         * @param reason why it could not be ended
         * @since 0.1
         */
        record Refused(String reason) implements EndResult {

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Refused {
                Objects.requireNonNull(reason, "reason");
                if (reason.isBlank()) {
                    throw new IllegalArgumentException("A run that goes on names its reason");
                }
            }
        }
    }
}
