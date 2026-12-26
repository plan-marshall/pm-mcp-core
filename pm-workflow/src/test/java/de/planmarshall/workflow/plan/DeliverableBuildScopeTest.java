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


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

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
        return ChangeLedgerRecord.builder().kind(kind).worktreeSha(Generators.strings("0123456789abcdef", 64, 64).next())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).changedPaths(paths)
                .commitSha(WorkflowGenerators.commitShas().next()).changeOrigin(ChangeOrigin.PLAN_CHANGE).deliverableId(deliverable)
                .recordedAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next())).build();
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

        var scope = DeliverableBuildScope.of("D1", ledger, List.of(), null,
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

        var scope = DeliverableBuildScope.of("D1", ledger, List.of(), null, routing(Map.of(
                first, new BuildMapRouting.Module("pm-core"),
                remediation, new BuildMapRouting.Module("pm-workflow"))));

        assertEquals(List.of("pm-core", "pm-workflow"), scope.decision().modules(),
                "Both commits of the deliverable are scoped");
    }

    @Test
    @DisplayName("builds nothing and ends succeeded for a deliverable without a change entry")
    void readOnlyDeliverableBuildsNothing() {
        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D2", List.of(file("pm-core")))),
                List.of(), null, routing(Map.of()));

        assertAll("The read-only deliverable",
                () -> assertTrue(scope.buildsNothing(), "No change entry builds nothing"),
                () -> assertTrue(scope.changedPaths().isEmpty(), "The empty scope is recorded"),
                () -> assertEquals("succeeded", scope.endState(), "The state ends succeeded"));
    }

    @Test
    @DisplayName("builds nothing and ends succeeded when no module claims a changed path")
    void unclaimedChangeBuildsNothing() {
        var neutral = ".github/" + Generators.letterStrings(4, 12).next() + ".yml";

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(neutral))), List.of(), null,
                routing(Map.of(neutral, new BuildMapRouting.NoModule())));

        assertAll("The build-neutral deliverable",
                () -> assertTrue(scope.buildsNothing(), "A build-neutral change builds nothing"),
                () -> assertEquals(List.of(neutral), scope.decision().noModule(),
                        "The path is recorded as no_module"),
                () -> assertEquals(DeliverableBuildScope.SUCCEEDED, scope.endState(), "The state ends succeeded"));
    }

    @Test
    @DisplayName("does not end succeeded for a deliverable whose only changed path no route claims")
    void unclaimedPathNeverEndsSucceeded() {
        var stray = Generators.letterStrings(4, 12).next() + "/" + Generators.letterStrings(4, 12).next() + ".bin";

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(stray))), List.of(), null,
                routing(Map.of(stray, new BuildMapRouting.Unclaimed())));

        assertAll("The change nobody can build",
                () -> assertEquals("indeterminate", scope.endState(), "An unclaimed path ends indeterminate"),
                () -> assertFalse(scope.buildsNothing(), "An unclaimed path is no empty scope"),
                () -> assertEquals(List.of(stray), scope.decision().unclaimed(), "The unclaimed path is named"),
                () -> assertTrue(scope.decision().reason().contains(stray), "The reason names the path as well"));
    }

    @Test
    @DisplayName("builds the claimed module and still names the path no route claims")
    void claimedAndUnclaimedPathBuildsAndNames() {
        var claimed = file("pm-core");
        var stray = Generators.letterStrings(4, 12).next() + "/" + Generators.letterStrings(4, 12).next() + ".bin";

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(claimed, stray))),
                List.of(), null, routing(Map.of(claimed, new BuildMapRouting.Module("pm-core"),
                stray, new BuildMapRouting.Unclaimed())));

        assertAll("The mixed change",
                () -> assertEquals(List.of("pm-core"), scope.decision().modules(), "The claimed module is built"),
                () -> assertEquals(List.of(stray), scope.decision().unclaimed(), "The unclaimed path is named"),
                () -> assertEquals("indeterminate", scope.endState(), "The state cannot end succeeded"));
    }

    @Test
    @DisplayName("widens to the whole tree for a path a route claims and no module owns")
    void claimedPathWithoutModuleWidens() {
        var unowned = Generators.letterStrings(4, 12).next() + "/pom.xml";

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(unowned))), List.of(), null,
                routing(Map.of(unowned, new BuildMapRouting.Unowned())));

        assertAll("The claimed path without a module",
                () -> assertEquals(VerificationScope.Kind.WHOLE_TREE, scope.decision().kind(),
                        "A path no module owns widens the scope"),
                () -> assertEquals(List.of(unowned), scope.decision().widenedBy(), "The widening path is named"),
                () -> assertTrue(scope.runsBuild(), "The whole tree is built"),
                () -> assertNull(scope.endState(), "The state ends with the build's fate"));
    }

    @Test
    @DisplayName("refuses with the reason build_map_unseeded, the specification's code, for an unseeded build map")
    void unseededBuildMapIsARefusal() {
        var changed = file("pm-core");

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(changed))), List.of(), null,
                routing(Map.of(changed, new BuildMapRouting.Refused("build_map_unseeded"))));

        assertAll("The unseeded build map",
                () -> assertEquals(VerificationScope.Kind.REFUSED, scope.decision().kind(),
                        "An unseeded map is a refusal, no route"),
                () -> assertEquals("build_map_unseeded", scope.decision().reason(), "The refusal names its reason"),
                () -> assertEquals(DeliverableBuildScope.REFUSED, scope.endState(), "The state ends refused"),
                () -> assertFalse(scope.buildsNothing(), "A refusal is no empty scope"),
                () -> assertFalse(scope.runsBuild(), "A refused map scopes no build"));
    }

    @Test
    @DisplayName("ends indeterminate when the deleted and renamed paths are unknown")
    void unknownRelocationsAreIndeterminate() {
        var changed = file("pm-core");

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(changed))), null, null,
                routing(Map.of(changed, new BuildMapRouting.Module("pm-core"))));

        assertAll("The unknown relocations",
                () -> assertEquals(VerificationScope.Kind.INDETERMINATE, scope.decision().kind(),
                        "Unknown deletions decide no scope"),
                () -> assertEquals(DeliverableBuildScope.INDETERMINATE, scope.endState(),
                        "The state ends indeterminate"),
                () -> assertFalse(scope.runsBuild(), "No build is scoped without the deletions"));
    }

    @Test
    @DisplayName("ends succeeded without a change entry, also when the relocations are unknown")
    void noChangeEntryNeedsNoRelocations() {
        var scope = DeliverableBuildScope.of("D1", List.of(), null, null, routing(Map.of()));

        assertEquals(DeliverableBuildScope.SUCCEEDED, scope.endState(), "No changed path ends succeeded");
    }

    @Test
    @DisplayName("widens to the whole tree for a rename whose old side the change rows do not name")
    void relocationOfTheDeliverableWidens() {
        var renamedTo = file("pm-core");
        var renamedFrom = file("pm-runtime");

        var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(renamedTo))),
                List.of(renamedFrom), null, routing(Map.of(renamedTo, new BuildMapRouting.Module("pm-core"),
                renamedFrom, new BuildMapRouting.Module("pm-runtime"))));

        assertAll("The relocation",
                () -> assertEquals(VerificationScope.Kind.WHOLE_TREE, scope.decision().kind(),
                        "The deliverable's relocation widens"),
                () -> assertEquals(List.of(renamedFrom), scope.decision().widenedBy(),
                        "The old side of the rename is named"),
                () -> assertEquals(List.of("pm-core", "pm-runtime"), scope.decision().modules(),
                        "Both sides' modules hold the change"));
    }

    @Test
    @DisplayName("reads no relocated path for a deliverable without a change entry")
    void relocationWithoutChangeEntryIsNotRead() {
        var scope = DeliverableBuildScope.of("D1", List.of(), List.of(file("pm-core")), null, routing(Map.of()));

        assertTrue(scope.buildsNothing(), "No change entry builds nothing at all");
    }

    private static String stray() {
        return Generators.letterStrings(4, 12).next() + "/" + Generators.letterStrings(4, 12).next() + ".bin";
    }

    @Nested
    @DisplayName("an unclaimed path is judged by the tree at HEAD")
    class UnclaimedPathAtHead {

        private final String claimed = file("pm-core");

        private final String stray = stray();

        /** The chain-tail commit brought the stray file, the remediation commit deleted it. */
        private DeliverableBuildScope.Scope scope(@Nullable List<String> differing) {
            var ledger = List.of(row(Kind.CHANGE, "D1", List.of(claimed, stray)),
                    row(Kind.CHANGE, "D1", List.of(stray)));
            return DeliverableBuildScope.of("D1", ledger, List.of(stray), differing, routing(Map.of(
                    claimed, new BuildMapRouting.Module("pm-core"), stray, new BuildMapRouting.Unclaimed())));
        }

        @Test
        @DisplayName("a path the remediation deleted again leaves the build of the modules and its end")
        void deletedStrayPathHoldsNothing() {
            var scope = scope(List.of(claimed));

            assertAll("The stray path that is gone",
                    () -> assertEquals(List.of("pm-core"), scope.decision().modules(), "The claimed module is built"),
                    () -> assertEquals(VerificationScope.Kind.MODULES, scope.decision().kind(),
                            "A deleted unclaimed path widens nothing"),
                    () -> assertTrue(scope.decision().unclaimed().isEmpty(), "No unclaimed path is left"),
                    () -> assertNull(scope.endState(), "The state ends with the build's fate"),
                    () -> assertEquals(List.of(claimed, stray).stream().sorted().toList(), scope.changedPaths(),
                            "The change entries stay recorded"),
                    () -> assertTrue(scope.decision().reason().contains(stray), "The reason names the dropped path"));
        }

        @Test
        @DisplayName("a path that still differs from the base ends indeterminate (control)")
        void remainingStrayPathEndsIndeterminate() {
            var scope = scope(List.of(claimed, stray));

            assertAll("The stray path that is still there",
                    () -> assertEquals(List.of(stray), scope.decision().unclaimed(), "The unclaimed path is named"),
                    () -> assertEquals("indeterminate", scope.endState(), "The state cannot end succeeded"));
        }

        @Test
        @DisplayName("a tree the caller cannot read counts every path (control)")
        void unreadableTreeCountsEveryPath() {
            var scope = scope(null);

            assertAll("The tree that cannot be read",
                    () -> assertEquals(List.of(stray), scope.decision().unclaimed(), "The unclaimed path counts"),
                    () -> assertEquals("indeterminate", scope.endState(), "The state cannot end succeeded"));
        }

        @Test
        @DisplayName("a deliverable whose only path is gone again builds nothing and ends succeeded")
        void nothingLeftBuildsNothing() {
            var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(stray))),
                    List.of(stray), List.of(), routing(Map.of(stray, new BuildMapRouting.Unclaimed())));

            assertAll("The change that was taken back",
                    () -> assertTrue(scope.buildsNothing(), "Nothing is left to build"),
                    () -> assertEquals("succeeded", scope.endState(), "The state ends succeeded"));
        }

        @Test
        @DisplayName("a claimed path that is gone again still widens to the whole tree (control)")
        void deletedClaimedPathStillWidens() {
            var scope = DeliverableBuildScope.of("D1", List.of(row(Kind.CHANGE, "D1", List.of(claimed))),
                    List.of(claimed), List.of(), routing(Map.of(claimed, new BuildMapRouting.Module("pm-core"))));

            assertEquals(VerificationScope.Kind.WHOLE_TREE, scope.decision().kind(),
                    "The deletion of a claimed path widens");
        }
    }
}
