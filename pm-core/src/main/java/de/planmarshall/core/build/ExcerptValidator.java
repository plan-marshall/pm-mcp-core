/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

/**
 * Port invoked before persisting or returning untrusted build-log excerpts from {@code core.build}.
 * <p>
 * Wired in {@code pm-runtime} to the ingestion validator so prompt-injection or unsafe markup in untrusted build output
 * is refused before an excerpt is stored or surfaced.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ExcerptValidator {

    /**
     * @param excerpt secret-redacted, bounded excerpt candidate
     * @return {@code true} if the excerpt violates ingestion safety rules and must be refused
     */
    boolean isRefused(String excerpt);
}
