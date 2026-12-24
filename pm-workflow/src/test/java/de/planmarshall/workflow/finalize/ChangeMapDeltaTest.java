/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static de.planmarshall.workflow.finalize.ChangeMapFixtures.module;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.npm;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.tree;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.treeNotReading;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.discovery.DiscoveryDiagnostic;
import de.planmarshall.core.discovery.ModuleCrawl;
import de.planmarshall.core.discovery.ModuleCrawl.TwoTrees;
import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.core.store.SanityTeamFiles.DependenciesReading;
import de.planmarshall.workflow.finalize.ChangeMapDelta.Coordinate;
import de.planmarshall.workflow.finalize.ChangeMapDelta.FailedDescriptor;
import de.planmarshall.workflow.finalize.ChangeMapDelta.Replaced;
import de.planmarshall.workflow.finalize.ChangeMapDelta.ThirdParty;
import de.planmarshall.workflow.sanity.SanityRun;

/**
 * The delta of the change map states the modules and edges the head adds to and removes from the base and the
 * third-party coordinates the build replaces (PM-WF-30). A parse failure on one side would show a module as removed,
 * and a listing that could not be read would read as no new dependency; both are named and make the map partial
 * instead. The module ids and coordinates are the fixture of each test and the contract of its assertions; the
 * offline listing is an EasyMock double of the sanity check's port.
 */
@EnableGeneratorController
@DisplayName("Delta of the change map")
class ChangeMapDeltaTest {

    private static final DependenciesReading EMPTY_BASELINE = new DependenciesReading.Present(
            SanityTeamFiles.Dependencies.empty());
    private static final ThirdParty NO_THIRD_PARTY = new ThirdParty(List.of(), List.of(), null, null);

    private static SanityRun.DependencyListing listing(SanityRun.Listing answer) {
        SanityRun.DependencyListing port = createMock(SanityRun.DependencyListing.class);
        expect(port.list()).andReturn(answer);
        replay(port);
        return port;
    }

    private static SanityRun.ListedCoordinate listed(String group, String artifact, String version, String scope) {
        return SanityRun.ListedCoordinate.builder().group(group).artifact(artifact).version(version).scope(scope)
                .plugin(false).build();
    }

    private static SanityTeamFiles.Coordinate accepted(String group, String artifact, String version, String scope) {
        return SanityTeamFiles.Coordinate.builder().group(group).artifact(artifact).version(version).scope(scope)
                .build();
    }

    private static ThirdParty thirdParty(List<SanityRun.ListedCoordinate> resolved,
            List<SanityTeamFiles.Coordinate> baseline) {
        return ThirdParty.read(listing(new SanityRun.Listing(
                List.of(new SanityRun.ModuleListing("app", resolved)), null)),
                new DependenciesReading.Present(new SanityTeamFiles.Dependencies(Map.of("app", baseline))));
    }

    @Nested
    @DisplayName("Modules, edges and coordinates")
    class Changes {

        @Test
        @DisplayName("states an added module, a removed edge and a replaced coordinate")
        void statesTheFixtureDelta() {
            var base = tree(List.of(npm("app"), npm("lib"), npm("util"), npm("legacy")),
                    List.of(new ModuleEdge("app", "lib"), new ModuleEdge("lib", "util")));
            var head = tree(List.of(npm("app"), npm("lib"), npm("util"), npm("fresh")),
                    List.of(new ModuleEdge("app", "lib"), new ModuleEdge("app", "fresh")));
            var thirdParty = thirdParty(List.of(listed("org.a", "x", "2.0", "compile")),
                    List.of(accepted("org.a", "x", "1.0", "compile")));

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), thirdParty);

