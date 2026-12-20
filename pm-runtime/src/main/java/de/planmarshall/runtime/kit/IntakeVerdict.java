/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;

/**
 * The verdict function of the server's absolute-address flag in the kit's intake (Kits § Intake, Level 2;
 * {@code PM-WATCH-TOOL-31}): a screener verdict of {@code clean} with at least one span is {@code suspicious}, an
 * already {@code suspicious} verdict stays {@code suspicious}, and only a {@code clean} verdict without a span stays
 * {@code clean}. The flag is computed from the cleaned text on every call and never from a cached verdict; the flag
 * spans are returned beside the screener's spans, never merged into them.
 *
 * @since 0.1
 */
@UtilityClass
public class IntakeVerdict {

    /** The screener's clean verdict. */
    public static final String CLEAN = "clean";

    /** The screener's suspicious verdict and the flagged verdict of the intake. */
    public static final String SUSPICIOUS = "suspicious";

    private static final String SCREENER_VERDICT = "screenerVerdict";
    private static final String SCREENER_SPANS = "screenerSpans";
    private static final String CLEANED_FILES = "cleanedFiles";
    private static final String FLAG_SPANS = "flagSpans";

    /**
     * The verdict beside the screener's spans and the separately computed flag spans.
     *
     * @param verdict       {@link #CLEAN} or {@link #SUSPICIOUS}
     * @param screenerSpans the screener's spans, returned unchanged and never merged with the flag spans
     * @param flagSpans     the absolute-address spans of the cleaned text, per file
     * @since 0.1
     */
    public record Outcome(String verdict, List<AbsoluteAddressScan.Span> screenerSpans,
    Map<Path, List<AbsoluteAddressScan.Span>> flagSpans) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Outcome {
            Objects.requireNonNull(verdict, "verdict");
            Objects.requireNonNull(screenerSpans, SCREENER_SPANS);
            Objects.requireNonNull(flagSpans, FLAG_SPANS);
            screenerSpans = List.copyOf(screenerSpans);
            var copy = new LinkedHashMap<Path, List<AbsoluteAddressScan.Span>>();
            for (var entry : flagSpans.entrySet()) {
                copy.put(Objects.requireNonNull(entry.getKey(), "file"),
                        List.copyOf(Objects.requireNonNull(entry.getValue(), "spans")));
            }
            flagSpans = Collections.unmodifiableMap(copy);
        }
    }

    /**
     * Computes the verdict from the screener's verdict and the scan's spans.
     *
     * @param screenerVerdict the screener's closed verdict
     * @param scanSpans       the absolute-address spans of the cleaned files, per file
     * @return {@code suspicious} for a {@code clean} verdict with at least one span and for an already {@code
     *         suspicious} verdict; {@code clean} only for a {@code clean} verdict without a span
     */
    public static String verdictFor(String screenerVerdict, Map<Path, List<AbsoluteAddressScan.Span>> scanSpans) {
        Objects.requireNonNull(screenerVerdict, SCREENER_VERDICT);
        Objects.requireNonNull(scanSpans, "scanSpans");
        if (SUSPICIOUS.equals(screenerVerdict)) {
            return SUSPICIOUS;
        }
        if (!CLEAN.equals(screenerVerdict)) {
            return SUSPICIOUS;
        }
        return hasSpan(scanSpans) ? SUSPICIOUS : CLEAN;
    }

    /**
     * Evaluates the flag from the cleaned text on this call, beside the screener's verdict and spans.
     *
     * @param screenerVerdict the screener's verdict source, consulted on this call (never a cached flag)
     * @param screenerSpans   the screener's spans, returned beside the flag spans
     * @param cleanedFiles    the cleaned text per file, scanned afresh on this call
     * @return the verdict, the screener's spans and the separately returned flag spans
     */
    public static Outcome evaluate(Supplier<String> screenerVerdict,
            List<AbsoluteAddressScan.Span> screenerSpans, Map<Path, String> cleanedFiles) {
        Objects.requireNonNull(screenerVerdict, SCREENER_VERDICT);
        Objects.requireNonNull(screenerSpans, SCREENER_SPANS);
        Objects.requireNonNull(cleanedFiles, CLEANED_FILES);
        var flagSpans = AbsoluteAddressScan.scan(cleanedFiles);
        var verdict = verdictFor(screenerVerdict.get(), flagSpans);
        return new Outcome(verdict, screenerSpans, flagSpans);
    }

    /**
     * Evaluates the flag from the cleaned text on this call, beside the screener's verdict and spans.
     *
     * @param screenerVerdict the screener's closed verdict
     * @param screenerSpans   the screener's spans, returned beside the flag spans
     * @param cleanedFiles    the cleaned text per file, scanned afresh on this call
     * @return the verdict, the screener's spans and the separately returned flag spans
     */
    public static Outcome evaluate(String screenerVerdict, List<AbsoluteAddressScan.Span> screenerSpans,
            Map<Path, String> cleanedFiles) {
        Objects.requireNonNull(screenerVerdict, SCREENER_VERDICT);
        Objects.requireNonNull(screenerSpans, SCREENER_SPANS);
        Objects.requireNonNull(cleanedFiles, CLEANED_FILES);
        var flagSpans = AbsoluteAddressScan.scan(cleanedFiles);
        var verdict = verdictFor(screenerVerdict, flagSpans);
        return new Outcome(verdict, screenerSpans, flagSpans);
    }

    private static boolean hasSpan(Map<Path, List<AbsoluteAddressScan.Span>> scanSpans) {
        return scanSpans.values().stream()
                .filter(Objects::nonNull)
                .anyMatch(spans -> !spans.isEmpty());
    }
}
