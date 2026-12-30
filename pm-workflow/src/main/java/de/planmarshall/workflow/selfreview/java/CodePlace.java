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
 * {@code switch}, a {@code catch}, a lambda and the body of an anonymous class. A return in front of it, a conditional
 * expression and the parts of an {@code &&} are not read.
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
    private static final String FOR = "for";
    private static final String WHILE = "while";
    private static final String TRY = "try";
    private static final String CATCH = "catch";
    private static final String CASE = "case";
    private static final String DEFAULT = "default";

    private static final Set<String> WITH_BRANCH = Set.of(IF, FOR, WHILE, CATCH);
    private static final Set<String> WITH_SCOPE = Set.of(IF, WHILE, FOR, TRY, CATCH);
    private static final Set<String> BEFORE_ARM = Set.of(";", ":", "}");
    /** What can stand in front of a type in a body, beside annotations. */
    private static final Set<String> BEFORE_TYPE = Set.of("final", "abstract", "static", "strictfp");
    private static final Set<String> WITH_HEAD = Set.of(IF, FOR, WHILE, "switch", "synchronized");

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
        var around = new ArrayList<Integer>();
        for (var index = 0; index < position; index++) {
            var start = branchStart(body, index);
            if (start >= 0 && start <= position && position < branchEnd(body, index, start)) {
                around.add(start);
            }
        }
        return new CodePlace(position, around);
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

    /**
     * @param body     the tokens of a body
     * @param handler  the position of a {@code catch}
     * @param position a place in the body
     * @return whether the {@code catch} handles what fails there, because the place lies in its {@code try}
     */
    static boolean isHandled(List<Token> body, int handler, int position) {
        var end = handler - 1;
        var start = JavaSource.opening(body, end);
        var head = headInFront(body, start);
        while (head > 0 && body.get(head - 1).is(CATCH)) {
            end = head - 2;
            start = JavaSource.opening(body, end);
            head = headInFront(body, start);
        }
        return position > (head < 0 ? start : head) && position < end;
    }

    /** Where the bracket in front of a block opens; -1 for a block without one. */
    private static int headInFront(List<Token> body, int block) {
        return block > 1 && body.get(block - 1).is(")") ? JavaSource.opening(body, block - 1) : -1;
    }

    /**
     * How far a name that is declared in brackets reaches: to the end of the {@code if}, the loop, the {@code try}, the
     * {@code catch}, the lambda or the method the brackets belong to. The variable of a negated pattern stands in
     * brackets of its own and reaches further.
     *
     * @param tokens some tokens
     * @param name   the position of the name
     * @return the position behind the last one the name reaches; the end of the tokens for any other name
     */
    static int endOfScope(List<Token> tokens, int name) {
        var open = openingAround(tokens, name);
        if (open < 1 || !tokens.get(open).is("(")) {
            return tokens.size();
        }
        var behind = JavaSource.closing(tokens, open) + 1;
        if (WITH_SCOPE.contains(tokens.get(open - 1).text())) {
            return endOfStatement(tokens, behind);
        }
        if (isArrow(tokens, behind)) {
            return endOfLambda(tokens, behind + 2);
        }
        var isMethod = behind < tokens.size() && tokens.get(behind).is("{")
                && !WITH_HEAD.contains(tokens.get(open - 1).text());
        return isMethod ? JavaSource.closing(tokens, behind) + 1 : tokens.size();
    }

    /**
     * @param tokens   some tokens
     * @param position a place in them
     * @return the position of the innermost bracket around it; not above 0 without one
     */
    static int openingAround(List<Token> tokens, int position) {
        var open = position - 1;
        while (open > 0 && !isOpening(tokens.get(open))) {
            open = isClosing(tokens.get(open)) ? JavaSource.opening(tokens, open) - 1 : open - 1;
        }
        return open;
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
        if (isArrow(body, index) && !isArrowOfArm(body, index)) {
            return index + 2;
        }
        return token.is(ELSE) || isAnonymousClass(body, index + 1) ? index + 1 : -1;
    }

    /** Whether an arrow belongs to an arm, which is a branch already. */
    private static boolean isArrowOfArm(List<Token> body, int arrow) {
        var index = arrow - 1;
        while (index >= 0 && !body.get(index).is(CASE) && !body.get(index).is(DEFAULT)) {
            if (BEFORE_ARM.contains(body.get(index).text()) || isOpening(body.get(index)) || isArrow(body, index)) {
                return false;
            }
            index = body.get(index).is(")") ? JavaSource.opening(body, index) - 1 : index - 1;
        }
        return index >= 0;
    }

    /** Whether a bracket opens the body of a class that is made where it stands. */
    private static boolean isAnonymousClass(List<Token> body, int block) {
        var head = body.get(block).is("{") ? headInFront(body, block) : -1;
        var index = head - 1;
        while (index > 0 && !body.get(index).is("new")) {
            var part = body.get(index).is(")") ? JavaSource.opening(body, index) : index;
            var isOfType = part < index ? JavaSource.isOfAnnotation(body, part)
                    : JavaSource.isInTypeArguments(body.get(index));
            if (!isOfType) {
                return false;
            }
            index = part - 1;
        }
        return index >= 0 && index < head - 1 && body.get(index).is("new");
    }

    private static int branchEnd(List<Token> body, int index, int start) {
        if (isArm(body, index)) {
            return endOfArm(body, index);
        }
        if (isArrow(body, index)) {
            return endOfLambda(body, start);
        }
        return isAnonymousClass(body, start) ? JavaSource.closing(body, start) : endOfStatement(body, start);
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
        if (token.is(TRY)) {
            return endOfTry(tokens, start);
        }
        var declared = behindModifiers(tokens, start);
        if (declaresType(tokens, declared)) {
            return endOfType(tokens, declared);
        }
        if (token.is("do")) {
            return endOfSimple(tokens, endOfStatement(tokens, start + 1));
        }
        return isLabel(tokens, start) ? endOfStatement(tokens, start + 2) : endOfSimple(tokens, start);
    }

    /**
     * @param tokens some tokens
     * @param start  where a statement starts
     * @return whether it starts with a label
     */
    static boolean isLabel(List<Token> tokens, int start) {
        return tokens.get(start).kind() == Kind.IDENTIFIER && follows(tokens, start, ":")
                && !follows(tokens, start + 1, ":");
    }

    /** A keyword of a type in front of the name of one; {@code record} alone can be a variable. */
    private static boolean declaresType(List<Token> tokens, int start) {
        return start + 2 < tokens.size() && JavaSource.TYPE_KEYWORDS.contains(tokens.get(start).text())
                && tokens.get(start + 1).kind() == Kind.IDENTIFIER
                && !tokens.get(start + 2).is("=") && !tokens.get(start + 2).is(";");
    }

    private static int behindModifiers(List<Token> tokens, int start) {
        var index = start;
        while (index + 1 < tokens.size()
                && (tokens.get(index).is("@") || BEFORE_TYPE.contains(tokens.get(index).text()))) {
            index = tokens.get(index).is("@") ? behindHead(tokens, JavaSource.nameOfAnnotation(tokens, index))
                    : index + 1;
        }
        return index;
    }

    private static int endOfType(List<Token> tokens, int start) {
        var body = start;
        while (body < tokens.size() && !tokens.get(body).is("{")) {
            // an annotation of a component can hold braces of its own
            body = behind(tokens, body);
        }
        return body < tokens.size() ? JavaSource.closing(tokens, body) + 1 : body;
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
        return isOpening(token) ? JavaSource.closing(tokens, index) + 1 : index + 1;
    }

    private static boolean isOpening(Token token) {
        return token.is("(") || token.is("[") || token.is("{");
    }

    private static boolean isClosing(Token token) {
        return token.is(")") || token.is("]") || token.is("}");
    }
}
