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

    private static final ThirdParty NO_THIRD_PARTY = new ThirdParty(List.of(), List.of(), null);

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
                new SanityTeamFiles.Dependencies(Map.of("app", baseline)));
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
                    () -> assertEquals(Set.of("core", "core-artifact"), delta.edgesPartial(),
                            "The partial modules of both sides are carried"));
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
            var failed = ThirdParty.read(listing(SanityRun.Listing.failed(reason)),
                    SanityTeamFiles.Dependencies.empty());
            var missing = ThirdParty.read(null, SanityTeamFiles.Dependencies.empty());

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
