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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.FootprintResolver;

/**
 * The scope of a build and verification over a set of changed paths (Phase Workflows § Footprint-Driven Scope &amp;
 * Relocation Override).
 * <p>
 * The {@link BuildMapRouting} assigns each changed path: the modules that claim a path are the modules to build and
 * verify; a path routed build-neutral is {@value #NO_MODULE}, which neither blocks nor widens and is listed in the
 * decision; a path no route claims is listed too and never passes as built: the modules of the claimed paths are still
 * scoped, and the decision {@linkplain Decision#leavesUnclaimed() says} that a change is left nobody can build. A
 * deleted or renamed path that a module claims widens the scope to the whole tree, because a relocation can break an
 * import or a reference of another module, and so does a path a route claims and no module owns. A build map that is
 * absent or invalid yields {@link Kind#REFUSED} with the map's reason and scopes nothing. Only the change the plan made widens: the function reads the relocated paths of the realized change and
 * takes no declared intent, so a declared {@code delete} widens nothing.
 * <p>
 * {@link #ofRealized} scopes the end-of-phase sweep over the realized footprint, which is read through the footprint
 * resolver ({@link FootprintResolver}) and never from the references record. A footprint that is not measured yields
 * {@link Kind#INDETERMINATE} with the resolver's reason, and so do deletions the caller cannot read: neither a silent
 * whole-tree widening nor an empty scope that could pass. A copy is among the resolver's rename pairs and widens like
 * a rename, the conservative reading.
 *
 * @since 0.1
 */
@UtilityClass
public class VerificationScope {

    /** The classification of a changed path that no module claims and the build map routes as build-neutral. */
    public static final String NO_MODULE = "no_module";

    /** What the scope decision covers. */
    public enum Kind {

        /** The modules that claim the changed paths. */
        MODULES("modules"),

        /** Every module: a relocated path a module claims widened the scope. */
        WHOLE_TREE("whole_tree"),

        /** The changed paths are not known, so no scope is decided. */
        INDETERMINATE("indeterminate"),

