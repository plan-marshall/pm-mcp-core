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

/**
 * The tracked-path port of the documents intake (State Catalogue § Documents as a Source): answers whether git tracks
 * a file of the primary checkout. A moved document that git does not track is deleted where it was; one that git
 * tracks is never deleted by the intake and is named in the {@link RemovalRequest} of the short landing
 * {@code git.land-removal} instead. The assembly wires the adapter over the git provider; the engine and the runtime
 * logic never run git themselves.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface TrackedPathPort {

    /**
     * @param repositoryRelativePath the path of a file relative to the root of the primary checkout, its names joined
     *                               with {@code /}, as the filesystem spells it
     * @return whether git tracks the file at that path; an adapter compares names as git does in that checkout, where a
     *         decomposed name of the filesystem can be a composed one of the index
     */
    boolean isTracked(String repositoryRelativePath);
}
