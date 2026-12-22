/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;


import lombok.Builder;

import de.planmarshall.core.store.AuditCodec;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.plan.UnitReference;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The thresholds and the budget of re-planning (PM-WF-17), read from the unit {@code replan} a plan instance binds by
 * its digest: team-owned declarations of the unit, set by no operator key, so one declaration serves every checkpoint
 * of the plan and a later edit of the unit reaches a plan only with a new instance version.
 * <p>
 * The declarations are bounded by the compiled schema of {@link DeclarationBounds}; a unit beyond a bound is refused
 * with the unit named, as a value.
 *
 * @param replanBudget            the re-planning tasks per plan; {@code 0} sends every trigger to its fallback
 * @param conflictMinFiles        the conflicted files of a trial merge that raise {@code merge_conflict}
 * @param prerequisiteWaitSeconds the bound of a wait for a prerequisite, counted from its persisted start
 * @param unitDigest              the SHA-256 of the bound unit text, the source of every measurement against them
 * @since 0.1
 */
@Builder
public record ReplanDeclarations(int replanBudget, int conflictMinFiles, int prerequisiteWaitSeconds,
String unitDigest) {

    /** The declaration of the re-planning tasks per plan. */
    public static final String REPLAN_BUDGET = "replan_budget";

    /** The declaration of the conflicted files that raise {@code merge_conflict}. */
    public static final String CONFLICT_MIN_FILES = "conflict_min_files";

    /** The declaration of the bound of a prerequisite wait. */
    public static final String PREREQUISITE_WAIT_SECONDS = "prerequisite_wait_seconds";

    /** The refusal of an instance that binds no {@code replan} unit or whose bound text is not stored. */
    public static final String UNIT_NOT_BOUND = "unit_not_bound";

    /**
     * @throws NullPointerException if the digest is {@code null}
     */
    public ReplanDeclarations {
        Objects.requireNonNull(unitDigest, "unitDigest");
    }

    /** What reading the declarations of the bound unit gave. */
    public sealed interface Reading permits Read, Refused {
    }

    /**
     * @param declarations the declarations of the bound unit
     */
    public record Read(ReplanDeclarations declarations) implements Reading {
    }

    /**
     * @param code   {@link DeclarationBounds#DECLARATION_INVALID} or {@link #UNIT_NOT_BOUND}
     * @param unit   the unit refused, {@code replan}
     * @param digest the digest the instance binds; empty when it binds none
     * @param detail what was refused, one entry per finding
     */
    @Builder
    public record Refused(String code, String unit, String digest, List<String> detail) implements Reading {

        /**
         * Copies the detail.
         */
        public Refused {
            detail = List.copyOf(detail);
        }
    }

    /**
     * Reads the declarations from the {@code replan} unit a plan instance binds.
     *
     * @param boundSubUnits the sub-units the header of the instance in force binds, each with its digest
     * @param storedText reads the stored text of a sub-unit by its digest, as the plan-instance store keeps it
     * @return the declarations, or the refusal with the unit named
     */
    public static Reading read(List<UnitReference> boundSubUnits, Function<String, Optional<String>> storedText) {
        Objects.requireNonNull(boundSubUnits, "boundSubUnits");
        Objects.requireNonNull(storedText, "storedText");
        var bound = boundSubUnits.stream()
                .filter(reference -> DeclarationBounds.REPLAN_UNIT.equals(reference.unit())).findFirst();
        if (bound.isEmpty()) {
            return new Refused(UNIT_NOT_BOUND, DeclarationBounds.REPLAN_UNIT, "",
                    List.of("the plan instance binds no unit 'replan'"));
        }
        var digest = bound.map(UnitReference::digest).orElseThrow();
        var text = storedText.apply(digest).filter(stored -> AuditCodec.sha256Hex(stored.getBytes(StandardCharsets.UTF_8)).equals(digest));
        if (text.isEmpty()) {
            return new Refused(UNIT_NOT_BOUND, DeclarationBounds.REPLAN_UNIT, digest,
                    List.of("the text of the bound unit 'replan' is not stored under its digest"));
        }
        return switch (WorkflowParser.parse(DeclarationBounds.REPLAN_UNIT + ".pmwf", text.get(), UnitOrigin.PROJECT)) {
            case ParseResult.Parsed(var definition) -> of(definition, digest);
            case ParseResult.Refused(var diagnostic) -> new Refused(DeclarationBounds.DECLARATION_INVALID,
                    DeclarationBounds.REPLAN_UNIT, digest, List.of(diagnostic.toString()));
        };
    }

    /**
     * Reads the declarations of a parsed {@code replan} unit against their compiled bounds.
     *
     * @param unit   the tree of the unit
     * @param digest the SHA-256 of its text
     * @return the declarations, or the refusal naming every declaration beyond its bound
     */
    public static Reading of(WorkflowDefinition unit, String digest) {
        Objects.requireNonNull(unit, "unit");
        var findings = DeclarationBounds.check(unit);
        if (!DeclarationBounds.REPLAN_UNIT.equals(unit.id()) || !findings.isEmpty()) {
            var detail = findings.isEmpty() ? List.of("the unit '%s' is not the unit 'replan'".formatted(unit.id()))
                    : findings.stream().map(DeclarationBounds.Finding::message).toList();
            return new Refused(DeclarationBounds.DECLARATION_INVALID, unit.id(), digest, detail);
        }
        return new Read(new ReplanDeclarations(number(unit, REPLAN_BUDGET), number(unit, CONFLICT_MIN_FILES),
                number(unit, PREREQUISITE_WAIT_SECONDS), digest));
    }

    private static int number(WorkflowDefinition unit, String name) {
        if (unit.declarations().get(name).value() instanceof CallValue.IntValue(var number)) {
            return number;
        }
        throw new IllegalStateException("the checked declaration '%s' is no number".formatted(name));
    }
}
