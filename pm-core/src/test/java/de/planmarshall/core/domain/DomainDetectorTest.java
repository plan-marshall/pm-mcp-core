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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.domain.DomainDetection.Reason;
import de.planmarshall.core.domain.DomainMatch.Source;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link DomainDetector} detects the domains of a plan over the catalogue's descriptors and the project's
 * {@code domains.json} overrides: the {@code always_on} floor, the {@code glob} leg over the plan's file paths and the
 * {@code narrative} leg whose matches the caller supplies, each carried as its own {@link DomainMatch} with its
 * {@code source} and its {@code matches: N} (Phase Workflows § Widen-Only Domain Re-Merge, Match Provenance).
 * <p>
 * The fixture footprint is the reported one: ten files, seven of them {@code .py}, with one always-on domain that
 * matches nothing, so the result carries the {@code python} domain by its glob matches beside the floor domain — never
 * the floor alone as a confident single-domain answer. The domain ids and the file names are declared where they are
 * the fixture's contract and generated otherwise.
 */
@EnableGeneratorController
@DisplayName("Domain detector")
class DomainDetectorTest {

    private static final String PYTHON = "python";
    private static final String MARSHALL_PLUGIN = "marshall-plugin";
    private static final String DOCUMENTATION = "documentation";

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

    private static DomainCatalog of(List<DomainDescriptor> descriptors) {
        return DomainCatalog.of(descriptors);
    }

    private static List<String> reportedFootprint() {
        var paths = new ArrayList<String>(IntStream.rangeClosed(1, 7)
                .mapToObj("tools/script%d.py"::formatted).toList());
        paths.addAll(List.of("doc/guide.md", "doc/notes.txt", "README.md"));
        return List.copyOf(paths);
    }

    private static List<String> documentationFootprint() {
        return List.of("doc/guide.adoc", "doc/notes.md");
    }

    private static DomainDetector detector(DomainCatalog catalogue, DomainOverrides overrides) {
        return new DomainDetector(catalogue, overrides);
    }

    private static DomainOverrides disabling(String... domainIds) {
        var overrides = new TreeMap<String, DomainOverrides.Override>();
        for (var domainId : domainIds) {
            overrides.put(domainId, DomainOverrides.Override.builder()
                    .enabled(false)
                    .disabledProfiles(Set.of())
                    .build());
        }
        return new DomainOverrides(DomainOverrides.FORMAT_VERSION, overrides);
    }

    private static List<DomainMatch> matches(DomainDetection detection, String domainId) {
        return detection.matches().stream().filter(match -> match.domainId().equals(domainId)).toList();
    }

    @Nested
    @DisplayName("over the reported fixture footprint")
    class FixtureFootprint {

        private final DomainCatalog catalogue = of(List.of(
                descriptor(MARSHALL_PLUGIN, true, List.of("**/*.marshall")),
                descriptor(PYTHON, false, List.of("**/*.py"))));

        @Test
        @DisplayName("offers the glob domain beside the always-on floor, each with its provenance")
        void offersGlobDomainBesideFloor() {
            var detection = detector(catalogue, DomainOverrides.none()).detect(reportedFootprint(), List.of());

            assertAll("The detection of the fixture footprint",
                    () -> assertEquals(List.of(MARSHALL_PLUGIN, PYTHON), detection.domains(),
                            "Both the floor and the glob domain are offered"),
                    () -> assertEquals(List.of(new DomainMatch(PYTHON, Source.GLOB, 7)),
                            matches(detection, PYTHON), "The python domain carries its seven glob matches"),
                    () -> assertEquals(List.of(new DomainMatch(MARSHALL_PLUGIN, Source.ALWAYS_ON, 0),
                                    new DomainMatch(MARSHALL_PLUGIN, Source.GLOB, 0)),
                            matches(detection, MARSHALL_PLUGIN),
                            "The floor matched no path and is no narrative match"),
                    () -> assertEquals(Set.of(), detection.reasons(), "A matched result carries no reason"),
                    () -> assertFalse(detection.floorOnly(), "A glob-matched result is no floor-only result"));
        }

