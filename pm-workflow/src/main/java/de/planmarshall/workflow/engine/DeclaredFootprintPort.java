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

import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The port through which {@code replan.apply} re-derives the declared footprint of a plan from its revised outline
 * and asks beforehand whether it can (PM-WF-17): after the outline gate the declared files change only through the one sanctioned re-derive entry of the
 * references store, and the caller wires this port onto that entry with the origin of a re-planning. The engine reads
 * and writes no references record itself.
 *
 * @since 0.1
 */
public interface DeclaredFootprintPort {

    /**
     * Asks whether the re-derive entry would take the declared files of the revised outline, writing nothing: the
     * check a submit and the accept of a chat's revision run, so that what the apply would refuse is refused before a
     * record is written.
     *
     * @param revised the revised outline record
     * @return the refusal the re-derive entry would give, empty when it would write the footprint
     */
    Optional<Refusal> check(OutlineRecord revised);

    /**
     * Re-derives the declared files from the revised outline, inside the apply transaction.
     *
     * @param transaction the open transaction of the plan's scope
     * @param revised     the revised outline record
     * @return the refusal of the re-derive entry, empty when the footprint was written
     */
    Optional<Refusal> rederive(ScopeTransaction transaction, OutlineRecord revised);

    /**
     * Why the re-derive entry wrote nothing.
     *
     * @param code   the refusal code of the entry
     * @param detail what it refused
     */
    record Refusal(String code, String detail) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refusal {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
