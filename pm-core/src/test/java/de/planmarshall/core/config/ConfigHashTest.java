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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.JsonNode;

/**
 * {@code config_hash} and the read model of {@code pm://project/config}: identical inputs give the identical hash, a
 * changed input changes it, a reordered input does not, and the read model names every entry and finding.
 */
@DisplayName("Configuration hash and read model")
class ConfigHashTest {

    private static ConfigFileReader.Reading project(String content) {
        return ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, content);
    }

    private static ConfigFileReader.Reading workflow(String content) {
        return ConfigFileReader.read(ConfigFileReader.Kind.WORKFLOW, content);
    }

    private static ConfigFileReader.Reading operator(String content) {
        return ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, content);
    }

    private static List<ConfigFileReader.Reading> files(String projectContent, String workflowContent,
            String operatorContent) {
        return List.of(project(projectContent), workflow(workflowContent), operator(operatorContent));
    }

    private static EffectiveConfigurationResolver.Resolution resolution(List<ConfigFileReader.Reading> files,
            Map<String, EffectiveConfigurationResolver.DerivedLevel> derived) {
        return EffectiveConfigurationResolver.resolve(files.subList(0, 2), files.get(2), derived, Map.of(), Map.of());
    }

    private static String hash(String projectContent, Map<String, EffectiveConfigurationResolver.DerivedLevel> derived,
            List<ConfigUnit> units) {
        var files = files(projectContent, "{\"format_version\":1}", "{\"format_version\":1,\"revision\":0}");
        return ConfigHash.compute(resolution(files, derived), units, derived, files);
    }

    private static List<ConfigUnit> units(String digest) {
        return List.of(ConfigUnit.builder().unit("phase-6-finalize").file("phase-6-finalize.pmwf").digest(digest)
                .origin("default").verification("verified").findings(List.of()).build());
    }

    @Test
    @DisplayName("Should give the identical hash for identical inputs")
    void shouldGiveTheIdenticalHashForIdenticalInputs() {
        var derived = Map.of("project.base_branch", new EffectiveConfigurationResolver.DerivedLevel(
                JsonNode.string("main"), "current", "a".repeat(64)));

        assertEquals(hash("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}", derived, units("d".repeat(64))),
                hash("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}", derived, units("d".repeat(64))),
                "Identical inputs should give the identical hash");
    }

    @Test
    @DisplayName("Should change the hash on a changed default, fact, unit or team value")
    void shouldChangeTheHashOnAChangedInput() {
        var derived = Map.of("project.base_branch", new EffectiveConfigurationResolver.DerivedLevel(
                JsonNode.string("main"), "current", "a".repeat(64)));
        var base = hash("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}", derived, units("d".repeat(64)));
        var changedDerived = Map.of("project.base_branch", new EffectiveConfigurationResolver.DerivedLevel(
                JsonNode.string("release"), "current", "a".repeat(64)));
        var files = files("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}", "{\"format_version\":1}",
                "{\"format_version\":1,\"revision\":0}");
        var changedDefault = ConfigHash.compute(resolution(files, derived), units("d".repeat(64)), derived, files,
                "e".repeat(64));

        assertNotEquals(base, hash("{\"format_version\":1,\"branch_prefix\":\"release/\"}", derived,
                units("d".repeat(64))), "A changed team value should change the hash");
        assertNotEquals(base, hash("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}", changedDerived,
                units("d".repeat(64))), "A changed derived fact should change the hash");
        assertNotEquals(base, hash("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}", derived,
                units("f".repeat(64))), "An edited unit digest should change the hash");
        assertNotEquals(base, changedDefault, "A changed compiled default should change the hash");
        assertTrue(base.matches("[0-9a-f]{64}"), "The config hash should be 64 hex digits");
    }

    @Test
    @DisplayName("Should keep the hash on a reordered map and file input")
    void shouldKeepTheHashOnAReorderedInput() {
        var derived = new LinkedHashMap<String, EffectiveConfigurationResolver.DerivedLevel>();
        derived.put("project.base_branch", new EffectiveConfigurationResolver.DerivedLevel(
                JsonNode.string("main"), "current", "a".repeat(64)));
        derived.put("project.merge_method", new EffectiveConfigurationResolver.DerivedLevel(
                JsonNode.array(List.of(JsonNode.string("squash"))), "current", "b".repeat(64)));
        var reordered = new LinkedHashMap<String, EffectiveConfigurationResolver.DerivedLevel>();
        reordered.put("project.merge_method", derived.get("project.merge_method"));
        reordered.put("project.base_branch", derived.get("project.base_branch"));
        var files = files("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}", "{\"format_version\":1}",
                "{\"format_version\":1,\"revision\":0}");
        var reversed = new ArrayList<>(files);
        Collections.reverse(reversed);

        assertEquals(ConfigHash.compute(resolution(files, derived), units("d".repeat(64)), derived, files),
                ConfigHash.compute(resolution(files, reordered), units("d".repeat(64)), reordered, reversed),
                "A reordered map and file input should keep the hash");
    }

    /**
     * No production class builds {@link EffectiveConfiguration} from a resolution, the files and the units today:
     * {@code pm://project/config} is owed outside. This test therefore builds the record itself and asserts its content
     * against the resolution and the readings rather than its size only; what it does not prove is that any production
     * producer lists the entries and findings in that order.
     */
    @Test
    @DisplayName("Should list every entry with its source and every finding with its location")
    void shouldListEveryEntryAndFinding() {
        var files = files("{\"format_version\":1,\"branch_prefix\":\"feature/\"}", "{\"format_version\":1}",
                "{\"format_version\":1,\"revision\":0,\"qualification\":{\"agreement_level\":101}}");
        var resolution = resolution(files, Map.of());
        var expectedFindings = new ArrayList<ConfigFinding>();
        files.forEach(reading -> expectedFindings.addAll(reading.findings()));
        expectedFindings.addAll(resolution.findings());
        var configuration = EffectiveConfiguration.builder().configHash(ConfigHash.compute(resolution,
                units("d".repeat(64)), Map.of(), files))
                .entries(resolution.entries()).units(units("d".repeat(64))).findings(expectedFindings).build();

        assertTrue(files.get(2).findings().stream().anyMatch(finding -> finding.code() == ConfigFinding.Code.VALUE_OUT_OF_DOMAIN
                        && "local-config.json".equals(finding.file())
                        && "/qualification/agreement_level".equals(finding.pointer())),
                "The fixture should raise the out-of-domain operator finding");
        assertTrue(resolution.findings().stream().anyMatch(finding -> finding.code() == ConfigFinding.Code.REDUNDANT_CONFIG_KEY
                        && "project.json".equals(finding.file())
                        && "/branch_prefix".equals(finding.pointer())),
                "The fixture should raise the redundant project finding");
        assertFalse(configuration.findings().isEmpty(), "The read model should carry the findings");
        assertEquals(resolution.entries(), configuration.entries(),
                "The read model should list the resolved entries in order");
        assertEquals(expectedFindings, configuration.findings(),
                "The read model should list every file and resolution finding");
        assertTrue(configuration.entries().stream().allMatch(entry -> entry.source() != null),
                "Every entry should carry its source");
        assertTrue(configuration.findings().stream().allMatch(finding -> finding.file() != null
                        && finding.pointer() != null),
                "Every finding should carry its file and pointer");
    }
}
