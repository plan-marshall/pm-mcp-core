/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.spi.ClauseSpec;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.Place;

/**
 * The clauses of the plan dialect: the keywords of the workflow language of the product that the shared core does not
 * know, each with the place it may stand at and the check of what it writes (PM-IMPL-5).
 * <p>
 * The core reads a clause into its keyword and its tokens, lets {@link #check(Clause)} decide them, keeps the clause
 * in the unit, prints it back and never reads it. The check of a clause is its decoder of {@link Clauses}: a clause
 * is admitted exactly when its decoder reads it.
 *
 * @since 0.1
 */
public enum PlanClause implements ClauseSpec {

    /** {@code derived_from <revision>} on the header line: the revision of the default unit a project unit forks. */
    DERIVED_FROM("derived_from", Place.HEADER_LINE, Clauses::derivedFrom),
    /** {@code instance <json>} above the scope: the header of a composed plan instance. */
    INSTANCE("instance", Place.VERBATIM, Clauses::instance),
    /** {@code result schema[<name>]} in the header: the schema of the result a sub-workflow returns. */
    RESULT("result", Place.HEADER, Clauses::result),
    /** {@code declare <name> = <value>} in the header: a value the unit declares. */
    DECLARE("declare", Place.HEADER, Clauses::declare),
    /** {@code decide <kind> -> ask | quorum(...)} in the header: how a decision kind is decided. */
    DECIDE("decide", Place.HEADER, Clauses::decide),
    /** {@code skill pm/<path>} on a state: the skill the state names. */
    SKILL("skill", Place.STATE, Clauses::skill),
    /** {@code facts <primitive>} on a state: the primitive that gathers the facts of the state. */
    FACTS("facts", Place.STATE, Clauses::facts),
    /** {@code fills slot.<name> from <param>} on a state: the slot the state fills. */
    FILLS("fills", Place.STATE, Clauses::fills),
    /** {@code completes <step> as <status>} on a route: the step the route completes. */
    COMPLETES("completes", Place.ROUTE, Clauses::completes),
    /** {@code depends_on_config [key=value, ...]} on a guard: the configuration the guard depends on. */
    DEPENDS_ON_CONFIG("depends_on_config", Place.GUARD, Clauses::dependsOnConfig),
    /** {@code consult role <name>} in the body of a model job: a role the job may consult. */
    CONSULT("consult", Place.STEP, Clauses::consult);

    private final String keyword;
    private final Set<Place> places;
    private final Consumer<Clause> decoder;

    PlanClause(String keyword, Place place, Consumer<Clause> decoder) {
        this.keyword = keyword;
        places = Set.of(place);
        this.decoder = decoder;
    }

    @Override
    public String keyword() {
        return keyword;
    }

    @Override
    public Set<Place> places() {
        return places;
    }

    @Override
    public List<Finding> check(Clause clause) {
        try {
            decoder.accept(clause);
            return List.of();
        } catch (Refusal refusal) {
            return List.of(refusal.finding(clause.location().resource()));
        }
    }
}
