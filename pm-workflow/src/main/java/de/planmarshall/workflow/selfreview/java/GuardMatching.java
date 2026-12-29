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
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.java.GuardConstructs.Guard;
import de.planmarshall.workflow.selfreview.java.GuardConstructs.GuardKind;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.Parameter;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * Which guards of the base the head still has, file by file and guard by guard. A guard is the same when its construct
 * and its subject are the same; each guard of the head answers for one of the base, so an added one never hides a
 * removed one behind an equal count. Two methods of one name are told apart by their parameters.
 *
 * @since 0.1
 */
final class GuardMatching {

    /**
     * A guard with its file.
     *
     * @param source the file
     * @param guard  the guard
     */
    record Placed(SourcePair source, Guard guard) {
    }

    /**
     * A call in a body.
     *
     * @param receiver  the last name in front of the dot; empty for a call without a receiver
     * @param arguments the texts of its arguments
     */
    record Call(String receiver, List<String> arguments) {
    }

    private final List<SourcePair> helpers;
    private final Map<SourcePair, List<Guard>> atHead = new IdentityHashMap<>();
    private final List<Placed> gone = new ArrayList<>();
    private final List<Placed> added = new ArrayList<>();

    /**
     * Matches the guards of a footprint.
     *
     * @param surface the files of the round
     */
    GuardMatching(ReviewSurface surface) {
        var footprint = SourcePair.footprint(surface);
        helpers = new ArrayList<>(footprint);
        helpers.addAll(SourcePair.of(surface.context()));
        for (var source : footprint) {
            var before = new ArrayList<>(source.base() == null ? List.<Guard>of() : GuardConstructs.of(source.base()));
            var after = new ArrayList<>(guardsAtHead(source));
            var corresponding = before.stream().map(Guard::member).distinct()
                    .collect(Collectors.toMap(Member::from, source::atHead));
            BiPredicate<Guard, Guard> inMember = (left, right) -> corresponding.get(left.member().from())
                    .contains(right.member());
            match(before, after, inMember.and(GuardMatching::same));
            match(before, after, inMember.and(GuardMatching::sameAfterRename));
            match(before, after, inMember.and((left, right) -> left.kind() == right.kind()
                    && right.strength().replaces(left.strength())));
            before.forEach(guard -> gone.add(new Placed(source, guard)));
            after.forEach(guard -> added.add(new Placed(source, guard)));
        }
        gone.removeIf(this::moved);
    }

    /** @return the guards of the base the footprint no longer has */
    List<Placed> gone() {
        return List.copyOf(gone);
    }

    /** @return the guards of the head that the base did not have */
    List<Placed> added() {
        return List.copyOf(added);
    }

    private List<Guard> guardsAtHead(SourcePair source) {
        var head = source.head();
        return head == null ? List.of() : atHead.computeIfAbsent(source, _ -> GuardConstructs.of(head));
    }

    private static void match(List<Guard> before, List<Guard> after, BiPredicate<Guard, Guard> matches) {
        before.removeIf(guard -> {
            var found = after.stream().filter(other -> matches.test(guard, other)).findFirst();
            found.ifPresent(after::remove);
            return found.isPresent();
        });
    }

    private static boolean same(Guard left, Guard right) {
        return left.sameConstruct(right) && left.subject().equals(right.subject());
    }

    /** The same guard after its member got other names for the same parameters. */
    private static boolean sameAfterRename(Guard left, Guard right) {
        return left.sameConstruct(right) && types(left.member()).equals(types(right.member()))
                && right.subject().equals(renamed(left.subject(), names(left.member()), names(right.member())));
    }

    private static List<String> types(Member member) {
        return member.parameters().stream().map(Parameter::type).toList();
    }

    private static List<String> names(Member member) {
        return member.parameters().stream().map(Parameter::name).toList();
    }

