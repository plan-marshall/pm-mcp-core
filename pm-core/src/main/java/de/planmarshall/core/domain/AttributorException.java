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
 * The checked failure of one Axis-D attributor (Domain Extensions § Sealed Java Interfaces for Axes A–D, rule 3 of §
 * Path Attribution Merge &amp; Collision Rejection).
 * <p>
 * An attributor that cannot produce its claims throws this; the path attribution merge reports it with status
 * {@code ERROR} and a sanitised note, and its siblings still contribute. The message is the text the merge sanitises:
 * the simple class name and the message, never a stack trace.
 *
 * @since 0.1
 */
public class AttributorException extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param message the description of the failure
     */
    public AttributorException(String message) {
        super(message);
    }

    /**
     * @param message the description of the failure
     * @param cause   the failure that stopped the attributor
     */
    public AttributorException(String message, Throwable cause) {
        super(message, cause);
    }
}
