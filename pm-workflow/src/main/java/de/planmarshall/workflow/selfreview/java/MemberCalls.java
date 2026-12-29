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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * Which calls in a body can be calls of a member. A call is found by the name and the number of its arguments, and what
 * it is made on has to fit: the type itself, or a name the file declares with that type, a type it extends or one that
 * extends it. Where a file does not say the type, as for {@code var} or the result of another call, the call counts
 * when the file names the member's type at all. Only the types of the handed files are known.
 *
 * @since 0.1
 */
final class MemberCalls {

    /**
     * A call in a body.
     *
     * @param receiver  the last name in front of the dot; empty for a call without a receiver
     * @param arguments the texts of its arguments
     */
    record Call(String receiver, List<String> arguments) {
    }

    private static final String THIS = "this";
    private static final String SUPER = "super";
    private static final String WITHOUT_TYPE = "var";

    private final Map<String, Set<String>> supertypes = new HashMap<>();

    /**
     * Reads which type extends which.
     *
     * @param files the handed files
     */
    MemberCalls(List<SourcePair> files) {
        for (var file : files) {
            var sides = new ArrayList<JavaSource.Type>();
            if (file.base() != null) {
                sides.addAll(file.base().types());
            }
            if (file.head() != null) {
                sides.addAll(file.head().types());
            }
            sides.forEach(type -> supertypes.computeIfAbsent(type.simpleName(), _ -> new HashSet<>())
                    .addAll(type.supertypes()));
        }
    }

    /**
     * @param called a member
     * @param side   a file
     * @param caller a member of that file
     * @return the calls of the one in the body of the other
     */
    List<Call> of(Member called, JavaSource side, Member caller) {
        var body = side.body(caller);
        var calls = new ArrayList<Call>();
        for (var index = 0; index + 1 < body.size(); index++) {
            if (body.get(index).kind() == Kind.IDENTIFIER && body.get(index + 1).is("(")
                    && isNameOf(body.get(index), called)) {
                var arguments = JavaSource.split(JavaSource.inner(body, index + 1), ",");
                var call = new Call(receiver(body, index), arguments.stream().map(GuardConstructs::text).toList());
                if (arguments.size() == called.parameters().size() && reaches(call, called, side, caller)) {
                    calls.add(call);
                }
            }
        }
        return calls;
    }

    /** A constructor is also called by the names of the own and the extended type. */
    private static boolean isNameOf(Token token, Member called) {
        return token.is(called.name())
                || called.kind() == MemberKind.CONSTRUCTOR && (token.is(THIS) || token.is(SUPER));
    }

    private static String receiver(List<Token> body, int index) {
        if (body.get(index).is(THIS) || body.get(index).is(SUPER)) {
            return body.get(index).text();
        }
        return index > 1 && body.get(index - 1).is(".") ? body.get(index - 2).text() : "";
    }

    private boolean reaches(Call call, Member called, JavaSource side, Member caller) {
        var type = simple(called.type());
        var receiver = call.receiver();
        if (receiver.isEmpty() || receiver.equals(THIS)) {
            return reachesWithoutReceiver(called, side, caller, call.arguments().size());
        }
        if (receiver.equals(SUPER)) {
            return isRelated(simple(caller.type()), type) && !caller.type().equals(called.type());
        }
        var declared = declaredTypes(side, receiver);
        if (receiver.equals(type) || declared.stream().anyMatch(each -> isRelated(each, type))) {
            return true;
        }
        var isUnknown = declared.isEmpty() && !Character.isUpperCase(receiver.charAt(0));
        return (isUnknown || declared.contains(WITHOUT_TYPE)) && names(side, type);
    }

    /** A call without a receiver is one of the own type when that has such a member, whatever else is in reach. */
    private boolean reachesWithoutReceiver(Member called, JavaSource side, Member caller, int arguments) {
        var isOwn = ("." + caller.type() + ".").startsWith("." + called.type() + ".");
        var hasOwn = side.members().stream().anyMatch(member -> member.isExecutable()
                && member.name().equals(called.name()) && member.parameters().size() == arguments
                && (caller.type() + ".").startsWith(member.type() + "."));
        return isOwn || !hasOwn && names(side, simple(called.type()));
    }

    private boolean isRelated(String declared, String type) {
        return declared.equals(type) || extendsType(declared, type, new HashSet<>())
                || extendsType(type, declared, new HashSet<>());
    }

    private boolean extendsType(String type, String other, Set<String> seen) {
        var direct = supertypes.getOrDefault(type, Set.of());
        return seen.add(type) && (direct.contains(other)
                || direct.stream().anyMatch(each -> extendsType(each, other, seen)));
    }

    /** Whether a file names a type or declares it. */
    private static boolean names(JavaSource side, String type) {
        return side.code().stream().anyMatch(token -> token.is(type));
    }

    private static String simple(String type) {
        return type.substring(type.lastIndexOf('.') + 1);
    }

    /** The types a name is declared with in a file, {@code var} among them; empty when it is declared nowhere. */
    private static Set<String> declaredTypes(JavaSource side, String name) {
        var types = new HashSet<String>();
        var code = side.code();
        for (var index = 1; index < code.size(); index++) {
            if (code.get(index).kind() == Kind.IDENTIFIER && code.get(index).is(name)) {
                typeBefore(code, index).forEach(types::add);
            }
        }
        return types;
    }

    private static Stream<String> typeBefore(List<Token> code, int name) {
        var type = code.get(name - 1).is(">") ? beforeTypeArguments(code, name - 1) : name - 1;
        var word = code.get(type);
        return word.is(WITHOUT_TYPE) || word.kind() == Kind.IDENTIFIER && Character.isUpperCase(word.text().charAt(0))
                ? Stream.of(word.text()) : Stream.empty();
    }

    private static int beforeTypeArguments(List<Token> code, int close) {
        var depth = 0;
        for (var index = close; index > 0; index--) {
            if (code.get(index).is(">")) {
                depth++;
            } else if (code.get(index).is("<")) {
                depth--;
            }
            if (depth == 0) {
                return index - 1;
            }
        }
        return 0;
    }
}
