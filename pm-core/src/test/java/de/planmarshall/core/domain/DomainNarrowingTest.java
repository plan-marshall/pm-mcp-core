/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.DomainDetection.Reason;
import de.planmarshall.core.domain.DomainMatch.Source;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The tie rule, the widen-only union and the one narrowing of the domain detection (Phase Workflows § Widen-Only Domain
 * Re-Merge; Phase 3 § 3 Single Domain Narrowing Pass; Core Domain Developer Guide, The Domain Detection).
 * <p>
 * An ambiguous detection — several candidates sharing the top score — asks no question: the detector offers the union of
 * the tied top candidates, marked over-provisioned like a zero-match result. The detector's result is unioned with the
 * plan's recorded domains and never narrows them (the monotonic widening invariant), and the one narrowing after the
 * deliverables are declared is a pure function that removes only over-provisioned domains.
 * <p>
 * The domain ids, the detection globs and the fixture paths are declared rather than generated: they are the fixture's
 * contract, because each test names a leg of the footprint it exercises. The non-contract display name is generated.
 */
@EnableGeneratorController
@DisplayName("Domain narrowing and the widen-only union")
class DomainNarrowingTest {

    private static final String PYTHON = "python";
    private static final String DOCUMENTATION = "documentation";
    private static final String MARSHALL_PLUGIN = "marshall-plugin";

    private static DomainDescriptor descriptor(String domainId, boolean alwaysOn, List<String> globs) {
        return DomainDescriptor.builder()
                .formatVersion(1)
                .domainId(domainId)
                .displayName(CoreGenerators.lowerCaseWords(3, 12).next())
                .alwaysOn(alwaysOn)
                .providesFileGlobs(globs)
                .skillsByProfile(Map.of())
                .minimalProfiles(Set.of())
                .applicabilityRules(List.of())
                .techniquePreconditions(List.of())
                .edgeResolvers(Set.of())
                .claimPaths(List.of())
                .domainVerbs(Set.of())
                .build();
    }

    private static DomainCatalog twoDomains() {
        return DomainCatalog.of(List.of(descriptor(DOCUMENTATION, false, List.of("**/*.adoc")),
                descriptor(PYTHON, false, List.of("**/*.py"))));
    }

    private static DomainCatalog withFloor() {
        return DomainCatalog.of(List.of(descriptor(DOCUMENTATION, false, List.of("**/*.adoc")),
                descriptor(MARSHALL_PLUGIN, true, List.of("**/*.marshall")),
                descriptor(PYTHON, false, List.of("**/*.py"))));
    }

    private static DomainDetector detector(DomainCatalog catalogue) {
        return new DomainDetector(catalogue, DomainOverrides.none());
    }

    @Nested
    @DisplayName("the tie rule")
    class TieRule {

        @Test
        @DisplayName("offers the union of the tied top candidates, over-provisioned")
        void tiedCandidatesAreUnioned() {
            var tied = DomainCatalog.of(List.of(descriptor(DOCUMENTATION, false, List.of("**/*.py")),
                    descriptor(PYTHON, false, List.of("tools/*.py"))));
            var detection = detector(tied).detect(List.of("tools/gate.py"), List.of());

            assertAll("The ambiguous detection",
                    () -> assertEquals(List.of(DOCUMENTATION, PYTHON), detection.domains(),
                            "A tie offers both tied candidates"),
                    () -> assertEquals(Set.of(Reason.OVER_PROVISIONED_RESOLVE), detection.reasons(),
                            "The over-provisioning is recorded"),
                    () -> assertTrue(detection.overProvisioned(), "The result is over-provisioned"),
                    () -> assertFalse(detection.floorOnly(), "A tied result is no floor-only result"));
        }

        @Test
        @DisplayName("leaves a single top candidate unmarked")
        void singleCandidateCarriesNoReason() {
            var detection = detector(twoDomains())
                    .detect(List.of("tools/a.py", "tools/b.py", "doc/guide.adoc"), List.of());

            assertAll("The unambiguous detection",
                    () -> assertEquals(List.of(PYTHON), detection.domains(),
                            "Only the top-scoring candidate is offered"),
                    () -> assertEquals(Set.of(), detection.reasons(), "No tie, no over-provisioning"));
        }
    }

    @Nested
    @DisplayName("the widen-only union")
    class WidenOnly {

