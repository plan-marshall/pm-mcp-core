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

import java.util.Collection;
import java.util.List;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.cuioss.workflow.dsl.TextFormat;
import de.cuioss.workflow.model.Location;
import de.cuioss.workflow.spi.Built;
import de.cuioss.workflow.spi.ClauseSpec;
import de.cuioss.workflow.spi.Dialect;
import de.cuioss.workflow.spi.Finding;
import de.planmarshall.workflow.unit.VerificationContext;
import de.planmarshall.workflow.verify.check.PlanVocabulary;

/**
 * The plan dialect: the one value that tells the shared workflow core what the workflow language of the product adds
 * to the text format of the core (PM-IMPL-5).
 * <p>
 * It is assembled from parts, so that a test can build it without one of them and see what then fails. It sets the
 * spelling of {@link PlanSpelling}, so the core writes the tokens it does not read as the printer of the product does.
 * The subject and the effect of the dialect are {@link Object} until the engine runs on the core; reading, verifying
 * and printing a unit ask for neither.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanDialect {

    /**
     * Builds the plan dialect for reading and printing: the words, the options, the clauses, the step kinds and the
     * atoms a unit text writes by a keyword. It names no action and no predicate, because the parser and the printer
     * of the core ask for neither.
     *
     * @return the dialect
     * @throws IllegalStateException if the core refuses the parts; a defect of this package, never of a unit
     */
    public static Dialect<Object, Object> create() {
        return assemble(List.of(PlanClause.values()), null);
    }

    /**
     * Builds the plan dialect for verifying: the reading dialect, with every registered primitive as an action and
     * as a predicate, and with the outcomes of the step kinds read from the registries of the product.
     *
     * @param context the registries of the product
     * @return the dialect
     * @throws IllegalStateException if the core refuses the parts
     */
    public static Dialect<Object, Object> create(VerificationContext context) {
        return assemble(List.of(PlanClause.values()), context);
    }

    /**
     * Builds the dialect with the given clauses.
     *
     * @param clauses the clauses of the dialect
     * @param context the registries of the product, or {@code null} for the reading dialect
     * @return the dialect
     * @throws IllegalStateException if the core refuses the parts
     */
    static Dialect<Object, Object> assemble(Collection<? extends ClauseSpec> clauses,
            @Nullable VerificationContext context) {
        var builder = Dialect.<Object, Object>builder()
                .words(PlanWords.words())
                .options(PlanWords.options())
                .spelling(PlanSpelling.INSTANCE)
                .otherFormat(PlanDialect::otherFormat)
                .enteredByClient((unit, state) -> PlanVocabulary.ABORT_TERMINALS.contains(state.id()));
        clauses.forEach(builder::clause);
        for (var kind : PlanStepKind.Kind.values()) {
            builder.stepKind(new PlanStepKind(kind, context));
        }
        PlanAtom.keywords().forEach(builder::atom);
        if (context != null) {
            PrimitiveAction.of(context.registry()).forEach(builder::action);
            context.registry().ids().forEach(id -> builder.atom(PlanAtom.predicate(id)));
        }
        return switch (builder.build()) {
            case Built.Ready<Object, Object>(var dialect) -> dialect;
            case Built.Refused<Object, Object>(var findings) ->
                throw new IllegalStateException("the plan dialect is refused: " + findings);
        };
    }

    private static Finding otherFormat(int format, Location location) {
        var older = format < TextFormat.VERSION;
        var rule = older ? PlanRules.FORMAT_OUTDATED : PlanRules.FORMAT_NEWER;
        var comparison = older ? "older" : "newer";
        return Finding.error(rule, location, "the unit declares format %d, %s than format %d this program reads"
                .formatted(format, comparison, TextFormat.VERSION));
    }
}
