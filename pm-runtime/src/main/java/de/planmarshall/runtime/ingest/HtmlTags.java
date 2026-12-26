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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Reads the raw HTML of one document, node by node, far enough to know whether the text after a node is hidden from a
 * reader: by an open collapsed section ({@code <details>}), by an element whose content is no markup, or by a comment, a
 * tag or a quoted value that has not ended. Names, attributes and comments end where the tokenizer of a browser ends
 * them.
 * <p>
 * It is no browser: it builds no tree of the elements and does not tell HTML from embedded SVG or MathML by their
 * nesting. Where a browser's reading depends on that, the reader decides for hidden. What it does not read hides the rest
 * of the document: {@code <plaintext>}, which no tag ends, and a CDATA section once an {@code <svg>} or a {@code <math>}
 * stood before it, which ends at {@code ]]>} there and at the next {@code >} elsewhere. So does markup in an element of
 * text where a browser may read it as markup: after such a tag, in a {@code <select>}, and in a {@code <noscript>},
 * whose reading depends on whether scripts run; and markup in an element of SVG or MathML that holds HTML, such as
 * {@code <foreignObject>}, within a section, because the end tags around it end nothing there. A section opens wherever its
 * start tag stands, but ends only at an end tag with no table cell or other scope still open in between, and a construct
 * that has not ended with its node hides the rest of the document. A text can so lose visible lines, each of them
 * reported; it cannot show hidden ones.
 *
 * @since 0.1
 */
final class HtmlTags {

    private static final String DETAILS = "details";
    private static final String SCRIPT = "script";
    private static final String PLAINTEXT = "plaintext";
    private static final String NOSCRIPT = "noscript";
    private static final String SELECT = "select";
    private static final String COMMENT_START = "<!--";
    private static final String CDATA_START = "<![CDATA[";
    private static final String WHITESPACE = " \t\n\f\r";

    /** What ends a tag name or an attribute name beside its value. */
    private static final String NAME_ENDS = WHITESPACE + "/>";

    /** The elements whose content a browser reads as text up to their end tag. */
    private static final Set<String> TEXT_ELEMENTS =
            Set.of(SCRIPT, "style", "textarea", "title", "iframe", "xmp", "noembed", "noframes", NOSCRIPT);

    /** The elements within which the end tag of a section around them ends nothing. */
    private static final Set<String> SCOPES = Set.of("table", "caption", "td", "th", SELECT, "template", "object",
            "applet", "marquee", "svg", "math");

    /** The elements that embed another markup than HTML. */
    private static final Set<String> FOREIGN = Set.of("svg", "math");

    /** The elements of SVG and MathML whose content is HTML again; {@code <title>} is an element of text already. */
    private static final Set<String> HTML_HOLDERS =
            Set.of("foreignobject", "desc", "mi", "mo", "mn", "ms", "mtext", "annotation-xml");

    /** The open sections and scopes, the innermost first. */
    private final Deque<String> nesting = new ArrayDeque<>();
    private int sections;

    /** The number of {@code <select>} in the nesting, which is asked for at every markup of an element of text. */
    private int selects;
    private @Nullable String textElement;
    private boolean unfinished;

    /** Whether a tag that embeds SVG or MathML was read: within them a browser reads CDATA sections. */
    private boolean foreignSeen;

    /** @return whether what follows the HTML read so far is hidden */
    boolean hiding() {
        return unfinished || textElement != null || sections > 0;
    }

    /**
     * Reads the next raw HTML of the document.
     *
     * @param html the raw HTML of one block or one tag
     * @return whether it opened a collapsed section
     */
    boolean read(String html) {
        var opened = false;
        var index = unfinished ? html.length() : endOfText(html, 0);
        while (index < html.length()) {
            opened |= startsTag(html, index, "<" + DETAILS);
            index = markup(html, index);
            index = html.indexOf('<', index) < 0 ? html.length() : html.indexOf('<', index);
        }
        return opened;
    }

    /**
     * @param html the raw HTML of one block or one tag
     * @return whether it is a comment and nothing else
     */
    static boolean isComment(String html) {
        var text = html.strip();
        var end = commentEnd(text, 0);
        return text.startsWith(COMMENT_START) && (end < 0 || end == text.length());
    }

    /** Reads what begins at a {@code <} and answers where it ends. */
    private int markup(String html, int index) {
        if (html.startsWith(COMMENT_START, index)) {
            return finish(html, commentEnd(html, index));
        }
        if (foreignSeen && html.startsWith(CDATA_START, index)) {
            return finish(html, -1);
        }
        var closing = html.startsWith("/", index + 1);
        var name = index + (closing ? 2 : 1);
        if (name < html.length() && isLetter(html.charAt(name))) {
            return tag(html, name, closing);
        }
        if (closing || html.startsWith("!", name) || html.startsWith("?", name)) {
            // A browser reads each of these as a comment that ends at the next >
            var end = html.indexOf('>', name);
            return finish(html, end < 0 ? end : end + 1);
        }
        return name;
    }

