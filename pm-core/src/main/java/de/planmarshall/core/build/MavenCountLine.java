/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.List;
import java.util.Optional;

/**
 * The count part at the start of a Maven {@code Tests run:} line:
 * {@code Tests run: N, Failures: N, Errors: N, Skipped: N}, with {@code , Flakes: N} after it where surefire reruns
 * failing tests. The four counts are always printed in this order, so a line that does not start with all four is not
 * read at all.
 *
 * @param failing the failing count of the line: its failures and its errors
 * @param end     the index in the message after the count part, where the run time or the end of the line follows
 * @since 0.1
 */
record MavenCountLine(long failing, int end) {

    /** The labels of the four counts in the order surefire prints them, each with the separator before it. */
    private static final List<String> LABELS = List.of("Tests run: ", ", Failures: ", ", Errors: ", ", Skipped: ");

    /** The labels whose counts are failing tests. */
    private static final List<String> FAILING_LABELS = List.of(", Failures: ", ", Errors: ");

    private static final String FLAKES_LABEL = ", Flakes: ";

    /** A count of more digits is no count a build prints, and it is not read, so no sum can overflow. */
    private static final int MAX_DIGITS = 9;

    /**
     * Reads the count part of a line.
     *
     * @param message the line in the form the fingerprint normalises it to, with single spaces
     * @return the count part, or empty where the line does not start with the four counts
     */
    static Optional<MavenCountLine> parse(String message) {
        int index = 0;
        long failing = 0;
        for (String label : LABELS) {
            int end = endOfCount(message, index, label);
            if (end < 0) {
                return Optional.empty();
            }
            if (FAILING_LABELS.contains(label)) {
                failing += Long.parseLong(message, index + label.length(), end, 10);
            }
            index = end;
        }
        int afterFlakes = endOfCount(message, index, FLAKES_LABEL);
        return Optional.of(new MavenCountLine(failing, afterFlakes < 0 ? index : afterFlakes));
    }

    /**
     * The index after a labelled count.
     *
     * @param message the line
     * @param start   where the label is expected
     * @param label   the label, with the separator before it
     * @return the index after the digits of the count, or {@code -1} where the label or a readable count is missing
     */
    private static int endOfCount(String message, int start, String label) {
        if (!message.startsWith(label, start)) {
            return -1;
        }
        int digits = start + label.length();
        int end = digits;
        while (end < message.length() && message.charAt(end) >= '0' && message.charAt(end) <= '9') {
            end++;
        }
        return end == digits || end - digits > MAX_DIGITS ? -1 : end;
    }
}
