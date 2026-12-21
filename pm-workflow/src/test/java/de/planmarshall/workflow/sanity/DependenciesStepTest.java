/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.workflow.sanity.SanityRun.DependencyListing;
import de.planmarshall.workflow.sanity.SanityRun.GitInput;
import de.planmarshall.workflow.sanity.SanityRun.Input;
import de.planmarshall.workflow.sanity.SanityRun.LedgerInput;
import de.planmarshall.workflow.sanity.SanityRun.ListedCoordinate;
import de.planmarshall.workflow.sanity.SanityRun.Listing;
import de.planmarshall.workflow.sanity.SanityRun.ModuleListing;

/**
 * The {@code dependencies} step and the baseline (Phase Workflows § Sanity Check, Steps, {@code dependencies}): an added
 * direct and an added transitive coordinate grouped under its direct dependency, a removed coordinate, a build plugin,
 * a changed version, an accepted baseline passing in a later plan and a failing listing {@code indeterminate}.
 */
@EnableGeneratorController
@DisplayName("The dependencies sanity-check step")
class DependenciesStepTest {

    private static ListedCoordinate coordinate(String group, String artifact, String version, String scope,
            boolean plugin, @Nullable String broughtBy) {
        return ListedCoordinate.builder().group(group).artifact(artifact).version(version).scope(scope).plugin(plugin)
                .broughtBy(broughtBy).build();
    }

    private static SanityTeamFiles.Coordinate baselineCoordinate(String group, String artifact, String version,
            String scope) {
        return SanityTeamFiles.Coordinate.builder().group(group).artifact(artifact).version(version).scope(scope)
                .build();
    }

    private static Input input(Listing listing, SanityTeamFiles.Dependencies baseline) {
        DependencyListing port = createMock(DependencyListing.class);
        expect(port.list()).andReturn(listing);
        replay(port);
        return Input.builder().git(new GitInput(List.of(), List.of(), null)).baseline(baseline)
                .markers(SanityTeamFiles.Markers.empty()).ledger(new LedgerInput(List.of(), null))
                .redactionValues(List.of()).dependencyListing(port).build();
    }

