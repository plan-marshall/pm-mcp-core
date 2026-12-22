/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.ProtectedPaths;
import de.planmarshall.core.store.ScopeType;
import de.planmarshall.provider.git.primitive.StagingSets.StagingSet;

/**
 * The footprint check a commit runs before anything is staged (PM-WF-16, Stage 4): (1) no dirty path of the target
 * checkout lies outside the staging set of its scope, (2) no pinned build file changed, (3) for a plan on a platform
 * that confines no job, no path of the main checkout was changed, and (4) for a plan a commit touching a protected path
 * without an accepted diff is a breach of kind {@code protected_path}. The first half is judged here from the staging
 * set; the other breaches are the ones the commit site observed.
 * <p>
 * Check 4 applies to a plan's commit only ({@link ScopeType#PLAN}, F-2): an epic commit of {@code .marshall/epics/**}
 * and a workspace commit of {@code .marshall/config/**} are never protected-path breaches. The matcher
 * ({@link ProtectedPaths}) judges every changed path with the effective hooks directory and the admitted server-written
 * files the site hands in; a matched protected path breaches unless an accepted {@link ProtectedDiffAcceptance} names
 * that path and the digest of its current diff, so an acceptance covers exactly the accepted diff and a later different
 * change asks again. A path the outline declares lifts nothing: the check takes no declaration.
 * <p>
 * Whether check (3) applies is the commit site's decision, not this type's: under enforced confinement the site reports
 * no main-checkout breach, and this type stays a pure judge of the breaches it receives. Confinement removes the project
 * root and every entry that contains it from a worker's write set; a {@code writer} keeps an inside-root
 * {@code write_paths} entry only inside its plan worktree or {@code .marshall/local/temp/}, and a plan worktree below
 * the root is taken as given, so a worktree the caller names inside the project root outside {@code .marshall/local/}
 * is the part the dropped check no longer sees.
 * <p>
 * A violation names the offending files, bounded to {@value #OFFENDING_FILES_LIMIT} names with the total count; for a
 * protected-path breach the diff digest of each named path travels beside them, bounded the same way. Where more
 * offenders exist than the bound names, the protected paths are named before the boundary offenders, so a breach of kind
 * {@code protected_path} always carries at least one protected path and its diff; {@code offendingCount} minus the
 * named files is the number left out.
 *
 * @since 0.1
 */
@UtilityClass
public final class FootprintBoundary {

    /** The most offending files a violation names. */
    public static final int OFFENDING_FILES_LIMIT = 50;

    /**
     * The inputs of the protected-path check, reported by the commit site without matching anything itself.
     *
     * @param changedPathDiffs           the changed repository-relative paths with the digest of each path's diff
     * @param changedPathContentDigests  the changed repository-relative paths with the digest of their current content
     * @param acceptedProtectedDiffs     the operator's accepted protected diffs
     * @param effectiveHooksDirectory    the effective {@code core.hooksPath} directory, or {@code null} when none is
     *                                   set
     * @param admittedServerFiles        the server-written files admitted under {@code .marshall/sanity/<check>.json}
     * @since 0.1
     */
    @Builder
    public record ProtectedPathInputs(Map<String, String> changedPathDiffs,
    Map<String, String> changedPathContentDigests, List<ProtectedDiffAcceptance> acceptedProtectedDiffs,
    @Nullable String effectiveHooksDirectory, List<ProtectedPaths.AdmittedServerFile> admittedServerFiles) {

        /**
         * @param changedPathDiffs          the changed paths and their diff digests
         * @param changedPathContentDigests the changed paths and their content digests
         * @param acceptedProtectedDiffs    the accepted diffs
         * @param effectiveHooksDirectory   the effective hooks directory, or {@code null}
         * @param admittedServerFiles       the admitted server-written files
         * @throws NullPointerException if a collection or map is {@code null}
         */
        public ProtectedPathInputs {
            changedPathDiffs = Map.copyOf(Objects.requireNonNull(changedPathDiffs, "changedPathDiffs"));
            changedPathContentDigests = Map
                    .copyOf(Objects.requireNonNull(changedPathContentDigests, "changedPathContentDigests"));
            acceptedProtectedDiffs = List
                    .copyOf(Objects.requireNonNull(acceptedProtectedDiffs, "acceptedProtectedDiffs"));
            admittedServerFiles = List.copyOf(Objects.requireNonNull(admittedServerFiles, "admittedServerFiles"));
        }

        /**
         * @return inputs with no changed path, no acceptance, no hooks directory and no admitted file
         */
        public static ProtectedPathInputs none() {
            return new ProtectedPathInputs(Map.of(), Map.of(), List.of(), null, List.of());
        }
    }

