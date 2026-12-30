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

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * How strong a guard is, as far as the closed list of pairs says it: the call that decides, whether its answer is
 * negated, and what it is asked about. A condition that throws refuses more when its call matches more; negated it
 * refuses more when the call matches less, so {@code contains} is the stronger of a pair in the one and the weaker in
 * the other.
 *
 * @param form     the call that decides; empty when none does
 * @param negated  whether the guard refuses what the call does not match
 * @param operands the variables, literals and comparisons beside that call in their order, one text per part of an
 *                 {@code &&}, sorted, because the parts can change their places
 * @since 0.1
 */
record GuardStrength(String form, boolean negated, List<String> operands) {

    /** The strength of a guard no pair compares. */
    static final GuardStrength NONE = new GuardStrength("", false, List.of());

    private static final String IS_BLANK = "isBlank";
    private static final String IS_EMPTY = "isEmpty";

    /** An emptiness after a trim: neither it nor a blankness matches everything the other one does. */
    private static final String TRIMMED_EMPTY = "trim().isEmpty";
    private static final String EQUALS = "equals";
    private static final String CONTENT_EQUALS = "contentEquals";
    private static final String CONTAINS = "contains";
    private static final String MATCHES = "matches";
    private static final String NOT_NULL = "notNull";
    static final String IS_EQUAL = "isEqual";
    private static final String CONSTANT_TIME_EQUALS = "constantTimeEquals";
    private static final String CONSTANT_TIME_ARE_EQUAL = "constantTimeAreEqual";

    /** The forms that are weaker whatever the condition does with their answer. */
    private static final Map<String, Set<String>> WEAKER = Map.of(
            IS_EQUAL, Set.of(EQUALS, CONTENT_EQUALS),
            CONSTANT_TIME_EQUALS, Set.of(EQUALS, CONTENT_EQUALS),
            CONSTANT_TIME_ARE_EQUAL, Set.of(EQUALS, CONTENT_EQUALS),
            "toRealPath", Set.of("normalize", "toAbsolutePath"),
            "notBlank", Set.of("notEmpty", NOT_NULL),
            "notEmpty", Set.of(NOT_NULL));

    /** The forms that match less than each form. */
    private static final Map<String, Set<String>> NARROWER = Map.of(
            IS_BLANK, Set.of(IS_EMPTY),
            TRIMMED_EMPTY, Set.of(IS_EMPTY),
            CONTAINS, Set.of("startsWith"),
            "find", Set.of(MATCHES, "lookingAt"),
            "lookingAt", Set.of(MATCHES),
            "equalsIgnoreCase", Set.of(EQUALS, CONTENT_EQUALS, IS_EQUAL, CONSTANT_TIME_EQUALS,
                    CONSTANT_TIME_ARE_EQUAL));

    private static final Set<String> LISTED_FORMS = listed();

    /** The compares in constant time, of which none is weaker than another. */
    private static final Set<String> CONSTANT_TIME = Set.of(IS_EQUAL, CONSTANT_TIME_EQUALS, CONSTANT_TIME_ARE_EQUAL);

    /** The compares whose two sides can change their places. */
    private static final Set<String> SYMMETRIC = Set.of(EQUALS, CONTENT_EQUALS, "equalsIgnoreCase", IS_EQUAL,
            CONSTANT_TIME_EQUALS, CONSTANT_TIME_ARE_EQUAL);

    private static final String STRIP = "strip";
    private static final String TRIM = "trim";
    private static final Set<String> TRIMS = Set.of(STRIP, TRIM);

    /** What turns a text into the bytes a constant-time compare needs, and the symbols that only group. */
    private static final Set<String> NO_OPERAND = Set.of("getBytes", "UTF_8", "(", ")", ".", ",");

    /** @throws NullPointerException if a component is {@code null} */
    GuardStrength {
        operands = List.copyOf(operands);
    }

