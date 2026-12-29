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
 * to refuse. A parameter the method had at the base is none, also under another name at the same place or in a file
 * that moved.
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
        var found = new ArrayList<SurfaceCandidate>();
        for (var source : sources) {
            var head = source.head();
            if (head == null) {
                continue;
            }
            for (var member : head.members()) {
                if (member.kind() == MemberKind.METHOD && member.modifiers().contains("public") && member.hasBody()) {
                    member.parameters().stream()
                            .filter(parameter -> all || isNew(before(sources, source, member), member, parameter))
                            .filter(parameter -> !"boolean".equals(parameter.type()) && !parameter.annotation())
                            .filter(parameter -> !isChecked(head, member, parameter.name())
                                    && !isCheckedByCalled(sources, head, member, parameter.name()))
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
                .flatMap(other -> other.baseMembers().stream()).filter(before -> before.key().equals(member.key()))
                .toList();
    }

    /** Whether no version of the method at the base had the parameter, by its name or by its place and type. */
    private static boolean isNew(List<Member> versions, Member member, Parameter parameter) {
        var place = member.parameters().indexOf(parameter);
        return versions.stream()
                .noneMatch(before -> before.parameters().stream().anyMatch(old -> old.name().equals(parameter.name()))
                        || before.parameters().size() == member.parameters().size()
                        && before.parameters().get(place).type().equals(parameter.type()));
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
        if (body.get(index + 1).is("(")) {
            return JavaSource.inner(body, index + 1);
        }
        var end = index;
        while (end < body.size() && !body.get(end).is(";")) {
            end++;
        }
        return body.subList(index, end);
    }

    private static boolean reads(List<Token> tokens, String name) {
        return tokens.stream().anyMatch(token -> token.is(name));
    }

    /** Whether a method or constructor of the footprint that gets the parameter checks it. */
    private static boolean isCheckedByCalled(List<SourcePair> sources, JavaSource source, Member member, String name) {
        var body = source.body(member);
        var words = body.stream().map(Token::text).collect(Collectors.toSet());
        for (var other : sources) {
            var head = other.head();
            for (var called : other.headMembers()) {
                if (head == null || !words.contains(called.name()) || !called.isExecutable()
                        || called.equals(member)) {
                    continue;
                }
                for (var call : GuardMatching.callsOf(called, body)) {
                    var place = call.arguments().indexOf(name);
                    if (place >= 0 && isChecked(head, called, called.parameters().get(place).name())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
