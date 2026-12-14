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
 * The answer of {@code ci.org-repos}: the repositories of an organisation (GitHub) or group (GitLab), with the
 * completeness of the read.
 * <p>
 * A cut list is a value, never a whole one: the read is {@link CheckRuns.Completeness#PAGE_CAP} when the server's page
 * bound stopped it, {@link CheckRuns.Completeness#NOT_VISIBLE} when the credential cannot see the organisation at all
 * (an organisation whose installation is missing), and {@link CheckRuns.Completeness#COMPLETE} only when every page of
 * a visible organisation was read. A consumer that needs the whole population treats every other value as unknown,
 * never as "the organisation has no other repository".
 *
 * @param repositories the repositories the read saw, in the provider's order; never {@code null}, empty for a visible
 *                     organisation without a repository and for one the credential cannot see
 * @param completeness whether the read is complete, or the bound that cut it
 * @since 0.1
 */
public record OrganisationRepositories(List<RepositoryRef> repositories, CheckRuns.Completeness completeness) {

    /**
     * @param repositories the repositories
     * @param completeness the completeness of the read
     * @throws NullPointerException if a component is {@code null}
     */
    public OrganisationRepositories {
        repositories = List.copyOf(Objects.requireNonNull(repositories, "repositories"));
        Objects.requireNonNull(completeness, "completeness");
    }
}
