/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.icon;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.xml.stream.XMLEventReader;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.events.Attribute;
import javax.xml.stream.events.EndElement;
import javax.xml.stream.events.StartElement;
import javax.xml.stream.events.XMLEvent;
import lombok.experimental.UtilityClass;

/**
 * The SVG half of the icon accept step (Harness Profiles § Harness Icons; R09): an allow-list filter, not a deny-list.
 * <p>
 * The document is parsed with the JDK's StAX reader configured without a DTD and without external entities, and a
 * document that declares a DOCTYPE is refused before the reader sees it, so no entity expansion and no external DTD is
 * ever reached for the encodings the scan decodes; a document in an encoding the scan cannot decode is refused before
 * the reader as well, including an ASCII start whose XML declaration names UTF-16 or UTF-32 without a byte order mark.
 * A document that opens with ASCII bytes and names another encoding in its XML declaration passes
 * both checks and is decoded by the reader in that encoding when the bytes agree with it; a declaration that contradicts
 * the bytes does not parse, and a document whose declaration is honoured is refused as a document that does not parse
 * ({@code icon_svg_malformed}) when it carries a DOCTYPE, which the reader does not support — the render keeps its own
 * DOCTYPE guard for a reader that would yield the event. The rendered result keeps only the elements and attributes of
 * the allow-list: an element outside it, or
 * one in a namespace other than the SVG one, is refused, an attribute outside it is dropped, an {@code on*} attribute
 * and a reference outside the document are refused, and a {@code style} that reaches a URL, imports a sheet or escapes a
 * name is refused. The rendered result is therefore the allow-list of the input and nothing else, which is what the
 * store writes and a client is served.
 * <p>
 * The closed lists grow only with a decision recorded in the package's ADR; a caller never adds to them.
 *
 * @since 0.1
 */
@UtilityClass
public class SvgSanitiser {

    /** The depth bound of a document the filter keeps. */
    static final int MAX_DEPTH = 64;

    /** The element bound of a document the filter keeps. */
    static final int MAX_ELEMENTS = 5000;

    private static final String SVG_NAMESPACE = "http://www.w3.org/2000/svg";
    private static final String XLINK_NAMESPACE = "http://www.w3.org/1999/xlink";

    private static final Map<String, String> REFUSED_ELEMENTS = Map.of(
            "script", IconRefusal.SVG_SCRIPT,
            "foreignObject", IconRefusal.SVG_FOREIGN_OBJECT,
            "use", IconRefusal.SVG_USE);

    private static final Pattern UNREADABLE_ENCODING = Pattern.compile(
            "(?i)\\bencoding\\s*=\\s*([\"'])\\s*utf-(?:16|32)(?:le|be)?\\s*\\1");

    static final Set<String> ALLOWED_ELEMENTS = Set.of("svg", "g", "title", "desc", "defs", "clipPath",
            "mask", "path", "rect", "circle", "ellipse", "line", "polyline", "polygon", "linearGradient",
            "radialGradient", "stop", "pattern", "image", "text", "tspan");

    static final Set<String> ALLOWED_ATTRIBUTES = Set.of("id", "class", "style", "fill", "fill-opacity",
            "fill-rule", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "stroke-dasharray",
            "stroke-dashoffset", "stroke-opacity", "stroke-miterlimit", "opacity", "color", "display", "visibility",
            "d", "points", "x", "y", "x1", "y1", "x2", "y2", "cx", "cy", "r", "rx", "ry", "width", "height", "viewBox",
            "preserveAspectRatio", "transform", "offset", "stop-color", "stop-opacity", "gradientUnits",
            "gradientTransform", "spreadMethod", "clipPathUnits", "maskUnits", "maskContentUnits", "patternUnits",
            "patternContentUnits", "patternTransform", "href", "role", "aria-label", "aria-hidden", "focusable",
            "pathLength", "font-family", "font-size", "font-weight", "text-anchor", "dominant-baseline",
            "letter-spacing", "word-spacing");

    /**
     * @param document an SVG document
     * @return the allow-listed rendering of the document, in the SVG namespace
     * @throws IconRefusal if the document is in an encoding the DOCTYPE scan cannot decode, declares a DOCTYPE, does
     *                     not parse, carries a refused element or attribute, or is deeper or larger than the bound
     */
    static byte[] sanitise(byte[] document) {
        requireDecodable(document);
        if (declaresDoctype(document)) {
            throw new IconRefusal(IconRefusal.SVG_DOCTYPE,
                    "An SVG that declares a DOCTYPE is refused, so no entity is expanded");
        }
        try {
            var reader = factory().createXMLEventReader(new ByteArrayInputStream(document));
            try {
                return render(reader).getBytes(StandardCharsets.UTF_8);
            } finally {
                close(reader);
            }
        } catch (XMLStreamException _) {
            throw new IconRefusal(IconRefusal.SVG_MALFORMED, "The SVG does not parse as an XML document");
        }
    }

