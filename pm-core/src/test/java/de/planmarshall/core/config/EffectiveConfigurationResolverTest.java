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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.JsonNode;

/**
 * The effective-configuration resolver: each source wins where its level is the nearest set, no key resolves from both
 * chains, an invalid operator file contributes nothing and a redundant key is advisory (Store Schemas 07).
 */
@DisplayName("Effective configuration resolver")
class EffectiveConfigurationResolverTest {

    private static ConfigFileReader.Reading project(String content) {
        return ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, content);
    }

    private static ConfigFileReader.Reading workflow(String content) {
        return ConfigFileReader.read(ConfigFileReader.Kind.WORKFLOW, content);
    }

    private static ConfigFileReader.Reading operator(String content) {
        return ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, content);
    }

    private static EffectiveEntry entry(EffectiveConfigurationResolver.Resolution resolution, String key) {
        return resolution.entries().stream().filter(entry -> entry.key().equals(key)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("Should let each source win exactly where its level is nearest")
    void shouldLetEachSourceWinWhereItIsNearest() {
        var resolution = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1,\"base_branch\":\"team-branch\",\"branch_prefix\":\"trunk/\"}"),
                        workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0,\"cleanup\":{\"plans_after_days\":45}}"),
                Map.of("project.base_branch", new EffectiveConfigurationResolver.DerivedLevel(
                                JsonNode.string("derived-branch"), "current", "a".repeat(64)),
                        "project.merge_method", new EffectiveConfigurationResolver.DerivedLevel(
                                JsonNode.array(List.of(JsonNode.string("squash"), JsonNode.string("merge"))),
                                "current", "b".repeat(64))),
                Map.of("workflow.landing", JsonNode.string("landing.files")), Map.of());

        assertEquals(EffectiveConfigurationResolver.Source.TEAM, entry(resolution, "project.base_branch").source(),
                "The team value should win over the derived fact");
        assertEquals("team-branch", entry(resolution, "project.base_branch").value().text().orElseThrow(),
                "The team value should be the effective value");
        assertEquals("derived", entry(resolution, "project.base_branch").overrides(),
                "A team value should override the derived level");
        assertEquals(EffectiveConfigurationResolver.Source.DERIVED, entry(resolution, "project.merge_method").source(),
                "A derived fact should fill a key without a team value");
        assertEquals("squash", entry(resolution, "project.merge_method").value().text().orElseThrow(),
                "Several derived methods should squash");
        assertEquals(EffectiveConfigurationResolver.Source.MACHINE, entry(resolution, "workflow.landing").source(),
                "The machine value should fill the landing key");
        assertEquals(EffectiveConfigurationResolver.MACHINE_FILE, entry(resolution, "workflow.landing").file(),
                "The machine value should name the machine file");
        assertEquals(EffectiveConfigurationResolver.Source.PROJECT,
                entry(resolution, "local-config.cleanup.plans_after_days").source(),
                "The operator value should win over the machine and default");
        assertEquals(EffectiveConfigurationResolver.Source.DEFAULT, entry(resolution, "project.issues.write_back").source(),
                "A key without a level should fall back to default");
    }

    @Test
    @DisplayName("Should take the single derived merge method and the plan value above both chains")
    void shouldTakeTheSingleDerivedMethodAndThePlanValue() {
        var resolution = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1}"), workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0,\"epic\":{\"auto_start\":false}}"),
                Map.of("project.merge_method", new EffectiveConfigurationResolver.DerivedLevel(
                        JsonNode.array(List.of(JsonNode.string("rebase"))), "stale", "c".repeat(64))),
                Map.of(), Map.of("workflow.landing", JsonNode.string("landing.main"),
                        "local-config.epic.auto_start", JsonNode.bool(true)));

        assertEquals("rebase", entry(resolution, "project.merge_method").value().text().orElseThrow(),
                "One derived method should be the effective method");
        assertEquals("stale", entry(resolution, "project.merge_method").factState(),
                "A derived value should carry its fact state");
        assertEquals(EffectiveConfigurationResolver.Source.PLAN, entry(resolution, "workflow.landing").source(),
                "The plan value should win over the machine value");
        assertEquals(EffectiveConfigurationResolver.Source.PLAN,
                entry(resolution, "local-config.epic.auto_start").source(),
                "The plan value should win over the operator value");
    }

    @Test
    @DisplayName("Should leave a key absent that has no default and no level")
    void shouldLeaveAKeyAbsentWithoutDefaultAndLevel() {
        var resolution = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1}"), workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0}"), Map.of(), Map.of(), Map.of());

        assertTrue(resolution.entries().stream().noneMatch(entry -> "project.base_branch".equals(entry.key())),
                "A key without a default and level should be absent");
        assertTrue(resolution.entries().stream().noneMatch(entry -> entry.value().isNull()),
                "No entry should carry a JSON null");
    }

    @Test
    @DisplayName("Should never resolve one key from both chains")
    void shouldNeverResolveOneKeyFromBothChains() {
        var resolution = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1,\"branch_prefix\":\"trunk/\"}"),
                        workflow("{\"format_version\":1,\"landing\":\"landing.main\"}")),
                operator("{\"format_version\":1,\"revision\":0,\"epic\":{\"auto_start\":false}}"),
                Map.of(), Map.of(), Map.of());
        var keys = resolution.entries().stream().map(EffectiveEntry::key).collect(Collectors.toSet());

        assertEquals(keys.size(), resolution.entries().size(), "Every key should resolve exactly once");
        assertTrue(keys.stream().allMatch(key -> key.startsWith("project.") || key.startsWith("workflow.")
                        || key.startsWith("local-config.")),
                "Every key should name one of the three file stems");
    }

    @Test
    @DisplayName("Should contribute nothing from an invalid operator file")
    void shouldContributeNothingFromAnInvalidOperatorFile() {
        var resolution = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1}"), workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0,\"qualification\":{\"agreement_level\":101}}"),
                Map.of(), Map.of("local-config.qualification.agreement_level", JsonNode.integer(70)), Map.of());

        assertEquals(JsonNode.integer(70), entry(resolution, "local-config.qualification.agreement_level").value(),
                "An invalid operator file should not override");
        assertEquals(EffectiveConfigurationResolver.Source.MACHINE,
                entry(resolution, "local-config.qualification.agreement_level").source(),
                "The machine value should win for an invalid file");
    }

    @Test
    @DisplayName("Should raise redundant_config_key but never for required_bots")
    void shouldRaiseRedundantKeyButNeverForRequiredBots() {
        var resolution = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1,\"branch_prefix\":\"feature/\","
                        + "\"review\":{\"required_bots\":[]}}"),
                        workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0}"), Map.of(), Map.of(), Map.of());

        assertTrue(resolution.findings().stream()
                        .anyMatch(finding -> finding.code() == ConfigFinding.Code.REDUNDANT_CONFIG_KEY
                                && "/branch_prefix".equals(finding.pointer())
                                && finding.reason().contains("project.branch_prefix")),
                "A value equal to its default should be redundant");
        assertFalse(resolution.findings().stream().anyMatch(finding -> finding.reason().contains("required_bots")),
                "required_bots should never be redundant");
    }

    @Test
    @DisplayName("Should compare redundancy with the next level, not the compiled default")
    void shouldCompareRedundancyWithTheNextLevel() {
        var different = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1}"), workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0,\"cleanup\":{\"plans_after_days\":30}}"),
                Map.of(), Map.of("local-config.cleanup.plans_after_days", JsonNode.integer(7)), Map.of());
        var equal = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1}"), workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0,\"cleanup\":{\"plans_after_days\":30}}"),
                Map.of(), Map.of("local-config.cleanup.plans_after_days", JsonNode.integer(30)), Map.of());

        assertTrue(different.findings().stream().noneMatch(finding -> finding.reason().contains("plans_after_days")),
                "A differing next level should not be redundant");
        assertTrue(equal.findings().stream().anyMatch(finding -> finding.reason().contains("plans_after_days")),
                "An equal next level should be redundant");
    }

    @Test
    @DisplayName("Should add the compiled wildcard defaults of a configured server")
    void shouldAddCompiledWildcardDefaultsOfAConfiguredServer() {
        var resolution = EffectiveConfigurationResolver.resolve(
                List.of(project("{\"format_version\":1}"), workflow("{\"format_version\":1}")),
                operator("{\"format_version\":1,\"revision\":0,\"upstream_mcp\":{\"servers\":{\"demo\":{\"url\":"
                        + "\"https://example.test\",\"tools\":[\"tool_a\"]}}}}"),
                Map.of(), Map.of(), Map.of());

        assertEquals(JsonNode.integer(10), entry(resolution,
                        "local-config.upstream_mcp.servers.demo.connect_timeout_seconds").value(),
                "The connect timeout default should be instantiated");
        assertEquals(JsonNode.integer(60), entry(resolution,
                        "local-config.upstream_mcp.servers.demo.read_timeout_seconds").value(),
                "The read timeout default should be instantiated");
        assertEquals(EffectiveConfigurationResolver.Source.DEFAULT, entry(resolution,
                        "local-config.upstream_mcp.servers.demo.read_timeout_seconds").source(),
                "The instantiated timeout should come from the table");
    }
}
