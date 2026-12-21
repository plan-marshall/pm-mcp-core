/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;

/**
 * The advance widths of the diagram font and the wrapping of a label into the lines of a box (Workflow DSL
 * Specification, Positioned Layout, Text width).
 * <p>
 * The widths are compiled into the generator: the printable ASCII characters of Arial (metrically identical to
 * Liberation Sans), regular and bold, in thousandths of an em, taken from the font's own advance-width metrics. A
 * character outside that table has the fixed width {@link #FALLBACK_UNITS} — except the ellipsis {@code …} (U+2026) the
 * table ends before, which keeps the font's real advance of one em — and a wide East Asian character the width of one em.
 * No font file is read at run time and no renderer is asked, so the same label always measures the same.
 * <p>
 * A label longer than {@link #MAX_BOX_WIDTH_PX} wraps at word boundaries; a single word longer than that width is cut
 * and given an ellipsis. The box of a label is as wide as its widest line and as high as its number of lines times
 * {@link #LINE_HEIGHT_PX}, all at the font size {@link #FONT_SIZE_PX}.
 * <p>
 * Every figure is an integer: the advance widths of a text are summed in thousandths of an em and converted to pixels
 * once, by integer division, so no locale and no floating-point value enters a measurement.
 *
 * @since 0.1
 */
@UtilityClass
final class TextWidth {

    /** The font size the coordinates of the form are stated at, in pixels. */
    static final int FONT_SIZE_PX = 14;

    /** The widest a box of the form becomes, in pixels; a longer label wraps. */
    static final int MAX_BOX_WIDTH_PX = 220;

    /** The distance between the baselines of two lines of a label, in pixels. */
    static final int LINE_HEIGHT_PX = 20;

    /** The thousandths of an em that make one em. */
    static final int EM_UNITS = 1000;

    /** The width of a character the table does not name, in thousandths of an em. */
    private static final int FALLBACK_UNITS = 556;

    /** The marker a cut word ends with. */
    private static final String ELLIPSIS = "\u2026";

    /** The advance width of the ellipsis, in thousandths of an em: the table's printable range ends before U+2026. */
    private static final int ELLIPSIS_UNITS = 1000;

    /** The first code point of the table, the space. */
    private static final int FIRST_PRINTABLE = 0x20;

    /** The last code point of the table, the tilde. */
    private static final int LAST_PRINTABLE = 0x7E;

    /**
     * The advance widths of regular Arial, in thousandths of an em, from the space (U+0020) to the tilde (U+007E).
     */
    private static final int[] REGULAR = {
            278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
            1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
            333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
            556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584};

    /**
     * The advance widths of bold Arial, in thousandths of an em, from the space (U+0020) to the tilde (U+007E).
     */
    private static final int[] BOLD = {
            278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
            556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
            975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778,
            667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
            333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611,
            611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584};

    /**
     * Measures a text at the font size of the form, without wrapping.
     *
     * @param text the text to measure, which may be empty
     * @param bold whether the text is drawn bold
     * @return the advance width of the text, in pixels
     */
    static int width(String text, boolean bold) {
        return (int) (units(text, bold) * FONT_SIZE_PX / EM_UNITS);
    }

    /**
     * Measures a text at the font size of the form in thousandths of an em, without the conversion to pixels and
     * without wrapping.
     *
     * @param text the text to measure, which may be empty
     * @param bold whether the text is drawn bold
     * @return the advance of the text, in thousandths of an em
     */
    static long units(String text, boolean bold) {
        Objects.requireNonNull(text, "text");
        long units = 0;
        var index = 0;
        while (index < text.length()) {
            var codePoint = text.codePointAt(index);
            units += advance(codePoint, bold);
            index += Character.charCount(codePoint);
        }
        return units;
    }

