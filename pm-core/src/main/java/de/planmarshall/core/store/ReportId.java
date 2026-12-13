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

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The store-assigned identity of a report to the operator (PM-WF-21): {@code rep-} and at least four digits, at most
 * {@value #MAX_LENGTH} characters. The journal allocates the next id from the highest id it has seen, so an id is never
 * reused, and the {@code deleted} event carries that highest id as {@code last_report_id} for the journal that no
 * longer holds the report's line.
 *
 * @param value the id as it stands in a document, for example {@code rep-0007}
 * @since 0.1
 */
public record ReportId(String value) implements Comparable<ReportId> {

    /** The greatest length of a report id; the schema's {@code report_id} declares no bound of its own. */
    public static final int MAX_LENGTH = 64;

    /** The grammar of a report id, the schema file's pattern character for character. */
    static final Pattern FORM = Pattern.compile("^rep-[0-9]{4,}$");

    private static final String PREFIX = "rep-";
    private static final int PREFIX_LENGTH = PREFIX.length();

    /**
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is not a report id or exceeds {@link #MAX_LENGTH}
     */
    public ReportId {
        Objects.requireNonNull(value, "value");
        if (!FORM.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a report id (rep- and 4 or more digits): " + value);
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("A report id is at most %d characters, not %d"
                    .formatted(MAX_LENGTH, value.length()));
        }
    }

    /**
     * @param number the number of the report, from 1
     * @return the id of that number, {@code rep-} and at least four digits
     * @throws IllegalArgumentException if the number is below 1
     */
    public static ReportId of(long number) {
        if (number < 1) {
            throw new IllegalArgumentException("A report id counts from 1: " + number);
        }
        return new ReportId(PREFIX + "%04d".formatted(number));
    }

    /**
     * @param value a candidate; may be {@code null}
     * @return the id; empty if the value is not one
     */
    public static Optional<ReportId> parse(@Nullable String value) {
        return value != null && FORM.matcher(value).matches() && value.length() <= MAX_LENGTH
                ? Optional.of(new ReportId(value))
                : Optional.empty();
    }

    /** @return the number of the report, from 1 */
    public long number() {
        return Long.parseLong(value.substring(PREFIX_LENGTH));
    }

    /** Compares by the number of the report, never by the text of the digits. */
    @Override
    public int compareTo(ReportId other) {
        return Long.compare(number(), other.number());
    }
}
