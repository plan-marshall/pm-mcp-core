/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.Set;

/**
 * The port through which the start's re-check reads the non-terminal queue rows of the project's epics (Model Work §
 * Epic Coordination, Single Epic Pointer, Fail Loud). A start of a plan from sources other than an epic row whose
 * new {@code plan_id} equals a non-terminal queue row of some epic is refused {@code epic_pointer_mismatch}: that row's
 * plan is started only by its epic. A terminal row leaves the identifier free.
 * <p>
 * The production adapter reads the epic queue stores; the engine reads this contract, so no epic ledger store is
 * reached from the start logic directly. The port has no default: an adapter that read no store would let a staged
 * plan be started past its epic.
 *
 * @since 0.1
 */
public interface EpicQueueRowPort {

    /**
     * @return the plan ids of every non-terminal queue row of the project's epics
     */
    Set<String> nonTerminalPlanIds();
}