    /**
     * Wraps a label at word boundaries to the maximum box width, cutting a single word that is wider than the box and
     * appending the ellipsis to it.
     *
     * @param label the label to wrap, which may be empty
     * @param bold  whether the label is drawn bold
     * @return the lines of the label, at least one; a label without words gives one empty line
     */
    static List<String> wrap(String label, boolean bold) {
        Objects.requireNonNull(label, "label");
        var text = label.strip();
        if (text.isEmpty()) {
            return List.of("");
        }
        var lines = new ArrayList<String>();
        var current = new StringBuilder();
        for (var word : text.split("\\s+")) {
            var candidate = current.isEmpty() ? word : current + " " + word;
            if (width(candidate, bold) <= MAX_BOX_WIDTH_PX) {
                set(current, candidate);
            } else if (!current.isEmpty()) {
                lines.add(current.toString());
                set(current, "");
                append(current, word, bold, lines);
            } else {
                append(current, word, bold, lines);
            }
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return List.copyOf(lines);
    }

    /**
     * @param lines the wrapped lines of a label
     * @param bold  whether the label is drawn bold
     * @return the width of the widest line, in pixels; zero for a label of empty lines
     */
    static int boxWidth(List<String> lines, boolean bold) {
        var widest = 0;
        for (var line : lines) {
            widest = Math.max(widest, width(line, bold));
        }
        return widest;
    }

    /**
     * @param lines the wrapped lines of a label
     * @return the height of the box that holds the lines, in pixels
     */
    static int boxHeight(List<String> lines) {
        return lines.size() * LINE_HEIGHT_PX;
    }

    /**
     * @param codePoint the code point to measure
     * @param bold      whether the character is drawn bold
     * @return its advance width in thousandths of an em
     */
    static int advance(int codePoint, boolean bold) {
        if (codePoint >= FIRST_PRINTABLE && codePoint <= LAST_PRINTABLE) {
            return (bold ? BOLD : REGULAR)[codePoint - FIRST_PRINTABLE];
        }
        if (codePoint == ELLIPSIS.codePointAt(0)) {
            return ELLIPSIS_UNITS;
        }
        return isWideEastAsian(codePoint) ? EM_UNITS : FALLBACK_UNITS;
    }

    /**
     * The wide East Asian ranges the layout draws one em wide: the Hangul Jamo initial consonants, the CJK radicals and
     * symbols, the kana and Bopomofo blocks, the Hangul compatibility Jamo, the CJK unified ideographs with their
     * extensions A to F, the Yi syllables, the Hangul syllables, the CJK compatibility ideographs and forms, the
     * fullwidth forms and the three supplementary CJK planes.
     */
    private static final int[][] WIDE_EAST_ASIAN_RANGES = {
            {0x1100, 0x115F},
            {0x2E80, 0x303E},
            {0x3041, 0x33FF},
            {0x3400, 0x4DBF},
            {0x4E00, 0x9FFF},
            {0xA000, 0xA4CF},
            {0xAC00, 0xD7A3},
            {0xF900, 0xFAFF},
            {0xFE30, 0xFE4F},
            {0xFF00, 0xFF60},
            {0xFFE0, 0xFFE6},
            {0x20000, 0x2FFFD},
            {0x30000, 0x3FFFD}};

    /**
     * Tells whether a code point belongs to a wide East Asian range, which the layout draws one em wide.
     *
     * @param codePoint the code point to test
     * @return whether the character is a wide East Asian one
     */
    static boolean isWideEastAsian(int codePoint) {
        for (var range : WIDE_EAST_ASIAN_RANGES) {
            if (codePoint >= range[0] && codePoint <= range[1]) {
                return true;
            }
        }
        return false;
    }

    private static void set(StringBuilder target, String value) {
        target.setLength(0);
        target.append(value);
    }

    private static void append(StringBuilder current, String word, boolean bold, List<String> lines) {
        if (width(word, bold) <= MAX_BOX_WIDTH_PX) {
            current.append(word);
        } else {
            lines.add(ellipsise(word, bold));
        }
    }

    private static String ellipsise(String word, boolean bold) {
        var ellipsisUnits = advance(ELLIPSIS.codePointAt(0), bold);
        long units = 0;
        var end = 0;
        while (end < word.length()) {
            var codePoint = word.codePointAt(end);
            var candidate = units + advance(codePoint, bold);
            if ((candidate + ellipsisUnits) * FONT_SIZE_PX > (long) MAX_BOX_WIDTH_PX * EM_UNITS) {
                break;
            }
            units = candidate;
            end += Character.charCount(codePoint);
        }
        return word.substring(0, end) + ELLIPSIS;
    }
}