        @Test
        @DisplayName("answers no confident single-domain result for the floor alone")
        void floorAloneIsNoConfidentResult() {
            var detection = detector(catalogue, DomainOverrides.none()).detect(List.of("a/b/notes.md"), List.of());

            assertAll("The zero-match detection",
                    () -> assertEquals(List.of(MARSHALL_PLUGIN, PYTHON), detection.domains(),
                            "A zero-match result offers every offerable domain"),
                    () -> assertEquals(Set.of(Reason.OVER_PROVISIONED_RESOLVE, Reason.FLOOR_ONLY),
                            detection.reasons(), "It is over-provisioned and floor-only"),
                    () -> assertTrue(detection.floorOnly(), "The result rests on the always-on floor"),
                    () -> assertTrue(detection.overProvisioned(), "The result is over-provisioned"));
        }

        @Test
        @DisplayName("counts a path once however many globs of the domain match it")
        void countsEachPathOnce() {
            var overlapping = of(List.of(
                    descriptor(PYTHON, false, List.of("**/*.py", "tools/script1.py"))));
            var detection = detector(overlapping, DomainOverrides.none()).detect(reportedFootprint(), List.of());

            assertEquals(7, matches(detection, PYTHON).getFirst().matches(),
                    "The match count is the number of paths");
        }
    }

    @Nested
    @DisplayName("offers")
    class Offers {

        private final DomainCatalog catalogue = of(List.of(
                descriptor(DOCUMENTATION, false, List.of("**/*.adoc")),
                descriptor(PYTHON, false, List.of("**/*.py"))));

