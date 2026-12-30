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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.BaseOccurrences;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Kind;

/**
 * Finds a list of string literals that restates a set the footprint declares: the constants of an enum, by their names
 * or by the string each is built from, or a constant that holds a set of strings. A list that differs from the declared
 * set in one member is a candidate too, because that is how a restated set drifts. A reference to the constant is none.
 *
 * @since 0.1
 */
public final class RestatedSetDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "restated_set";

    /** Creates the detector. */
    public RestatedSetDetector() {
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

    /** The members a set needs before a difference of one member still reads as the same set. */
    private static final int DRIFT_SIZE = 3;

    /** A set the footprint declares; {@code position} is {@code null} for an enum, which has no literal list. */
    @Builder
    private record Declared(String path, String name, Set<String> members, @Nullable Integer position) {
    }

    /** A list of literals in a file; {@code position} is that of its opening bracket among the tokens. */
    @Builder
    private record Literal(String path, Set<String> members, int position, LineRange lines, String text) {
    }

    /** A literal list with the set it restates, comparable between the two sides of a change. */
    @Builder
    private record Restated(String path, String name, Set<String> literal, Set<String> declared) {

        private Restated at(String other) {
            return new Restated(other, name, literal, declared);
        }
    }

    /** A restatement with its place. */
    private record Located(Restated restated, Literal literal) {
    }

    @Override
    public List<SurfaceCandidate> detect(ReviewSurface surface) {
        var sources = SourcePair.footprint(surface);
        var atBase = new BaseOccurrences<>(
                restated(sources, SourcePair::base).stream().map(Located::restated).toList());
        return restated(sources, SourcePair::head).stream()
                .filter(located -> !atBase.take(surface.earlierPaths(located.restated().path()),
                        located.restated()::at))
                .map(RestatedSetDetector::candidate).toList();
    }

    @Override
    public List<SurfaceCandidate> seed(ReviewSurface surface) {
        return restated(SourcePair.footprint(surface), SourcePair::head).stream()
                .map(RestatedSetDetector::candidate).toList();
    }

    private static SurfaceCandidate candidate(Located located) {
        var restated = located.restated();
        var difference = new TreeSet<>(restated.literal());
        difference.removeAll(restated.declared());
        var missing = new TreeSet<>(restated.declared());
        missing.removeAll(restated.literal());
        difference.addAll(missing);
        var drift = difference.isEmpty() ? "" : " and differs in " + readable(String.join(", ", difference));
        return SurfaceCandidate.atHead(DETECTOR, restated.path(), located.literal().lines(), located.literal().text(),
                "the literals restate " + restated.name() + drift);
    }

    /** The text with the code of each control character in its place. */
    private static String readable(String text) {
        return text.chars().mapToObj(character -> Character.isISOControl(character)
                ? "\\u%04x".formatted(character) : Character.toString(character)).collect(Collectors.joining());
    }

    private static List<Located> restated(List<SourcePair> sources, Function<SourcePair, @Nullable JavaSource> side) {
        var declared = new ArrayList<Declared>();
        var literals = new ArrayList<Literal>();
        for (var pair : sources) {
            var source = side.apply(pair);
            if (source != null) {
                declared.addAll(declared(pair.path(), source));
                literals.addAll(literals(pair.path(), source));
            }
        }
        var found = new ArrayList<Located>();
        for (var literal : literals) {
            restatedBy(literal, declared).ifPresent(set -> found.add(new Located(
                    new Restated(literal.path(), set.name(), literal.members(), set.members()), literal)));
        }
        return found;
    }

    /** The set a literal restates: an equal one first, and of two constants only the later one restates. */
    private static Optional<Declared> restatedBy(Literal literal, List<Declared> declared) {
        var own = declared.stream().filter(set -> set.path().equals(literal.path())
                && Integer.valueOf(literal.position()).equals(set.position())).findFirst();
        var earlier = own.isEmpty() ? declared : declared.stream()
                .filter(set -> set.position() == null || declared.indexOf(set) < declared.indexOf(own.get())).toList();
        return earlier.stream().filter(set -> set.members().equals(literal.members())).findFirst()
                .or(() -> earlier.stream().filter(set -> drifted(set.members(), literal.members())).findFirst());
    }

    private static boolean drifted(Set<String> declared, Set<String> literal) {
        var common = new HashSet<>(declared);
        common.retainAll(literal);
        return declared.size() >= DRIFT_SIZE && common.size() >= DRIFT_SIZE - 1
                && declared.size() + literal.size() - 2 * common.size() == 1;
    }

    private static List<Declared> declared(String path, JavaSource source) {
        var found = new ArrayList<Declared>();
        for (var type : source.types()) {
            if (type.constants().size() > 1) {
                found.add(new Declared(path, type.name(), type.constants().stream()
                        .map(JavaSource.Constant::wireName).collect(Collectors.toSet()), null));
                found.add(new Declared(path, type.name(), type.constants().stream()
                        .map(JavaSource.Constant::name).collect(Collectors.toSet()), null));
            }
        }
        for (var member : source.members()) {
            if (member.kind() == MemberKind.FIELD
                    && member.modifiers().containsAll(Set.of(JavaSource.STATIC, "final"))) {
                literalsIn(path, source, member.bodyFrom(), member.to()).stream().findFirst()
                        .ifPresent(literal -> found.add(new Declared(path, member.key().replace('#', '.'),
                                literal.members(), literal.position())));
            }
        }
        return found;
    }

    /** Those of the bodies and the annotations; what the constants of an enum are built from declares its own set. */
    private static List<Literal> literals(String path, JavaSource source) {
        var built = source.types().stream().flatMap(type -> type.builtAt().stream()).toList();
        return literalsIn(path, source, 0, source.code().size()).stream().filter(literal -> built.stream()
                .noneMatch(open -> open <= literal.position()
                        && literal.position() <= JavaSource.closing(source.code(), open))).toList();
    }

    /** The brackets that hold nothing but two or more string literals. */
    private static List<Literal> literalsIn(String path, JavaSource source, int from, int to) {
        var tokens = source.code().subList(from, Math.max(from, to));
        var found = new ArrayList<Literal>();
        for (var open = 0; open < tokens.size(); open++) {
            if (tokens.get(open).is("(") || tokens.get(open).is("{")) {
                var close = JavaSource.closing(tokens, open);
                var content = JavaSource.inner(tokens, open);
                var parts = JavaSource.split(content, ",");
                if (parts.size() > 1 && parts.stream().allMatch(part -> part.size() == 1
                        && part.getFirst().kind() == Kind.TEXT && part.getFirst().text().startsWith("\""))) {
                    found.add(new Literal(path, parts.stream()
                                    .map(part -> JavaSource.value(part.getFirst().text()))
                                    .collect(Collectors.toSet()), from + open,
                            new LineRange(tokens.get(open).line(), tokens.get(close).lastLine()),
                            GuardConstructs.text(content)));
                }
            }
        }
        return found;
    }
}
