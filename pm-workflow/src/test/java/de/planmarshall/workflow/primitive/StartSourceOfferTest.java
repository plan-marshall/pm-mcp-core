/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.SourceManifest.Kind;

/**
 * The offered set of {@code start.sources} for every combination of the stored kinds. What combines is stated here as
 * a table of pairs, read off the specification (State Catalogue § Starting from the Clients: a pull request or the
 * local changes only with descriptions and documents), so the expectation is no second copy of the implementation. The
 * kinds, the landings and the reasons are the contract.
 */
@DisplayName("Offers of the start's sources")
class StartSourceOfferTest {

    private static final String COMMITTING = "landing.pull-request";

    /** Every kind but a description and a document. */
    private static final Set<Kind> OTHERS = EnumSet.complementOf(EnumSet.of(Kind.DESCRIPTION, Kind.DOCUMENTS));

    /** For each offered kind the stored kinds it does not combine with. */
    private static final Map<Kind, Set<Kind>> EXCLUDED_BY = Map.of(
            Kind.DESCRIPTION, Set.of(),
            Kind.DOCUMENTS, Set.of(),
            Kind.ISSUE, Set.of(Kind.PR, Kind.LOCAL_CHANGES),
            Kind.LESSON, Set.of(Kind.PR, Kind.LOCAL_CHANGES),
            Kind.PR, OTHERS,
            Kind.LOCAL_CHANGES, OTHERS);

    private static Stream<Arguments> combinations() {
        var kinds = Kind.values();
        return IntStream.range(0, 1 << kinds.length).mapToObj(bits -> {
            var stored = EnumSet.noneOf(Kind.class);
            for (var kind : kinds) {
                if ((bits & 1 << kind.ordinal()) != 0) {
                    stored.add(kind);
                }
            }
            return stored;
        }).flatMap(stored -> Stream.of(COMMITTING, StartSourceOffer.LANDING_FILES)
                .map(landing -> Arguments.of(stored, landing)));
    }

    private static Optional<String> expectedReason(Kind kind, Set<Kind> stored, String landing) {
        if (kind == Kind.LOCAL_CHANGES && StartSourceOffer.LANDING_FILES.equals(landing)) {
            return Optional.of("landing=landing.files");
        }
        if (stored.stream().noneMatch(EXCLUDED_BY.get(kind)::contains)) {
            return Optional.empty();
        }
        return Optional.of(stored.contains(kind) && EXCLUDED_BY.get(kind).contains(kind) ? "already_stored"
                : "combines_only_with_description_and_documents");
    }

    @ParameterizedTest(name = "{0} under {1}")
    @MethodSource("combinations")
    @DisplayName("each combination of stored kinds offers exactly the kinds that combine, and back while it is empty")
    void offersWhatCombines(Set<Kind> stored, String landing) {
        var offers = StartSourceOffer.offers(stored, landing);

        var expected = new ArrayList<StartSourceOffer.KindOffer>();
        for (var kind : Kind.values()) {
            if (kind != Kind.EPIC_ROW) {
                var reason = expectedReason(kind, stored, landing);
                expected.add(new StartSourceOffer.KindOffer(kind, reason.isEmpty(), reason.orElse(null)));
            }
        }
        assertAll("the offers beside " + stored,
                () -> assertEquals(expected, offers.kinds(), "exactly the combining kinds should be offered"),
                () -> assertTrue(offers.offer(Kind.EPIC_ROW).isEmpty(), "an epic row should never be offered"),
                () -> assertTrue(offers.back().offered(), "the back link should always be shown"),
                () -> assertEquals(stored.isEmpty(), offers.back().enabled(),
                        "back should be enabled only without a source"),
                () -> assertEquals(stored.isEmpty() ? Optional.empty() : Optional.of("source_stored"),
                        Optional.ofNullable(offers.back().reason()), "a disabled back should name its reason"),
                () -> assertEquals("start.choose", offers.back().target(), "back should lead to start.choose"));
    }

    @Test
    @DisplayName("the enumeration holds every combination, and the table every kind the start offers")
    void enumerationIsWhole() {
        var stored = combinations().map(arguments -> arguments.get()[0]).distinct().toList();

        assertAll("the population of the enumeration",
                () -> assertEquals(128, stored.size(), "seven kinds have 128 combinations"),
                () -> assertTrue(stored.containsAll(List.of(Set.of(), Set.of(Kind.EPIC_ROW),
                                Set.of(Kind.ISSUE, Kind.LESSON), Set.of(Kind.LOCAL_CHANGES, Kind.LESSON))),
                        "the named combinations should be among them"),
                () -> assertEquals(EnumSet.complementOf(EnumSet.of(Kind.EPIC_ROW)), EXCLUDED_BY.keySet(),
                        "the table should name every offered kind"));
    }
}