    private static Set<String> listed() {
        var names = new HashSet<String>();
        Stream.concat(WEAKER.entrySet().stream(), NARROWER.entrySet().stream()).forEach(entry -> {
            names.add(entry.getKey());
            names.addAll(entry.getValue());
        });
        return Set.copyOf(names);
    }

    /**
     * @param name      the name of a call that is a guard itself
     * @param arguments what it is handed
     * @return its strength
     */
    static GuardStrength ofCall(String name, List<Token> arguments) {
        return new GuardStrength(name, false, List.of(text(arguments, Set.of())));
    }

    /**
     * @param condition the tokens of a condition whose branch throws
     * @return its strength, decided by the last call the list of pairs names, else by the last call
     */
    static GuardStrength ofCondition(List<Token> condition) {
        var last = -1;
        var known = -1;
        for (var index = 0; index + 1 < condition.size(); index++) {
            if (condition.get(index).kind() == Kind.IDENTIFIER && condition.get(index + 1).is("(")) {
                last = index;
                known = LISTED_FORMS.contains(condition.get(index).text()) ? index : known;
            }
        }
        var deciding = known < 0 ? last : known;
        if (deciding < 0) {
            return new GuardStrength("", false, parts(condition, Set.of(), null));
        }
        Set<Token> leftOut = Collections.newSetFromMap(new IdentityHashMap<>());
        var negated = readNegations(condition, deciding, leftOut);
        return new GuardStrength(form(condition, deciding), negated,
                parts(condition, leftOut, condition.get(deciding)));
    }

    /** The call that decides, with a trim right in front of an emptiness: after {@code strip} it is a blankness. */
    private static String form(List<Token> condition, int call) {
        var name = condition.get(call).text();
        var isBehindCall = call >= 4 && condition.get(call - 2).is(")") && condition.get(call - 3).is("(");
        if (!IS_EMPTY.equals(name) || !isBehindCall) {
            return name;
        }
        if (condition.get(call - 4).is(STRIP)) {
            return IS_BLANK;
        }
        return condition.get(call - 4).is(TRIM) ? TRIMMED_EMPTY : name;
    }

    /**
     * Whether the answer of a call is turned around: by each {@code !} in front of it and by a comparison with
     * {@code false} on either side. The tokens that do it are collected, because they are no operand.
     */
    private static boolean readNegations(List<Token> condition, int call, Set<Token> found) {
        var negated = false;
        for (var index = 0; index < call; index++) {
            if (condition.get(index).is("!") && !condition.get(index + 1).is("=")
                    && call < endOfOperand(condition, index + 1)) {
                found.add(condition.get(index));
                negated = !negated;
            }
        }
        var after = JavaSource.closing(condition, call + 1) + 1;
        while (after < condition.size() && condition.get(after).is(")")) {
            after++;
        }
        if (isFalse(condition, after, after + 2)) {
            found.addAll(condition.subList(after, after + 3));
            negated = !negated;
        }
        var before = JavaSource.receiverStart(condition, call) - 1;
        while (before >= 0 && condition.get(before).is("(")) {
            before--;
        }
        if (isFalse(condition, before - 1, before - 2)) {
            found.addAll(condition.subList(before - 2, before + 1));
            negated = !negated;
        }
        return negated;
    }

    /** Whether a comparison at a position asks for {@code false}, or for something else than {@code true}. */
    private static boolean isFalse(List<Token> condition, int operator, int value) {
        if (Math.min(operator, value) < 0 || Math.max(operator + 1, value) >= condition.size()
                || !condition.get(operator + 1).is("=")) {
            return false;
        }
        return condition.get(operator).is("=") && condition.get(value).is("false")
                || condition.get(operator).is("!") && condition.get(value).is("true");
    }

    /** Where the operand a negation stands in front of ends: at the next connective outside its brackets. */
    private static int endOfOperand(List<Token> condition, int from) {
        var index = from;
        while (index < condition.size() && !condition.get(index).is("&") && !condition.get(index).is("|")) {
            index = condition.get(index).is("(") ? JavaSource.closing(condition, index) + 1 : index + 1;
        }
        return index;
    }

