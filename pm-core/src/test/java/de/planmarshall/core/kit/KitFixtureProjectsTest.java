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
import static de.planmarshall.core.kit.KitSelectionFixtures.exampleItems;
import static de.planmarshall.core.kit.KitSelectionFixtures.item;
import static de.planmarshall.core.kit.KitSelectionFixtures.itemLabels;
import static de.planmarshall.core.kit.KitSelectionFixtures.resolver;
import static de.planmarshall.core.kit.KitSelectionFixtures.server;
import static de.planmarshall.core.kit.KitSelectionFixtures.skill;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.PathClaim;

/**
 * The four fixture projects of Kits § Labels of the Shipped Skills over a synthetic catalogue (PM-SKILL-6): a Maven
 * module with Quarkus and JUnit, a SvelteKit module, an AsciiDoc tree, and a repository with all three yield per task
 * activity exactly the kits recorded in {@code recorded-kits.txt}. A change of a label that changes a kit fails here
 * until the recording changes with it. The modules state the evidence of their technologies; nothing is crawled.
 */
@DisplayName("Recorded kits of the fixture projects")
class KitFixtureProjectsTest {

    private static final String RECORDING = "/de/planmarshall/core/kit/recorded-kits.txt";

    /** One deliverable of a fixture project: the module it lies in and the files it changes. */
    private record Change(ModuleKit module, Set<String> files) {
    }

    /** A fixture project: the path claims of Axis D and one deliverable per module. */
    private record Project(String name, List<PathClaim> claims, List<Change> changes) {

        List<ModuleKit> modules() {
            return changes.stream().map(Change::module).toList();
        }
    }

    private static List<Project> projects() {
        var service = new Change(SERVICE, Set.of("service/src/main/java/Service.java"));
        var web = new Change(WEB, Set.of("web/src/routes/+page.svelte", "web/src/lib/page.ts"));
        var doc = new Change(DOC, Set.of("doc/guide.adoc"));
        var serviceWithReadme = new Change(SERVICE, Set.of("service/src/main/java/Service.java", "service/README.md"));
        return List.of(
                new Project("maven", List.of(), List.of(service)),
                new Project("sveltekit", List.of(), List.of(web)),
                new Project("asciidoc", List.of(), List.of(doc)),
                new Project("all", List.of(new PathClaim("web/src/routes", "web")),
                        List.of(serviceWithReadme, web, doc)));
    }

    /** The items of the example table with a universal rule, two technology items, a reference and a narrowed tool. */
    private static List<BoundItem> catalogue() {
        var items = new ArrayList<>(exampleItems());
        items.add(skill(item("house-rules", itemLabels("general", Set.of(), Set.of(), Set.of()))));
        items.add(skill(item("quarkus-standards", itemLabels("java", Set.of("quarkus"), Set.of(), Set.of()))));
        items.add(skill(item("sveltekit-api", itemLabels("javascript", Set.of("sveltekit"), Set.of(),
                Set.of("implementation"))), 900, 90, true));
        items.add(server(item("mavendocs", itemLabels("java", Set.of(), Set.of(), Set.of())),
                new BoundTool("lookup", null, 10),
                new BoundTool("test_report", itemLabels(null, Set.of("junit"), Set.of(), Set.of("module-testing")),
                        10)));
        return items;
    }

    private static List<String> kits(List<BoundItem> catalogue) {
        var resolver = resolver(catalogue);
        var lines = new ArrayList<String>();
        for (var project : projects()) {
            var labeller = new DeliverableLabeller(new FileAttributor(VOCABULARY, project.claims()), ALL_ECOSYSTEMS,
                    project.modules());
            for (var change : project.changes()) {
                var module = change.module();
                var labels = labeller.label(DeliverableScope.builder().deliverable(module.moduleId()).module(module)
                        .buildFiles(Set.of()).changedFiles(change.files()).build(), List.of());
                for (var activity : TaskActivity.values()) {
                    lines.add(line(project, resolver.resolve(new KitTask(activity.name(), labels, activity))));
                }
            }
        }
        return lines;
    }

    private static String line(Project project, TaskKit kit) {
        var references = kit.referenceUris();
        var skills = kit.skills().stream().map(selected -> references.contains(selected.skill().uri())
                ? selected.id() + "(index)"
                : selected.id()).toList();
        return "%s %s %s: skills %s tools %s".formatted(project.name(), kit.deliverable(), kit.taskId(), skills,
                kit.toolNames());
    }

    private static List<String> recorded() throws IOException {
        try (var stream = Objects.requireNonNull(KitFixtureProjectsTest.class.getResourceAsStream(RECORDING))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
        }
    }

    @Test
    @DisplayName("every task of the four projects gets exactly its recorded kit")
    void projectsYieldTheirRecordedKits() throws IOException {
        assertEquals(String.join("\n", recorded()), String.join("\n", kits(catalogue())),
                "A changed kit changes its recording in the same PR");
    }

    @Test
    @DisplayName("a changed label shows as a difference to the recording, in exactly the kits it changes")
    void changedLabelDiffersFromTheRecording() throws IOException {
        var changed = catalogue();
        changed.replaceAll(item -> "java-security".equals(item.item().id())
                ? skill(item("java-security", itemLabels("java", Set.of(), Set.of(), Set.of("implementation"))))
                : item);
        var recorded = recorded();
        var kits = kits(changed);

        var differing = new ArrayList<String>();
        for (var index = 0; index < recorded.size(); index++) {
            if (!recorded.get(index).equals(kits.get(index))) {
                differing.add(recorded.get(index).substring(0, recorded.get(index).indexOf(':')));
            }
        }

        assertAll("java-security without the activity review",
                () -> assertEquals(recorded.size(), kits.size(), "The compared tasks are the same ones"),
                () -> assertEquals(List.of("maven service REVIEW", "all service REVIEW"), differing,
                        "The kits of both java reviews differ"));
    }
}
