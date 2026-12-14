/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.id;

import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The {@code turn_id} of a chat turn: {@code t-} and at least four digits, {@code ^t-[0-9]{4,}$}, at most 32
 * characters (identifiers registry, entry {@code id-turn-id}).
 * <p>
 * The id is minted when a turn is recorded, is monotonic within its chat and is never reused; turns are ordered by the
 * number, never by the text of the id.
 *
 * @param value the id in its one written form
 * @since 0.1
 */
public record TurnId(String value) {

    /** The grammar of the id: the prefix {@code t-} and at least four digits. */
    public static final Pattern PATTERN = Pattern.compile("^t-[0-9]{4,}$");

    /** The longest turn id the registry admits. */
    public static final int MAX_LENGTH = 32;

    private static final String PREFIX = "t-";

    /**
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is not {@code t-} and at least four digits, or is longer than
     *                                  {@value #MAX_LENGTH} characters
     */
    public TurnId {
        Objects.requireNonNull(value, "value");
        if (!PATTERN.matcher(value).matches() || value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Not a turn id (^t-[0-9]{4,}$, at most 32 characters): " + value);
        }
    }

    /**
     * @param value a string that may be a turn id
     * @return the id; empty if the string is not one
     */
    public static Optional<TurnId> parse(@Nullable String value) {
        return value != null && PATTERN.matcher(value).matches() && value.length() <= MAX_LENGTH
                ? Optional.of(new TurnId(value))
                : Optional.empty();
    }

    /**
     * @param number the turn's monotonic number
     * @return the id of that number, padded to four digits
     * @throws NullPointerException     if the number is {@code null}
     * @throws IllegalArgumentException if the number is negative or the id would exceed the maximum length
     */
    public static TurnId of(BigInteger number) {
        Objects.requireNonNull(number, "number");
        if (number.signum() < 0) {
            throw new IllegalArgumentException("A turn number is not negative: " + number);
        }
        var digits = number.toString();
        var padded = digits.length() < 4 ? "0".repeat(4 - digits.length()) + digits : digits;
        return new TurnId(PREFIX + padded);
    }

    /**
     * @param number the turn's monotonic number
     * @return the id of that number, padded to four digits
     * @throws IllegalArgumentException if the number is negative or the id would exceed the maximum length
     */
    public static TurnId of(long number) {
        return of(BigInteger.valueOf(number));
    }

    /** @return the number the turn id carries */
    public BigInteger number() {
        return new BigInteger(value.substring(PREFIX.length()));
    }

    /**
     * @return the next turn id of the same chat, monotonic by one
     * @throws IllegalArgumentException if the next id would exceed the maximum length
     */
    public TurnId next() {
        return of(number().add(BigInteger.ONE));
    }

    /** @return the id in its one written form */
    @Override
    public String toString() {
        return value;
    }
}
