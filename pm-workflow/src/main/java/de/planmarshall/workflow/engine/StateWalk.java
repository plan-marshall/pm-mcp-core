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

import java.util.Map;
import java.util.Optional;

import de.planmarshall.core.service.InternalFaultException;

/**
 * The walk of one advance through the states of a unit: it loops over the states that do not rest, runs their
 * primitives, routes each outcome by the one transition whose result guard holds, pushes the frame of a call and
 * returns through it, and stops at the first state that rests, at a terminal of the top-level unit or at a raised
 * condition.
 * <p>
 * The walk knows the call stack and the units of the advance. It tells {@link StatePassage} every state it leaves and
 * enters, and writes nothing of what the passage keeps. What it changes in the status itself is the slots a call
 * consumes, the binding of a state that parks and the stamp of a pause that holds.
 *
 * @since 0.1
 */
interface StateWalk {

    /**
     * Composes version 1 of a plan before its first state is entered: {@code start} is the creation's composition
     * event, so the version is in force from the plan's first state.
     *
     * @return the facts of a refused creation composition, which creates no plan; empty when the version composed or
     *         the scope composes none
     */
    Optional<Map<String, String>> composeStart();

    /**
     * Starts the scope: walks from the start state of the top-level unit.
     *
     * @return the step the start ends in
     * @throws IllegalArgumentException if the top-level unit declares no start state
     */
    EngineStep start();

    /**
     * Walks on from the current state without an event: a state that rests and is parked, an ended scope and a held
     * pause are answered as they are.
     *
     * @return the step the walk ends in
     * @throws InternalFaultException if the status names a state or sub-workflow the units do not hold, a primitive
     *                                returns an outcome its state does not route, or the walk does not end
     */
    EngineStep resume();

    /**
     * Resumes the resting state by the event it waits for and walks on.
     *
     * @param event the event
     * @return the step the walk ends in
     * @throws IllegalArgumentException if the event is not the one the current state waits for
     */
    EngineStep resume(EngineEvent event);

    /**
     * Leaves the current sub-workflow through its step-out: exactly one frame unwinds, and the calling state routes
     * the outcome {@value WorkflowEngine#STEPPED_OUT}.
     *
     * @return the step the caller's routing of the step-out ends in
     * @throws IllegalStateException if the scope is in no sub-workflow, carries a condition, or does not rest on a link
     *                               state
     */
    EngineStep stepOut();

    /**
     * Takes the fallback of a spent condition budget: every frame unwinds, and the walk goes on from the fallback
     * state of the top-level unit; no caller's {@value WorkflowEngine#STEPPED_OUT} transition is taken.
     *
     * @param fallbackStateId the fallback state in the top-level unit
     * @return the step the fallback ends in
     * @throws IllegalArgumentException if the top-level unit has no such state
     */
    EngineStep fallback(String fallbackStateId);

    /** @return what the current state waits for; empty when it is no resting state */
    Optional<RestingWait> restingWait();
}
