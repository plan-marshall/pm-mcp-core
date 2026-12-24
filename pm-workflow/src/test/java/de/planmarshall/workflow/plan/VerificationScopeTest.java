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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.workflow.finalize.FootprintResolver;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The scope of the end-of-phase sweep ({@link VerificationScope}) over the realized footprint the real
 * {@link FootprintResolver} answers from a double of its git port: the claiming modules, the build-neutral
 * {@code no_module}, the whole-tree widening of a realized relocation a module claims, and the footprint that is not
 * measured.
 */
@EnableGeneratorController
@DisplayName("Verification scope of the realized footprint")
class VerificationScopeTest {

    private static final String HEAD = WorkflowGenerators.commitShas().next();
    private static final String BASE_REF = WorkflowGenerators.commitShas().next();
    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }

    private static FootprintResolver.Resolution resolved(DiffEntry... entries) {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase("main")).andReturn(Result.of(BASE_REF));
        expect(git.commitsBehind("main")).andReturn(Result.of(0));
        expect(git.diffNameStatus(BASE_REF)).andReturn(Result.of(List.of(entries)));
        expect(git.statusPorcelain()).andReturn(Result.of(""));
        expect(git.diffNumstat(BASE_REF)).andReturn(Result.of(""));
        replay(git);
        return FootprintResolver.resolve(git, null, "main", HEAD, AT);
    }

    private static BuildMapRouting routing(Map<String, BuildMapRouting.Route> routes) {
        BuildMapRouting routing = createMock(BuildMapRouting.class);
        routes.forEach((path, route) -> expect(routing.route(path)).andReturn(route).anyTimes());
        replay(routing);
        return routing;
    }

    @Test
    @DisplayName("scopes the modules that claim the realized paths")
    void scopesTheClaimingModules() {
        var core = "pm-core/src/main/java/" + name() + ".java";
        var workflow = "pm-workflow/src/main/java/" + name() + ".java";
        var footprint = resolved(new DiffEntry('M', core, null), new DiffEntry('A', workflow, null));

        var decision = VerificationScope.ofRealized(footprint, List.of(), routing(Map.of(
                core, new BuildMapRouting.Module("pm-core"),
                workflow, new BuildMapRouting.Module("pm-workflow"))));

        assertAll("The module scope",
                () -> assertEquals(VerificationScope.Kind.MODULES, decision.kind(), "The scope is the modules"),
                () -> assertEquals(List.of("pm-core", "pm-workflow"), decision.modules(),
                        "Both claiming modules are scoped"),
                () -> assertTrue(decision.widenedBy().isEmpty(), "No path widens the scope"),
                () -> assertFalse(decision.buildsNothing(), "A claimed change runs a build"));
    }

    @Test
    @DisplayName("classifies a path no module claims as no_module, which neither blocks nor widens")
    void classifiesNoModule() {
        var neutral = ".github/workflows/" + name() + ".yml";
        var footprint = resolved(new DiffEntry('M', neutral, null));

        var decision = VerificationScope.ofRealized(footprint, List.of(),
                routing(Map.of(neutral, new BuildMapRouting.NoModule())));

        assertAll("The build-neutral path",
                () -> assertEquals("no_module", VerificationScope.NO_MODULE, "The classification is no_module"),
                () -> assertEquals(VerificationScope.Kind.MODULES, decision.kind(), "The scope is not widened"),
                () -> assertEquals(List.of(neutral), decision.noModule(), "The path is listed as no_module"),
                () -> assertTrue(decision.modules().isEmpty(), "No module is scoped for the path"),
                () -> assertTrue(decision.buildsNothing(), "A build-neutral change builds nothing"));
    }

    @Test
    @DisplayName("widens to the whole tree for a realized rename a module claims")
    void renameWidens() {
        var from = "pm-core/src/main/java/" + name() + "Old.java";
        var to = "pm-core/src/main/java/" + name() + "New.java";
        var footprint = resolved(new DiffEntry('R', to, from));

        var decision = VerificationScope.ofRealized(footprint, List.of(), routing(Map.of(
                from, new BuildMapRouting.Module("pm-core"), to, new BuildMapRouting.Module("pm-core"))));

        assertAll("The rename",
                () -> assertEquals(VerificationScope.Kind.WHOLE_TREE, decision.kind(),
                        "A claimed rename widens to the whole tree"),
                () -> assertEquals(2, decision.widenedBy().size(), "Both sides of the rename are named"),
                () -> assertTrue(decision.widenedBy().containsAll(List.of(from, to)),
                        "The widening names the renamed paths"));
    }

    @Test
    @DisplayName("widens for a realized deletion a module claims and not for a build-neutral one")
    void deletionWidensOnlyWhenClaimed() {
        var deleted = "pm-core/src/main/java/" + name() + ".java";
        var neutral = ".github/" + name() + ".yml";
        var kept = "pm-core/src/main/java/" + name() + "Kept.java";
        var footprint = resolved(new DiffEntry('M', kept, null));
        var routes = Map.<String, BuildMapRouting.Route>of(deleted, new BuildMapRouting.Module("pm-core"),
                neutral, new BuildMapRouting.NoModule(), kept, new BuildMapRouting.Module("pm-core"));

        var claimed = VerificationScope.ofRealized(footprint, List.of(deleted), routing(routes));
        var buildNeutral = VerificationScope.ofRealized(footprint, List.of(neutral), routing(routes));

        assertAll("The deletion",
                () -> assertEquals(VerificationScope.Kind.WHOLE_TREE, claimed.kind(),
                        "A claimed deletion widens to the whole tree"),
                () -> assertEquals(List.of(deleted), claimed.widenedBy(), "The deleted path is named"),
                () -> assertEquals(VerificationScope.Kind.MODULES, buildNeutral.kind(),
                        "A build-neutral deletion widens nothing"),
                () -> assertEquals(List.of(neutral), buildNeutral.noModule(),
                        "The neutral deletion is listed as no_module"));
    }

    @Test
    @DisplayName("widens nothing for a path the outline declared as delete and the change only modified")
    void declaredDeleteWidensNothing() {
        // the scope takes the realized change alone: a declared intent of delete is no input of the function
        var declaredDelete = "pm-core/src/main/java/" + name() + ".java";
        var footprint = resolved(new DiffEntry('M', declaredDelete, null));

        var decision = VerificationScope.ofRealized(footprint, List.of(),
                routing(Map.of(declaredDelete, new BuildMapRouting.Module("pm-core"))));

        assertAll("The declared delete",
                () -> assertEquals(VerificationScope.Kind.MODULES, decision.kind(),
                        "A declared delete widens nothing"),
                () -> assertTrue(decision.widenedBy().isEmpty(), "No path is named as widening"));
    }

    @Test
    @DisplayName("answers indeterminate when the deleted paths are unknown, never an unwidened scope")
    void unknownDeletionsAreIndeterminate() {
        var kept = "pm-core/src/main/java/" + name() + ".java";
        var footprint = resolved(new DiffEntry('M', kept, null));

        var decision = VerificationScope.ofRealized(footprint, null, routing(Map.of()));

        assertAll("The unknown deletions",
                () -> assertEquals(VerificationScope.Kind.INDETERMINATE, decision.kind(),
                        "Unknown deletions decide no scope"),
                () -> assertTrue(decision.reason().contains("deleted paths"), "The reason names the deletions"));
    }

    @Test
    @DisplayName("names the kinds modules, whole_tree and indeterminate (the names are the contract)")
    void kindWireNames() {
        assertAll("The wire names",
                () -> assertEquals("modules", VerificationScope.Kind.MODULES.wireName(),
                        "The module scope is named modules"),
                () -> assertEquals("whole_tree", VerificationScope.Kind.WHOLE_TREE.wireName(),
                        "The widened scope is named whole_tree"),
                () -> assertEquals("indeterminate", VerificationScope.Kind.INDETERMINATE.wireName(),
                        "The unknown scope is named indeterminate"));
    }

    @Test
    @DisplayName("refuses a claiming module with a blank id")
    void refusesBlankModule() {
        assertThrows(IllegalArgumentException.class, () -> new BuildMapRouting.Module(" "),
                "A blank module id is refused");
    }

    @Test
    @DisplayName("lists a path no route claims and drops none")
    void listsUnclaimedPaths() {
        var unclaimed = name() + "/" + name() + ".txt";
        var footprint = resolved(new DiffEntry('A', unclaimed, null));

        var decision = VerificationScope.ofRealized(footprint, List.of(),
                routing(Map.of(unclaimed, new BuildMapRouting.Unclaimed())));

        assertAll("The path no route claims",
                () -> assertEquals(List.of(unclaimed), decision.unclaimed(), "The unclaimed path is listed"),
                () -> assertTrue(decision.leavesUnclaimed(), "The decision says a change is left unbuilt"),
                () -> assertFalse(decision.buildsNothing(), "An unclaimed path is no empty scope"));
    }

    @Test
    @DisplayName("refuses with the build map's reason and scopes no module")
    void refusedBuildMapScopesNothing() {
        var core = "pm-core/src/main/java/" + name() + ".java";
        var other = "pm-workflow/src/main/java/" + name() + ".java";
        var footprint = resolved(new DiffEntry('M', core, null), new DiffEntry('M', other, null));

        // build_map_invalid is the specification's refusal code
        var decision = VerificationScope.ofRealized(footprint, List.of(), routing(Map.of(
                core, new BuildMapRouting.Refused("build_map_invalid"),
                other, new BuildMapRouting.Refused("build_map_invalid"))));

        assertAll("The refused build map",
                () -> assertEquals(VerificationScope.Kind.REFUSED, decision.kind(), "The scope is refused"),
                () -> assertEquals("refused", decision.kind().wireName(), "The kind is recorded as refused"),
                () -> assertEquals("build_map_invalid", decision.reason(), "The reason is the map's"),
                () -> assertTrue(decision.modules().isEmpty(), "A refused map scopes no module"),
                () -> assertThrows(IllegalArgumentException.class, () -> new BuildMapRouting.Refused(" "),
                        "A blank refusal reason is refused"));
    }

    @Test
    @DisplayName("answers indeterminate for a footprint that is not measured and asks no route")
    void unmeasuredFootprintIsIndeterminate() {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase("main")).andReturn(Result.failed("git missing"));
        replay(git);
        var footprint = FootprintResolver.resolve(git, null, "main", HEAD, AT);

        var decision = VerificationScope.ofRealized(footprint, List.of(), routing(Map.of()));

        assertAll("The unmeasured footprint",
                () -> assertFalse(footprint.measured(), "The resolver did not measure the footprint"),
                () -> assertEquals(VerificationScope.Kind.INDETERMINATE, decision.kind(),
                        "The scope is indeterminate"),
                () -> assertFalse(decision.buildsNothing(), "An unknown change is no empty scope"),
                () -> assertTrue(decision.reason().contains("not measured"), "The reason names the footprint"));
    }
}
