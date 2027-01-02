/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.SupportedVersions;
import de.planmarshall.core.role.RoleClass;

/**
 * Proves that the builder of {@link HeadlessBlock} builds the value its canonical constructor builds, including
 * its null refusal for the executable. Every value is generated; the model efforts name the wildcard key, the
 * version range is a plain comparator pair, and the event mapping is absent for a harness without an event stream.
 */
@EnableGeneratorController
@DisplayName("HeadlessBlock builder")
class HeadlessBlockRecordsTest {

    @Test
    @DisplayName("the builder builds the headless block the constructor builds")
    void headlessBlockBuilderEqualsConstructor() {
        var executable = Generators.letterStrings(1, 20).next();
        var argv = List.of("--print");
        var classArgs = Map.of(RoleClass.WRITER, List.of("--writer"));
        var agentMode = HeadlessBlock.AgentMode.INLINE;
        var mcpConfig = new HeadlessBlock.McpConfig(HeadlessBlock.McpDelivery.SLOT, null, false);
        var env = Map.of("DISABLE_TOOL_SEARCH", "1");
        var outputFormat = HeadlessBlock.OutputFormat.STREAM_JSON;
        var modelTiers = Map.of("frontier", Generators.letterStrings(1, 20).next());
        var modelEfforts = Map.of("*", List.of("low", "high"));
        var resourceTools = List.of("resources_list");
        var dataHome = new HeadlessBlock.DataHome("PM_DATA_HOME", "login.json");
        var sessionResidue = HeadlessBlock.SessionResidue.EPHEMERAL;
        var resumeArgv = List.of("--resume", "{{session_id}}");
        var capabilities = Set.of("result_schema");
        var updateEvidence = new HeadlessBlock.UpdateEvidence(HeadlessBlock.EvidenceMethod.NONE, null);
        var supportedVersions = SupportedVersions.parse(">=1.0.0 <2.0.0", "profile",
                "/headless/supported_versions");
        var versionProbeArgv = List.of("--version");
        var versionPattern = "version ([0-9.]+)";
        var endpoints = List.of("api.example.com:443");
        var writablePaths = List.of("~/.claude.json");
        var readablePaths = List.of("~/.config/" + Generators.letterStrings(3, 8).next());
        var usagePointers = Map.of("input_tokens", "/usage/input_tokens");

        var constructed = new HeadlessBlock(executable, argv, classArgs, agentMode, mcpConfig, env, outputFormat,
                modelTiers, modelEfforts, resourceTools, dataHome, sessionResidue, resumeArgv, capabilities,
                updateEvidence, supportedVersions, versionProbeArgv, versionPattern, endpoints, writablePaths,
                readablePaths, usagePointers, null, null, List.of(), null, null);
        var built = HeadlessBlock.builder()
                .executable(executable)
                .argv(argv)
                .classArgs(classArgs)
                .agentMode(agentMode)
                .mcpConfig(mcpConfig)
                .env(env)
                .outputFormat(outputFormat)
                .modelTiers(modelTiers)
                .modelEfforts(modelEfforts)
                .resourceTools(resourceTools)
                .dataHome(dataHome)
                .sessionResidue(sessionResidue)
                .resumeArgv(resumeArgv)
                .capabilities(capabilities)
                .updateEvidence(updateEvidence)
                .supportedVersions(supportedVersions)
                .versionProbeArgv(versionProbeArgv)
                .versionPattern(versionPattern)
                .endpoints(endpoints)
                .writablePaths(writablePaths)
                .readablePaths(readablePaths)
                .usagePointers(usagePointers)
                .events(null)
                .inlineSettings(null)
                .build();

        assertEquals(constructed, built, "the builder builds the same headless block");
    }

    @Test
    @DisplayName("the readable paths resolve against the home like the writable paths")
    void readablePathsResolveAgainstHome() {
        var home = Path.of("/home", Generators.letterStrings(3, 8).next());
        var leaf = Generators.letterStrings(3, 8).next();
        var block = builderWithReadablePaths(List.of("~/.config/" + leaf));

        assertEquals(List.of(home.resolve(".config").resolve(leaf)),
                block.readablePaths(home), "a home-relative readable path resolves below the home");
    }

    private static HeadlessBlock builderWithReadablePaths(List<String> readablePaths) {
        var classArgs = Map.<RoleClass, List<String>>of();
        return HeadlessBlock.builder()
                .executable(Generators.letterStrings(1, 20).next())
                .argv(List.of())
                .classArgs(classArgs)
                .agentMode(HeadlessBlock.AgentMode.FLAGS)
                .mcpConfig(new HeadlessBlock.McpConfig(HeadlessBlock.McpDelivery.SLOT, null, false))
                .env(Map.of())
                .outputFormat(HeadlessBlock.OutputFormat.JSON)
                .modelTiers(Map.of())
                .modelEfforts(Map.of())
                .resourceTools(List.of())
                .dataHome(null)
                .sessionResidue(HeadlessBlock.SessionResidue.PERSISTED)
                .resumeArgv(List.of())
                .capabilities(Set.of())
                .updateEvidence(new HeadlessBlock.UpdateEvidence(HeadlessBlock.EvidenceMethod.NONE, null))
                .supportedVersions(SupportedVersions.parse(">=1.0.0 <2.0.0", "profile",
                        "/headless/supported_versions"))
                .versionProbeArgv(List.of())
                .versionPattern(null)
                .endpoints(List.of())
                .writablePaths(List.of())
                .readablePaths(readablePaths)
                .usagePointers(Map.of())
                .events(null)
                .inlineSettings(null)
                .build();
    }

    @Test
    @DisplayName("the builder refuses a missing executable like the constructor")
    void headlessBlockBuilderRefusesMissingExecutable() {
        var builder = HeadlessBlock.builder();
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing executable");

        assertEquals("executable", refusal.getMessage(), "the refusal names the executable");
    }
}
