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

/**
 * A descriptor could not be parsed (Domain Extensions § Per-Descriptor Failure Isolation).
 * <p>
 * The crawl catches this exception per descriptor, records it as a {@link DiscoveryDiagnostic} for the descriptor's
 * module and continues with the remaining modules. It carries the parse diagnostic, never a cause that the crawl
 * would lose.
 *
 * @since 0.1
 */
public final class DescriptorParseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message the parse diagnostic
     */
    DescriptorParseException(String message) {
        super(message);
    }

    /**
     * @param message the parse diagnostic
     * @param cause   the underlying failure
     */
    DescriptorParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
