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

import java.util.List;
import java.util.stream.Collectors;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.ReviewSurface;

/**
 * A Java file of a surface with its two sides read.
 *
 * @param file the file
 * @param base what it declares at the base; {@code null} for a file the change added
 * @param head what it declares at the head; {@code null} for a file the change deleted
 * @since 0.1
 */
record SourcePair(ChangedContent file, @Nullable JavaSource base, @Nullable JavaSource head) {

    /**
     * @param files files of a surface
     * @return the Java files among them, ordered by path
     */
    static List<SourcePair> of(List<ChangedContent> files) {
        return files.stream().filter(file -> SurfacerSelection.JAVA.equals(file.contentClass()))
                .sorted((left, right) -> left.path().compareTo(right.path()))
                .map(file -> new SourcePair(file, file.atBase().map(JavaSource::of).orElse(null),
                        file.atHead().map(JavaSource::of).orElse(null)))
                .toList();
    }

    /**
     * @param surface the files of a round
     * @return the Java files of its footprint
     */
    static List<SourcePair> footprint(ReviewSurface surface) {
        return of(surface.footprint());
    }

    /** @return the path at the head */
    String path() {
        return file.path();
    }

    /** @return the members at the base; empty for a file the change added */
    List<JavaSource.Member> baseMembers() {
        return base == null ? List.of() : base.members();
    }

    /** @return the members at the head; empty for a file the change deleted */
    List<JavaSource.Member> headMembers() {
        return head == null ? List.of() : head.members();
    }

    /**
     * @param member a member of the base
     * @return the same member at the head: the one with its parameters, else those of its name whose parameters are
     *         new; empty when the head no longer has it
     */
    List<JavaSource.Member> atHead(JavaSource.Member member) {
        return corresponding(member, baseMembers(), headMembers());
    }

    /**
     * @param member a member of the head
     * @return whether the base has no member it could have been
     */
    boolean isNew(JavaSource.Member member) {
        return atBase(member, this).isEmpty();
    }

    /**
     * @param member  a member of the head
     * @param earlier the file it stood in at the base, this one or another
     * @return the member at the base, found as {@link #atHead} finds it at the head; empty for a new one
     */
    List<JavaSource.Member> atBase(JavaSource.Member member, SourcePair earlier) {
        return corresponding(member, headMembers(), earlier.baseMembers());
    }

    private static List<JavaSource.Member> corresponding(JavaSource.Member member, List<JavaSource.Member> own,
            List<JavaSource.Member> others) {
        var named = others.stream().filter(other -> other.kind() == member.kind()
                && other.key().equals(member.key())).toList();
        var exact = named.stream().filter(other -> other.identity().equals(member.identity())).toList();
        if (!exact.isEmpty() || named.isEmpty()) {
            return exact;
        }
        var taken = own.stream().map(JavaSource.Member::identity).collect(Collectors.toSet());
        return named.stream().filter(other -> !taken.contains(other.identity())).toList();
    }
}
