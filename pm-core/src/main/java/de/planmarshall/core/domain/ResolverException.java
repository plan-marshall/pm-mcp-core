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

import java.io.Serial;

/**
 * The checked failure of one Axis-C resolver (Domain Extensions § Sealed Java Interfaces for Axes A–D, rule 8 of §
 * Edge Derivation Merge).
 * <p>
 * A resolver that cannot derive its edges throws this; the edge derivation merge folds it into a
 * {@link ResolverStatus#ERROR} report with a sanitised note and lets its siblings contribute, so no resolver ever aborts
 * the merge. The message is the text the merge sanitises: the simple class name and the message, never a stack trace.
 *
 * @since 0.1
 */
public class ResolverException extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param message the description of the failure
     */
    public ResolverException(String message) {
        super(message);
    }

    /**
     * @param message the description of the failure
     * @param cause   the failure that stopped the resolver
     */
    public ResolverException(String message, Throwable cause) {
        super(message, cause);
    }
}