    private static String renamed(String subject, List<String> names, List<String> replacements) {
        var words = new ArrayList<String>();
        for (var word : subject.split(" ", -1)) {
            var position = names.indexOf(word);
            words.add(position >= 0 && position < replacements.size() ? replacements.get(position) : word);
        }
        return String.join(" ", words);
    }

    /**
     * Whether the head has the guard at another place of the change that still protects the same way: in a member the
     * old one calls or in every member that calls the old one; when the old member is gone, also in the member it
     * became.
     */
    private boolean moved(Placed placed) {
        var guard = placed.guard();
        var stays = placed.source().atHead(guard.member());
        if (stays.isEmpty()) {
            return take(added.stream().filter(other -> becameMember(placed, other)).toList())
                    || inCallers(placed, false);
        }
        return stays.stream().anyMatch(member -> inCalled(placed, member)) || inCallers(placed, true);
    }

    /**
     * Whether a member is the old one at another place: a new one of its name in another type, or a new one of another
     * name that has the old body or is called where the old one was. Equal guards alone say nothing.
     */
    private boolean becameMember(Placed placed, Placed other) {
        var guard = placed.guard();
        var member = other.guard().member();
        if (!other.source().isNew(member)) {
            return false;
        }
        if (member.name().equals(guard.member().name())) {
            return same(guard, other.guard());
        }
        return (guard.kind() == GuardKind.TEST_METHOD || sameAfterRename(guard, other.guard()))
                && (hasBodyOf(placed, other) || isCalledInstead(guard.member(), member));
    }

    private static boolean hasBodyOf(Placed placed, Placed other) {
        var base = placed.source().base();
        var head = other.source().head();
        var member = other.guard().member();
        return base != null && head != null && GuardConstructs.text(head.body(member)).equals(
                renamed(GuardConstructs.text(base.body(placed.guard().member())), names(placed.guard().member()),
                        names(member)));
    }

    /** Whether a member that called the old one at the base calls the new one at the head. */
    private boolean isCalledInstead(Member old, Member member) {
        return helpers.stream().anyMatch(source -> source.baseMembers().stream()
                .filter(caller -> calls(old, source.base(), caller)).flatMap(caller -> source.atHead(caller).stream())
                .anyMatch(caller -> calls(member, source.head(), caller)));
    }

    private static boolean calls(Member called, @Nullable JavaSource side, Member caller) {
        return side != null && !callsOf(called, side.body(caller)).isEmpty();
    }

    private boolean take(List<Placed> places) {
        if (places.isEmpty()) {
            return false;
        }
        added.remove(places.getFirst());
        return true;
    }

