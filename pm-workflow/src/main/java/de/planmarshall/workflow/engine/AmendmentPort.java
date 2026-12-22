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

import de.planmarshall.core.store.Amendment;
import de.planmarshall.core.store.AmendmentAppender;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The port through which {@code replan.apply} appends the {@code amendments[]} entry of a revision (PM-WF-17): the
 * engine builds no amendment writer, and the caller wires the port to the amendment appender of the status
 * ({@link AmendmentAppender#append}), whose shape it has.
 * <p>
 * The draft names who revised the plan as its source: the role for a revision of the re-planning task, the operator
 * for a revision accepted in a chat.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface AmendmentPort {

    /**
     * Appends one amendment to the status of the transaction's scope.
     *
     * @param transaction the open transaction of the plan's scope
     * @param draft       the amendment without its id
     * @return the amendment as appended, with the id the status allocated
     */
    Amendment append(ScopeTransaction transaction, AmendmentAppender.Draft draft);
}
