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

import static de.planmarshall.core.kit.KitSelectionFixtures.ALL_ECOSYSTEMS;
import static de.planmarshall.core.kit.KitSelectionFixtures.DOC;
import static de.planmarshall.core.kit.KitSelectionFixtures.SERVICE;
import static de.planmarshall.core.kit.KitSelectionFixtures.VOCABULARY;
import static de.planmarshall.core.kit.KitSelectionFixtures.WEB;
import static de.planmarshall.core.kit.KitSelectionFixtures.dependency;
import static de.planmarshall.core.kit.KitSelectionFixtures.labeller;
import static de.planmarshall.core.kit.KitSelectionFixtures.scope;
import static de.planmarshall.core.kit.KitSelectionFixtures.technology;
import static de.planmarshall.core.kit.KitSelectionFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.domain.PathClaim;

/**
 * The labels of a deliverable (PM-SKILL-6): what the module record and the changed files decide, what the role
 * {@code outline} adds, and what the outline gate finds. Every rule has a fixture and a matched control. The labels,
 * globs and file names are the specification's contract values.
 */
@EnableGeneratorController
@DisplayName("Labels of a deliverable")
class DeliverableLabellerTest {

    private static final String POM = "service/pom.xml";

    private static final String PAGE = "web/src/routes/+page.svelte";

    private static DeliverableLabels derived(ModuleKit module, String... changedFiles) {
        return labeller().label(scope(module, POM, changedFiles), List.of());
    }

    private static List<LabelSource> sources(DeliverableLabels labels, KitAxis axis, String label) {
        return labels.labels().stream().filter(entry -> entry.axis() == axis && entry.label().equals(label))
                .map(SourcedLabel::source).toList();
    }

    @Nested
    @DisplayName("derived from the module record and the files")
    class Derived {

        @Test
        @DisplayName("the module's ecosystem and a technology without globs are labels with their source")
        void moduleRecordGivesEcosystemAndTechnologies() {
            var labels = derived(SERVICE, "service/src/main/java/" + word() + ".java");

            assertAll("the labels of a java deliverable",
                    () -> assertEquals(Set.of("java"), labels.on(KitAxis.ECOSYSTEM), "The module is one of java"),
                    () -> assertEquals(Set.of("junit", "quarkus"), labels.on(KitAxis.TECHNOLOGY),
                            "Both detected technologies are labels"),
                    () -> assertTrue(labels.on(KitAxis.CONCERN).isEmpty(), "No technology of it implies a concern"),
                    () -> assertTrue(labels.on(KitAxis.ACTIVITY).isEmpty(), "A deliverable has no activity"),
                    () -> assertEquals(List.of(new LabelSource.ModuleRecord("service")),
                            sources(labels, KitAxis.ECOSYSTEM, "java"), "The ecosystem names the module record"),
                    () -> assertEquals(
                            List.of(new LabelSource.Detected("service", dependency("io.quarkus:quarkus-rest"))),
                            sources(labels, KitAxis.TECHNOLOGY, "quarkus"), "The technology carries its evidence"));
        }

        @Test
        @DisplayName("a technology with globs is a label only where a changed file matches them")
        void globsNarrowADetectedTechnology() {
            var page = derived(WEB, PAGE);
            var script = derived(WEB, "web/src/lib/" + word() + ".ts");

            assertAll("svelte with and without a changed *.svelte",
                    () -> assertEquals(Set.of("svelte", "sveltekit"), page.on(KitAxis.TECHNOLOGY),
                            "The changed page shows svelte and its child"),
                    () -> assertEquals(Set.of("ui"), page.on(KitAxis.CONCERN), "Svelte implies the concern ui"),
                    () -> assertEquals(List.of(new LabelSource.Detected("web", dependency("svelte")),
                                    new LabelSource.ChangedFile(PAGE)), sources(page, KitAxis.TECHNOLOGY, "svelte"),
                            "Svelte names its evidence and the file"),
                    () -> assertEquals(Set.of("javascript"), script.on(KitAxis.ECOSYSTEM),
                            "The script stays one of javascript"),
                    () -> assertTrue(script.on(KitAxis.TECHNOLOGY).isEmpty(),
                            "No *.svelte file shows svelte or sveltekit"),
                    () -> assertTrue(script.on(KitAxis.CONCERN).isEmpty(), "Without svelte nothing implies ui"));
        }

