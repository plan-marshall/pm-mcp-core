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

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EntryId;

/**
 * The port through which a recipe's start hands the plan's creation over to the scope-creation sequence (Domain
 * Extensions § A Recipe Is a Workflow, Recipe Plan ID; State Catalogue § {@code start.recipe-create}). The start
 * validates the recipe and its parameters and re-checks the recipe, the identifier and every gate before it calls the
 * port; a refused start calls it no time. The sequence creates the plan whose plan unit is the recipe's workflow, in
 * its own write order; the start builds no write order of its own.
 * <p>
 * The port is a {@code core.spi} seam with no implementation in this module: the assembly ({@code pm-mcp-server} in
 * plan-marshall-mcp) wires the sequence, and the tests of the workflow module double this port with EasyMock.
 *
 * @since 0.1
 */
public interface RecipePlanCreationPort {

    /**
     * Hands the verified start over to the creation sequence.
     *
     * @param request the verified start values
     * @return created or refused with its reason
     */
    Outcome create(Request request);

    /**
     * The verified values of a recipe plan's start.
     *
     * @param entryId   the pending entry that holds the chosen recipe and its sources
     * @param recipeKey the key of the recipe in force
     * @param params    the validated recipe parameters, a JSON object as text
     * @param planId    the derived, unchangeable plan id {@code recipe-<recipe_key>-<timestamp>}
     * @param title     the plan's title, changeable by the operator
     * @since 0.1
     */
    @Builder
    record Request(EntryId entryId, String recipeKey, String params, String planId, String title) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Request {
            Objects.requireNonNull(entryId, "entryId");
            Objects.requireNonNull(recipeKey, "recipeKey");
            Objects.requireNonNull(params, "params");
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(title, "title");
        }
    }

    /**
     * What the creation sequence answered.
     *
     * @since 0.1
     */
    sealed interface Outcome permits Created, Refused {
    }

    /**
     * The plan's scope exists at {@code init.classify}.
     *
     * @param planId the created plan id
     * @since 0.1
     */
    record Created(String planId) implements Outcome {

        /** @throws NullPointerException if the plan id is {@code null} */
        public Created {
            Objects.requireNonNull(planId, "planId");
        }
    }

    /**
     * The creation was refused; nothing was written.
     *
     * @param reason the closed reason code, for example {@code plan_id_taken} or a start gate reason
     * @param detail the detail the caller reads; {@code null} when the reason is enough
     * @since 0.1
     */
    record Refused(String reason, @Nullable String detail) implements Outcome {

        /** @throws NullPointerException if the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }
}