    /**
     * @param reader the reader to close; a reader whose open failed is not passed here
     */
    private static void close(XMLEventReader reader) {
        try {
            reader.close();
        } catch (XMLStreamException _) {
            // the render's own refusal names the fault; a failing close never replaces it
        }
    }

    /**
     * @param candidate arbitrary bytes
     * @return whether the bytes start as an XML document, ignoring a byte order mark and leading whitespace
     */
    static boolean looksLikeXml(byte[] candidate) {
        var text = decoded(candidate);
        var position = text.startsWith("\uFEFF") ? 1 : 0;
        while (position < text.length() && text.charAt(position) <= ' ') {
            position++;
        }
        return position < text.length() && text.charAt(position) == '<';
    }

    private static XMLInputFactory factory() {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        return factory;
    }

    private static String render(XMLEventReader reader) throws XMLStreamException {
        var out = new StringBuilder();
        var rendered = new Rendered();
        while (reader.hasNext()) {
            var event = reader.nextEvent();
            if (event.getEventType() == XMLStreamConstants.DTD) {
                throw new IconRefusal(IconRefusal.SVG_DOCTYPE, "An SVG that declares a DOCTYPE is refused");
            }
            rendered.accept(out, event);
        }
        rendered.requireRoot();
        return out.toString();
    }

    /**
     * The DOCTYPE scan reads UTF-8 and UTF-16 by their byte order mark and everything else as ISO-8859-1, so it holds
     * only for what it can decode. A UTF-32 mark, a NUL in the first four bytes without a UTF-8 or UTF-16 mark (a
     * UTF-16 or UTF-32 document without a mark, an XML declaration included), or an ASCII start whose XML declaration
     * names UTF-16 or UTF-32 without a byte order mark shows an encoding the reader may decode and the scan cannot, so
     * such a document is refused before the reader sees it.
     *
     * @param document the candidate's bytes
     * @throws IconRefusal if the first bytes show an encoding the scan cannot decode
     */
    private static void requireDecodable(byte[] document) {
        var utf32Mark = startsWith(document, 0x00, 0x00, 0xFE, 0xFF) || startsWith(document, 0xFF, 0xFE, 0x00, 0x00);
        var readableMark = startsWith(document, 0xFF, 0xFE) || startsWith(document, 0xFE, 0xFF)
                || startsWith(document, 0xEF, 0xBB, 0xBF);
        if (utf32Mark || !readableMark && (leadingNul(document) || declaresUnreadableEncoding(document))) {
            throw new IconRefusal(IconRefusal.NOT_SVG_OR_PNG,
                    "The SVG is in an encoding the DOCTYPE scan cannot decode");
        }
    }

    private static boolean declaresUnreadableEncoding(byte[] document) {
        if (!startsWith(document, '<', '?', 'x', 'm', 'l') || document.length <= 5 || !xmlWhitespace(document[5])) {
            return false;
        }
        var text = new String(document, StandardCharsets.ISO_8859_1);
        var end = text.indexOf("?>");
        if (end < 0) {
            return false;
        }
        return UNREADABLE_ENCODING.matcher(text.substring(0, end)).find();
    }

    private static boolean xmlWhitespace(byte value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r';
    }

