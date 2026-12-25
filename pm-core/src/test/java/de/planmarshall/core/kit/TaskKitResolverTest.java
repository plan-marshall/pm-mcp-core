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

import static de.planmarshall.core.kit.KitSelectionFixtures.DOC;
import static de.planmarshall.core.kit.KitSelectionFixtures.SERVICE;
import static de.planmarshall.core.kit.KitSelectionFixtures.VOCABULARY;
import static de.planmarshall.core.kit.KitSelectionFixtures.WEB;
import static de.planmarshall.core.kit.KitSelectionFixtures.dependency;
import static de.planmarshall.core.kit.KitSelectionFixtures.exampleItems;
import static de.planmarshall.core.kit.KitSelectionFixtures.item;
import static de.planmarshall.core.kit.KitSelectionFixtures.itemLabels;
import static de.planmarshall.core.kit.KitSelectionFixtures.labeller;
import static de.planmarshall.core.kit.KitSelectionFixtures.labels;
import static de.planmarshall.core.kit.KitSelectionFixtures.resolver;
import static de.planmarshall.core.kit.KitSelectionFixtures.scope;
import static de.planmarshall.core.kit.KitSelectionFixtures.server;
import static de.planmarshall.core.kit.KitSelectionFixtures.skill;
import static de.planmarshall.core.kit.KitSelectionFixtures.skillIds;
import static de.planmarshall.core.kit.KitSelectionFixtures.technology;
import static de.planmarshall.core.kit.KitSelectionFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The kit of a task (PM-SKILL-6): the match of its closed labels against the plan's bound set, the order, the tools of a
 * server, and the explanation of every item. The rows, items and labels are the contract values of Kits § The Match
 * Rule.
 */
@EnableGeneratorController
@DisplayName("Kit of a task")
class TaskKitResolverTest {

    private static final String TASK_ID = "TASK-001";

    private static TaskKit kit(List<BoundItem> items, DeliverableLabels labels, TaskActivity activity) {
        return resolver(items).resolve(new KitTask(TASK_ID, labels, activity));
    }

