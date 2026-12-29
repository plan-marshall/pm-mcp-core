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

/**
 * Finds a method whose body changed while its Javadoc did not. The bodies are compared by their tokens, so a new
 * comment or another layout is no change. A Javadoc that only inherits says nothing of its own and is left out.
 *
 * @since 0.1
 */
public final class StaleDescriptionDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "description_vs_body";

    /** Creates the detector. */
    public StaleDescriptionDetector() {
        // the detector holds no state
    }

    @Override
    public String name() {
        return DETECTOR;
    }

    @Override
    public Family family() {
        return Family.PROSE_CONTRACT;
    }

    @Override
    public Set<String> contentClasses() {
        return Set.of(SurfacerSelection.JAVA);
    }

    @Override
    public List<SurfaceCandidate> detect(ReviewSurface surface) {
        var found = new ArrayList<SurfaceCandidate>();
        for (var source : SourcePair.footprint(surface)) {
            var base = source.base();
            var head = source.head();
            if (base == null || head == null) {
                continue;
            }
            for (var member : head.members()) {
                var javadoc = member.javadoc();
                if (!member.isExecutable() || javadoc == null || inheritsOnly(javadoc)) {
                    continue;
                }
                base.members().stream().filter(before -> before.signature().equals(member.signature())).findFirst()
                        .filter(before -> javadoc.equals(before.javadoc())
                                && !GuardConstructs.text(base.body(before))
                                .equals(GuardConstructs.text(head.body(member))))
                        .ifPresent(_ -> found.add(SurfaceCandidate.atHead(DETECTOR, source.path(), head.lines(member),
                                member.key(), "the body of %s changed and its Javadoc did not".formatted(
                                        member.key()))));
            }
        }
        return List.copyOf(found);
    }

    private static boolean inheritsOnly(String javadoc) {
        return javadoc.replace("{@inheritDoc}", "").chars().noneMatch(Character::isLetterOrDigit);
    }
}
