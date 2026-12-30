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

import java.util.List;
import java.util.OptionalInt;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * Which declaration a name has inside a member. A local variable or a parameter hides a field of its name from its
 * declaration to the end of the block it stands in.
 *
 * @since 0.1
 */
@UtilityClass
class LocalNames {

    /** What stands in front of a name that is used, although it is a word as a type is one. */
    private static final Set<String> BEFORE_USE = Set.of("return", "throw", "new", "else", "case", "assert", "yield",
            "do", "instanceof");

    /** What a bracket that holds a list of values stands behind; behind anything else it opens a block. */
    private static final Set<String> BEFORE_VALUES = Set.of("=", "]", "{", ",", "(");

    /**
     * @param side     a file
     * @param member   a member of it
     * @param position a place in its body
     * @param name     a name
     * @return whether the name is that of a local variable or a parameter there
     */
    static boolean isLocal(JavaSource side, Member member, int position, String name) {
        var code = side.code();
        var place = member.bodyFrom() + position;
        var index = previous(code, member, place, name);
        while (index.isPresent()) {
            if (isDeclaredFor(code, index.getAsInt(), place)) {
                return true;
            }
            index = previous(code, member, index.getAsInt(), name);
        }
        return false;
    }

    /**
     * @param code   the tokens of a file
     * @param member a member of it
     * @param before a position in it
     * @param name   a name
     * @return the nearest position of the name in front of that one whose block is still open; empty without one
     */
    static OptionalInt previous(List<Token> code, Member member, int before, String name) {
        var index = before - 1;
        while (index > member.from()) {
            if (code.get(index).is("}")) {
                // what a closed block declares is not in reach
                index = JavaSource.opening(code, index);
            } else if (code.get(index).is(name)) {
                return OptionalInt.of(index);
            }
            index--;
        }
        return OptionalInt.empty();
    }

    /**
     * @param code the tokens of a file
     * @param name the position of a name
     * @return the arrow of a lambda behind a name that stands alone or in a list of names; -1 for every other name
     */
    static int arrowBehind(List<Token> code, int name) {
        var end = name + 1;
        if (code.get(name - 1).is("(") || code.get(name - 1).is(",")) {
            while (end < code.size() && (code.get(end).is(",") || code.get(end).kind() == Kind.IDENTIFIER)) {
                end++;
            }
            end = end < code.size() && code.get(end).is(")") ? end + 1 : name + 1;
        }
        return CodePlace.isArrow(code, end) ? end : -1;
    }

    private static boolean isDeclaredFor(List<Token> code, int name, int place) {
        var arrow = arrowBehind(code, name);
        if (arrow >= 0) {
            return place < CodePlace.endOfLambda(code, arrow + 2);
        }
        return isDeclaration(code, name) && place < CodePlace.endOfScope(code, name);
    }

    private static boolean isDeclaration(List<Token> code, int name) {
        if (GuardStrength.isTypeName(code.get(name).text()) || isInFrontOfAName(code, name)) {
            return false;
        }
        var before = code.get(name - 1);
        if (before.is(">")) {
            var open = JavaSource.openingOfTypeArguments(code, name - 1);
            return open > 0 && GuardStrength.isTypeName(code.get(open - 1).text());
        }
        return before.kind() == Kind.IDENTIFIER && !BEFORE_USE.contains(before.text()) || before.is("]")
                || before.is(".") && code.get(name - 2).is(".") || before.is(",") && isFurtherVariable(code, name - 1);
    }

    /** Whether a word is followed as a type, an annotation or a method is; {@code when} stands behind a pattern. */
    private static boolean isInFrontOfAName(List<Token> code, int word) {
        if (word + 1 >= code.size()) {
            return false;
        }
        var next = code.get(word + 1);
        return next.kind() == Kind.IDENTIFIER && !next.is("when") || next.is("(") || next.is("<") || next.is("{");
    }

    /** Whether a comma parts the variables of one declaration: outside the brackets of a call or of values. */
    private static boolean isFurtherVariable(List<Token> code, int comma) {
        var open = CodePlace.openingAround(code, comma);
        return open > 0 && (code.get(open).is("{") && !BEFORE_VALUES.contains(code.get(open - 1).text())
                || code.get(open).is("(") && code.get(open - 1).is("for"));
    }
}
