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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.ConfigFinding.Code;

/**
 * The leftovers of {@code upstream_mcp} leave the project's operator file (Store Schemas § Local Configuration, PM-EXT-6;
 * R13): the schema member, the compiled keys and the two timeout defaults are gone, and a {@code local-config.json}
 * carrying the member is refused as an unknown key.
 */
@DisplayName("The upstream_mcp leftovers of local-config")
class UpstreamMcpRemovalTest {

    @Test
    @DisplayName("a local-config.json carrying upstream_mcp is refused as an unknown key")
    void upstreamMcpIsRefusedAsUnknownKey() {
        var content = "{\"format_version\":1,\"revision\":0,\"upstream_mcp\":{\"servers\":{}}}";

        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, content);

        assertAll("The upstream_mcp member is refused",
                () -> assertFalse(reading.usable(), "the file should not be usable"),
                () -> assertTrue(reading.findings().stream().anyMatch(finding ->
                                finding.code() == Code.UNKNOWN_CONFIG_KEY),
                        "the finding should be unknown_config_key"));
    }

    @Test
    @DisplayName("the key set and the compiled defaults hold no upstream_mcp row")
    void noKeyAndNoCompiledDefaultRemain() {
        var keys = EffectiveConfigKeys.all().stream().map(EffectiveConfigKey::key).toList();
        var defaults = CompiledDefaults.rows().stream().map(CompiledDefaults.Row::key)
                .map(EffectiveConfigKey::key).toList();

        assertAll("No upstream_mcp key or default remains",
                () -> assertTrue(keys.stream().noneMatch(key -> key.startsWith("local-config.upstream_mcp")),
                        "no upstream_mcp key should remain"),
                () -> assertTrue(defaults.stream().noneMatch(key -> key.startsWith("local-config.upstream_mcp")),
                        "no upstream_mcp default should remain"),
                () -> assertTrue(EffectiveConfigKeys.find("local-config.commit_identity").isPresent(),
                        "the neighbour key should stay declared"));
    }
}
