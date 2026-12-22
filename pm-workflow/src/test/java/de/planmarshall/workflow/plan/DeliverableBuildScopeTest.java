/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;

/**
 * The build scope of a deliverable ({@link DeliverableBuildScope}): derived from the changed paths of its change
 * entries over the build map, with the empty scope that builds nothing and ends {@code succeeded}.
 */
@EnableGeneratorController
@DisplayName("Per-deliverable build scope")
class DeliverableBuildScopeTest {

    private static String file(String module) {
        return module + "/src/main/java/" + Generators.letterStrings(4, 12).next() + ".java";
    }

    private static ChangeLedgerRecord row(Kind kind, String deliverable, List<String> paths) {
        return ChangeLedgerRecord.builder().kind(kind).worktreeSha("0".repeat(64))
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).changedPaths(paths)
                .commitSha("c".repeat(40)).changeOrigin(ChangeOrigin.PLAN_CHANGE).deliverableId(deliverable)
                .recordedAt(Instant.EPOCH).build();
    }

    private static BuildMapRouting routing(Map<String, BuildMapRouting.Route> routes) {
        BuildMapRouting routing = createMock(BuildMapRouting.class);
        routes.forEach((path, route) -> expect(routing.route(path)).andReturn(route).anyTimes());
        replay(routing);
        return routing;
    }

    @Test
    @DisplayName("scopes the module of the committed paths, whatever module the deliverable declared")
    void scopeFollowsTheChangeEntries() {
        var committed = file("pm-workflow");
        var other = file("pm-core");
        var ledger = List.of(row(Kind.CHANGE, "D1", List.of(committed)), row(Kind.CHANGE, "D2", List.of(other)));

        var scope = DeliverableBuildScope.of("D1", ledger, List.of(),
                routing(Map.of(committed, new BuildMapRouting.Module("pm-workflow"))));

        assertAll("The scope of the change entries",
                () -> assertEquals(List.of(committed), scope.changedPaths(),
                        "Only the deliverable's entries are read"),
                () -> assertEquals(List.of("pm-workflow"), scope.decision().modules(),
                        "The committed module is built"),
                () -> assertFalse(scope.buildsNothing(), "A claimed change runs the build"),
                () -> assertNull(scope.endState(), "The state ends with the build's fate"));
    }

    @Test
    @DisplayName("unites the paths of the chain-tail commit and a remediation commit")
    void unitesEveryChangeEntry() {
        var first = file("pm-core");
        var remediation = file("pm-workflow");
        var ledger = List.of(row(Kind.CHANGE, "D1", List.of(first)), row(Kind.CHANGE, "D1", List.of(remediation)),
                row(Kind.COMMIT, "D1", List.of(file("pm-runtime"))));

        var scope = DeliverableBuildScope.of("D1", ledger, List.of(), routing(Map.of(
                first, new BuildMapRouting.Module("pm-core"),
                remediation, new BuildMapRouting.Module("pm-workflow"))));

        assertEquals(List.of("pm-core", "pm-workflow"), scope.decision().modules(),
                "Both commits of the deliverable are scoped");
    }

    @Test
    @DisplayName("builds nothing and ends succeeded for a deliverable without a change entry")
    void readOnlyDeliverableBuildsNothing() {
        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D2", List.of(file("pm-core")))),
                List.of(), routing(Map.of()));

        assertAll("The read-only deliverable",
                () -> assertTrue(scope.buildsNothing(), "No change entry builds nothing"),
                () -> assertTrue(scope.changedPaths().isEmpty(), "The empty scope is recorded"),
                () -> assertEquals("succeeded", scope.endState(), "The state ends succeeded"));
    }

    @Test
    @DisplayName("builds nothing and ends succeeded when no module claims a changed path")
    void unclaimedChangeBuildsNothing() {
        var neutral = ".github/" + Generators.letterStrings(4, 12).next() + ".yml";

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(neutral))), List.of(),
                routing(Map.of(neutral, new BuildMapRouting.NoModule())));

        assertAll("The build-neutral deliverable",
                () -> assertTrue(scope.buildsNothing(), "A build-neutral change builds nothing"),
                () -> assertEquals(List.of(neutral), scope.decision().noModule(),
                        "The path is recorded as no_module"),
                () -> assertEquals(DeliverableBuildScope.SUCCEEDED, scope.endState(), "The state ends succeeded"));
    }

    @Test
    @DisplayName("widens to the whole tree for a relocated path of the deliverable's own commits only")
    void relocationOfTheDeliverableWidens() {
        var moved = file("pm-core");
        var foreign = file("pm-runtime");

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(moved))),
                List.of(moved, foreign), routing(Map.of(moved, new BuildMapRouting.Module("pm-core"))));

        assertAll("The relocation",
                () -> assertEquals(VerificationScope.Kind.WHOLE_TREE, scope.decision().kind(),
                        "The deliverable's relocation widens"),
                () -> assertEquals(List.of(moved), scope.decision().widenedBy(),
                        "Another deliverable's relocation is not read"));
    }
}