        @Test
        @DisplayName("a changed file brings its technology and that technology's ecosystem")
        void changedFileBringsItsTechnology() {
            var labels = derived(SERVICE, "service/README.md");

            assertAll("a README.md changed in a java module",
                    () -> assertEquals(Set.of("docs", "java"), labels.on(KitAxis.ECOSYSTEM), "The file brings the ecosystem docs"),
                    () -> assertEquals(Set.of("junit", "markdown", "quarkus"), labels.on(KitAxis.TECHNOLOGY),
                            "The file brings markdown"),
                    () -> assertEquals(List.of(new LabelSource.ChangedFile("service/README.md")),
                            sources(labels, KitAxis.TECHNOLOGY, "markdown"), "Markdown names the file"),
                    () -> assertEquals(List.of(new LabelSource.ChangedFile("service/README.md")),
                            sources(labels, KitAxis.ECOSYSTEM, "docs"), "The ecosystem docs names the file"));
        }

        @Test
        @DisplayName("a file a path claim gives to another module brings that module's ecosystems, no technology")
        void claimedFileBringsTheOtherModulesEcosystems() {
            var skill = "web/skills/" + word() + "/SKILL.md";
            var claimed = labeller(new PathClaim("web/skills", "web")).label(scope(SERVICE, POM, skill), List.of());
            var unknown = labeller(new PathClaim("web/skills", "gone")).label(scope(SERVICE, POM, skill), List.of());
            var control = derived(SERVICE, skill);

            assertAll("a markdown file below a claimed subtree",
                    () -> assertEquals(Set.of("java", "javascript"), claimed.on(KitAxis.ECOSYSTEM),
                            "The claiming module's ecosystem joins"),
                    () -> assertEquals(Set.of("junit", "quarkus"), claimed.on(KitAxis.TECHNOLOGY),
                            "The claimed file is not markdown"),
                    () -> assertEquals(Set.of("java"), unknown.on(KitAxis.ECOSYSTEM),
                            "A module without a record brings nothing"),
                    () -> assertEquals(Set.of("docs", "java"), control.on(KitAxis.ECOSYSTEM),
                            "Without the claim the file is one of docs"));
        }

        @Test
        @DisplayName("a detected technology stays where the claims on its file tie or its own module claims the file")
        void tieAndOwnClaimKeepTheDetection() {
            // 'doc' states as many literal characters as '*.md', so the attribution of the file is a tie.
            var file = "doc/guide.md";
            var tied = labeller(new PathClaim("doc", "web")).label(scope(DOC, POM, file), List.of());
            var own = labeller(new PathClaim("web/src/routes", "web")).label(scope(WEB, POM, PAGE), List.of());
            var foreign = labeller(new PathClaim("web/src/routes", "service")).label(scope(WEB, POM, PAGE), List.of());

            assertAll("a detected technology under a path claim",
                    () -> assertEquals(Set.of("markdown"), tied.on(KitAxis.TECHNOLOGY), "The tie keeps markdown"),
                    () -> assertEquals(Set.of("docs"), tied.on(KitAxis.ECOSYSTEM), "The tie brings no other ecosystem"),
                    () -> assertEquals(Set.of("svelte", "sveltekit"), own.on(KitAxis.TECHNOLOGY),
                            "The module's own claim keeps svelte"),
                    () -> assertEquals(List.of(new LabelSource.ModuleRecord("web")),
                            sources(own, KitAxis.ECOSYSTEM, "javascript"), "The own claim is no second source"),
                    () -> assertTrue(foreign.on(KitAxis.TECHNOLOGY).isEmpty(), "Another module's claim takes the page"));
        }

