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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.TechnologyEvidence;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@link DetectedKit} of a project (PM-SKILL-6, Ecosystems First): the union of the modules' ecosystems and
 * technologies within the machine's ecosystems, with a module of another ecosystem named and never dropped. The
 * ecosystem and technology names are the specification's contract values.
 */
@EnableGeneratorController
@DisplayName("Detected kit of a project")
class DetectedKitTest {

    private static String moduleId() {
        return "mod-" + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static TechnologyEvidence evidence() {
        return new TechnologyEvidence(TechnologyEvidence.Kind.DEPENDENCY_COORDINATE,
                CoreGenerators.lowerCaseWords(4, 10).next());
    }

    @Test
    @DisplayName("general is always present, also where the machine's ecosystems do not name it")
    void generalIsAlwaysPresent() {
        var modules = List.of(new ModuleKit(moduleId(), Set.of("java"), Map.of("junit", evidence())));

        var kit = DetectedKit.of(modules, Set.of("java"), KitVocabulary.seed());

        assertAll("the kit of a java project",
                () -> assertEquals(Set.of("general", "java"), kit.ecosystems(), "General joins the module's java"),
                () -> assertEquals(Set.of("junit"), kit.technologies(), "The module's technology is in the union"),
                () -> assertTrue(kit.unlisted().isEmpty(), "No module is outside the machine's ecosystems"));
    }

    @Test
    @DisplayName("a module of an ecosystem the machine lacks is listed as unlisted, with its ecosystem")
    void moduleOfUnlistedEcosystemIsNamed() {
        var service = moduleId();
        var tool = moduleId();
        var modules = List.of(
                new ModuleKit(service, Set.of("java"), Map.of("quarkus", evidence(), "oci", evidence())),
                new ModuleKit(tool, Set.of("python"), Map.of("pytest", evidence(), "oci", evidence())));

        var kit = DetectedKit.of(modules, Set.of("general", "java", "docs"), KitVocabulary.seed());

        assertAll("the kit of a project with a python module on a machine without python",
                () -> assertEquals(Set.of("general", "java"), kit.ecosystems(),
                        "The union is bounded by the machine"),
                () -> assertEquals(Set.of("quarkus", "oci"), kit.technologies(),
                        "Pytest of the unlisted python is left out"),
                () -> assertEquals(List.of(new DetectedKit.UnlistedModule(tool, "python")), kit.unlisted(),
                        "The python module is named with its ecosystem"));
    }

    @Test
    @DisplayName("an empty project gives the empty value, which holds general alone")
    void emptyProjectGivesTheEmptyValue() {
        var kit = DetectedKit.of(List.of(), Set.of("general", "java"), KitVocabulary.seed());

        assertAll("the kit of a project without modules",
                () -> assertEquals(DetectedKit.empty(), kit, "No module gives the empty value"),
                () -> assertEquals(Set.of("general"), kit.ecosystems(), "The empty value holds general"),
                () -> assertTrue(kit.technologies().isEmpty() && kit.unlisted().isEmpty(),
                        "The empty value holds nothing else"));
    }

    @Test
    @DisplayName("a stored technology that is now an alias is answered by its label, once")
    void storedAliasIsAnsweredByItsLabel() {
        var alias = "old" + CoreGenerators.lowerCaseWords(4, 10).next();
        var vocabulary = KitVocabulary.seed().withOperatorTechnologies(List.of(), Map.of(alias, "junit"));
        var modules = List.of(
                new ModuleKit(moduleId(), Set.of("java"), Map.of(alias, evidence())),
                new ModuleKit(moduleId(), Set.of("java"), Map.of("junit", evidence())));

        var kit = DetectedKit.of(modules, Set.of("java"), vocabulary);

        assertEquals(Set.of("junit"), kit.technologies(), "An alias is never a second label");
    }

    @Test
    @DisplayName("the union spans the modules, and a technology the vocabulary does not hold is left out")
    void unionSpansTheModules() {
        var removed = "gone" + CoreGenerators.lowerCaseWords(4, 10).next();
        var modules = List.of(
                new ModuleKit(moduleId(), Set.of("java"), Map.of("junit", evidence(), removed, evidence())),
                new ModuleKit(moduleId(), Set.of("javascript", "java"), Map.of("svelte", evidence())),
                new ModuleKit(moduleId(), Set.of(), Map.of()));

        var kit = DetectedKit.of(modules, Set.of("general", "java", "javascript"), KitVocabulary.seed());

        assertAll("the kit of three modules",
                () -> assertEquals(Set.of("general", "java", "javascript"), kit.ecosystems(),
                        "The ecosystems of all modules are joined"),
                () -> assertEquals(Set.of("junit", "svelte"), kit.technologies(),
                        "Only technologies of the vocabulary are joined"),
                () -> assertTrue(kit.unlisted().isEmpty(), "A module without an ecosystem is not unlisted"));
    }
}
