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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.SanityTeamFiles;

/**
 * Population of the configuration file kinds against the consequence classes of their rows (PM-WATCH-EXT-43): the
 * configuration readers and the sanity-check team-file kinds of {@code .marshall/sanity/<check>.json}.
 */
@DisplayName("Configuration file kind consequence classes")
class ConfigConsequenceClassTest {

    @Test
    @DisplayName("Every configuration reader kind has the consequence class of its row")
    void everyReaderKindHasItsConsequenceClass() {
        var expected = Map.of(ConfigFileReader.Kind.PROJECT, ConfigConsequenceClass.REFUSE_LIFECYCLE,
                ConfigFileReader.Kind.WORKFLOW, ConfigConsequenceClass.REFUSE_LIFECYCLE,
                ConfigFileReader.Kind.LOCAL_CONFIG, ConfigConsequenceClass.DEGRADE);

        assertEquals(expected.size(), ConfigFileReader.Kind.values().length,
                "Every reader kind should have a row in the population");
        Arrays.stream(ConfigFileReader.Kind.values()).forEach(kind -> assertEquals(expected.get(kind),
                kind.consequenceClass(), "Every kind should carry its row's consequence class"));
    }

    @Test
    @DisplayName("Every sanity-check team file kind has the refuse_lifecycle consequence class")
    void everySanityTeamFileKindHasRefuseLifecycle() {
        var expected = Map.of(SanityTeamFiles.Kind.DEPENDENCIES, ConfigConsequenceClass.REFUSE_LIFECYCLE,
                SanityTeamFiles.Kind.MARKERS, ConfigConsequenceClass.REFUSE_LIFECYCLE);

        assertEquals(expected.size(), SanityTeamFiles.Kind.values().length,
                "every sanity file kind has a row in the population");
        Arrays.stream(SanityTeamFiles.Kind.values()).forEach(kind -> assertEquals(expected.get(kind),
                kind.consequenceClass(), "every sanity kind carries refuse_lifecycle"));
    }

    @Test
    @DisplayName("Every consequence class wire name resolves back to its constant")
    void everyConsequenceClassWireNameResolves() {
        Arrays.stream(ConfigConsequenceClass.values()).forEach(value ->
                assertTrue(ConfigConsequenceClass.fromWireName(value.wireName()).isPresent(),
                        "Every consequence class wire name should round-trip"));
    }
}
