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

/**
 * The entity kinds the units of a scope were verified against, as the engine asks for them: whether a kind a task
 * state names is registered. The engine owns this interface; the registry of the verifier implements it.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface RegisteredEntityKinds {

    /**
     * @param name the name of an entity kind
     * @return whether the kind is registered
     */
    boolean isRegistered(String name);
}
