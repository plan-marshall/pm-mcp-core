/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.domain.ShippedLabelsCheck.Violation;

/**
 * {@link ShippedLabelsCheck} reports every label violation of a directory of descriptors and accepts the clean matched
 * control (Kits § Labels of the Shipped Skills; Domain Extensions § Kit Labels of the Shipped Skills and Technologies).
 */
@DisplayName("Shipped labels check")
class ShippedLabelsCheckTest {

    private static Path fixtures() {
        try {
            return Path.of(ShippedLabelsCheckTest.class.getClassLoader().getResource("labels").toURI());
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException("The labels fixture directory resolves", e);
        }
    }

    @Test
    @DisplayName("the clean descriptor alone reports no violation")
    void cleanDescriptorReportsNoViolation(@TempDir Path directory) throws IOException {
        Files.copy(fixtures().resolve("clean.json"), directory.resolve("clean.json"));

        var violations = ShippedLabelsCheck.check(directory);

        assertTrue(violations.isEmpty(), "The clean descriptor has no label violation: " + violations);
    }

    @Test
    @DisplayName("the fixture directory reports one violation per violating descriptor and none for the clean one")
    void fixtureDirectoryReportsEveryViolation() {
        var violations = ShippedLabelsCheck.check(fixtures());
        var byDescriptor = new LinkedHashMap<String, Set<String>>();
        for (var violation : violations) {
            byDescriptor.computeIfAbsent(violation.descriptor(), key -> new TreeSet<>()).add(violation.rule());
        }
        var expected = Map.of(
                "no-tech.json", Set.of(ShippedLabelsCheck.RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY),
                "no-provides.json", Set.of(ShippedLabelsCheck.RULE_PROVIDES_MISSING),
                "dup-provides.json", Set.of(ShippedLabelsCheck.RULE_PROVIDES_DUPLICATE),
                "bad-refines.json", Set.of(ShippedLabelsCheck.RULE_REFINES_UNKNOWN),
                "docs-testing.json", Set.of(ShippedLabelsCheck.RULE_DOCS_TESTING_ACTIVITY),
                "wrong-tech.json", Set.of(ShippedLabelsCheck.RULE_TECHNOLOGY_ECOSYSTEM),
                "no-rule.json", Set.of(ShippedLabelsCheck.RULE_TECHNOLOGY_DETECTION_RULE));

        assertAll(
                () -> assertFalse(byDescriptor.containsKey("clean.json"),
                        "The clean descriptor reports no violation"),
                () -> assertEquals(expected, byDescriptor,
                        "Every violating descriptor reports its rule and no other: " + violations));
    }

    @Test
    @DisplayName("an optional-skill violation names the skill and the descriptor")
    void optionalSkillViolationNamesTheSkillAndDescriptor() {
        var violations = ShippedLabelsCheck.check(fixtures()).stream()
                .filter(violation -> violation.rule().equals(ShippedLabelsCheck.RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY))
                .toList();

        assertAll(
                () -> assertEquals(1, violations.size(), "One optional-skill violation is reported"),
                () -> assertEquals("no-tech.json", violations.getFirst().descriptor(),
                        "The violation names the descriptor"),
                () -> assertTrue(violations.getFirst().detail().contains("skill://pm/domain/no-tech/opt"),
                        "The violation names the skill"));
    }
}
