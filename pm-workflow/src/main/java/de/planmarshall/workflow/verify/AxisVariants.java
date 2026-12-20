/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The closed lists of the plan behaviour axes' variants (Workflow DSL § Plan Behaviour Axes): an axis's variants are a
 * closed list, a variant is changed, never added. The one definition of the three lists, shared by the designable
 * units registry, the compiled invariant {@link InvariantId#INV_AXIS_1} and {@link de.planmarshall.workflow.plan.PlanFacts}.
 *
 * @since 0.1
 */
public final class AxisVariants {

    /** The landing axis: how a plan lands. */
    public static final String LANDING = "landing";

    /** The method axis: how a plan orders implementing and testing tasks. */
    public static final String METHOD = "method";

    /** The asking axis: where a plan waits for the operator. */
    public static final String ASKING = "ask";

    /** The closed variants of the landing axis. */
    public static final List<String> LANDING_VARIANTS = List.of("landing.pull-request", "landing.main", "landing.files");

    /** The closed variants of the method axis. */
    public static final List<String> METHOD_VARIANTS = List.of(DeclarationBounds.METHOD_TEST_FIRST,
            DeclarationBounds.METHOD_TESTS_AFTER);

    /** The closed variants of the asking axis. */
    public static final List<String> ASKING_VARIANTS = List.of(DeclarationBounds.ASK_EVERY_PHASE,
            DeclarationBounds.ASK_KEY_POINTS, DeclarationBounds.ASK_QUESTIONS_ONLY);

    private static final Map<String, List<String>> BY_AXIS = Map.of(LANDING, LANDING_VARIANTS, METHOD, METHOD_VARIANTS,
            ASKING, ASKING_VARIANTS);

    private AxisVariants() {
    }

    /**
     * @param unitId the identifier of a unit
     * @return the axis name ({@code landing}, {@code method} or {@code ask}) whose closed list holds the variant;
     *         empty for any other unit
     */
    public static Optional<String> axisOf(String unitId) {
        Objects.requireNonNull(unitId, "unitId");
        return BY_AXIS.entrySet().stream().filter(entry -> entry.getValue().contains(unitId))
                .map(Map.Entry::getKey).findFirst();
    }

    /**
     * @param unitId the identifier of a unit
     * @return {@code true} when the unit is a variant of one of the closed axis lists
     */
    public static boolean isVariant(String unitId) {
        return axisOf(unitId).isPresent();
    }

    /**
     * @return the names of the three closed axes, in axis order
     */
    public static List<String> axes() {
        return List.of(LANDING, METHOD, ASKING);
    }

    /**
     * @return every variant of the three closed lists, in axis order
     */
    public static List<String> all() {
        return Stream.of(LANDING_VARIANTS, METHOD_VARIANTS, ASKING_VARIANTS)
                .flatMap(List::stream).toList();
    }
}
