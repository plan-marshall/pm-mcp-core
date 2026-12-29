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
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;
import de.planmarshall.workflow.selfreview.java.JavaSource.Parameter;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * Finds a new parameter of a public method that no check in the body reads. The rule is narrow and lexical: a check is
 * a guard, a condition of an {@code if}, a {@code while}, a {@code switch} or an {@code assert}, an annotation that
 * demands a value, or a method of the footprint that checks the argument it is handed. A {@code boolean} has no value
 * to refuse. A parameter the method had at the base is none, also in a file that moved or under another name, when its
 * type and its place among the parameters that kept theirs are the same.
 *
 * @since 0.1
 */
public final class BoundaryInputDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "unvalidated_boundary_input";

    /** Creates the detector. */
    public BoundaryInputDetector() {
        // the detector holds no state
    }

    @Override
    public String name() {
        return DETECTOR;
    }

    @Override
    public Family family() {
        return Family.STRUCTURAL;
    }

    @Override
    public Set<String> contentClasses() {
        return Set.of(SurfacerSelection.JAVA);
    }

    private static final Set<String> CONDITIONS = Set.of("if", "switch", "assert", "while");

    @Override
    public List<SurfaceCandidate> detect(ReviewSurface surface) {
        return unchecked(surface, false);
    }

    @Override
    public List<SurfaceCandidate> seed(ReviewSurface surface) {
        return unchecked(surface, true);
    }

    private static List<SurfaceCandidate> unchecked(ReviewSurface surface, boolean all) {
        var sources = SourcePair.footprint(surface);
        var calls = new MemberCalls(sources);
        var found = new ArrayList<SurfaceCandidate>();
        for (var source : sources) {
            var head = source.head();
            if (head == null) {
                continue;
            }
            for (var member : head.members()) {
                if (member.kind() == MemberKind.METHOD && member.modifiers().contains("public") && member.hasBody()) {
                    var asked = all ? member.parameters() : added(before(sources, source, member), member);
                    asked.stream()
                            .filter(parameter -> !"boolean".equals(parameter.type()) && !parameter.annotation())
                            .filter(parameter -> !isChecked(head, member, parameter.name())
                                    && !isCheckedByCalled(calls, head, member, parameter.name()))
                            .map(parameter -> SurfaceCandidate.atHead(DETECTOR, source.path(), head.lines(member),
                                    parameter.type() + " " + parameter.name(),
                                    "no check in %s reads the parameter %s".formatted(member.key(), parameter.name())))
                            .forEach(found::add);
                }
            }
        }
        return List.copyOf(found);
    }

    /** The versions of the method at the base: in its file, or for an added file in one the change deleted. */
    private static List<Member> before(List<SourcePair> sources, SourcePair source, Member member) {
        return sources.stream().filter(other -> source.base() == null ? other.head() == null : other == source)
                .flatMap(other -> source.atBase(member, other).stream()).toList();
    }

    /** The parameters no version of the method at the base had. */
    private static List<Parameter> added(List<Member> versions, Member member) {
        var added = new ArrayList<>(member.parameters());
        versions.forEach(before -> added.retainAll(added(before.parameters(), member.parameters())));
        return added;
    }

    /** The parameters without an earlier one of their name, or else of their type and place whose name is gone. */
    private static List<Parameter> added(List<Parameter> before, List<Parameter> after) {
        var kept = before.stream().map(Parameter::name)
                .filter(name -> after.stream().anyMatch(each -> each.name().equals(name))).toList();
        var gone = before.stream().filter(old -> !kept.contains(old.name())).map(old -> typeAndPlace(before, old, kept))
                .collect(Collectors.toCollection(ArrayList::new));
        return after.stream().filter(parameter -> !kept.contains(parameter.name())
                && !gone.remove(typeAndPlace(after, parameter, kept))).toList();
    }

    /** The type of a parameter with the kept ones in front of it. */
    private static String typeAndPlace(List<Parameter> parameters, Parameter parameter, List<String> kept) {
        return parameters.subList(0, parameters.indexOf(parameter)).stream().map(Parameter::name).filter(kept::contains)
                .sorted().collect(Collectors.joining(" ", parameter.type() + " behind ", ""));
    }

    private static boolean isChecked(JavaSource source, Member member, String name) {
        var body = source.body(member);
        for (var index = 0; index + 1 < body.size(); index++) {
            if (CONDITIONS.contains(body.get(index).text()) && reads(condition(body, index), name)) {
                return true;
            }
        }
        return GuardConstructs.of(source).stream().filter(guard -> guard.member().equals(member))
                .anyMatch(guard -> List.of(guard.subject().split(" ", -1)).contains(name));
    }

    private static List<Token> condition(List<Token> body, int index) {
        if (!body.get(index).is("assert")) {
            return JavaSource.inner(body, index + 1);
        }
        var end = index;
        var alternatives = 0;
        while (end < body.size() && !body.get(end).is(";") && (alternatives > 0 || !isSeparator(body, end))) {
            if (body.get(end).is("?")) {
                alternatives++;
            } else if (isSeparator(body, end)) {
                alternatives--;
            }
            end = body.get(end).is("(") ? JavaSource.closing(body, end) + 1 : end + 1;
        }
        return body.subList(index, end);
    }

    /** Whether a colon stands there that is no half of a method reference. */
    private static boolean isSeparator(List<Token> body, int index) {
        return body.get(index).is(":") && !body.get(index - 1).is(":")
                && (index + 1 == body.size() || !body.get(index + 1).is(":"));
    }

    private static boolean reads(List<Token> tokens, String name) {
        return tokens.stream().anyMatch(token -> token.is(name));
    }

    /**
     * Whether a method or constructor of the footprint that gets the parameter checks it; where the call can mean
     * several, each of them does.
     */
    private static boolean isCheckedByCalled(MemberCalls calls, JavaSource source, Member member, String name) {
        return calls.targets(source, member).stream()
                .anyMatch(targets -> targets.stream().allMatch(target -> checks(target, name)));
    }

    private static boolean checks(MemberCalls.Target target, String name) {
        var head = target.file().head();
        var arguments = target.call().arguments();
        return head != null && IntStream.range(0, arguments.size()).filter(place -> arguments.get(place).equals(name))
                .anyMatch(place -> isChecked(head, target.called(),
                        target.called().parameters().get(place).name()));
    }
}
