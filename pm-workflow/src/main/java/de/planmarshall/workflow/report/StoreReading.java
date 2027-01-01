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
 * What reading one store of a plan gave: its content, why there is none, or content read in part with the reason. A
 * store that could not be read is never an empty one, and a store read in part is neither complete nor absent, so the
 * report tells a zero from a figure nobody could count (PM-WF-30).
 *
 * @param content       what the store holds; {@code null} when it could not be read
 * @param missing       why it could not be read; {@code null} when it was
 * @param partialReason why only a part was read; {@code null} when the content is complete
 * @param <T>           the content
 * @since 0.1
 */
public record StoreReading<T>(@Nullable T content, @Nullable String missing, @Nullable String partialReason) {

    /**
     * @throws IllegalArgumentException unless exactly one of content and missing is given, each reason has a text,
     *                                  and a partial reading has its content
     */
    public StoreReading {
        if ((content == null) == (missing == null)) {
            throw new IllegalArgumentException("a store was read, or it is said why not");
        }
        if (missing != null && missing.isBlank()) {
            throw new IllegalArgumentException("the reason why a store was not read has a text");
        }
        if (partialReason != null && partialReason.isBlank()) {
            throw new IllegalArgumentException("the reason a store was read in part has a text");
        }
        if (partialReason != null && content == null) {
            throw new IllegalArgumentException("a store read in part has its content");
        }
    }

    /**
     * @param content what the store holds
     * @param <T>     the content
     * @return the reading
     */
    public static <T> StoreReading<T> read(T content) {
        return new StoreReading<>(content, null, null);
    }

    /**
     * @param content what the store holds
     * @param reason  why only a part of it was read
     * @param <T>     the content
     * @return the reading, whose figures the report publishes as lower bounds
     */
    public static <T> StoreReading<T> partial(T content, String reason) {
        Objects.requireNonNull(reason, "reason");
        return new StoreReading<>(content, null, reason);
    }

    /**
     * @param reason why the store could not be read
     * @param <T>    the content it would have had
     * @return the reading
     */
    public static <T> StoreReading<T> missing(String reason) {
        return new StoreReading<>(null, reason, null);
    }

    /** @return whether only a part of the store was read */
    public boolean partial() {
        return partialReason != null;
    }

    /** @return whether the whole store was read */
    boolean complete() {
        return content != null && partialReason == null;
    }

    /**
     * @param change what is made of the content
     * @param <R>    the new content
     * @return the reading of the changed content; the same reason when the store could not be read
     */
    <R> StoreReading<R> map(Function<T, R> change) {
        return content == null ? missing(Objects.requireNonNull(missing))
                : new StoreReading<>(change.apply(content), null, partialReason);
    }

    /**
     * @param other the content to go on with when the store could not be read; the caller says that it could not
     * @return the content
     */
    T orElse(T other) {
        return content == null ? other : content;
    }
}
