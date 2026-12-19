/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.sanity.SurfacerSelection.Outcome;
import de.planmarshall.workflow.sanity.SurfacerSelection.Reason;
import de.planmarshall.workflow.sanity.SurfacerSelection.RegisteredAspect;
import de.planmarshall.workflow.sanity.SurfacerSelection.RegisteredSurfacer;

/**
 * The surfacer and retrospective-aspect selection by the realized footprint (Domain Extensions § Pre-Submission
 * Self-Review Surfacer Extension Point, § Retrospective Aspect Extension Point): the detected domains decide, never the
 * plan's recorded domains; the three outcomes carry their reasons; AsciiDoc is its own content class; and a re-round at
 * an unchanged head records the same outcome and reason.
 */
@EnableGeneratorController
@DisplayName("The surfacer selection by the realized footprint")
class SurfacerSelectionTest {

    private static RegisteredSurfacer surfacer(String domain, Set<String> contentClasses, List<String> detectors) {
        return new RegisteredSurfacer(domain, contentClasses, detectors);
    }

    @Test
    @DisplayName("the domain of the realized change runs its surfacer, not the recorded domain")
    void realizedDomainSurfacerRuns() {
        var registered = List.of(
                surfacer("docs", Set.of("markdown"), List.of("stale-count")),
                surfacer("java", Set.of("java"), List.of("restated-set")));
        var aspects = List.of(new RegisteredAspect("docs", "prose"),
                new RegisteredAspect("java", "docstring"));

        var selection = SurfacerSelection.select(registered, aspects, Set.of("java"), Set.of("java"));

        assertAll("The realized domain's surfacer runs",
                () -> assertEquals(Outcome.REVIEWED, selection.outcome(),
                        "the domain of the realized change runs"),
                () -> assertNull(selection.reason(), "a reviewed round carries no reason"),
                () -> assertEquals(1, selection.applicable().size(), "one applicable surfacer ran"),
                () -> assertEquals("java", selection.applicable().getFirst().domainId(),
                        "the realized domain's surfacer is the applicable one"),
                () -> assertEquals(List.of(new RegisteredAspect("java", "docstring")), selection.aspects(),
                        "only the detected domain's aspect is selected"));
    }

    @Test
    @DisplayName("a surfaced recorded domain whose realized change has no surfacer is not_run")
    void recordedDomainWithoutRealizedSurfacerIsNotRun() {
        var registered = List.of(surfacer("docs", Set.of("markdown"), List.of("stale-count")));

        var selection = SurfacerSelection.select(registered, List.of(), Set.of("python"), Set.of("python"));

        assertAll("The matched control is not_run",
                () -> assertEquals(Outcome.NOT_RUN, selection.outcome(), "the matched control is not_run"),
                () -> assertEquals(Reason.NO_DOMAIN_SURFACER, selection.reason(),
                        "the reason is no_domain_surfacer"),
                () -> assertTrue(selection.applicable().isEmpty(), "no surfacer is applicable"),
                () -> assertFalse(selection.cleanOrPassed(), "not_run is never clean or passed"));
    }

    @Test
    @DisplayName("registered surfacers that cover none of the footprint are not_covered")
    void registeredSurfacerWithoutCoveredClassIsNotCovered() {
        var registered = List.of(surfacer("java", Set.of("java"), List.of("restated-set")));

        var selection = SurfacerSelection.select(registered, List.of(), Set.of("java"), Set.of("asciidoc"));

        assertAll("The uncovered class is not_covered",
                () -> assertEquals(Outcome.NOT_COVERED, selection.outcome(), "the round is not_covered"),
                () -> assertEquals(Reason.NO_COVERED_CONTENT_CLASS, selection.reason(),
                        "the reason is no_covered_content_class"),
                () -> assertEquals(Set.of("asciidoc"), selection.uncoveredContentClasses(),
                        "the uncovered content class is named"),
                () -> assertFalse(selection.cleanOrPassed(), "not_covered is never clean or passed"));
    }

    @Test
    @DisplayName("a covering surfacer with no detector is not_covered with zero_detectors")
    void coveringSurfacerWithoutDetectorIsZeroDetectors() {
        var registered = List.of(surfacer("java", Set.of("java"), List.of()));

        var selection = SurfacerSelection.select(registered, List.of(), Set.of("java"), Set.of("java"));

        assertAll("A zero-detector surfacer is not_covered",
                () -> assertEquals(Outcome.NOT_COVERED, selection.outcome(), "the zero-detector round is not_covered"),
                () -> assertEquals(Reason.ZERO_DETECTORS, selection.reason(), "the reason is zero_detectors"),
                () -> assertTrue(selection.applicable().isEmpty(), "a zero-detector surfacer never runs"));
    }