        @Test
        @DisplayName("a tie brings the ecosystems every contender has, and no technology")
        void tieBringsTheSharedEcosystems() {
            // 'doc' states as many literal characters as '*.md', so the attribution of the file is a tie.
            var file = "doc/guide.md";
            var agreed = labeller(new PathClaim("doc", "doc")).label(scope(SERVICE, POM, file), List.of());
            var divided = labeller(new PathClaim("doc", "web")).label(scope(SERVICE, POM, file), List.of());
            var unknown = labeller(new PathClaim("doc", "gone")).label(scope(SERVICE, POM, file), List.of());
            var withoutDocs = labeller(VOCABULARY, Set.of("java"), new PathClaim("doc", "doc"))
                    .label(scope(SERVICE, POM, file), List.of());

            assertAll("a tied file in a deliverable of a java module",
                    () -> assertEquals(Set.of("docs", "java"), agreed.on(KitAxis.ECOSYSTEM),
                            "Glob and claimed module agree on docs"),
                    () -> assertEquals(List.of(new LabelSource.ChangedFile(file)),
                            sources(agreed, KitAxis.ECOSYSTEM, "docs"), "The ecosystem names the tied file"),
                    () -> assertEquals(Set.of("junit", "quarkus"), agreed.on(KitAxis.TECHNOLOGY),
                            "The tie decides no technology"),
                    () -> assertEquals(Set.of("java"), divided.on(KitAxis.ECOSYSTEM),
                            "Contenders that disagree bring nothing"),
                    () -> assertEquals(Set.of("java"), unknown.on(KitAxis.ECOSYSTEM),
                            "A module without a record agrees on nothing"),
                    () -> assertEquals(Set.of("docs"), withoutDocs.leftOutEcosystems(),
                            "An ecosystem the machine lacks is left out"));
        }

        @Test
        @DisplayName("an operator's child with a narrower glob keeps a detected technology that shares its parent")
        void childOfTheSharedParentKeepsTheDetection() {
            var page = "page" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(
                    List.of(technology(page, "javascript", "svelte", List.of("+page*.svelte"))), Map.of());
            var other = VOCABULARY.withOperatorTechnologies(
                    List.of(technology(page, "javascript", "javascript", List.of("+page*.svelte"))), Map.of());

            var child = labeller(vocabulary, ALL_ECOSYSTEMS).label(scope(WEB, POM, PAGE), List.of());
            var stranger = labeller(other, ALL_ECOSYSTEMS).label(scope(WEB, POM, PAGE), List.of());

            assertAll("a page the operator's technology takes",
                    () -> assertEquals(Set.of(page, "svelte", "sveltekit"), child.on(KitAxis.TECHNOLOGY),
                            "A page of svelte's child is one of svelte"),
                    () -> assertEquals(List.of(new LabelSource.Detected("web", dependency("@sveltejs/kit"))),
                            sources(child, KitAxis.TECHNOLOGY, "sveltekit"), "Sveltekit keeps its evidence"),
                    () -> assertEquals(Set.of(page), stranger.on(KitAxis.TECHNOLOGY),
                            "A technology outside the line takes the page"));
        }

        @Test
        @DisplayName("a file under the module's own claim shows only the technology whose globs it matches")
        void ownClaimStillNeedsTheGlob() {
            var labeller = labeller(new PathClaim("web/src/routes", "web"));

            var labels = labeller.label(scope(WEB, POM, "web/src/routes/" + word() + ".ts"), List.of());

            assertTrue(labels.on(KitAxis.TECHNOLOGY).isEmpty(), "A script under the claim shows no svelte");
        }

        @Test
        @DisplayName("a tie of narrower claims does not keep a technology whose glob they both outbid")
        void tieWithoutTheTechnologyDropsIt() {
            // The glob 'CHANGELOG.md' and the claim 'doc/releases' state twelve literal characters each, '*.md' three.
            var changelog = "log" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(
                    List.of(technology(changelog, "docs", "docs", List.of("CHANGELOG.md"))), Map.of());
            var labeller = labeller(vocabulary, ALL_ECOSYSTEMS, new PathClaim("doc/releases", "web"));

            var labels = labeller.label(scope(DOC, POM, "doc/releases/CHANGELOG.md"), List.of());

            assertTrue(labels.on(KitAxis.TECHNOLOGY).isEmpty(), "Markdown contends for nothing in this tie");
        }

