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
 * A sub-unit the header of a plan instance binds, as the engine reads it: the unit and the digest of its stored text.
 * The engine owns this interface; the reference of the package that composes the instance implements it.
 *
 * @since 0.1
 */
public interface BoundUnit {

    /** @return the id of the bound unit */
    String unit();

    /** @return the digest of the stored text of the unit */
    String digest();
}