    @Test
    @DisplayName("an added direct and an added transitive dependency are grouped under the direct one")
    void addedDirectAndTransitiveAreGrouped() {
        var listing = new Listing(List.of(new ModuleListing("pm-core", List.of(
                coordinate("com.example", "direct", "1.0.0", "compile", false, null),
                coordinate("com.example", "transitive", "2.0.0", "compile", false, "com.example:direct")))), null);

        var result = new DependenciesStep().run(input(listing, SanityTeamFiles.Dependencies.empty()));

        assertAll("Both added coordinates are items",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "the added coordinates are items"),
                () -> assertEquals(2, result.items().size(), "the direct and transitive coordinates give items"),
                () -> assertTrue(result.items().stream().allMatch(item -> DependenciesStep.KIND_ADDED.equals(
                        item.kind())), "both items are dependency_added"),
                () -> assertTrue(result.items().stream().allMatch(SanityItem::acceptKind),
                        "every dependency item supports accept_kind"),
                () -> assertEquals(List.of("com.example:direct"),
                        result.items().stream().map(SanityItem::group).filter(Objects::nonNull).toList(),
                        "the transitive item carries its direct group"),
                () -> assertTrue(result.items().stream().anyMatch(item -> item.evidence()
                        .contains("via com.example:direct")), "the transitive item groups under its direct one"),
                () -> assertTrue(result.items().stream().anyMatch(item -> item.evidence().contains("direct:1.0.0")
                        && item.group() == null), "the direct item carries no group"));
    }

    @Test
    @DisplayName("a baseline coordinate the build no longer resolves is a removed item")
    void removedCoordinateIsAnItem() {
        var baseline = new SanityTeamFiles.Dependencies(Map.of("pm-core",
                List.of(baselineCoordinate("org.old", "gone", "1.0.0", "compile"))));
        var listing = new Listing(List.of(new ModuleListing("pm-core", List.of())), null);

        var result = new DependenciesStep().run(input(listing, baseline));

        assertAll("The removed coordinate is an item",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "the removed coordinate is an item"),
                () -> assertEquals(DependenciesStep.KIND_REMOVED, result.items().getFirst().kind(),
                        "the item kind is dependency_removed"),
                () -> assertTrue(result.items().getFirst().evidence().contains("org.old:gone:1.0.0"),
                        "the evidence names the removed coordinate"));
    }

    @Test
    @DisplayName("a new build plugin is an item")
    void newPluginIsAnItem() {
        var listing = new Listing(List.of(new ModuleListing("pm-core", List.of(coordinate("org.apache.maven.plugins",
                "maven-surefire-plugin", "3.2.0", "", true, null)))), null);

        var result = new DependenciesStep().run(input(listing, SanityTeamFiles.Dependencies.empty()));

        assertAll("The plugin is an item",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "the new plugin is an item"),
                () -> assertEquals(DependenciesStep.KIND_ADDED, result.items().getFirst().kind(),
                        "the plugin item is dependency_added"),
                () -> assertTrue(result.items().getFirst().evidence().contains("build plugin"),
                        "the evidence names the build plugin"));
    }

    @Test
    @DisplayName("a changed version is a removed and an added coordinate of the same module and scope")
    void changedVersionIsRemovedAndAdded() {
        var baseline = new SanityTeamFiles.Dependencies(Map.of("pm-core",
                List.of(baselineCoordinate("com.example", "lib", "1.0.0", "compile"))));
        var listing = new Listing(List.of(new ModuleListing("pm-core",
                List.of(coordinate("com.example", "lib", "2.0.0", "compile", false, null)))), null);

        var result = new DependenciesStep().run(input(listing, baseline));

        assertAll("The changed version is a removed and an added item",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "the changed version is an item"),
                () -> assertEquals(2, result.items().size(), "the change gives a removed and an added item"),
                () -> assertTrue(result.items().stream().anyMatch(item -> DependenciesStep.KIND_REMOVED.equals(
                        item.kind())) && result.items().stream().anyMatch(item ->
                        item.evidence().contains("1.0.0")), "one item names the removed version"),
                () -> assertTrue(result.items().stream().anyMatch(item -> DependenciesStep.KIND_ADDED.equals(
                        item.kind())) && result.items().stream().anyMatch(item ->
                        item.evidence().contains("2.0.0")), "one item names the added version"));
    }

    @Test
    @DisplayName("an accepted baseline passes in a later plan")
    void acceptedBaselinePassesInLaterPlan(@TempDir Path root) {
        var listing = new Listing(List.of(new ModuleListing("pm-core", List.of(
                coordinate("com.example", "direct", "1.0.0", "compile", false, null),
                coordinate("com.example", "transitive", "2.0.0", "compile", false, "com.example:direct")))), null);

        var accepted = DependenciesStep.accepted(listing);
        SanityTeamFiles.writeDependencies(root, accepted);
        var reading = SanityTeamFiles.readDependencies(root);
        var present = assertInstanceOf(SanityTeamFiles.DependenciesReading.Present.class, reading,
                "The written baseline reads back");

        var result = new DependenciesStep().run(input(listing, present.dependencies()));

        assertAll("The accepted baseline passes",
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(),
                        "an accepted baseline passes in a later plan"),
                () -> assertTrue(result.items().isEmpty(), "no item remains for the accepted baseline"),
                () -> assertEquals(2, present.dependencies().coordinates("pm-core").size(),
                        "the accepted baseline holds every listed coordinate"));
    }

    @Test
    @DisplayName("a failing listing is indeterminate, never read as no new dependency")
    void failingListingIsIndeterminate() {
        var listing = Listing.failed("the offline listing job failed");

        var result = new DependenciesStep().run(input(listing, SanityTeamFiles.Dependencies.empty()));

        assertAll("The failing listing is indeterminate",
                () -> assertEquals(SanityStepResult.State.INDETERMINATE, result.state(),
                        "a failing listing is indeterminate"),
                () -> assertEquals("the offline listing job failed", result.cause(),
                        "the cause names the listing failure"),
                () -> assertTrue(result.items().isEmpty(), "the failing listing carries no item"));
    }

    @Test
    @DisplayName("a baseline coordinate kept by the build is no item")
    void keptCoordinateIsNoItem() {
        var baseline = new SanityTeamFiles.Dependencies(Map.of("pm-core",
                List.of(baselineCoordinate("com.example", "kept", "1.0.0", "compile"))));
        var listing = new Listing(List.of(new ModuleListing("pm-core",
                List.of(coordinate("com.example", "kept", "1.0.0", "compile", false, null)))), null);

        var result = new DependenciesStep().run(input(listing, baseline));

        assertAll("The kept coordinate passes",
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(), "the kept coordinate is no item"),
                () -> assertTrue(result.items().isEmpty(), "no item is produced for a held coordinate"));
    }

    @Test
    @DisplayName("a missing listing port is indeterminate")
    void missingListingPortIsIndeterminate() {
        var input = Input.builder().git(new GitInput(List.of(), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(List.of(), null)).redactionValues(List.of()).build();

        var result = new DependenciesStep().run(input);

        assertEquals(SanityStepResult.State.INDETERMINATE, result.state(),
                "a missing listing port is indeterminate");
    }

    @Test
    @DisplayName("a listing coordinate with an empty group is refused where the listing is built")
    void emptyGroupIsRefusedAtListingConstruction() {
        assertThrows(IllegalArgumentException.class,
                () -> coordinate("", "lib", "1.0.0", "compile", false, null),
                "an empty group is refused by the listed coordinate");
    }

    @Test
    @DisplayName("coordinate keys with delimiter characters do not collide")
    void coordinateKeysWithDelimitersDoNotCollide() {
        var baseline = new SanityTeamFiles.Dependencies(Map.of("pm-core",
                List.of(baselineCoordinate("a:b", "c", "1", "x"))));
        var listing = new Listing(List.of(new ModuleListing("pm-core",
                List.of(coordinate("a", "b:c", "1", "x", false, null)))), null);

        var result = new DependenciesStep().run(input(listing, baseline));

        assertAll("The distinct coordinates give added and removed items",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(),
                        "the distinct coordinates are not equal"),
                () -> assertEquals(2, result.items().size(), "one added and one removed item"),
                () -> assertTrue(result.items().stream().anyMatch(item -> DependenciesStep.KIND_ADDED.equals(
                        item.kind())), "the listed coordinate is added"),
                () -> assertTrue(result.items().stream().anyMatch(item -> DependenciesStep.KIND_REMOVED.equals(
                        item.kind())), "the baseline coordinate is removed"));
    }

    @Test
    @DisplayName("a listing with no coordinates and an empty baseline is clean")
    void listingWithNoModulesIsClean() {
        var result = new DependenciesStep().run(input(new Listing(List.of(), null),
                SanityTeamFiles.Dependencies.empty()));

        assertAll("An empty listing and baseline are clean",
                () -> assertTrue(result.items().isEmpty(), "a listing without coordinates gives no item"),
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(),
                        "an empty listing and baseline are clean"));
    }
}
