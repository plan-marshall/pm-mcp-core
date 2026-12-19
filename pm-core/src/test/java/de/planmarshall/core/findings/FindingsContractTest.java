/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The findings contracts a provider module implements (PM-IMPL-1).
 */
@EnableGeneratorController
@DisplayName("Findings contract")
class FindingsContractTest {

    // static: a well-formed 40-digit hash used as a scope, never compared against another value
    private static final String HEAD = "%040x".formatted(Generators.longs().next());
    // static: a well-formed provider id the fixture echoes as its key, never compared
    private static final String PROVIDER = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    // static: the creation instant is echoed through the finding, no assertion compares it
    private static final Instant CREATED = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final FindingSourceKey KEY = FindingSourceKey.analysis(PROVIDER);

    static Finding finding(String id, String summary) {
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId(id)
                .source(FindingSourceKind.ANALYSIS)
                .provider(PROVIDER)
                .severity(Severity.MINOR)
                .blocking(false)
                .status(FindingStatus.OPEN)
                .resolution(Resolution.PENDING)
                .summary(summary)
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(CREATED)
                .build();
    }

    /** A source that answers the findings recorded for each scope. */
    record FixtureSource(FindingSourceKey key, Map<FindingScope, List<Finding>> findings) implements FindingSource {

        @Override
        public List<Finding> fetch(FindingScope scope) {
            return findings.getOrDefault(scope, List.of());
        }
    }

    /** A responder that records every answer it is asked to give and returns the configured transmission. */
    record FixtureResponder(FindingSourceKey key, List<String> answered, Transmission transmission)
            implements FindingResponder {

        @Override
        public Transmission respond(Finding finding, Disposition disposition, String reason) {
            answered.add(finding.findingId() + " " + disposition + " " + reason);
            return transmission;
        }
    }

    static Transmission transmission() {
        var outcome = Generators.enumValues(TransmitOutcome.class).next();
        return new Transmission(outcome,
                outcome == TransmitOutcome.SENT || outcome == TransmitOutcome.PENDING ? null
                        : Generators.enumValues(TransmitReason.class).next());
    }

    @Test
    @DisplayName("the dispositions are FIX, ACCEPT and SUPPRESS, named as on the wire")
    void dispositions() {
        var names = Arrays.stream(Disposition.values()).map(Enum::name).toList();

        assertEquals(List.of("FIX", "ACCEPT", "SUPPRESS"), names, "dispositions are named as on the wire");
    }

    @Test
    @DisplayName("a source returns the findings of the scope it is asked for")
    void source() {
        var pullRequest = FindingScope.pullRequest(HEAD, Generators.integers(1, 99_999).next());
        var commit = FindingScope.commit(HEAD);
        var first = finding("F-" + Generators.integers(1, 999).next(), Generators.letterStrings(3, 12).next());
        var second = finding("F-" + Generators.integers(1_000, 9_999).next(),
                Generators.letterStrings(3, 12).next());
        FindingSource source = new FixtureSource(KEY, Map.of(pullRequest, List.of(first, second)));

        var findings = source.fetch(pullRequest);

        assertAll(
                () -> assertEquals(KEY, source.key(), "source answers its own key"),
                () -> assertEquals(List.of(first, second), findings,
                        "source returns the findings of the scope"),
                () -> assertEquals(List.of(), source.fetch(commit), "another scope finds no findings"));
    }

    @Test
    @DisplayName("a responder receives the finding, its disposition and the reason")
    void responder() {
        var answered = new ArrayList<String>();
        var transmission = transmission();
        FindingResponder responder = new FixtureResponder(KEY, answered, transmission);
        var id = "F-" + Generators.integers(1, 9_999).next();
        var summary = Generators.letterStrings(3, 12).next();
        var reason = Generators.letterStrings(3, 20).next();

        var result = responder.respond(finding(id, summary), Disposition.SUPPRESS, reason);

        assertAll(
                () -> assertEquals(KEY, responder.key(), "responder answers its own key"),
                () -> assertEquals(List.of(id + " SUPPRESS " + reason), answered,
                        "responder records the finding, disposition, reason"),
                () -> assertEquals(transmission, result, "responder returns its transmission unchanged"));
    }
}
