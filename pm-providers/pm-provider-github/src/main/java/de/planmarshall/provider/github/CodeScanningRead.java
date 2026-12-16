/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import java.util.Objects;

/**
 * The answer of one code scanning read: the value with its completeness, or the repository's own answer that code
 * scanning is not enabled. A repository without code scanning enabled is never an empty list.
 *
 * @param <T> the type of the read value
 * @since 0.1
 */
public sealed interface CodeScanningRead<T> permits CodeScanningRead.Available, CodeScanningRead.NotEnabled {

    /**
     * The read returned a value; {@code complete} is {@code false} when a page cap or a next link outside the origin
     * cut the list.
     *
     * @param value    the read value, never {@code null}
     * @param complete whether every page was read
     * @param <T>      the type of the read value
     */
    record Available<T>(T value, boolean complete) implements CodeScanningRead<T> {

        /**
         * @throws NullPointerException if the value is {@code null}
         */
        public Available {
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * Code scanning is not enabled for the repository.
     *
     * @param <T> the type of the read value
     */
    record NotEnabled<T>() implements CodeScanningRead<T> {
    }
}
