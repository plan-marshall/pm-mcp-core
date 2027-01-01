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
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.finalize.JavaTokens.Kind;
import de.planmarshall.workflow.finalize.JavaTokens.Token;
import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;

/**
 * The closed table of what counts as a guard in Java. The table names constructs and not words: a method that happens
 * to be called {@code escape} without an argument, or a check in a comment or a string, is none.
 *
 * @since 0.1
 */
@UtilityClass
class GuardConstructs {

    /** The kinds of guards. */
    enum GuardKind {
        /** A value is refused when it is {@code null}. */
        NULL_CHECK("null check"),
        /** An argument or a state is checked by a library call that throws. */
        ARGUMENT_CHECK("argument check"),
        /** A condition whose branch throws. */
        THROWING_CONDITION("condition that throws"),
        /** A path is resolved or a signature or permission is checked. */
        CONTAINMENT_OR_SIGNATURE("containment or signature check"),
        /** A value is escaped or redacted before it leaves. */
        ESCAPE("escape call"),
        /** Two secrets are compared in constant time. */
        CONSTANT_TIME_COMPARE("constant-time compare"),
        /** A failure is caught and handled. */
        CATCH("catch"),
        /** A test. */
        TEST_METHOD("test method");

        private final String label;

        GuardKind(String label) {
            this.label = label;
        }

        /** @return the kind as a reason names it */
        String label() {
            return label;
        }
    }

    /**
     * A guard in a member.
     *
     * @param kind     what it is
     * @param subject  what it guards: the checked expression, the condition, the caught types or the name of the test
     * @param strength the call that decides, for the comparison with another guard
     * @param member   the member it stands in
     * @param place    where it stands in the body of the member
     * @param lines    its lines
     */
    @Builder
    record Guard(GuardKind kind, String subject, GuardStrength strength, Member member, CodePlace place,
    LineRange lines) {

        /**
         * @param other another guard
         * @return whether the two protect by the same construct; two constant-time compares do whatever their name
         */
        boolean sameConstruct(Guard other) {
            return kind == other.kind && (kind == GuardKind.CONSTANT_TIME_COMPARE
                    || strength.form().equals(other.strength.form()));
        }
    }

    private static final Set<String> NULL_CHECKS = Set.of("requireNonNull", "checkNotNull");

    /** The checks of a range, of which every argument decides. */
    private static final Set<String> RANGE_CHECKS = Set.of("checkIndex", "checkFromToIndex", "checkFromIndexSize");

    private static final Set<String> ARGUMENT_CHECKS = Set.of("checkArgument", "checkState", "notEmpty", "notBlank",
            "notNull");

    private static final Set<String> CONTAINMENT = Set.of("toRealPath", "checkPermission", "checkValidity",
            "checkServerTrusted", "checkClientTrusted", "isSameFile");

    private static final Set<String> ESCAPES = Set.of("quoteReplacement", "encodeForHtml", "redact", "sanitize",
            "sanitise");

