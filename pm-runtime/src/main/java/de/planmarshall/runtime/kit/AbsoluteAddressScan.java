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
import java.util.regex.Pattern;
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
 *
 * @since 0.1
 */
@UtilityClass
public class AbsoluteAddressScan {

    /** The reason every span of an absolute address carries. */
    public static final String REASON_ABSOLUTE_URL = "absolute_url";

    /**
     * A scheme followed by {@code ://}, then the address characters up to whitespace or a quote; delimiters that belong
     * to the address (an IPv6 authority in brackets, balanced path parentheses) are kept, while trailing sentence
     * punctuation and unbalanced enclosing closers are trimmed.
     */
    private static final Pattern ABSOLUTE_ADDRESS = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*://[^\\s<>\"'`]*");

    private static final String TRAILING_PUNCTUATION = ".,;:!?";

    /**
     * One absolute address found in a cleaned file.
     *
     * @param offset      the offset of the address's first character in the cleaned text
     * @param length      the length of the matched address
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

    private static List<Span> spansIn(String text) {
        var spans = new ArrayList<Span>();
        var matcher = ABSOLUTE_ADDRESS.matcher(text);
        while (matcher.find()) {
            var start = matcher.start();
            var end = trimmedEnd(text, start, matcher.end());
            if (end > start) {
                spans.add(new Span(start, end - start, text.substring(start, end), REASON_ABSOLUTE_URL));
            }
        }
        return List.copyOf(spans);
    }

    /**
     * Trims sentence punctuation and unbalanced enclosing closers from the end of a matched address, repeating until
     * the end is stable so that a closer followed by punctuation is removed too.
     */
    private static int trimmedEnd(String text, int start, int matchEnd) {
        var end = matchEnd;
        var previous = -1;
        while (end != previous) {
            previous = end;
            while (end > start && TRAILING_PUNCTUATION.indexOf(text.charAt(end - 1)) >= 0) {
                end--;
            }
            end = trimUnbalanced(text, start, end, ')', '(');
            end = trimUnbalanced(text, start, end, ']', '[');
        }
        return end;
    }

    private static int trimUnbalanced(String text, int start, int end, char closing, char opening) {
        while (end > start && text.charAt(end - 1) == closing
                && count(text, start, end, closing) > count(text, start, end, opening)) {
            end--;
        }
        return end;
    }

    private static int count(String text, int start, int end, char character) {
        var count = 0;
        for (var index = start; index < end; index++) {
            if (text.charAt(index) == character) {
                count++;
            }
        }
        return count;
    }
}
