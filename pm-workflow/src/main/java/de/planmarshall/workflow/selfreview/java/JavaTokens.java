/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.java;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.Builder;

/**
 * The tokens of a Java text: its code without white space and comments, and its comments beside it.
 * <p>
 * The reader is lexical and hand-written. It knows string and character literals, text blocks, escapes and both kinds
 * of comments; every other character that is no identifier and no number is a token of its own. A text that is no Java,
 * or that ends inside a literal, gives the tokens up to there and never fails.
 *
 * @param code     the tokens of the code in the order of the text
 * @param comments the comments in the order of the text
 * @param places   for each comment the number of tokens of the code in front of it
 * @since 0.1
 */
public record JavaTokens(List<Token> code, List<Token> comments, List<Integer> places) {

    /** What a token is. */
    public enum Kind {
        /** A name or a keyword. */
        IDENTIFIER("i"),
        /** A number. */
        NUMBER("l"),
        /** A string, a text block or a character literal. */
        TEXT("s"),
        /** One character of punctuation. */
        SYMBOL(""),
        /** A comment. */
        COMMENT("");

        private final String normalized;

        Kind(String normalized) {
            this.normalized = normalized;
        }
    }

    /**
     * One token.
     *
     * @param kind     what it is
     * @param text     its text as written, the quotes of a literal included
     * @param line     the line it starts on, from 1
     * @param lastLine the line it ends on
     * @since 0.1
     */
    @Builder
    public record Token(Kind kind, String text, int line, int lastLine) {

        /**
         * @throws NullPointerException if the kind or the text is {@code null}
         */
        public Token {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(text, "text");
        }

        /**
         * @return the token without its name or value: {@code i} for an identifier, {@code l} for a number, {@code s}
         *         for a text, and the character itself for a symbol
         */
        public String normalized() {
            return kind == Kind.SYMBOL || kind == Kind.COMMENT ? text : kind.normalized;
        }

        /**
         * @param expected a name or a symbol
         * @return whether the token is that name or symbol and no literal
         */
        public boolean is(String expected) {
            return kind != Kind.TEXT && kind != Kind.COMMENT && text.equals(expected);
        }
    }

    /**
     * Copies the lists.
     *
     * @throws NullPointerException if a list is {@code null}
     */
    public JavaTokens {
        code = List.copyOf(Objects.requireNonNull(code, "code"));
        comments = List.copyOf(Objects.requireNonNull(comments, "comments"));
        places = List.copyOf(Objects.requireNonNull(places, "places"));
    }

    /**
     * @param text a Java text
     * @return its tokens
     */
    public static JavaTokens of(String text) {
        return new Lexer(Objects.requireNonNull(text, "text")).read();
    }

    /** One pass over a text. */
    private static final class Lexer {

        private final String text;
        private final List<Token> code = new ArrayList<>();
        private final List<Token> comments = new ArrayList<>();
        private final List<Integer> places = new ArrayList<>();
        private int index;
        private int line = 1;

        private Lexer(String text) {
            this.text = text;
        }

        private JavaTokens read() {
            while (index < text.length()) {
                var character = text.charAt(index);
                if (Character.isWhitespace(character)) {
                    advance(1);
                } else if (text.startsWith("//", index)) {
                    take(Kind.COMMENT, endOfLine());
                } else if (text.startsWith("/*", index)) {
                    take(Kind.COMMENT, endOfComment());
                } else if (character == '"' || character == '\'') {
                    take(Kind.TEXT, text.startsWith("\"\"\"", index) ? endOfTextBlock() : endOfQuoted(character));
                } else if (Character.isDigit(character)) {
                    take(Kind.NUMBER, endOfNumber());
                } else if (Character.isJavaIdentifierStart(character)) {
                    take(Kind.IDENTIFIER, endOfIdentifier());
                } else {
                    take(Kind.SYMBOL, index + 1);
                }
            }
            return new JavaTokens(code, comments, places);
        }

        private void take(Kind kind, int end) {
            var start = index;
            var firstLine = line;
            advance(end - index);
            var token = new Token(kind, text.substring(start, end), firstLine, line);
            if (kind == Kind.COMMENT) {
                comments.add(token);
                places.add(code.size());
            } else {
                code.add(token);
            }
        }

        private void advance(int characters) {
            var end = index + characters;
            while (index < end) {
                if (text.charAt(index) == '\n') {
                    line++;
                }
                index++;
            }
        }

        private int endOfComment() {
            var end = text.indexOf("*/", index + 2);
            return end < 0 ? text.length() : end + 2;
        }

        /** The end of the line for the compiler; the lines themselves are counted as git counts them, by line feeds. */
        private int endOfLine() {
            var end = index;
            while (end < text.length() && !isLineBreak(text.charAt(end))) {
                end++;
            }
            return end;
        }

        private static boolean isLineBreak(char character) {
            return character == '\n' || character == '\r';
        }

        private int endOfNumber() {
            var end = index;
            while (end < text.length() && (Character.isLetterOrDigit(text.charAt(end)) || text.charAt(end) == '.'
                    || text.charAt(end) == '_')) {
                end++;
            }
            return end;
        }

        private int endOfIdentifier() {
            var end = index;
            while (end < text.length() && Character.isJavaIdentifierPart(text.charAt(end))) {
                end++;
            }
            return end;
        }

        private int endOfTextBlock() {
            var end = index + 3;
            while (end < text.length() && !text.startsWith("\"\"\"", end)) {
                end += text.charAt(end) == '\\' ? 2 : 1;
            }
            return Math.min(text.length(), end + 3);
        }

        /** The end of a literal of one line; one that is not closed ends before the line break. */
        private int endOfQuoted(char quote) {
            var end = index + 1;
            while (end < text.length() && text.charAt(end) != quote && !isLineBreak(text.charAt(end))) {
                end += text.charAt(end) == '\\' ? 2 : 1;
            }
            if (end >= text.length()) {
                return text.length();
            }
            return text.charAt(end) == quote ? end + 1 : end;
        }
    }
}
