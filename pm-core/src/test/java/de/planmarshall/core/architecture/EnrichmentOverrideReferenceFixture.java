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
import java.util.Optional;

/**
 * Negative control of the enrichment reader architecture guard: a class that holds a method reference to the persisted
 * override outside the closed list of allowed callers, which the guard must refuse.
 */
final class EnrichmentOverrideReferenceFixture {

    private EnrichmentOverrideReferenceFixture() {
    }

    @FunctionalInterface
    interface OverrideReader {

        Optional<Boolean> read(Path root, String module, String modulePath);
    }

    static OverrideReader overrideReference() {
        return EnrichmentFile::repositoryWideTestModuleOverride;
    }
}
