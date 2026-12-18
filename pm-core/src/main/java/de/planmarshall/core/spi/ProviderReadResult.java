/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The answer of one provider read a start asks for (State Catalogue § Source Units; Phase Workflows § Plan Source
 * Contracts): the value on success, or the closed cause of a failure. The causes are the ones the start's source
 * states name: {@code not_found}, {@code not_readable}, {@code no_credential} (naming the forge's credential),
 * {@code rate_limited} with the reset instant, {@code provider_unavailable} and {@code cancelled}.
 *
 * @param <T> the value of a successful read
 * @since 0.1
 */
public sealed interface ProviderReadResult<T> permits ProviderReadResult.Ok, ProviderReadResult.Failed {

    /**
     * A successful read.
     *
     * @param value the value
     * @param <T>   the value type
     * @since 0.1
     */
    record Ok<T>(T value) implements ProviderReadResult<T> {

        /** @throws NullPointerException if the value is {@code null} */
        public Ok {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public Optional<T> valueIfPresent() {
            return Optional.of(value);
        }
    }

    /** @return the value of a successful read; empty for a failed read */
    default Optional<T> valueIfPresent() {
        return Optional.empty();
    }

    /**
     * A failed read with its closed cause.
     *
     * @param reason   the cause code
     * @param detail   what to show the operator, naming the forge's credential where one is missing; {@code null}
     *                 when the cause is enough
     * @param resetsAt the reset instant of a rate limit, as the forge reported it; {@code null} otherwise
     * @param <T>      the value type the read would have answered
     * @since 0.1
     */
    record Failed<T>(String reason, @Nullable String detail, @Nullable String resetsAt)
            implements ProviderReadResult<T> {

        private static final Set<String> CAUSES = Set.of("not_found", "not_readable", "no_credential", "rate_limited",
                "provider_unavailable", "cancelled");

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is not one of the closed provider failure causes, if
         *                                  {@code rate_limited} lacks a valid reset instant, or if another cause
         *                                  carries a reset instant
         */
        public Failed {
            Objects.requireNonNull(reason, "reason");
            if (!CAUSES.contains(reason)) {
                throw new IllegalArgumentException("Unknown provider failure cause: " + reason);
            }
            if ("rate_limited".equals(reason)) {
                if (resetsAt == null || resetsAt.isBlank()) {
                    throw new IllegalArgumentException("A rate-limited failure requires a reset instant");
                }
                try {
                    Instant.parse(resetsAt);
                } catch (DateTimeException e) {
                    throw new IllegalArgumentException("The rate-limit reset is not an instant: " + resetsAt, e);
                }
            } else if (resetsAt != null) {
                throw new IllegalArgumentException("Only a rate-limited failure carries a reset instant: " + reason);
            }
        }
    }

    /**
     * @param value a value
     * @param <T>   the value type
     * @return the successful answer
     */
    static <T> ProviderReadResult<T> ok(T value) {
        return new Ok<>(value);
    }

    /**
     * @param reason the cause code
     * @return the failed answer without detail or reset instant
     * @param <T> the value type
     */
    static <T> ProviderReadResult<T> failed(String reason) {
        return new Failed<>(reason, null, null);
    }
}
