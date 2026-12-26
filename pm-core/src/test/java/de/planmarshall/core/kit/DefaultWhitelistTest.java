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

import static de.planmarshall.core.kit.KitSelectionFixtures.VOCABULARY;
import static de.planmarshall.core.kit.KitSelectionFixtures.item;
import static de.planmarshall.core.kit.KitSelectionFixtures.itemLabels;
import static de.planmarshall.core.kit.KitSelectionFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.domain.TechnologyEvidence;

/**
 * {@link DefaultWhitelist} (Kits § The Levels, Project): one fixture per edge of the default, and the operator's choice
 * kept apart from it. The ecosystem and technology names are those of the compiled vocabulary, a contract; the ids are
 * generated.
 */
@EnableGeneratorController
@DisplayName("Default whitelist of a project")
class DefaultWhitelistTest {

    private static final Set<String> MACHINE = Set.of("general", "java", "docs");

    private final KitItem practices = item("general-" + word(), itemLabels("general", Set.of(), Set.of(), Set.of()));
    private final KitItem javaCore = item("java-" + word(), itemLabels("java", Set.of(), Set.of(), Set.of()));
    private final KitItem junit = item("junit-" + word(),
            itemLabels("java", Set.of("junit"), Set.of(), Set.of("module-testing")));
    private final KitItem quarkus = item("quarkus-" + word(),
            itemLabels("java", Set.of("quarkus"), Set.of(), Set.of()));
    private final KitItem python = item("python-" + word(), itemLabels("python", Set.of(), Set.of(), Set.of()));
    private final KitItem asciidoc = item("asciidoc-" + word(),
            itemLabels("docs", Set.of("asciidoc"), Set.of(), Set.of()));
    private final List<KitItem> shipped = List.of(practices, javaCore, junit, quarkus, python, asciidoc);

    private static ModuleKit module(String ecosystem, String... technologies) {
        var evidence = new HashMap<String, TechnologyEvidence>();
        for (var technology : technologies) {
            evidence.put(technology, KitSelectionFixtures.dependency(word()));
        }
        return new ModuleKit("mod-" + word(), Set.of(ecosystem), evidence);
    }

    private static DetectedKit detected(ModuleKit... modules) {
        return DetectedKit.of(List.of(modules), List.of(), MACHINE, new FileAttributor(VOCABULARY, List.of()));
    }

    private Set<String> defaultOf(DetectedKit detected, Set<String> machine) {
        return DefaultWhitelist.of(null, detected, shipped, machine, VOCABULARY).kit().items();
    }

    @Test
    @DisplayName("a project that detects nothing gets the shipped items of general, in a case of its own")
    void noDetection() {
        var whitelist = DefaultWhitelist.of(null, detected(), shipped, MACHINE, VOCABULARY);

        assertInstanceOf(ProjectWhitelist.UndetectedDefault.class, whitelist,
                "Detecting nothing should be a case of its own");
        assertEquals(ProjectKit.ofItems(List.of(practices.id())), whitelist.kit(),
                "Only the item of general should be in the default");
    }

    @Test
    @DisplayName("a detected ecosystem and technology bring their items, whatever activity these are for")
    void detectedLabels() {
        var whitelist = DefaultWhitelist.of(null, detected(module("java", "junit")), shipped, MACHINE, VOCABULARY);

        assertInstanceOf(ProjectWhitelist.DetectedDefault.class, whitelist, "The project should have detected something");
        assertEquals(Set.of(practices.id(), javaCore.id(), junit.id()), whitelist.kit().items(),
                "The items of java and junit should join");
    }

    @Test
    @DisplayName("a module of an ecosystem the machine lacks brings nothing and is no project without detection")
    void unlistedEcosystem() {
        var whitelist = DefaultWhitelist.of(null, detected(module("python", "pytest")), shipped, MACHINE, VOCABULARY);

        assertInstanceOf(ProjectWhitelist.DetectedDefault.class, whitelist, "The unlisted module should count as detected");
        assertEquals(Set.of(practices.id()), whitelist.kit().items(), "The python item should stay out");
    }