    private static final Set<String> TESTS = Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory",
            "TestTemplate");
    private static final String DISABLED = "Disabled";

    /**
     * @param source a Java text
     * @return its guards, in the order of the text
     */
    static List<Guard> of(JavaSource source) {
        var guards = new ArrayList<Guard>();
        for (var member : source.members()) {
            if (member.isExecutable() && member.annotations().stream().anyMatch(TESTS::contains)) {
                // a test that is switched off refuses nothing
                if (!isDisabled(source, member)) {
                    guards.add(new Guard(GuardKind.TEST_METHOD, member.name(), GuardStrength.NONE, member,
                            CodePlace.START, source.lines(member)));
                }
            } else {
                new Scan(source.body(member), member, guards).read();
            }
        }
        return List.copyOf(guards);
    }

    /** Whether a test is switched off by itself or with a class it stands in. */
    private static boolean isDisabled(JavaSource source, Member test) {
        return test.annotations().contains(DISABLED) || source.types().stream()
                .anyMatch(type -> type.annotations().contains(DISABLED)
                        && (test.type() + ".").startsWith(type.name() + "."));
    }

    /**
     * @param tokens some tokens
     * @return their text, as two expressions are compared
     */
    static String text(List<Token> tokens) {
        return tokens.stream().map(Token::text).collect(Collectors.joining(" "));
    }

    /** One pass over the body of a member. */
    private static final class Scan {

        private final List<Token> body;
        private final Member member;
        private final List<Guard> guards;

        private Scan(List<Token> body, Member member, List<Guard> guards) {
            this.body = body;
            this.member = member;
            this.guards = guards;
        }

        private void read() {
            for (var index = 0; index + 1 < body.size(); index++) {
                if (body.get(index).kind() == Kind.IDENTIFIER && body.get(index + 1).is("(")) {
                    var close = JavaSource.closing(body, index + 1);
                    switch (body.get(index).text()) {
                        case "if" -> readCondition(index, close);
                        case "catch" -> readCatch(index, close);
                        default -> readCall(index, close);
                    }
                }
            }
        }

        private void readCondition(int index, int close) {
            if (close + 1 >= body.size() || !throwsIn(close + 1)) {
                return;
            }
            for (var part : JavaSource.split(JavaSource.inner(body, index + 1), "||")) {
                var nullChecked = nullChecked(part);
                if (nullChecked.isEmpty()) {
                    add(GuardKind.THROWING_CONDITION, text(part), GuardStrength.ofCondition(part), index,
                            new LineRange(part.getFirst().line(), body.get(close).lastLine()));
                } else {
                    add(GuardKind.NULL_CHECK, text(nullChecked), GuardStrength.NONE, index,
                            new LineRange(part.getFirst().line(), body.get(close).lastLine()));
                }
            }
        }

        /**
         * Whether the branch itself throws: a statement of it, also behind a label or in a block of its own, not one of
         * a branch below it.
         */
        private boolean throwsIn(int branch) {
            var end = CodePlace.endOfStatement(body, branch);
            var index = branch;
            while (index < end && !body.get(index).is("throw")) {
                if (body.get(index).is("{") || body.get(index).is("}")) {
                    index++;
                } else if (CodePlace.isLabel(body, index)) {
                    index += 2;
                } else {
                    index = Math.max(index + 1, CodePlace.endOfStatement(body, index));
                }
            }
            return index < end;
        }

        /** The expression a comparison with {@code null} checks; empty when the condition is another one. */
        private static List<Token> nullChecked(List<Token> part) {
            var size = part.size();
            if (size <= 3) {
                return List.of();
            }
            if (part.get(size - 1).is("null") && part.get(size - 2).is("=") && part.get(size - 3).is("=")) {
                return checked(part.subList(0, size - 3));
            }
            if (part.get(0).is("null") && part.get(1).is("=") && part.get(2).is("=")) {
                return checked(part.subList(3, size));
            }
            return List.of();
        }

        /**
         * What is compared with {@code null}, unless a connective or a negation at the level of the comparison makes
         * the condition more. Operators inside brackets, such as an array index or the arguments of a call, belong to
         * the expression and not to the condition.
         */
        private static List<Token> checked(List<Token> expression) {
            var depth = 0;
            for (var token : expression) {
                if (token.kind() == Kind.SYMBOL) {
                    depth += switch (token.text()) {
                        case "(", "[", "{" -> 1;
                        case ")", "]", "}" -> -1;
                        default -> 0;
                    };
                }
                if (depth == 0 && (token.is("&") || token.is("!"))) {
                    return List.of();
                }
            }
            return expression;
        }

        private void readCatch(int index, int close) {
            var open = close + 1;
            if (open < body.size() && body.get(open).is("{") && JavaSource.closing(body, open) > open + 1) {
                add(GuardKind.CATCH, text(caught(JavaSource.inner(body, index + 1))), GuardStrength.NONE,
                        index, lines(index, close));
            }
        }

        /** The caught types, without the name of the variable. */
        private static List<Token> caught(List<Token> parameter) {
            return parameter.subList(0, Math.max(0, parameter.size() - 1));
        }

        private void readCall(int index, int close) {
            var name = body.get(index).text();
            var inner = JavaSource.inner(body, index + 1);
            var arguments = JavaSource.split(inner, ",");
            var first = arguments.isEmpty() ? "" : text(arguments.getFirst());
            var receiver = receiver(index);
            var strength = GuardStrength.ofCall(name, arguments.isEmpty() ? List.of() : arguments.getFirst());
            if (NULL_CHECKS.contains(name) && !arguments.isEmpty()) {
                add(GuardKind.NULL_CHECK, first, GuardStrength.NONE, index, lines(index, close));
            } else if (RANGE_CHECKS.contains(name)) {
                add(GuardKind.ARGUMENT_CHECK, text(inner), strength, index, lines(index, close));
            } else if (ARGUMENT_CHECKS.contains(name) && !arguments.isEmpty()) {
                add(GuardKind.ARGUMENT_CHECK, first, strength, index, lines(index, close));
            } else if (GuardStrength.isConstantTime(name)
                    && (!GuardStrength.IS_EQUAL.equals(name) || isCallOf(receiver, "MessageDigest"))) {
                add(GuardKind.CONSTANT_TIME_COMPARE, text(inner), strength, index, lines(index, close));
            } else if (CONTAINMENT.contains(name) || "verify".equals(name) && verifies(receiver)) {
                add(GuardKind.CONTAINMENT_OR_SIGNATURE, withoutNormalizing(receiver) + " " + first, strength,
                        index, lines(index, close));
            } else if (!arguments.isEmpty() && escapes(name, receiver)) {
                add(GuardKind.ESCAPE, first, strength, index, lines(index, close));
            }
        }

        /** What a call is made on, with the calls in front of it; empty for a call without a receiver. */
        private String receiver(int index) {
            var start = JavaSource.receiverStart(body, index);
            return start == index ? "" : text(body.subList(start, JavaSource.behindReceiver(body, index) - 1));
        }

        /** The real path of a path is the same whether it was made absolute or normalized before. */
        private static String withoutNormalizing(String receiver) {
            return receiver.replace(" . normalize ( )", "").replace(" . toAbsolutePath ( )", "");
        }

        private static boolean isCallOf(String receiver, String type) {
            return receiver.equals(type) || receiver.endsWith(". " + type);
        }

        private static boolean verifies(String receiver) {
            var lower = receiver.toLowerCase(Locale.ROOT);
            return lower.contains("signature") || lower.contains("verifier") || lower.contains("certificate");
        }

        private static boolean escapes(String name, String receiver) {
            return ESCAPES.contains(name) || name.startsWith("escape") || "quote".equals(name)
                    && (isCallOf(receiver, "Pattern") || isCallOf(receiver, "Matcher"))
                    || "encode".equals(name) && isCallOf(receiver, "URLEncoder");
        }

        private LineRange lines(int first, int last) {
            return new LineRange(body.get(first).line(), body.get(last).lastLine());
        }

        private void add(GuardKind kind, String subject, GuardStrength strength, int index, LineRange lines) {
            guards.add(new Guard(kind, subject, strength, member, CodePlace.of(body, index), lines));
        }
    }
}