        @Test
        @DisplayName("the top-scoring domain beside the always-on floor only")
        void offersTheTopScoringDomain() {
            var detection = detector(catalogue, DomainOverrides.none()).detect(documentationFootprint(), List.of());

            assertAll("The evidence-driven detection",
                    () -> assertEquals(List.of(DOCUMENTATION), detection.domains(),
                            "Only the domain with evidence is offered"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.GLOB, 1)),
                            matches(detection, DOCUMENTATION), "The one matching path is counted"));
        }

        @Test
        @DisplayName("a domain the narrative input names as a narrative match")
        void offersTheNarrativeDomain() {
            var narrative = List.of(new DomainMatch(PYTHON, Source.NARRATIVE, 3));
            var detection = detector(catalogue, DomainOverrides.none())
                    .detect(List.of("tools/script1.py"), narrative);

            assertAll("The narrative leg",
                    () -> assertEquals(List.of(PYTHON), detection.domains(),
                            "The narrative match carries the domain"),
                    () -> assertEquals(List.of(new DomainMatch(PYTHON, Source.GLOB, 1),
                                    new DomainMatch(PYTHON, Source.NARRATIVE, 3)), matches(detection, PYTHON),
                            "Each contributing leg has its own row"));
        }

        @Test
        @DisplayName("the narrative leg's count decides the winner over a higher glob count")
        void narrativeDecidesTheWinner() {
            var narrativeCatalogue = of(List.of(
                    descriptor(DOCUMENTATION, false, List.of("**/*.md", "**/*.txt", "**/*.rst")),
                    descriptor(PYTHON, false, List.of("**/*.py"))));
            var footprint = List.of("doc/a.md", "doc/b.txt", "doc/c.rst", "tools/script1.py");
            var narrative = List.of(new DomainMatch(PYTHON, Source.NARRATIVE, 3));

            var detection = detector(narrativeCatalogue, DomainOverrides.none()).detect(footprint, narrative);

            assertAll("The narrative-driven detection",
                    () -> assertEquals(List.of(PYTHON), detection.domains(),
                            "The narrative count decides the top score"),
                    () -> assertEquals(List.of(new DomainMatch(PYTHON, Source.GLOB, 1),
                                    new DomainMatch(PYTHON, Source.NARRATIVE, 3)),
                            matches(detection, PYTHON), "Both legs of the winner are reported"));
        }

        @Test
        @DisplayName("a domain whose only evidence is the narrative leg")
        void narrativeAloneSelects() {
            var narrativeCatalogue = of(List.of(
                    descriptor(DOCUMENTATION, false, List.of("**/*.md")),
                    descriptor(PYTHON, false, List.of("**/*.py"))));
            var narrative = List.of(new DomainMatch(DOCUMENTATION, Source.NARRATIVE, 1));

            var detection = detector(narrativeCatalogue, DomainOverrides.none()).detect(List.of("notes.txt"), narrative);

            assertAll("The narrative-only domain",
                    () -> assertEquals(List.of(DOCUMENTATION), detection.domains(),
                            "The narrative row carries the domain alone"),
                    () -> assertEquals(List.of(new DomainMatch(DOCUMENTATION, Source.GLOB, 0),
                                    new DomainMatch(DOCUMENTATION, Source.NARRATIVE, 1)),
                            matches(detection, DOCUMENTATION), "The glob row and the narrative row are reported"));
        }

        @Test
        @DisplayName("a domain the overrides force onto the floor")
        void offersTheOverriddenFloor() {
            var forced = new DomainOverrides(DomainOverrides.FORMAT_VERSION,
                    Map.of(DOCUMENTATION, DomainOverrides.Override.builder()
                            .alwaysOn(true)
                            .disabledProfiles(Set.of())
                            .build()));
            var detection = detector(catalogue, forced).detect(List.of("tools/script1.py"), List.of());

            assertEquals(List.of(DOCUMENTATION, PYTHON), detection.domains(),
                    "The overridden floor is offered beside the match");
        }
    }

    @Nested
    @DisplayName("never offers")
    class NeverOffers {

        private final DomainCatalog catalogue = of(List.of(
                descriptor(PYTHON, false, List.of("**/*.py")),
                DomainDescriptor.builder()
                        .formatVersion(1)
                        .domainId("python-cui")
                        .displayName(CoreGenerators.lowerCaseWords(3, 12).next())
                        .alwaysOn(false)
                        .additiveTo(PYTHON)
                        .providesFileGlobs(List.of("**/*.py"))
                        .skillsByProfile(Map.of())
                        .minimalProfiles(Set.of())
                        .applicabilityRules(List.of())
                        .techniquePreconditions(List.of())
                        .edgeResolvers(Set.of())
                        .claimPaths(List.of())
                        .domainVerbs(Set.of())
                        .build()));

        @Test
        @DisplayName("a domain the overrides disable")
        void disabledDomain() {
            var disabled = detector(catalogue, disabling(PYTHON)).detect(reportedFootprint(), List.of());
            var control = detector(catalogue, DomainOverrides.none()).detect(reportedFootprint(), List.of());

            assertAll("The disabled domain",
                    () -> assertFalse(disabled.domains().contains(PYTHON),
                            "A disabled domain is never offered"),
                    () -> assertTrue(control.domains().contains(PYTHON),
                            "The matched control offers the domain"),
                    () -> assertTrue(disabled.overProvisioned(),
                            "The disabled domain leaves no evidence behind"));
        }

        @Test
        @DisplayName("an additive domain whose parent the overrides disable")
        void childOfADisabledParent() {
            var detection = detector(catalogue, disabling(PYTHON)).detect(reportedFootprint(), List.of());

            assertFalse(detection.domains().contains("python-cui"),
                    "A child of a disabled parent is never offered");
        }

        @Test
        @DisplayName("nothing for an empty footprint")
        void emptyFootprint() {
            var detection = detector(catalogue, DomainOverrides.none()).detect(List.of(), List.of());

            assertAll("The empty footprint",
                    () -> assertEquals(List.of(PYTHON, "python-cui"), detection.domains(),
                            "Every offerable domain is offered"),
                    () -> assertEquals(Set.of(Reason.OVER_PROVISIONED_RESOLVE), detection.reasons(),
                            "The result is over-provisioned"),
                    () -> assertFalse(detection.floorOnly(), "No floor domain exists to rest on"));
        }
    }

    @Nested
    @DisplayName("refuses")
    class Refuses {

        private final DomainDetector detector = detector(of(List.of(
                descriptor(PYTHON, false, List.of("**/*.py")))), DomainOverrides.none());

        @Test
        @DisplayName("a narrative row of another source")
        void narrativeRowOfAnotherSource() {
            var narrative = List.of(new DomainMatch(PYTHON, Source.GLOB, 1));

            assertThrows(IllegalArgumentException.class,
                    () -> detector.detect(List.of(), narrative), "Only narrative rows are an input");
        }

        @Test
        @DisplayName("two narrative rows for one domain")
        void duplicateNarrativeRow() {
            var narrative = List.of(new DomainMatch(PYTHON, Source.NARRATIVE, 1),
                    new DomainMatch(PYTHON, Source.NARRATIVE, 2));

            assertThrows(IllegalArgumentException.class,
                    () -> detector.detect(List.of(), narrative), "No domain is scored twice");
        }

        @Test
        @DisplayName("a narrative row with a negative match count")
        void negativeMatchCount() {
            assertThrows(IllegalArgumentException.class,
                    () -> new DomainMatch(PYTHON, Source.NARRATIVE, -1), "A match count is never negative");
        }

        @Test
        @DisplayName("a null path, even where no domain declares detection globs")
        void nullPath() {
            var floorOnly = detector(of(List.of(descriptor(PYTHON, true, List.of()))), DomainOverrides.none());
            var paths = Arrays.asList((String) null);

            assertThrows(NullPointerException.class, () -> floorOnly.detect(paths, List.of()),
                    "A path is never null, whatever the globs are");
        }

        @Test
        @DisplayName("an absent argument")
        void absentArgument() {
            assertAll("The detector's arguments",
                    () -> assertThrows(NullPointerException.class, () -> detector.detect(null, List.of()),
                            "A detection needs its paths"),
                    () -> assertThrows(NullPointerException.class, () -> detector.detect(List.of(), null),
                            "A detection needs its narrative input"));
        }
    }

    @Nested
    @DisplayName("keeps the contract of its values")
    class Values {

        @Test
        @DisplayName("a detection keeps its domains in catalogue order and its rows in order")
        void ordersItsValues() {
            var catalogue = of(List.of(
                    descriptor(PYTHON, false, List.of("**/*.py")),
                    descriptor(DOCUMENTATION, true, List.of("**/*.adoc"))));
            var detection = detector(catalogue, DomainOverrides.none()).detect(reportedFootprint(), List.of());

            assertAll("The ordered detection",
                    () -> assertEquals(List.of(DOCUMENTATION, PYTHON), detection.domains(),
                            "The domains keep the catalogue order"),
                    () -> assertEquals(List.of(DOCUMENTATION, PYTHON),
                            detection.matches().stream().map(DomainMatch::domainId).distinct().toList(),
                            "The rows are ordered by domain id"));
        }

        @ParameterizedTest
        @EnumSource(Source.class)
        @DisplayName("each source carries its specification wire name")
        void sourceVocabulary(Source source) {
            var expected = switch (source) {
                case ALWAYS_ON -> "always_on";
                case GLOB -> "glob";
                case NARRATIVE -> "narrative";
                case RECORDED -> "recorded";
            };

            assertEquals(expected, source.wire(), "The source carries its wire name");
        }
    }

    @Nested
    @DisplayName("with a generated footprint")
    class GeneratedFootprint {

        @Test
        @DisplayName("counts every path of a generated footprint that matches")
        void countsTheMatchingPaths() {
            var extension = CoreGenerators.lowerCaseWords(2, 4).next();
            var catalogue = of(List.of(descriptor(PYTHON, false, List.of("**/*." + extension))));
            var footprint = IntStream.rangeClosed(1, 4)
                    .mapToObj(index -> "gen/file%d.%s".formatted(index, extension)).toList();

            var detection = detector(catalogue, DomainOverrides.none()).detect(footprint, List.of());

            assertEquals(List.of(new DomainMatch(PYTHON, Source.GLOB, 4)), matches(detection, PYTHON),
                    "Every matching path of the footprint is counted");
        }
    }
}
