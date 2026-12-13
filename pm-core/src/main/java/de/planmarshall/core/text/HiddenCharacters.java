/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The one code of the hidden-character table (Job Runtime Specification, Hidden Characters): the Unicode tag block,
 * every variation selector, the general categories {@code Cf}, {@code Co}, {@code Cn} and {@code Cc} — line feed and tab
 * excepted — lone surrogates, and ANSI escape sequences introduced by {@code ESC}, which are removed with their
 * sequence.
 * <p>
 * Two policies are offered. {@link #detect(String)} names every hidden character with its position (counted in code
 * points) and its class, so a surface can refuse a text and say which field and position broke the rule;
 * {@link #remove(String)} removes them and keeps everything else, so a cleaning surface changes nothing but the table's
 * characters. The two agree: a text whose detection is empty is returned unchanged by {@link #remove(String)}, and a
 * second {@link #remove(String)} of a cleaned text changes nothing.
 *
 * @since 0.1
 */
@UtilityClass
public class HiddenCharacters {

    /** Line feed, the one control character a text keeps. */
    private static final int LINE_FEED = 0x0A;

    /** Tab, the one control character beside line feed a text keeps. */
    private static final int TAB = 0x09;

    private static final int ESCAPE = 0x1B;
    private static final int TAG_BLOCK_START = 0xE0000;
    private static final int TAG_BLOCK_END = 0xE007F;
    private static final int VARIATION_SELECTOR_START = 0xFE00;
    private static final int VARIATION_SELECTOR_END = 0xFE0F;
    private static final int SUPPLEMENTARY_VARIATION_SELECTOR_START = 0xE0100;
    private static final int SUPPLEMENTARY_VARIATION_SELECTOR_END = 0xE01EF;
    private static final int MONGOLIAN_VARIATION_SELECTOR_START = 0x180B;
    private static final int MONGOLIAN_VARIATION_SELECTOR_END = 0x180D;
    private static final int MONGOLIAN_FREE_VARIATION_SELECTOR_FOUR = 0x180F;
    private static final int BELL = 0x07;
    private static final int STRING_TERMINATOR = '\\';

    /**
     * The class of a hidden character (Job Runtime Specification, Hidden Characters).
     *
     * @since 0.1
     */
    public enum Kind {
        /** The Unicode tag block {@code U+E0000}–{@code U+E007F}. */
        TAG_BLOCK("tag_block"),
        /** A variation selector. */
        VARIATION_SELECTOR("variation_selector"),
        /** A code point of the general category {@code Cf}. */
        FORMAT("format"),
        /** A code point of the general category {@code Co}. */
        PRIVATE_USE("private_use"),
        /** A code point of the general category {@code Cn}. */
        UNASSIGNED("unassigned"),
        /** A code point of the general category {@code Cc}, line feed and tab excepted. */
        CONTROL("control"),
        /** A surrogate code point without its pair. */
        LONE_SURROGATE("lone_surrogate"),
        /** An escape sequence introduced by {@code ESC}, removed with the sequence. */
        ANSI_SEQUENCE("ansi_sequence");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name the detail code uses for the class */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One hidden character of a text.
     *
     * @param position  its position in code points, counted from 0
     * @param codePoint its code point; {@code ESC} for an ANSI sequence
     * @param kind      its class
     * @since 0.1
     */
    public record Occurrence(int position, int codePoint, Kind kind) {

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if the position is negative
         */
        public Occurrence {
            Objects.requireNonNull(kind, "kind");
            if (position < 0) {
                throw new IllegalArgumentException("A position counts from 0: " + position);
            }
        }
    }

    /**
     * @param text a text
     * @return every hidden character of the text, in its order
     */
    public static List<Occurrence> detect(String text) {
        Objects.requireNonNull(text, "text");
        var occurrences = new ArrayList<Occurrence>();
        var index = 0;
        var position = 0;
        while (index < text.length()) {
            var codePoint = text.codePointAt(index);
            if (codePoint == ESCAPE) {
                occurrences.add(new Occurrence(position, ESCAPE, Kind.ANSI_SEQUENCE));
                var end = escapeSequenceEnd(text, index);
                position += text.codePointCount(index, end);
                index = end;
            } else {
                var at = position;
                kindOf(codePoint).ifPresent(kind ->
                        occurrences.add(new Occurrence(at, codePoint, kind)));
                index += Character.charCount(codePoint);
                position++;
            }
        }
        return List.copyOf(occurrences);
    }

    /**
     * @param text a text
     * @return the first hidden character; empty when the text holds none
     */
    public static Optional<Occurrence> first(String text) {
        var occurrences = detect(text);
        return occurrences.isEmpty() ? Optional.empty() : Optional.of(occurrences.getFirst());
    }

    /**
     * @param text a text
     * @return whether the text holds a hidden character
     */
    public static boolean isHidden(String text) {
        return !detect(text).isEmpty();
    }

    /**
     * Removes every hidden character, an ANSI escape sequence with its whole sequence, and keeps every other code point.
     *
     * @param text a text
     * @return the text without its hidden characters; the same text when it holds none
     */
    public static String remove(String text) {
        Objects.requireNonNull(text, "text");
        var cleaned = new StringBuilder(text.length());
        var index = 0;
        while (index < text.length()) {
            var codePoint = text.codePointAt(index);
            if (codePoint == ESCAPE) {
                index = escapeSequenceEnd(text, index);
            } else if (kindOf(codePoint).isPresent()) {
                index += Character.charCount(codePoint);
            } else {
                cleaned.appendCodePoint(codePoint);
                index += Character.charCount(codePoint);
            }
        }
        return cleaned.toString();
    }

    /**
     * Classifies one code point; a surrogate that reached classification is alone, because a paired one is read as one
     * supplementary code point.
     */
    private static Optional<Kind> kindOf(int codePoint) {
        if (codePoint >= TAG_BLOCK_START && codePoint <= TAG_BLOCK_END) {
            return Optional.of(Kind.TAG_BLOCK);
        }
        if (isVariationSelector(codePoint)) {
            return Optional.of(Kind.VARIATION_SELECTOR);
        }
        return switch (Character.getType(codePoint)) {
            case Character.SURROGATE -> Optional.of(Kind.LONE_SURROGATE);
            case Character.FORMAT -> Optional.of(Kind.FORMAT);
            case Character.PRIVATE_USE -> Optional.of(Kind.PRIVATE_USE);
            case Character.UNASSIGNED -> Optional.of(Kind.UNASSIGNED);
            case Character.CONTROL -> codePoint == LINE_FEED || codePoint == TAB
                    ? Optional.empty()
                    : Optional.of(Kind.CONTROL);
            default -> Optional.empty();
        };
    }

    private static boolean isVariationSelector(int codePoint) {
        return codePoint >= VARIATION_SELECTOR_START && codePoint <= VARIATION_SELECTOR_END
                || codePoint >= MONGOLIAN_VARIATION_SELECTOR_START
                && codePoint <= MONGOLIAN_VARIATION_SELECTOR_END
                || codePoint == MONGOLIAN_FREE_VARIATION_SELECTOR_FOUR
                || codePoint >= SUPPLEMENTARY_VARIATION_SELECTOR_START
                && codePoint <= SUPPLEMENTARY_VARIATION_SELECTOR_END;
    }

    /**
     * @return the index just past the escape sequence that begins at {@code start}; a lone {@code ESC} ends at the end
     */
    private static int escapeSequenceEnd(String text, int start) {
        var index = start + 1;
        if (index >= text.length()) {
            return index;
        }
        var marker = text.charAt(index);
        if (marker == ']') {
            return oscEnd(text, index + 1);
        }
        if (marker == '[') {
            return csiEnd(text, index + 1);
        }
        return index + Character.charCount(text.codePointAt(index));
    }

    /** @return the index just past an OSC payload, which ends with {@code BEL} or {@code ESC \} */
    private static int oscEnd(String text, int start) {
        var index = start;
        while (index < text.length()) {
            var character = text.charAt(index++);
            if (character == BELL) {
                return index;
            }
            if (character == ESCAPE && index < text.length() && text.charAt(index) == STRING_TERMINATOR) {
                return index + 1;
            }
        }
        return index;
    }

    /** @return the index just past a CSI sequence's final byte */
    private static int csiEnd(String text, int start) {
        var index = start;
        while (index < text.length()) {
            var character = text.charAt(index++);
            if (character >= 0x40 && character <= 0x7E) {
                return index;
            }
        }
        return index;
    }
}
