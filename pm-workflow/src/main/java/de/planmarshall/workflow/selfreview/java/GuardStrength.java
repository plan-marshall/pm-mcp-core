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

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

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
 * @param operands the variables, literals and comparisons beside that call, sorted
 * @since 0.1
 */
record GuardStrength(String form, boolean negated, List<String> operands) {

    /** The strength of a guard no pair compares. */
    static final GuardStrength NONE = new GuardStrength("", false, List.of());

    private static final String IS_BLANK = "isBlank";
    private static final String IS_EMPTY = "isEmpty";
    private static final String EQUALS = "equals";
    private static final String CONTENT_EQUALS = "contentEquals";
    private static final String MATCHES = "matches";
    private static final String NOT_NULL = "notNull";

    /** The forms that are weaker whatever the condition does with their answer. */
    private static final Map<String, Set<String>> WEAKER = Map.of(
            "isEqual", Set.of(EQUALS, CONTENT_EQUALS),
            "constantTimeEquals", Set.of(EQUALS, CONTENT_EQUALS),
            "constantTimeAreEqual", Set.of(EQUALS, CONTENT_EQUALS),
            "toRealPath", Set.of("normalize", "toAbsolutePath"),
            "notBlank", Set.of("notEmpty", NOT_NULL),
            "notEmpty", Set.of(NOT_NULL));

    /** The forms that match less than each form. */
    private static final Map<String, Set<String>> NARROWER = Map.of(
            IS_BLANK, Set.of(IS_EMPTY),
            "contains", Set.of("startsWith", MATCHES),
            "find", Set.of(MATCHES, "lookingAt"),
            "lookingAt", Set.of(MATCHES),
            "equalsIgnoreCase", Set.of(EQUALS, CONTENT_EQUALS, "isEqual", "constantTimeEquals"));

    private static final Set<String> LISTED = listed();

    private static final Set<String> TRIMS = Set.of("strip", "trim");

    /** What turns a text into the bytes a constant-time compare needs, and the symbols that only group. */
    private static final Set<String> NO_OPERAND = Set.of("getBytes", "UTF_8", "(", ")", ".", ",", "!");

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
        return new GuardStrength(name, false, operands(arguments, -1));
    }

    /**
     * @param condition the tokens of a condition whose branch throws
     * @return its strength, decided by the last call the list of pairs names, else by the last call
     */
    static GuardStrength ofCondition(List<Token> condition) {
        var last = -1;
        var known = -1;
        var trimmed = false;
        for (var index = 0; index + 1 < condition.size(); index++) {
            if (condition.get(index).kind() == Kind.IDENTIFIER && condition.get(index + 1).is("(")) {
                last = index;
                known = LISTED.contains(condition.get(index).text()) ? index : known;
                trimmed |= TRIMS.contains(condition.get(index).text());
            }
        }
        var deciding = known < 0 ? last : known;
        if (deciding < 0) {
            return new GuardStrength("", false, operands(condition, deciding));
        }
        var form = condition.get(deciding).text();
        // an emptiness after a trim is a blankness
        return new GuardStrength(trimmed && IS_EMPTY.equals(form) ? IS_BLANK : form, isNegated(condition, deciding),
                operands(condition, deciding));
    }

    private static boolean isNegated(List<Token> condition, int call) {
        var negated = isComparedWithFalse(condition, JavaSource.closing(condition, call + 1) + 1);
        for (var index = 0; index < call; index++) {
            if (condition.get(index).is("!") && !condition.get(index + 1).is("=")
                    && call < endOfOperand(condition, index + 1)) {
                negated = !negated;
            }
        }
        return negated;
    }

    private static boolean isComparedWithFalse(List<Token> condition, int position) {
        if (position + 2 >= condition.size() || !condition.get(position + 1).is("=")) {
            return false;
        }
        var operator = condition.get(position);
        var value = condition.get(position + 2);
        return operator.is("=") && value.is("false") || operator.is("!") && value.is("true");
    }

    /** Where the operand a negation stands in front of ends: at the next connective outside its brackets. */
    private static int endOfOperand(List<Token> condition, int from) {
        var index = from;
        while (index < condition.size() && !condition.get(index).is("&") && !condition.get(index).is("|")) {
            index = condition.get(index).is("(") ? JavaSource.closing(condition, index) + 1 : index + 1;
        }
        return index;
    }

    private static List<String> operands(List<Token> tokens, int deciding) {
        return IntStream.range(0, tokens.size()).filter(index -> index != deciding)
                .filter(index -> !NO_OPERAND.contains(tokens.get(index).text())
                        && !TRIMS.contains(tokens.get(index).text()) && !isType(tokens, index))
                .mapToObj(index -> tokens.get(index).text()).sorted().toList();
    }

    /** Whether a token names the type a static call or a constant is taken from. */
    private static boolean isType(List<Token> tokens, int index) {
        var token = tokens.get(index);
        return token.kind() == Kind.IDENTIFIER && Character.isUpperCase(token.text().charAt(0))
                && index + 1 < tokens.size() && tokens.get(index + 1).is(".")
                && token.text().chars().anyMatch(Character::isLowerCase);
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
        return isStrongerForm(other) && operands.equals(other.operands);
    }

    /** @return the forms the list names as weaker in the place of this one */
    Set<String> weakerForms() {
        var weaker = new HashSet<>(WEAKER.getOrDefault(form, Set.of()));
        if (negated) {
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