            assertAll(
                    () -> assertEquals(List.of("fresh"), delta.modulesAdded(), "The added module should be named"),
                    () -> assertEquals(List.of("legacy"), delta.modulesRemoved(),
                            "The removed module should be named"),
                    () -> assertEquals(List.of(new ModuleEdge("app", "fresh")), delta.edgesAdded(),
                            "The added edge should be named"),
                    () -> assertEquals(List.of(new ModuleEdge("lib", "util")), delta.edgesRemoved(),
                            "The removed edge should be named"),
                    () -> assertEquals(List.of(new Replaced("app", "compile", "org.a:x:1.0", "org.a:x:2.0")),
                            delta.replaced(), "The changed version is a replaced pair"),
                    () -> assertTrue(delta.thirdPartyAdded().isEmpty(), "A paired coordinate is not added"),
                    () -> assertTrue(delta.thirdPartyRemoved().isEmpty(), "A paired coordinate is not removed"),
                    () -> assertEquals(List.of(new ModuleEdge("app", "fresh"), new ModuleEdge("app", "lib")),
                            delta.headEdges(), "The head edges are carried in order"),
                    () -> assertEquals(Optional.empty(), delta.partialCause(), "A clean delta is not partial"));
        }

        @Test
        @DisplayName("pairs the one removed with the one added coordinate of a module and scope")
        void pairsTheOneRemainingCoordinate() {
            var thirdParty = thirdParty(
                    List.of(listed("org.new", "json", "1.0", "compile"), listed("org.t", "junit", "5", "test")),
                    List.of(accepted("org.old", "json", "3.2", "compile")));

            var delta = ChangeMapDelta.withoutTrees(thirdParty);

            assertAll(
                    () -> assertEquals(List.of(new Replaced("app", "compile", "org.old:json:3.2",
                            "org.new:json:1.0")), delta.replaced(), "The one pair of the scope is replaced"),
                    () -> assertEquals(List.of(new Coordinate("app", "org.t", "junit", "5", "test")),
                            delta.thirdPartyAdded(), "Another scope's coordinate stays added"),
                    () -> assertTrue(delta.thirdPartyRemoved().isEmpty(), "The paired coordinate left the list"));
        }

        @Test
        @DisplayName("pairs no coordinate where the records do not say which replaced which")
        void pairsNothingAmbiguous() {
            var thirdParty = thirdParty(
                    List.of(listed("org.n", "one", "1", "compile"), listed("org.n", "two", "1", "compile")),
                    List.of(accepted("org.o", "one", "1", "compile"), accepted("org.o", "two", "1", "compile")));

            var delta = ChangeMapDelta.withoutTrees(thirdParty);

            assertAll(
                    () -> assertTrue(delta.replaced().isEmpty(), "Two and two are no certain pairs"),
                    () -> assertEquals(2, delta.thirdPartyAdded().size(), "Both added coordinates should stay"),
                    () -> assertEquals(2, delta.thirdPartyRemoved().size(),
                            "Both removed coordinates should stay"));
        }

        @Test
        @DisplayName("pairs no version where two of one group and artifact stand on a side")
        void pairsNoAmbiguousVersion() {
            var thirdParty = thirdParty(
                    List.of(listed("org.a", "x", "3", "compile"), listed("org.a", "x", "4", "compile")),
                    List.of(accepted("org.a", "x", "1", "compile"), accepted("org.a", "x", "2", "compile")));

            var delta = ChangeMapDelta.withoutTrees(thirdParty);

            assertAll(
                    () -> assertTrue(delta.replaced().isEmpty(), "Two versions each are no certain pair"),
                    () -> assertEquals(2, delta.thirdPartyAdded().size(), "Both added versions should stay"),
                    () -> assertEquals(2, delta.thirdPartyRemoved().size(), "Both removed versions should stay"));
        }

        @Test
        @DisplayName("states an unchanged build as no third-party change")
        void statesNoThirdPartyChange() {
            var thirdParty = thirdParty(List.of(listed("org.a", "x", "1.0", "")),
                    List.of(accepted("org.a", "x", "1.0", "")));

            assertEquals(NO_THIRD_PARTY, thirdParty, "An accepted coordinate is no change");
        }
    }

    @Nested
    @DisplayName("Modules matched by their path")
    class ByPath {

        @Test
        @DisplayName("reports only the new module as added when it takes the id of a module of the same name")
        void reportsOnlyTheNewModuleOfOneName() {
            var base = tree(List.of(npm("app"), module("core", "b/core", "npm")),
                    List.of(new ModuleEdge("app", "core")));
            var head = tree(List.of(npm("app"), module("core", "a/core", "npm"),
                            module("core-1f2e3d", "b/core", "npm")),
                    List.of(new ModuleEdge("app", "core-1f2e3d")));

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertEquals(List.of("core"), delta.modulesAdded(), "Only a/core is added, by its head id"),
                    () -> assertTrue(delta.modulesRemoved().isEmpty(), "b/core is still there and not removed"),
                    () -> assertTrue(delta.edgesAdded().isEmpty(), "The edge to b/core is the same edge"),
                    () -> assertTrue(delta.edgesRemoved().isEmpty(), "No edge is removed by the changed id"));
        }

        @Test
        @DisplayName("shows a removed module and its edge with the id of the base and the rest with the head's")
        void showsARemovedModuleWithTheBaseId() {
            var base = tree(List.of(module("app-old", "app", "npm"), module("legacy", "a/legacy", "npm"),
                            module("core-9a8b7c", "b/core", "npm")),
                    List.of(new ModuleEdge("app-old", "legacy"), new ModuleEdge("app-old", "core-9a8b7c")));
            var head = tree(List.of(module("app", "app", "npm"), module("core", "b/core", "npm")),
                    List.of(new ModuleEdge("app", "core")));

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertEquals(List.of("legacy"), delta.modulesRemoved(),
                            "The removed module carries its base id"),
                    () -> assertTrue(delta.modulesAdded().isEmpty(), "A changed id adds no module"),
                    () -> assertEquals(List.of(new ModuleEdge("app", "legacy")), delta.edgesRemoved(),
                            "The removed edge names the head id of its source"),
                    () -> assertTrue(delta.edgesAdded().isEmpty(), "The kept edge to b/core is not added"));
        }

        @Test
        @DisplayName("shows a removed module by its path when a kept module takes its id in the head")
        void showsARemovedModuleByPathWhenItsIdMoved() {
            var base = tree(List.of(npm("app"), module("core", "a/core", "npm"),
                            module("core-9a8b7c", "b/core", "npm")),
                    List.of(new ModuleEdge("app", "core"), new ModuleEdge("app", "core-9a8b7c")));
            var head = tree(List.of(npm("app"), module("core", "b/core", "npm")),
                    List.of(new ModuleEdge("app", "core")));

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertEquals(List.of("core (a/core)"), delta.modulesRemoved(),
                            "The removed module is named with its path"),
                    () -> assertTrue(delta.modulesAdded().isEmpty(), "The kept module is not added"),
                    () -> assertEquals(List.of(new ModuleEdge("app", "core (a/core)")), delta.edgesRemoved(),
                            "The removed edge names the path as well"),
                    () -> assertTrue(delta.edgesAdded().isEmpty(), "The kept edge is not added"));
        }

        @Test
        @DisplayName("keeps a moved module apart from its old place when its id equals the old path")
        void keepsAMovedModuleApartFromItsOldPlace() {
            var base = tree(List.of(module("core", "core", "npm")), List.of());
            var head = tree(List.of(module("core", "moved", "npm")), List.of());

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertEquals(List.of("core"), delta.modulesAdded(), "The module at the new path is added"),
                    () -> assertEquals(List.of("core (core)"), delta.modulesRemoved(),
                            "The removed place has a name of its own"));
        }

        @Test
        @DisplayName("reports a module below an entry the base does not read as not comparable, never as added")
        void reportsAModuleBelowAnUnreadEntry() {
            var base = treeNotReading(List.of(npm("app")), List.of(), List.of("vendor", "link"));
            var head = tree(List.of(npm("app"), module("inner", "vendor/inner", "npm"),
                            module("linked", "link", "npm"), module("vendored", "vendored", "npm")),
                    List.of(new ModuleEdge("app", "inner"), new ModuleEdge("app", "vendored")));

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertEquals(List.of("inner", "linked"), delta.modulesNotComparable(),
                            "The modules below the entries are not comparable"),
                    () -> assertEquals(List.of("vendored"), delta.modulesAdded(),
                            "A path that only starts like an entry is compared"),
                    () -> assertEquals(List.of(new ModuleEdge("app", "vendored")), delta.edgesAdded(),
                            "No edge to a module that is not comparable is added"),
                    () -> assertEquals(Optional.empty(), delta.partialCause(), "The delta is not partial for it"));
        }

        @Test
        @DisplayName("reports every head-only module as not comparable when the base does not read the project root")
        void reportsEveryModuleBelowAnUnreadRoot() {
            var base = treeNotReading(List.of(), List.of(), List.of("."));
            var head = tree(List.of(npm("app"), module("root", ".", "npm")), List.of());

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertEquals(List.of("app", "root"), delta.modulesNotComparable(),
                            "Nothing below an unread root is comparable"),
                    () -> assertTrue(delta.modulesAdded().isEmpty(), "No module is stated as added"));
        }
    }

    @Nested
    @DisplayName("A partial map")
    class Partial {

        @Test
        @DisplayName("names a descriptor unparsable at the base and never shows its module as removed")
        void namesTheFailedDescriptor() {
            var message = Generators.letterStrings(5, 30).next();
            var failed = List.of(new DiscoveryDiagnostic("core/pom.xml", message));
            var base = tree(List.of(module("core", "core", "maven"), npm("ui")), List.of(), Set.of("core"),
                    failed, null);
            var head = tree(List.of(module("core-artifact", "core", "maven"), npm("ui"), npm("fresh")),
                    List.of(new ModuleEdge("fresh", "core-artifact"), new ModuleEdge("fresh", "ui")),
                    Set.of("core-artifact"), List.of(), null);

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertEquals(List.of("fresh"), delta.modulesAdded(),
                            "Only the reliable module is added"),
                    () -> assertTrue(delta.modulesRemoved().isEmpty(),
                            "A failed descriptor removes no module"),
                    () -> assertEquals(List.of(new ModuleEdge("fresh", "ui")), delta.edgesAdded(),
                            "An edge to the failed module is left out"),
                    () -> assertEquals(List.of(new FailedDescriptor(ModuleCrawl.BASE_SIDE, "core/pom.xml",
                            message)), delta.failedDescriptors(), "The descriptor should be named"),
                    () -> assertEquals(Optional.of("descriptor not parsed at base_ref: core/pom.xml: " + message),
                            delta.partialCause(), "The cause should carry the diagnostic"),
                    () -> assertEquals(Set.of("core-artifact"), delta.edgesPartial(),
                            "The partial module of both sides is one path, by its head id"));
        }

        @Test
        @DisplayName("states no module change on a broken marketplace manifest (the manifest path is the contract)")
        void statesNothingOnABrokenMarketplaceManifest() {
            var failed = List.of(new DiscoveryDiagnostic("marketplace/.claude-plugin/marketplace.json", "broken"));
            var base = tree(List.of(npm("app")), List.of(), Set.of(), failed, null);
            var head = tree(List.of(npm("app"), module("bundle", "marketplace/bundles/bundle", "marshall-plugin")),
                    List.of());

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertTrue(delta.modulesAdded().isEmpty(), "A bundle the base could not list is not added"),
                    () -> assertEquals(1, delta.failedDescriptors().size(), "The manifest should be named"));
        }

        @Test
        @DisplayName("keeps the bundle of a broken plugin manifest out of the delta (the path is the contract)")
        void keepsTheBundleOfABrokenPluginManifestOut() {
            var failed = List.of(
                    new DiscoveryDiagnostic("marketplace/bundles/bundle/.claude-plugin/plugin.json", "broken"));
            var base = tree(List.of(npm("app")), List.of(), Set.of(), failed, null);
            var head = tree(List.of(npm("app"), npm("fresh"),
                    module("bundle", "marketplace/bundles/bundle", "marshall-plugin")), List.of());

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertEquals(List.of("fresh"), delta.modulesAdded(), "Only the reliable module is added");
        }

        @Test
        @DisplayName("states no edge of a module whose edges are not all known on a side")
        void statesNoEdgeOfAPartialModule() {
            var base = tree(List.of(module("core", "core", "maven"), npm("ui"), npm("lib")), List.of(),
                    Set.of("core"), List.of(), null);
            var head = tree(List.of(module("core", "core", "maven"), npm("ui"), npm("lib")),
                    List.of(new ModuleEdge("core", "lib"), new ModuleEdge("ui", "core")), Set.of(), List.of(), null);

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertEquals(List.of(new ModuleEdge("ui", "core")), delta.edgesAdded(),
                    "Only the edge of a known source is added");
        }

        @Test
        @DisplayName("states no module change when the head crawl failed as a whole")
        void statesNothingOnACrawlLevelFailure() {
            var failed = List.of(new DiscoveryDiagnostic(".", "the ignored paths cannot be read"));
            var base = tree(List.of(npm("app"), npm("legacy")), List.of(new ModuleEdge("app", "legacy")));
            var head = tree(List.of(npm("app")), List.of(), Set.of(), failed, null);

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);

            assertAll(
                    () -> assertTrue(delta.modulesRemoved().isEmpty(), "A failed crawl removes no module"),
                    () -> assertTrue(delta.edgesRemoved().isEmpty(), "A failed crawl removes no edge"),
                    () -> assertEquals(ModuleCrawl.HEAD_SIDE, delta.failedDescriptors().getFirst().side(),
                            "The failed side should be the head"));
        }

        @Test
        @DisplayName("states no edge change when the edge source failed on a side")
        void statesNoEdgeChangeOnAFailedSource() {
            var base = tree(List.of(npm("app"), npm("lib")), List.of(new ModuleEdge("app", "lib")));
            var head = tree(List.of(npm("app"), npm("lib")), List.of(), Set.of("app", "lib"), List.of(),
                    "resolver down");
            var both = tree(List.of(npm("app"), npm("lib")), List.of(), Set.of("app", "lib"), List.of(), "down");

            var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);
            var bothFailed = ChangeMapDelta.of(new TwoTrees(both, both), NO_THIRD_PARTY);

            assertAll(
                    () -> assertTrue(delta.edgesRemoved().isEmpty(), "A failed source removes no edge"),
                    () -> assertEquals(Optional.of("module edges not derived: head: resolver down"),
                            delta.partialCause(), "The cause should name the edge failure"),
                    () -> assertEquals("base_ref: down, head: down", bothFailed.edgeFailure(),
                            "Both failed sides should be named"));
        }

        @Test
        @DisplayName("names a failed listing and a missing listing port, never as no change")
        void namesAFailedListing() {
            var reason = Generators.letterStrings(5, 30).next();
            var failed = ThirdParty.read(listing(SanityRun.Listing.failed(reason)), EMPTY_BASELINE);
            var missing = ThirdParty.read(null, EMPTY_BASELINE);

            assertAll(
                    () -> assertEquals(reason, failed.failure(), "The listing failure should be named"),
                    () -> assertEquals(ThirdParty.NO_LISTING_PORT, missing.failure(),
                            "The missing port should be named"),
                    () -> assertEquals(Optional.of("third-party dependencies not read: " + reason),
                            ChangeMapDelta.withoutTrees(failed).partialCause(),
                            "A failed listing makes the map partial"));
        }
    }
}
