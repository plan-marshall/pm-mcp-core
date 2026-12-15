/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.JsonValue;

/**
 * One recorded output of an enrolled {@code project_script} job of worker kind {@code edge_resolver} (Domain Extensions
 * § Edge Derivation Merge; § Out-of-Process Project Script Jobs, {@code edge_resolver} Output).
 * <p>
 * The job runtime owns running the script; the Axis-C resolver {@code project-script} reads only the recorded output of
 * a job that already ran. An output that violates the project-script contract, or a job that ended without a readable
 * output ({@code output} is {@code null}), is reported by the resolver as an error of that script and never as a clean
 * scan.
 *
 * @param scriptId the id of the enrolled project script
 * @param output   the parsed project-script output document, or {@code null} when the job produced none
 * @since 0.1
 */
public record EdgeResolverJobOutput(String scriptId, @Nullable JsonValue output) {

    /**
     * @throws NullPointerException     if the script id is {@code null}
     * @throws IllegalArgumentException if the script id is blank
     */
    public EdgeResolverJobOutput {
        Objects.requireNonNull(scriptId, "scriptId");
        if (scriptId.isBlank()) {
            throw new IllegalArgumentException("A project script id is not blank");
        }
    }
}
