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

/**
 * Axis D: the repository subtree path-prefix ownership claims one attributor declares (Domain Extensions § Sealed Java
 * Interfaces for Axes A–D).
 * <p>
 * The interface is sealed with one implementation, {@link DeclarativeDomainAxisD}, which reads the claims of a validated
 * {@link DomainDescriptor}: a claim is constant metadata of a domain, and a domain attributor is its descriptor.
 * {@link #attributorId()} is the descriptor's {@code domain_id}, stamped onto every claim's producers and onto the
 * attributor's report; {@link #claimPaths()} answers the attributor's {@link PathClaimSet}, and a failure throws
 * {@link AttributorException} so the path attribution merge can report it while its siblings still contribute.
 * <p>
 * A merge that must be able to fail a producer never implements this interface in a test: it calls the unsealed
 * {@code de.planmarshall.core.architecture.AttributorCall} instead.
 *
 * @since 0.1
 */
public sealed interface PathOwnershipAxis permits DeclarativeDomainAxisD {

    /**
     * @return the attributor id, the {@code domain_id} of the declaring domain
     */
    String attributorId();

    /**
     * Returns the constant {@code (pathPrefix, targetModuleId)} ownership claims plus the attributor's own notes on the
     * claims it suppressed. The implementation is stateless and reads no filesystem.
     *
     * @return the attributor's claim set
     * @throws AttributorException when the attributor cannot produce its claims; the merge reports it and continues with
     *                             the sibling attributors
     */
    PathClaimSet claimPaths() throws AttributorException;
}
