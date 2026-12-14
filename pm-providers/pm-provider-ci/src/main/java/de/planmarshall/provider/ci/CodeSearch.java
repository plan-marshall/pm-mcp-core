/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.List;
import java.util.Objects;

/**
 * The answer of {@code ci.code-search}: the matches of a code search restricted to an organisation or group, with the
 * completeness of the read.
 * <p>
 * The provider's incomplete-results flag and its cap on search results are
 * {@link CheckRuns.Completeness#PROVIDER_RESULT_CAP}; a read the server's page bound cut is
 * {@link CheckRuns.Completeness#PAGE_CAP}. A consumer that needs every match treats both as unknown, never as
 * "nothing else matches".
 *
 * @param matches      the matches the read saw, in the provider's order; never {@code null}
 * @param completeness whether the read is complete, or the bound that cut it
 * @since 0.1
 */
public record CodeSearch(List<CodeSearchMatch> matches, CheckRuns.Completeness completeness) {

    /**
     * @param matches      the matches
     * @param completeness the completeness of the read
     * @throws NullPointerException if a component is {@code null}
     */
    public CodeSearch {
        matches = List.copyOf(Objects.requireNonNull(matches, "matches"));
        Objects.requireNonNull(completeness, "completeness");
    }
}
