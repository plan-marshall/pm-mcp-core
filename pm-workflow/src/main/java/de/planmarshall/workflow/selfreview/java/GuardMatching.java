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
import java.util.TreeSet;
import java.util.function.BiPredicate;

import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.java.GuardConstructs.Guard;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * Which guards of the base the head still has, file by file and guard by guard. A guard is the same when its kind and
 * its subject are the same; each guard of the head answers for one of the base, so an added one never hides a removed
 * one behind an equal count.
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

    private final List<SourcePair> helpers;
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
            var after = new ArrayList<>(source.head() == null ? List.<Guard>of() : GuardConstructs.of(source.head()));
            match(before, after, (left, right) -> sameMember(left, right) && same(left, right));
            match(before, after, (left, right) -> sameMember(left, right) && sameAfterRename(left, right));
            match(before, after, (left, right) -> sameMember(left, right) && stronger(left, right));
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

    private static void match(List<Guard> before, List<Guard> after, BiPredicate<Guard, Guard> matches) {
        before.removeIf(guard -> {
            var found = after.stream().filter(other -> matches.test(guard, other)).findFirst();
            found.ifPresent(after::remove);
            return found.isPresent();
        });
    }

    private static boolean sameMember(Guard left, Guard right) {
        return left.member().key().equals(right.member().key());
    }

    private static boolean same(Guard left, Guard right) {
        return left.kind() == right.kind() && left.subject().equals(right.subject());
    }

    /** The same guard after its member got other names for the same parameters. */
    private static boolean sameAfterRename(Guard left, Guard right) {
        var before = left.member().parameters();
        var after = right.member().parameters();
        if (left.kind() != right.kind() || !left.member().signature().equals(right.member().signature())) {
            return false;
        }
        return right.subject().equals(renamed(left.subject(),
                before.stream().map(JavaSource.Parameter::name).toList(),
                after.stream().map(JavaSource.Parameter::name).toList()));
    }

    private static String renamed(String subject, List<String> names, List<String> replacements) {
        var words = new ArrayList<String>();
        for (var word : subject.split(" ", -1)) {
            var position = names.indexOf(word);
            words.add(position >= 0 && position < replacements.size() ? replacements.get(position) : word);
        }
        return String.join(" ", words);
    }

    /** A guard that took the place of another and is the stronger one of a listed pair over the same subject. */
    private static boolean stronger(Guard before, Guard after) {
        return before.kind() == after.kind() && GuardConstructs.isWeaker(after.form(), before.form())
                && operands(after).equals(operands(before));
    }

    /** The variables a condition is about, without the calls that decide it. */
    private static Set<String> operands(Guard guard) {
        var operands = new TreeSet<String>();
        for (var word : guard.subject().split(" ", -1)) {
            if (!word.isEmpty() && Character.isLowerCase(word.charAt(0)) && !word.equals(guard.form())
                    && !GuardConstructs.isTrim(word)) {
                operands.add(word);
            }
        }
        operands.removeAll(Set.of("isEmpty", "isBlank"));
        return operands;
    }

    /**
     * Whether the head has the guard at another place of the change that still protects the same way: in a member the
     * old one calls, in a member that calls the old one, or, when the old member is gone, in one of the same name.
     */
    private boolean moved(Placed placed) {
        var guard = placed.guard();
        var stays = placed.source().headMembers().stream()
                .filter(member -> member.key().equals(guard.member().key())).toList();
        if (stays.isEmpty()) {
            return take(added.stream().filter(other -> same(guard, other.guard())
                    && (guard.kind() == GuardConstructs.GuardKind.TEST_METHOD
                    || other.guard().member().name().equals(guard.member().name()))).toList());
        }
        return stays.stream().anyMatch(member -> inCalled(placed, member))
                || take(added.stream().filter(other -> calls(other, guard)).toList());
    }

    private boolean take(List<Placed> places) {
        if (places.isEmpty()) {
            return false;
        }
        added.remove(places.getFirst());
        return true;
    }

    /** A helper the member calls at the head holds the guard over the argument it is handed. */
    private boolean inCalled(Placed placed, Member member) {
        var head = placed.source().head();
        if (head == null) {
            return false;
        }
        var body = head.body(member);
        for (var helper : helpers) {
            for (var called : helper.headMembers()) {
                if (called.isExecutable() && !called.key().equals(member.key())
                        && guardsWhat(helper, called, body, placed.guard())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean guardsWhat(SourcePair helper, Member called, List<Token> body, Guard guard) {
        var names = called.parameters().stream().map(JavaSource.Parameter::name).toList();
        for (var arguments : callsOf(called, body)) {
            var helperSource = helper.head();
            if (helperSource != null && GuardConstructs.of(helperSource).stream()
                    .filter(other -> other.member().equals(called) && other.kind() == guard.kind())
                    .anyMatch(other -> renamed(other.subject(), names, arguments).equals(guard.subject()))) {
                return true;
            }
        }
        return false;
    }

    /** The arguments of every call of a member in a body, by its name and the number of its parameters. */
    static List<List<String>> callsOf(Member called, List<Token> body) {
        var calls = new ArrayList<List<String>>();
        for (var index = 0; index + 1 < body.size(); index++) {
            if (body.get(index).kind() == Kind.IDENTIFIER && body.get(index).is(called.name())
                    && body.get(index + 1).is("(")) {
                var arguments = JavaSource.split(JavaSource.inner(body, index + 1), ",");
                if (arguments.size() == called.parameters().size()) {
                    calls.add(arguments.stream().map(GuardConstructs::text).toList());
                }
            }
        }
        return calls;
    }

    /** An added guard over the same subject stands in a member that calls the one the old guard stood in. */
    private static boolean calls(Placed other, Guard guard) {
        var head = other.source().head();
        if (head == null || other.guard().kind() != guard.kind()) {
            return false;
        }
        var names = guard.member().parameters().stream().map(JavaSource.Parameter::name).toList();
        return callsOf(guard.member(), head.body(other.guard().member())).stream()
                .anyMatch(arguments -> renamed(guard.subject(), names, arguments).equals(other.guard().subject()));
    }
}
