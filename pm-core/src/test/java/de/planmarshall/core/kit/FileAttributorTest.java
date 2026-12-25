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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.PathClaim;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@link FileAttributor} (PM-SKILL-6, one technology per file): a changed file is attributed to at most one
 * technology by the vocabulary's file globs, the more specific claim wins, and the file's technology brings its
 * ecosystem. The three examples are the specification's (Kits § The Label Vocabulary); their paths, globs and labels are
 * its contract values.
 */
@EnableGeneratorController
@DisplayName("File attribution")
class FileAttributorTest {

    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static KitTechnology technology(String name, String ecosystem, String glob) {
        var rule = ApplicabilityRule.builder().ruleId("kit-" + name)
                .when(WhenPredicate.builder().fileExists(name + ".marker").build())
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
        return new KitTechnology(name, ecosystem, ecosystem, Set.of(), rule, List.of(glob));
    }

    @Test
    @DisplayName("example 1: a SKILL.md under skills/ is the plugin module's and brings no docs, not markdown")
    void skillFileIsThePluginModules() {
        var plugin = "mod-" + word();
        var attributor = new FileAttributor(KitVocabulary.seed(), List.of(new PathClaim("skills", plugin)));

        var attribution = attributor.attribute("skills/" + word() + "/SKILL.md");

        assertAll("the SKILL.md under the claimed subtree",
                () -> assertTrue(attribution.technologyValue().isEmpty(), "The file is not attributed to markdown"),
                () -> assertEquals(Optional.of(plugin), attribution.moduleValue(),
                        "The path claim's module takes the file"),
                () -> assertEquals(Set.of("marshall-plugin"),
                        attributor.ecosystems(Set.of("marshall-plugin"), List.of(attribution.path())),
                        "The file adds no docs to the module's ecosystems"));
    }

    @Test
    @DisplayName("example 2: an SVG under a web module's src/assets/ is the web module's, not a diagram of docs")
    void assetIsTheWebModules() {
        var web = "mod-" + word();
        var diagram = "diagram" + word();
        var vocabulary = KitVocabulary.seed().withOperatorTechnologies(List.of(technology(diagram, "docs", "*.svg")),
                Map.of());
        var attributor = new FileAttributor(vocabulary, List.of(new PathClaim("web/src/assets/", web)));

        var asset = attributor.attribute("web/src/assets/" + word() + ".svg");
        var diagramFile = attributor.attribute("doc/" + word() + ".svg");

        assertAll("the SVG of the web module and the SVG of the documentation",
                () -> assertTrue(asset.technologyValue().isEmpty(), "The asset is no diagram of docs"),
                () -> assertEquals(Optional.of(web), asset.moduleValue(), "The web module takes its asset"),
                () -> assertEquals(Optional.of(diagram), diagramFile.technologyValue(),
                        "An SVG outside the claim is the diagram"),
                () -> assertEquals(Optional.of("docs"), diagramFile.ecosystemValue(),
                        "The diagram brings its ecosystem docs"));
    }

    @Test
    @DisplayName("example 3: a README.md beside pom.xml makes the task one of java and docs")
    void readmeBesidePomBringsDocs() {
        var attributor = new FileAttributor(KitVocabulary.seed(), List.of());

        var readme = attributor.attribute("service/README.md");
        var pom = attributor.attribute("service/pom.xml");

        assertAll("the README.md of a maven module",
                () -> assertEquals(Optional.of("markdown"), readme.technologyValue(),
                        "The README.md is attributed to markdown"),
                () -> assertEquals(Optional.of("docs"), readme.ecosystemValue(), "Markdown brings docs"),
                () -> assertTrue(pom.technologyValue().isEmpty(), "The pom.xml has no technology of its own"),
                () -> assertEquals(Set.of("java", "docs"),
                        attributor.ecosystems(Set.of("java"), List.of(readme.path(), pom.path())),
                        "The task is one of java and docs"));
    }

    @Test
    @DisplayName("two claims of equal specificity tie: the file has no technology and both contenders are named")
    void twoClaimTieAttributesNothing() {
        var names = List.of("alpha" + word(), "beta" + word());
        var vocabulary = KitVocabulary.seed().withOperatorTechnologies(
                List.of(technology(names.get(0), "javascript", "*.tsx"), technology(names.get(1), "general", "*.tsx")),
                Map.of());
        var attributor = new FileAttributor(vocabulary, List.of());

        var attribution = attributor.attribute("web/src/" + word() + ".tsx");

        assertAll("the tie of two technologies",
                () -> assertTrue(attribution.technologyValue().isEmpty(), "A tie attributes no technology"),
                () -> assertTrue(attribution.tied(), "The attribution reports the tie"),
                () -> assertEquals(names, attribution.contenders(), "Both contenders are named in order"),
                () -> assertEquals(Set.of("javascript"),
                        attributor.ecosystems(Set.of("javascript"), List.of(attribution.path())),
                        "A tie brings no ecosystem"));
    }

