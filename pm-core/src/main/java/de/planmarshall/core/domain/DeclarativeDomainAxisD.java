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

import java.util.List;
import java.util.Objects;

/**
 * The declarative Axis D of one domain: the path claims of a validated {@link DomainDescriptor} read through the
 * {@link PathOwnershipAxis} contract (Domain Extensions § Sealed Java Interfaces for Axes A–D).
 * <p>
 * {@link #attributorId()} is the descriptor's {@code domain_id}, which is what the merge stamps onto a surviving claim
 * and onto the attributor's report. {@link #claimPaths()} turns each declared {@link PathClaim} into an attributor
 * submission and keeps the attributor's own notes empty: the descriptor's claims are validated with the closed schema,
 * so this implementation has nothing to suppress.
 *
 * @param descriptor the validated descriptor
 * @since 0.1
 */
public record DeclarativeDomainAxisD(DomainDescriptor descriptor) implements PathOwnershipAxis {

    /**
     * @throws NullPointerException if the descriptor is {@code null}
     */
    public DeclarativeDomainAxisD {
        Objects.requireNonNull(descriptor, "descriptor");
    }

    /** @return the attributor id of the descriptor */
    @Override
    public String attributorId() {
        return descriptor.domainId();
    }

    /** @return the descriptor's claims, in declaration order, with no note of its own */
    @Override
    public PathClaimSet claimPaths() {
        List<PathOwnershipClaim> claims = descriptor.claimPaths().stream()
                .map(claim -> new PathOwnershipClaim(claim.pathPrefix(), claim.targetModule()))
                .toList();
        return new PathClaimSet(claims, List.of());
    }
}
