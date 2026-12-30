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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.java.GuardConstructs.Guard;
import de.planmarshall.workflow.selfreview.java.GuardConstructs.GuardKind;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;
import de.planmarshall.workflow.selfreview.java.JavaSource.Parameter;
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

    /** An emptiness after {@code strip}, which is a blankness. */
    private static final String STRIPPED_EMPTY = ". strip ( ) . isEmpty (";

    private final List<SourcePair> helpers;
    private final MemberCalls memberCalls;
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
        memberCalls = new MemberCalls(helpers);
        for (var source : footprint) {
            var before = new ArrayList<>(source.base() == null ? List.<Guard>of() : GuardConstructs.of(source.base()));
            var after = new ArrayList<>(guardsAtHead(source));
            var corresponding = before.stream().map(Guard::member).distinct()
                    .collect(Collectors.toMap(Member::from, source::atHead));
            BiPredicate<Guard, Guard> inMember = (left, right) -> corresponding.get(left.member().from())
                    .contains(right.member());
            match(before, after, inMember.and(GuardMatching::same));
            match(before, after, inMember.and(GuardMatching::sameAfterRename));
            match(before, after, inMember.and(GuardMatching::replaced));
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

    /** Whether a guard at the head does at least what the one of the base did, in another wording. */
    private static boolean replaced(Guard left, Guard right) {
        return left.kind() == right.kind() && (right.strength().replaces(left.strength())
                || left.kind() == GuardKind.THROWING_CONDITION && right.strength().equals(left.strength())
                && words(right).equals(words(left)));
    }

    /** What a condition is made of in any order, because its strength leaves out a strip and the type of a call. */
    private static List<String> words(Guard guard) {
        return Stream.of(guard.subject().replace(STRIPPED_EMPTY, ". isBlank (").split(" ")).sorted().toList();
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
        var words = subject.split(" ", -1);
        return IntStream.range(0, words.length).mapToObj(index -> {
            var position = names.indexOf(words[index]);
            return position >= 0 && position < replacements.size() && isVariable(words, index)
                    ? replacements.get(position) : words[index];
        }).collect(Collectors.joining(" "));
    }

    /** Whether a name is that of a variable: no member behind a dot or {@code ::}, and no method that is called. */
    private static boolean isVariable(String[] words, int index) {
        var isMember = index > 0 && ".".equals(words[index - 1])
                || index > 1 && ":".equals(words[index - 1]) && ":".equals(words[index - 2]);
        return !isMember && (index + 1 == words.length || !"(".equals(words[index + 1]));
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
     * name that has the old body or is called where the old one was. Nothing calls a block, so what takes its place
     * runs with the type, as what it takes the place of did. Equal guards alone say nothing.
     */
    private boolean becameMember(Placed placed, Placed other) {
        var guard = placed.guard();
        var member = other.guard().member();
        if (!other.source().isNew(member) || !runAlike(guard.member(), member)) {
            return false;
        }
        if (member.name().equals(guard.member().name())) {
            return same(guard, other.guard());
        }
        return (guard.kind() == GuardKind.TEST_METHOD || sameAfterRename(guard, other.guard()))
                && takesPlace(placed, other);
    }

    private boolean takesPlace(Placed placed, Placed other) {
        var old = placed.guard().member();
        var member = other.guard().member();
        if (old.kind() != MemberKind.INITIALIZER && member.kind() != MemberKind.INITIALIZER) {
            return hasBodyOf(placed, other) || isCalledInstead(old, member);
        }
        var runs = old.kind() == MemberKind.INITIALIZER ? runsWith(old, placed.source().head(), member)
                : runsWith(member, other.source().base(), old) && !isCalledByMethod(old);
        return runs && other.guard().place().depth() <= placed.guard().place().depth();
    }

    /**
     * Whether a member runs each time a block of a type does: a block or the initial value of a field calls it, or each
     * constructor that calls no other one of its type. A call in a branch need not run.
     */
    private boolean runsWith(Member block, @Nullable JavaSource side, Member member) {
        if (side == null) {
            return false;
        }
        var own = side.members().stream().filter(each -> each.type().equals(block.type())).toList();
        var constructors = own.stream().filter(each -> each.kind() == MemberKind.CONSTRUCTOR
                && !callsOwnConstructor(side.body(each))).toList();
        return own.stream().filter(each -> !each.isExecutable() && isStatic(each) == isStatic(block))
                .anyMatch(each -> alwaysCalls(side, each, member))
                || !isStatic(block) && !constructors.isEmpty() && constructors.stream()
                .allMatch(each -> each.equals(member) || alwaysCalls(side, each, member));
    }

    private boolean alwaysCalls(JavaSource side, Member caller, Member called) {
        return memberCalls.of(called, side, caller).stream().anyMatch(call -> call.place().depth() == 0);
    }

    private static boolean callsOwnConstructor(List<Token> body) {
        return IntStream.range(1, body.size())
                .anyMatch(index -> body.get(index).is("(") && body.get(index - 1).is("this"));
    }

    private boolean isCalledByMethod(Member member) {
        return helpers.stream().anyMatch(source -> source.baseMembers().stream()
                .anyMatch(caller -> caller.kind() == MemberKind.METHOD && calls(member, source.base(), caller)));
    }

    /**
     * Whether one member can take the place of the other: only a static one that of a block that runs with the class. A
     * block that runs with each object can become a static method the constructor calls, and the other way round.
     */
    private static boolean runAlike(Member old, Member other) {
        return (!isClassBlock(old) || isStatic(other)) && (!isClassBlock(other) || isStatic(old));
    }

    private static boolean isClassBlock(Member member) {
        return member.kind() == MemberKind.INITIALIZER && isStatic(member);
    }

    private static boolean isStatic(Member member) {
        return member.modifiers().contains(JavaSource.STATIC);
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

    private boolean calls(Member called, @Nullable JavaSource side, Member caller) {
        return side != null && !memberCalls.of(called, side, caller).isEmpty();
    }

    private boolean take(List<Placed> places) {
        if (places.isEmpty()) {
            return false;
        }
        added.remove(places.getFirst());
        return true;
    }

    /**
     * A member the old one calls at the head holds the guard over the argument it is handed. Where the call can mean
     * several members, each of them has it, and the call and the guard behind it lie in no more branches than the old
     * guard did.
     */
    private boolean inCalled(Placed placed, Member member) {
        var head = placed.source().head();
        return head != null && memberCalls.targets(head, member).stream()
                .anyMatch(targets -> targets.stream().allMatch(target -> guards(target, placed.guard())));
    }

    private boolean guards(MemberCalls.Target target, Guard guard) {
        var called = target.called();
        var call = target.call();
        return guardsAtHead(target.file()).stream().anyMatch(other -> other.member().equals(called)
                && other.sameConstruct(guard)
                && call.place().depth() + other.place().depth() <= guard.place().depth()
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
        if (side == null) {
            return Stream.empty();
        }
        return side.members().stream().flatMap(caller -> {
            var made = calls(placed, source, side, caller);
            var callers = stays ? List.of(caller) : source.atHead(caller);
            return made.isEmpty() || callers.isEmpty() ? Stream.empty()
                    : Stream.of(guardsEvery(source, callers, made, placed.guard(), stays));
        });
    }

    /** The calls of a guarded member in another one; a member that calls itself is no caller. */
    private List<MemberCalls.Call> calls(Placed placed, SourcePair source, JavaSource side, Member caller) {
        var called = placed.guard().member();
        if (source == placed.source() && caller.identity().equals(called.identity())) {
            return List.of();
        }
        return memberCalls.of(called, side, caller);
    }

    /**
     * Whether a guard of the caller protects each call: it stands on the way to the call, or is a {@code catch} of the
     * {@code try} around it; where the call itself is gone, it lies in no more branches than the call and the old guard
     * did.
     */
    private boolean guardsEvery(SourcePair source, List<Member> callers, List<MemberCalls.Call> made, Guard guard,
            boolean stays) {
        var names = names(guard.member());
        return made.stream().allMatch(call -> guardsAtHead(source).stream().anyMatch(other -> callers
                .contains(other.member()) && other.sameConstruct(guard)
                && (stays ? protects(source, other, call.place())
                : other.place().depth() <= call.place().depth() + guard.place().depth())
                && other.subject().equals(renamed(guard.subject(), names, call.arguments()))));
    }

    /** Whether a guard at the head stands on the way to a place, or handles what fails there. */
    private static boolean protects(SourcePair source, Guard guard, CodePlace place) {
        var head = source.head();
        return guard.kind() == GuardKind.CATCH
                ? head != null && CodePlace.isHandled(head.body(guard.member()), guard.place().position(),
                place.position())
                : guard.place().isOnTheWayTo(place);
    }
}