        @Test
        @DisplayName("a module that shares the name of an outbid technology does not keep it in a tie")
        void tiedModuleOfTheSameNameKeepsNothing() {
            // The glob 'CHANGELOG.md' and the claim 'doc/releases' state twelve literal characters each, '*.md' three.
            var vocabulary = VOCABULARY.withOperatorTechnologies(
                    List.of(technology("log" + word(), "docs", "docs", List.of("CHANGELOG.md"))), Map.of());
            var labeller = labeller(vocabulary, ALL_ECOSYSTEMS, new PathClaim("doc/releases", "markdown"));

            var labels = labeller.label(scope(DOC, POM, "doc/releases/CHANGELOG.md"), List.of());

            assertTrue(labels.on(KitAxis.TECHNOLOGY).isEmpty(), "The tied module is not the technology markdown");
        }

        @Test
        @DisplayName("a technology without globs takes those of its nearest parent that has some")
        void nearestParentWithGlobsNarrows() {
            var child = "child" + word();
            var middle = "middle" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(List.of(
                    technology(middle, "javascript", "svelte", List.of("*.page")),
                    technology(child, "javascript", middle, List.of())), Map.of());
            var module = new ModuleKit("web", Set.of("javascript"), Map.of(child, dependency(word())));
            var labeller = labeller(vocabulary, ALL_ECOSYSTEMS);

            var near = labeller.label(scope(module, POM, "web/a.page"), List.of());
            var far = labeller.label(scope(module, POM, PAGE), List.of());

            assertAll("a child of two parents with globs",
                    () -> assertTrue(near.on(KitAxis.TECHNOLOGY).contains(child), "The nearest globs show the child"),
                    () -> assertTrue(near.on(KitAxis.CONCERN).contains("ui"), "The farthest parent implies ui"),
                    () -> assertEquals(Set.of("svelte"), far.on(KitAxis.TECHNOLOGY),
                            "The farther globs do not show the child"));
        }

        @Test
        @DisplayName("a narrower glob takes the file from a detected technology")
        void narrowerGlobTakesTheFile() {
            var changelog = "log" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(
                    List.of(technology(changelog, "docs", "docs", List.of("CHANGELOG.md"))), Map.of());
            var labeller = labeller(vocabulary, ALL_ECOSYSTEMS);

            var narrow = labeller.label(scope(DOC, POM, "doc/CHANGELOG.md"), List.of());
            var both = labeller.label(scope(DOC, POM, "doc/CHANGELOG.md", "doc/guide.md"), List.of());

            assertAll("the changelog and an ordinary markdown file",
                    () -> assertEquals(Set.of(changelog), narrow.on(KitAxis.TECHNOLOGY),
                            "The changelog is no markdown any more"),
                    () -> assertEquals(Set.of(changelog, "markdown"), both.on(KitAxis.TECHNOLOGY),
                            "Another markdown file shows markdown"));
        }

        @Test
        @DisplayName("an ecosystem the machine lacks gives no label and is named as left out")
        void ecosystemOutsideTheMachineIsLeftOut() {
            var withoutDocs = labeller(VOCABULARY, Set.of("java"))
                    .label(scope(SERVICE, POM, "service/README.md"), List.of());
            var withoutJavascript = labeller(VOCABULARY, Set.of("java")).label(scope(WEB, POM, PAGE), List.of());
            var control = derived(SERVICE, "service/README.md");

            assertAll("labels on a machine of java alone",
                    () -> assertEquals(Set.of("java"), withoutDocs.on(KitAxis.ECOSYSTEM),
                            "Docs is no label on this machine"),
                    () -> assertEquals(Set.of("junit", "quarkus"), withoutDocs.on(KitAxis.TECHNOLOGY),
                            "Markdown of docs is no label"),
                    () -> assertEquals(Set.of("docs"), withoutDocs.leftOutEcosystems(), "Docs is named as left out"),
                    () -> assertTrue(withoutJavascript.labels().isEmpty(),
                            "No label of javascript or its concern is left"),
                    () -> assertEquals(Set.of("javascript"), withoutJavascript.leftOutEcosystems(),
                            "Javascript is named as left out"),
                    () -> assertTrue(control.leftOutEcosystems().isEmpty(), "A full machine leaves nothing out"));
        }

