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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The task labels closure, the per-axis match rule, the layer order and the generator-driven property over random
 * vocabularies and items. The example table rows and the labels below are the specification's contract values (Kits §
 * The Match Rule).
 */
@EnableGeneratorController
@DisplayName("Kit labels and match rule")
class TaskLabelsTest {

    private static final KitVocabulary VOCABULARY = KitVocabulary.seed();

    private static ItemLabels labels(@Nullable String ecosystem, Set<String> technologies, Set<String> concerns,
            Set<String> activities) {
        return ItemLabels.builder().ecosystem(ecosystem).technologies(technologies).concerns(concerns)
                .activities(activities).build();
    }

    private static ItemLabels generalLabels(Set<String> concerns, Set<String> activities) {
        return labels(KitVocabulary.GENERAL, Set.of(), concerns, activities);
    }

    private static Map<String, KitItem> exampleItems() {
        var items = new LinkedHashMap<String, KitItem>();
        add(items, "testing-practices", generalLabels(Set.of(), Set.of("module-testing", "integration-testing")),
                "practice:testing", null);
        add(items, "java-core", labels("java", Set.of(), Set.of(), Set.of()), "standards:java-core", null);
        add(items, "junit-standards", labels("java", Set.of("junit"), Set.of(), Set.of("module-testing")),
                "standards:junit", "practice:testing");
        add(items, "java-security", labels("java", Set.of(), Set.of(), Set.of("implementation", "review")),
                "standards:java-security", null);
        add(items, "svelte-standards", labels("javascript", Set.of("svelte"), Set.of(),
                Set.of("implementation", "review")), "standards:svelte", null);
        add(items, "accessibility", generalLabels(Set.of("ui"), Set.of("implementation", "review")),
                "practice:accessibility", null);
        add(items, "browser", generalLabels(Set.of("ui"), Set.of("integration-testing")), "browser:page-control",
                null);
        add(items, "asciidoc-standards", labels("docs", Set.of("asciidoc"), Set.of(), Set.of()),
                "standards:asciidoc", null);
        add(items, "markdown-standards", labels("docs", Set.of("markdown"), Set.of(), Set.of()),
                "standards:markdown", null);
        add(items, "doc-writing", labels("docs", Set.of(), Set.of(), Set.of("documentation")),
                "practice:doc-writing", null);
        return items;
    }

    private static void add(Map<String, KitItem> items, String id, ItemLabels labels, String provides,
            @Nullable String refines) {
        items.put(id, KitItem.builder().id(id).labels(labels).provides(provides).refines(refines).build());
    }

    private static List<String> distinctIds(int count) {
        var ids = new ArrayList<String>();
        while (ids.size() < count) {
            var candidate = "i" + CoreGenerators.lowerCaseWords(4, 10).next();
            if (!ids.contains(candidate)) {
                ids.add(candidate);
            }
        }
        ids.sort(String::compareTo);
        return ids;
    }

    private static KitTechnology randomTechnology(int round, int index, List<String> ecosystems,
            List<String> concerns) {
        var name = "op" + round + "-" + index + "-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var ecosystem = ecosystems.get(Generators.integers(0, ecosystems.size() - 1).next());
        var implied = new LinkedHashSet<String>();
        if (Generators.integers(0, 1).next() == 1 && !concerns.isEmpty()) {
            implied.add(concerns.get(Generators.integers(0, concerns.size() - 1).next()));
        }
        var rule = ApplicabilityRule.builder().ruleId("kit-" + name)
                .when(WhenPredicate.builder().buildSystem(ecosystem).build())
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
        return new KitTechnology(name, ecosystem, ecosystem, implied, rule, List.of());
    }

    private static <T> Set<T> randomSubset(List<T> choices) {
        var selected = new LinkedHashSet<T>();
        for (var choice : choices) {
            if (Generators.integers(0, 1).next() == 1) {
                selected.add(choice);
            }
        }
        return selected;
    }

