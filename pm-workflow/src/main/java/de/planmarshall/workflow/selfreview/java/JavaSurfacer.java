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
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.DeclaredSymbol;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.EnclosingPassage;
import de.planmarshall.workflow.selfreview.Surfacer;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;

/**
 * The surfacer of the Java domain.
 *
 * @since 0.1
 */
public final class JavaSurfacer implements Surfacer {

    /** The domain the surfacer is registered for. */
    public static final String DOMAIN = "java";

    private final List<Detector> detectors = List.of(new RemovedGuardDetector(), new PairStrengthDetector(),
            new RestatedSetDetector(), new BoundaryInputDetector(), new StaleDescriptionDetector());

    /** Creates the surfacer. */
    public JavaSurfacer() {
        // the detectors are fixed
    }

    @Override
    public String domainId() {
        return DOMAIN;
    }

    @Override
    public Set<String> contentClasses() {
        return Set.of(SurfacerSelection.JAVA);
    }

    @Override
    public List<Detector> detectors() {
        return detectors;
    }

    @Override
    public String scopeStatement() {
        return "Removed guards, guards of unequal strength, restated sets, unchecked new parameters of public methods "
                + "and Javadoc that stayed while its method changed.";
    }

    @Override
    public String structuralLimit() {
        return "The detectors read tokens and no types: a guard outside the closed table, a check behind a call into "
                + "a file that was not handed, and a set built at run time are not seen. Whether a guard is reached is "
                + "read from the branches around it, not from a return in front of it.";
    }

    @Override
    public String deltaCoverage() {
        return "A changed file with the member around each hunk, and every file of the footprint that names a changed "
                + "type or member.";
    }

    /** The members the hunk touches; outside of every member the lines up to the next blank ones. */
    @Override
    public LineRange enclosingPassage(String text, LineRange lines) {
        var source = JavaSource.of(text);
        var touched = source.members().stream().map(source::lines)
                .filter(range -> range.first() <= lines.last() && range.last() >= lines.first()).toList();
        if (touched.isEmpty()) {
            return EnclosingPassage.paragraph(text, lines);
        }
        return new LineRange(Math.min(lines.first(), touched.getFirst().first()),
                Math.max(lines.last(), touched.getLast().last()));
    }

    @Override
    public List<DeclaredSymbol> changedSymbols(ChangedContent file) {
        var base = file.atBase().map(JavaSource::of).orElseGet(() -> JavaSource.of(""));
        var head = file.atHead().map(JavaSource::of).orElseGet(() -> JavaSource.of(""));
        var changed = new ArrayList<DeclaredSymbol>();
        changedTypes(file.path(), base, head, changed);
        changedMembers(file.path(), base, head, changed);
        return List.copyOf(changed);
    }

    private static void changedTypes(String path, JavaSource base, JavaSource head, List<DeclaredSymbol> changed) {
        for (var type : head.types()) {
            var before = named(base, type.name());
            if (before.isEmpty() || !before.get().head().equals(type.head())
                    || !before.get().constants().equals(type.constants())) {
                changed.add(new DeclaredSymbol(path, type.simpleName(), DeclaredSymbol.Kind.TYPE, type.lines(),
                        isVisible(type.modifiers())));
            }
            var known = before.map(JavaSource.Type::constants).orElseGet(List::of);
            type.constants().stream().filter(constant -> !known.contains(constant))
                    .forEach(constant -> changed.add(constant(path, type, constant, type.lines())));
        }
        for (var type : base.types()) {
            var after = named(head, type.name());
            if (after.isEmpty()) {
                changed.add(new DeclaredSymbol(path, type.simpleName(), DeclaredSymbol.Kind.TYPE, null,
                        isVisible(type.modifiers())));
            }
            var kept = after.map(JavaSource.Type::constants).orElseGet(List::of).stream()
                    .map(JavaSource.Constant::name).toList();
            type.constants().stream().filter(constant -> !kept.contains(constant.name()))
                    .forEach(constant -> changed.add(constant(path, type, constant, null)));
        }
    }

    private static Optional<JavaSource.Type> named(JavaSource source, String name) {
        return source.types().stream().filter(type -> type.name().equals(name)).findFirst();
    }

    private static DeclaredSymbol constant(String path, JavaSource.Type type, JavaSource.Constant constant,
            @Nullable LineRange lines) {
        return new DeclaredSymbol(path, constant.name(), DeclaredSymbol.Kind.FIELD, lines,
                isVisible(type.modifiers()));
    }

    private static void changedMembers(String path, JavaSource base, JavaSource head, List<DeclaredSymbol> changed) {
        var before = base.members().stream().map(member -> typed(base, member)).collect(Collectors.toSet());
        for (var member : head.members()) {
            if (member.kind() != MemberKind.INITIALIZER && !before.contains(typed(head, member))) {
                changed.add(symbol(path, member, head.lines(member)));
            }
        }
        var after = head.members().stream().map(Member::identity).collect(Collectors.toSet());
        for (var member : base.members()) {
            if (member.kind() != MemberKind.INITIALIZER && !after.contains(member.identity())) {
                changed.add(symbol(path, member, null));
            }
        }
    }

    private static DeclaredSymbol symbol(String path, Member member, @Nullable LineRange lines) {
        return new DeclaredSymbol(path, member.name(), member.kind() == MemberKind.FIELD ? DeclaredSymbol.Kind.FIELD
                : DeclaredSymbol.Kind.MEMBER, lines, isVisible(member.modifiers()));
    }

    /** The text of a member with the type it stands in, and for a field with the type and modifiers it is declared. */
    private static String typed(JavaSource source, Member member) {
        return String.join(" ", member.type(), member.declared(),
                GuardConstructs.text(source.code().subList(member.from(), member.to())));
    }

    private static boolean isVisible(Set<String> modifiers) {
        return modifiers.contains("public") || modifiers.contains("protected");
    }
}