    private static boolean leadingNul(byte[] document) {
        for (var index = 0; index < Math.min(4, document.length); index++) {
            if (document[index] == 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean declaresDoctype(byte[] document) {
        return decoded(document).toLowerCase(Locale.ROOT).contains("<!doctype");
    }

    /**
     * @param document the bytes to decode
     * @return the document's text, decoded by the byte order mark it carries so a UTF-16 DOCTYPE is not hidden by the
     *         interleaved null bytes; a document without a mark is read as ISO-8859-1, which is the ASCII superset
     */
    private static String decoded(byte[] document) {
        if (startsWith(document, 0xFF, 0xFE)) {
            return new String(document, StandardCharsets.UTF_16LE);
        }
        if (startsWith(document, 0xFE, 0xFF)) {
            return new String(document, StandardCharsets.UTF_16BE);
        }
        if (startsWith(document, 0xEF, 0xBB, 0xBF)) {
            return new String(document, StandardCharsets.UTF_8);
        }
        return new String(document, StandardCharsets.ISO_8859_1);
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (var index = 0; index < prefix.length; index++) {
            if ((bytes[index] & 0xFF) != prefix[index]) {
                return false;
            }
        }
        return true;
    }

    /** The rendered document's state: its depth, its element count and whether its root was seen. */
    private static final class Rendered {

        private int depth;
        private int elements;
        private boolean rootSeen;

        private void accept(StringBuilder out, XMLEvent event) {
            if (event.isStartElement()) {
                start(out, event.asStartElement());
            } else if (event.isEndElement()) {
                end(out, event.asEndElement());
            } else if (event.isCharacters()) {
                escapeText(out, event.asCharacters().getData());
            }
        }

        private void start(StringBuilder out, StartElement element) {
            var local = element.getName().getLocalPart();
            if (!rootSeen) {
                requireSvgRoot(local);
                rootSeen = true;
            }
            requireSvgNamespace(element);
            requireAllowedElement(local);
            depth++;
            elements++;
            if (depth > MAX_DEPTH) {
                throw new IconRefusal(IconRefusal.SVG_TOO_DEEP, "The SVG nests deeper than the bound");
            }
            if (elements > MAX_ELEMENTS) {
                throw new IconRefusal(IconRefusal.SVG_TOO_COMPLEX, "The SVG carries more elements than the bound");
            }
            out.append('<').append(local);
            if (depth == 1) {
                out.append(" xmlns=\"").append(SVG_NAMESPACE).append('"');
            }
            appendAttributes(out, element);
            out.append('>');
        }

        private void end(StringBuilder out, EndElement element) {
            depth--;
            out.append("</").append(element.getName().getLocalPart()).append('>');
        }

        private void requireRoot() {
            if (!rootSeen) {
                throw new IconRefusal(IconRefusal.NOT_SVG_OR_PNG, "The document carries no SVG root element");
            }
        }

        private static void requireSvgRoot(String local) {
            if (!"svg".equals(local)) {
                throw new IconRefusal(IconRefusal.NOT_SVG_OR_PNG, "The document's root element is not 'svg'");
            }
        }

        private static void requireSvgNamespace(StartElement element) {
            var namespace = element.getName().getNamespaceURI();
            if (namespace != null && !namespace.isEmpty() && !SVG_NAMESPACE.equals(namespace)) {
                throw new IconRefusal(IconRefusal.SVG_ELEMENT_NOT_ALLOWED,
                        "An SVG element in a namespace other than the SVG one is refused");
            }
        }

        private static void requireAllowedElement(String local) {
            var refused = REFUSED_ELEMENTS.get(local);
            if (refused != null) {
                throw new IconRefusal(refused, "The SVG carries the refused element '%s'".formatted(local));
            }
            if (!ALLOWED_ELEMENTS.contains(local)) {
                throw new IconRefusal(IconRefusal.SVG_ELEMENT_NOT_ALLOWED,
                        "The SVG carries an element outside the allow-list");
            }
        }

        private static void appendAttributes(StringBuilder out, StartElement element) {
            var emitted = new HashSet<String>();
            var attributes = element.getAttributes();
            while (attributes.hasNext()) {
                appendAttribute(out, attributes.next(), emitted);
            }
        }

        private static void appendAttribute(StringBuilder out, Attribute attribute, Set<String> emitted) {
            var name = attribute.getName();
            var local = name.getLocalPart();
            if (local.toLowerCase(Locale.ROOT).startsWith("on")) {
                throw new IconRefusal(IconRefusal.SVG_EVENT_ATTRIBUTE,
                        "An SVG attribute whose name begins with 'on' is refused");
            }
            var namespace = name.getNamespaceURI();
            if (namespace != null && !namespace.isEmpty() && !SVG_NAMESPACE.equals(namespace)) {
                if (!XLINK_NAMESPACE.equals(namespace) || !"href".equals(local)) {
                    return;
                }
                local = "href";
            }
            var value = attribute.getValue();
            if ("href".equals(local)) {
                requireFragment(value);
            }
            if ("style".equals(local)) {
                requireSafeStyle(value);
            }
            requireLocalUrls(value);
            if (!ALLOWED_ATTRIBUTES.contains(local) || !emitted.add(local)) {
                return;
            }
            out.append(' ').append(local).append("=\"").append(escapeAttribute(value)).append('"');
        }

        private static void requireFragment(String value) {
            if (!value.startsWith("#")) {
                throw new IconRefusal(IconRefusal.SVG_EXTERNAL_REFERENCE,
                        "An SVG reference that is not a fragment of the same document is refused");
            }
        }

        private static void requireSafeStyle(String value) {
            var lower = value.toLowerCase(Locale.ROOT);
            var compact = withoutCssWhitespace(withoutComments(lower));
            if (lower.contains("url(") || lower.contains("@import") || lower.contains("image-set(")
                    || lower.contains("image(") || lower.contains("src(") || compact.contains("position:fixed")
                    || value.indexOf('\\') >= 0) {
                throw new IconRefusal(IconRefusal.SVG_EXTERNAL_REFERENCE,
                        "An SVG style that reaches a URL, imports a sheet or escapes a name is refused");
            }
        }

        private static String withoutComments(String value) {
            var out = new StringBuilder(value.length());
            var index = 0;
            while (index < value.length()) {
                var character = value.charAt(index);
                if (character == '\'' || character == '"') {
                    index = copyQuoted(value, index, out);
                } else if (character == '/' && startsComment(value, index)) {
                    index = skipComment(value, index);
                } else {
                    out.append(character);
                    index++;
                }
            }
            return out.toString();
        }

        private static boolean startsComment(String value, int index) {
            return index + 1 < value.length() && value.charAt(index + 1) == '*';
        }

        /**
         * Copies a quoted CSS string as CSS reads it: it ends at its closing quote or at a line break, which is left for
         * the caller, so a comment behind a quote left open is a comment. A backslash needs no branch: a {@code style}
         * that holds one is refused whatever the stripper returns.
         *
         * @param value the style text
         * @param index the index of the opening quote
         * @param out   the text without comments
         * @return the index after the closing quote, or of the line break that ended the string
         */
        private static int copyQuoted(String value, int index, StringBuilder out) {
            var quote = value.charAt(index);
            out.append(quote);
            var next = index + 1;
            while (next < value.length()) {
                var character = value.charAt(next);
                if (character == '\n' || character == '\r' || character == '\f') {
                    return next;
                }
                out.append(character);
                next++;
                if (character == quote) {
                    return next;
                }
            }
            return next;
        }

        private static int skipComment(String value, int index) {
            var close = value.indexOf("*/", index + 2);
            return close < 0 ? value.length() : close + 2;
        }

        private static String withoutCssWhitespace(String value) {
            var out = new StringBuilder(value.length());
            for (var index = 0; index < value.length(); index++) {
                var character = value.charAt(index);
                if (character != ' ' && character != '\t' && character != '\n' && character != '\r'
                        && character != '\f') {
                    out.append(character);
                }
            }
            return out.toString();
        }

        private static void requireLocalUrls(String value) {
            if (value.indexOf('\\') >= 0 && value.indexOf('(') >= 0) {
                throw new IconRefusal(IconRefusal.SVG_EXTERNAL_REFERENCE,
                        "An SVG attribute that escapes a function name is refused");
            }
            var index = indexOfIgnoreCase(value, "url(");
            while (index >= 0) {
                var end = value.indexOf(')', index);
                if (end < 0) {
                    throw new IconRefusal(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            "An SVG reference that is not closed cannot be placed");
                }
                requireFragment(trimQuotes(value.substring(index + 4, end)));
                index = indexOfIgnoreCase(value, "url(", end);
            }
        }

        /**
         * @param value  the text to search
         * @param needle the lower-case ASCII token to find
         * @return the index of the token in {@code value} itself, or {@code -1}; the search never lower-cases the whole
         *         text, because a character such as U+0130 lower-cases to two code units and shifts every later index
         */
        private static int indexOfIgnoreCase(String value, String needle) {
            return indexOfIgnoreCase(value, needle, 0);
        }

        private static int indexOfIgnoreCase(String value, String needle, int from) {
            var limit = value.length() - needle.length();
            for (var index = Math.max(from, 0); index <= limit; index++) {
                if (matchesIgnoreCase(value, needle, index)) {
                    return index;
                }
            }
            return -1;
        }

        private static boolean matchesIgnoreCase(String value, String needle, int from) {
            for (var offset = 0; offset < needle.length(); offset++) {
                if (Character.toLowerCase(value.charAt(from + offset)) != needle.charAt(offset)) {
                    return false;
                }
            }
            return true;
        }

        private static String trimQuotes(String target) {
            var trimmed = target.trim();
            if (trimmed.length() >= 2 && (trimmed.charAt(0) == '\'' || trimmed.charAt(0) == '"')) {
                return trimmed.substring(1, trimmed.length() - 1).trim();
            }
            return trimmed;
        }

        private static void escapeText(StringBuilder out, String text) {
            for (var index = 0; index < text.length(); index++) {
                var character = text.charAt(index);
                switch (character) {
                    case '&' -> out.append("&amp;");
                    case '<' -> out.append("&lt;");
                    case '>' -> out.append("&gt;");
                    default -> {
                        if (character >= 0x20 || character == '\n' || character == '\t') {
                            out.append(character);
                        }
                    }
                }
            }
        }

        private static String escapeAttribute(String value) {
            var escaped = new StringBuilder(value.length());
            for (var index = 0; index < value.length(); index++) {
                var character = value.charAt(index);
                switch (character) {
                    case '&' -> escaped.append("&amp;");
                    case '<' -> escaped.append("&lt;");
                    case '>' -> escaped.append("&gt;");
                    case '"' -> escaped.append("&quot;");
                    case '\'' -> escaped.append("&apos;");
                    default -> escaped.append(character);
                }
            }
            return escaped.toString();
        }
    }
}
