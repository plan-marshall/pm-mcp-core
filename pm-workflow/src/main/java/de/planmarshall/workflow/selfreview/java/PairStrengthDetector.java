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

import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.selfreview.java.GuardMatching.Placed;

/**
 * Finds two guards written in one edit of a file of which one is the weaker of a listed pair, such as {@code isEmpty}
 * beside {@code isBlank}. The candidate is the weaker one.
 *
 * @since 0.1
 */
public final class PairStrengthDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "asymmetric_pair";

    /** Creates the detector. */
    public PairStrengthDetector() {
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
        return pairs(new GuardMatching(surface).added());
    }

    @Override
    public List<SurfaceCandidate> seed(ReviewSurface surface) {
        var all = new ArrayList<Placed>();
        for (var source : SourcePair.footprint(surface)) {
            if (source.head() != null) {
                GuardConstructs.of(source.head()).forEach(guard -> all.add(new Placed(source, guard)));
            }
        }
        return pairs(all);
    }

    private static List<SurfaceCandidate> pairs(List<Placed> guards) {
        var found = new ArrayList<SurfaceCandidate>();
        for (var weaker : guards) {
            guards.stream()
                    .filter(other -> other.source().equals(weaker.source())
                            && other.guard().kind() == weaker.guard().kind()
                            && other.guard().strength().isStrongerForm(weaker.guard().strength())
                            && other.guard().strength().operands().equals(weaker.guard().strength().operands()))
                    .findFirst()
                    .ifPresent(stronger -> found.add(SurfaceCandidate.atHead(DETECTOR, weaker.source().path(),
                            weaker.guard().lines(), weaker.guard().subject(),
                            "%s is weaker than the %s in line %d written with it".formatted(
                                    weaker.guard().strength().form(), stronger.guard().strength().form(),
                                    stronger.guard().lines().first()))));
        }
        return List.copyOf(found);
    }
}