    private static Stream<Arguments> exampleRows() {
        var page = "web/src/routes/+page.svelte";
        var source = "service/src/main/java/Service.java";
        var ui = labeller().label(scope(WEB, "web/package.json", "web/tests/page.spec.ts"),
                List.of(new AddedLabel(KitAxis.CONCERN, "ui", word())));
        return Stream.of(
                Arguments.of("implementation in the module web", labels(WEB, page), TaskActivity.IMPLEMENTATION,
                        new TaskLabels(Set.of("javascript"), Set.of("sveltekit", "svelte"), Set.of("ui"),
                                Set.of("implementation")),
                        List.of("accessibility", "svelte-standards"), List.of()),
                Arguments.of("integration test of the same page", ui, TaskActivity.INTEGRATION_TESTING,
                        new TaskLabels(Set.of("javascript"), Set.of(), Set.of("ui"), Set.of("integration-testing")),
                        List.of("testing-practices"), List.of("pm_up_browser_click", "pm_up_browser_read_page")),
                Arguments.of("module test in the module service", labels(SERVICE, source), TaskActivity.MODULE_TESTING,
                        new TaskLabels(Set.of("java"), Set.of("quarkus", "junit"), Set.of(), Set.of("module-testing")),
                        List.of("testing-practices", "java-core", "junit-standards"), List.of()),
                Arguments.of("review of that change", labels(SERVICE, source), TaskActivity.REVIEW,
                        new TaskLabels(Set.of("java"), Set.of("quarkus", "junit"), Set.of(), Set.of("review")),
                        List.of("java-core", "java-security"), List.of()),
                Arguments.of("implementation in service that also changes its README.md",
                        labels(SERVICE, source, "service/README.md"), TaskActivity.IMPLEMENTATION,
                        new TaskLabels(Set.of("java", "docs"), Set.of("quarkus", "junit", "markdown"), Set.of(),
                                Set.of("implementation")),
                        List.of("java-core", "java-security", "markdown-standards"), List.of()),
                Arguments.of("user guide in doc", labels(DOC, "doc/guide.adoc"), TaskActivity.DOCUMENTATION,
                        new TaskLabels(Set.of("docs"), Set.of("asciidoc"), Set.of(), Set.of("documentation")),
                        List.of("doc-writing", "asciidoc-standards"), List.of()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("exampleRows")
    @DisplayName("each example table row yields its closed labels and its kit in order")
    void exampleRowYieldsItsKit(String row, DeliverableLabels labels, TaskActivity activity, TaskLabels closed,
            List<String> skills, List<String> tools) {
        var kit = kit(exampleItems(), labels, activity);

        assertAll(row,
                () -> assertEquals(closed, kit.labels(), "The closed labels are those of the row"),
                () -> assertEquals(skills, skillIds(kit), "The skills are the row's, general first"),
                () -> assertEquals(tools, kit.toolNames(), "The tools are the row's upstream names"),
                () -> assertEquals(skills.stream().map(id -> "skill://pm/ext/" + id + "/SKILL.md").toList(),
                        kit.skillUris(), "The skills are recorded by their URIs"));
    }

    @Test
    @DisplayName("two runs, and a set and files in another order, give an equal kit")
    void selectionIsDeterministic() {
        var reversed = exampleItems().reversed();
        var labels = labels(SERVICE, "service/README.md", "service/A.java");
        var again = labels(SERVICE, "service/A.java", "service/README.md");

        var first = kit(exampleItems(), labels, TaskActivity.MODULE_TESTING);

        assertAll("the kit of one task",
                () -> assertEquals(4, first.skills().size(), "The compared kit is not an empty one"),
                () -> assertEquals(first, kit(exampleItems(), labels, TaskActivity.MODULE_TESTING),
                        "A second run gives an equal kit"),
                () -> assertEquals(first, kit(reversed, again, TaskActivity.MODULE_TESTING),
                        "The order of the input changes nothing"));
    }

    @Test
    @DisplayName("a verification gets no item, not even a universal one, which every other task gets")
    void verificationGetsNoItem() {
        var universal = skill(item("house-rules", itemLabels("general", Set.of(), Set.of(), Set.of())));
        var labels = labels(SERVICE, "service/README.md");

        var verification = kit(List.of(universal), labels, TaskActivity.VERIFICATION);
        var review = kit(List.of(universal), labels, TaskActivity.REVIEW);

        assertAll("a universal item in the bound set",
                () -> assertTrue(verification.selections().isEmpty(), "A verification has an empty kit"),
                () -> assertTrue(verification.labels().ecosystems().isEmpty(), "A verification takes no labels"),
                () -> assertEquals(List.of("house-rules"), skillIds(review), "Any other task has the universal item"));
    }

    @Test
    @DisplayName("a reference is named among the skills and marked for its section index only")
    void referenceIsMarked() {
        var labels = itemLabels("java", Set.of(), Set.of(), Set.of());
        var reference = skill(item("java-api", labels), 5000, 40, true);
        var followed = skill(item("java-core", labels), 700, 40, false);

        var kit = kit(List.of(reference, followed), labels(SERVICE, "service/A.java"), TaskActivity.REVIEW);

        assertAll("a kit of a rule and a reference",
                () -> assertEquals(List.of(reference.uri(), followed.uri()), kit.skillUris(),
                        "Both skills are in the kit"),
                () -> assertEquals(List.of(reference.uri()), kit.referenceUris(), "Only the reference is marked"),
                () -> assertEquals(740, kit.countedBytes(), "The reference counts by its index"));
    }

    @Nested
    @DisplayName("tools of a server")
    class Tools {

        private final DeliverableLabels page = labels(WEB, "web/src/routes/+page.svelte");

        private final ItemLabels ui = itemLabels("general", Set.of(), Set.of("ui"),
                Set.of("implementation", "review"));

        @Test
        @DisplayName("a tool has its server's labels and may narrow them on any axis")
        void toolNarrowsItsServer() {
            var browser = server(item("browser", ui),
                    new BoundTool("inherits", null, 1),
                    new BoundTool("unlabelled", itemLabels(null, Set.of(), Set.of(), Set.of()), 1),
                    new BoundTool("reviews", itemLabels(null, Set.of(), Set.of(), Set.of("review")), 1),
                    new BoundTool("svelte", itemLabels("javascript", Set.of("svelte"), Set.of(), Set.of()), 1),
                    new BoundTool("java", itemLabels("java", Set.of(), Set.of(), Set.of()), 1));

            assertAll("the tools of a browser server",
                    () -> assertEquals(
                            List.of("pm_up_browser_inherits", "pm_up_browser_svelte", "pm_up_browser_unlabelled"),
                            kit(List.of(browser), page, TaskActivity.IMPLEMENTATION).toolNames(),
                            "An implementation gets the tools that fit"),
                    () -> assertEquals(
                            List.of("pm_up_browser_inherits", "pm_up_browser_reviews", "pm_up_browser_svelte",
                                    "pm_up_browser_unlabelled"),
                            kit(List.of(browser), page, TaskActivity.REVIEW).toolNames(),
                            "A review gets the narrowed tool as well"));
        }

        @Test
        @DisplayName("a tool never widens its server")
        void toolNeverWidensItsServer() {
            var testing = new BoundTool("testing", itemLabels(null, Set.of(), Set.of(), Set.of("module-testing")), 1);
            var unlabelledServer = server(item("tracker", itemLabels(null, Set.of(), Set.of(), Set.of())), testing);

            assertAll("a tool with a label its server lacks",
                    () -> assertTrue(kit(List.of(server(item("browser", ui), testing)), page,
                            TaskActivity.MODULE_TESTING).tools().isEmpty(), "The server does not match a module test"),
                    () -> assertTrue(kit(List.of(unlabelledServer), page, TaskActivity.MODULE_TESTING).tools()
                            .isEmpty(), "An unlabelled server gives no tool"));
        }

        @Test
        @DisplayName("tools follow the order of their servers, general first, then their upstream name")
        void toolsAreOrderedByServer() {
            var specific = server(item("aserver", itemLabels("javascript", Set.of(), Set.of(), Set.of())),
                    new BoundTool("b", null, 1), new BoundTool("a", null, 1));
            var general = server(item("zserver", itemLabels("general", Set.of(), Set.of(), Set.of())),
                    new BoundTool("c", null, 1));

            assertEquals(List.of("pm_up_zserver_c", "pm_up_aserver_a", "pm_up_aserver_b"),
                    kit(List.of(specific, general), page, TaskActivity.REVIEW).toolNames(),
                    "The general server's tool comes first");
        }

        @Test
        @DisplayName("the explanation of a narrowed tool names the tool's label, else the server's")
        void explanationOfATool() {
            var tool = new BoundTool("inspect", itemLabels(null, Set.of("svelte"), Set.of(), Set.of("review")), 1);

            var selected = kit(List.of(server(item("browser", ui), tool)), page, TaskActivity.REVIEW).tools()
                    .getFirst();

            assertEquals(List.of("ecosystem:general", "technology:svelte", "concern:ui", "activity:review"),
                    selected.matches().stream().map(match -> match.axis().wire() + ":" + match.label()).toList(),
                    "Every axis names the label that matched");
        }
    }

    @Test
    @DisplayName("a tool labelled general is explained by the ecosystem of its server, which decided")
    void generalToolIsExplainedByItsServer() {
        var tool = new BoundTool("lookup", itemLabels("general", Set.of(), Set.of(), Set.of()), 1);
        var server = server(item("mavendocs", itemLabels("java", Set.of(), Set.of(), Set.of())), tool);

        var selected = kit(List.of(server), labels(SERVICE, "service/A.java"), TaskActivity.REVIEW).tools().getFirst();

        assertEquals(List.of("java"), selected.matches().stream().map(LabelMatch::label).toList(),
                "The match names the ecosystem of the server");
    }

    @Nested
    @DisplayName("explanation of an item")
    class Explanation {

        private static List<LabelMatch> explained(TaskKit kit, String id) {
            return kit.selections().stream().filter(selection -> selection.id().equals(id)).findFirst().orElseThrow()
                    .matches();
        }

        private static LabelMatch on(List<LabelMatch> matches, KitAxis axis) {
            return matches.stream().filter(match -> match.axis() == axis).findFirst().orElseThrow();
        }

        @Test
        @DisplayName("a wrongly detected technology is traced to its predicate and what it matched")
        void wrongDetectionIsTraced() {
            // The coordinate contains 'junit', so the rule holds on a module that has no JUnit test at all.
            var coordinate = "org.example:junit-report-viewer";
            var wrong = new ModuleKit("viewer", Set.of("java"), Map.of("junit", dependency(coordinate)));

            var kit = kit(exampleItems(), labels(wrong, "viewer/Viewer.java"), TaskActivity.MODULE_TESTING);

            assertEquals(List.of(new SourcedLabel(KitAxis.TECHNOLOGY, "junit",
                            new LabelSource.Detected("viewer", dependency(coordinate)))),
                    on(explained(kit, "junit-standards"), KitAxis.TECHNOLOGY).trace(),
                    "The match leads to the coordinate that caused it");
        }

        @Test
        @DisplayName("a label of a parent and an implied concern lead to the reason the child was added for")
        void parentAndConcernLeadToTheReason() {
            var reason = word();
            var module = new ModuleKit("web", Set.of("javascript"), Map.of("sveltekit", dependency("@sveltejs/kit")));
            var labels = labeller().label(scope(module, "web/package.json", "web/package.json"),
                    List.of(new AddedLabel(KitAxis.TECHNOLOGY, "sveltekit", reason)));
            var added = new SourcedLabel(KitAxis.TECHNOLOGY, "sveltekit",
                    new LabelSource.AddedByOutline(reason));
            var parent = new SourcedLabel(KitAxis.TECHNOLOGY, "svelte", new LabelSource.ParentOf("sveltekit"));

            var kit = kit(exampleItems(), labels, TaskActivity.IMPLEMENTATION);

            assertAll("the trace over a parent",
                    () -> assertEquals(List.of(parent, added),
                            on(explained(kit, "svelte-standards"), KitAxis.TECHNOLOGY).trace(),
                            "The parent leads to its child"),
                    () -> assertEquals(List.of(new SourcedLabel(KitAxis.CONCERN, "ui",
                                    new LabelSource.ImpliedBy("svelte")), parent, added),
                            on(explained(kit, "accessibility"), KitAxis.CONCERN).trace(),
                            "The concern leads to the technology"));
        }

        @Test
        @DisplayName("an implied concern leads over every parent to the evidence of the detected technology")
        void concernLeadsToTheEvidence() {
            var child = "child" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(
                    List.of(technology(child, "javascript", "sveltekit", List.of())), Map.of());
            var evidence = dependency(word());
            var page = "web/src/routes/+page.svelte";
            var module = new ModuleKit("web", Set.of("javascript"), Map.of(child, evidence));
            var labels = labeller(vocabulary, vocabulary.ecosystems())
                    .label(scope(module, "web/package.json", page), List.of());

            var kit = new TaskKitResolver(vocabulary, new BoundSet(exampleItems()))
                    .resolve(new KitTask(TASK_ID, labels, TaskActivity.IMPLEMENTATION));

            assertEquals(List.of(new LabelSource.ImpliedBy("svelte"), new LabelSource.ChangedFile(page),
                            new LabelSource.ParentOf("sveltekit"), new LabelSource.ParentOf(child),
                            new LabelSource.Detected("web", evidence)),
                    on(explained(kit, "accessibility"), KitAxis.CONCERN).trace().stream().map(SourcedLabel::source)
                            .toList(),
                    "The trace ends at the evidence of the module");
        }

        @Test
        @DisplayName("labels given by an alias are traced like the labels they stand for")
        void aliasIsTraced() {
            var alias = "old" + word();
            var vocabulary = VOCABULARY.withOperatorTechnologies(List.of(), Map.of(alias, "svelte"));
            var detected = new LabelSource.Detected("web", dependency(word()));
            var labels = DeliverableLabels.builder().deliverable("D1").leftOutEcosystems(Set.of()).findings(List.of())
                    .labels(List.of(
                            new SourcedLabel(KitAxis.ECOSYSTEM, "javascript", new LabelSource.ModuleRecord("web")),
                            new SourcedLabel(KitAxis.TECHNOLOGY, alias, detected),
                            new SourcedLabel(KitAxis.CONCERN, "ui", new LabelSource.ImpliedBy(alias))))
                    .build();

            var kit = new TaskKitResolver(vocabulary, new BoundSet(exampleItems()))
                    .resolve(new KitTask(TASK_ID, labels, TaskActivity.IMPLEMENTATION));

            var evidence = new SourcedLabel(KitAxis.TECHNOLOGY, "svelte", detected);
            assertAll("the traces of an alias",
                    () -> assertEquals(List.of(evidence),
                            on(explained(kit, "svelte-standards"), KitAxis.TECHNOLOGY).trace(),
                            "The match leads to the evidence of the alias"),
                    () -> assertEquals(List.of(new SourcedLabel(KitAxis.CONCERN, "ui",
                                    new LabelSource.ImpliedBy("svelte")), evidence),
                            on(explained(kit, "accessibility"), KitAxis.CONCERN).trace(),
                            "The concern leads over the alias to it"));
        }

        @Test
        @DisplayName("every axis an item names a label of is explained, the others are not")
        void everyNamedAxisIsExplained() {
            var kit = kit(exampleItems(), labels(SERVICE, "service/A.java"), TaskActivity.MODULE_TESTING);

            assertAll("the explanation of three layers",
                    () -> assertEquals(List.of(
                                    new LabelMatch(KitAxis.ECOSYSTEM, "general", List.of(new SourcedLabel(KitAxis.ECOSYSTEM,
                                            "general", new LabelSource.EveryTask()))),
                                    new LabelMatch(KitAxis.ACTIVITY, "module-testing", List.of(new SourcedLabel(
                                            KitAxis.ACTIVITY, "module-testing",
                                            new LabelSource.TaskWork(TaskActivity.MODULE_TESTING))))),
                            explained(kit, "testing-practices"), "General passes and the activity matches"),
                    () -> assertEquals(List.of(new LabelMatch(KitAxis.ECOSYSTEM, "java", List.of(new SourcedLabel(
                                    KitAxis.ECOSYSTEM, "java", new LabelSource.ModuleRecord("service"))))),
                            explained(kit, "java-core"), "An ecosystem item names its one axis"),
                    () -> assertEquals(List.of(KitAxis.ECOSYSTEM, KitAxis.TECHNOLOGY, KitAxis.ACTIVITY),
                            explained(kit, "junit-standards").stream().map(LabelMatch::axis).toList(),
                            "A technology item names three axes"));
        }
    }

    private static <T> T anyOf(Collection<T> choices) {
        return List.copyOf(choices).get(Generators.integers(0, choices.size() - 1).next());
    }

    /** No label or one, so that a random item matches often enough for the property to say something. */
    private static Set<String> atMostOneOf(Collection<String> choices) {
        return choices.isEmpty() || Generators.integers(0, 1).next() == 0 ? Set.of() : Set.of(anyOf(choices));
    }

    private static BoundItem randomItem(int number) {
        var ecosystem = anyOf(VOCABULARY.ecosystems());
        var labels = itemLabels(ecosystem, atMostOneOf(VOCABULARY.technologiesOfEcosystem(ecosystem)),
                atMostOneOf(VOCABULARY.concerns()), atMostOneOf(VOCABULARY.activities()));
        var item = KitItem.builder().id("i" + number + word()).labels(labels)
                .provides("practice:p" + Generators.integers(1, 12).next()).build();
        return number % 2 == 0 ? skill(item) : server(item, new BoundTool(word(), null, 1));
    }

    private static Optional<BoundSet> boundSet(List<BoundItem> items) {
        try {
            return Optional.of(new BoundSet(items));
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    @Test
    @DisplayName("a random set is refused, or gives no task an item of another ecosystem or two items of one job")
    void randomSetsKeepTheRules() {
        var offending = new ArrayList<String>();
        var refused = 0;
        var selected = 0;
        for (var round = 0; round < 200; round++) {
            var bound = boundSet(IntStream.range(0, 5).mapToObj(TaskKitResolverTest::randomItem).toList());
            if (bound.isEmpty()) {
                refused++;
            } else {
                var kit = new TaskKitResolver(VOCABULARY, bound.get()).resolve(
                        new KitTask(TASK_ID, labels(SERVICE, "service/README.md"), TaskActivity.REVIEW));
                var jobs = new HashSet<String>();
                for (var item : Stream.concat(kit.skills().stream().map(skill -> skill.skill().item()),
                        kit.tools().stream().map(tool -> tool.server().item())).toList()) {
                    selected++;
                    if (!Set.of("general", "java", "docs").contains(item.labels().ecosystem())
                            || !jobs.add(item.provides())) {
                        offending.add(item.id());
                    }
                }
            }
        }

        assertEquals(List.of(), offending, "No kit breaks the ecosystem or the job rule");
        assertTrue(selected > 0, "The random sets give at least one item");
        assertTrue(refused > 0, "At least one random set holds two rivals");
    }
}
