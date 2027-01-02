/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What a licence was read from (Kits § The Licence Is the Pinned Artefact's): the closed values {@code artefact} and
 * {@code source_repository}. The wire names are the contract of the registry schema, so they stay as literals.
 */
@DisplayName("Licence read from")
class LicenceReadFromTest {

    @Test
    @DisplayName("the closed values carry their wire names and resolve back")
    void closedValues() {
        assertAll(
                () -> assertEquals(Set.of("artefact", "source_repository"),
                        Arrays.stream(LicenceReadFrom.values()).map(LicenceReadFrom::wireName)
                                .collect(Collectors.toSet()),
                        "the wire names are the closed list of the schema"),
                () -> assertEquals(LicenceReadFrom.ARTEFACT, LicenceReadFrom.of("artefact").orElseThrow(),
                        "artefact resolves to its value"),
                () -> assertEquals(LicenceReadFrom.SOURCE_REPOSITORY,
                        LicenceReadFrom.of("source_repository").orElseThrow(),
                        "source_repository resolves to its value"),
                () -> assertTrue(LicenceReadFrom.of("other").isEmpty(), "another value names no enum"));
    }
}
