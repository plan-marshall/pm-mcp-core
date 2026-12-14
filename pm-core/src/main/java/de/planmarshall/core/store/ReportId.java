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

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The store-assigned identity of a report to the operator (PM-WF-21): {@code rep-} and at least four digits, at most
 * {@value #MAX_LENGTH} characters. The journal allocates the next id from the highest id it has seen, so an id is never
 * reused, and the {@code deleted} event carries that highest id as {@code last_report_id} for the journal that no
 * longer holds the report's line.
 * <p>
 * The schema's pattern bounds the digits not at all; this type bounds them at what the journal can count, so a line
 * whose id lies beyond the sequence is refused as unreadable instead of making the journal's identity arithmetic fail.
 *
 * @param value the id as it stands in a document, for example {@code rep-0007}
 * @since 0.1
 */
public record ReportId(String value) implements Comparable<ReportId> {

    /** The greatest length of a report id; the schema's {@code report_id} declares no bound of its own. */
    public static final int MAX_LENGTH = 64;

    /** The grammar of a report id, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern FORM = Pattern.compile("^rep-[0-9]{4,}$");

    private static final String PREFIX = "rep-";
    private static final int PREFIX_LENGTH = PREFIX.length();

    /** The most digits the journal counts; its next id is a {@code long}, so a longer numeric part is not countable. */
    private static final int MAX_DIGITS = 18;

    /**
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is not a report id, exceeds {@link #MAX_LENGTH}, or carries more
     *                                  than 18 digits and so no id the journal can count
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
        if (value.length() - PREFIX_LENGTH > MAX_DIGITS) {
            throw new IllegalArgumentException("A report id counts at most %d digits, not %d"
                    .formatted(MAX_DIGITS, value.length() - PREFIX_LENGTH));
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
        return new ReportId(PREFIX + String.format(Locale.ROOT, "%04d", number));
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
