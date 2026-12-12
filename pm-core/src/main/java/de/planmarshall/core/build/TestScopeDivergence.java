/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The pure scope-resolution and divergence classification of the ported {@code _test_scope_divergence.py}, extended with
 * the test-filter detection the Job Runtime specification states (Gate Honesty Verification, item 3).
 * <p>
 * Two readings meet here. The original classifies a scoped-versus-whole-tree outcome pair and derives which module set a
 * scoped run would cover; the specification speaks of a run whose <em>test filter flags or skipped-test properties</em>
 * excluded the tests of a modified module. This type carries both: {@link #resolve} and {@link #classifyDivergence} are
 * the ported pure functions, and {@link #detectExclusion} decides the specification's question from the invocation's
 * module scope, its test filters and its skipped-test properties. The difference between the two readings is recorded in
 * the ADR {@code core-build} takes for it.
 * <p>
 * Everything here is pure: the footprint, the build-map globs and the registered module names are supplied by the
 * caller, so no function reads the working tree, a process or a clock. An inability to determine which module covers a
 * footprint path is its own outcome and is never laundered into the benign "no divergence possible" verdict; the one
 * legitimate benign verdict is an empty footprint.
 *
 * @since 0.1
 */
@UtilityClass
public class TestScopeDivergence {

    /** The shared build-infrastructure segment whose presence makes a scoped run blind to a cross-module regression. */
    private static final String SHARED_BUILD_INFRA_SEGMENT = "script-shared/scripts/build/";

    /** The test roots this derivation recognises: this repository's root and the sibling convention. */
    private static final List<String> TEST_ROOTS = List.of("test", "tests");

    private static final String MARKETPLACE_PREFIX = "marketplace/bundles/";

    private static final String CONFTEST = "/conftest.py";

    /**
     * The result of resolving which module set a scoped test run would cover.
     *
     * @param scopedModules      the sorted, de-duplicated module set a scoped run would target
     * @param divergencePossible whether a scoped run could pass while a whole-tree run fails
     * @param recommendedTarget  the single module a scoped run may target, or {@code null} when a whole-tree run is
     *                           warranted and for the empty footprint
     * @param unresolvedPaths    every footprint entry that mapped to no registered module, in footprint order
     * @since 0.1
     */
    public record Resolution(List<String> scopedModules, boolean divergencePossible,
            @Nullable String recommendedTarget, List<String> unresolvedPaths) {

        /**
         * Validates the resolution.
         *
         * @throws IllegalArgumentException if a divergence is possible yet a scoped target is recommended, or the empty
         *                                  footprint is given a target
         */
        public Resolution {
            scopedModules = List.copyOf(scopedModules);
            unresolvedPaths = List.copyOf(unresolvedPaths);
            if (recommendedTarget != null && (divergencePossible || scopedModules.size() != 1)) {
                throw new IllegalArgumentException("a scoped target needs one module and no possible divergence");
            }
            if (recommendedTarget != null && !scopedModules.contains(recommendedTarget)) {
                throw new IllegalArgumentException("the scoped target is the single resolved module");
            }
        }
    }

    /**
     * The verdict on a scoped-versus-whole-tree outcome pair.
     *
     * @param divergent whether the scoped run passed while the whole-tree run did not
     * @param caught    whether the whole-tree route caught what the scoped run missed; equal to {@code divergent}
     * @since 0.1
     */
    public record Verdict(boolean divergent, boolean caught) {
    }

    /**
     * The test-selection facts of one invocation (Gate Honesty Verification, item 3).
     *
     * @param moduleScope         the module the invocation was scoped to, or {@code null} for the whole tree
     * @param testFilters         the test-name filters the invocation passed, empty when it passed none
     * @param skipTests           whether a skipped-test property switched the test execution off
     * @param skipTestCompilation whether a property switched the test compilation off
     * @since 0.1
     */
    @Builder
    public record Selection(@Nullable String moduleScope, List<String> testFilters, boolean skipTests,
            boolean skipTestCompilation) {

        /**
         * Validates the selection and freezes the filters.
         *
         * @throws IllegalArgumentException if the module scope is blank or a filter is blank
         */
        public Selection {
            testFilters = List.copyOf(testFilters);
            if (moduleScope != null && moduleScope.isBlank()) {
                throw new IllegalArgumentException("a selected module scope must not be blank");
            }
            for (String filter : testFilters) {
                if (filter.isBlank()) {
                    throw new IllegalArgumentException("a test filter must not be blank");
                }
            }
        }
    }

    /**
     * The verdict on whether a run's selection excluded the tests of a modified module.
     *
     * @param divergent whether the selection excluded tests of at least one modified module
     * @param reason    why it did, or {@code null} when it did not
     * @since 0.1
     */
    public record Exclusion(boolean divergent, @Nullable String reason) {

        /**
         * Validates the verdict.
         *
         * @throws IllegalArgumentException if a divergence carries no reason or a non-divergence carries one
         */
        public Exclusion {
            if (divergent != (reason != null)) {
                throw new IllegalArgumentException("a divergent selection names its reason, a clean one none");
            }
        }
    }

    /**
     * Resolves the scoped module set and whether a whole-tree run is warranted.
     *
     * @param footprint         the live footprint: the repository-relative paths a scoped run derives from
     * @param buildMapGlobs     the build map's globs; part of the caller contract, deliberately not consulted for the
     *                          span (module ownership answers a different question than build relevance)
     * @param registeredModules the registered module names; a derived name absent from them resolves to no module
     * @return the resolution
     */
    @SuppressWarnings("java:S1172") // part of the ported caller contract; the span deliberately ignores it
    public static Resolution resolve(List<String> footprint, List<String> buildMapGlobs,
            Collection<String> registeredModules) {
        Set<String> modules = new LinkedHashSet<>();
        List<String> unresolved = new ArrayList<>();
        for (String path : footprint) {
            String module = moduleForPath(path, registeredModules);
            if (module == null) {
                unresolved.add(path);
            } else {
                modules.add(module);
            }
        }
        List<String> scoped = modules.stream().sorted().toList();
        boolean sharedInfra = footprint.stream().anyMatch(TestScopeDivergence::touchesSharedInfra);
        boolean divergent = scoped.size() > 1 || sharedInfra || !unresolved.isEmpty();
        String target = !divergent && scoped.size() == 1 ? scoped.getFirst() : null;
        return new Resolution(scoped, divergent, target, unresolved);
    }

    /**
     * Classifies a scoped-versus-whole-tree outcome pair.
     *
     * @param scopedOutcome    the scoped run's outcome, {@code "success"} for a pass
     * @param wholeTreeOutcome the whole-tree run's outcome
     * @return the verdict: divergent exactly when the scoped run passed and the whole-tree run did not
     */
    public static Verdict classifyDivergence(@Nullable String scopedOutcome, @Nullable String wholeTreeOutcome) {
        boolean divergent = "success".equals(scopedOutcome) && !"success".equals(wholeTreeOutcome);
        return new Verdict(divergent, divergent);
    }

    /**
     * Whether the invocation's test selection excluded tests of a modified module.
     * <p>
     * A skipped-test property excludes every test of every module. A module-scoped run excludes the tests of every
     * modified module other than its own. A test-name filter excludes every test it does not name, so a filtered run
     * runs no module's full test population. A whole-tree run with no filter and no skip property covers the modified
     * modules; that is the matched control the detection must not flag.
     *
     * @param modifiedModules the modules the plan's realized footprint maps to
     * @param selection       the invocation's test selection
     * @return the exclusion verdict
     */
    public static Exclusion detectExclusion(Set<String> modifiedModules, Selection selection) {
        if (modifiedModules.isEmpty()) {
            return new Exclusion(false, null);
        }
        if (selection.skipTests() || selection.skipTestCompilation()) {
            return new Exclusion(true,
                    "a skipped-test property excluded the tests of the modified module(s) " + names(modifiedModules));
        }
        if (selection.moduleScope() != null && !modifiedModules.equals(Set.of(selection.moduleScope()))) {
            return new Exclusion(true, "the module-scoped run at " + selection.moduleScope()
                    + " excluded the tests of the modified module(s) " + names(modifiedModules));
        }
        if (!selection.testFilters().isEmpty()) {
            return new Exclusion(true, "the test filter(s) " + String.join(", ", selection.testFilters())
                    + " excluded tests of the modified module(s) " + names(modifiedModules));
        }
        return new Exclusion(false, null);
    }

    private static String names(Set<String> modules) {
        return String.join(", ", modules.stream().sorted().toList());
    }

    private static boolean touchesSharedInfra(String path) {
        if (path.contains(SHARED_BUILD_INFRA_SEGMENT)) {
            return true;
        }
        for (String root : TEST_ROOTS) {
            if (path.startsWith(root + "/_shared/")) {
                return true;
            }
            if (path.startsWith(root + "/") && path.endsWith(CONFTEST)) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable String moduleForPath(String path, Collection<String> registeredModules) {
        String[] segments = path.split("/");
        String derived;
        if (path.startsWith(MARKETPLACE_PREFIX) && segments.length > 3) {
            derived = segments[2];
        } else if (segments.length > 2 && TEST_ROOTS.contains(segments[0])) {
            derived = segments[1];
        } else {
            return null;
        }
        return registeredModules.contains(derived) ? derived : null;
    }
}
