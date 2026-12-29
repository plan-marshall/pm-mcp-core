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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.ParameterDeclaration;
import de.cuioss.workflow.model.ParameterType;
import de.cuioss.workflow.spi.Arguments;
import de.cuioss.workflow.spi.Grant;
import de.cuioss.workflow.spi.GuardAtom;
import de.planmarshall.workflow.dsl.GuardKind;

/**
 * A guard atom of the plan dialect (PM-IMPL-5).
 * <ul>
 * <li><b>Keyword atoms</b>: {@code in_worktree}, {@code has_open_findings} and {@code all_tasks_completed} are
 * written by their alias, which is their id, so no unit changes.</li>
 * <li><b>Result atom</b>: {@code result.<field>} is written by the alias {@code result} with the field after a dot;
 * it stands on the guarded pair of routes of a state.</li>
 * <li><b>Predicates</b>: a registered primitive is cited as {@code predicate:<id>} and has no alias.</li>
 * </ul>
 * An atom is read and verified. Evaluating one is a fault until the engine of the product runs on the core.
 *
 * @since 0.1
 */
public final class PlanAtom implements GuardAtom<Object> {

    /** The alias, and the id, of the atom that holds inside a worktree. */
    public static final String IN_WORKTREE = "in_worktree";

    /** The alias, and the id, of the atom that holds while findings are open. */
    public static final String HAS_OPEN_FINDINGS = "has_open_findings";

    /** The alias, and the id, of the atom that holds when every task is completed. */
    public static final String ALL_TASKS_COMPLETED = "all_tasks_completed";

    /** The alias, and the id, of the atom that reads a field of the result of a state. */
    public static final String RESULT = "result";

    /** The name of the argument that stands after the dot of {@code result}. */
    public static final String RESULT_FIELD = "field";

    private final String id;
    private final @Nullable String alias;
    private final @Nullable String dottedArgument;

    private PlanAtom(String id, @Nullable String alias, @Nullable String dottedArgument) {
        this.id = id;
        this.alias = alias;
        this.dottedArgument = dottedArgument;
    }

    /**
     * Lists the atoms a unit text writes by a keyword.
     *
     * @return one atom per keyword guard of {@link GuardKind}, and the result atom
     */
    public static List<PlanAtom> keywords() {
        var atoms = new ArrayList<PlanAtom>();
        for (var guard : GuardKind.values()) {
            if (guard != GuardKind.PREDICATE) {
                atoms.add(new PlanAtom(guard.keyword(), guard.keyword(), null));
            }
        }
        atoms.add(new PlanAtom(RESULT, RESULT, RESULT_FIELD));
        return List.copyOf(atoms);
    }

    /**
     * Builds the atom of a predicate.
     *
     * @param primitiveId the id of the registered primitive a guard cites as {@code predicate:<id>}
     * @return the atom, without an alias
     */
    public static PlanAtom predicate(String primitiveId) {
        return new PlanAtom(primitiveId, null, null);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public Optional<String> alias() {
        return Optional.ofNullable(alias);
    }

    @Override
    public Optional<String> dottedArgument() {
        return Optional.ofNullable(dottedArgument);
    }

    @Override
    public List<ParameterDeclaration> arguments() {
        return dottedArgument == null ? List.of()
                : List.of(new ParameterDeclaration(dottedArgument, new ParameterType.TextType(null), false));
    }

    @Override
    public Set<String> reasonKeys() {
        return Set.of();
    }

    @Override
    public Grant evaluate(Object subject, Arguments args, Instance instance) {
        throw new UnsupportedOperationException(
                "the plan dialect reads units; the atom '%s' is not evaluated by it".formatted(id));
    }
}
