/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.util.Objects;
import java.util.function.Function;


import org.jspecify.annotations.Nullable;

/**
 * What reading one store of a plan gave: its content, or why there is none. A store that could not be read is never an
 * empty one, so the report tells a zero from a figure nobody could count (PM-WF-30).
 *
 * @param content what the store holds; {@code null} when it could not be read
 * @param missing why it could not be read; {@code null} when it was
 * @param <T>     the content
 * @since 0.1
 */
public record StoreReading<T>(@Nullable T content, @Nullable String missing) {

    /** @throws IllegalArgumentException unless exactly one of the two is given, and the reason has a text */
    public StoreReading {
        if ((content == null) == (missing == null)) {
            throw new IllegalArgumentException("a store was read, or it is said why not");
        }
        if (missing != null && missing.isBlank()) {
            throw new IllegalArgumentException("the reason why a store was not read has a text");
        }
    }

    /**
     * @param content what the store holds
     * @param <T>     the content
     * @return the reading
     */
    public static <T> StoreReading<T> read(T content) {
        return new StoreReading<>(content, null);
    }

    /**
     * @param reason why the store could not be read
     * @param <T>    the content it would have had
     * @return the reading
     */
    public static <T> StoreReading<T> missing(String reason) {
        return new StoreReading<>(null, reason);
    }

    /**
     * @param change what is made of the content
     * @param <R>    the new content
     * @return the reading of the changed content; the same reason when the store could not be read
     */
    <R> StoreReading<R> map(Function<T, R> change) {
        return content == null ? missing(Objects.requireNonNull(missing)) : read(change.apply(content));
    }

    /**
     * @param other the content to go on with when the store could not be read; the caller says that it could not
     * @return the content
     */
    T orElse(T other) {
        return content == null ? other : content;
    }
}
