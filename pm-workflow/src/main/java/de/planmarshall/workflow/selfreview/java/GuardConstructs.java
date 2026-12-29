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

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * The closed table of what counts as a guard in Java. The table names constructs and not words: a method that happens to
 * be called {@code escape} without an argument, or a check in a comment or a string, is none.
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
     * @param lines    its lines
     */
    @Builder
    record Guard(GuardKind kind, String subject, GuardStrength strength, Member member, LineRange lines) {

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

    private static final Set<String> CONSTANT_TIME = Set.of("constantTimeEquals", "constantTimeAreEqual");

    private static final Set<String> TESTS = Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory",
            "TestTemplate");

    /**
     * @param source a Java text
     * @return its guards, in the order of the text
     */
    static List<Guard> of(JavaSource source) {
        var guards = new ArrayList<Guard>();
        for (var member : source.members()) {
            if (member.isExecutable() && member.annotations().stream().anyMatch(TESTS::contains)) {
                // a test that is switched off refuses nothing
                if (!member.annotations().contains("Disabled")) {
                    guards.add(new Guard(GuardKind.TEST_METHOD, member.name(), GuardStrength.NONE, member,
                            source.lines(member)));
                }
            } else {
                new Scan(source.body(member), member, guards).read();
            }
        }
        return List.copyOf(guards);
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
            var branch = close + 1;
            if (branch < body.size() && body.get(branch).is("{")) {
                branch++;
            }
            if (branch >= body.size() || !throwsIn(branch, close + 1)) {
                return;
            }
            for (var part : JavaSource.split(JavaSource.inner(body, index + 1), "||")) {
                var nullChecked = nullChecked(part);
                if (nullChecked.isEmpty()) {
                    add(GuardKind.THROWING_CONDITION, text(part), GuardStrength.ofCondition(part),
                            part.getFirst(), body.get(close));
                } else {
                    add(GuardKind.NULL_CHECK, text(nullChecked), GuardStrength.NONE, part.getFirst(), body.get(close));
                }
            }
        }

        /** Whether the branch itself throws: a statement of it, not one of a branch below it. */
        private boolean throwsIn(int first, int block) {
            if (!body.get(block).is("{")) {
                return body.get(first).is("throw");
            }
            var end = JavaSource.closing(body, block);
            var index = first;
            while (index < end) {
                if (body.get(index).is("throw")) {
                    return true;
                }
                index = body.get(index).is("{") || body.get(index).is("(") ? JavaSource.closing(body, index) + 1
                        : index + 1;
            }
            return false;
        }

        /** The expression a comparison with {@code null} checks; empty when the condition is another one. */
        private static List<Token> nullChecked(List<Token> part) {
            var size = part.size();
            if (size > 3 && part.get(size - 1).is("null") && part.get(size - 2).is("=") && part.get(size - 3).is("=")) {
                var checked = part.subList(0, size - 3);
                return checked.stream().anyMatch(token -> token.is("&") || token.is("!")) ? List.of() : checked;
            }
            if (size > 3 && part.get(0).is("null") && part.get(1).is("=") && part.get(2).is("=")) {
                return part.subList(3, size);
            }
            return List.of();
        }

        private void readCatch(int index, int close) {
            var open = close + 1;
            if (open < body.size() && body.get(open).is("{") && JavaSource.closing(body, open) > open + 1) {
                add(GuardKind.CATCH, text(caught(JavaSource.inner(body, index + 1))), GuardStrength.NONE,
                        body.get(index), body.get(close));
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
                add(GuardKind.NULL_CHECK, first, GuardStrength.NONE, body.get(index), body.get(close));
            } else if (RANGE_CHECKS.contains(name)) {
                add(GuardKind.ARGUMENT_CHECK, text(inner), strength, body.get(index), body.get(close));
            } else if (ARGUMENT_CHECKS.contains(name) && !arguments.isEmpty()) {
                add(GuardKind.ARGUMENT_CHECK, first, strength, body.get(index), body.get(close));
            } else if (CONSTANT_TIME.contains(name) || "isEqual".equals(name) && isCallOf(receiver, "MessageDigest")) {
                add(GuardKind.CONSTANT_TIME_COMPARE, text(inner), strength, body.get(index), body.get(close));
            } else if (CONTAINMENT.contains(name) || "verify".equals(name) && verifies(receiver)) {
                add(GuardKind.CONTAINMENT_OR_SIGNATURE, withoutNormalizing(receiver) + " " + first, strength,
                        body.get(index), body.get(close));
            } else if (!arguments.isEmpty() && escapes(name, receiver)) {
                add(GuardKind.ESCAPE, first, strength, body.get(index), body.get(close));
            }
        }

        /** What a call is made on, with the calls in front of it; empty for a call without a receiver. */
        private String receiver(int index) {
            var start = index;
            while (start > 1 && body.get(start - 1).is(".")) {
                start -= 2;
                while (start > 0 && (body.get(start).is(")") || body.get(start).is("]"))) {
                    var open = JavaSource.opening(body, start);
                    if (open == 0 || body.get(open - 1).kind() == Kind.SYMBOL && !body.get(open - 1).is(")")
                            && !body.get(open - 1).is("]")) {
                        return text(body.subList(open, index - 1));
                    }
                    start = open - 1;
                }
            }
            return start == index ? "" : text(body.subList(start, index - 1));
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

        private void add(GuardKind kind, String subject, GuardStrength strength, Token first, Token last) {
            guards.add(new Guard(kind, subject, strength, member, new LineRange(first.line(), last.lastLine())));
        }
    }
}
