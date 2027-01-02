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
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.JavaTokens;
import de.planmarshall.workflow.finalize.JavaTokens.Kind;
import de.planmarshall.workflow.finalize.JavaTokens.Token;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.java.GuardConstructs.Guard;
import de.planmarshall.workflow.selfreview.java.GuardConstructs.GuardKind;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;
import de.planmarshall.workflow.selfreview.java.JavaSource.Parameter;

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

    /** A guard of the base with one of the head that can be it. */
    private record Pair(Guard left, Guard right, int likeness) {
    }

    /** How many names and values of the head are compared on each side of a guard, which bounds the cost. */
    private static final int SURROUNDINGS = 128;

    /** An emptiness after {@code strip}, which is a blankness. */
    private static final String STRIPPED_EMPTY = ". strip ( ) . isEmpty (";

    /** A control character that no Java identifier can hold, before the position of a parameter. */
    private static final String PARAMETER = "\u0001";

    private final List<SourcePair> helpers;
    private final MemberCalls memberCalls;
    private final Map<SourcePair, List<Guard>> atHead = new IdentityHashMap<>();
    private final List<Placed> gone = new ArrayList<>();
    private final List<Placed> added = new ArrayList<>();

    /** For an added guard in or beside a block, the identities of the members of the base it answers for. */
    private final Map<Placed, List<String>> answered = new IdentityHashMap<>();

    /** The normalized body of each member, read once. */
    private final Map<Member, String> bodyValues = new IdentityHashMap<>();
    private int bodyComparisons;
    private int computedBodies;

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
            match(source, before, after, inMember.and(GuardMatching::same));
            match(source, before, after, inMember.and(GuardMatching::sameAfterRename));
            match(source, before, after, inMember.and(GuardMatching::replaced));
            before.forEach(guard -> gone.add(new Placed(source, guard)));
            after.forEach(guard -> added.add(new Placed(source, guard)));
        }
        // blocks first: a guard that answers for one stays for another member, and one that is taken does not
        gone.removeIf(placed -> isBlock(placed.guard().member()) && moved(placed));
        gone.removeIf(placed -> !isBlock(placed.guard().member()) && moved(placed));
        added.removeIf(answered::containsKey);
    }

    /** @return the guards of the base the footprint no longer has */
    List<Placed> gone() {
        return List.copyOf(gone);
    }

    /** @return the guards of the head that the base did not have */
    List<Placed> added() {
        return List.copyOf(added);
    }

    /** @return how many body comparisons the search made */
    int bodyComparisons() {
        return bodyComparisons;
    }

    /** @return how many member bodies were read and normalized */
    int computedBodies() {
        return computedBodies;
    }

    private List<Guard> guardsAtHead(SourcePair source) {
        var head = source.head();
        return head == null ? List.of() : atHead.computeIfAbsent(source, _ -> GuardConstructs.of(head));
    }

    /** Pairs the guards of the two sides; where several can be the same, those first that leave the most in common. */
    private static void match(SourcePair source, List<Guard> before, List<Guard> after,
            BiPredicate<Guard, Guard> matches) {
        var pairs = before.stream().flatMap(left -> after.stream().filter(right -> matches.test(left, right))
                .map(right -> new Pair(left, right, 0))).toList();
        var isClear = pairs.stream().map(Pair::left).distinct().count() == pairs.size()
                && pairs.stream().map(Pair::right).distinct().count() == pairs.size();
        var ordered = isClear ? pairs : pairs.stream()
                .map(pair -> new Pair(pair.left(), pair.right(), likeness(source, pair.left(), pair.right())))
                .sorted(Comparator.comparingInt(Pair::likeness).reversed()).toList();
        for (var pair : ordered) {
            if (before.contains(pair.left()) && after.contains(pair.right())) {
                before.remove(pair.left());
                after.remove(pair.right());
            }
        }
    }

    /**
     * How many names and values two members have in common, in their order, when one guard is the other one, as a diff
     * of the two counts it. That tells equal guards of one member apart; equal numbers leave their order to decide.
     */
    private static int likeness(SourcePair source, Guard left, Guard right) {
        var base = source.base();
        var head = source.head();
        if (base == null || head == null) {
            return 0;
        }
        var before = base.body(left.member());
        var after = head.body(right.member());
        var from = left.place().position();
        var to = right.place().position();
        // more of the base, because it has the names of what is gone in between
        return common(nearest(before.subList(0, from).reversed(), 2 * SURROUNDINGS),
                nearest(after.subList(0, to).reversed(), SURROUNDINGS))
                + common(nearest(before.subList(from, before.size()), 2 * SURROUNDINGS),
                nearest(after.subList(to, after.size()), SURROUNDINGS));
    }

    private static List<String> nearest(List<Token> tokens, int count) {
        return tokens.stream().filter(token -> token.kind() != Kind.SYMBOL).limit(count).map(Token::text).toList();
    }

    /** The length of the longest sequence two lists have in common, whatever stands in between. */
    private static int common(List<String> left, List<String> right) {
        var lengths = new int[right.size() + 1];
        for (var word : left) {
            var shorter = 0;
            for (var index = 0; index < right.size(); index++) {
                var without = lengths[index + 1];
                lengths[index + 1] = word.equals(right.get(index)) ? shorter + 1 : Math.max(without, lengths[index]);
                shorter = without;
            }
        }
        return lengths[right.size()];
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
        var tokens = JavaTokens.of(subject).code();
        if (tokens.isEmpty()) {
            return subject;
        }
        var text = IntStream.range(0, tokens.size()).mapToObj(index -> {
            var position = names.indexOf(tokens.get(index).text());
            return position >= 0 && position < replacements.size() && isVariable(tokens, index)
                    ? replacements.get(position) : tokens.get(index).text();
        }).collect(Collectors.joining(" "));
        // a guard without a receiver or an argument has a blank in its place
        return (subject.startsWith(" ") ? " " : "") + text + (subject.endsWith(" ") ? " " : "");
    }

    /** Whether a name is that of a variable: no member behind a dot or {@code ::}, and no method that is called. */
    private static boolean isVariable(List<Token> tokens, int index) {
        var isMember = index > 0 && tokens.get(index - 1).is(".")
                || index > 1 && tokens.get(index - 1).is(":") && tokens.get(index - 2).is(":");
        return !isMember && (index + 1 == tokens.size() || !tokens.get(index + 1).is("("));
    }

    /**
     * Whether the head has the guard at another place of the change that still protects the same way: in a member the
     * old one calls or in every member that calls the old one; when the old member is gone, also in the member it
     * became.
     */
    private boolean moved(Placed placed) {
        var guard = placed.guard();
        if (isBlock(guard.member()) ? isRunAsTheBlock(placed) : isInBlock(placed)) {
            return true;
        }
        var stays = placed.source().atHead(guard.member());
        if (stays.isEmpty()) {
            var match = added.stream().filter(other -> becameMember(placed, other)).findFirst();
            if (match.isPresent()) {
                added.remove(match.get());
                return true;
            }
            return inCallers(placed, false);
        }
        return stays.stream().anyMatch(member -> inCalled(placed, member)) || inCallers(placed, true);
    }

    /**
     * Whether a member is the old one at another place: a new one of its name in another type that the old body, a
     * caller of the old one or the same parameter types connect to it, and for a test its body alone; or a new one of
     * another name that has the old body or is called where the old one was. Nothing calls a block, so it is none of
     * the second kind. Equal guards alone say nothing.
     */
    private boolean becameMember(Placed placed, Placed other) {
        var guard = placed.guard();
        var old = guard.member();
        var member = other.guard().member();
        if (!other.source().isNew(member)) {
            return false;
        }
        if (member.name().equals(old.name())) {
            if (!same(guard, other.guard())) {
                return false;
            }
            if (guard.kind() == GuardKind.TEST_METHOD) {
                return hasBodyOf(placed, other);
            }
            return hasBodyOf(placed, other) || isCalledInstead(old, member) || types(old).equals(types(member));
        }
        return !isBlock(member) && !isBlock(old)
                && (guard.kind() == GuardKind.TEST_METHOD || sameAfterRename(guard, other.guard()))
                && (hasBodyOf(placed, other) || isCalledInstead(old, member));
    }

    /**
     * Whether what runs each time a block did has its guard or calls a member with it: another block or an initial
     * value of the type, or each constructor that calls no other one of the type.
     */
    private boolean isRunAsTheBlock(Placed placed) {
        var block = placed.guard().member();
        var own = placed.source().headMembers().stream().filter(each -> each.type().equals(block.type())).toList();
        var constructors = own.stream().filter(each -> runsWith(each, block) && each.isExecutable()
                && !callsOwnConstructor(placed.source(), each)).toList();
        var beside = own.stream().filter(each -> runsWith(each, block) && !each.isExecutable()
                && isGuardedIn(placed, each)).limit(1).toList();
        var guarded = beside.isEmpty() && constructors.stream().allMatch(each -> isGuardedIn(placed, each))
                ? constructors : beside;
        guarded.forEach(each -> answer(placed, each));
        return !guarded.isEmpty();
    }

    /** Whether a member at the head has a guard or calls one with it. A parameter of a name in it is another value. */
    private boolean isGuardedIn(Placed placed, Member member) {
        return isFreeOf(placed.guard().subject(), member)
                && (held(placed, member).isPresent() || inCalled(placed, member));
    }

    /**
     * Whether a block of the type at the head has the guard, and runs whenever the old place did: that one ran with the
     * type itself, or nothing but what runs with it called it.
     */
    private boolean isInBlock(Placed placed) {
        var old = placed.guard().member();
        var found = isFreeOf(placed.guard().subject(), old) ? placed.source().headMembers().stream()
                .filter(each -> isBlock(each) && each.type().equals(old.type()) && held(placed, each).isPresent())
                .filter(block -> runsWith(old, block) || isCalledOnlyBeside(placed, block)).findFirst()
                : Optional.<Member>empty();
        found.ifPresent(block -> answer(placed, block));
        return found.isPresent();
    }

    private boolean isCalledOnlyBeside(Placed placed, Member block) {
        var callers = helpers.stream().flatMap(source -> source.baseMembers().stream()
                .filter(caller -> isCalledBy(placed, source, caller))
                .map(caller -> source == placed.source() && caller.type().equals(block.type())
                        && runsWith(caller, block))).toList();
        return !callers.isEmpty() && callers.stream().allMatch(Boolean::booleanValue);
    }

    private boolean isCalledBy(Placed placed, SourcePair source, Member caller) {
        var base = source.base();
        return base != null && !calls(placed, source, base, caller).isEmpty();
    }

    /**
     * The added guard in a member that can be the old one. One block can take the guards of several constructors, and
     * several constructors that of one block, so a guard answers once for each member of the base.
     */
    private Optional<Placed> held(Placed placed, Member member) {
        var guard = placed.guard();
        return added.stream().filter(other -> other.source() == placed.source()
                && other.guard().member().equals(member) && same(guard, other.guard())
                && other.guard().place().depth() <= guard.place().depth()
                && asksAboutTheSame(placed, member, other.guard().place())
                && !answered.getOrDefault(other, List.of()).contains(guard.member().identity())).findFirst();
    }

    private void answer(Placed placed, Member member) {
        held(placed, member).ifPresent(other -> answered.computeIfAbsent(other, _ -> new ArrayList<>())
                .add(placed.guard().member().identity()));
    }

    /** Whether a member runs when a block does: one that is static as it is, or a constructor for one that is not. */
    private static boolean runsWith(Member member, Member block) {
        return member.isExecutable() ? member.kind() == MemberKind.CONSTRUCTOR && !isStatic(block)
                : isStatic(member) == isStatic(block);
    }

    private static boolean isBlock(Member member) {
        return member.kind() == MemberKind.INITIALIZER;
    }

    private static boolean isStatic(Member member) {
        return member.modifiers().contains(JavaSource.STATIC);
    }

    private static boolean callsOwnConstructor(SourcePair source, Member constructor) {
        var head = source.head();
        var body = head == null ? List.<Token>of() : head.body(constructor);
        return IntStream.range(1, body.size())
                .anyMatch(index -> body.get(index).is("(") && body.get(index - 1).is("this")
                        && JavaSource.isOutermost(body, index - 1));
    }

    /** Whether each name in a guard is a local variable at another place exactly when it was one at the old place. */
    private static boolean asksAboutTheSame(Placed placed, Member member, CodePlace place) {
        var guard = placed.guard();
        return variables(guard.subject()).stream().allMatch(name ->
                isLocal(placed.source().base(), guard.member(), guard.place(), name)
                        == isLocal(placed.source().head(), member, place, name));
    }

    private static boolean isLocal(@Nullable JavaSource side, Member member, CodePlace place, String name) {
        return side != null && LocalNames.isLocal(side, member, place.position(), name);
    }

    private static Set<String> variables(String subject) {
        var tokens = JavaTokens.of(subject).code();
        return IntStream.range(0, tokens.size()).filter(index -> tokens.get(index).kind() == Kind.IDENTIFIER
                && isVariable(tokens, index)).mapToObj(index -> tokens.get(index).text())
                .collect(Collectors.toSet());
    }

    /** Whether no parameter of a member has the name of a variable in a subject. */
    private static boolean isFreeOf(String subject, Member member) {
        var without = member.parameters().stream().map(_ -> "").toList();
        return renamed(subject, names(member), without).equals(renamed(subject, List.of(), List.of()));
    }

    private boolean hasBodyOf(Placed placed, Placed other) {
        var base = placed.source().base();
        var head = other.source().head();
        if (base == null || head == null) {
            return false;
        }
        bodyComparisons++;
        return bodyValue(base, placed.guard().member()).equals(bodyValue(head, other.guard().member()));
    }

    /** The body of a member with its parameters in the order of their declaration, read and normalized once. */
    private String bodyValue(JavaSource side, Member member) {
        var cached = bodyValues.get(member);
        if (cached != null) {
            return cached;
        }
        computedBodies++;
        var tokens = side.body(member);
        var parameters = names(member);
        var value = IntStream.range(0, tokens.size()).mapToObj(index -> {
            var token = tokens.get(index);
            var position = token.kind() == Kind.IDENTIFIER ? parameters.indexOf(token.text()) : -1;
            return position >= 0 && isVariable(tokens, index) ? PARAMETER + position : token.text();
        }).collect(Collectors.joining(" "));
        bodyValues.put(member, value);
        return value;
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

    /**
     * A member the old one calls at the head holds the guard over the argument it is handed. Where the call can mean
     * several members, each of them has it, and the call and the guard behind it lie in no more branches than the old
     * guard did. What a constructor hands over for a block is no local variable of its own.
     */
    private boolean inCalled(Placed placed, Member member) {
        var head = placed.source().head();
        return head != null && memberCalls.targets(head, member).stream()
                .anyMatch(targets -> targets.stream().allMatch(target -> guards(target, placed.guard())
                        && (!isBlock(placed.guard().member())
                        || asksAboutTheSame(placed, member, target.call().place()))));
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
