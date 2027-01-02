/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dsl;

import java.util.Optional;


import lombok.experimental.UtilityClass;

/**
 * The characters no unit text holds, because they can hide what a text says, turn the direction in which it is shown
 * or look like a blank: a control character, a format character, a line separator, a paragraph separator, a space
 * other than the blank, half a pair of surrogates, a character of private use and a character that is not assigned.
 * The kind of a character is its general category as {@link Character#getType(int)} reports it.
 * <p>
 * This is the one definition of the rule for {@link UnitFrontmatterReader}, which refuses them on every frontmatter
 * line, and {@link WorkflowLexer}, which refuses them in a comment and in the JSON of an {@code instance} line. A
 * tab is the one control character the lexer admits as whitespace, as the lexer of the shared workflow core does; the
 * frontmatter reader refuses it. Apart from that tab exception of the lexer, the rule matches the rule of the core, so
 * both parsers refuse the same characters at the same place.
 *
 * @since 0.1
 */
@UtilityClass
class HiddenCharacters {

    /**
     * Names what a character is that a unit text does not hold.
     *
     * @param codePoint the character
     * @return the name of its kind, for a message, or empty for a character that a text may hold
     */
    static Optional<String> kindOf(int codePoint) {
        if (Character.isISOControl(codePoint)) {
            return Optional.of("control character");
        }
        if (codePoint == ' ') {
            return Optional.empty();
        }
        return Optional.ofNullable(switch (Character.getType(codePoint)) {
            case Character.FORMAT -> "format character";
            case Character.LINE_SEPARATOR -> "line separator";
            case Character.PARAGRAPH_SEPARATOR -> "paragraph separator";
            case Character.SPACE_SEPARATOR -> "space other than the blank";
            case Character.SURROGATE -> "surrogate without its pair";
            case Character.PRIVATE_USE -> "character of private use";
            case Character.UNASSIGNED -> "character that is not assigned";
            default -> null;
        });
    }

    /**
     * Writes a refused character for a message as its code point, so the message hides nothing and reorders nothing.
     *
     * @param codePoint the character
     * @return the character as {@code U+} and its hexadecimal number
     */
    static String visible(int codePoint) {
        return "U+%04X".formatted(codePoint);
    }
}