        @Test
        @DisplayName("an alias in the record is answered by its label, and a name the vocabulary lost by nothing")
        void recordNamesAreReadThroughTheVocabulary() {
            var alias = "old" + word();
            var evidence = dependency(word());
            var module = new ModuleKit("service", Set.of("java"), Map.of(alias, evidence, "gone" + word(), evidence));
            var vocabulary = VOCABULARY.withOperatorTechnologies(List.of(), Map.of(alias, "junit"));

            var labels = labeller(vocabulary, ALL_ECOSYSTEMS).label(scope(module, POM), List.of());

            assertAll("the technologies of a record of another vocabulary",
                    () -> assertEquals(Set.of("junit"), labels.on(KitAxis.TECHNOLOGY), "The alias reads as its label"),
                    () -> assertEquals(List.of(new LabelSource.Detected("service", evidence)),
                            sources(labels, KitAxis.TECHNOLOGY, "junit"), "The evidence stays with the label"));
        }

        @Test
        @DisplayName("the spelling and the order of the changed files change nothing")
        void spellingOfTheFilesChangesNothing() {
            assertEquals(derived(SERVICE, "service/README.md", PAGE),
                    derived(SERVICE, "./web/src/routes/+page.svelte", "service\\README.md"),
                    "Two spellings of the files give equal labels");
        }
    }

    @Nested
    @DisplayName("added by the role outline")
    class Added {

        @Test
        @DisplayName("a concern joins the derived labels with its reason and removes none")
        void addedConcernJoins() {
            var reason = word();
            var file = "service/src/main/java/" + word() + ".java";

            var labels = labeller().label(scope(SERVICE, POM, file),
                    List.of(new AddedLabel(KitAxis.CONCERN, "ui", reason)));

            assertAll("the java deliverable that renders a page",
                    () -> assertEquals(Set.of("ui"), labels.on(KitAxis.CONCERN), "The concern ui is a label"),
                    () -> assertEquals(List.of(new LabelSource.AddedByOutline(reason)),
                            sources(labels, KitAxis.CONCERN, "ui"), "The concern carries the role's reason"),
                    () -> assertTrue(labels.labels().containsAll(derived(SERVICE, file).labels()),
                            "Every derived label is still there"),
                    () -> assertTrue(labels.findings().isEmpty(), "An added concern needs no file"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = KitAxis.class, names = {"ECOSYSTEM", "ACTIVITY"})
        @DisplayName("an ecosystem or an activity cannot be added")
        void closedAxesCannotBeAdded(KitAxis axis) {
            var label = VOCABULARY.labels(axis).iterator().next();

            var refusal = assertThrows(IllegalArgumentException.class, () -> new AddedLabel(axis, label, "reason"),
                    "The role adds no label of a closed axis");

            assertTrue(refusal.getMessage().contains(axis.wire()), "The refusal names the closed axis");
        }

        @Test
        @DisplayName("a label without a reason is refused")
        void reasonIsRequired() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new AddedLabel(KitAxis.CONCERN, "ui", " "), "A blank reason must be refused");

            assertTrue(refusal.getMessage().contains("no reason"), "The refusal names the missing reason");
        }

        @Test
        @DisplayName("the choices are the concerns and the technologies of the module's ecosystems and general")
        void choicesAreThoseOfTheModule() {
            var choices = labeller().choices(SERVICE);
            var elsewhere = labeller(VOCABULARY, Set.of("docs")).choices(SERVICE);

            assertAll("the enums of the role's submission",
                    () -> assertEquals(VOCABULARY.concerns(), choices.concerns(), "Every concern may be added"),
                    () -> assertEquals(Set.of("java-cui", "junit", "lombok", "oci", "quarkus"), choices.technologies(),
                            "Java's and general's technologies are offered"),
                    () -> assertEquals(Set.of("oci"), elsewhere.technologies(),
                            "A machine without java offers none of java"));
        }

