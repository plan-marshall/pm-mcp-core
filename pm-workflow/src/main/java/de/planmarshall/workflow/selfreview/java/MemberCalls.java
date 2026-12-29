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
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * Which calls in a body can be calls of a member. A call is found by the name and the number of its arguments, and what
 * it is made on has to fit: the type itself, or a name the file declares with that type, a type it extends or one that
 * extends it. Of a member and the one it overrides, the call means the nearest to that type. Where a file does not say
 * the type, as for {@code var}, a constant or the result of another call, the call counts when the file names the
 * member's type at all. Only the types of the handed files are known.
 *
 * @since 0.1
 */
final class MemberCalls {

    /**
     * A call in a body.
     *
     * @param receiver  the last name in front of the dot; empty for a call without a receiver
     * @param arguments the text for each parameter of the called member; several arguments of a last parameter that
     *                  takes any number of them are one text
     * @param place     where it stands in the body
     */
    record Call(String receiver, List<String> arguments, CodePlace place) {
    }

    /**
     * A member a call can mean.
     *
     * @param file   its file
     * @param called the member at the head
     * @param call   the call
     */
    record Target(SourcePair file, Member called, Call call) {
    }

    private static final String THIS = "this";
    private static final String SUPER = "super";
    private static final String WITHOUT_TYPE = "var";

    /** The name of a type parameter by convention. */
    private static final Pattern TYPE_PARAMETER = Pattern.compile("[A-Z]\\d?\\b");

    private final Map<String, Set<String>> supertypes = new HashMap<>();
    private final Map<String, Set<String>> headWords = new HashMap<>();
    private final List<SourcePair> files;

