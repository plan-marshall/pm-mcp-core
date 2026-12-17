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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

import de.planmarshall.core.store.SanityTeamFiles;

/**
 * The {@code dependencies} step of the sanity check (Phase Workflows § Sanity Check, Steps, {@code dependencies}): the
 * resolved dependencies and build plugins of each module, read offline from the build that ran, compared with the
 * baseline {@code .marshall/sanity/dependencies.json}.
 * <p>
 * The step reads the offline listing through the {@link SanityRun.DependencyListing} port as values: per module the
 * resolved coordinates with their versions, each direct or transitive (a transitive one names the direct dependency
 * that brings it) and each a dependency or a build plugin. A coordinate with its version that the baseline does not
 * hold for that module is an item of kind {@code dependency_added}; a transitive item carries the direct dependency
 * that brings it in its {@code group}, so the operator reads one entry per direct dependency with its transitive items
 * below it. A coordinate the baseline holds
 * and the build no longer resolves is an item of kind {@code dependency_removed}. A changed version is a removed and an
 * added coordinate of the same module and scope. Every item supports {@code accept_kind}: the server's write on the
 * operator's act turns the listing into the baseline ({@link #accepted(SanityRun.Listing)}) for the plan's own commit.
 * A failed listing or a missing port is {@code indeterminate}, never read as no new dependency.
 *
 * @since 0.1
 */
public final class DependenciesStep implements SanityStep {

    /** The step id. */
    public static final String STEP_ID = "dependencies";

    /** The item kind of a resolved coordinate the baseline does not hold. */
    public static final String KIND_ADDED = "dependency_added";

    /** The item kind of a baseline coordinate the build no longer resolves. */
    public static final String KIND_REMOVED = "dependency_removed";

    @Override
    public String id() {
        return STEP_ID;
    }

    @Override
    public SanityStepResult run(SanityRun.Input input) {
        Objects.requireNonNull(input, "input");
        if (input.dependencyListing() == null) {
            return SanityStepResult.indeterminate(STEP_ID, "no offline dependency listing port is configured");
        }
        var listing = input.dependencyListing().list();
        if (!listing.readable()) {
            return SanityStepResult.indeterminate(STEP_ID, listing.failure());
        }
        var items = new TreeMap<String, SanityItem>();
        var listedModules = listedByModule(listing);
        addAddedItems(items, input.baseline(), listedModules);
        addRemovedItems(items, input.baseline(), listedModules);
        return items.isEmpty() ? SanityStepResult.clean(STEP_ID)
                : SanityStepResult.items(STEP_ID, List.copyOf(items.values()));
    }

    private static TreeMap<String, List<SanityRun.ListedCoordinate>> listedByModule(SanityRun.Listing listing) {
        var listedModules = new TreeMap<String, List<SanityRun.ListedCoordinate>>();
        for (var moduleListing : listing.modules()) {
            listedModules.merge(moduleListing.module(), moduleListing.coordinates(), DependenciesStep::concatListed);
        }
        return listedModules;
    }

    private static void addAddedItems(TreeMap<String, SanityItem> items, SanityTeamFiles.Dependencies baseline,
            TreeMap<String, List<SanityRun.ListedCoordinate>> listedModules) {
        for (var entry : listedModules.entrySet()) {
            var module = entry.getKey();
            var baselineKeys = baselineKeys(baseline, module);
            for (var coordinate : entry.getValue()) {
                if (!baselineKeys.contains(key(coordinate.group(), coordinate.artifact(), coordinate.version(),
                        coordinate.scope()))) {
                    addAdded(items, module, coordinate);
                }
            }
        }
    }

    private static TreeSet<String> baselineKeys(SanityTeamFiles.Dependencies baseline, String module) {
        var keys = new TreeSet<String>();
        for (var coordinate : baseline.coordinates(module)) {
            keys.add(key(coordinate.group(), coordinate.artifact(), coordinate.version(), coordinate.scope()));
        }
        return keys;
    }

    private static void addRemovedItems(TreeMap<String, SanityItem> items, SanityTeamFiles.Dependencies baseline,
            TreeMap<String, List<SanityRun.ListedCoordinate>> listedModules) {
        for (var entry : new TreeMap<>(baseline.modules()).entrySet()) {
            var module = entry.getKey();
            var listedKeys = listedKeys(listedModules.getOrDefault(module, List.of()));
            for (var coordinate : entry.getValue()) {
                if (!listedKeys.contains(key(coordinate.group(), coordinate.artifact(), coordinate.version(),
                        coordinate.scope()))) {
                    addRemoved(items, module, coordinate);
                }
            }
        }
    }