        @Test
        @DisplayName("a technology outside the module's ecosystems is refused, one inside is taken")
        void additionOutsideTheChoicesIsRefused() {
            var labeller = labeller();
            var scope = scope(SERVICE, POM, POM);
            var foreign = List.of(new AddedLabel(KitAxis.TECHNOLOGY, "react", word()));
            var onWrongAxis = List.of(new AddedLabel(KitAxis.CONCERN, "lombok", word()));

            var refusal = assertThrows(IllegalArgumentException.class, () -> labeller.label(scope, foreign),
                    "A javascript technology must be refused");

            assertAll("additions in a java module",
                    () -> assertTrue(refusal.getMessage().contains("react"), "The refusal names the technology"),
                    () -> assertThrows(IllegalArgumentException.class, () -> labeller.label(scope, onWrongAxis),
                            "A technology is refused as a concern"),
                    () -> assertTrue(labeller.label(scope, List.of(new AddedLabel(KitAxis.TECHNOLOGY, "lombok", "new")))
                            .on(KitAxis.TECHNOLOGY).contains("lombok"), "A java technology is taken"));
        }
    }

    @Nested
    @DisplayName("checked by the outline gate")
    class Introduced {

        private static List<AddedLabel> introduces(String technology) {
            return List.of(new AddedLabel(KitAxis.TECHNOLOGY, technology, word()));
        }

        @Test
        @DisplayName("an introduced technology without the build file or a file of its globs is a finding")
        void introductionNeedsAFile() {
            var source = "service/src/main/java/" + word() + ".java";
            var without = labeller().label(scope(SERVICE, POM, source), introduces("lombok"));
            var withPom = labeller().label(scope(SERVICE, POM, source, POM), introduces("lombok"));

            assertAll("lombok introduced into a java module",
                    () -> assertEquals(List.of(new KitFinding.IntroductionWithoutFile("D1", "lombok")),
                            without.findings(), "No file could introduce lombok"),
                    () -> assertTrue(without.on(KitAxis.TECHNOLOGY).contains("lombok"),
                            "The finding does not drop the label"),
                    () -> assertTrue(withPom.findings().isEmpty(), "The build file introduces lombok"),
                    () -> assertFalse(withPom.on(KitAxis.TECHNOLOGY).isEmpty(),
                            "The label is kept with the build file"));
        }

        @Test
        @DisplayName("a file of the technology's globs is enough, its parent's globs are not")
        void introductionByGlob() {
            var bare = new ModuleKit("web", Set.of("javascript"), Map.of());
            var style = "web/src/" + word() + ".css";
            var css = labeller(new PathClaim("web/src", "service")).label(scope(bare, POM, style), introduces("css"));
            var sveltekit = labeller().label(scope(bare, POM, PAGE), introduces("sveltekit"));

            assertAll("technologies introduced into a javascript module",
                    () -> assertTrue(css.findings().isEmpty(), "The style sheet introduces css"),
                    () -> assertEquals(Set.of("ui"), css.on(KitAxis.CONCERN), "The introduced css implies ui"),
                    () -> assertEquals(List.of(new KitFinding.IntroductionWithoutFile("D1", "sveltekit")),
                            sveltekit.findings(), "A svelte page does not show sveltekit"));
        }

        @Test
        @DisplayName("each introduced technology without a file is one finding, in the order of the names")
        void findingsAreDistinctAndOrdered() {
            var additions = List.of(new AddedLabel(KitAxis.TECHNOLOGY, "oci", word()),
                    new AddedLabel(KitAxis.TECHNOLOGY, "lombok", word()),
                    new AddedLabel(KitAxis.TECHNOLOGY, "oci", "again " + word()));

            var labels = labeller().label(scope(SERVICE, POM, "service/" + word() + ".java"), additions);

            assertEquals(List.of(new KitFinding.IntroductionWithoutFile("D1", "lombok"),
                            new KitFinding.IntroductionWithoutFile("D1", "oci")), labels.findings(),
                    "Two technologies give two ordered findings");
        }

