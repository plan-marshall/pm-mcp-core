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

import static de.planmarshall.core.kit.KitSelectionFixtures.SERVICE;
import static de.planmarshall.core.kit.KitSelectionFixtures.WEB;
import static de.planmarshall.core.kit.KitSelectionFixtures.exampleItems;
import static de.planmarshall.core.kit.KitSelectionFixtures.item;
import static de.planmarshall.core.kit.KitSelectionFixtures.itemLabels;
import static de.planmarshall.core.kit.KitSelectionFixtures.labels;
import static de.planmarshall.core.kit.KitSelectionFixtures.resolver;
import static de.planmarshall.core.kit.KitSelectionFixtures.server;
import static de.planmarshall.core.kit.KitSelectionFixtures.skill;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.kit.KitFinding.ItemBytes;
import de.planmarshall.core.kit.KitFinding.KitAboveBound;

/**
 * The task kit bound and the dry-run (PM-SKILL-6). The bound of 131072 bytes is the contract value of Timeouts &
 * Budgets § Task Kit Bound; the byte counts of the fixtures are chosen to meet it exactly.
 */
@DisplayName("Task kit bound and dry-run")
class TaskKitBoundTest {

    private static final long BOUND = 131_072;

    private static final ItemLabels JAVA = itemLabels("java", Set.of(), Set.of(), Set.of());

    /** A rule of the given bytes, a reference of 72 index bytes and a tool of 1000 schema bytes. */
    private static TaskKit kitOf(long ruleBytes) {
        return resolver(List.of(
                skill(item("java-core", JAVA), ruleBytes, 5, false),
                skill(item("java-api", JAVA), 900_000, 72, true),
                server(item("lookup", JAVA), new BoundTool("find", null, 1000))))
                .resolve(new KitTask("TASK-003", labels(SERVICE, "service/A.java"), TaskActivity.REVIEW));
    }

    @Test
    @DisplayName("a kit at the bound passes, and one byte more is a finding that names the items and asks for a split")
    void boundIsInclusive() {
        var atBound = kitOf(130_000);
        var above = kitOf(130_001);

        var finding = TaskKitBound.check(above).orElseThrow();

        assertAll("a kit at the bound and one byte over it",
                () -> assertEquals(BOUND, atBound.countedBytes(), "Text, index and schema add up to the bound"),
                () -> assertEquals(Optional.empty(), TaskKitBound.check(atBound), "The bound itself is allowed"),
                () -> assertEquals(KitAboveBound.builder().deliverable("D1").taskId("TASK-003").bytes(BOUND + 1)
                        .bound(BOUND)
                        .items(List.of(new ItemBytes("java-core", 130_001), new ItemBytes("pm_up_lookup_find", 1000),
                                new ItemBytes("java-api", 72)))
                        .build(), finding, "The finding names every item, largest first"),
                () -> assertEquals("task_kit_above_bound", finding.code(), "The code of the finding is closed"),
                () -> assertEquals("The kit of the task TASK-003 holds 131073 bytes, above the bound of 131072: "
                        + "java-core (130001), pm_up_lookup_find (1000), java-api (72); split the deliverable D1",
                        finding.message(), "The text asks for the deliverable's split"),
                () -> assertEquals(3, above.selections().size(), "The kit above the bound is not cut"));
    }

    @Test
    @DisplayName("the dry-run gives each task's kit, their union with digests and the kits above the bound")
    void dryRunGivesKitsUnionAndFindings() {
        var items = exampleItems();
        items.add(skill(item("java-tome", itemLabels("java", Set.of(), Set.of(), Set.of("review"))), BOUND, 0, false));
        var resolver = resolver(items);
        var service = labels(SERVICE, "service/A.java");
        var page = labels(WEB, "web/src/routes/+page.svelte");
        var tasks = List.of(
                new KitTask("TASK-001", service, TaskActivity.MODULE_TESTING),
                new KitTask("TASK-002", service, TaskActivity.REVIEW),
                new KitTask("TASK-003", page, TaskActivity.INTEGRATION_TESTING),
                new KitTask("TASK-004", page, TaskActivity.VERIFICATION));

        var plan = resolver.dryRun(tasks);

        assertAll("the dry-run of four tasks",
                () -> assertEquals(tasks.stream().map(resolver::resolve).toList(), plan.tasks(),
                        "Every task has the kit it resolves to"),
                () -> assertEquals(List.of("browser", "testing-practices", "java-core", "java-security", "java-tome",
                                "junit-standards"), plan.items().stream().map(PlanKit.Item::id).toList(),
                        "The union holds each item once, in kit order"),
                () -> assertTrue(plan.items().stream().allMatch(item -> item.digest().equals("digest-of-" + item.id())),
                        "Every item carries its bound digest"),
                () -> assertEquals(Set.of("pm_up_browser_click", "pm_up_browser_read_page"),
                        plan.items().getFirst().tools(), "A server names the tools of the tasks"),
                () -> assertEquals(List.of("TASK-002"), plan.findings().stream()
                                .map(finding -> ((KitAboveBound) finding).taskId()).toList(),
                        "The one kit above the bound is a finding"));
    }

    @Test
    @DisplayName("the union names every tool of a server that any task of the plan gets")
    void unionJoinsTheToolsOfAllTasks() {
        var server = server(item("lookup", JAVA),
                new BoundTool("write", itemLabels(null, Set.of(), Set.of(), Set.of("implementation")), 1),
                new BoundTool("judge", itemLabels(null, Set.of(), Set.of(), Set.of("review")), 1));
        var labels = labels(SERVICE, "service/A.java");

        var plan = resolver(List.of(server)).dryRun(List.of(
                new KitTask("TASK-001", labels, TaskActivity.IMPLEMENTATION),
                new KitTask("TASK-002", labels, TaskActivity.REVIEW)));

        assertEquals(List.of(new PlanKit.Item("lookup", "digest-of-lookup",
                        Set.of("pm_up_lookup_write", "pm_up_lookup_judge"))), plan.items(),
                "The one server names the tools of both tasks");
    }

    @Test
    @DisplayName("two tasks of one id are refused")
    void taskIdsAreUnique() {
        var resolver = resolver(exampleItems());
        var task = new KitTask("TASK-001", labels(SERVICE, "service/A.java"), TaskActivity.REVIEW);
        var twice = List.of(task, task);

        var refusal = assertThrows(IllegalArgumentException.class, () -> resolver.dryRun(twice),
                "A repeated task id must be refused");

        assertTrue(refusal.getMessage().contains("TASK-001"), "The refusal names the repeated id");
    }
}