        /** The build map is absent or invalid, so no path is routed. */
        REFUSED("refused");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in a recorded scope decision */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The scope decision.
     *
     * @param kind      what the scope covers
     * @param modules   the modules that claim a changed path, sorted; for {@link Kind#WHOLE_TREE} the modules that
     *                  hold the change, while every module is built
     * @param noModule  the changed paths classified {@value VerificationScope#NO_MODULE}, sorted
     * @param unclaimed the changed paths no route claims, sorted
     * @param widenedBy the paths that widened the scope, sorted: the relocated paths a module claims and the paths a
     *                  route claims and no module owns
     * @param reason    why the scope is what it is
     * @since 0.1
     */
    @Builder
    public record Decision(Kind kind, List<String> modules, List<String> noModule, List<String> unclaimed,
    List<String> widenedBy, String reason) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Decision {
            Objects.requireNonNull(kind, "kind");
            modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
            noModule = List.copyOf(Objects.requireNonNull(noModule, "noModule"));
            unclaimed = List.copyOf(Objects.requireNonNull(unclaimed, "unclaimed"));
            widenedBy = List.copyOf(Objects.requireNonNull(widenedBy, "widenedBy"));
            Objects.requireNonNull(reason, "reason");
        }

        /**
         * @return whether the decision runs no build and leaves nothing unbuilt: a known change of build-neutral paths
         *         alone, or no change at all. A path no route claims is no such change
         */
        public boolean buildsNothing() {
            return kind == Kind.MODULES && modules.isEmpty() && unclaimed.isEmpty();
        }

        /** @return whether a changed path is left that no route claims, so the change cannot pass as built */
        public boolean leavesUnclaimed() {
            return !unclaimed.isEmpty();
        }
    }

    /**
     * Scopes the end-of-phase sweep over the realized footprint.
     *
     * @param footprint    the realized footprint, as the footprint resolver answered it
     * @param deletedPaths the paths the realized change deleted, read from the name-status of the same capture; the
     *                     resolver's answer carries the rename pairs and no deletion status. {@code null} when the
     *                     caller cannot read them, as for a footprint answered from the persisted capture: the
     *                     deletions are then unknown, not none
     * @param routing      the routes of the build map
     * @return the scope decision; {@link Kind#INDETERMINATE} for a footprint that is not measured or whose deletions
     *         are unknown
     * @throws NullPointerException if the footprint, the routing or a path is {@code null}
     */
    public static Decision ofRealized(FootprintResolver.Resolution footprint,
            @Nullable Collection<String> deletedPaths, BuildMapRouting routing) {
        Objects.requireNonNull(footprint, "footprint");
        Objects.requireNonNull(routing, "routing");
        if (!footprint.measured()) {
            return indeterminate("the realized footprint is not measured: " + footprint.reason());
        }
        if (deletedPaths == null) {
            return indeterminate("the deleted paths of the realized change are not known");
        }
        var changed = new ArrayList<>(footprint.realizedFiles());
        var relocated = new ArrayList<>(deletedPaths);
        for (var rename : footprint.realizedRenames()) {
            changed.add(rename.from());
            changed.add(rename.to());
            relocated.add(rename.from());
            relocated.add(rename.to());
        }
        changed.addAll(deletedPaths);
        return of(changed, relocated, routing);
    }

    private static Decision indeterminate(String reason) {
        return Decision.builder().kind(Kind.INDETERMINATE).modules(List.of()).noModule(List.of())
                .unclaimed(List.of()).widenedBy(List.of()).reason(reason).build();
    }

    /**
     * Scopes a build over changed paths.
     *
     * @param changedPaths   the changed paths
     * @param relocatedPaths the deleted and renamed paths among the change; a relocated path is a changed path, also
     *                       when {@code changedPaths} does not repeat it
     * @param routing        the routes of the build map
     * @return the scope decision, {@link Kind#MODULES} or {@link Kind#WHOLE_TREE}, or {@link Kind#REFUSED} with the
     *         reason of the first refused path in path order
     * @throws NullPointerException if an argument, a path or an answer of the routing is {@code null}
     */
    public static Decision of(Collection<String> changedPaths, Collection<String> relocatedPaths,
            BuildMapRouting routing) {
        return of(changedPaths, relocatedPaths, null, routing);
    }

    /**
     * Scopes a build over the paths of recorded changes, some of which a later change may have taken back.
     * <p>
     * An unclaimed path is judged by the state of the tree, because only the tree can be repaired: one that does not
     * differ from the base at {@code HEAD} is dropped from the unclaimed paths and named in the reason. Every other
     * path is routed as before; a claimed path that was deleted or renamed widens the scope also when it is gone.
     *
     * @param changedPaths   the changed paths
     * @param relocatedPaths the deleted and renamed paths among the change; a relocated path is a changed path, also
     *                       when {@code changedPaths} does not repeat it
     * @param differingPaths the paths whose state at {@code HEAD} differs from the plan's base, both sides of a rename
     *                       among them; {@code null} when the caller cannot read them, and then every unclaimed path
     *                       counts
     * @param routing        the routes of the build map
     * @return the scope decision, as {@link #of(Collection, Collection, BuildMapRouting)} answers it
     * @throws NullPointerException if a required argument, a path or an answer of the routing is {@code null}
     */
    public static Decision of(Collection<String> changedPaths, Collection<String> relocatedPaths,
            @Nullable Collection<String> differingPaths, BuildMapRouting routing) {
        Objects.requireNonNull(changedPaths, "changedPaths");
        Objects.requireNonNull(relocatedPaths, "relocatedPaths");
        Objects.requireNonNull(routing, "routing");
        var relocated = new TreeSet<String>();
        relocatedPaths.forEach(path -> relocated.add(Objects.requireNonNull(path, "path")));
        var paths = new TreeSet<>(relocated);
        changedPaths.forEach(path -> paths.add(Objects.requireNonNull(path, "path")));
        var modules = new TreeSet<String>();
        var noModule = new ArrayList<String>();
        var unclaimed = new ArrayList<String>();
        var takenBack = new ArrayList<String>();
        var widenedBy = new ArrayList<String>();
        for (var path : paths) {
            switch (Objects.requireNonNull(routing.route(path), "route")) {
                case BuildMapRouting.Module(var moduleId) -> {
                    modules.add(moduleId);
                    if (relocated.contains(path)) {
                        widenedBy.add(path);
                    }
                }
                case BuildMapRouting.NoModule() -> noModule.add(path);
                case BuildMapRouting.Unowned() -> widenedBy.add(path);
                case BuildMapRouting.Unclaimed() ->
                    (differingPaths == null || differingPaths.contains(path) ? unclaimed : takenBack).add(path);
                case BuildMapRouting.Refused(var refusal) -> {
                    return Decision.builder().kind(Kind.REFUSED).modules(List.of()).noModule(List.of())
                            .unclaimed(List.of()).widenedBy(List.of()).reason(refusal).build();
                }
            }
        }
        var wholeTree = !widenedBy.isEmpty();
        var scoped = wholeTree
                ? "a deleted or renamed path a module claims, or a claimed path no module owns, widens the scope to"
                + " the whole tree"
                : "the modules that claim the changed paths";
        return Decision.builder()
                .kind(wholeTree ? Kind.WHOLE_TREE : Kind.MODULES)
                .modules(new ArrayList<>(modules))
                .noModule(noModule)
                .unclaimed(unclaimed)
                .widenedBy(widenedBy)
                .reason(scoped + named("; no route of the build map claims ", unclaimed)
                        + named("; unclaimed and no longer different from the base: ", takenBack))
                .build();
    }

    private static String named(String text, List<String> paths) {
        return paths.isEmpty() ? "" : text + String.join(", ", paths);
    }
}
