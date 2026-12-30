/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.asciidoc;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;


import lombok.experimental.UtilityClass;

/**
 * The numbers a text writes as digits or as a word.
 *
 * @since 0.1
 */
@UtilityClass
class Numerals {

    private static final List<String> SMALL = List.of("zero", "one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
            "eighteen", "nineteen");

    private static final List<String> TENS = List.of("twenty", "thirty", "forty", "fifty", "sixty", "seventy",
            "eighty", "ninety");

    private static final Map<String, Integer> ORDINALS = Map.ofEntries(Map.entry("first", 1), Map.entry("second", 2),
            Map.entry("third", 3), Map.entry("fourth", 4), Map.entry("fifth", 5), Map.entry("sixth", 6),
            Map.entry("seventh", 7), Map.entry("eighth", 8), Map.entry("ninth", 9), Map.entry("tenth", 10),
            Map.entry("eleventh", 11), Map.entry("twelfth", 12), Map.entry("thirteenth", 13),
            Map.entry("fourteenth", 14), Map.entry("fifteenth", 15), Map.entry("sixteenth", 16),
            Map.entry("seventeenth", 17), Map.entry("eighteenth", 18), Map.entry("nineteenth", 19),
            Map.entry("twentieth", 20));

    /**
     * @param word a word of a text
     * @return the count it states, from 0 to 999; empty when it states none
     */
    static OptionalInt cardinal(String word) {
        var lower = word.toLowerCase(Locale.ROOT);
        if (!lower.isEmpty() && lower.length() <= 3 && lower.chars().allMatch(Numerals::isDigit)) {
            return OptionalInt.of(Integer.parseInt(lower));
        }
        if (SMALL.contains(lower)) {
            return OptionalInt.of(SMALL.indexOf(lower));
        }
        var dash = lower.indexOf('-');
        var tens = TENS.indexOf(dash < 0 ? lower : lower.substring(0, dash));
        if (tens < 0) {
            return OptionalInt.empty();
        }
        var ones = dash < 0 ? 0 : SMALL.indexOf(lower.substring(dash + 1));
        return ones < 0 || ones > 9 ? OptionalInt.empty() : OptionalInt.of((tens + 2) * 10 + ones);
    }

    /**
     * @param word a word of a text
     * @return the position it states, from 1; empty when it states none
     */
    static OptionalInt ordinal(String word) {
        var lower = word.toLowerCase(Locale.ROOT);
        var named = ORDINALS.get(lower);
        if (named != null) {
            return OptionalInt.of(named);
        }
        var digits = lower.length() > 2 ? lower.substring(0, lower.length() - 2) : "";
        var suffix = lower.substring(digits.length());
        if (List.of("st", "nd", "rd", "th").contains(suffix) && !digits.isEmpty() && digits.length() <= 3
                && digits.chars().allMatch(Numerals::isDigit)) {
            return OptionalInt.of(Integer.parseInt(digits));
        }
        return OptionalInt.empty();
    }

    private static boolean isDigit(int character) {
        return character >= '0' && character <= '9';
    }
}
