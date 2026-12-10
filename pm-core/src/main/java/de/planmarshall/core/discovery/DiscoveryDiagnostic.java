/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Objects;

/**
 * One per-descriptor parse failure of a discovery crawl (Domain Extensions § Per-Descriptor Failure Isolation).
 * <p>
 * A malformed descriptor is reported with the repository-relative path of the descriptor and the parse diagnostic,
 * and it never aborts the discovery of the remaining modules. The message is bounded to the 2000 characters the
 * {@code module_discovery} schema admits.
 *
 * @param path    the repository-relative path of the descriptor that failed, never {@code null}
 * @param message the parse diagnostic, never {@code null}, at most 2000 characters
 * @since 0.1
 */
public record DiscoveryDiagnostic(String path, String message) {

    /** The largest diagnostic the {@code module_discovery} schema admits. */
    static final int MAX_MESSAGE = 2000;

    /**
     * @param path    the repository-relative descriptor path
     * @param message the parse diagnostic
     * @throws NullPointerException if a value is {@code null}
     */
    public DiscoveryDiagnostic {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(message, "message");
        if (message.length() > MAX_MESSAGE) {
            message = message.substring(0, MAX_MESSAGE);
        }
    }
}