    /**
     * Judges the footprint check.
     *
     * @param stagingSet           the staging set of the scope; its {@code outside} paths break the worktree boundary
     * @param pinnedFilesChanged   the pinned build files that changed in the target checkout
     * @param mainCheckoutBreaches the paths of the main checkout a plan changed, as the site reports them where the
     *                             platform confines no job; empty under enforced confinement and for any other scope
     * @param scopeType            the type of the scope that commits; the protected-path check applies to a plan only
     * @param protectedPaths       the protected-path check's inputs, reported by the commit site
     * @return {@link Within} when nothing breaks the boundary, else {@link Violated} naming the offending files
     */
    public static Verdict check(StagingSet stagingSet, Collection<String> pinnedFilesChanged,
            Collection<String> mainCheckoutBreaches, ScopeType scopeType, ProtectedPathInputs protectedPaths) {
        Objects.requireNonNull(stagingSet, "stagingSet");
        Objects.requireNonNull(pinnedFilesChanged, "pinnedFilesChanged");
        Objects.requireNonNull(mainCheckoutBreaches, "mainCheckoutBreaches");
        Objects.requireNonNull(scopeType, "scopeType");
        Objects.requireNonNull(protectedPaths, "protectedPaths");
        var offending = new TreeSet<>(stagingSet.outside());
        offending.addAll(pinnedFilesChanged);
        offending.addAll(mainCheckoutBreaches);
        var protectedBreaches = protectedBreaches(scopeType, stagingSet, protectedPaths);
        if (offending.isEmpty() && protectedBreaches.isEmpty()) {
            return new Within();
        }
        var kind = protectedBreaches.isEmpty() ? Kind.BOUNDARY : Kind.PROTECTED_PATH;
        var allOffending = new TreeSet<>(offending);
        allOffending.addAll(protectedBreaches.keySet());
        var bounded = bounded(protectedBreaches.keySet(), allOffending);
        var pathDiffs = new LinkedHashMap<String, String>();
        for (var path : bounded) {
            if (protectedBreaches.containsKey(path)) {
                pathDiffs.put(path, protectedBreaches.get(path));
            }
        }
        return new Violated(bounded, allOffending.size(), kind, pathDiffs);
    }

    /**
     * Names at most {@value #OFFENDING_FILES_LIMIT} offenders, the protected paths first: a breach of kind
     * {@code protected_path} never loses its protected paths to boundary offenders that sort before them. The named
     * files stay sorted.
     */
    private static List<String> bounded(Collection<String> protectedOffenders, Collection<String> allOffending) {
        var named = new TreeSet<String>();
        protectedOffenders.stream().sorted().limit(OFFENDING_FILES_LIMIT).forEach(named::add);
        for (var offender : allOffending) {
            if (named.size() >= OFFENDING_FILES_LIMIT) {
                break;
            }
            named.add(offender);
        }
        return List.copyOf(named);
    }

    private static Map<String, String> protectedBreaches(ScopeType scopeType, StagingSet stagingSet,
            ProtectedPathInputs protectedPaths) {
        var breaches = new TreeMap<String, String>();
        if (scopeType != ScopeType.PLAN) {
            return breaches;
        }
        var inputs = new ProtectedPaths.MatchInputs(protectedPaths.effectiveHooksDirectory(),
                protectedPaths.admittedServerFiles(), protectedPaths.changedPathContentDigests());
        var changedPaths = new TreeSet<>(protectedPaths.changedPathDiffs().keySet());
        changedPaths.addAll(stagingSet.staged());
        breaches.putAll(ProtectedDiffAcceptance.unacceptedDiffs(changedPaths, protectedPaths.changedPathDiffs(),
                protectedPaths.acceptedProtectedDiffs(), inputs));
        return breaches;
    }

    /**
     * The kind of a footprint breach.
     *
     * @since 0.1
     */
    public enum Kind {
        /** A boundary breach: a path outside the staging set or the worktree, a pinned file or the main checkout. */
        BOUNDARY("boundary"),
        /** A plan's commit touching a protected path without an acceptance covering its current diff. */
        PROTECTED_PATH("protected_path");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the wire name of the breach kind
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The verdict of the footprint check.
     *
     * @since 0.1
     */
    public sealed interface Verdict permits Within, Violated {
    }

    /**
     * Nothing breaks the boundary.
     *
     * @since 0.1
     */
    public record Within() implements Verdict {
    }

    /**
     * The boundary is broken.
     *
     * @param offendingFiles    the offending files, sorted, at most {@value FootprintBoundary#OFFENDING_FILES_LIMIT}
     * @param offendingCount    the number of all offending files, at least the size of {@code offendingFiles}
     * @param kind              the kind of the breach
     * @param protectedPathDiffs the diff digest of each named protected path, bounded with the offending files; empty
     *                          for a boundary-only breach
     * @since 0.1
     */
    @Builder
    public record Violated(List<String> offendingFiles, int offendingCount, Kind kind,
    Map<String, String> protectedPathDiffs) implements Verdict {

        /**
         * @param offendingFiles     the offending files, copied
         * @param offendingCount     the number of all offending files
         * @param kind               the kind of the breach
         * @param protectedPathDiffs the protected paths' diff digests, copied and unmodifiable
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the list is empty, longer than the limit or longer than the count, if a
         *                                  boundary breach names a diff, or a diff names a path outside the offending
         *                                  files
         */
        public Violated {
            offendingFiles = List.copyOf(Objects.requireNonNull(offendingFiles, "offendingFiles"));
            Objects.requireNonNull(kind, "kind");
            var diffs = Objects.requireNonNull(protectedPathDiffs, "protectedPathDiffs");
            if (offendingFiles.isEmpty() || offendingFiles.size() > OFFENDING_FILES_LIMIT
                    || offendingCount < offendingFiles.size()) {
                throw new IllegalArgumentException("offendingFiles must name 1 to %d of the %d offending files"
                        .formatted(OFFENDING_FILES_LIMIT, offendingCount));
            }
            if (kind == Kind.BOUNDARY && !diffs.isEmpty()) {
                throw new IllegalArgumentException("a boundary breach names no protected path diff");
            }
            if (!offendingFiles.containsAll(diffs.keySet())) {
                throw new IllegalArgumentException("protectedPathDiffs must name only bounded offending files");
            }
            protectedPathDiffs = Collections.unmodifiableMap(new LinkedHashMap<>(diffs));
        }
    }
}
