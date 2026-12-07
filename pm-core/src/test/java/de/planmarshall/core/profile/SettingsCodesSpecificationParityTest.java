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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The closed outcome codes of the {@code settings} stage are the specification's list (PM-CLIENT-5, Harness Profiles §
 * Profile Verification; § Inline Settings). The stage model carries the vocabulary the record refuses to go outside;
 * this test pins it to the one place the specification writes it down, so neither side drifts from the other.
 */
@DisplayName("The settings outcome-code parity with the specification")
class SettingsCodesSpecificationParityTest {

    /** The specification part whose settings bullet is the list. */
    private static final Path SPECIFICATION = Path.of("../doc/specification/harness-profiles/01-profile-schema.adoc");

    /** The bullet that opens the list. */
    private static final String BULLET = "* *The settings stage's outcome codes*:";

    private static final Pattern CODE = Pattern.compile("`([a-z_]+)`");

    @Test
    @DisplayName("the stage model's settings codes are the specification's list")
    void shouldMatchTheSpecification() throws Exception {
        var bullet = Files.readAllLines(SPECIFICATION, UTF_8).stream()
                .filter(line -> line.startsWith(BULLET))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the settings-code bullet is missing from " + SPECIFICATION));
        var declared = CODE.matcher(bullet.substring(BULLET.length())).results()
                .map(result -> result.group(1))
                .collect(Collectors.toCollection(TreeSet::new));

        assertEquals(new TreeSet<>(VerificationStages.codesOf(VerificationStages.SETTINGS)), declared,
                "The stage model and the specification name one code set");
    }
}
