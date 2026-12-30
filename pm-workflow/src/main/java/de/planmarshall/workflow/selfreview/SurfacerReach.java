/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;


import lombok.Builder;

import de.planmarshall.workflow.sanity.SurfacerSelection;

/**
 * What the detectors of a round reached, so that a zero says which zero it is. The map is derived from the detectors
 * and the footprint, never written down beside them.
 *
 * @param classes      the reach per content class of the footprint
 * @param unapplicable the names of the detectors that no file of the footprint matches; they count toward no coverage
 * @param notScanned   the paths of the footprint no detector examined
 * @param examinedZero the paths of the footprint a detector examined without a candidate
 * @since 0.1
 */
@Builder
public record SurfacerReach(SortedMap<String, ClassReach> classes, List<String> unapplicable,
List<String> notScanned, List<String> examinedZero) {

    /** What the numbers of a content class say. */
    public enum State {
        /** A detector examined the files of the class. */
        EXAMINED("examined"),
        /** The change has files of the class and no detector examines them. */
        GAP("gap");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in the facts of a round */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The reach over the files of one content class.
     *
     * @param files               the files of the class in the footprint
     * @param filesWithCandidates the files of the class with a candidate
     * @param detectors           the detectors that examine the class
     * @since 0.1
     */
    public record ClassReach(int files, int filesWithCandidates, int detectors) {

        /** @return the state of the class; a class without a detector is a gap and never clean */
        public State state() {
            return detectors == 0 ? State.GAP : State.EXAMINED;
        }
    }

    /**
     * Copies the collections.
     *
     * @throws NullPointerException if a component is {@code null}
     */
    public SurfacerReach {
        classes = Collections.unmodifiableSortedMap(new TreeMap<>(Objects.requireNonNull(classes, "classes")));
        unapplicable = List.copyOf(Objects.requireNonNull(unapplicable, "unapplicable"));
        notScanned = List.copyOf(Objects.requireNonNull(notScanned, "notScanned"));
        examinedZero = List.copyOf(Objects.requireNonNull(examinedZero, "examinedZero"));
    }

    /**
     * Derives the reach.
     *
     * @param surfacers  the surfacers of the detected domains
     * @param paths      the paths of the footprint
     * @param candidates the candidates the detectors answered
     * @return the reach over the footprint
     */
    public static SurfacerReach of(Collection<? extends Surfacer> surfacers, Collection<String> paths,
            Collection<SurfaceCandidate> candidates) {
        var detectors = surfacers.stream().flatMap(surfacer -> surfacer.detectors().stream()).toList();
        var withCandidate = new HashSet<String>();
        candidates.forEach(candidate -> withCandidate.add(candidate.path()));
        var byClass = new TreeMap<String, List<String>>();
        for (var path : paths) {
            byClass.computeIfAbsent(SurfacerSelection.contentClassOf(path), _ -> new ArrayList<>()).add(path);
        }
        var classes = new TreeMap<String, ClassReach>();
        var notScanned = new ArrayList<String>();
        var examinedZero = new ArrayList<String>();
        byClass.forEach((contentClass, files) -> {
            var examining = (int) detectors.stream()
                    .filter(detector -> detector.contentClasses().contains(contentClass)).count();
            var hits = (int) files.stream().filter(withCandidate::contains).count();
            classes.put(contentClass, new ClassReach(files.size(), hits, examining));
            if (examining == 0) {
                notScanned.addAll(files);
            } else {
                files.stream().filter(path -> !withCandidate.contains(path)).forEach(examinedZero::add);
            }
        });
        var unapplicable = detectors.stream()
                .filter(detector -> Collections.disjoint(detector.contentClasses(), byClass.keySet()))
                .map(Detector::name).toList();
        Collections.sort(notScanned);
        Collections.sort(examinedZero);
        return new SurfacerReach(classes, unapplicable, notScanned, examinedZero);
    }

    /** @return whether a detector examined at least one path of the footprint */
    public boolean examinedAny() {
        return classes.values().stream().anyMatch(reach -> reach.state() == State.EXAMINED);
    }
}
