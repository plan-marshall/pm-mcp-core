/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.math.BigInteger;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The store-assigned identity of a cleanup job (PM-ARCH-10): {@code cln-} and at least four digits, at most
 * {@value #MAX_LENGTH} characters. The cleanup journal allocates the next id from the highest id it has seen, so an id
 * is never reused.
 *
 * @param value the id as it stands in a document, for example {@code cln-0007}
 * @since 0.1
 */
public record CleanupJobId(String value) implements Comparable<CleanupJobId> {

    /** The greatest length of a cleanup job id; the schema's pattern bounds the digits not at all. */
    public static final int MAX_LENGTH = 64;

    /** The grammar of a cleanup job id, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern FORM = Pattern.compile("^cln-[0-9]{4,}$");

    private static final String PREFIX = "cln-";
    private static final int PREFIX_LENGTH = PREFIX.length();
    private static final int MIN_DIGITS = 4;

    /**
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is not a cleanup job id or exceeds {@link #MAX_LENGTH}
     */
    public CleanupJobId {
        Objects.requireNonNull(value, "value");
        if (!FORM.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a cleanup job id (cln- and 4 or more digits): " + value);
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("A cleanup job id is at most %d characters, not %d"
                    .formatted(MAX_LENGTH, value.length()));
        }
    }

    /**
     * @param number the number of the job, from 1
     * @return the id of that number, {@code cln-} and at least four digits
     * @throws IllegalArgumentException if the number is below 1
     */
    public static CleanupJobId of(long number) {
        return of(BigInteger.valueOf(number));
    }

    /**
     * @param number the number of the job, from 1
     * @return the id of that number, {@code cln-} and at least four digits
     * @throws NullPointerException     if the number is {@code null}
     * @throws IllegalArgumentException if the number is below 1 or its id exceeds {@link #MAX_LENGTH}
     */
    public static CleanupJobId of(BigInteger number) {
        Objects.requireNonNull(number, "number");
        if (number.signum() <= 0) {
            throw new IllegalArgumentException("A cleanup job id counts from 1: " + number);
        }
        var digits = number.toString();
        var padded = digits.length() < MIN_DIGITS ? "0".repeat(MIN_DIGITS - digits.length()) + digits : digits;
        return new CleanupJobId(PREFIX + padded);
    }

    /** @return the number of the job, from 1 */
    public BigInteger number() {
        return new BigInteger(value.substring(PREFIX_LENGTH));
    }

    /** Compares by the number of the job, never by the text of the digits. */
    @Override
    public int compareTo(CleanupJobId other) {
        return number().compareTo(other.number());
    }
}
