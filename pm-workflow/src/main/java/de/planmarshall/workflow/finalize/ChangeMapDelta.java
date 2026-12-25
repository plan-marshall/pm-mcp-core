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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.discovery.ModuleCrawl;
import de.planmarshall.core.discovery.ModuleCrawl.CrawledTree;
import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.workflow.sanity.SanityRun;

/**
 * The delta of a change map (PM-WF-30): what the worktree at {@code HEAD} adds to and removes from the tree at the
 * base revision — modules, edges between modules and third-party coordinates.
 * <p>
 * The modules and edges come from the two crawls of {@link ModuleCrawl}. A module is the same module on both sides
 * when its path is the same: the id of two modules with one name follows the order of their paths, so a new module
 * can take the id another one had. The delta and its edges are therefore matched by path and shown with the id of
 * the head, or of the base for a module the head does not hold. A module whose descriptor failed to parse on
 * either side is named in {@link #failedDescriptors()} with its diagnostic and is left out of the added and removed
 * modules and edges. A module only one side holds at or below a submodule or a symbolic link that the other side
 * names and does not read is named in {@link #modulesNotComparable()} and is neither added nor removed, and no edge
 * that starts or ends at it is stated. The same holds for a documentation module or a plugin bundle that either side
 * reaches only through a linked directory ({@link ModuleCrawl.TwoTrees#linked()}). A crawl-level
 * diagnostic leaves every module out. When the edge source failed on either side no edge is stated as added or
 * removed. Each of these makes the map {@code partial} ({@link #partialCause()}).
 * <p>
 * The third-party coordinates are those of the sanity check's {@code dependencies} step for the build at the current
 * {@code HEAD}: {@link ThirdParty#read} runs the step's offline listing again and compares it by the step's own rule
 * (group, artifact, version and scope per module) with the baseline as it stands at the base revision
 * ({@link ThirdParty#baselineAt}), never with the baseline of the worktree: an item the operator accepts is written
 * into the worktree's baseline in the plan's own commit, so the worktree's baseline hides exactly the libraries the
 * plan brings. A base that holds no baseline has nothing to compare with: the third-party part is then not compared
 * ({@link #thirdPartyNotCompared()}), never every library as added. A removed and an added coordinate of the same
 * module and scope form a {@link Replaced} pair and leave the added and the removed list: first the one removed and
 * the one added coordinate of the same group and artifact (a changed version), then the one removed and the one
 * added coordinate that remain; where more than one stands on a side, none is paired, because the records do not say
 * which replaced which. An edge that starts at a module whose edges are not all known on either side is stated
 * neither as added nor as removed.
 *
 * @param modulesAdded      the ids of the modules only the head holds, ordered
 * @param modulesRemoved    the ids of the modules only the base holds, ordered
 * @param modulesNotComparable the ids of the modules one side holds at or below a submodule or a symbolic link that
 *                          the other side names and does not read, and of the modules either side reaches only
 *                          through a linked directory, ordered; none of them is added or removed
 * @param edgesAdded        the edges only the head holds, ordered
 * @param edgesRemoved      the edges only the base holds, ordered
 * @param thirdPartyAdded   the added third-party coordinates that replace none, ordered
 * @param thirdPartyRemoved the removed third-party coordinates that none replaces, ordered
 * @param replaced          the replaced third-party coordinates, ordered
 * @param failedDescriptors the descriptors that could not be read or parsed on either side
 * @param headEdges         every edge of the head, ordered
 * @param edgesPartial      the ids of the modules of either side whose edges are not all known
 * @param edgeFailure       why the module edges were not derived on a side; {@code null} when they were
 * @param thirdPartyFailure why the third-party coordinates were not read; {@code null} when they were
 * @param thirdPartyNotCompared why the third-party coordinates were read and not compared, because the base holds
 *                          no baseline; {@code null} when they were compared or not read
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ChangeMapDelta(List<String> modulesAdded, List<String> modulesRemoved,
List<String> modulesNotComparable, List<ModuleEdge> edgesAdded,
List<ModuleEdge> edgesRemoved, List<Coordinate> thirdPartyAdded, List<Coordinate> thirdPartyRemoved,
List<Replaced> replaced, List<FailedDescriptor> failedDescriptors, List<ModuleEdge> headEdges,
Set<String> edgesPartial, @Nullable String edgeFailure, @Nullable String thirdPartyFailure,
@Nullable String thirdPartyNotCompared) {

    private static final String ROOT = ".";

    /** The separator of the segments of a repository-relative name. */
    private static final String SEPARATOR = "/";
    private static final String PLUGIN_DIRECTORY = ".claude-plugin";
    private static final String MARKETPLACE_MANIFEST = "marketplace.json";

    private static final Comparator<Coordinate> COORDINATE_ORDER = Comparator.comparing(Coordinate::module)
            .thenComparing(Coordinate::group).thenComparing(Coordinate::artifact)
            .thenComparing(Coordinate::version).thenComparing(Coordinate::scope);

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public ChangeMapDelta {
        modulesAdded = List.copyOf(Objects.requireNonNull(modulesAdded, "modulesAdded"));
        modulesRemoved = List.copyOf(Objects.requireNonNull(modulesRemoved, "modulesRemoved"));
        modulesNotComparable = List.copyOf(Objects.requireNonNull(modulesNotComparable, "modulesNotComparable"));
        edgesAdded = List.copyOf(Objects.requireNonNull(edgesAdded, "edgesAdded"));
        edgesRemoved = List.copyOf(Objects.requireNonNull(edgesRemoved, "edgesRemoved"));
        thirdPartyAdded = List.copyOf(Objects.requireNonNull(thirdPartyAdded, "thirdPartyAdded"));
        thirdPartyRemoved = List.copyOf(Objects.requireNonNull(thirdPartyRemoved, "thirdPartyRemoved"));
        replaced = List.copyOf(Objects.requireNonNull(replaced, "replaced"));
        failedDescriptors = List.copyOf(Objects.requireNonNull(failedDescriptors, "failedDescriptors"));
        headEdges = List.copyOf(Objects.requireNonNull(headEdges, "headEdges"));
        edgesPartial = Set.copyOf(Objects.requireNonNull(edgesPartial, "edgesPartial"));
    }

    /**
     * One third-party coordinate of a module of the build.
     *
     * @param module   the module of the build that resolves it, as the offline listing names it
     * @param group    the group
     * @param artifact the artifact
     * @param version  the version
     * @param scope    the scope; empty where the build tool has none
     * @since 0.1
     */
    @Builder
    public record Coordinate(String module, String group, String artifact, String version, String scope) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Coordinate {
            Objects.requireNonNull(module, "module");
            Objects.requireNonNull(group, "group");
            Objects.requireNonNull(artifact, "artifact");
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(scope, "scope");
        }

        /** @return {@code group:artifact:version} */
        public String text() {
            return group + ":" + artifact + ":" + version;
        }

        private String id() {
            return group + ":" + artifact;
        }
    }

    /**
     * A removed and an added third-party coordinate of the same module and scope.
     *
     * @param module  the module of the build
     * @param scope   the scope both coordinates share
     * @param removed the removed coordinate, {@code group:artifact:version}
     * @param added   the added coordinate, {@code group:artifact:version}
     * @since 0.1
     */
    @Builder
    public record Replaced(String module, String scope, String removed, String added) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Replaced {
            Objects.requireNonNull(module, "module");
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(removed, "removed");
            Objects.requireNonNull(added, "added");
        }
    }

    /**
     * A descriptor that could not be read or parsed on one side.
     *
     * @param side    {@link ModuleCrawl#BASE_SIDE} or {@link ModuleCrawl#HEAD_SIDE}
     * @param path    the path of the descriptor, {@code "."} for the crawl root
     * @param message the diagnostic
     * @since 0.1
     */
    public record FailedDescriptor(String side, String path, String message) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public FailedDescriptor {
            Objects.requireNonNull(side, "side");
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * The third-party coordinates the build at the current {@code HEAD} adds to and removes from the baseline of the
     * base revision.
     *
     * @param added       the coordinates the baseline does not hold, ordered
     * @param removed     the coordinates the build no longer resolves, ordered
     * @param failure     why the offline listing or the baseline could not be read; {@code null} when both were
     * @param notCompared why the listing was not compared, because the base holds no baseline; {@code null} when
     *                    it was compared or a read failed
     * @since 0.1
     */
    @Builder
    public record ThirdParty(List<Coordinate> added, List<Coordinate> removed, @Nullable String failure,
    @Nullable String notCompared) {

        /** The failure of a read without a listing port. */
        public static final String NO_LISTING_PORT = "no offline dependency listing port is configured";

        /** Why a base without a baseline is not compared. */
        public static final String NO_BASELINE_AT_BASE = "the tree at base_ref holds no dependencies baseline";

        /** The rule of a baseline blob the tree at the base revision holds and git could not read. */
        public static final String UNREADABLE_AT_BASE = "unreadable_at_base_ref";

        /**
         * @throws NullPointerException     if a list is {@code null}
         * @throws IllegalArgumentException if a read that failed or was not compared carries coordinates, or carries
         *                                  both reasons
         */
        public ThirdParty {
            added = List.copyOf(Objects.requireNonNull(added, "added"));
            removed = List.copyOf(Objects.requireNonNull(removed, "removed"));
            if ((failure != null || notCompared != null) && !(added.isEmpty() && removed.isEmpty())) {
                throw new IllegalArgumentException("A read that was not compared carries no coordinates");
            }
            if (failure != null && notCompared != null) {
                throw new IllegalArgumentException("A read either failed or was not compared");
            }
        }

        /** @return the read of a build whose coordinates are those of the baseline */
        public static ThirdParty unchanged() {
            return new ThirdParty(List.of(), List.of(), null, null);
        }

        /**
         * Reads the dependencies baseline as it stands in the tree at the base revision, from the git objects.
         *
         * @param git         the worktree-read port; only its tree read is called
         * @param baseRef     the base revision, usually the merge base
         * @param projectPath the repository-relative path of the project root; {@code null} or empty for the
         *                    repository root
         * @return present with the baseline of the base, absent when the tree holds none, or refused when the tree
         *         or the blob could not be read, the baseline lies at or below a submodule or a symbolic link, or
         *         the document breaks its schema
         * @throws NullPointerException if the port or the revision is {@code null}
         */
        public static SanityTeamFiles.DependenciesReading baselineAt(WorktreeGitRead git, String baseRef,
                @Nullable String projectPath) {
            Objects.requireNonNull(git, "git");
            Objects.requireNonNull(baseRef, "baseRef");
            var baseline = projectPath == null || projectPath.isEmpty() ? SanityTeamFiles.DEPENDENCIES_RELATIVE
                    : String.join(SEPARATOR, projectPath, SanityTeamFiles.DEPENDENCIES_RELATIVE);
            var tree = git.treeAt(baseRef);
            if (tree.failed()) {
                return unreadable(baseline, tree.failure());
            }
            if (tree.value().entriesNotRead().stream()
                    .anyMatch(entry -> baseline.equals(entry) || baseline.startsWith(entry + SEPARATOR))) {
                return unreadable(baseline, "the baseline lies at or below a submodule or a symbolic link");
            }
            if (!tree.value().paths().contains(baseline)) {
                return new SanityTeamFiles.DependenciesReading.Absent();
            }
            var content = tree.value().content(baseline, (int) SanityTeamFiles.MAX_BYTES + 1);
            if (content.failed()) {
                return unreadable(baseline, content.failure());
            }
            var parsed = SanityTeamFiles.parseDependencies(content.value());
            return parsed instanceof SanityTeamFiles.DependenciesReading.Refused(var refusal)
                    ? new SanityTeamFiles.DependenciesReading.Refused(
                    new SanityTeamFiles.Refusal(baseline, refusal.rule(), refusal.detail()))
                    : parsed;
        }

        private static SanityTeamFiles.DependenciesReading unreadable(String path, String failure) {
            return new SanityTeamFiles.DependenciesReading.Refused(
                    new SanityTeamFiles.Refusal(path, UNREADABLE_AT_BASE, failure));
        }

        /**
         * Runs the offline listing of the {@code dependencies} step and compares it with the baseline of the base
         * revision. The listing is read on every call, so a dependency a finalize commit removes is in the next map.
         *
         * @param listing  the port of the offline listing; {@code null} when none is configured
         * @param baseline the reading of the dependencies baseline as it stands at the base revision
         *                 ({@link #baselineAt}), never the baseline of the worktree
         * @return the added and the removed coordinates; the failure of a listing or a baseline that could not be
         *         read, which is never read as no change; or the read as not compared when the base holds no baseline
         * @throws NullPointerException if the baseline is {@code null}
         */
        public static ThirdParty read(SanityRun.@Nullable DependencyListing listing,
                SanityTeamFiles.DependenciesReading baseline) {
            Objects.requireNonNull(baseline, "baseline");
            if (listing == null) {
                return new ThirdParty(List.of(), List.of(), NO_LISTING_PORT, null);
            }
            var listed = listing.list();
            if (!listed.readable()) {
                return new ThirdParty(List.of(), List.of(), listed.failure(), null);
            }
            return switch (baseline) {
                case SanityTeamFiles.DependenciesReading.Absent _ ->
                    new ThirdParty(List.of(), List.of(), null, NO_BASELINE_AT_BASE);
                case SanityTeamFiles.DependenciesReading.Refused(var refusal) -> new ThirdParty(List.of(), List.of(),
                        "the dependencies baseline at base_ref is refused: %s: %s: %s".formatted(refusal.file(),
                                refusal.rule(), refusal.detail()), null);
                case SanityTeamFiles.DependenciesReading.Present(var accepted) -> compared(listed, accepted);
            };
        }

        private static ThirdParty compared(SanityRun.Listing listed, SanityTeamFiles.Dependencies baseline) {
            var resolved = new TreeSet<>(COORDINATE_ORDER);
            for (var module : listed.modules()) {
                for (var coordinate : module.coordinates()) {
                    resolved.add(new Coordinate(module.module(), coordinate.group(), coordinate.artifact(),
                            coordinate.version(), coordinate.scope()));
                }
            }
            var accepted = new TreeSet<>(COORDINATE_ORDER);
            baseline.modules().forEach((module, coordinates) -> coordinates.forEach(coordinate -> accepted
                    .add(new Coordinate(module, coordinate.group(), coordinate.artifact(), coordinate.version(),
                            coordinate.scope()))));
            var added = new TreeSet<>(COORDINATE_ORDER);
            added.addAll(resolved);
            added.removeAll(accepted);
            var removed = new TreeSet<>(COORDINATE_ORDER);
            removed.addAll(accepted);
            removed.removeAll(resolved);
            return new ThirdParty(List.copyOf(added), List.copyOf(removed), null, null);
        }
    }

    /**
     * @param trees      the two crawled trees
     * @param thirdParty the third-party coordinates of the build at the current {@code HEAD}
     * @return the delta between the base and the head
     * @throws NullPointerException if an argument is {@code null}
     */
    public static ChangeMapDelta of(ModuleCrawl.TwoTrees trees, ThirdParty thirdParty) {
        Objects.requireNonNull(trees, "trees");
        var base = trees.base();
        var head = trees.head();
        var failed = new ArrayList<FailedDescriptor>();
        base.failedDescriptors().forEach(diagnostic -> failed.add(
                new FailedDescriptor(ModuleCrawl.BASE_SIDE, diagnostic.path(), diagnostic.message())));
        head.failedDescriptors().forEach(diagnostic -> failed.add(
                new FailedDescriptor(ModuleCrawl.HEAD_SIDE, diagnostic.path(), diagnostic.message())));
        var sides = new Sides(idsByPath(base), idsByPath(head));
        var unreliable = unreliablePaths(sides, failed);
        var notComparable = notComparablePaths(sides, base.entriesNotRead(), head.entriesNotRead());
        var left = new TreeSet<>(unreliable);
        left.addAll(notComparable);
        var linkedPaths = new TreeSet<String>();
        trees.linked().forEach(module -> linkedPaths.addAll(module.paths()));
        left.addAll(linkedPaths);
        var notComparableNames = new TreeSet<String>();
        trees.linked().forEach(module -> notComparableNames.add(sides.name(module)));
        notComparable.removeAll(linkedPaths);
        notComparableNames.addAll(sides.ids(notComparable));
        var edgeFailure = edgeFailure(base, head);
        var partial = new TreeSet<>(sides.paths(base.edgesPartial(), sides.base()));
        partial.addAll(sides.paths(head.edgesPartial(), sides.head()));
        var unknownSources = new TreeSet<>(left);
        unknownSources.addAll(partial);
        // The base shows a linked module at the path of the link: only the module the head holds has a name there.
        partial.removeIf(path -> linkedPaths.contains(path) && !sides.head().containsKey(path));
        var baseEdges = sides.pathEdges(base.edges(), sides.base());
        var headEdges = sides.pathEdges(head.edges(), sides.head());
        var edgesKnown = edgeFailure.isEmpty();
        return withoutTrees(thirdParty).toBuilder()
                .modulesAdded(sides.ids(difference(sides.head().keySet(), sides.base().keySet(), left)))
                .modulesRemoved(sides.ids(difference(sides.base().keySet(), sides.head().keySet(), left)))
                .modulesNotComparable(List.copyOf(notComparableNames))
                .edgesAdded(edgesKnown ? sides.edges(edgeDifference(headEdges, baseEdges, left, unknownSources))
                        : List.of())
                .edgesRemoved(edgesKnown ? sides.edges(edgeDifference(baseEdges, headEdges, left, unknownSources))
                        : List.of())
                .failedDescriptors(failed)
                .headEdges(List.copyOf(new TreeSet<>(head.edges())))
                .edgesPartial(Set.copyOf(sides.ids(partial)))
                .edgeFailure(edgeFailure.orElse(null))
                .build();
    }

    /**
     * The modules of both sides by their path, the one property that says two modules are the same module: the id of
     * two modules with one name follows the order of their paths, so it can pass from one module to another between
     * the trees. A module and an edge are shown with the id of the head, or of the base for a module the head does
     * not hold, and with its path beside that id where the head gives the id to another module.
     *
     * @param base the id of each module of the base by its path
     * @param head the id of each module of the head by its path
     */
    private record Sides(Map<String, String> base, Map<String, String> head) {

        /** The paths of the given ids on one side. */
        Set<String> paths(Set<String> ids, Map<String, String> side) {
            var paths = new TreeSet<String>();
            side.forEach((path, id) -> {
                if (ids.contains(id)) {
                    paths.add(path);
                }
            });
            return paths;
        }

        /** The edges of one side between paths; an edge that names an id the side does not hold is left out. */
        Set<ModuleEdge> pathEdges(List<ModuleEdge> edges, Map<String, String> side) {
            var pathOfId = new TreeMap<String, String>();
            side.forEach((path, id) -> pathOfId.put(id, path));
            var pathEdges = new TreeSet<ModuleEdge>();
            for (var edge : edges) {
                var from = pathOfId.get(edge.from());
                var to = pathOfId.get(edge.to());
                if (from != null && to != null) {
                    pathEdges.add(new ModuleEdge(from, to));
                }
            }
            return pathEdges;
        }

        /**
         * The name a path is shown with: the id of the head, else the id of the base. Where the head gives that
         * base id to a module at another path, the module only the base holds is shown as {@code <id> (<path>)},
         * so one name never stands for two modules: the path alone could be the id of another module.
         */
        String id(String path) {
            var id = head.get(path);
            if (id != null) {
                return id;
            }
            return besideTheHead(String.valueOf(base.get(path)), path);
        }

        /** The name a linked module is shown with, which is qualified like the name of any module the head lacks. */
        String name(ModuleCrawl.LinkedModule module) {
            var paths = new TreeSet<>(module.paths());
            return paths.isEmpty() || paths.stream().anyMatch(head::containsKey)
                    ? module.name()
                    : besideTheHead(module.name(), paths.first());
        }

        private String besideTheHead(String id, String path) {
            return head.containsValue(id) ? "%s (%s)".formatted(id, path) : id;
        }

        List<String> ids(Set<String> paths) {
            return paths.stream().map(this::id).sorted().toList();
        }

        List<ModuleEdge> edges(Set<ModuleEdge> pathEdges) {
            return pathEdges.stream().map(edge -> new ModuleEdge(id(edge.from()), id(edge.to()))).sorted().toList();
        }
    }

    private static Map<String, String> idsByPath(CrawledTree tree) {
        var ids = new TreeMap<String, String>();
        tree.snapshot().modules().forEach(module -> ids.put(module.path(), module.moduleId()));
        return ids;
    }

    /**
     * The paths of the modules only one side holds at or below a submodule or a symbolic link the other side names
     * and does not read: the other side cannot see them, so their absence there is not measured.
     */
    private static Set<String> notComparablePaths(Sides sides, List<String> baseNotRead, List<String> headNotRead) {
        var paths = new TreeSet<String>();
        for (var path : sides.head().keySet()) {
            if (!sides.base().containsKey(path) && below(path, baseNotRead)) {
                paths.add(path);
            }
        }
        for (var path : sides.base().keySet()) {
            if (!sides.head().containsKey(path) && below(path, headNotRead)) {
                paths.add(path);
            }
        }
        return paths;
    }

    private static boolean below(String path, List<String> entries) {
        return entries.stream()
                .anyMatch(entry -> ROOT.equals(entry) || path.equals(entry) || path.startsWith(entry + "/"));
    }

    /**
     * @param thirdParty the third-party coordinates of the build at the current {@code HEAD}
     * @return the delta of a map whose trees could not be read: no module and no edge, the third-party coordinates
     *         as read
     * @throws NullPointerException if the argument is {@code null}
     */
    public static ChangeMapDelta withoutTrees(ThirdParty thirdParty) {
        Objects.requireNonNull(thirdParty, "thirdParty");
        var added = new ArrayList<>(thirdParty.added());
        var removed = new ArrayList<>(thirdParty.removed());
        var replaced = pairs(added, removed);
        return builder()
                .modulesAdded(List.of()).modulesRemoved(List.of()).modulesNotComparable(List.of())
                .edgesAdded(List.of()).edgesRemoved(List.of())
                .thirdPartyAdded(added).thirdPartyRemoved(removed).replaced(replaced)
                .failedDescriptors(List.of()).headEdges(List.of()).edgesPartial(Set.of())
                .thirdPartyFailure(thirdParty.failure())
                .thirdPartyNotCompared(thirdParty.notCompared())
                .build();
    }

    /**
     * @return whether the delta states nothing: no module, edge or third-party coordinate added, removed or
     *         replaced, none that could not be compared, and no descriptor, edge source or third-party read that
     *         failed or was left out. The modules whose edges are not all known ({@link #edgesPartial()}) are not
     *         read: for a Maven or a Gradle module that is always so, and it is no change
     */
    public boolean statesNothing() {
        return modulesAdded.isEmpty() && modulesRemoved.isEmpty() && modulesNotComparable.isEmpty()
                && edgesAdded.isEmpty() && edgesRemoved.isEmpty() && thirdPartyAdded.isEmpty()
                && thirdPartyRemoved.isEmpty() && replaced.isEmpty() && failedDescriptors.isEmpty()
                && edgeFailure == null && thirdPartyFailure == null && thirdPartyNotCompared == null;
    }

    /**
     * @return what makes the map partial, each cause named with its diagnostic and joined by {@code "; "}; empty for
     *         a delta that is complete
     */
    public Optional<String> partialCause() {
        var causes = new ArrayList<String>();
        for (var descriptor : failedDescriptors) {
            causes.add("descriptor not parsed at %s: %s: %s".formatted(descriptor.side(), descriptor.path(),
                    descriptor.message()));
        }
        if (edgeFailure != null) {
            causes.add("module edges not derived: " + edgeFailure);
        }
        if (thirdPartyFailure != null) {
            causes.add("third-party dependencies not read: " + thirdPartyFailure);
        }
        return causes.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", causes));
    }

    /**
     * The paths of the modules of both sides whose descriptor failed, every path when a crawl-level diagnostic is
     * among them.
     */
    private static Set<String> unreliablePaths(Sides sides, List<FailedDescriptor> failed) {
        var directories = new TreeSet<String>();
        var wholeCrawl = false;
        for (var descriptor : failed) {
            var path = descriptor.path();
            var directory = parentOf(path);
            var manifestDirectory = PLUGIN_DIRECTORY.equals(directory) || directory.endsWith("/" + PLUGIN_DIRECTORY);
            wholeCrawl |= ROOT.equals(path) || (manifestDirectory && path.endsWith("/" + MARKETPLACE_MANIFEST));
            directories.add(manifestDirectory ? parentOf(directory) : directory);
        }
        var everyModule = wholeCrawl;
        return Stream.concat(sides.base().keySet().stream(), sides.head().keySet().stream())
                .filter(path -> everyModule || directories.contains(path))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** The directory of a repository-relative path; the root for a path without one. */
    private static String parentOf(String path) {
        var slash = path.lastIndexOf('/');
        return slash < 0 ? ROOT : path.substring(0, slash);
    }

    private static Optional<String> edgeFailure(CrawledTree base, CrawledTree head) {
        var failures = new ArrayList<String>();
        if (base.edgeFailure() != null) {
            failures.add(ModuleCrawl.BASE_SIDE + ": " + base.edgeFailure());
        }
        if (head.edgeFailure() != null) {
            failures.add(ModuleCrawl.HEAD_SIDE + ": " + head.edgeFailure());
        }
        return failures.isEmpty() ? Optional.empty() : Optional.of(String.join(", ", failures));
    }

    private static Set<String> difference(Set<String> minuend, Set<String> subtrahend, Set<String> left) {
        var difference = new TreeSet<>(minuend);
        difference.removeAll(subtrahend);
        difference.removeAll(left);
        return difference;
    }

    /**
     * The edges only the minuend holds, without those that end at a module whose descriptor failed or that is not
     * comparable and those that start at a module whose edges are not all known on a side: their absence on the other
     * side is not measured.
     */
    private static Set<ModuleEdge> edgeDifference(Set<ModuleEdge> minuend, Set<ModuleEdge> subtrahend,
            Set<String> left, Set<String> unknownSources) {
        var difference = new TreeSet<>(minuend);
        difference.removeAll(subtrahend);
        difference.removeIf(edge -> unknownSources.contains(edge.from()) || left.contains(edge.to()));
        return difference;
    }

    /** Pairs removed with added coordinates per module and scope and takes the paired ones out of both lists. */
    private static List<Replaced> pairs(List<Coordinate> added, List<Coordinate> removed) {
        var replaced = new ArrayList<Replaced>();
        var groups = new LinkedHashSet<Group>();
        removed.forEach(coordinate -> groups.add(new Group(coordinate.module(), coordinate.scope())));
        for (var group : groups) {
            var gone = removed.stream().filter(coordinate -> inGroup(coordinate, group)).toList();
            for (var before : gone) {
                var sameRemoved = gone.stream().filter(other -> other.id().equals(before.id())).count();
                var sameAdded = added.stream().filter(after -> inGroup(after, group) && after.id().equals(before.id()))
                        .toList();
                if (sameRemoved == 1 && sameAdded.size() == 1) {
                    pair(before, sameAdded.getFirst(), added, removed, replaced);
                }
            }
            var stillGone = removed.stream().filter(coordinate -> inGroup(coordinate, group)).toList();
            var stillNew = added.stream().filter(coordinate -> inGroup(coordinate, group)).toList();
            if (stillGone.size() == 1 && stillNew.size() == 1) {
                pair(stillGone.getFirst(), stillNew.getFirst(), added, removed, replaced);
            }
        }
        replaced.sort(Comparator.comparing(Replaced::module).thenComparing(Replaced::scope)
                .thenComparing(Replaced::removed));
        return replaced;
    }

    /** The module and the scope a replaced pair shares. */
    private record Group(String module, String scope) {
    }

    private static boolean inGroup(Coordinate coordinate, Group group) {
        return coordinate.module().equals(group.module()) && coordinate.scope().equals(group.scope());
    }

    private static void pair(Coordinate before, Coordinate after, List<Coordinate> added, List<Coordinate> removed,
            List<Replaced> replaced) {
        removed.remove(before);
        added.remove(after);
        replaced.add(new Replaced(before.module(), before.scope(), before.text(), after.text()));
    }
}