        @Test
        @DisplayName("a build file is recognised in any spelling")
        void buildFileSpellingIsNormalized() {
            var labels = labeller().label(scope(SERVICE, "./service/pom.xml", POM), introduces("lombok"));

            assertTrue(labels.findings().isEmpty(), "The build file is found despite its spelling");
        }

        @Test
        @DisplayName("the parent of a detected technology is not introduced")
        void parentOfADetectedTechnologyIsNotIntroduced() {
            var child = "child" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(
                    List.of(technology(child, "java", "quarkus", List.of())), Map.of());
            var module = new ModuleKit("service", Set.of("java"), Map.of(child, dependency(word())));

            var labels = labeller(vocabulary, ALL_ECOSYSTEMS)
                    .label(scope(module, POM, "service/" + word() + ".java"), introduces("quarkus"));

            assertTrue(labels.findings().isEmpty(), "The detected child already holds its parent");
        }

        @Test
        @DisplayName("a technology the files already show is not introduced")
        void derivedTechnologyIsNotIntroduced() {
            var labels = labeller().label(scope(SERVICE, POM, "service/" + word() + ".java"), introduces("quarkus"));

            assertAll("quarkus added where it is detected",
                    () -> assertTrue(labels.findings().isEmpty(), "A detected technology needs no file"),
                    () -> assertEquals(2, sources(labels, KitAxis.TECHNOLOGY, "quarkus").size(),
                            "The evidence and the reason are both kept"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"css", "svelte", "sveltekit"})
        @DisplayName("a detected technology the changed files narrow out is not introduced and keeps the role's reason")
        void narrowedOutTechnologyIsNotIntroduced(String technology) {
            var module = new ModuleKit("web", Set.of("javascript"), Map.of("css", dependency(word()),
                    "sveltekit", dependency("@sveltejs/kit")));
            var bare = new ModuleKit("web", Set.of("javascript"), Map.of());
            var script = "web/src/lib/" + word() + ".ts";
            var additions = introduces(technology);

            var detected = labeller().label(scope(module, POM, script), additions);
            var undetected = labeller().label(scope(bare, POM, script), additions);

            assertAll("a script changed in a module that shows the technology",
                    () -> assertTrue(labeller().label(scope(module, POM, script), List.of())
                            .on(KitAxis.TECHNOLOGY).isEmpty(), "The script narrows every technology out"),
                    () -> assertTrue(detected.findings().isEmpty(), "A detected technology is not introduced"),
                    () -> assertEquals(List.of(new LabelSource.AddedByOutline(additions.getFirst().reason())),
                            sources(detected, KitAxis.TECHNOLOGY, technology), "The label keeps the role's reason"),
                    () -> assertEquals(List.of(new KitFinding.IntroductionWithoutFile("D1", technology)),
                            undetected.findings(), "An undetected technology needs a file"));
        }

        @Test
        @DisplayName("an alias in the module record holds its technology as well")
        void aliasInTheRecordHoldsItsTechnology() {
            var alias = "old" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(List.of(), Map.of(alias, "css"));
            var module = new ModuleKit("web", Set.of("javascript"), Map.of(alias, dependency(word())));

            var labels = labeller(vocabulary, ALL_ECOSYSTEMS)
                    .label(scope(module, POM, "web/" + word() + ".ts"), introduces("css"));

            assertTrue(labels.findings().isEmpty(), "The alias reads as the detected css");
        }

        @Test
        @DisplayName("the finding names the deliverable and the technology under its code")
        void findingNamesWhatIsMissing() {
            KitFinding finding = new KitFinding.IntroductionWithoutFile("D7", "lombok");

            assertAll("the finding of an introduction",
                    () -> assertEquals("introduced_technology_without_file", finding.code(),
                            "The code of the finding is closed"),
                    () -> assertEquals("D7", finding.deliverable(), "The finding is about its deliverable"),
                    () -> assertTrue(finding.message().contains("D7") && finding.message().contains("'lombok'"),
                            "The text names deliverable and technology"));
        }
    }
}
