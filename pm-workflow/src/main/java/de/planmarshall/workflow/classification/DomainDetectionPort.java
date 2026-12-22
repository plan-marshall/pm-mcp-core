/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import java.util.List;
import java.util.Objects;

/**
 * The port {@code init.classify} and the narrowing pass of Phase 3 reach {@code domain-detect} through (Phase
 * Workflows § Widen-Only Domain Re-Merge, Tie Rule; § Single Domain Narrowing Pass). The tie rule and the narrowing
 * themselves are the detector's; the port names domain ids and paths only, so its callers compile against no type of
 * the detector, which the caller wires.
 *
 * @since 0.1
 */
public interface DomainDetectionPort {

    /**
     * Detects the domains of a plan from its file paths.
     *
     * @param filePaths the file paths the classification reads
     * @return the detected domain set; on a tie the union of the tied top candidates
     */
    Detection detect(List<String> filePaths);

    /**
     * Narrows a domain set to the domains the declared footprints of the deliverables bear out.
     *
     * @param domains       the plan's current {@code metadata.domains}
     * @param declaredFiles the union of the deliverables' declared {@code Affected files}
     * @return the narrowed domain set, a subset of {@code domains}
     */
    List<String> narrow(List<String> domains, List<String> declaredFiles);

    /**
     * The answer of one detection.
     *
     * @param domains the offered domain set, in domain-id order
     * @param tied    whether several candidates shared the top score, so the set is their union
     * @since 0.1
     */
    record Detection(List<String> domains, boolean tied) {

        /**
         * @throws NullPointerException if the list or a domain is {@code null}
         */
        public Detection {
            domains = List.copyOf(Objects.requireNonNull(domains, "domains"));
        }
    }
}
