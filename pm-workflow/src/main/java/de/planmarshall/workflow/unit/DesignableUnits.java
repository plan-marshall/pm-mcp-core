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
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.verify.AxisVariants;
import lombok.experimental.UtilityClass;

/**
 * The closed registry of the designable workflow units (Workflow DSL § Designable Workflow Units, item 1): every unit
 * name it lists is {@link Verdict#DESIGNABLE}, every other unit identifier is {@link Verdict#COMPILED_ONLY}. The
 * designable set holds the phase sub-workflows, the land lane, the sub-workflow units, the remediation units
 * ({@code remediation.*}) and the variants of the plan behaviour axes' closed lists; a recipe workflow is designable by
 * its recipe key unless the key belongs to a built-in or domain recipe ({@link #recipeVerdict}).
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

    /** The closed set of designable unit identifiers. */
    private static final Set<String> DESIGNED = designed();

    private static Set<String> designed() {
        var names = new LinkedHashSet<String>(Phase.unitIds());
        names.addAll(Set.of("land", "sanity-check", "git.commit_and_push", "replan", "adjudicate.decisions"));
        names.addAll(AxisVariants.all());
        return Set.copyOf(names);
    }

    /**
     * @param name a unit identifier, or a unit file name with its {@value #FILE_SUFFIX} suffix
     * @return {@link Verdict#DESIGNABLE} when the registry lists the unit, {@link Verdict#COMPILED_ONLY} otherwise
     * @throws NullPointerException if the name is {@code null}
     */
    public static Verdict verdict(String name) {
        Objects.requireNonNull(name, "name");
        var unitId = name.endsWith(FILE_SUFFIX) ? name.substring(0, name.length() - FILE_SUFFIX.length()) : name;
        if (unitId.startsWith(REMEDIATION_PREFIX)) {
            return unitId.length() > REMEDIATION_PREFIX.length() && !unitId.equals(REMEDIATION_PREFIX)
                    ? Verdict.DESIGNABLE : Verdict.COMPILED_ONLY;
        }
        return DESIGNED.contains(unitId) ? Verdict.DESIGNABLE : Verdict.COMPILED_ONLY;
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
