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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.PathClaim;
import de.planmarshall.core.domain.TechnologyEvidence;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The synthetic catalogue and the module records the selection tests share. The items and modules are those of the
 * example of Kits § The Match Rule; the evidence of a technology is stated, not crawled. The bytes and digests are
 * fixed, because no test of the selection depends on their values.
 */
@UtilityClass
class KitSelectionFixtures {

    static final KitVocabulary VOCABULARY = KitVocabulary.seed();

    static final Set<String> ALL_ECOSYSTEMS = VOCABULARY.ecosystems();

    /** The module {@code service}: Maven, {@code quarkus} and {@code junit} detected. */
    static final ModuleKit SERVICE = new ModuleKit("service", Set.of("java"),
            Map.of("quarkus", dependency("io.quarkus:quarkus-rest"),
                    "junit", dependency("org.junit.jupiter:junit-jupiter")));

    /** The module {@code web}: npm, {@code svelte} and {@code sveltekit} detected. */
    static final ModuleKit WEB = new ModuleKit("web", Set.of("javascript"),
            Map.of("svelte", dependency("svelte"), "sveltekit", dependency("@sveltejs/kit")));

    /** The documentation tree {@code doc}: {@code asciidoc} and {@code markdown} detected. */
    static final ModuleKit DOC = new ModuleKit("doc", Set.of("docs"),
            Map.of("asciidoc", documentation(), "markdown", documentation()));

    static String word() {
        return CoreGenerators.lowerCaseWords(4, 10).next();
    }

    static TechnologyEvidence dependency(String coordinate) {
        return new TechnologyEvidence(TechnologyEvidence.Kind.DEPENDENCY_COORDINATE, coordinate);
    }

    private static TechnologyEvidence documentation() {
        return new TechnologyEvidence(TechnologyEvidence.Kind.BUILD_SYSTEM, "documentation");
    }

    static KitTechnology technology(String name, String ecosystem, String parent, List<String> globs) {
        var rule = ApplicabilityRule.builder().ruleId("kit-" + name)
                .when(WhenPredicate.builder().fileExists(name + ".marker").build())
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
        return new KitTechnology(name, ecosystem, parent, Set.of(), rule, globs);
    }

    static DeliverableLabeller labeller(PathClaim... claims) {
        return labeller(VOCABULARY, ALL_ECOSYSTEMS, claims);
    }

    static DeliverableLabeller labeller(KitVocabulary vocabulary, Set<String> machine, PathClaim... claims) {
        return new DeliverableLabeller(new FileAttributor(vocabulary, List.of(claims)), machine,
                List.of(SERVICE, WEB, DOC));
    }

    static DeliverableScope scope(ModuleKit module, String buildFile, String... changedFiles) {
        return DeliverableScope.builder().deliverable("D1").module(module).buildFiles(Set.of(buildFile))
                .changedFiles(Set.of(changedFiles)).build();
    }

    static DeliverableLabels labels(ModuleKit module, String... changedFiles) {
        return labeller().label(scope(module, module.moduleId() + "/build", changedFiles), List.of());
    }

    static ItemLabels itemLabels(@Nullable String ecosystem, Set<String> technologies, Set<String> concerns,
            Set<String> activities) {
        return ItemLabels.builder().ecosystem(ecosystem).technologies(technologies).concerns(concerns)
                .activities(activities).build();
    }

    static KitItem item(String id, ItemLabels labels) {
        return KitItem.builder().id(id).labels(labels).build();
    }

    static BoundSkill skill(KitItem item) {
        return skill(item, 100, 10, false);
    }

    static BoundSkill skill(KitItem item, long textBytes, long indexBytes, boolean reference) {
        return BoundSkill.builder().item(item).uri("skill://pm/ext/" + item.id() + "/SKILL.md")
                .digest("digest-of-" + item.id()).reference(reference).textBytes(textBytes).indexBytes(indexBytes)
                .build();
    }

    static BoundServer server(KitItem item, BoundTool... tools) {
        return new BoundServer(item, "digest-of-" + item.id(), List.of(tools));
    }

    /** The items of the example table, {@code browser} as the server of two tools. */
    static List<BoundItem> exampleItems() {
        var items = new ArrayList<BoundItem>();
        items.add(skill(KitItem.builder().id("testing-practices").provides("practice:testing")
                .labels(itemLabels("general", Set.of(), Set.of(), Set.of("module-testing", "integration-testing")))
                .build()));
        items.add(skill(item("java-core", itemLabels("java", Set.of(), Set.of(), Set.of()))));
        items.add(skill(KitItem.builder().id("junit-standards").provides("standards:junit")
                .refines("practice:testing")
                .labels(itemLabels("java", Set.of("junit"), Set.of(), Set.of("module-testing"))).build()));
        items.add(skill(item("java-security",
                itemLabels("java", Set.of(), Set.of(), Set.of("implementation", "review")))));
        items.add(skill(item("svelte-standards",
                itemLabels("javascript", Set.of("svelte"), Set.of(), Set.of("implementation", "review")))));
        items.add(skill(item("accessibility",
                itemLabels("general", Set.of(), Set.of("ui"), Set.of("implementation", "review")))));
        items.add(server(item("browser", itemLabels("general", Set.of(), Set.of("ui"), Set.of("integration-testing"))),
                new BoundTool("read.page", null, 30), new BoundTool("click", null, 20)));
        items.add(skill(item("asciidoc-standards", itemLabels("docs", Set.of("asciidoc"), Set.of(), Set.of()))));
        items.add(skill(item("markdown-standards", itemLabels("docs", Set.of("markdown"), Set.of(), Set.of()))));
        items.add(skill(item("doc-writing", itemLabels("docs", Set.of(), Set.of(), Set.of("documentation")))));
        return items;
    }

    static TaskKitResolver resolver(List<BoundItem> items) {
        return new TaskKitResolver(VOCABULARY, new BoundSet(items));
    }

    static List<String> skillIds(TaskKit kit) {
        return kit.skills().stream().map(SelectedSkill::id).toList();
    }
}
