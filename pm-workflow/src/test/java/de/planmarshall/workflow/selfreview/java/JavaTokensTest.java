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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/** The Java texts are the contract: the reader follows the lexical grammar of the language. */
@DisplayName("The tokens of a Java text")
class JavaTokensTest {

    private static List<String> normalized(String text) {
        return JavaTokens.of(text).code().stream().map(Token::normalized).toList();
    }

    @Test
    @DisplayName("a token keeps its text and answers its normalized form")
    void textAndNormalizedForm() {
        var tokens = JavaTokens.of("int a1 = 0x1F_L + \"x\";").code();

        assertEquals(List.of("int", "a1", "=", "0x1F_L", "+", "\"x\"", ";"), tokens.stream().map(Token::text).toList(),
                "the texts as they are written");
        assertEquals(List.of("i", "i", "=", "l", "+", "s", ";"), normalized("int a1 = 0x1F_L + \"x\";"),
                "names, numbers and texts are normalized");
    }

    @Test
    @DisplayName("comments stand beside the code, with their lines")
    void commentsAreNoCode() {
        var tokens = JavaTokens.of("/** a\n * b */\nint x; // if (y) throw\n/* open");

        assertEquals(3, tokens.code().size(), "the declaration is the code");
        assertEquals(new Token(Kind.COMMENT, "/** a\n * b */", 1, 2), tokens.comments().getFirst(),
                "a comment over two lines");
        assertEquals(3, tokens.comments().size(), "an open comment ends with the text");
        assertEquals(3, tokens.code().getFirst().line(), "the code stands behind the comment");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"\"a\\\"b // c\"", "'\\''", "\"\"\"\n a \"quoted\" /* no */\n \\\"\"\" end\"\"\"", "\"\"",
            "'\"'"})
    @DisplayName("a literal is one token, whatever it holds")
    void literalIsOneToken(String literal) {
        var tokens = JavaTokens.of(literal + ";");

        assertEquals(List.of(literal, ";"), tokens.code().stream().map(Token::text).toList(),
                "the literal is one token");
        assertTrue(tokens.comments().isEmpty(), "no comment starts in a literal");
    }

    @Test
    @DisplayName("the token behind a text block stands on its own line")
    void lineBehindTextBlock() {
        var tokens = JavaTokens.of("x = \"\"\"\n a\n b\"\"\";\ny").code();

        assertEquals(1, tokens.get(2).line(), "the block starts on the first line");
        assertEquals(3, tokens.get(2).lastLine(), "the block ends on the third line");
        assertEquals(4, tokens.getLast().line(), "the name stands on the fourth line");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"\"open", "\"open\\", "\"\"\"open\\", "'", "/*"})
    @DisplayName("a text that ends inside a literal gives its tokens up to there")
    void unterminatedText(String text) {
        var tokens = JavaTokens.of(text);

        assertEquals(1, tokens.code().size() + tokens.comments().size(), "the rest is one token");
    }

    @Test
    @DisplayName("a string that is not closed ends with its line")
    void unclosedStringEndsWithLine() {
        assertEquals(List.of("s", "i"), normalized("\"open\nname"), "the next line is code again");
    }

    @Test
    @DisplayName("a literal is no name, also when it holds the text of one")
    void literalIsNoName() {
        assertFalse(JavaTokens.of("\"throw\"").code().getFirst().is("\"throw\""), "a text is never a keyword");
        assertTrue(JavaTokens.of("throw").code().getFirst().is("throw"), "the word itself is a keyword");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\r", "\n", "\r\n"})
    @DisplayName("a line comment and an open string end at every line break")
    void lineBreaks(String lineBreak) {
        assertEquals(List.of("i"), normalized("// note" + lineBreak + "name"), "the next line is code");
        assertEquals(List.of("s", "i"), normalized("\"open" + lineBreak + "name"), "the next line is code again");
    }
}
