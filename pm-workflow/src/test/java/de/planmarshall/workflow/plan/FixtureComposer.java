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

import java.util.Map;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.FootprintResolver;
import de.planmarshall.workflow.plan.LandingVariantValidation.Project;
import de.planmarshall.workflow.unit.UnitLoadResult;
import de.planmarshall.workflow.unit.UnitResolver;

/**
 * A test fixture around {@link PlanInstanceComposer}: a composition of a request whose units are supplied inline
 * passes an empty resolver, so the request's own units and references stand unchanged. Cases about resolution pass
 * their resolver explicitly and reach the production overloads.
 */
final class FixtureComposer {

    private static final UnitResolver UNRESOLVED = unresolved();

    private final PlanInstanceComposer composer;

    FixtureComposer(PlanInstanceComposer composer) {
        this.composer = Objects.requireNonNull(composer, "composer");
    }

    PlanInstanceComposer composer() {
        return composer;
    }

    CompositionResult compose(CompositionRequest request) {
        return composer.compose(request, UNRESOLVED);
    }

    CompositionResult compose(CompositionRequest request, UnitResolver resolver) {
        return composer.compose(request, resolver);
    }

    CompositionResult compose(CompositionRequest request, @Nullable Project project) {
        return composer.compose(request, project, UNRESOLVED);
    }

    CompositionResult composeRealized(CompositionRequest request, FootprintResolver.Resolution footprint) {
        return composer.composeRealized(request, footprint, null, UNRESOLVED);
    }

    private static UnitResolver unresolved() {
        return switch (UnitResolver.of(Map.of(), UnitLoadResult.verified(Map.of()),
                UnitLoadResult.verified(Map.of()))) {
            case UnitResolver.Accepted(var resolver) -> resolver;
            case UnitResolver.Refused refused -> throw new AssertionError("the empty fixture levels refuse: "
                    + refused.level());
        };
    }
}
