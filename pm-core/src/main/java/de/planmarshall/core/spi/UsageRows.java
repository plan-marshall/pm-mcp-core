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

import java.util.List;

/**
 * The read port onto the machine's usage aggregate (Store Schemas § Machine Stores, Usage aggregate): the rows the
 * cleanup kept when it deleted a plan's metrics rows.
 * <p>
 * The port is declared in the foundation because its implementing store lives in {@code pm-core}'s store layer
 * ({@code PLAN-CL-31} deliverable 2), and {@code pm-core} may not depend on the runtime that reads it (ADR
 * {@code core-spi/023}). The runtime's model windows read through it for the plans the cleanup deleted; a plan whose
 * metrics store still exists is read through {@code MetricsStore}.
 *
 * @since 0.1
 */
public interface UsageRows {

    /**
     * @return every row of the aggregate; empty when the cleanup deleted nothing yet
     */
    List<UsageRow> rows();
}