    @Test
    @DisplayName("general is always in the default, also where the machine's ecosystems do not name it")
    void generalAlways() {
        assertEquals(Set.of(practices.id(), javaCore.id()), defaultOf(detected(module("java")), Set.of("java")),
                "The item of general should always be in");
    }

    @Test
    @DisplayName("docs switched off on the machine brings no item of docs, also from an older detection")
    void docsOffOnTheMachine() {
        var withDocs = detected(module("java"), module("docs", "asciidoc"));

        assertAll("the matched pair of the machine's docs",
                () -> assertEquals(Set.of(practices.id(), javaCore.id(), asciidoc.id()), defaultOf(withDocs, MACHINE),
                        "With docs the asciidoc item should be in"),
                () -> assertEquals(Set.of(practices.id(), javaCore.id()),
                        defaultOf(withDocs, Set.of("general", "java")), "Without docs its item should stay out"));
    }

    @Test
    @DisplayName("the items of the default come in the order of the release, whatever the modules detect twice")
    void orderOfTheRelease() {
        var kit = DefaultWhitelist.of(null, detected(module("java", "junit"), module("java", "junit")), shipped,
                MACHINE, VOCABULARY).kit();

        assertEquals(List.of(practices.id(), javaCore.id(), junit.id()), List.copyOf(kit.items()),
                "The items should come as the release lists them");
    }

    @Test
    @DisplayName("a detected child technology brings the items of its parent")
    void parentOfADetectedTechnology() {
        var svelte = item("svelte-" + word(), itemLabels("javascript", Set.of("svelte"), Set.of(), Set.of()));
        var machine = Set.of("javascript");
        var detected = DetectedKit.of(List.of(module("javascript", "sveltekit")), List.of(), machine,
                new FileAttributor(VOCABULARY, List.of()));

        var kit = DefaultWhitelist.of(null, detected, List.of(svelte), machine, VOCABULARY).kit();

        assertEquals(Set.of(svelte.id()), kit.items(), "The item of the parent should be in");
    }

    @Test
    @DisplayName("an item without a label is in no default")
    void unlabelledItem() {
        var unlabelled = item("plain-" + word(), itemLabels(null, Set.of(), Set.of(), Set.of()));

        var kit = DefaultWhitelist.of(null, detected(module("java")), List.of(unlabelled), MACHINE, VOCABULARY).kit();

        assertEquals(Set.of(), kit.items(), "An unlabelled item should match nothing");
    }

    @Test
    @DisplayName("a recorded kit without items is the operator's choice of none, never the default")
    void choiceOfNone() {
        var none = new ProjectKit(Set.of(), Map.of(), Set.of(javaCore.id()), Map.of());

        var whitelist = DefaultWhitelist.of(none, detected(module("java")), shipped, MACHINE, VOCABULARY);

        assertEquals(new ProjectWhitelist.NoneChosen(none), whitelist, "The recorded kit should stand as it is");
    }

    @Test
    @DisplayName("a recorded kit with items is the operator's choice, also of an item the project does not detect")
    void choiceOfItems() {
        var chosen = ProjectKit.ofItems(List.of(python.id()));

        var whitelist = DefaultWhitelist.of(chosen, detected(module("java")), shipped, MACHINE, VOCABULARY);

        assertEquals(new ProjectWhitelist.Chosen(chosen), whitelist, "The recorded kit should stand as it is");
    }

    @Test
    @DisplayName("neither case of the operator's choice takes the kit of the other")
    void casesOfTheChoice() {
        var none = ProjectKit.ofItems(List.of());
        var some = ProjectKit.ofItems(List.of(javaCore.id()));

        assertAll("the cases of the operator's choice",
                () -> assertThrows(IllegalArgumentException.class, () -> new ProjectWhitelist.NoneChosen(some),
                        "A kit with items should be no choice of none"),
                () -> assertThrows(IllegalArgumentException.class, () -> new ProjectWhitelist.Chosen(none),
                        "A kit without items should be no choice of some"));
    }
}
