/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.guard.fixtures;

/**
 * Control of the provider-neutrality guard: an enumeration with a constant named after a provider, on which the rule
 * must fail, because no member of {@code pm-core} is exempt, a constant of a store vocabulary included.
 */
public enum ProviderNamedMemberFixture {
    /** A constant that names a provider, as the two review sources of the findings store once did. */
    GITHUB_PR
}
