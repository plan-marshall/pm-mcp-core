/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import java.nio.file.Path;

/**
 * Negative control of the enrichment reader architecture guard: a class that reads the enrichment file through the
 * reader's path and read operations, which the guard must refuse.
 */
final class EnrichmentSecondReaderFixture {

    private EnrichmentSecondReaderFixture() {
    }

    static String readEnrichment(Path root, String module) {
        var relative = EnrichmentFile.relativePath(module);
        EnrichmentFile.read(root, module, module);
        return relative + EnrichmentFile.RELATIVE_DIRECTORY;
    }
}
