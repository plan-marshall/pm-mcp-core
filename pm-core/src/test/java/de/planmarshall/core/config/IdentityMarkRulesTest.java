/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.IdentityMarkRefusal;

/**
 * The refusal of an identity pair in use (Provenance item 5): letters are unique among the active projects or the
 * active epics of the project, and the refusal names the holder and the free alternatives.
 */
@DisplayName("Identity mark rules")
class IdentityMarkRulesTest {

    @Test
    @DisplayName("a pair in use is refused with the holder and the free alternatives")
    void pairInUseCarriesFreeAlternatives() {
        var refusal = IdentityMarkRules.pairInUse("pm-mcp-clients", "CR",
                List.of(new ActiveIdentity("pm-mcp-core", "CR"))).orElseThrow();

        assertAll("the refusal of a pair in use",
                () -> assertEquals("identity_mark_in_use", IdentityMarkRefusal.REASON,
                        "The refusal reason is the contract code"),
                () -> assertEquals("pm-mcp-core", refusal.owner(), "The holder should be named"),
                () -> assertEquals("CR", refusal.letters(), "The used pair should be named"),
                () -> assertEquals(List.of("CL", "CN", "CT"), refusal.freePairs(),
                        "The free alternatives should follow the collision order"),
                () -> assertEquals("pm-mcp-core uses CR. Free pairs: CL, CN, CT.", refusal.message(),
                        "The refusal should read as the clients' example"));
    }

    @Test
    @DisplayName("a pair no active identity holds is accepted beside pairs that share a letter and unmarked identities")
    void freePairAccepted() {
        var active = List.of(new ActiveIdentity("pm-mcp-core", "CR"), new ActiveIdentity("pm-mcp-lib", "LC"),
                new ActiveIdentity("pm-mcp-docs", null));

        assertAll("a free pair is accepted",
                () -> assertEquals(Optional.empty(), IdentityMarkRules.pairInUse("pm-mcp-clients", "CL", active),
                        "A free pair has no refusal"),
                () -> assertEquals("pm-mcp-lib", IdentityMarkRules.pairInUse("pm-mcp-clients", "LC", active)
                        .orElseThrow().owner(), "The same identities refuse a pair they hold"),
                () -> assertEquals("identity_mark_in_use", IdentityMarkRefusal.REASON,
                        "The refusal reason should be the contract code"));
    }

    @Test
    @DisplayName("the free alternatives skip every pair already in use")
    void freeAlternativesSkipTaken() {
        var refusal = IdentityMarkRules.pairInUse("core", "CR",
                List.of(new ActiveIdentity("other-one", "CR"), new ActiveIdentity("other-two", "CO"))).orElseThrow();

        assertFalse(refusal.freePairs().contains("CO"), "A taken alternative should not be offered");
        assertEquals("CE", refusal.freePairs().getFirst(), "The first free alternative should be offered");
    }
}