    @Test
    @DisplayName("an AsciiDoc path is its own content class and never other")
    void asciidocIsItsOwnContentClass() {
        var classes = SurfacerSelection.contentClassesOf(
                List.of("doc/guide.adoc", "README.md", "src/Main.java", "pyproject.toml", "misc.bin"));

        assertAll("The AsciiDoc path is its own content class",
                () -> assertEquals(SurfacerSelection.ASCIIDOC, SurfacerSelection.contentClassOf("doc/guide.adoc"),
                        "an AsciiDoc path is its own content class"),
                () -> assertEquals(Set.of(SurfacerSelection.ASCIIDOC, SurfacerSelection.MARKDOWN,
                                SurfacerSelection.JAVA, SurfacerSelection.STRUCTURED_CONFIG, SurfacerSelection.OTHER),
                        classes, "every path maps to its content class"));
    }

    @Test
    @DisplayName("a surfacer covering asciidoc applies to an AsciiDoc footprint")
    void asciidocSurfacerApplies() {
        var registered = List.of(surfacer("documentation", Set.of(SurfacerSelection.ASCIIDOC),
                List.of("stale-count")));
        var footprint = SurfacerSelection.contentClassesOf(List.of("doc/guide.adoc"));

        var selection = SurfacerSelection.select(registered, List.of(), Set.of("documentation"), footprint);

        assertEquals(Outcome.REVIEWED, selection.outcome(),
                "the asciidoc surfacer applies to its class");
    }

    @Test
    @DisplayName("a mixed footprint keeps its uncovered class beside the applicable surfacer")
    void mixedFootprintKeepsUncoveredClass() {
        var registered = List.of(surfacer("java", Set.of("java"), List.of("restated-set")));

        var selection = SurfacerSelection.select(registered, List.of(), Set.of("java"),
                Set.of("java", "asciidoc"));

        assertAll("The mixed footprint keeps the uncovered class",
                () -> assertEquals(Outcome.REVIEWED, selection.outcome(),
                        "the applicable Java surfacer still runs"),
                () -> assertEquals(1, selection.applicable().size(), "one surfacer is applicable"),
                () -> assertEquals(Set.of("asciidoc"), selection.uncoveredContentClasses(),
                        "the uncovered AsciiDoc class is preserved"));
    }

    @Test
    @DisplayName("a footprint whose paths all fall in other has no applicable surfacer")
    void otherOnlyFootprintIsNotCovered() {
        var registered = List.of(surfacer("java", Set.of("java", "other"), List.of("restated-set")));

        var selection = SurfacerSelection.select(registered, List.of(), Set.of("java"),
                Set.of(SurfacerSelection.OTHER));

        assertAll("The other-only footprint is not covered",
                () -> assertEquals(Outcome.NOT_COVERED, selection.outcome(),
                        "an other-only footprint has no applicable surfacer"),
                () -> assertEquals(Reason.NO_COVERED_CONTENT_CLASS, selection.reason(),
                        "the reason names no covered content class"),
                () -> assertEquals(Set.of(SurfacerSelection.OTHER), selection.uncoveredContentClasses(),
                        "the other class is uncovered"),
                () -> assertFalse(selection.cleanOrPassed(), "not_covered is never clean or passed"));
    }

    @Test
    @DisplayName("a round at an unchanged head selects the reviewed domain's surfacer and aspect")
    void roundAtUnchangedHeadSelectsTheSurfacer() {
        var registered = List.of(surfacer("java", Set.of("java", "markdown"), List.of("restated-set")));
        var aspects = List.of(new RegisteredAspect("java", "docstring"));
        var domains = Set.of("java");
        var footprint = Set.of("markdown");

        var selection = SurfacerSelection.select(registered, aspects, domains, footprint);

        assertAll("The selection names the reviewing surfacer",
                () -> assertEquals(Outcome.REVIEWED, selection.outcome(), "the outcome is reviewed"),
                () -> assertNull(selection.reason(), "a reviewed round carries no reason"),
                () -> assertEquals("java", selection.applicable().getFirst().domainId(),
                        "the java surfacer is the applicable one"),
                () -> assertEquals(List.of(new RegisteredAspect("java", "docstring")), selection.aspects(),
                        "the java aspect is selected"));
    }
}
