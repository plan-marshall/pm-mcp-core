/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.verify.AxisVariants;

/**
 * The closed registry of the designable workflow units (Workflow DSL § Designable Workflow Units, item 1): every unit
 * name it lists is {@link Verdict#DESIGNABLE}, every other unit identifier is {@link Verdict#COMPILED_ONLY}. The
 * designable set holds the phase sub-workflows, the land lane, the sub-workflow units, the remediation units
 * ({@code remediation.*}) and the variants of the plan behaviour axes' closed lists; a recipe workflow is designable by
 * its recipe key unless the key belongs to a built-in or domain recipe ({@link #recipeVerdict}).
 * <p>
 * A name may be the unit identifier ({@code git.commit_and_push}, {@code landing.pull-request}) or its canonical
 * unit-file name ({@code git-commit-and-push.pmwf}, {@code landing-pull-request.pmwf}); both answer the same verdict
 * and {@link #fileName(String)} maps an identifier to the canonical file name in the unit stores.
 * <p>
 * The registry is the one source of the designable set: the loaders' project-ownable files, the {@link UnitNames}
 * refusals and the chat contract read it here rather than restating a list.
 *
 * @since 0.1
 */
@UtilityClass
public class DesignableUnits {

    /** The suffix of a unit file name; stripped before a name is answered. */
    public static final String FILE_SUFFIX = ".pmwf";

    /** The prefix of the remediation policy units. */
    public static final String REMEDIATION_PREFIX = "remediation.";

    /** The prefix of a remediation policy unit's canonical file name. */
    public static final String REMEDIATION_FILE_PREFIX = "remediation-";

    /**
     * The verdict of a unit name.
     *
     * @since 0.1
     */
    public enum Verdict {

        /** The unit may be designed, placed and resolved by level. */
        DESIGNABLE,

        /** The unit is compiled only, never designed, placed or resolved by level. */
        COMPILED_ONLY
    }

    /** The closed set of designable unit identifiers, in phase order. */
    private static final Set<String> DESIGNED = designed();

    /** The canonical file-name stems of {@link #DESIGNED}. */
    private static final Set<String> DESIGNED_FILES = DESIGNED.stream().map(DesignableUnits::canonicalStem)
            .collect(Collectors.toCollection(LinkedHashSet::new));

    private static Set<String> designed() {
        var names = new LinkedHashSet<String>(Phase.unitIds());
        names.addAll(List.of("land", "sanity-check", "git.commit_and_push", "replan",
                "adjudicate.decisions"));
        names.addAll(AxisVariants.all());
        return Collections.unmodifiableSet(new LinkedHashSet<>(names));
    }

    private static String stripSuffix(String name) {
        return name.endsWith(FILE_SUFFIX) ? name.substring(0, name.length() - FILE_SUFFIX.length()) : name;
    }

    private static String canonicalStem(String name) {
        return stripSuffix(name).replace('.', '-').replace('_', '-');
    }

    /**
     * @param name a unit identifier or its canonical unit-file name, with or without the {@value #FILE_SUFFIX} suffix
     * @return {@link Verdict#DESIGNABLE} when the registry lists the unit, {@link Verdict#COMPILED_ONLY} otherwise
     * @throws NullPointerException if the name is {@code null}
     */
    public static Verdict verdict(String name) {
        Objects.requireNonNull(name, "name");
        var stem = stripSuffix(name);
        if (stem.startsWith(REMEDIATION_PREFIX)) {
            return stem.length() > REMEDIATION_PREFIX.length() ? Verdict.DESIGNABLE : Verdict.COMPILED_ONLY;
        }
        if (stem.startsWith(REMEDIATION_FILE_PREFIX)) {
            return stem.length() > REMEDIATION_FILE_PREFIX.length() ? Verdict.DESIGNABLE : Verdict.COMPILED_ONLY;
        }
        return DESIGNED.contains(stem) || DESIGNED_FILES.contains(stem) ? Verdict.DESIGNABLE : Verdict.COMPILED_ONLY;
    }

    /**
     * @param name a unit identifier or its canonical unit-file name
     * @return the canonical unit-file name ({@code <stem>.pmwf}) the unit store reads the unit from
     * @throws NullPointerException if the name is {@code null}
     */
    public static String fileName(String name) {
        return canonicalStem(Objects.requireNonNull(name, "name")) + FILE_SUFFIX;
    }

    /**
     * @param unitId a unit identifier
     * @return {@code true} when the unit is designable
     * @throws NullPointerException if the unit identifier is {@code null}
     */
    public static boolean isDesignable(String unitId) {
        return verdict(unitId) == Verdict.DESIGNABLE;
    }

    /**
     * @return the closed set of designable unit identifiers, in phase order
     */
    public static Set<String> designable() {
        return DESIGNED;
    }

    /**
     * The verdict of a recipe workflow, named by its recipe key: the workflow of a built-in or domain recipe is
     * compiled only, a machine's or project recipe's workflow is designable.
     *
     * @param recipeKey          the recipe key
     * @param compiledRecipeKeys the keys of the built-in and domain recipes compiled into the binary
     * @return {@link Verdict#COMPILED_ONLY} for a compiled recipe key, {@link Verdict#DESIGNABLE} otherwise
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Verdict recipeVerdict(String recipeKey, Collection<String> compiledRecipeKeys) {
        Objects.requireNonNull(recipeKey, "recipeKey");
        Objects.requireNonNull(compiledRecipeKeys, "compiledRecipeKeys");
        for (var compiled : compiledRecipeKeys) {
            Objects.requireNonNull(compiled, "compiled recipe key");
        }
        return compiledRecipeKeys.contains(recipeKey) ? Verdict.COMPILED_ONLY : Verdict.DESIGNABLE;
    }
}
