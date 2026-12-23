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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The pure absolute-address scan of the kit's intake (Kits § Intake, Level 2; {@code PM-WATCH-TOOL-31}): it takes a
 * skill's cleaned files (path to text) and returns, per file, the spans of every absolute address — a scheme followed
 * by {@code ://} — written bare in prose or inside inline code, a fenced block of any language ({@code text}
 * included) or a supporting file. It returns spans and decides nothing else: a link to such an address, which level 1
 * refuses, is not its concern.
 * <p>
 * The scan is a text scan rather than a consumer of the {@code commonmark} tree of {@code IngestionValidator}: that
 * parser is built without the autolink extension, so a bare address stays plain text and only a {@code Link} node is
 * checked, and the scan must report the address's offsets in the cleaned file for every occurrence.
 * <p>
 * An offset and a length count UTF-16 code units of the cleaned text, the unit of a Java {@code String} index: a
 * character outside the Basic Multilingual Plane before an address counts two. They are neither bytes of the file nor
 * the characters a reader counts; a client that shows a span converts them for its own text.
 *
 * @since 0.1
 */
@UtilityClass
public class AbsoluteAddressScan {

    /** The reason every span of an absolute address carries. */
    public static final String REASON_ABSOLUTE_URL = "absolute_url";

    /** The marker that makes the scheme before it and the characters after it an absolute address. */
    private static final String MARKER = "://";

    /** The characters that end an address besides whitespace: the quotes and the angle brackets around one. */
    private static final String ADDRESS_END = "<>\"'`";

    private static final String TRAILING_PUNCTUATION = ".,;:!?";

    /**
     * One absolute address found in a cleaned file.
     *
     * @param offset      the index of the address's first UTF-16 code unit in the cleaned text, as
     *                    {@link String#substring(int, int)} counts it
     * @param length      the length of the matched address in UTF-16 code units
     * @param matchedText the matched address text
     * @param reason      {@link #REASON_ABSOLUTE_URL}
     * @since 0.1
     */
    @Builder
    public record Span(int offset, int length, String matchedText, String reason) {

        /**
         * @throws NullPointerException     if {@code matchedText} or {@code reason} is {@code null}
         * @throws IllegalArgumentException if the offset is negative or the length is not positive
         */
        public Span {
            Objects.requireNonNull(matchedText, "matchedText");
            Objects.requireNonNull(reason, "reason");
            if (offset < 0) {
                throw new IllegalArgumentException("The offset must not be negative: " + offset);
            }
            if (length <= 0) {
                throw new IllegalArgumentException("The length must be positive: " + length);
            }
        }
    }

    /**
     * Scans a skill's cleaned files.
     *
     * @param cleanedFiles the cleaned text per file path
     * @return one row per input file, in the input's order, with its spans in text order
     */
    public static Map<Path, List<Span>> scan(Map<Path, String> cleanedFiles) {
        Objects.requireNonNull(cleanedFiles, "cleanedFiles");
        var result = new LinkedHashMap<Path, List<Span>>();
        for (var entry : cleanedFiles.entrySet()) {
            var path = Objects.requireNonNull(entry.getKey(), "path");
            var text = Objects.requireNonNull(entry.getValue(), "text");
            result.put(path, spansIn(text));
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * Finds every address of a text in one pass. An address is an ASCII letter, then any letters, digits and
     * {@code +}, {@code .}, {@code -}, then {@code ://}, then the address characters up to whitespace, a quote or an
     * angle bracket; delimiters that belong to the address (an IPv6 authority in brackets, balanced path parentheses)
     * are kept, while trailing sentence punctuation and unbalanced enclosing closers are trimmed. The scan walks from
     * marker to marker and reads each character a bounded number of times, so a long run of scheme characters or of
     * closers costs time in proportion to its length.
     */
    private static List<Span> spansIn(String text) {
        var spans = new ArrayList<Span>();
        var from = 0;
        var marker = text.indexOf(MARKER);
        while (marker >= 0) {
            var start = schemeStart(text, from, marker);
            if (start < 0) {
                marker = text.indexOf(MARKER, marker + 1);
            } else {
                var matchEnd = addressEnd(text, marker + MARKER.length());
                var end = trimmedEnd(text, start, matchEnd);
                spans.add(new Span(start, end - start, text.substring(start, end), REASON_ABSOLUTE_URL));
                from = matchEnd;
                marker = text.indexOf(MARKER, from);
            }
        }
        return List.copyOf(spans);
    }

    /**
     * @return the index of the first letter of the run of scheme characters that ends at the marker and does not reach
     *         back before {@code from}, or {@code -1} when the run holds no letter
     */
    private static int schemeStart(String text, int from, int marker) {
        var firstLetter = -1;
        var index = marker - 1;
        while (index >= from && isSchemeCharacter(text.charAt(index))) {
            if (isLetter(text.charAt(index))) {
                firstLetter = index;
            }
            index--;
        }
        return firstLetter;
    }

    private static boolean isLetter(char character) {
        return (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z');
    }

    private static boolean isSchemeCharacter(char character) {
        return isLetter(character) || (character >= '0' && character <= '9')
                || character == '+' || character == '.' || character == '-';
    }

    /** @return the index after the last address character from {@code index} on */
    private static int addressEnd(String text, int index) {
        var end = index;
        while (end < text.length() && !endsAddress(text.charAt(end))) {
            end++;
        }
        return end;
    }

    private static boolean endsAddress(char character) {
        return character == ' ' || (character >= '\t' && character <= '\r') || ADDRESS_END.indexOf(character) >= 0;
    }

    /**
     * Trims sentence punctuation and unbalanced enclosing closers from the end of a matched address. The closers that
     * have no opener in the address are counted once; each trimmed closer lowers its count, so the trim reads the
     * address once however many closers follow it. The second slash of the marker is never trimmed, so the end stays
     * behind the marker.
     */
    private static int trimmedEnd(String text, int start, int matchEnd) {
        var round = 0;
        var square = 0;
        for (var index = start; index < matchEnd; index++) {
            switch (text.charAt(index)) {
                case ')' -> round++;
                case '(' -> round--;
                case ']' -> square++;
                case '[' -> square--;
                default -> {
                    // Every other character leaves the balance as it is.
                }
            }
        }
        var end = matchEnd;
        var trimming = true;
        while (trimming) {
            var last = text.charAt(end - 1);
            if (last == ')' && round > 0) {
                round--;
                end--;
            } else if (last == ']' && square > 0) {
                square--;
                end--;
            } else if (TRAILING_PUNCTUATION.indexOf(last) >= 0) {
                end--;
            } else {
                trimming = false;
            }
        }
        return end;
    }
}
