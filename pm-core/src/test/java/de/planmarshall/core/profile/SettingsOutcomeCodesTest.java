/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The closed outcome codes of the {@code settings} stage (PM-CLIENT-5, Harness Profiles § Profile Verification; §
 * Inline Settings). The stage model carries the vocabulary the record refuses to go outside; this test pins it to the
 * four codes of the specification, so a code added to or taken from the stage model fails here.
 */
@DisplayName("The settings outcome codes")
class SettingsOutcomeCodesTest {

    /**
     * The codes, the contract: the bullet <em>The settings stage's outcome codes</em> of Harness Profiles, Harness
     * Profile Schema ({@code doc/specification/harness-profiles/01-profile-schema.adoc}).
     */
    private static final Set<String> SPECIFIED_CODES = Set.of("key_effect_observed", "key_accepted_without_effect",
            "control_without_default", "timeout_not_measured");

    @Test
    @DisplayName("the stage model's settings codes are the four codes of the specification")
    void shouldMatchTheSpecification() {
        assertEquals(new TreeSet<>(SPECIFIED_CODES),
                new TreeSet<>(VerificationStages.codesOf(VerificationStages.SETTINGS)),
                "The stage model names the specified code set");
    }
}
