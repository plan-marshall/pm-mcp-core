/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;

/**
 * The operator's acceptance of a protected path's diff, as the footprint check compares it: the repository-relative
 * path and the digest of exactly the diff the operator accepted (PM-WF-11, PM-SEC-1).
 * <p>
 * An acceptance covers exactly that path and that diff digest: a later different change of the same path carries
 * another digest and asks again. The value is pure data; where acceptance is kept and how the operator's act creates it
 * belong to the assembly and the operator route of {@code plan-marshall-mcp}.
 *
 * @param path       the repository-relative path of the protected path
 * @param diffDigest the digest of the accepted diff
 * @since 0.1
 */
public record ProtectedDiffAcceptance(String path, String diffDigest) {

    /**
     * @param path       the repository-relative path
     * @param diffDigest the digest of the accepted diff
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a component is blank
     */
    public ProtectedDiffAcceptance {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(diffDigest, "diffDigest");
        if (path.isBlank() || diffDigest.isBlank()) {
            throw new IllegalArgumentException("path and diffDigest must not be blank");
        }
    }
}
