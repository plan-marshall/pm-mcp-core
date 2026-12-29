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
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.selfreview.java.GuardMatching.Placed;

/**
 * Finds a guard the base has and the head no longer has, by construct and never by count.
 * <p>
 * A guard that moved within the change is none: into a member its old place calls, into a member that calls its old
 * place, or with its member to another file. One that a weaker one of the listed pairs replaced is a candidate, and the
 * reason names the weaker one. The guards of a member the change removed as a whole are one candidate.
 *
 * @since 0.1
 */
public final class RemovedGuardDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "removed_guard";

    /** Creates the detector. */
    public RemovedGuardDetector() {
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

    @Override
    public List<SurfaceCandidate> detect(ReviewSurface surface) {
        var groups = new ArrayList<List<Placed>>();
        for (var placed : new GuardMatching(surface).gone()) {
            var group = groups.stream().filter(each -> belongs(each.getFirst(), placed)).findFirst();
            if (group.isPresent()) {
                group.get().add(placed);
            } else {
                groups.add(new ArrayList<>(List.of(placed)));
            }
        }
        return groups.stream().map(RemovedGuardDetector::candidate).toList();
    }

    /** Whether two removed guards are one place: one statement, or a member the head no longer has. */
    private static boolean belongs(Placed first, Placed other) {
        if (!first.source().equals(other.source()) || !first.guard().member().equals(other.guard().member())) {
            return false;
        }
        var left = first.guard().lines();
        var right = other.guard().lines();
        return isGone(first) || left.first() <= right.last() && right.first() <= left.last();
    }

    private static boolean isGone(Placed placed) {
        var key = placed.guard().member().key();
        return placed.source().headMembers().stream().noneMatch(member -> member.key().equals(key));
    }

    private static SurfaceCandidate candidate(List<Placed> removed) {
        var first = removed.getFirst();
        var file = first.source().file();
        var text = file.atBase().orElse("").split("\n", -1);
        var numbers = new TreeSet<Integer>();
        for (var placed : removed) {
            for (var line = placed.guard().lines().first(); line <= placed.guard().lines().last(); line++) {
                numbers.add(line);
            }
        }
        var lines = numbers.stream().map(line -> new SecurityGuardRemoved.RemovedLine(line, text[line - 1])).toList();
        return SurfaceCandidate.builder()
                .detector(DETECTOR)
                .path(file.path())
                .basePath(file.basePath())
                .lines(new LineRange(numbers.first(), numbers.last()))
                .cause(String.join("\n", lines.stream().map(SecurityGuardRemoved.RemovedLine::text)
                        .map(String::strip).toList()))
                .reason(reason(removed))
                .removed(lines)
                .build();
    }

    private static String reason(List<Placed> removed) {
        for (var placed : removed) {
            var weaker = weakerAtHead(placed);
            if (!weaker.isEmpty()) {
                return "the %s of %s was replaced by the weaker %s".formatted(placed.guard().kind().label(),
                        placed.guard().member().key(), weaker);
            }
        }
        var guard = removed.getFirst().guard();
        return isGone(removed.getFirst())
                ? "the head no longer has %s with its %d guards".formatted(guard.member().key(), removed.size())
                : "the head no longer has the %s of %s".formatted(guard.kind().label(), guard.member().key());
    }

    /** The weaker form of a listed pair that the member has at the head. */
    private static String weakerAtHead(Placed placed) {
        var head = placed.source().head();
        if (head == null) {
            return "";
        }
        var weaker = GuardConstructs.weakerThan(placed.guard().form());
        return head.members().stream().filter(member -> member.key().equals(placed.guard().member().key()))
                .flatMap(member -> head.body(member).stream())
                .map(JavaTokens.Token::text).filter(weaker::contains).findFirst().orElse("");
    }

    /**
     * Hands a removed guard to {@link SecurityGuardRemoved}, which asks whether an earlier security fix added it.
     *
     * @param candidate  a candidate of this detector
     * @param baseCommit the base commit of the plan
     * @param headCommit the head the round read
     * @return the candidate with its lines at the base
     * @throws IllegalArgumentException if the candidate is one of another detector
     */
    public static SecurityGuardRemoved.Candidate forBlame(SurfaceCandidate candidate, String baseCommit,
            String headCommit) {
        Objects.requireNonNull(candidate, "candidate");
        if (!DETECTOR.equals(candidate.detector())) {
            throw new IllegalArgumentException("not a removed guard: " + candidate.detector());
        }
        return SecurityGuardRemoved.Candidate.builder()
                .filePath(candidate.path())
                .baseFilePath(candidate.basePath())
                .baseCommit(baseCommit)
                .headCommit(headCommit)
                .removedLines(candidate.removed())
                .build();
    }
}
