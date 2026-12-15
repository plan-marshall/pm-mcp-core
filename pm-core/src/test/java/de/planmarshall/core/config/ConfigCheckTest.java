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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The engine side of the check of a checkout: both invalid files are returned, a clean checkout has no finding, a root
 * without {@code .marshall/} is valid, and the unit verification is a port.
 */
@DisplayName("Checkout configuration check")
class ConfigCheckTest {

    @TempDir
    Path root;

    private void write(String file, String content) throws IOException {
        var target = root.resolve(".marshall/config/" + file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, content, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("Should return both findings of a checkout with two invalid files")
    void shouldReturnBothFindingsOfTwoInvalidFiles() throws Exception {
        write("project.json", "{\"format_version\":1,\"undeclared\":true}");
        write("workflow.json", "[]");

        var findings = ConfigCheck.check(root);

        assertEquals(2, findings.size(), "Two invalid files should return two findings");
        assertTrue(findings.stream().anyMatch(finding -> "project.json".equals(finding.file())),
                "The project file finding should be returned");
        assertTrue(findings.stream().anyMatch(finding -> "workflow.json".equals(finding.file())),
                "The workflow file finding should be returned");
        assertTrue(findings.stream().allMatch(finding -> finding.consequenceClass()
                        == ConfigConsequenceClass.REFUSE_LIFECYCLE),
                "Both team files should refuse the lifecycle");
    }

    @Test
    @DisplayName("Should return no finding for a clean checkout")
    void shouldReturnNoFindingForACleanCheckout() throws Exception {
        write("project.json", "{\"format_version\":1,\"branch_prefix\":\"trunk/\"}");
        write("workflow.json", "{\"format_version\":1}");

        assertTrue(ConfigCheck.check(root).isEmpty(), "A clean checkout should have no finding");
    }

    @Test
    @DisplayName("Should treat a root without .marshall as valid")
    void shouldTreatARootWithoutMarshallAsValid() {
        assertTrue(ConfigCheck.check(root).isEmpty(), "A root without .marshall should have no finding");
    }

    @Test
    @DisplayName("Should treat a missing config directory as two absent files")
    void shouldTreatAMissingConfigDirectoryAsAbsent() throws IOException {
        Files.createDirectories(root.resolve(".marshall"));
        var verified = new boolean[1];

        var findings = ConfigCheck.check(root, checkout -> {
            verified[0] = true;
            return List.of();
        });

        assertTrue(findings.isEmpty(), "A missing config directory should have no finding");
        assertTrue(verified[0], "The verifier should run without a config directory");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should refuse a configuration file that leaves the checkout")
    void shouldRefuseAFileThatLeavesTheCheckout(@TempDir Path outside) throws IOException {
        // the wire shape of a minimal valid team file, the contract a symlink must not bypass
        Files.writeString(outside.resolve("project.json"), "{\"format_version\":1}", StandardCharsets.UTF_8);
        Files.createDirectories(root.resolve(".marshall/config"));
        Files.createSymbolicLink(root.resolve(".marshall/config/project.json"), outside.resolve("project.json"));

        var findings = ConfigCheck.check(root);

        assertTrue(findings.stream().anyMatch(finding -> finding.reason().contains("leaves the checkout")),
                "An outside symlink should be refused by real path");
    }

    @Test
    @DisplayName("Should append the unit verification finding of its port")
    void shouldAppendTheUnitVerificationFindingOfItsPort() throws Exception {
        write("project.json", "{\"format_version\":1}");

        var findings = ConfigCheck.check(root, checkout -> List.of(ConfigFinding.builder().file("plan.pmwf")
                .pointer("line 3").code(ConfigFinding.Code.CONFIG_INVALID).reason("config_invalid: a unit finding")
                .consequenceClass(ConfigConsequenceClass.REFUSE_LIFECYCLE).build()));

        assertEquals(1, findings.size(), "The port finding should be appended");
        assertEquals("plan.pmwf", findings.getFirst().file(), "The port finding should keep its file");
    }
}