    @Test
    @DisplayName("a narrower glob wins over a wider one, and a longer glob over a short path claim")
    void moreSpecificClaimWins() {
        var changelog = "changelog" + word();
        var module = "mod-" + word();
        var vocabulary = KitVocabulary.seed().withOperatorTechnologies(
                List.of(technology(changelog, "docs", "CHANGELOG.md")), Map.of());
        var attributor = new FileAttributor(vocabulary, List.of(new PathClaim("ui", module)));

        var narrow = attributor.attribute("CHANGELOG.md");
        var component = attributor.attribute("ui/" + word() + ".svelte");

        assertAll("the more specific claim",
                () -> assertEquals(Optional.of(changelog), narrow.technologyValue(),
                        "The narrower glob takes the changelog"),
                () -> assertFalse(narrow.tied(), "A decided attribution is no tie"),
                () -> assertEquals(Optional.of("svelte"), component.technologyValue(),
                        "The glob is longer than the path claim"),
                () -> assertEquals(Optional.of("javascript"), component.ecosystemValue(),
                        "Svelte brings javascript"));
    }

    @Test
    @DisplayName("a claim and a file are read in one spelling: a leading ./, a backslash and a trailing slash")
    void spellingIsNormalized() {
        var module = "mod-" + word();
        var name = word();
        var attributor = new FileAttributor(KitVocabulary.seed(), List.of(new PathClaim("./skills/", module)));

        assertAll("the spellings of one path",
                () -> assertEquals(Optional.of(module),
                        attributor.attribute("skills/" + name + "/SKILL.md").moduleValue(),
                        "A dotted claim takes the plain path"),
                () -> assertEquals(Optional.of(module),
                        attributor.attribute("./skills/" + name + "/SKILL.md").moduleValue(),
                        "The claim takes a dotted path"),
                () -> assertEquals(Optional.of(module),
                        attributor.attribute("skills\\" + name + "\\SKILL.md").moduleValue(),
                        "The claim takes a backslash path"));
    }

    @Test
    @DisplayName("a claim of the root names no subtree and takes no file, so the glob decides")
    void rootClaimTakesNoFile() {
        var module = "mod-" + word();
        var attributor = new FileAttributor(KitVocabulary.seed(),
                List.of(new PathClaim(".", module), new PathClaim("/", module), new PathClaim("./", module)));

        var attribution = attributor.attribute(word() + ".md");

        assertAll("a file under root claims",
                () -> assertTrue(attribution.moduleValue().isEmpty(), "A root claim takes no file"),
                () -> assertEquals(Optional.of("markdown"), attribution.technologyValue(),
                        "The glob takes the file"));
    }

    @Test
    @DisplayName("a technology and a module of one name with equally literal claims tie, both named")
    void technologyAndModuleOfOneNameTie() {
        var attributor = new FileAttributor(KitVocabulary.seed(), List.of(new PathClaim("web/src", "svelte")));

        var attribution = attributor.attribute("web/src/" + word() + ".svelte");

        assertAll("the tie of a technology and a module named alike",
                () -> assertTrue(attribution.tied(), "Equal claims of two owners are a tie"),
                () -> assertEquals(List.of("svelte", "svelte"), attribution.contenders(),
                        "The technology and the module are both named"),
                () -> assertEquals(List.of("svelte"), attribution.contendingTechnologies(),
                        "One of the two contenders is a technology"),
                () -> assertTrue(attribution.technologyValue().isEmpty() && attribution.moduleValue().isEmpty(),
                        "A tie attributes to neither owner"));
    }

    @Test
    @DisplayName("a file no claim takes is attributed to nothing, and a path claim binds at a segment boundary")
    void unclaimedFileIsAttributedToNothing() {
        var module = "mod-" + word();
        var attributor = new FileAttributor(KitVocabulary.seed(), List.of(new PathClaim("skills", module)));

        var unclaimed = attributor.attribute("src/" + word() + ".java");
        var sibling = attributor.attribute("skillset/" + word() + ".java");
        var exact = attributor.attribute("skills");

        assertAll("the reach of a claim",
                () -> assertTrue(unclaimed.technologyValue().isEmpty() && unclaimed.moduleValue().isEmpty(),
                        "No claim takes the Java source"),
                () -> assertFalse(unclaimed.tied(), "An unclaimed file is no tie"),
                () -> assertTrue(sibling.moduleValue().isEmpty(), "A claim does not reach a sibling prefix"),
                () -> assertEquals(Optional.of(module), exact.moduleValue(), "A claim takes its own path"));
    }
}