    /** A member the old one calls at the head holds the guard over the argument it is handed. */
    private boolean inCalled(Placed placed, Member member) {
        var head = placed.source().head();
        if (head == null) {
            return false;
        }
        var body = head.body(member);
        var words = body.stream().map(Token::text).collect(Collectors.toSet());
        for (var helper : helpers) {
            for (var called : helper.headMembers()) {
                if (words.contains(called.name()) && called.isExecutable()
                        && (helper != placed.source() || !called.equals(member))
                        && callsOf(called, body).stream().filter(call -> reaches(head, call, called, helper.head()))
                                .anyMatch(call -> guards(helper, called, call, placed.guard()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean guards(SourcePair helper, Member called, Call call, Guard guard) {
        return guardsAtHead(helper).stream().anyMatch(other -> other.member().equals(called)
                && other.sameConstruct(guard)
                && renamed(other.subject(), names(called), call.arguments()).equals(guard.subject()));
    }

    /**
     * Whether every known caller of the member guards what it hands over: the callers at the head while the member is
     * still there, those of the base when the change wrote the member into them.
     */
    private boolean inCallers(Placed placed, boolean stays) {
        var answers = helpers.stream().flatMap(source -> guardedCallers(placed, source, stays)).toList();
        return !answers.isEmpty() && answers.stream().allMatch(Boolean::booleanValue);
    }

    /** Whether each caller of the member in a file guards every call of it. */
    private Stream<Boolean> guardedCallers(Placed placed, SourcePair source, boolean stays) {
        var side = stays ? source.head() : source.base();
        return side == null ? Stream.empty() : side.members().stream().map(caller -> {
            var calls = calls(placed, source, side, caller);
            var callers = stays ? List.of(caller) : source.atHead(caller);
            return calls.isEmpty() || callers.isEmpty() ? Optional.<Boolean>empty()
                    : Optional.of(guardsEvery(source, callers, calls, placed.guard()));
        }).flatMap(Optional::stream);
    }

    /** The calls of a guarded member in another one; a member that calls itself is no caller. */
    private static List<Call> calls(Placed placed, SourcePair source, JavaSource side, Member caller) {
        var called = placed.guard().member();
        if (source == placed.source() && caller.signature().equals(called.signature())) {
            return List.of();
        }
        return callsOf(called, side.body(caller)).stream()
                .filter(call -> reaches(side, call, called, placed.source().base())).toList();
    }

    /**
     * Whether a call can be one of a member: on the type itself, on something declared with the type or with one it
     * extends, or on something whose type the file does not say while it names the type somewhere.
     */
    private static boolean reaches(JavaSource side, Call call, Member called, @Nullable JavaSource declaring) {
        var type = called.type().substring(called.type().lastIndexOf('.') + 1);
        if (call.receiver().equals(type)) {
            return true;
        }
        var declared = declaredTypes(side, call.receiver());
        if (declared.isEmpty()) {
            return side.types().stream().anyMatch(own -> own.name().equals(called.type()))
                    || side.code().stream().anyMatch(token -> token.is(type));
        }
        var supertypes = declaring == null ? List.<String>of() : declaring.types().stream()
                .filter(each -> each.name().equals(called.type()))
                .flatMap(each -> Stream.of(each.head().split(" "))).toList();
        return declared.contains(type) || declared.stream().anyMatch(supertypes::contains);
    }

    /** The types a name is declared with in a file; empty when it says none, as for {@code var} or a call. */
    private static Set<String> declaredTypes(JavaSource side, String name) {
        var types = new HashSet<String>();
        var code = side.code();
        for (var index = 1; index < code.size(); index++) {
            if (code.get(index).kind() == Kind.IDENTIFIER && code.get(index).is(name)) {
                var type = index - 1;
                if (code.get(type).is(">")) {
                    type = beforeTypeArguments(code, type);
                }
                var word = code.get(type).text();
                if (code.get(type).kind() == Kind.IDENTIFIER && Character.isUpperCase(word.charAt(0))) {
                    types.add(word);
                }
            }
        }
        return types;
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

    private boolean guardsEvery(SourcePair source, List<Member> callers, List<Call> calls, Guard guard) {
        var names = names(guard.member());
        return calls.stream().allMatch(call -> guardsAtHead(source).stream().anyMatch(other -> callers
                .contains(other.member()) && other.sameConstruct(guard)
                && other.subject().equals(renamed(guard.subject(), names, call.arguments()))));
    }

    /**
     * @param called a member
     * @param body   the body of another one
     * @return its calls there, found by its name and the number of its parameters
     */
    static List<Call> callsOf(Member called, List<Token> body) {
        var calls = new ArrayList<Call>();
        for (var index = 0; index + 1 < body.size(); index++) {
            if (body.get(index).kind() == Kind.IDENTIFIER && body.get(index).is(called.name())
                    && body.get(index + 1).is("(")) {
                var arguments = JavaSource.split(JavaSource.inner(body, index + 1), ",");
                if (arguments.size() == called.parameters().size()) {
                    calls.add(new Call(index > 1 && body.get(index - 1).is(".") ? body.get(index - 2).text() : "",
                            arguments.stream().map(GuardConstructs::text).toList()));
                }
            }
        }
        return calls;
    }
}
