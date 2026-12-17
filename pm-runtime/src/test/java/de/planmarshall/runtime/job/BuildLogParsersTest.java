/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The build-log parser registry holds the four compiled parsers by id and refuses an unknown id without a default.
 */
@DisplayName("Build-log parser registry")
class BuildLogParsersTest {

    private static final BuildLogParsers PARSERS = BuildLogParsers.compiled();

    @Test
    @DisplayName("the registry holds the four compiled build-log parsers by id")
    void holdsTheFourCompiledParsersById() {
        assertAll(
                () -> assertEquals(Set.of("maven", "gradle", "npm", "pyproject"), PARSERS.ids(),
                        "The registry ids are the four build systems"),
                () -> assertTrue(PARSERS.find("maven").isPresent(), "The Maven parser is registered"),
                () -> assertTrue(PARSERS.find("npm").isPresent(), "The npm parser family is registered"),
                () -> assertTrue(PARSERS.find("pyproject").isPresent(), "The pyproject parser is registered"));
    }

    @Test
    @DisplayName("an unknown id is absent and never a default parser")
    void unknownIdIsAbsent() {
        assertFalse(PARSERS.find("ant").isPresent(), "An unknown parser id has no default parser");
    }

    @Test
    @DisplayName("an unknown id is refused by its name")
    void unknownIdIsRefusedByName() {
        var refusal = assertThrows(IllegalArgumentException.class, () -> PARSERS.require("ant"),
                "The unknown parser id is refused");

        assertTrue(refusal.getMessage().contains("ant"), "The refusal names the unknown parser id");
    }
}
