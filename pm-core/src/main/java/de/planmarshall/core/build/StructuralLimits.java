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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The structural scope limits of the checked analysis kinds, ported from {@code _gate_coverage.py} (Job Runtime § Gate
 * Honesty Verification, item 2).
 * <p>
 * A limit is a property of the ANALYSIS, never of its scope: type checking decides type consistency and therefore cannot
 * decide whether a well-typed value is the correct one, test execution says nothing about inputs no test supplies, and a
 * structural linter checks the shape of a document and never whether a documented claim is true. Widening the scope does
 * not reach those defect classes and re-running does not cure them, which is why {@link GateCoverage#COMPLETE} carries
 * them: a narrow gate's green reads as whole-tree assurance without them.
 * <p>
 * The limits are keyed by the analysis-kind stem of a recorded dimension (the text before its bracketed scope suffix) and
 * derived from the dimensions a run ACTUALLY recorded. A kind with no registered limit is rendered as {@link #UNKNOWN},
 * never omitted: an omitted kind makes the block read as exhaustive over an analysis nobody characterised.
 *
 * @since 0.1
 */
@UtilityClass
public class StructuralLimits {

    /** The value recorded for an analysis kind no limit is registered for. */
    public static final String UNKNOWN = "UNKNOWN";

    private static final String SCOPE_SUFFIX = " [";

    private static final Map<String, AnalysisLimit> REGISTRY = registry();

    /**
     * What one kind of analysis does and what it therefore cannot evaluate.
     *
     * @param analysis        the analysis the dimension performs, in one clause
     * @param cannotEvaluate  the defect class that analysis structurally cannot reach
     * @since 0.1
     */
    public record AnalysisLimit(String analysis, String cannotEvaluate) {

        /**
         * Validates the limit.
         *
         * @throws IllegalArgumentException if either part is blank
         */
        public AnalysisLimit {
            if (analysis.isBlank() || cannotEvaluate.isBlank()) {
                throw new IllegalArgumentException("an analysis limit states both parts");
            }
        }
    }

    /**
     * Strips a recorded dimension's bracketed per-run scope suffix.
     *
     * @param dimension the dimension label as recorded on the boundary
     * @return the analysis-kind stem
     */
    public static String stem(String dimension) {
        var start = dimension.indexOf(SCOPE_SUFFIX);
        return (start < 0 ? dimension : dimension.substring(0, start)).strip();
    }

    /**
     * @param analysisKind the analysis-kind stem
     * @return the registered limit, or empty when the kind is not characterised
     */
    public static Optional<AnalysisLimit> limit(String analysisKind) {
        return Optional.ofNullable(REGISTRY.get(analysisKind));
    }

    /**
     * @return every registered analysis kind in registration order
     */
    public static Set<String> registeredKinds() {
        return new LinkedHashSet<>(REGISTRY.keySet());
    }

    /**
     * Pairs the checked dimensions with their limits, one entry per distinct analysis kind in first-appearance order.
     *
     * @param checkedDimensions the boundary's checked labels, scope suffixes included
     * @return the rendered limit per distinct kind, {@link #UNKNOWN} when none is registered
     */
    public static Map<String, String> forDimensions(List<String> checkedDimensions) {
        Map<String, String> limits = new LinkedHashMap<>();
        for (String dimension : checkedDimensions) {
            var stem = stem(dimension);
            limits.computeIfAbsent(stem, kind -> limit(kind).map(StructuralLimits::render).orElse(UNKNOWN));
        }
        return limits;
    }

    /**
     * Renders one limit as the sentence the facts carry.
     *
     * @param limit the limit
     * @return the rendered sentence
     */
    public static String render(AnalysisLimit limit) {
        return limit.analysis() + "; it cannot evaluate " + limit.cannotEvaluate();
    }

    private static Map<String, AnalysisLimit> registry() {
        Map<String, AnalysisLimit> limits = new LinkedHashMap<>();
        limits.put("mypy(production)", new AnalysisLimit(
                "infers and checks type consistency across declarations, call sites and returns",
                "whether a well-typed value is the correct one. A binary read of a three-valued observable type-checks "
                        + "exactly as the three-way read does, so coercing an unknown into a positive passes this "
                        + "dimension"));
        limits.put("mypy(test)", new AnalysisLimit(
                "checks type consistency across the test tree",
                "whether a well-typed test asserts anything meaningful. A test driven by a stub that encodes the "
                        + "retired behaviour type-checks and passes, so it cannot show that the test exercises the real "
                        + "code path"));
        limits.put("ruff", new AnalysisLimit(
                "matches the enabled lint-rule set against the AST",
                "any defect no enabled rule encodes, and the semantics of the code its patterns do match — a rule "
                        + "family absent from the select list is not a clean result, it is an un-asked question"));
        limits.put("SPDX headers", new AnalysisLimit(
                "checks that each in-scope file carries the literal header line",
                "anything whatsoever about the file content below that line"));
        limits.put("plugin-doctor", new AnalysisLimit(
                "statically lints marketplace structure, frontmatter, and skill-body shape",
                "whether a documented claim is true. It checks that a workflow doc has the required shape, never that "
                        + "the remedy the doc prescribes is reachable, is invoked, or describes what the code does"));
        limits.put("module-tests", new AnalysisLimit(
                "executes the tests that exist",
                "behaviour under inputs no test supplies. A green suite is evidence about the cases it encodes and is "
                        + "silent on every other one, so it cannot distinguish \"correct\" from \"never exercised\""));
        return Collections.unmodifiableMap(new LinkedHashMap<>(limits));
    }
}
