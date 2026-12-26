/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Forces a directory to disk, so that the entries created in it outlast a stop of the host. The stores call
 * {@link SyncedFiles#forceDirectory}; a test observes here which directories are forced, and when.
 */
@FunctionalInterface
interface DirectoryForce {

    /**
     * @param directory the directory
     * @throws IOException if the directory cannot be opened or forced
     */
    void force(Path directory) throws IOException;
}
