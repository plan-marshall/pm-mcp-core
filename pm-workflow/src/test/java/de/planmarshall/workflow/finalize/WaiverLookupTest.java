/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.WaiverConsumptionRecord;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Event;
import de.planmarshall.core.store.WaiverRecord.Mode;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.store.WaiverRecord.ReasonClass;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewState;

/**
 * The {@code waiver.lookup} evaluation of the waivable merge gates (Phase Workflows § Waivable Merge Gates, § Waiver
 * Lookup &amp; Consumption): each gate, a revoked and an already consumed waiver, a finding filed after an evaluation,
 * a refusal never waived and the consumption record content.
 */
@EnableGeneratorController
@DisplayName("Waiver lookup and consumption")
class WaiverLookupTest {

    private static final String STATE = "finalize.merge-barrier";

    private static String head() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static String bot() {
        return "b" + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
    }

    private static String provider() {
        return "p" + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
    }

    private static String waiverId() {
        return "W-" + Generators.integers(1, 99_000).next();
    }

    private static String findingId() {
        return "F-" + Generators.integers(1, 99_999).next();
    }

    private static String otherFindingId(String other) {
        var candidate = findingId();
        while (candidate.equals(other)) {
            candidate = findingId();
        }
        return candidate;
    }

    private static WaiverRecord met(String waiverId, String gate) {
        return WaiverRecord.builder().event(Event.WAIVED).waiverId(waiverId).gate(gate).mode(Mode.MET)
                .reason(CoreGenerators.lowerCaseWords(3, 10).next()).reasonClass(ReasonClass.UNKNOWN)
                .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 10).next()))
                .at(instant()).build();
    }

    private static WaiverRecord revoked(String waiverId) {
        return WaiverRecord.builder().event(Event.REVOKED).waiverId(waiverId)
                .reason(CoreGenerators.lowerCaseWords(3, 10).next())
                .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 10).next()))
                .at(instant()).build();
    }

    private static WaiverRecord raised(String waiverId, String gate) {
        return WaiverRecord.builder().event(Event.WAIVED).waiverId(waiverId).gate(gate).mode(Mode.RAISE)
                .value(Generators.longs(1, 100).next())
                .reason(CoreGenerators.lowerCaseWords(3, 10).next()).reasonClass(ReasonClass.UNKNOWN)
                .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 10).next()))
                .at(instant()).build();
    }

    private static WaiverLookup lookup(List<WaiverRecord> lines, Instant at) {
        return new WaiverLookup(lines, STATE, at);
    }

    @Nested
    @DisplayName("the closed waivable gates")
    class Gates {

        static Stream<Arguments> gates() {
            var bot = bot();
            var provider = provider();
            var finding = findingId();
            var check = "build-" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
            return Stream.of(
                    Arguments.of("review_evidence", List.of(bot)),
                    Arguments.of("review_evidence:" + bot, List.of(bot)),
                    Arguments.of("findings:github_pr", List.of(finding)),
                    Arguments.of("findings:" + provider, List.of(finding)),
                    Arguments.of("ci_check:" + check, List.of(check)),
                    Arguments.of("analysis_gate:" + provider, List.of(provider)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("gates")
        @DisplayName("a met waiver of each gate admits the named items")
        void eachGateAdmitted(String gate, List<String> items) {
            var id = waiverId();
            var at = instant();
            var head = head();
            var lookup = lookup(List.of(met(id, gate)), at);

            var result = lookup.lookup(gate, items, head);

            assertAll("Gate admission",
                    () -> assertTrue(result.knownGate(), "the gate should be on the closed list"),
                    () -> assertTrue(result.admitted(), "the met waiver should admit the items"),
                    () -> assertEquals(items, result.admittedItems(), "the named items should be admitted"),
                    () -> assertTrue(result.uncoveredItems().isEmpty(), "no item should be uncovered"),
                    () -> assertEquals(id, result.waiverId(), "the waiver id should be reported"));
        }

        @Test
        @DisplayName("a general review waiver covers a named bot gate")
        void generalReviewWaiverCoversNamedBot() {
            var bot = bot();
            var id = waiverId();
            var lookup = lookup(List.of(met(id, "review_evidence")), instant());

            var result = lookup.lookup("review_evidence:" + bot, List.of(bot), head());

            assertAll("General review waiver",
                    () -> assertTrue(result.admitted(), "the general waiver should cover the bot gate"),
                    () -> assertEquals(id, result.waiverId(), "the general waiver id is reported"));
        }

        @Test
        @DisplayName("a review_evidence:<bot> waiver never covers another bot")
        void specificBotWaiverCoversOnlyItsBot() {
            var first = bot();
            var second = bot() + "x";
            var lookup = lookup(List.of(met(waiverId(), "review_evidence:" + first)), instant());

            var other = lookup.lookup("review_evidence:" + second, List.of(second), head());

            assertAll("Specific review waiver",
                    () -> assertFalse(other.admitted(), "another bot is not admitted"),
                    () -> assertEquals("no_met_waiver", other.reason(),
                            "no met waiver matches the other bot"));
        }

        @Test
        @DisplayName("an analysis_gate waiver covers only its own provider")
        void analysisGateWaiverCoversOnlyItsProvider() {
            var first = provider();
            var second = provider() + "x";
            var lookup = lookup(List.of(met(waiverId(), "analysis_gate:" + first)), instant());

            var other = lookup.lookup("analysis_gate:" + second, List.of(second), head());

            assertAll("Analysis gate waiver",
                    () -> assertFalse(other.admitted(), "another provider gate is not admitted"),
                    () -> assertEquals("no_met_waiver", other.reason(),
                            "no met waiver matches the other provider"));
        }

        @Test
        @DisplayName("a ci_check waiver never covers another check")
        void ciCheckWaiverNeverCoversAnotherCheck() {
            var first = "check-" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
            var second = "other-" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
            var lookup = lookup(List.of(met(waiverId(), "ci_check:" + first)), instant());

            var other = lookup.lookup("ci_check:" + second, List.of(second), head());
            var mixed = lookup.lookup("ci_check:" + first, List.of(first, second), head());

            assertAll("CI check waiver",
                    () -> assertFalse(other.admitted(), "another check should not be admitted"),
                    () -> assertFalse(mixed.admitted(), "the other named check is not admitted"),
                    () -> assertEquals(List.of(first), mixed.admittedItems(), "only the named check is admitted"),
                    () -> assertEquals(List.of(second), mixed.uncoveredItems(), "the other check is uncovered"));
        }
    }

    @Nested
    @DisplayName("refusals and revoked or consumed waivers")
    class Refusals {

        @Test
        @DisplayName("a revoked waiver no longer admits the gate")
        void revokedWaiverIsNotAdmitted() {
            var id = waiverId();
            var gate = "findings:github_pr";
            var lookup = lookup(List.of(met(id, gate), revoked(id)), instant());

            var result = lookup.lookup(gate, List.of(findingId()), head());

            assertAll("Revoked waiver",
                    () -> assertTrue(result.knownGate(), "the gate stays on the closed list"),
                    () -> assertFalse(result.admitted(), "a revoked waiver should not admit"),
                    () -> assertEquals("no_met_waiver", result.reason(), "the reason names the absent waiver"),
                    () -> assertNull(result.consumption(), "no consumption is produced"));
        }

        @Test
        @DisplayName("a raise waiver never admits a gate failure")
        void raiseWaiverNeverAdmits() {
            var gate = "findings:github_pr";
            var lookup = lookup(List.of(raised(waiverId(), gate)), instant());

            var result = lookup.lookup(gate, List.of(findingId()), head());

            assertAll("Raise waiver",
                    () -> assertFalse(result.admitted(), "a raise waiver never admits a failure"),
                    () -> assertEquals("no_met_waiver", result.reason(), "no met waiver is found"),
                    () -> assertNull(result.consumption(), "no consumption is produced"));
        }

        @Test
        @DisplayName("a provider refusal is not waivable")
        void providerRefusalNeverWaived() {
            var lookup = lookup(List.of(met(waiverId(), "findings:github_pr")), instant());

            var refusal = lookup.lookup("provider_refusal", List.of("conflict"), head());
            var security = lookup.lookup("findings:security_audit", List.of(findingId()), head());

            assertAll("Non-waivable gates",
                    () -> assertFalse(refusal.knownGate(), "a provider refusal has no lookup"),
                    () -> assertFalse(refusal.admitted(), "a provider refusal is never admitted"),
                    () -> assertEquals("gate_not_waivable", refusal.reason(), "the refusal names the gate"),
                    () -> assertFalse(security.knownGate(), "a security audit gate has no lookup"),
                    () -> assertFalse(WaiverLookup.isWaivableGate("findings:security_audit"),
                            "the security audit gate is not waivable"));
        }

        @Test
        @DisplayName("free text and task submissions never authorize a gate")
        void freeTextNeverAuthorizes() {
            var freeTextWaiver = met(waiverId(), "waived by operator");
            var lookup = lookup(List.of(freeTextWaiver), instant());

            var result = lookup.lookup("findings:github_pr", List.of("waived by operator"), head());

            assertAll("Free text",
                    () -> assertFalse(result.admitted(), "free text should never admit a failure"),
                    () -> assertEquals("no_met_waiver", result.reason(),
                            "a waiver outside the closed list is ignored"));
        }

        @Test
        @DisplayName("malformed gates have no lookup")
        void malformedGatesHaveNoLookup() {
            assertAll("Malformed gates",
                    () -> assertFalse(WaiverLookup.isWaivableGate("review_evidence:"),
                            "an empty bot kind has no lookup"),
                    () -> assertFalse(WaiverLookup.isWaivableGate("ci_check:"),
                            "an empty check name has no lookup"),
                    () -> assertFalse(WaiverLookup.isWaivableGate("analysis_gate:no"),
                            "an invalid provider has no lookup"),
                    () -> assertFalse(WaiverLookup.isWaivableGate(""),
                            "a blank gate has no lookup"));
        }
    }

    @Nested
    @DisplayName("consumption records")
    class Consumptions {

        @Test
        @DisplayName("the consumption names the waiver, state, HEAD and covered items")
        void consumptionRecordContent() {
            var id = waiverId();
            var at = instant();
            var head = head();
            var finding = findingId();
            var gate = "findings:github_pr";
            var lookup = lookup(List.of(met(id, gate)), at);

            var result = lookup.lookup(gate, List.of(finding), head);

            WaiverConsumptionRecord consumption = result.consumption();
            assertAll("Consumption content",
                    () -> assertEquals(id, consumption.waiverId(), "the consumption names the waiver"),
                    () -> assertEquals(gate, consumption.gate(), "the consumption names the gate"),
                    () -> assertEquals(at, consumption.at(), "the consumption names the instant"),
                    () -> assertEquals(STATE, consumption.stateId(), "the consumption names the state"),
                    () -> assertEquals(head, consumption.headSha(), "the consumption names the HEAD"),
                    () -> assertEquals(List.of(finding), consumption.covered(),
                            "the consumption names the covered items"));
        }

        @Test
        @DisplayName("re-evaluating the same failure set reuses the waiver identically")
        void reEvaluationReusesWaiver() {
            var id = waiverId();
            var at = instant();
            var head = head();
            var finding = findingId();
            var gate = "findings:github_pr";
            var lookup = lookup(List.of(met(id, gate)), at);

            var first = lookup.lookup(gate, List.of(finding), head);
            var second = lookup.lookup(gate, List.of(finding), head);

            assertAll("Re-evaluation",
                    () -> assertTrue(first.admitted(), "the first evaluation should be admitted"),
                    () -> assertTrue(second.admitted(), "the second evaluation should be admitted"),
                    () -> assertEquals(first.consumption(), second.consumption(),
                            "both evaluations record the same consumption"));
        }

        @Test
        @DisplayName("a finding filed after an evaluation is covered only by a later one")
        void laterFindingNeedsLaterEvaluation() {
            var id = waiverId();
            var at = instant();
            var head = head();
            var first = findingId();
            var later = otherFindingId(first);
            var gate = "findings:github_pr";
            var lookup = lookup(List.of(met(id, gate)), at);

            var before = lookup.lookup(gate, List.of(first), head);
            var after = lookup.lookup(gate, List.of(first, later), head);

            assertAll("Later finding",
                    () -> assertEquals(List.of(first), before.consumption().covered(),
                            "the earlier consumption covers the earlier finding"),
                    () -> assertEquals(List.of(first, later), after.consumption().covered(),
                            "the later consumption covers the later finding"),
                    () -> assertFalse(before.consumption().covered().contains(later),
                            "the earlier consumption never covers the later finding"));
        }

        @Test
        @DisplayName("a merge under a review waiver carries unreviewed_by_waiver")
        void reviewWaiverSetsReviewState() {
            var id = waiverId();
            var bot = bot();
            var head = head();
            var lookup = lookup(List.of(met(id, "review_evidence:" + bot)), instant());

            var review = lookup.lookup("review_evidence:" + bot, List.of(bot), head);
            var findings = lookup(List.of(met(id, "findings:github_pr")), instant())
                    .lookup("findings:github_pr", List.of(findingId()), head);

            ReviewState state = review.reviewState();
            assertAll("Review waiver state",
                    () -> assertEquals(ReviewState.Kind.UNREVIEWED_BY_WAIVER, state.kind(),
                            "a review waiver marks the merge unreviewed"),
                    () -> assertEquals(id, state.waiverId(), "the review state names the waiver"),
                    () -> assertEquals(head, state.uncoveredCommitSha(),
                            "the review state names the uncovered commit"),
                    () -> assertNull(findings.reviewState(), "a findings waiver sets no review state"));
        }
    }
}
