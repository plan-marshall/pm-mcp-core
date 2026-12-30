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

import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The cases a client of the language takes out of a general rule, asked by the general checks, so that none of them
 * names a state, a phase or a unit of the client. Every answer only leaves a case to the check of the client that
 * judges it; none adds a finding.
 *
 * @since 0.1
 */
public interface Exemptions {

    /**
     * @param target the target of a transition
     * @return whether the engine owns the target, so that it need not be a state of the unit
     */
    boolean engineOwnedTarget(String target);

    /**
     * @param stateId a state of the unit
     * @return whether the engine enters the state by a transition no unit declares, so that it counts as reachable
     */
    boolean engineEntered(String stateId);

    /**
     * @param definition the unit
     * @return whether the engine routes an undeclared {@code lost} of a task state of the unit, so that the state has
     *         a way on
     */
    boolean lostRoutedByDefault(WorkflowDefinition definition);

    /**
     * @param definition the unit
     * @return whether the client judges the terminals and exits of the unit itself
     */
    boolean stopPointsApart(WorkflowDefinition definition);

    /**
     * @param definition the unit
     * @return whether the client judges the path from every state of the unit to its end itself
     */
    boolean exitPathsApart(WorkflowDefinition definition);

    /**
     * @param definition a unit with entries
     * @return whether the unit is composed into its caller and so returns through no exit
     */
    boolean returnsWithoutExit(WorkflowDefinition definition);

    /**
     * @param definition a unit that declares neither an exit nor a terminal state
     * @return whether the unit rests without a stop point, so that the general rule asks for none; the plan answers
     *         for the resident workspace unit, which never ends
     */
    boolean restsWithoutStopPoint(WorkflowDefinition definition);
}