        @Test
        @DisplayName("joins the plan's recorded domains with a recorded row each")
        void recordedDomainsJoinTheDetection() {
            var detected = detector(twoDomains()).detect(List.of("tools/gate.py"), List.of());
            var widened = detected.widenedWith(List.of(DOCUMENTATION));

            assertAll("The widened detection",
                    () -> assertEquals(List.of(DOCUMENTATION, PYTHON), widened.domains(),
                            "The recorded domain joins in domain-id order"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.RECORDED, 0)),
                            widened.matchesOf(DOCUMENTATION), "The recorded domain carries its own row"),
                    () -> assertEquals(List.of(new DomainMatch(PYTHON, Source.GLOB, 1)),
                            widened.matchesOf(PYTHON), "The detected domain keeps its match row"));
        }

        @Test
        @DisplayName("never removes a recorded domain, whatever the next footprint is")
        void recordedDomainsAreNeverRemoved() {
            var recorded = List.of(DOCUMENTATION);
            var first = detector(twoDomains()).detect(List.of("tools/gate.py"), List.of()).widenedWith(recorded);
            var second = detector(twoDomains()).detect(List.of("tools/other.py"), List.of()).widenedWith(recorded);

            assertAll("The monotonic widening",
                    () -> assertTrue(first.domains().contains(DOCUMENTATION),
                            "The first re-merge keeps the recorded domain"),
                    () -> assertTrue(second.domains().contains(DOCUMENTATION),
                            "The second re-merge keeps it as well"),
                    () -> assertTrue(second.domains().contains(PYTHON),
                            "The second re-merge keeps the detected domain"));
        }

        @Test
        @DisplayName("drops the floor-only mark when a recorded domain joins")
        void recordedDomainsLiftTheFloorOnlyMark() {
            var detected = detector(withFloor()).detect(List.of(), List.of());
            var widened = detected.widenedWith(List.of(PYTHON));

            assertAll("The widened floor-only detection",
                    () -> assertTrue(detected.floorOnly(), "The detection rests on the floor alone"),
                    () -> assertFalse(widened.floorOnly(), "A recorded domain lifts the floor-only mark"),
                    () -> assertTrue(widened.overProvisioned(), "The set stays over-provisioned"));
        }

        @Test
        @DisplayName("keeps a matched recorded domain's leg beside its recorded mark")
        void aMatchedRecordedDomainKeepsItsRows() {
            var recorded = List.of(PYTHON);
            var widened = detector(twoDomains()).detect(List.of("tools/gate.py"), List.of()).widenedWith(recorded);

            assertAll("The already-matched recorded domain",
                    () -> assertEquals(List.of(PYTHON), widened.domains(), "The domain is listed once"),
                    () -> assertEquals(List.of(new DomainMatch(PYTHON, Source.GLOB, 1),
                                    new DomainMatch(PYTHON, Source.RECORDED, 0)),
                            widened.matchesOf(PYTHON), "The match row sits beside the recorded mark"));
        }
    }

    @Nested
    @DisplayName("the single narrowing")
    class Narrowing {

        @Test
        @DisplayName("removes an over-provisioned domain the deliverables do not need")
        void removesTheUnneededOverProvisionedDomain() {
            var detector = detector(twoDomains());
            var detected = detector.detect(List.of(), List.of());
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The narrowed detection",
                    () -> assertEquals(List.of(PYTHON), narrowed.domains(),
                            "The unneeded domain is removed"),
                    () -> assertEquals(Set.of(), narrowed.reasons(),
                            "The narrowing consumes the over-provisioning"),
                    () -> assertTrue(narrowed.matchesOf(DOCUMENTATION).isEmpty(),
                            "The removed domain leaves no row behind"));
        }

        @Test
        @DisplayName("never removes a recorded domain the deliverables need")
        void keepsTheRecordedDomainTheDeliverablesNeed() {
            var detector = detector(twoDomains());
            var detected = detector.detect(List.of(), List.of()).widenedWith(List.of(DOCUMENTATION));
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The narrowed detection",
                    () -> assertEquals(List.of(DOCUMENTATION, PYTHON), narrowed.domains(),
                            "The recorded domain survives the narrowing"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.RECORDED, 0)),
                            narrowed.matchesOf(DOCUMENTATION), "Its recorded row survives"));
        }

        @Test
        @DisplayName("keeps the always-on floor although the deliverables do not need it")
        void keepsTheFloorDomain() {
            var detector = detector(withFloor());
            var detected = detector.detect(List.of(), List.of());
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The narrowed detection of the floor",
                    () -> assertEquals(List.of(MARSHALL_PLUGIN, PYTHON), narrowed.domains(),
                            "The floor is no over-provisioned domain"),
                    () -> assertEquals(Set.of(), narrowed.reasons(),
                            "The narrowed result no longer rests on the floor alone"),
                    () -> assertEquals(List.of(new DomainMatch(MARSHALL_PLUGIN, Source.ALWAYS_ON, 0),
                                    new DomainMatch(MARSHALL_PLUGIN, Source.GLOB, 0)),
                            narrowed.matchesOf(MARSHALL_PLUGIN), "The floor keeps its always-on row"));
        }

        @Test
        @DisplayName("marks a result that still rests on the floor alone")
        void keepsTheFloorOnlyMark() {
            var detector = detector(withFloor());
            var detected = detector.detect(List.of(), List.of());
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of());

            assertAll("The narrowed detection without deliverables",
                    () -> assertEquals(Set.of(Reason.OVER_PROVISIONED_RESOLVE, Reason.FLOOR_ONLY), narrowed.reasons(),
                            "An unsupported set stays marked after the pass"),
                    () -> assertTrue(narrowed.floorOnly(), "The result still rests on the floor"));
        }

        @Test
        @DisplayName("does not mark a result that also rests on a recorded domain")
        void aRecordedDomainLiftsTheFloorOnlyMark() {
            var detector = detector(withFloor());
            var detected = detector.detect(List.of(), List.of()).widenedWith(List.of(PYTHON));
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of());

            assertAll("The narrowed detection with a recorded domain",
                    () -> assertFalse(narrowed.floorOnly(), "A recorded domain is no floor-only set"),
                    () -> assertTrue(narrowed.domains().contains(PYTHON), "The recorded domain survives"));
        }

        @Test
        @DisplayName("removes a tied top candidate the deliverables do not need")
        void removesTheUnneededTiedCandidate() {
            var tied = DomainCatalog.of(List.of(descriptor(DOCUMENTATION, false, List.of("**/*.md", "**/*.py")),
                    descriptor(PYTHON, false, List.of("**/*.py"))));
            var detector = detector(tied);
            var detected = detector.detect(List.of("tools/gate.py"), List.of());
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("doc/guide.md"));

            assertAll("The narrowed tied detection",
                    () -> assertEquals(Set.of(Reason.OVER_PROVISIONED_RESOLVE), detected.reasons(),
                            "The detection is a tie and marked over-provisioned"),
                    () -> assertEquals(List.of(DOCUMENTATION), narrowed.domains(),
                            "The tied candidate no deliverable needs is removed"),
                    () -> assertTrue(narrowed.matchesOf(PYTHON).isEmpty(),
                            "The removed candidate leaves no row behind"));
        }

        @Test
        @DisplayName("keeps a domain the mixed deliverable paths match below the top score")
        void keepsDomainWithDeliverableEvidenceBelowTopScore() {
            var detector = detector(twoDomains());
            var detected = detector.detect(List.of(), List.of());
            var deliverablePaths = new ArrayList<String>();
            for (int index = 0; index < 10; index++) {
                deliverablePaths.add("src/main/java/A" + index + ".py");
            }
            for (int index = 0; index < 2; index++) {
                deliverablePaths.add("doc/guide" + index + ".adoc");
            }
            var narrowed = DomainNarrowing.narrow(detected, detector, deliverablePaths);

            assertAll("The mixed deliverable paths",
                    () -> assertTrue(detected.overProvisioned(), "The detection is over-provisioned"),
                    () -> assertEquals(List.of(DOCUMENTATION, PYTHON), narrowed.domains(),
                            "Both domains with deliverable evidence survive"),
                    () -> assertEquals(List.of(new DomainMatch(PYTHON, Source.GLOB, 10)),
                            narrowed.matchesOf(PYTHON), "The top domain carries its deliverable evidence"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.GLOB, 2)),
                            narrowed.matchesOf(DOCUMENTATION),
                            "The below-top domain carries its deliverable evidence"));
        }

        @Test
        @DisplayName("removes the below-top domain when only one domain has deliverable evidence")
        void removesBelowTopDomainWithoutDeliverableEvidence() {
            var detector = detector(twoDomains());
            var detected = detector.detect(List.of(), List.of());
            var deliverablePaths = new ArrayList<String>();
            for (int index = 0; index < 10; index++) {
                deliverablePaths.add("src/main/java/A" + index + ".py");
            }
            var narrowed = DomainNarrowing.narrow(detected, detector, deliverablePaths);

            assertAll("The one-domain matched control",
                    () -> assertEquals(List.of(PYTHON), narrowed.domains(),
                            "The domain without deliverable evidence is removed"),
                    () -> assertTrue(narrowed.matchesOf(DOCUMENTATION).isEmpty(),
                            "The removed domain leaves no row behind"));
        }

        @Test
        @DisplayName("keeps a domain with evidence outside the deliverables when the detection is not over-provisioned")
        void keepsDomainWithEvidenceOutsideDeliverables() {
            var detector = detector(withFloor());
            var detected = detector.detect(List.of("src/plan/one.adoc", "src/plan/two.adoc"), List.of());
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("src/main/java/Gate.py"));

            assertAll("The non-over-provisioned detection",
                    () -> assertFalse(detected.overProvisioned(), "The detection is not over-provisioned"),
                    () -> assertEquals(List.of(DOCUMENTATION, MARSHALL_PLUGIN), detected.domains(),
                            "The detection offers the evidenced domain and the floor"),
                    () -> assertEquals(List.of(DOCUMENTATION, MARSHALL_PLUGIN), narrowed.domains(),
                            "The evidenced domain survives unmatched deliverables"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.GLOB, 2)),
                            narrowed.matchesOf(DOCUMENTATION),
                            "The evidenced domain carries its matched evidence row"),
                    () -> assertFalse(narrowed.floorOnly(), "An evidenced domain is no floor-only set"));
        }

        @Test
        @DisplayName("preserves the detected evidence rows and their sources on the narrowed domain")
        void preservesDetectedEvidenceRowsAndSources() {
            var catalogue = DomainCatalog.of(List.of(
                    descriptor(DOCUMENTATION, false, List.of("src/plan/*.adoc")),
                    descriptor(PYTHON, false, List.of("**/*.py"))));
            var detector = detector(catalogue);
            var detected = detector.detect(List.of("src/plan/one.adoc"),
                    List.of(new DomainMatch(DOCUMENTATION, Source.NARRATIVE, 2)));

            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The preserved evidence rows",
                    () -> assertEquals(List.of(DOCUMENTATION), narrowed.domains(),
                            "The evidenced domain survives"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.GLOB, 1),
                                    new DomainMatch(DOCUMENTATION, Source.NARRATIVE, 2)),
                            narrowed.matchesOf(DOCUMENTATION),
                            "The original detected rows keep their sources and counts"),
                    () -> assertFalse(narrowed.floorOnly(), "An evidenced domain is no floor-only set"));
        }

        @Test
        @DisplayName("keeps narrative evidence of a domain without detection globs")
        void keepsNarrativeEvidenceWithoutGlobs() {
            var catalogue = DomainCatalog.of(List.of(
                    descriptor(DOCUMENTATION, false, List.of()),
                    descriptor(PYTHON, false, List.of("**/*.py"))));
            var detector = detector(catalogue);
            var detected = detector.detect(List.of(), List.of(new DomainMatch(DOCUMENTATION, Source.NARRATIVE, 2)));

            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The narrative evidence without globs",
                    () -> assertEquals(List.of(DOCUMENTATION), narrowed.domains(),
                            "The narrative domain survives"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.NARRATIVE, 2)),
                            narrowed.matchesOf(DOCUMENTATION), "The narrative row is preserved"),
                    () -> assertFalse(narrowed.floorOnly(), "The narrative evidence is matched"));
        }

        @Test
        @DisplayName("keeps the detected evidence row when no deliverables are declared")
        void emptyDeliverablesKeepDetectedEvidenceRow() {
            var detector = detector(withFloor());
            var detected = detector.detect(List.of("src/plan/one.adoc", "src/plan/two.adoc"), List.of());

            var narrowed = DomainNarrowing.narrow(detected, detector, List.of());

            assertAll("The unmatched empty deliverables",
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.GLOB, 2)),
                            narrowed.matchesOf(DOCUMENTATION),
                            "The detected matched row is preserved instead of a zero row"),
                    () -> assertFalse(narrowed.floorOnly(),
                            "The evidenced domain is no floor-only set"));
        }

        @Test
        @DisplayName("does not keep a disabled domain the deliverable paths match")
        void disabledDomainIsNotKeptOnDeliverableEvidence() {
            var overrides = new DomainOverrides(DomainOverrides.FORMAT_VERSION,
                    Map.of(DOCUMENTATION, DomainOverrides.Override.builder()
                            .enabled(false)
                            .disabledProfiles(Set.of())
                            .build()));
            var plainDetector = detector(twoDomains());
            var detected = plainDetector.detect(List.of(), List.of());
            var restrictedDetector = new DomainDetector(twoDomains(), overrides);

            var narrowed = DomainNarrowing.narrow(detected, restrictedDetector, List.of("doc/guide.adoc"));

            assertAll("The disabled domain",
                    () -> assertEquals(List.of(PYTHON), narrowed.domains(),
                            "The disabled domain is not kept by a deliverable path match"),
                    () -> assertTrue(narrowed.matchesOf(DOCUMENTATION).isEmpty(),
                            "The disabled domain leaves no row behind"));
        }

        @Test
        @DisplayName("keeps the always-on row of a floor domain kept on glob evidence")
        void floorDomainKeptOnGlobEvidenceKeepsAlwaysOnRow() {
            var detector = detector(withFloor());
            var detected = detector.detect(List.of("src/plan/one.marshall"), List.of());
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The floor domain kept on glob evidence",
                    () -> assertTrue(narrowed.domains().contains(MARSHALL_PLUGIN), "The floor domain survives"),
                    () -> assertTrue(narrowed.matchesOf(MARSHALL_PLUGIN)
                                    .contains(new DomainMatch(MARSHALL_PLUGIN, Source.ALWAYS_ON, 0)),
                            "The floor keeps its always-on row"),
                    () -> assertTrue(narrowed.matchesOf(MARSHALL_PLUGIN)
                                    .contains(new DomainMatch(MARSHALL_PLUGIN, Source.GLOB, 1)),
                            "The floor keeps its glob evidence row"));
        }

        @Test
        @DisplayName("keeps the always-on row of a floor domain kept on narrative evidence")
        void floorDomainKeptOnNarrativeEvidenceKeepsAlwaysOnRow() {
            var detector = detector(withFloor());
            var detected = detector.detect(List.of(),
                    List.of(new DomainMatch(MARSHALL_PLUGIN, Source.NARRATIVE, 2)));
            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The floor domain kept on narrative evidence",
                    () -> assertTrue(narrowed.domains().contains(MARSHALL_PLUGIN), "The floor domain survives"),
                    () -> assertTrue(narrowed.matchesOf(MARSHALL_PLUGIN)
                                    .contains(new DomainMatch(MARSHALL_PLUGIN, Source.ALWAYS_ON, 0)),
                            "The floor keeps its always-on row"),
                    () -> assertTrue(narrowed.matchesOf(MARSHALL_PLUGIN)
                                    .contains(new DomainMatch(MARSHALL_PLUGIN, Source.NARRATIVE, 2)),
                            "The floor keeps its narrative evidence row"));
        }

        @Test
        @DisplayName("does not duplicate a recorded row with a positive count")
        void recordedRowWithPositiveCountIsNotDuplicated() {
            var detector = detector(twoDomains());
            var detected = new DomainDetection(List.of(DOCUMENTATION),
                    List.of(new DomainMatch(DOCUMENTATION, Source.RECORDED, 1)), Set.of());

            var narrowed = DomainNarrowing.narrow(detected, detector, List.of("tools/gate.py"));

            assertAll("The recorded row with a positive count",
                    () -> assertTrue(narrowed.domains().contains(DOCUMENTATION), "The recorded domain survives"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.RECORDED, 1)),
                            narrowed.matchesOf(DOCUMENTATION), "The recorded row appears exactly once"));
        }

        @Test
        @DisplayName("refuses no arguments silently")
        void refusesAbsentArguments() {
            var detector = detector(twoDomains());
            var detected = detector.detect(List.of(), List.of());

            assertAll("The narrowing's arguments",
                    () -> assertThrows(NullPointerException.class,
                            () -> DomainNarrowing.narrow(null, detector, List.of()),
                            "A narrowing needs the detection"),
                    () -> assertThrows(NullPointerException.class,
                            () -> DomainNarrowing.narrow(detected, null, List.of()),
                            "A narrowing needs the detector"),
                    () -> assertThrows(NullPointerException.class,
                            () -> DomainNarrowing.narrow(detected, detector, null),
                            "A narrowing needs the deliverables' paths"));
        }
    }
}
