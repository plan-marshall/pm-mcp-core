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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

/**
 * Tests of {@link TextWidth}: the advance-width table checked against a character of every class (a wide one, a narrow
 * one, a bold one, a wide East Asian one and one outside the table), and the wrapping of a label into the lines of a
 * box. The expected widths are the table's own thousandths of an em converted to pixels at the font size, so they are
 * the contract rather than sampled values.
 */
@EnableGeneratorController
@DisplayName("Text Width")
class TextWidthTest {

    @Nested
    @DisplayName("Advance widths")
    class AdvanceWidths {

        @Test
        @DisplayName("measures a wide character wider than a narrow one")
        void measuresWideAndNarrowCharacters() {
            assertAll("The width of a character",
                    () -> assertEquals(944, TextWidth.advance('W', false), "W is 944 thousandths of an em"),
                    () -> assertEquals(222, TextWidth.advance('i', false), "i is 222 thousandths of an em"),
                    () -> assertEquals(833, TextWidth.advance('M', false), "M is 833 thousandths of an em"),
                    () -> assertEquals(222, TextWidth.advance('l', false), "l is 222 thousandths of an em"));
        }

        @Test
        @DisplayName("measures a bold character by the bold table")
        void measuresBoldCharacters() {
            assertAll("The width of a bold character",
                    () -> assertEquals(611, TextWidth.advance('b', true), "bold b is 611 thousandths of an em"),
                    () -> assertEquals(8, TextWidth.width("b", true), "bold b is 8 pixels wide"),
                    () -> assertEquals(7, TextWidth.width("b", false), "regular b is 7 pixels wide"));
        }

        @Test
        @DisplayName("measures a wide East Asian character as one em")
        void measuresWideEastAsianCharacter() {
            assertAll("The width of a wide East Asian character",
                    () -> assertEquals(1000, TextWidth.advance('\u6f22', false), "a CJK ideograph is one em"),
                    () -> assertEquals(14, TextWidth.width("\u6f22", false), "one em is 14 pixels wide"));
        }

        @Test
        @DisplayName("measures a character outside the table at the fixed width")
        void measuresCharacterOutsideTheTable() {
            assertAll("The width of a character the table does not name",
                    () -> assertEquals(556, TextWidth.advance('\u00e9', false), "the fixed width is 556"),
                    () -> assertEquals(7, TextWidth.width("\u00e9", false), "the fixed width is 7 pixels"));
        }

        @Test
        @DisplayName("measures the ellipsis at its real advance")
        void measuresTheEllipsisAtItsRealAdvance() {
            assertAll("The advance width of the ellipsis",
                    () -> assertEquals(1000, TextWidth.advance('\u2026', false), "the regular ellipsis is one em"),
                    () -> assertEquals(14, TextWidth.width("\u2026", false), "one em is 14 pixels wide"),
                    () -> assertEquals(1000, TextWidth.advance('\u2026', true), "the bold ellipsis is one em wide"));
        }

        @Test
        @DisplayName("sums the advance widths of a text before it converts to pixels")
        void sumsTheAdvanceWidths() {
            assertAll("The width of a text",
                    () -> assertEquals(13, TextWidth.width("W", false), "W alone is 13 pixels wide"),
                    () -> assertEquals(24, TextWidth.width("WM", false), "WM together are 24 pixels wide"));
        }
    }

    @Nested
    @DisplayName("Wrapping")
    class Wrapping {

        @Test
        @DisplayName("wraps a label at word boundaries inside the maximum box width")
        void wrapsAtWordBoundaries() {
            var lines = TextWidth.wrap("the quick brown fox jumps over the lazy dog and keeps on running", false);

            assertTrue(lines.size() > 1, "the label wraps to several lines");
            lines.forEach(line -> assertTrue(TextWidth.width(line, false) <= TextWidth.MAX_BOX_WIDTH_PX,
                    "every line fits the maximum box width"));
        }

        @Test
        @DisplayName("cuts a single word wider than the box with an ellipsis")
        void cutsATooLongWord() {
            var lines = TextWidth.wrap("SupercalifragilisticexpialidociousAndEvenLongerStillToOverflowTheBox", false);

            assertAll("The cut word",
                    () -> assertEquals(1, lines.size(), "the cut word stays on one line"),
                    () -> assertTrue(lines.get(0).endsWith("\u2026"), "the cut word ends with an ellipsis"),
                    () -> assertTrue(TextWidth.width(lines.get(0), false) <= TextWidth.MAX_BOX_WIDTH_PX,
                            "the cut line fits the maximum box width"));
        }

        @Test
        @DisplayName("gives a label without words one empty line")
        void wrapsAnEmptyLabel() {
            var lines = TextWidth.wrap("   ", false);

            assertAll("The empty label",
                    () -> assertEquals(List.of(""), lines, "the empty label is one empty line"),
                    () -> assertEquals(0, TextWidth.boxWidth(lines, false), "the empty box has no width"),
                    () -> assertEquals(20, TextWidth.boxHeight(lines), "one line is one line height"));
        }

        @Test
        @DisplayName("keeps a cut word with its ellipsis inside the maximum box width")
        void keepsTheEllipsisInsideTheMaximum() {
            // The @ is 1015 thousandths of an em and 0 is 556: the current cutoff keeps 14 @ and the ellipsis, while
            // the old bound (MAX_BOX_WIDTH_PX + 1) * EM_UNITS - 1 = 220,999 keeps exactly one 0 more — 14 @, one 0 and
            // the ellipsis, 15,766 units = 220,724 above 220,000 under the old bound — so this fixture tells the two
            // cutoffs and the two advances apart.
            var lines = TextWidth.wrap("@".repeat(14) + "000", false);

            assertTrue(lines.stream().allMatch(line -> TextWidth.units(line, false) * TextWidth.FONT_SIZE_PX
                            <= (long) TextWidth.MAX_BOX_WIDTH_PX * TextWidth.EM_UNITS),
                    "every cut line fits the maximum in advance units");
        }

        @Test
        @DisplayName("derives the box from the widest line and the line count")
        void derivesTheBoxFromTheLines() {
            var lines = List.of("i", "W");

            assertAll("The box of two lines",
                    () -> assertEquals(13, TextWidth.boxWidth(lines, false), "the box is as wide as its widest line"),
                    () -> assertEquals(40, TextWidth.boxHeight(lines), "two lines are two line heights"));
        }

        @Test
        @DisplayName("keeps every line of any generated label inside the maximum box width")
        void keepsEveryLineInsideTheMaximum() {
            var label = Generators.nonBlankStrings().next();

            var lines = TextWidth.wrap(label, false);

            assertTrue(lines.stream().allMatch(line -> TextWidth.width(line, false) <= TextWidth.MAX_BOX_WIDTH_PX),
                    "every line fits the maximum box width");
        }
    }
}
