/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;


import lombok.experimental.UtilityClass;

/**
 * The text relevance of the knowledge search (PM-TOOL-3; ADR {@code workflow-knowledge/001}): a function of this
 * package over words, with no search library and no pattern built from the query.
 * <p>
 * A word is a run of letters and digits, folded by NFKC and to lower case. A record matches a query when every word
 * of the query is a word of its title or its text. Its relevance is the sum over the query's words of
 * {@value #TITLE_WEIGHT} for a word of the title and of the word's occurrences in the text, counted up to
 * {@value #TEXT_CAP}: a word of the title outweighs any number of its occurrences in the text of another record, and
 * a long record does not win by repetition.
 *
 * @since 0.1
 */
@UtilityClass
class KnowledgeRanking {

    /** What one query word found in a title adds to the relevance. */
    static final int TITLE_WEIGHT = 8;

    /** The most occurrences of one query word in a text that add to the relevance. */
    static final int TEXT_CAP = 3;

    /** The longest excerpt, in characters. */
    static final int EXCERPT_LENGTH = 300;

    /** The characters an excerpt shows ahead of the match. */
    static final int EXCERPT_LEAD = 100;

    /** The relevance of a record that does not match. */
    static final int NO_MATCH = 0;

    /**
     * @param text a text
     * @return the distinct words of the text, folded, in the order of their first occurrence
     */
    static Set<String> words(String text) {
        var words = new LinkedHashSet<String>();
        scan(text, (word, _) -> {
            words.add(word);
            return true;
        });
        return words;
    }

    /**
     * @param text a text
     * @return how often each folded word occurs in the text
     */
    static Map<String, Integer> counts(String text) {
        var counts = new HashMap<String, Integer>();
        scan(text, (word, _) -> {
            counts.merge(word, 1, Integer::sum);
            return true;
        });
        return counts;
    }

    /**
     * @param queryWords the words of the query
     * @param titleWords the words of a record's title
     * @param textCounts the occurrences of the words of the record's text
     * @return the relevance of the record; {@value #NO_MATCH} when the query has no word or one of its words is in
     *         neither the title nor the text
     */
    static int relevance(Set<String> queryWords, Set<String> titleWords, Map<String, Integer> textCounts) {
        var relevance = NO_MATCH;
        for (var word : queryWords) {
            var inTitle = titleWords.contains(word);
            var inText = textCounts.getOrDefault(word, 0);
            if (!inTitle && inText == 0) {
                return NO_MATCH;
            }
            relevance += (inTitle ? TITLE_WEIGHT : 0) + Math.min(inText, TEXT_CAP);
        }
        return relevance;
    }

    /**
     * Cuts the excerpt of a text: at most {@value #EXCERPT_LENGTH} characters that hold the first word of the query
     * the text holds, or the beginning of the text when it holds none. The cut splits no surrogate pair, and a run of
     * white space is shown as one space.
     *
     * @param text       the text of a record
     * @param queryWords the words of the query
     * @return the excerpt
     */
    static String excerpt(String text, Set<String> queryWords) {
        var match = new int[]{0};
        scan(text, (word, start) -> {
            if (queryWords.contains(word)) {
                match[0] = start;
                return false;
            }
            return true;
        });
        var lastStart = Math.max(0, text.length() - EXCERPT_LENGTH);
        var start = Math.clamp((long) match[0] - EXCERPT_LEAD, 0, lastStart);
        var end = Math.min(text.length(), start + EXCERPT_LENGTH);
        if (start > 0 && Character.isLowSurrogate(text.charAt(start))) {
            start++;
        }
        if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return collapse(text.substring(start, end));
    }

    private static String collapse(String text) {
        var collapsed = new StringBuilder(text.length());
        var pendingSpace = false;
        for (var index = 0; index < text.length(); index++) {
            var character = text.charAt(index);
            if (Character.isWhitespace(character)) {
                pendingSpace = !collapsed.isEmpty();
            } else {
                if (pendingSpace) {
                    collapsed.append(' ');
                    pendingSpace = false;
                }
                collapsed.append(character);
            }
        }
        return collapsed.toString();
    }

    /** Hands every word of the text with its start to the visitor, until the visitor answers {@code false}. */
    private static void scan(String text, BiPredicate<String, Integer> visitor) {
        var index = 0;
        while (index < text.length()) {
            var codePoint = text.codePointAt(index);
            if (!Character.isLetterOrDigit(codePoint)) {
                index += Character.charCount(codePoint);
                continue;
            }
            var start = index;
            while (index < text.length() && isWordPart(text.codePointAt(index))) {
                index += Character.charCount(text.codePointAt(index));
            }
            if (!visitor.test(fold(text.substring(start, index)), start)) {
                return;
            }
        }
    }

    /** A combining mark belongs to the letter before it: a decomposed letter is one word with its neighbours. */
    private static boolean isWordPart(int codePoint) {
        var type = Character.getType(codePoint);
        return Character.isLetterOrDigit(codePoint) || type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK || type == Character.ENCLOSING_MARK;
    }

    private static String fold(String word) {
        return Normalizer.normalize(word, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
}