    private static Stream<Arguments> exampleRows() {
        return Stream.of(
                Arguments.of("implementation in the module web",
                        Set.of("javascript"), Set.of("sveltekit"), Set.of(), Set.of("implementation"),
                        Set.of("svelte-standards", "accessibility")),
                Arguments.of("integration test of the same page",
                        Set.of("javascript"), Set.of(), Set.of("ui"), Set.of("integration-testing"),
                        Set.of("testing-practices", "browser")),
                Arguments.of("module test in the module service",
                        Set.of("java"), Set.of("quarkus", "junit"), Set.of(), Set.of("module-testing"),
                        Set.of("testing-practices", "java-core", "junit-standards")),
                Arguments.of("review of that change",
                        Set.of("java"), Set.of("quarkus", "junit"), Set.of(), Set.of("review"),
                        Set.of("java-core", "java-security")),
                Arguments.of("implementation in service that also changes README.md",
                        Set.of("java", "docs"), Set.of("quarkus", "junit", "markdown"), Set.of(), Set.of("implementation"),
                        Set.of("java-core", "java-security", "markdown-standards")),
                Arguments.of("user guide in doc",
                        Set.of("docs"), Set.of("asciidoc"), Set.of(), Set.of("documentation"),
                        Set.of("asciidoc-standards", "doc-writing")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("exampleRows")
    @DisplayName("each example table row yields its recorded kit")
    void eachExampleTableRowYieldsItsRecordedKit(String row, Set<String> ecosystems, Set<String> technologies,
            Set<String> concerns, Set<String> activities, Set<String> expected) {
        var task = TaskLabels.close(VOCABULARY, ecosystems, technologies, concerns, activities);
        var matched = new LinkedHashSet<String>();
        exampleItems().values().forEach(item -> {
            if (task.matches(item.labels())) {
                matched.add(item.id());
            }
        });

        assertEquals(expected, matched, "The example table row yields its recorded kit");
    }

    @Test
    @DisplayName("the closure adds technology parents and implied concerns and no ecosystem or technology")
    void closureAddsParentsAndImpliedConcernsOnly() {
        var closed = TaskLabels.close(VOCABULARY, Set.of("javascript"), Set.of("sveltekit"), Set.of(),
                Set.of("implementation"));
        var noEcosystem = TaskLabels.close(VOCABULARY, Set.of(), Set.of("svelte"), Set.of(), Set.of());

        assertAll("the task labels closure",
                () -> assertEquals(Set.of("javascript"), closed.ecosystems(),
                        "The closure keeps the task's ecosystems unchanged"),
                () -> assertEquals(Set.of("sveltekit", "svelte"), closed.technologies(),
                        "The closure adds the parent technology"),
                () -> assertEquals(Set.of("ui"), closed.concerns(),
                        "The closure adds the implied concern"),
                () -> assertEquals(Set.of("implementation"), closed.activities(),
                        "The closure keeps the task's activities unchanged"),
                () -> assertTrue(noEcosystem.ecosystems().isEmpty(),
                        "No concern or technology implies an ecosystem"),
                () -> assertEquals(Set.of("svelte"), noEcosystem.technologies(),
                        "No label implies another technology"));
    }

    @Test
    @DisplayName("an item matches per axis while general passes the ecosystem axis")
    void matchesPerAxisAndGeneralPassesTheEcosystemAxis() {
        var task = TaskLabels.close(VOCABULARY, Set.of("java"), Set.of("quarkus", "junit"), Set.of(),
                Set.of("module-testing"));
        var general = labels(KitVocabulary.GENERAL, Set.of(), Set.of(), Set.of());
        var otherEcosystem = labels("docs", Set.of(), Set.of(), Set.of());
        var junitItem = labels("java", Set.of("junit"), Set.of(), Set.of());
        var reviewItem = labels("java", Set.of(), Set.of(), Set.of("review"));

        assertAll("the per-axis match rule",
                () -> assertTrue(task.matchesOn(KitAxis.ECOSYSTEM, general),
                        "A general item passes the ecosystem axis"),
                () -> assertFalse(task.matchesOn(KitAxis.ECOSYSTEM, otherEcosystem),
                        "An item of another ecosystem fails the ecosystem axis"),
                () -> assertTrue(task.matchesOn(KitAxis.TECHNOLOGY, junitItem),
                        "A shared technology passes the technology axis"),
                () -> assertTrue(task.matchesOn(KitAxis.TECHNOLOGY, general),
                        "An item with no technology passes the technology axis"),
                () -> assertTrue(task.matchesOn(KitAxis.CONCERN, general)
                        && task.matchesOn(KitAxis.ACTIVITY, general),
                        "An item with no label passes the remaining axes"),
                () -> assertFalse(task.matchesOn(KitAxis.ACTIVITY, reviewItem),
                        "An unshared activity fails the activity axis"),
                () -> assertTrue(task.matches(junitItem),
                        "An item matching every axis matches the task"));
    }

    @Test
    @DisplayName("an unlabelled item matches no task and a general-only item is universal")
    void unlabelledMatchesNoTaskAndGeneralOnlyIsUniversal() {
        var task = TaskLabels.close(VOCABULARY, Set.of("java"), Set.of(), Set.of(), Set.of("implementation"));
        var unlabelled = labels(null, Set.of(), Set.of(), Set.of());
        var universal = labels(KitVocabulary.GENERAL, Set.of(), Set.of(), Set.of());
        var generalWithConcern = generalLabels(Set.of("ui"), Set.of());

        assertAll("the unlabelled and universal item flags",
                () -> assertTrue(unlabelled.unlabelled(), "An item without labels is unlabelled"),
                () -> assertFalse(task.matches(unlabelled), "An unlabelled item matches no task"),
                () -> assertTrue(universal.universal(), "A general-only item is flagged universal"),
                () -> assertTrue(task.matches(universal), "A universal item matches the task"),
                () -> assertFalse(generalWithConcern.universal(),
                        "A general item with another label is not universal"));
    }

    @Test
    @DisplayName("items order general, ecosystem, technology with a refiner after its target")
    void itemsOrderByLayerAndRefine() {
        var ids = distinctIds(5);
        var generalId = ids.get(4);
        var ecosystemId = ids.get(0);
        var refinerId = ids.get(1);
        var targetId = ids.get(2);
        var technologyId = ids.get(3);
        var items = List.of(
                KitItem.builder().id(generalId)
                        .labels(labels(KitVocabulary.GENERAL, Set.of(), Set.of(), Set.of())).build(),
                KitItem.builder().id(ecosystemId).labels(labels("java", Set.of(), Set.of(), Set.of())).build(),
                KitItem.builder().id(technologyId)
                        .labels(labels("java", Set.of("junit"), Set.of(), Set.of())).build(),
                KitItem.builder().id(refinerId).labels(labels("java", Set.of(), Set.of(), Set.of()))
                        .provides("standards:alpha").refines("standards:beta").build(),
                KitItem.builder().id(targetId).labels(labels("java", Set.of(), Set.of(), Set.of()))
                        .provides("standards:beta").build());

        var ordered = KitOrder.order(items).stream().map(KitItem::id).toList();

        assertEquals(List.of(generalId, ecosystemId, targetId, refinerId, technologyId), ordered,
                "The items order by layer with a refiner after its target");
    }

    @Test
    @DisplayName("random vocabularies and items never match an item of another ecosystem")
    void randomVocabularyAndItemsNeverMatchAnotherEcosystem() {
        var seed = KitVocabulary.seed();
        var ecosystems = List.copyOf(seed.ecosystems());
        var concerns = List.copyOf(seed.concerns());
        var offending = new ArrayList<String>();
        for (var round = 0; round < 10; round++) {
            var operators = new ArrayList<KitTechnology>();
            for (var index = 0; index < Generators.integers(1, 5).next(); index++) {
                operators.add(randomTechnology(round, index, ecosystems, concerns));
            }
            var vocabulary = seed.withOperatorTechnologies(operators, Map.of());
            var allTechnologies = List.copyOf(vocabulary.technologies());
            var allEcosystems = List.copyOf(vocabulary.ecosystems());
            var allConcerns = List.copyOf(vocabulary.concerns());
            var allActivities = List.copyOf(vocabulary.activities());
            for (var itemRound = 0; itemRound < 20; itemRound++) {
                var task = TaskLabels.close(vocabulary, randomSubset(allEcosystems),
                        randomSubset(allTechnologies), randomSubset(allConcerns), randomSubset(allActivities));
                var itemEcosystem = Generators.integers(0, 2).next() == 0 ? null
                        : allEcosystems.get(Generators.integers(0, allEcosystems.size() - 1).next());
                var item = KitItem.builder().id("i" + itemRound + CoreGenerators.lowerCaseWords(4, 10).next())
                        .labels(ItemLabels.builder().ecosystem(itemEcosystem).technologies(randomSubset(allTechnologies))
                                .concerns(randomSubset(allConcerns)).activities(randomSubset(allActivities)).build())
                        .build();
                if (task.matches(item.labels()) && itemEcosystem != null
                        && !KitVocabulary.GENERAL.equals(itemEcosystem)
                        && !task.ecosystems().contains(itemEcosystem)) {
                    offending.add(item.id() + ":" + itemEcosystem);
                }
            }
        }

        assertTrue(offending.isEmpty(), "No matched item comes from another ecosystem");
    }
}