    /** The parts of a condition, the one with the call that decides marked. */
    private static List<String> parts(List<Token> condition, Set<Token> negations, @Nullable Token deciding) {
        return JavaSource.split(condition, "&&").stream().map(part -> {
            var call = IntStream.range(0, part.size()).filter(index -> part.get(index) == deciding).findFirst();
            return call.isEmpty() ? text(part, negations) : "? " + decidingPart(part, call.getAsInt(), negations);
        }).sorted().toList();
    }

    /** The operands of the call that decides; the two sides of a symmetric compare in one order. */
    private static String decidingPart(List<Token> part, int call, Set<Token> negations) {
        var receiver = JavaSource.receiverStart(part, call);
        var close = JavaSource.closing(part, call + 1);
        var arguments = JavaSource.inner(part, call + 1);
        // a static call has both sides among its arguments, and what it is made on is a type and gives no text
        var sides = Stream.concat(Stream.of(part.subList(receiver, call)), JavaSource.split(arguments, ",").stream())
                .map(side -> text(side, negations)).filter(side -> !side.isEmpty());
        var ordered = SYMMETRIC.contains(part.get(call).text()) ? sides.sorted() : sides;
        return text(part.subList(0, receiver), negations) + " " + ordered.collect(Collectors.joining(" ")) + " "
                + text(part.subList(Math.min(close + 1, part.size()), part.size()), negations);
    }

    private static String text(List<Token> tokens, Set<Token> leftOut) {
        return IntStream.range(0, tokens.size()).filter(index -> !leftOut.contains(tokens.get(index)))
                .filter(index -> !NO_OPERAND.contains(tokens.get(index).text())
                        && !TRIMS.contains(tokens.get(index).text()) && !isType(tokens, index))
                .mapToObj(index -> tokens.get(index).text()).collect(Collectors.joining(" "));
    }

    /** Whether a token names the type a static call or a constant is taken from. */
    private static boolean isType(List<Token> tokens, int index) {
        var token = tokens.get(index);
        return token.kind() == Kind.IDENTIFIER && index + 1 < tokens.size() && tokens.get(index + 1).is(".")
                && isTypeName(token.text());
    }

    /**
     * @param name a name in front of a dot
     * @return whether it is written as a type and not as a constant or a variable
     */
    static boolean isTypeName(String name) {
        return Character.isUpperCase(name.charAt(0)) && name.chars().anyMatch(Character::isLowerCase);
    }

    /**
     * @param other the strength of another guard
     * @return whether the list names this one as the stronger of the two, whatever they are asked about
     */
    boolean isStrongerForm(GuardStrength other) {
        return negated == other.negated && weakerForms().contains(other.form);
    }

    /**
     * @param other the strength of another guard
     * @return whether this one refuses at least what the other refuses, about the same operands
     */
    boolean replaces(GuardStrength other) {
        if (!operands.equals(other.operands) || negated != other.negated
                || MATCHES.equals(form) && CONTAINS.equals(other.form)) {
            // an expression and a text are not the same operand, so the one never takes the place of the other
            return false;
        }
        return isStrongerForm(other) || isConstantTime(form) && isConstantTime(other.form);
    }

    /**
     * @param form the name of a call
     * @return whether a compare of that name takes the same time whatever it compares
     */
    static boolean isConstantTime(String form) {
        return CONSTANT_TIME.contains(form);
    }

    /** @return the forms the list names as weaker in the place of this one */
    Set<String> weakerForms() {
        var weaker = new HashSet<>(WEAKER.getOrDefault(form, Set.of()));
        if (negated) {
            if (MATCHES.equals(form)) {
                weaker.add(CONTAINS);
            }
            NARROWER.forEach((wider, narrower) -> {
                if (narrower.contains(form)) {
                    weaker.add(wider);
                }
            });
        } else {
            weaker.addAll(NARROWER.getOrDefault(form, Set.of()));
        }
        return Set.copyOf(weaker);
    }
}
