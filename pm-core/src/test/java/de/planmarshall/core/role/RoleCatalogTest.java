/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The named roles of the catalog (Model Work § The Model Caller; § Labeller): the shipped names are the wire contract
 * of the workflow language and the specifications.
 */
@DisplayName("Role catalog")
class RoleCatalogTest {

    // The role names are the specification's own vocabulary, so they are literals.
    @Test
    @DisplayName("the named roles carry the specification's role names")
    void namedRoles() {
        assertEquals("steward", RoleCatalog.STEWARD, "the steward keeps its role name");
        assertEquals("judge", RoleCatalog.JUDGE, "the judge keeps its role name");
        assertEquals("kit-labeller", RoleCatalog.KIT_LABELLER, "the labeller keeps its role name");
        assertEquals("screener", RoleCatalog.SCREENER, "the screener keeps its role name");
    }

    @Test
    @DisplayName("the shipped zero_tool roles are those of the specification's default roles")
    void shippedZeroToolRoles() {
        var roles = RoleCatalog.SHIPPED_ZERO_TOOL_ROLES;

        assertEquals(Set.of("screener", "judge", "kit-labeller"), roles, "the set holds the zero_tool default roles");
    }
}
