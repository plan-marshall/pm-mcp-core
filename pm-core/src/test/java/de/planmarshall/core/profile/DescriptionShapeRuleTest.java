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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The description shape rule's contract (Harness Profiles § Harness-Resident Surface Inventory, Named Runtimes): a rule
 * that names its runtimes and models is accepted and states the byte-identical reading, a rule that names none is
 * refused.
 * <p>
 * The runtime and model identifiers are fixture values from the test's generator; the statement is the rule's own
 * contract string.
 */
@EnableGeneratorController
@DisplayName("DescriptionShapeRule")
class DescriptionShapeRuleTest {

    @Test
    @DisplayName("a rule that names its runtimes and models is accepted")
    void acceptsARuleThatNamesItsRuntimesAndModels() {
        var runtime = CoreGenerators.lowerCaseWords(3, 12).next();
        var model = CoreGenerators.lowerCaseWords(3, 12).next();

        var rule = DescriptionShapeRule.of(Set.of(runtime), Set.of(model));

        assertAll(
                () -> assertEquals(Set.of(runtime), rule.runtimes(), "the rule keeps the runtime it was reasoned about"),
                () -> assertEquals(Set.of(model), rule.models(), "the rule keeps the models it was reasoned about"),
                () -> assertEquals(DescriptionShapeRule.BYTE_IDENTICAL, rule.statement(),
                        "the rule states the byte-identical reading"));
    }

    @Test
    @DisplayName("a rule handed in without named runtimes is refused")
    void refusesARuleWithoutRuntimes() {
        var model = CoreGenerators.lowerCaseWords(3, 12).next();
        var runtimes = Set.<String>of();
        var models = Set.of(model);

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> DescriptionShapeRule.of(runtimes, models), "a rule without runtimes is refused");

        assertEquals("a shape rule names the runtimes it was reasoned about", thrown.getMessage(),
                "the refusal names the missing runtimes");
    }

    @Test
    @DisplayName("a rule handed in without named models is refused")
    void refusesARuleWithoutModels() {
        var runtime = CoreGenerators.lowerCaseWords(3, 12).next();
        var runtimes = Set.of(runtime);
        var models = Set.<String>of();

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> DescriptionShapeRule.of(runtimes, models), "a rule without models is refused");

        assertEquals("a shape rule names the models it was reasoned about", thrown.getMessage(),
                "the refusal names the missing models");
    }

    @Test
    @DisplayName("a shape bound and its derivation carry the naming rule")
    void aDerivedBoundCarriesTheNamingRule() {
        var runtime = CoreGenerators.lowerCaseWords(3, 12).next();
        var model = CoreGenerators.lowerCaseWords(3, 12).next();
        var rule = DescriptionShapeRule.of(Set.of(runtime), Set.of(model));
        var distribution = new SurfaceBound.SurfaceDistribution(1, 1.0, 1, 1, 0.5, 1, 0);

        var bound = SurfaceBound.derive(distribution, rule);

        assertAll(
                () -> assertEquals(rule, bound.shape().rule(), "the shape bound carries the naming rule"),
                () -> assertEquals(rule, bound.derivation().rule(), "the derivation carries the naming rule"));
    }

    @Test
    @DisplayName("a rule naming a blank runtime or model is refused")
    void refusesABlankName() {
        var name = CoreGenerators.lowerCaseWords(3, 12).next();
        var runtimes = Set.of(name);
        var models = Set.of(name);
        var blankRuntimes = Set.of(" ");
        var blankModels = Set.of("");

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DescriptionShapeRule.of(blankRuntimes, models), "a blank runtime is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DescriptionShapeRule.of(runtimes, blankModels), "a blank model is refused"));
    }
}