    /**
     * Reads which type extends which.
     *
     * @param files the handed files
     */
    MemberCalls(List<SourcePair> files) {
        this.files = List.copyOf(files);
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
            sides.forEach(type -> headWords.computeIfAbsent(type.simpleName(), _ -> new HashSet<>())
                    .addAll(List.of(type.head().split(" "))));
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
                var arguments = JavaSource.split(JavaSource.inner(body, index + 1), ",").stream()
                        .map(GuardConstructs::text).toList();
                if (takes(called, arguments.size())
                        && isMeant(new Site(side, caller, index), called, arguments.size())) {
                    calls.add(new Call(receiver(body, index), perParameter(called, arguments),
                            CodePlace.of(body, index)));
                }
            }
        }
        return calls;
    }

    /**
     * @param side   a file at the head
     * @param caller a member of it
     * @return for each call in its body the members with a body that it can mean, itself left out
     */
    Collection<List<Target>> targets(JavaSource side, Member caller) {
        var targets = new TreeMap<Integer, List<Target>>();
        for (var file : files) {
            for (var called : file.headMembers()) {
                if (called.isExecutable() && called.hasBody() && (file.head() != side || !called.equals(caller))) {
                    of(called, side, caller).forEach(call -> targets
                            .computeIfAbsent(call.place().position(), _ -> new ArrayList<>())
                            .add(new Target(file, called, call)));
                }
            }
        }
        return targets.values();
    }

    private static boolean takes(Member called, int arguments) {
        var parameters = called.parameters().size();
        return called.isVariable() ? arguments >= parameters - 1 : arguments == parameters;
    }

    private static List<String> perParameter(Member called, List<String> arguments) {
        var last = called.parameters().size() - 1;
        return arguments.size() == last + 1 ? arguments : Stream.concat(arguments.stream().limit(last),
                Stream.of(String.join(" , ", arguments.subList(last, arguments.size())))).toList();
    }

    /** Where a call stands: at a position of the body of a member of a file. */
    private record Site(JavaSource side, Member caller, int index) {

        private List<Token> body() {
            return side.body(caller);
        }

        private int position() {
            return caller.bodyFrom() + index;
        }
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

    private boolean isMeant(Site site, Member called, int arguments) {
        var isAtBase = files.stream().anyMatch(file -> file.base() == site.side());
        return reaches(site, called, arguments) && files.stream()
                .flatMap(file -> (isAtBase ? file.baseMembers() : file.headMembers()).stream())
                .noneMatch(other -> hides(site, other, called));
    }

    /**
     * Whether another member stands between the type a call is made on and the called one. Of the constructors only the
     * one {@code super(...)} calls is looked for up the hierarchy; every other call names its type.
     */
    private boolean hides(Site site, Member other, Member called) {
        var type = simple(other.type());
        return other.isExecutable() && other.hasBody() && other.kind() == called.kind()
                && extendsType(type, simple(called.type()), new HashSet<>())
                && (called.kind() == MemberKind.CONSTRUCTOR
                ? site.body().get(site.index()).is(SUPER) && other.parameters().size() == called.parameters().size()
                : overrides(other, called))
                && madeOn(site).stream().anyMatch(made -> made.equals(type) || extendsType(made, type,
                new HashSet<>()));
    }

    /** Whether a method has the name and the parameters of an inherited one, whose types can be type parameters. */
    private boolean overrides(Member method, Member inherited) {
        var own = method.parameters();
        var others = inherited.parameters();
        return method.name().equals(inherited.name()) && own.size() == others.size() && IntStream.range(0, own.size())
                .allMatch(index -> isBoundTo(own.get(index).type(), others.get(index).type(),
                        simple(method.type())));
    }

    /** Whether a type is the inherited one, or can stand for its type parameter: a type of the hierarchy names it. */
    private boolean isBoundTo(String own, String inherited, String declaring) {
        var type = withoutArguments(own);
        var other = withoutArguments(inherited);
        var parameter = TYPE_PARAMETER.matcher(other);
        if (type.equals(other)) {
            return true;
        }
        if (!parameter.lookingAt() || !type.endsWith(other.substring(parameter.end()))) {
            return false;
        }
        var argument = type.substring(0, type.length() - (other.length() - parameter.end())).strip();
        var name = argument.substring(argument.lastIndexOf('.') + 1).strip();
        return "Object".equals(name) || headWords.entrySet().stream()
                .anyMatch(head -> (head.getKey().equals(declaring)
                        || extendsType(declaring, head.getKey(), new HashSet<>())) && head.getValue().contains(name));
    }

    private static String withoutArguments(String type) {
        var open = type.indexOf('<');
        return open < 0 ? type : type.substring(0, open).strip() + type.substring(type.lastIndexOf('>') + 1);
    }

    /** The types a call is made on, as far as the file says them. */
    private Set<String> madeOn(Site site) {
        var receiver = receiver(site.body(), site.index());
        var own = simple(site.caller().type());
        if (SUPER.equals(receiver)) {
            return supertypes.getOrDefault(own, Set.of());
        }
        if (receiver.isEmpty() || THIS.equals(receiver)) {
            return Set.of(own);
        }
        var declared = declaredTypes(site, receiver);
        return declared.isEmpty() ? Set.of(receiver) : declared;
    }

    private boolean reaches(Site site, Member called, int arguments) {
        var type = simple(called.type());
        var receiver = receiver(site.body(), site.index());
        var caller = site.caller();
        if (THIS.equals(receiver) && called.kind() == MemberKind.CONSTRUCTOR) {
            return caller.type().equals(called.type());
        }
        if (receiver.isEmpty() || THIS.equals(receiver)) {
            return reachesWithoutReceiver(called, site.side(), caller, arguments);
        }
        if (SUPER.equals(receiver)) {
            return extendsType(simple(caller.type()), type, new HashSet<>());
        }
        var declared = declaredTypes(site, receiver);
        if (receiver.equals(type) || declared.stream().anyMatch(each -> isRelated(each, type))) {
            return true;
        }
        var isUnknown = declared.isEmpty() && !GuardStrength.isTypeName(receiver);
        return (isUnknown || declared.contains(WITHOUT_TYPE)) && names(site.side(), type);
    }

    /**
     * A call without a receiver is one of the own type or of one it extends; a member of another type is in reach only
     * when the own one has none that fits.
     */
    private boolean reachesWithoutReceiver(Member called, JavaSource side, Member caller, int arguments) {
        var isOwn = ("." + caller.type() + ".").startsWith("." + called.type() + ".");
        var hasOwn = side.members().stream().anyMatch(member -> member.isExecutable()
                && member.name().equals(called.name()) && takes(member, arguments)
                && (caller.type() + ".").startsWith(member.type() + "."));
        var type = simple(called.type());
        return isOwn || extendsType(simple(caller.type()), type, new HashSet<>()) || !hasOwn && names(side, type);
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

    /**
     * The types a name is declared with where a call stands, {@code var} for one without a type: that of the nearest
     * declaration in front of the call whose block is still open, else those of the fields of the file; empty when it
     * is declared nowhere or the call is made on no name.
     */
    private static Set<String> declaredTypes(Site site, String name) {
        if (site.body().get(site.index() - 2).kind() != Kind.IDENTIFIER) {
            return Set.of();
        }
        var isQualified = site.index() > 2 && site.body().get(site.index() - 3).is(".");
        var local = isQualified ? Set.<String>of() : localType(site, name);
        if (!local.isEmpty()) {
            return local;
        }
        var types = new HashSet<String>();
        var code = site.side().code();
        for (var index = 1; index < code.size(); index++) {
            var position = index;
            if (code.get(index).is(name) && site.side().members().stream().noneMatch(member -> member.isExecutable()
                    && member.from() <= position && position < member.to())) {
                typeBefore(code, index).forEach(types::add);
            }
        }
        return types;
    }

    private static Set<String> localType(Site site, String name) {
        var code = site.side().code();
        var index = site.position() - 1;
        while (index > site.caller().from()) {
            if (code.get(index).is("}")) {
                // what a closed block declares is not in reach
                index = JavaSource.opening(code, index);
            } else if (code.get(index).is(name)) {
                var type = typeAt(code, index, site.position());
                if (type.isPresent()) {
                    return Set.of(type.get());
                }
            }
            index--;
        }
        return Set.of();
    }

    /** The type a name is declared with at a place, as far as the declaration reaches to the position. */
    private static Optional<String> typeAt(List<Token> code, int name, int position) {
        var arrow = arrowBehind(code, name);
        if (arrow < 0) {
            return position < CodePlace.endOfScope(code, name) ? typeBefore(code, name).findFirst() : Optional.empty();
        }
        return position < CodePlace.endOfLambda(code, arrow + 2) ? Optional.of(WITHOUT_TYPE) : Optional.empty();
    }

    /** The arrow of a lambda behind a name that stands alone or in a list of names; -1 for every other name. */
    private static int arrowBehind(List<Token> code, int name) {
        var end = name + 1;
        if (code.get(name - 1).is("(") || code.get(name - 1).is(",")) {
            while (end < code.size() && (code.get(end).is(",") || code.get(end).kind() == Kind.IDENTIFIER)) {
                end++;
            }
            end = end < code.size() && code.get(end).is(")") ? end + 1 : name + 1;
        }
        return CodePlace.isArrow(code, end) ? end : -1;
    }

    private static Stream<String> typeBefore(List<Token> code, int name) {
        var type = code.get(name - 1).is(">") ? beforeTypeArguments(code, name - 1) : name - 1;
        var word = code.get(type);
        if (word.is(WITHOUT_TYPE) || word.kind() == Kind.IDENTIFIER && TYPE_PARAMETER.matcher(word.text()).matches()) {
            return Stream.of(WITHOUT_TYPE);
        }
        return word.kind() == Kind.IDENTIFIER && Character.isUpperCase(word.text().charAt(0))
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
