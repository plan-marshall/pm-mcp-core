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
import java.util.Set;


import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * Where a guard or a call stands in the body of a member: what comes before it, and the branches in which it lies. A
 * branch is what need not run: the statement behind an {@code if}, an {@code else} or the head of a loop, an arm of a
 * {@code switch}, a {@code catch} and a lambda. A return in front of it, a conditional expression and the parts of an
 * {@code &&} are not read.
 *
 * @param position its place among the tokens of the body
 * @param branches where each branch around it starts, the outermost first
 * @since 0.1
 */
record CodePlace(int position, List<Integer> branches) {

    /** The place of what has no statement of its own. */
    static final CodePlace START = new CodePlace(0, List.of());

    private static final String IF = "if";
    private static final String ELSE = "else";
    private static final String CATCH = "catch";
    private static final String CASE = "case";
    private static final String DEFAULT = "default";

    private static final Set<String> WITH_BRANCH = Set.of(IF, "for", "while", CATCH);
    private static final Set<String> WITH_HEAD = Set.of(IF, "for", "while", "switch", "synchronized");

    /** @throws NullPointerException if the branches are {@code null} */
    CodePlace {
        branches = List.copyOf(branches);
    }

    /**
     * @param body     the tokens of a body
     * @param position a place in it
     * @return the place with its branches
     */
    static CodePlace of(List<Token> body, int position) {
        var branches = new ArrayList<Integer>();
        for (var index = 0; index < position; index++) {
            var start = branchStart(body, index);
            if (start >= 0 && start <= position && position < branchEnd(body, index, start)) {
                branches.add(start);
            }
        }
        return new CodePlace(position, branches);
    }

    /** @return the number of branches around it */
    int depth() {
        return branches.size();
    }

    /**
     * @param other another place of the same body
     * @return whether every way to the other one leads through this one first, as far as the branches tell
     */
    boolean isOnTheWayTo(CodePlace other) {
        return position < other.position && other.branches.containsAll(branches);
    }

    /** Where the branch a token opens starts; -1 when it opens none. */
    private static int branchStart(List<Token> body, int index) {
        var token = body.get(index);
        if (index + 1 == body.size()) {
            return -1;
        }
        if (token.kind() == Kind.IDENTIFIER && WITH_BRANCH.contains(token.text()) && body.get(index + 1).is("(")) {
            return JavaSource.closing(body, index + 1) + 1;
        }
        if (isArm(body, index)) {
            return index;
        }
        if (isArrow(body, index)) {
            return index + 2;
        }
        return token.is(ELSE) ? index + 1 : -1;
    }

    private static int branchEnd(List<Token> body, int index, int start) {
        if (isArm(body, index)) {
            return endOfArm(body, index);
        }
        return isArrow(body, index) ? endOfLambda(body, start) : endOfStatement(body, start);
    }

    private static boolean isArm(List<Token> body, int index) {
        return body.get(index).is(CASE) || body.get(index).is(DEFAULT) && index + 1 < body.size()
                && (body.get(index + 1).is(":") || isArrow(body, index + 1));
    }

    /**
     * @param tokens some tokens
     * @param index  a position
     * @return whether an arrow stands there
     */
    static boolean isArrow(List<Token> tokens, int index) {
        return index + 1 < tokens.size() && tokens.get(index).is("-") && tokens.get(index + 1).is(">");
    }

    private static int endOfArm(List<Token> body, int arm) {
        var index = arm + 1;
        while (index < body.size() && !isArm(body, index) && !isClosing(body.get(index))) {
            index = behind(body, index);
        }
        return index;
    }

    /**
     * @param tokens some tokens
     * @param start  where the body of a lambda starts
     * @return the position behind it
     */
    static int endOfLambda(List<Token> tokens, int start) {
        if (start < tokens.size() && tokens.get(start).is("{")) {
            return JavaSource.closing(tokens, start) + 1;
        }
        var index = start;
        while (index < tokens.size() && !tokens.get(index).is(",") && !tokens.get(index).is(";")
                && !isClosing(tokens.get(index))) {
            index = behind(tokens, index);
        }
        return index;
    }

    /**
     * @param tokens some tokens
     * @param start  where a statement starts
     * @return the position behind it with everything that belongs to it, as the {@code else} of an {@code if}
     */
    static int endOfStatement(List<Token> tokens, int start) {
        if (start >= tokens.size()) {
            return tokens.size();
        }
        var token = tokens.get(start);
        if (token.is("{")) {
            return JavaSource.closing(tokens, start) + 1;
        }
        if (token.kind() == Kind.IDENTIFIER && WITH_HEAD.contains(token.text()) && follows(tokens, start, "(")) {
            var end = endOfStatement(tokens, JavaSource.closing(tokens, start + 1) + 1);
            return token.is(IF) && end < tokens.size() && tokens.get(end).is(ELSE) ? endOfStatement(tokens, end + 1)
                    : end;
        }
        if (token.is("try")) {
            return endOfTry(tokens, start);
        }
        if (token.is("do")) {
            return endOfSimple(tokens, endOfStatement(tokens, start + 1));
        }
        var isLabel = token.kind() == Kind.IDENTIFIER && follows(tokens, start, ":")
                && !follows(tokens, start + 1, ":");
        return isLabel ? endOfStatement(tokens, start + 2) : endOfSimple(tokens, start);
    }

    private static int endOfTry(List<Token> tokens, int start) {
        var end = endOfStatement(tokens, behindHead(tokens, start));
        while (end < tokens.size() && (tokens.get(end).is(CATCH) || tokens.get(end).is("finally"))) {
            end = endOfStatement(tokens, behindHead(tokens, end));
        }
        return end;
    }

    /** The position behind a keyword and the brackets that can follow it. */
    private static int behindHead(List<Token> tokens, int keyword) {
        return follows(tokens, keyword, "(") ? JavaSource.closing(tokens, keyword + 1) + 1 : keyword + 1;
    }

    private static int endOfSimple(List<Token> tokens, int start) {
        var index = start;
        while (index < tokens.size() && !tokens.get(index).is(";") && !isClosing(tokens.get(index))) {
            index = behind(tokens, index);
        }
        return index < tokens.size() && tokens.get(index).is(";") ? index + 1 : index;
    }

    private static boolean follows(List<Token> tokens, int index, String symbol) {
        return index + 1 < tokens.size() && tokens.get(index + 1).is(symbol);
    }

    private static int behind(List<Token> tokens, int index) {
        var token = tokens.get(index);
        return token.is("(") || token.is("[") || token.is("{") ? JavaSource.closing(tokens, index) + 1 : index + 1;
    }

    private static boolean isClosing(Token token) {
        return token.is(")") || token.is("]") || token.is("}");
    }
}