    private static TreeSet<String> listedKeys(List<SanityRun.ListedCoordinate> coordinates) {
        var keys = new TreeSet<String>();
        for (var coordinate : coordinates) {
            keys.add(key(coordinate.group(), coordinate.artifact(), coordinate.version(), coordinate.scope()));
        }
        return keys;
    }

    /**
     * The baseline the operator's {@code accept_kind} writes: every coordinate of the listing, a removed coordinate
     * gone and an added one present, so a project without a baseline sets its first one.
     *
     * @param listing a readable offline listing
     * @return the dependencies baseline to write into {@code .marshall/sanity/dependencies.json}
     * @throws IllegalArgumentException if the listing failed
     */
    public static SanityTeamFiles.Dependencies accepted(SanityRun.Listing listing) {
        Objects.requireNonNull(listing, "listing");
        if (!listing.readable()) {
            throw new IllegalArgumentException("a failed listing cannot become the dependencies baseline");
        }
        var modules = new LinkedHashMap<String, List<SanityTeamFiles.Coordinate>>();
        for (var moduleListing : listing.modules()) {
            var coordinates = new ArrayList<SanityTeamFiles.Coordinate>();
            for (var coordinate : moduleListing.coordinates()) {
                coordinates.add(SanityTeamFiles.Coordinate.builder().group(coordinate.group())
                        .artifact(coordinate.artifact()).version(coordinate.version()).scope(coordinate.scope())
                        .build());
            }
            modules.merge(moduleListing.module(), coordinates, DependenciesStep::concatCoordinates);
        }
        return new SanityTeamFiles.Dependencies(modules);
    }

    private static List<SanityRun.ListedCoordinate> concatListed(List<SanityRun.ListedCoordinate> left,
            List<SanityRun.ListedCoordinate> right) {
        var merged = new ArrayList<>(left);
        merged.addAll(right);
        return List.copyOf(merged);
    }

    private static List<SanityTeamFiles.Coordinate> concatCoordinates(List<SanityTeamFiles.Coordinate> left,
            List<SanityTeamFiles.Coordinate> right) {
        var merged = new ArrayList<>(left);
        merged.addAll(right);
        return List.copyOf(merged);
    }

    private static void addAdded(TreeMap<String, SanityItem> items, String module,
            SanityRun.ListedCoordinate coordinate) {
        var coordinateKey = key(coordinate.group(), coordinate.artifact(), coordinate.version(), coordinate.scope());
        String identity;
        String evidence;
        String group = null;
        if (coordinate.broughtBy() != null) {
            identity = "added:" + component(module) + ":" + component(coordinate.broughtBy()) + ":"
                    + component(coordinateKey);
            evidence = module + " " + coordinate.id() + ":" + coordinate.version() + " via "
                    + coordinate.broughtBy() + " added";
            group = coordinate.broughtBy();
        } else {
            identity = "added:" + component(module) + ":" + component(coordinateKey);
            var kind = coordinate.plugin() ? " build plugin" : "";
            var scope = coordinate.scope().isEmpty() ? "" : " (" + coordinate.scope() + ")";
            evidence = module + " " + coordinate.id() + ":" + coordinate.version() + kind + scope + " added";
        }
        var item = SanityItem.of(STEP_ID, identity, KIND_ADDED, evidence, true, group);
        items.putIfAbsent(item.key(), item);
    }

    private static void addRemoved(TreeMap<String, SanityItem> items, String module,
            SanityTeamFiles.Coordinate coordinate) {
        var coordinateKey = key(coordinate.group(), coordinate.artifact(), coordinate.version(), coordinate.scope());
        var item = SanityItem.of(STEP_ID, "removed:" + component(module) + ":" + component(coordinateKey), KIND_REMOVED,
                module + " " + coordinate.id() + ":" + coordinate.version() + " removed", true);
        items.putIfAbsent(item.key(), item);
    }

    private static String key(String group, String artifact, String version, String scope) {
        return component(group) + component(artifact) + component(version) + component(scope);
    }

    private static String component(String value) {
        return value.length() + ":" + value;
    }
}
