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

import de.planmarshall.core.architecture.EnrichmentOffer;

/**
 * Control fixture of {@code DomainArchitectureDirectionArchTest}: a class of {@code core.domain} that makes the one
 * dependency the direction rule forbids, into {@code core.architecture}.
 * <p>
 * The rule is applied to this class directly, so the fixture is not part of the real tree the guard checks: the guard
 * imports the production classes with the test classes excluded.
 */
public final class DomainArchitectureImportFixture {

    private DomainArchitectureImportFixture() {
    }

    /**
     * @param module the module to offer
     * @return the cost line of its enrichment offer
     */
    public static String costLineOf(String module) {
        return EnrichmentOffer.of(List.of(module)).costLine();
    }
}
