/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Objects;

/**
 * The sink the catalogue loader reports a tampered sealed level file to (Store Schemas § Catalogue Level Files): the
 * assembly writes the {@code security} audit record. The loader holds no audit store of its own.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface CatalogueAudit {

    /** A sink that records nothing. */
    CatalogueAudit NONE = finding -> {
    };

    /**
     * @param finding the {@code catalogue_tampered} finding naming the file
     */
    void security(CatalogueFinding finding);

    /**
     * Receives the record of an operator's change of a level file ({@link CatalogueChange}), before the file is
     * written. The assembly writes the {@code operator} audit record with the channel and the device of its request,
     * which the act does not know. An implementation that throws stops the change before anything is written.
     * <p>
     * The default records nothing, as {@link #NONE} does.
     *
     * @param change what the change sets and unsets, without a value
     */
    default void operator(CatalogueChange.Applied change) {
        Objects.requireNonNull(change, "change");
    }
}
