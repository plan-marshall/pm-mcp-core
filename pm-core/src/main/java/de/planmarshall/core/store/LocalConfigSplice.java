/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static de.planmarshall.core.store.StrictJson.unreadable;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;

/**
 * Replaces one root-level member and the {@code revision} of the operator's {@code local-config.json} in its raw text
 * (Store Schemas § Operator Local Configuration). The document is the operator's and holds far more than the one member
 * a store owns, so every other byte of it, its layout included, stays as it is.
 * <p>
 * The caller has read the document strictly before: it is one JSON object that has a {@code revision} and names no
 * member twice.
 *
 * @since 0.1
 */
@UtilityClass
class LocalConfigSplice {

    /** The format version of the document, which every store of one of its members reads and writes. */
    private static final int FORMAT_VERSION = 1;

    private static final String FIELD_REVISION = "revision";

    /** The span of a value in the text; {@code start} is negative where the document has no such member. */
    private record Span(int start, int end) {

        private static final Span ABSENT = new Span(-1, -1);
    }

    private record Root(int close, Span revision, Span member) {
    }

    private record Edit(Span span, String replacement) {
    }

    /**
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @param revision the revision to write
     * @param member   the name of the root-level member
     * @param value    the member's new value as JSON
     * @return the document with the member and the revision replaced; a member it does not have is added at its end
     * @throws StoreRefusal if the document would be larger than the configuration's reader takes
     */
    static byte[] replace(Path file, byte[] document, long revision, String member, String value) {
        var written = replace(new String(document, UTF_8), revision, member, value).getBytes(UTF_8);
        if (written.length > JsonDocument.MAX_BYTES) {
            throw StoreRefusal.unreadable(file, FORMAT_VERSION,
                    "the document would be larger than %d bytes".formatted(JsonDocument.MAX_BYTES), null);
        }
        return written;
    }

    private static String replace(String raw, long revision, String member, String value) {
        var rootStart = skipWhitespace(raw, raw.startsWith("\uFEFF") ? 1 : 0);
        var root = scanRoot(raw, rootStart, member);
        var edits = new ArrayList<Edit>();
        edits.add(new Edit(root.revision(), Long.toString(revision)));
        if (root.member().start() >= 0) {
            edits.add(new Edit(root.member(), value));
        } else {
            edits.add(new Edit(new Span(root.close(), root.close()), ",\"" + member + "\":" + value));
        }
        edits.sort(Comparator.comparingInt((Edit edit) -> edit.span().start()).reversed());
        var result = new StringBuilder(raw);
        for (var edit : edits) {
            result.replace(edit.span().start(), edit.span().end(), edit.replacement());
        }
        return result.toString();
    }

    private static Root scanRoot(String raw, int rootStart, String member) {
        var revisionSpan = Span.ABSENT;
        var memberSpan = Span.ABSENT;
        var p = skipWhitespace(raw, rootStart + 1);
        while (raw.charAt(p) != '}') {
            var keyEnd = stringEnd(raw, p);
            var key = decodeKey(raw.substring(p + 1, keyEnd - 1));
            var valueStart = skipWhitespace(raw, skipWhitespace(raw, keyEnd) + 1);
            var span = new Span(valueStart, valueEnd(raw, valueStart));
            if (FIELD_REVISION.equals(key)) {
                revisionSpan = span;
            } else if (member.equals(key)) {
                memberSpan = span;
            }
            p = skipWhitespace(raw, afterValue(raw, span.end()));
        }
        return new Root(p, revisionSpan, memberSpan);
    }

    private static int afterValue(String text, int valueEnd) {
        var p = skipWhitespace(text, valueEnd);
        return p < text.length() && text.charAt(p) == ',' ? p + 1 : p;
    }

    private static int skipWhitespace(String text, int start) {
        var p = start;
        while (p < text.length() && Character.isWhitespace(text.charAt(p))) {
            p++;
        }
        return p;
    }

    private static String decodeKey(String encoded) {
        try (var parser = StrictJson.factory().createParser("\"" + encoded + "\"")) {
            parser.nextToken();
            return parser.getText();
        } catch (IOException e) {
            throw unreadable("a key in the local configuration is not a string", e);
        }
    }

    private static int stringEnd(String text, int start) {
        var p = start + 1;
        while (p < text.length()) {
            char character = text.charAt(p);
            switch (character) {
                case '\\' -> p += 2;
                case '"' -> {
                    return p + 1;
                }
                default -> p++;
            }
        }
        throw unreadable("a string in the local configuration is not closed");
    }

    private static int valueEnd(String text, int start) {
        if (start >= text.length()) {
            throw unreadable("a member of the local configuration has no value");
        }
        return switch (text.charAt(start)) {
            case '"' -> stringEnd(text, start);
            case '{', '[' -> compositeEnd(text, start);
            default -> scalarEnd(text, start);
        };
    }

    private static int compositeEnd(String text, int start) {
        var depth = 0;
        var p = start;
        while (p < text.length()) {
            var character = text.charAt(p);
            if (character == '"') {
                p = stringEnd(text, p);
                continue;
            }
            if (character == '{' || character == '[') {
                depth++;
            } else if (character == '}' || character == ']') {
                depth--;
                if (depth == 0) {
                    return p + 1;
                }
            }
            p++;
        }
        throw unreadable("an object in the local configuration is not closed");
    }

    private static int scalarEnd(String text, int start) {
        var p = start;
        while (p < text.length() && !Character.isWhitespace(text.charAt(p)) && ",}]".indexOf(text.charAt(p)) < 0) {
            p++;
        }
        return p;
    }
}