    private int tag(String html, int nameStart, boolean closing) {
        var nameEnd = nameStart;
        while (nameEnd < html.length() && NAME_ENDS.indexOf(html.charAt(nameEnd)) < 0) {
            nameEnd++;
        }
        var name = html.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT);
        var end = finish(html, tagEnd(html, nameEnd));
        if (closing) {
            close(name);
            return end;
        }
        if (PLAINTEXT.equals(name)) {
            return finish(html, -1);
        }
        open(name);
        if (TEXT_ELEMENTS.contains(name) || foreignSeen && sections > 0 && HTML_HOLDERS.contains(name)) {
            textElement = name;
            return endOfText(html, end);
        }
        return end;
    }

    private void open(String name) {
        foreignSeen |= FOREIGN.contains(name);
        if (DETAILS.equals(name)) {
            sections++;
        } else if (SELECT.equals(name)) {
            selects++;
        } else if (!SCOPES.contains(name)) {
            return;
        }
        nesting.push(name);
    }

    private void close(String name) {
        if (name.equals(nesting.peek())) {
            nesting.pop();
            if (DETAILS.equals(name)) {
                sections--;
            } else if (SELECT.equals(name)) {
                selects--;
            }
        }
    }

    /**
     * The end of the open text element's content, which is the start of its end tag. A section, an embedded SVG and a
     * {@code <plaintext>} in the content count, because a browser reads the content as markup in some places, and a comment
     * in a script hides its end tag. Where the element can be an ordinary one, any markup in the content ends the reading:
     * a comment, a CDATA section or an attribute can hold a false end tag there.
     */
    private int endOfText(String html, int from) {
        var index = html.indexOf('<', from);
        while (textElement != null && index >= 0) {
            if (startsTag(html, index, "</" + textElement)) {
                textElement = null;
            } else if (canBeOrdinary() || SCRIPT.equals(textElement) && html.startsWith(COMMENT_START, index)
                    || startsTag(html, index, "<" + PLAINTEXT)) {
                return finish(html, -1);
            } else {
                foreignSeen = embedsForeign(html, index);
                if (startsTag(html, index, "<" + DETAILS)) {
                    open(DETAILS);
                }
                index = html.indexOf('<', index + 1);
            }
        }
        return index < 0 ? html.length() : index;
    }

    /** @return whether a browser can read the content of the open text element as markup */
    private boolean canBeOrdinary() {
        return foreignSeen || NOSCRIPT.equals(textElement) || selects > 0;
    }

    private static boolean embedsForeign(String html, int index) {
        return FOREIGN.stream().anyMatch(name -> startsTag(html, index, "<" + name));
    }

    /** @return the end of a construct, or the end of the HTML when the construct does not end in it */
    private int finish(String html, int end) {
        if (end < 0) {
            unfinished = true;
            return html.length();
        }
        return end;
    }

    /** @return whether the tag starts here, by its whole name; only the letters A to Z have two cases */
    private static boolean startsTag(String html, int index, String start) {
        var end = index + start.length();
        return end < html.length() && NAME_ENDS.indexOf(html.charAt(end)) >= 0
                && html.substring(index, end).toLowerCase(Locale.ROOT).equals(start);
    }

    private static boolean isLetter(char character) {
        return character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z';
    }

    /** @return the end of the comment that starts here; negative when it has none */
    private static int commentEnd(String html, int start) {
        var dashes = html.indexOf("--", start + 2);
        while (dashes >= 0) {
            if (html.startsWith(">", dashes + 2)) {
                return dashes + 3;
            }
            if (html.startsWith("!>", dashes + 2) && dashes >= start + COMMENT_START.length()) {
                return dashes + 4;
            }
            dashes = html.indexOf("--", dashes + 1);
        }
        return dashes;
    }

    /** @return the end of a tag, the first {@code >} outside a quoted attribute value; negative when it has none */
    private static int tagEnd(String html, int nameEnd) {
        var index = nameEnd;
        while (index < html.length() && html.charAt(index) != '>') {
            index = NAME_ENDS.indexOf(html.charAt(index)) >= 0 ? index + 1 : attributeEnd(html, index);
        }
        return index < html.length() ? index + 1 : -1;
    }

    private static int attributeEnd(String html, int start) {
        // An = in the first place belongs to the name
        var nameEnd = start + 1;
        while (nameEnd < html.length() && html.charAt(nameEnd) != '=' && NAME_ENDS.indexOf(html.charAt(nameEnd)) < 0) {
            nameEnd++;
        }
        var equals = afterWhitespace(html, nameEnd);
        return html.startsWith("=", equals) ? valueEnd(html, afterWhitespace(html, equals + 1)) : nameEnd;
    }

    private static int valueEnd(String html, int start) {
        if (html.startsWith("\"", start) || html.startsWith("'", start)) {
            var quote = html.indexOf(html.charAt(start), start + 1);
            return quote < 0 ? html.length() : quote + 1;
        }
        var index = start;
        while (index < html.length() && html.charAt(index) != '>' && WHITESPACE.indexOf(html.charAt(index)) < 0) {
            index++;
        }
        return index;
    }

    private static int afterWhitespace(String html, int from) {
        var index = from;
        while (index < html.length() && WHITESPACE.indexOf(html.charAt(index)) >= 0) {
            index++;
        }
        return index;
    }
}
