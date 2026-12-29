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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.SurfacerReach.ClassReach;
import de.planmarshall.workflow.selfreview.SurfacerReach.State;
import de.planmarshall.workflow.selfreview.asciidoc.CountProseDetector;
import de.planmarshall.workflow.selfreview.asciidoc.DocumentationSurfacer;

/** The extensions of the paths are the contract: they decide the content class. */
@EnableGeneratorController
@DisplayName("The reach of the surfacers says which zero a zero is")
class SurfacerReachTest {

    private final DocumentationSurfacer documentation = new DocumentationSurfacer();
    private final String name = CoreGenerators.lowerCaseWords(3, 12).next();

    @Test
    @DisplayName("a class with files and no detector is a gap and its paths are not_scanned")
    void classWithoutDetectorIsGap() {
        var python = name + ".py";
        var reach = SurfacerReach.of(List.of(documentation), List.of(name + ".adoc", python), List.of());

        assertEquals(new ClassReach(1, 0, 0), reach.classes().get(SurfacerSelection.PYTHON),
                "the class has a file and no detector");
        assertEquals(State.GAP, reach.classes().get(SurfacerSelection.PYTHON).state(), "such a class is a gap");
        assertEquals(List.of(python), reach.notScanned(), "nobody examined the path of the gap");
    }

    @Test
    @DisplayName("a file a detector examined without a candidate is examined_zero, not not_scanned")
    void examinedZeroIsNotTheGap() {
        var document = name + ".adoc";
        var reach = SurfacerReach.of(List.of(documentation), List.of(document), List.of());

        assertEquals(List.of(document), reach.examinedZero(), "the file was examined and gave nothing");
        assertTrue(reach.notScanned().isEmpty(), "an examined file is not left out");
        assertEquals(State.EXAMINED, reach.classes().get(SurfacerSelection.ASCIIDOC).state(),
                "a clean zero is no gap");
        assertTrue(reach.unapplicable().isEmpty(), "both detectors have a matching file");
    }

    @Test
    @DisplayName("a file with two candidates counts once among the files with candidates")
    void filesWithCandidatesAreFiles() {
        var document = name + ".adoc";
        var candidate = SurfaceCandidate.atHead(CountProseDetector.DETECTOR, document, new LineRange(1, 1), name, name);
        var reach = SurfacerReach.of(List.of(documentation), List.of(document), List.of(candidate, candidate));

        assertEquals(new ClassReach(1, 1, 2), reach.classes().get(SurfacerSelection.ASCIIDOC),
                "one file, with candidates, two detectors");
        assertTrue(reach.examinedZero().isEmpty(), "the file has a candidate");
    }

    @Test
    @DisplayName("a detector no file of the footprint matches is unapplicable and gives no coverage")
    void detectorWithoutFileIsUnapplicable() {
        var reach = SurfacerReach.of(List.of(documentation), List.of(name + ".py"), List.of());

        assertEquals(documentation.detectors().stream().map(Detector::name).toList(), reach.unapplicable(),
                "every detector is without a matching file");
        assertFalse(reach.classes().containsKey(SurfacerSelection.ASCIIDOC), "a class without a file has no reach");
        assertFalse(reach.examinedAny(), "nothing of the footprint was examined");
    }

    @Test
    @DisplayName("a round over not_scanned paths alone is not_covered")
    void onlyNotScannedPathsAreNotCovered() {
        var paths = List.of(name + ".py", name + ".js");
        var selection = SurfacerSelection.select(List.of(documentation.registration()), List.of(),
                Set.of(DocumentationSurfacer.DOMAIN), SurfacerSelection.contentClassesOf(paths));

        assertEquals(paths.reversed().stream().sorted().toList(),
                SurfacerReach.of(List.of(documentation), paths, List.of()).notScanned(), "no detector took a path");
        assertEquals(SurfacerSelection.Outcome.NOT_COVERED, selection.outcome(), "the round covers nothing");
        assertFalse(selection.cleanOrPassed(), "an uncovered round is not clean");
    }

    @Test
    @DisplayName("the surfacer says its scope, its limit and what a delta round of it covers")
    void surfacerStatesItsLimits() {
        assertFalse(documentation.scopeStatement().isBlank(), "the scope statement is there");
        assertFalse(documentation.structuralLimit().isBlank(), "the structural limit is there");
        assertFalse(documentation.deltaCoverage().isBlank(), "the delta coverage is there");
        assertTrue(documentation.detectors().stream()
                .allMatch(detector -> detector.family() == Detector.Family.PROSE_CONTRACT
                        && "prose_contract".equals(detector.family().wireName())), "both check what a text says");
    }

    @Test
    @DisplayName("a surface holds a path once, and a file has a content on one side at least")
    void surfaceRefusesAmbiguousFiles() {
        var file = ChangedContent.unchanged(name, name);
        var twice = List.of(file);

        assertThrows(IllegalArgumentException.class, () -> new ReviewSurface(twice, twice),
                "one path in both lists is refused");
        assertThrows(IllegalArgumentException.class, () -> new ChangedContent(name, null, null, null),
                "a file without content is refused");
        assertEquals(name, file.pathAtBase(), "a file keeps its path at the base");
    }
}
