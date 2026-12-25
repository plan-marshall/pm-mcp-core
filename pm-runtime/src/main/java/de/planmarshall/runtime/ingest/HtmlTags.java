/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.ingest;

import java.util.Locale;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Reads the tags of raw HTML far enough to know how many collapsed sections ({@code <details>}) are open at its end. The
 * reading follows the tokenizer of a browser where a text could use the difference: a tag inside a comment, inside a
 * quoted attribute value or inside an element whose content is text opens and closes nothing.
 *
 * @since 0.1
 */
@UtilityClass
class HtmlTags {

    private static final String DETAILS = "details";
    private static final String COMMENT_START = "<!--";
    private static final String COMMENT_END = "-->";

    /** The elements whose content a browser reads as text up to their end tag. */
    private static final Set<String> TEXT_ELEMENTS = Set.of("script", "style", "textarea", "title");

    /**
     * What reading a piece of HTML found.
     *
     * @param open   the collapsed sections open at its end
     * @param opened whether it opened one
     */
    record Sections(int open, boolean opened) {
    }

    /**
     * @param html the raw HTML of one block or one tag
     * @param open the collapsed sections open at its start
     * @return the collapsed sections open at its end
     */
    static Sections sections(String html, int open) {
        var depth = open;
        var opened = false;
        var index = html.indexOf('<');
        while (index >= 0) {
            if (html.startsWith(COMMENT_START, index)) {
                index = after(html, COMMENT_END, index + 2);
            } else {
                var closing = html.startsWith("/", index + 1);
                var nameStart = index + (closing ? 2 : 1);
                var nameEnd = nameEnd(html, nameStart);
                var name = html.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT);
                index = name.isEmpty() ? nameStart : tagEnd(html, nameEnd);
                if (DETAILS.equals(name)) {
                    opened |= !closing;
                    depth = closing ? Math.max(0, depth - 1) : depth + 1;
                } else if (!closing && TEXT_ELEMENTS.contains(name)) {
                    index = endTag(html, name, index);
                }
            }
            index = html.indexOf('<', index);
        }
        return new Sections(depth, opened);
    }

    /**
     * @param html the raw HTML of one block or one tag
     * @return whether it is a comment and nothing else
     */
    static boolean isComment(String html) {
        var text = html.strip();
        return text.startsWith(COMMENT_START) && after(text, COMMENT_END, 2) == text.length();
    }

    private static int after(String html, String end, int from) {
        var found = html.indexOf(end, from);
        return found < 0 ? html.length() : found + end.length();
    }

    private static int nameEnd(String html, int from) {
        var end = from;
        while (end < html.length() && (Character.isLetterOrDigit(html.charAt(end)) || html.charAt(end) == '-')) {
            end++;
        }
        return end;
    }

    /** The end of a tag: the first {@code >} that stands in no quoted attribute value. */
    private static int tagEnd(String html, int from) {
        var index = from;
        while (index < html.length() && html.charAt(index) != '>') {
            index = html.charAt(index) == '=' ? valueEnd(html, index + 1) : index + 1;
        }
        return Math.min(index + 1, html.length());
    }

    private static int valueEnd(String html, int from) {
        var index = from;
        while (index < html.length() && Character.isWhitespace(html.charAt(index))) {
            index++;
        }
        if (index < html.length() && (html.charAt(index) == '"' || html.charAt(index) == '\'')) {
            return after(html, String.valueOf(html.charAt(index)), index + 1);
        }
        return index;
    }

    private static int endTag(String html, String name, int from) {
        var end = "</" + name;
        for (var index = from; index < html.length(); index++) {
            if (html.regionMatches(true, index, end, 0, end.length())) {
                return index;
            }
        }
        return html.length();
    }
}
