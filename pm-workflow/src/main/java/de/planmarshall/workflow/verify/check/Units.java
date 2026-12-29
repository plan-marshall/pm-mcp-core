/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify.check;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * What the checks of both parts read of a unit beside its graph: where a finding of the unit as a whole is reported,
 * the entries and exits its frontmatter declares, and the outcomes of a primitive.
 *
 * @since 0.1
 */
@UtilityClass
class Units {

    /** The control outcome every sub-workflow returns implicitly (Rule 6). */
    static final String STEPPED_OUT = "stepped_out";

    /**
     * The state a violation of the unit as a whole is reported at: its first starting state, the start state or the
     * state of its first entry binding; the unit's id when it declares neither.
     */
    static String unitStateId(WorkflowDefinition definition) {
        return definition.startingStates().stream().findFirst().orElse(definition.id());
    }

    /** Names where control enters the unit, for a message: its start state, or the states its entries bind. */
    static String startingPoint(WorkflowDefinition definition) {
        var startState = definition.startState();
        return startState != null ? "the start state '%s'".formatted(startState)
                : "the entry-bound states %s".formatted(definition.startingStates());
    }

    /**
     * @param link a declared link
     * @return the primitive the link executes
     */
    static String primitiveOf(LinkSpec link) {
        return switch (link.action()) {
            case LinkAction.ExecutePrimitive execute -> execute.primitiveId();
        };
    }

    /** @return the names of the entries the frontmatter of the unit declares, in declaration order */
    static List<String> declaredEntries(WorkflowDefinition definition) {
        return definition.frontmatter().entries().stream().map(UnitFrontmatter.InterfaceElement::name).toList();
    }

    /** @return the names of the exits the frontmatter of the unit declares, in declaration order */
    static List<String> declaredExits(WorkflowDefinition definition) {
        return definition.frontmatter().exits().stream().map(UnitFrontmatter.InterfaceElement::name).toList();
    }

    /**
     * @param state a state
     * @return whether the state is a terminal state
     */
    static boolean isTerminal(StateNode state) {
        return state.behavior() instanceof StateBehavior.TerminalState;
    }

    /**
     * @param primitive a primitive
     * @return the wire names of its outcomes, in declaration order
     */
    static Set<String> wireNamesOf(Primitive<?, ?> primitive) {
        var wireNames = new LinkedHashSet<String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            wireNames.add(((PrimitiveOutcome) constant).wireName());
        }
        return wireNames;
    }
}
