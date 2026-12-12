/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;

/**
 * One constant subtree ownership claim of a domain descriptor (Domain Extensions § Declarative Domain Descriptor Schema,
 * {@code claim_paths}; Axis D).
 * <p>
 * The claim is declared by the descriptor, read by {@link DeclarativeDomainAxisD} and merged by the path attribution
 * merge of {@code core.architecture}; this package carries it so the closed schema is validated as a whole, and the
 * adapter turns it into an attributor's {@link PathOwnershipClaim}.
 *
 * @param pathPrefix   the repository-relative subtree the domain claims
 * @param targetModule the module id the subtree is attributed to
 * @since 0.1
 */
public record PathClaim(String pathPrefix, String targetModule) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a component is blank
     */
    public PathClaim {
        if (Objects.requireNonNull(pathPrefix, "pathPrefix").isBlank()) {
            throw new IllegalArgumentException("A path claim names its prefix");
        }
        if (Objects.requireNonNull(targetModule, "targetModule").isBlank()) {
            throw new IllegalArgumentException("A path claim names its target module");
        }
    }
}
