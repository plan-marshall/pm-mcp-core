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

/**
 * The port through which a new epic reads its three project settings {@code epic.parallelization_scope},
 * {@code epic.auto_start} and {@code epic.overlap_max_files} (Model Work § Epic Workflow, creation transaction; Model
 * Work § Epic Coordination). The source resolves an unset value to its machine default, so the consumer reads no
 * default of its own; the store in {@code pm-core} implements this port.
 *
 * @since 0.1
 */
public interface EpicSettingsSource {

    /** @return the resolved {@code epic.parallelization_scope}, at least 1 */
    int parallelizationScope();

    /** @return the resolved {@code epic.auto_start} */
    boolean autoStart();

    /** @return the resolved {@code epic.overlap_max_files}, 0 to 20 */
    int overlapMaxFiles();
}
