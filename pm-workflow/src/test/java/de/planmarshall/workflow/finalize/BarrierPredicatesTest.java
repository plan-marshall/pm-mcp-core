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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.catalogue.EffectiveRecord;
import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.Evidence;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterClass;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterProvenance;
import de.planmarshall.core.findings.ReviewParticipationRecord.ShaSource;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Event;
import de.planmarshall.core.store.WaiverRecord.Mode;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.store.WaiverRecord.ReasonClass;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.BarrierPredicates.EvaluatedFindings;
import de.planmarshall.workflow.finalize.BarrierPredicates.IndeterminateFindings;
import de.planmarshall.workflow.finalize.BarrierPredicates.ParticipationMissing;
import de.planmarshall.workflow.finalize.BarrierPredicates.ParticipationSatisfied;
import de.planmarshall.workflow.finalize.BarrierPredicates.ParticipationUnestablished;
import de.planmarshall.workflow.finalize.BarrierPredicates.RequiredBot;
import de.planmarshall.workflow.finalize.BarrierPredicates.RequiredRoster;
import de.planmarshall.workflow.finalize.BarrierPredicates.Result;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewCurrency;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewState;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewedShaCarrier;
import de.planmarshall.workflow.finalize.BarrierPredicates.Verdict;

/**
 * Predicate 1 of the Pre-Merge Review Barrier (Phase Workflows § Two Fail-Closed Barrier Predicates, Predicate 1; Store
 * Schemas § Findings Ledger Record, Server-Written Resolution): one case per disposition and resolution, the security
 * finding and the {@code security_guard_removed} type never waived, the facts listing, the indeterminate store and the
 * late-accept figure.
 */
@EnableGeneratorController
@DisplayName("Barrier predicate 1: zero unhandled findings")
class BarrierPredicatesTest {

    private static String head() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static String provider() {
        return "p" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static Finding baseFinding(FindingSourceKind source) {
        var base = CoreGenerators.findings().next();
        var builder = base.toBuilder().source(source).findingType(null).provider(null).security(null)
                .submittedSeverity(null).blocking(true).status(FindingStatus.OPEN).disposition(null)
                .suppressReason(null).resolution(Resolution.PENDING).providerRef(null)
                .transmitOutcome(TransmitOutcome.SENT).transmitReason(null).transmitDisposition(null)
                .respondedAt(null).resolveState(ResolveState.NOT_APPLICABLE)
                .raisedAtHead(head()).reviewedCommitSha(null).createdAt(instant()).updatedAt(null);
        if (source.carriesProvider()) {
            builder.provider(provider());
        }
        if (source == FindingSourceKind.SECURITY_AUDIT) {
            builder.security(base.security()).submittedSeverity(base.submittedSeverity());
        }
        return builder.build();
    }

    private static Finding finding(FindingSourceKind source) {
        return baseFinding(source);
    }

    private static Finding handled(FindingSourceKind source, Disposition disposition, FindingStatus status,
            Resolution resolution) {
        var builder = baseFinding(source).toBuilder().disposition(disposition).status(status)
                .resolution(resolution);
        if (disposition == Disposition.SUPPRESS) {
            builder.suppressReason(resolution == Resolution.REJECTED ? SuppressReason.CLAIM_REFUTED
                    : SuppressReason.DUPLICATE);
        }
        return builder.build();
    }

    private static String waiverId() {
        return "W-" + Generators.integers(1, 99_000).next();
    }

    private static WaiverRecord met(String waiverId, String gate) {
        var id = waiverId == null ? waiverId() : waiverId;
        return WaiverRecord.builder().event(Event.WAIVED).waiverId(id).gate(gate).mode(Mode.MET)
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

    private static WaiverRecord raise(String waiverId, String gate) {
        var id = waiverId == null ? waiverId() : waiverId;
        return WaiverRecord.builder().event(Event.WAIVED).waiverId(id).gate(gate).mode(Mode.RAISE)
                .value(Generators.longs(1, 100).next())
                .reason(CoreGenerators.lowerCaseWords(3, 10).next()).reasonClass(ReasonClass.UNKNOWN)
                .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 10).next()))
                .at(instant()).build();
    }

    private static Result evaluate(Finding finding, List<WaiverRecord> waivers) {
        return BarrierPredicates.unhandledFindings(new EvaluatedFindings(List.of(finding)), waivers, instant());
    }

    @Nested
    @DisplayName("dispositions and resolutions")
    class Dispositions {

        static Stream<Arguments> terminalDispositions() {
            return Stream.of(
                    Arguments.of(Disposition.FIX, FindingStatus.TRIAGED_FIX, Resolution.FIXED),
                    Arguments.of(Disposition.SUPPRESS, FindingStatus.TRIAGED_DISMISS, Resolution.SUPPRESSED),
                    Arguments.of(Disposition.SUPPRESS, FindingStatus.RESOLVED, Resolution.REJECTED),
                    Arguments.of(Disposition.ACCEPT, FindingStatus.TRIAGED_ACCEPT, Resolution.ACCEPTED),
                    Arguments.of(Disposition.ACCEPT, FindingStatus.RESOLVED, Resolution.TAKEN_INTO_ACCOUNT));
        }

        @ParameterizedTest(name = "{0} / {1} / {2}")
        @MethodSource("terminalDispositions")
        @DisplayName("a terminal disposition with a non-pending resolution handles the finding")
        void terminalDispositionHandles(Disposition disposition, FindingStatus status, Resolution resolution) {
            var finding = handled(FindingSourceKind.REVIEW, disposition, status, resolution);

            var result = evaluate(finding, List.of());

            assertAll("Terminal disposition",
                    () -> assertEquals(Verdict.SATISFIED, result.verdict(), "the predicate should be satisfied"),
                    () -> assertTrue(result.unhandled().isEmpty(), "no finding should remain unhandled"));
        }

        @Test
        @DisplayName("a FIX whose resolution is still pending fails the predicate")
        void pendingFixFails() {
            var finding = handled(FindingSourceKind.REVIEW, Disposition.FIX, FindingStatus.TRIAGED_FIX,
                    Resolution.PENDING);

            var result = evaluate(finding, List.of());

            assertAll("Pending resolution",
                    () -> assertEquals(Verdict.UNSATISFIED, result.verdict(), "a pending resolution fails"),
                    () -> assertEquals("resolution_pending", result.unhandled().getFirst().reason(),
                            "the reason names the pending resolution"));
        }

        @Test
        @DisplayName("an untriaged finding fails with the no-terminal-disposition reason")
        void untriagedFails() {
            var finding = finding(FindingSourceKind.REVIEW);

            var result = evaluate(finding, List.of());

            assertAll("Untriaged finding",
                    () -> assertEquals(Verdict.UNSATISFIED, result.verdict(), "an untriaged finding fails"),
                    () -> assertEquals("no_terminal_disposition", result.unhandled().getFirst().reason(),
                            "the reason names the untriaged disposition"));
        }

        @Test
        @DisplayName("a terminal disposition on a non-terminal status still fails")
        void nonTerminalStatusFails() {
            var finding = finding(FindingSourceKind.REVIEW).toBuilder()
                    .disposition(Disposition.FIX).status(FindingStatus.OPEN).resolution(Resolution.FIXED).build();

            var result = evaluate(finding, List.of());

            assertEquals(Verdict.UNSATISFIED, result.verdict(), "the status must be terminal too");
        }

        @Test
        @DisplayName("a finding with a provider address needs its response transmitted")
        void providerFindingNeedsTransmission() {
            var reference = new Finding.ProviderRef(Generators.integers(1, 999).next(),
                    Generators.letterStrings(3, 8).next(), Generators.letterStrings(3, 8).next(),
                    Finding.ProviderRef.CommentKind.REVIEW_THREAD, null);
            var pending = handled(FindingSourceKind.REVIEW, Disposition.FIX, FindingStatus.TRIAGED_FIX,
                    Resolution.FIXED).toBuilder().providerRef(reference).transmitOutcome(TransmitOutcome.PENDING)
                    .build();
            var sent = pending.toBuilder().transmitOutcome(TransmitOutcome.SENT).build();

            var pendingResult = evaluate(pending, List.of());
            var sentResult = evaluate(sent, List.of());

            assertAll("Transmission",
                    () -> assertEquals(Verdict.UNSATISFIED, pendingResult.verdict(),
                            "an unsent response leaves the finding unhandled"),
                    () -> assertEquals("response_not_transmitted", pendingResult.unhandled().getFirst().reason(),
                            "the reason names the missing transmission"),
                    () -> assertEquals(Verdict.SATISFIED, sentResult.verdict(),
                            "a sent response lets the finding pass"));
        }
    }

    @Nested
    @DisplayName("considered findings")
    class Considered {

        @Test
        @DisplayName("a non-blocking finding of a barrier source is still evaluated")
        void barrierSourceIsAlwaysConsidered() {
            var finding = finding(FindingSourceKind.REVIEW).toBuilder().blocking(false).build();

            var result = evaluate(finding, List.of());

            assertEquals(Verdict.UNSATISFIED, result.verdict(), "a barrier source is always considered");
        }

        @Test
        @DisplayName("a non-blocking analysis finding is always evaluated")
        void analysisSourceIsAlwaysConsidered() {
            var finding = finding(FindingSourceKind.ANALYSIS).toBuilder().blocking(false).build();

            var result = evaluate(finding, List.of());

            assertEquals(Verdict.UNSATISFIED, result.verdict(), "an analysis finding is always considered");
        }

        @Test
        @DisplayName("a non-blocking non-barrier finding is not evaluated")
        void nonBlockingNonBarrierIgnored() {
            var finding = finding(FindingSourceKind.SELF_REVIEW).toBuilder().blocking(false).build();

            var result = evaluate(finding, List.of());

            assertEquals(Verdict.SATISFIED, result.verdict(), "a non-blocking non-barrier finding passes");
        }

        @Test
        @DisplayName("a blocking finding of any source is evaluated")
        void blockingFindingIsConsidered() {
            var finding = finding(FindingSourceKind.SELF_REVIEW).toBuilder().blocking(true).build();

            var result = evaluate(finding, List.of());

            assertEquals(Verdict.UNSATISFIED, result.verdict(), "a blocking finding is considered");
        }
    }

    @Nested
    @DisplayName("waivers")
    class Waivers {

        @Test
        @DisplayName("a findings:<class> met waiver covers a finding of that class")
        void classWaiverCovers() {
            var finding = finding(FindingSourceKind.REVIEW);
            var waiver = met(null, "findings:review");

            var result = evaluate(finding, List.of(waiver));

            assertAll("Class waiver",
                    () -> assertEquals(Verdict.SATISFIED, result.verdict(), "the class waiver covers the finding"),
                    () -> assertEquals(finding.findingId(), result.coveredByWaiver().getFirst().findingId(),
                            "the covered finding is listed"),
                    () -> assertEquals(waiver.waiverId(), result.coveredByWaiver().getFirst().waiverId(),
                            "the waiver id is recorded"));
        }

        @ParameterizedTest(name = "{0}")
        // the provider ids of the three forges are the contract: one barrier for the review findings of all of them
        @ValueSource(strings = {"github", "gitlab", "forgejo"})
        @DisplayName("an open review finding of each forge holds the barrier, and findings:review lifts it")
        void reviewFindingOfEachForgeIsJudgedAlike(String forge) {
            var finding = finding(FindingSourceKind.REVIEW).toBuilder().provider(forge).blocking(false).build();
            var waiver = met(null, "findings:review");

            var held = evaluate(finding, List.of());
            var waived = evaluate(finding, List.of(waiver));

            assertAll("Review finding of " + forge,
                    () -> assertEquals(Verdict.UNSATISFIED, held.verdict(), "the open review finding holds"),
                    () -> assertEquals(finding.findingId(), held.unhandled().getFirst().findingId(),
                            "the unhandled finding is the review finding"),
                    () -> assertEquals(Verdict.SATISFIED, waived.verdict(), "the review waiver lifts the barrier"),
                    () -> assertEquals(waiver.waiverId(), waived.coveredByWaiver().getFirst().waiverId(),
                            "the covering waiver is recorded"));
        }

        @ParameterizedTest(name = "{0}")
        // the old waiver keys, and a key by the forge: a review finding is waived by its class alone
        @ValueSource(strings = {"findings:github_pr", "findings:gitlab_mr", "findings:github"})
        @DisplayName("a review finding is waived by findings:review alone, never by an old key or by its forge")
        void reviewFindingIsNotWaivedByAnOldKeyOrItsForge(String gate) {
            var finding = finding(FindingSourceKind.REVIEW).toBuilder().provider("github").build();

            var result = evaluate(finding, List.of(met(null, gate)));

            assertEquals(Verdict.UNSATISFIED, result.verdict(), "no other key waives a review finding");
        }

        @Test
        @DisplayName("a findings:<provider> waiver covers an analysis finding of that provider")
        void providerWaiverCovers() {
            var finding = finding(FindingSourceKind.ANALYSIS);
            var waiver = met(null, "findings:" + finding.provider());
            var byClass = met(waiverId(), "findings:analysis");

            var providerResult = evaluate(finding, List.of(waiver));
            var classResult = evaluate(finding, List.of(byClass));

            assertAll("Provider waiver",
                    () -> assertEquals(Verdict.SATISFIED, providerResult.verdict(),
                            "the provider waiver covers the analysis finding"),
                    () -> assertEquals(Verdict.SATISFIED, classResult.verdict(),
                            "the analysis class waiver covers the analysis finding"));
        }

        @Test
        @DisplayName("a revoked waiver no longer covers the finding")
        void revokedWaiverDoesNotCover() {
            var finding = finding(FindingSourceKind.REVIEW);
            var waiver = met(null, "findings:review");
            var revocation = revoked(waiver.waiverId());

            var result = evaluate(finding, List.of(waiver, revocation));

            assertEquals(Verdict.UNSATISFIED, result.verdict(), "a revoked waiver does not cover");
        }

        @Test
        @DisplayName("a raise waiver never admits a finding failure")
        void raiseWaiverNeverAdmits() {
            var finding = finding(FindingSourceKind.REVIEW);
            var raise = raise(null, "findings:review");

            var result = evaluate(finding, List.of(raise));

            assertEquals(Verdict.UNSATISFIED, result.verdict(), "a raise waiver never admits a finding");
        }

        @Test
        @DisplayName("a security finding is never waived by a findings waiver")
        void securityFindingNeverWaived() {
            var finding = finding(FindingSourceKind.SECURITY_AUDIT);
            var waiver = met(null, "findings:security_audit");

            var result = evaluate(finding, List.of(waiver));

            assertAll("Security finding",
                    () -> assertEquals(Verdict.UNSATISFIED, result.verdict(),
                            "a security finding is never waived"),
                    () -> assertTrue(result.coveredByWaiver().isEmpty(),
                            "no waiver covers the security finding"));
        }

        @Test
        @DisplayName("a security_guard_removed finding is never waived, its control is covered")
        void securityGuardRemovedNeverWaived() {
            var removed = finding(FindingSourceKind.SELF_REVIEW).toBuilder()
                    .findingType(FindingType.SECURITY_GUARD_REMOVED).build();
            var control = finding(FindingSourceKind.SELF_REVIEW);
            var waiver = met(null, "findings:self_review");

            var removedResult = evaluate(removed, List.of(waiver));
            var controlResult = evaluate(control, List.of(waiver));

            assertAll("Removed guard",
                    () -> assertEquals(Verdict.UNSATISFIED, removedResult.verdict(),
                            "a security_guard_removed finding is never waived"),
                    () -> assertEquals(Verdict.SATISFIED, controlResult.verdict(),
                            "a finding of another type under the same waiver is covered"));
        }
    }

    @Nested
    @DisplayName("facts and figures")
    class Facts {

        @Test
        @DisplayName("the unhandled finding is listed with id, source, severity and age")
        void unhandledFactsListing() {
            var createdAt = instant();
            var evaluatedAt = createdAt.plusSeconds(Generators.longs(60, 5000).next());
            var finding = finding(FindingSourceKind.ANALYSIS).toBuilder().severity(Severity.MAJOR)
                    .createdAt(createdAt).build();

            var result = BarrierPredicates.unhandledFindings(new EvaluatedFindings(List.of(finding)), List.of(),
                    evaluatedAt);

            var fact = result.unhandled().getFirst();
            assertAll("Unhandled facts",
                    () -> assertEquals(finding.findingId(), fact.findingId(), "the fact names the finding id"),
                    () -> assertEquals("analysis", fact.source(), "the fact names the finding source"),
                    () -> assertEquals(finding.provider(), fact.provider(), "the fact names the provider"),
                    () -> assertEquals(Severity.MAJOR, fact.severity(), "the fact names the severity"),
                    () -> assertEquals(Duration.between(createdAt, evaluatedAt), fact.age(),
                            "the fact names the finding age"),
                    () -> assertEquals(BarrierPredicates.FINDINGS_UNTRIAGED, fact.failingPredicate(),
                            "the fact names the failing predicate"));
        }

        @Test
        @DisplayName("the resolution figures tally every resolution with stated zeros")
        void resolutionFigures() {
            var fixed = handled(FindingSourceKind.REVIEW, Disposition.FIX, FindingStatus.RESOLVED,
                    Resolution.FIXED);
            var accepted = handled(FindingSourceKind.SELF_REVIEW, Disposition.ACCEPT, FindingStatus.RESOLVED,
                    Resolution.ACCEPTED).toBuilder().blocking(false).build();
            var open = finding(FindingSourceKind.REVIEW);

            var result = BarrierPredicates.unhandledFindings(
                    new EvaluatedFindings(List.of(fixed, accepted, open)), List.of(), instant());

            Map<Resolution, Integer> counts = result.resolutionCounts();
            assertAll("Resolution figures",
                    () -> assertEquals(EnumSet.allOf(Resolution.class), counts.keySet(),
                            "every resolution is present"),
                    () -> assertEquals(1, counts.get(Resolution.FIXED), "one fixed finding is counted"),
                    () -> assertEquals(1, counts.get(Resolution.ACCEPTED), "one accepted finding is counted"),
                    () -> assertEquals(1, counts.get(Resolution.PENDING), "one pending finding is counted"),
                    () -> assertEquals(0, counts.get(Resolution.SUPPRESSED), "suppressed is a stated zero"));
        }

        @Test
        @DisplayName("a late ACCEPT filed or answered after the last evaluation is counted")
        void lateAcceptCounted() {
            var lastEvaluation = instant();
            var lateFiled = handled(FindingSourceKind.SELF_REVIEW, Disposition.ACCEPT, FindingStatus.RESOLVED,
                    Resolution.ACCEPTED).toBuilder().blocking(false).createdAt(lastEvaluation.plusSeconds(60))
                    .updatedAt(lastEvaluation.plusSeconds(60)).build();
            var lateAnswered = handled(FindingSourceKind.SELF_REVIEW, Disposition.ACCEPT, FindingStatus.RESOLVED,
                    Resolution.TAKEN_INTO_ACCOUNT).toBuilder().blocking(false).createdAt(lastEvaluation.minusSeconds(60))
                    .updatedAt(lastEvaluation.plusSeconds(30)).build();
            var earlier = handled(FindingSourceKind.SELF_REVIEW, Disposition.ACCEPT, FindingStatus.RESOLVED,
                    Resolution.ACCEPTED).toBuilder().blocking(false).createdAt(lastEvaluation.minusSeconds(120))
                    .updatedAt(lastEvaluation.minusSeconds(60)).build();

            var result = BarrierPredicates.unhandledFindings(
                    new EvaluatedFindings(List.of(lateFiled, lateAnswered, earlier)), List.of(),
                    lastEvaluation.plusSeconds(120), lastEvaluation);

            var filedFact = result.lateAccepts().stream()
                    .filter(accept -> accept.findingId().equals(lateFiled.findingId())).findFirst().orElseThrow();
            var answeredFact = result.lateAccepts().stream()
                    .filter(accept -> accept.findingId().equals(lateAnswered.findingId())).findFirst().orElseThrow();
            assertAll("Late accept",
                    () -> assertEquals(2, result.lateAccepts().size(), "two late accepts are counted"),
                    () -> assertEquals(Resolution.ACCEPTED, filedFact.resolution(),
                            "the late accept carries its resolution"),
                    () -> assertEquals(lateFiled.dispositionRationale(), filedFact.rationale(),
                            "the late accept carries its rationale"),
                    () -> assertEquals(Resolution.TAKEN_INTO_ACCOUNT, answeredFact.resolution(),
                            "the late answered accept carries its resolution"),
                    () -> assertFalse(result.lateAccepts().stream()
                                    .anyMatch(accept -> accept.findingId().equals(earlier.findingId())),
                            "an earlier accept is not counted as late"));
        }

        @Test
        @DisplayName("a store that cannot be evaluated is indeterminate")
        void indeterminateStore() {
            var reason = "ledger " + CoreGenerators.lowerCaseWords(3, 10).next();
            var result = BarrierPredicates.unhandledFindings(new IndeterminateFindings(reason),
                    List.of(), instant());

            assertAll("Indeterminate store",
                    () -> assertEquals(Verdict.INDETERMINATE, result.verdict(),
                            "an unreadable store is indeterminate"),
                    () -> assertFalse(result.satisfied(), "indeterminate is neither a pass"),
                    () -> assertTrue(result.unhandled().isEmpty(), "no facts are listed on indeterminate"),
                    () -> assertEquals(reason, result.indeterminateReason(),
                            "the store reason is carried"));
        }
    }

    @Nested
    @DisplayName("Predicate 2: required-bot participation")
    class BotParticipation {

        private String botKind() {
            return "b" + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
        }

        private String login(String prefix) {
            return prefix + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
        }

        private ReviewParticipationRecord participation(String botKind, State state, String covered,
                String reviewerLogin, Instant evidenceCreated) {
            return ReviewParticipationRecord.builder()
                    .formatVersion(ReviewParticipationRecord.FORMAT_VERSION)
                    .prNumber(Generators.integers(1, 9_999).next())
                    .round(Generators.integers(1, 9).next())
                    .botKind(botKind)
                    .state(state)
                    .rosterClass(RosterClass.REQUIRED)
                    .rosterProvenance(RosterProvenance.ANSWERED)
                    .headAtObservation(head())
                    .coveredCommitSha(covered)
                    .shaSource(covered == null ? null : ShaSource.STRUCTURED)
                    .reviewerLogin(reviewerLogin)
                    .evidence(evidenceCreated == null ? null
                            : new Evidence(Evidence.Kind.REVIEW_OBJECT,
                            "obj-" + Generators.integers(1, 999).next(), evidenceCreated, null))
                    .refusal(null)
                    .observedAt(instant())
                    .build();
        }

        private RequiredRoster roster(RequiredBot... bots) {
            return new RequiredRoster(List.of(bots), RosterProvenance.ANSWERED);
        }

        @ParameterizedTest
        @EnumSource(State.class)
        @DisplayName("each record state satisfies only participated and participated_but_empty")
        void eachStateOfARecord(State state) {
            var bot = botKind();
            var author = login("a");
            var head = head();
            var entry = participation(bot, state, head, author, null);
            var required = roster(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED));

            var outcome = BarrierPredicates.botParticipation(required, List.of(entry), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);

            if (state == State.PARTICIPATED || state == State.PARTICIPATED_BUT_EMPTY) {
                var satisfied = assertInstanceOf(ParticipationSatisfied.class, outcome,
                        "a participating state should satisfy Predicate 2");
                assertEquals(ReviewState.Kind.REVIEWED, satisfied.reviewState().kind(),
                        "a satisfied non-empty roster is reviewed");
            } else {
                var missing = assertInstanceOf(ParticipationMissing.class, outcome,
                        "another state should not satisfy Predicate 2");
                assertAll("Missing state",
                        () -> assertFalse(outcome.satisfied(), "the predicate should fail on the state"),
                        () -> assertEquals("state:" + state.wireName(), missing.missing().getFirst().reason(),
                                "the reason names the record state"));
            }
        }

        @Test
        @DisplayName("a covered commit with a mismatched author never satisfies the predicate")
        void authorMismatchNeverSatisfies() {
            var bot = botKind();
            var author = login("a");
            var other = login("x");
            var head = head();
            var entry = participation(bot, State.PARTICIPATED, head, other, null);
            var required = roster(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED));

            var outcome = BarrierPredicates.botParticipation(required, List.of(entry), head,
                    ReviewCurrency.EXACT_SHA, null);

            var missing = assertInstanceOf(ParticipationMissing.class, outcome,
                    "an author mismatch should fail Predicate 2");
            assertAll("Author mismatch",
                    () -> assertFalse(outcome.satisfied(), "the SHA match alone never satisfies"),
                    () -> assertEquals("author_mismatch", missing.missing().getFirst().reason(),
                            "the reason names the author mismatch"));
        }

        @Test
        @DisplayName("both currency modes with the carrier-less bot")
        void currencyModesWithCarrierlessBot() {
            var bot = botKind();
            var author = login("a");
            var head = head();
            var pushedAt = instant();
            var required = roster(new RequiredBot(bot, author, ReviewedShaCarrier.NONE));
            var evidenceAfter = participation(bot, State.PARTICIPATED, null, author, pushedAt.plusSeconds(60));
            var evidenceBefore = participation(bot, State.PARTICIPATED, null, author, pushedAt.minusSeconds(60));
            var coveredHead = participation(bot, State.PARTICIPATED, head, author, null);
            var coveredOther = participation(bot, State.PARTICIPATED, head(), author, pushedAt.plusSeconds(60));

            var afterPass = BarrierPredicates.botParticipation(required, List.of(evidenceAfter), head,
                    ReviewCurrency.AFTER_LAST_PUSH, pushedAt);
            var exactFail = BarrierPredicates.botParticipation(required, List.of(evidenceAfter), head,
                    ReviewCurrency.EXACT_SHA, pushedAt);
            var beforeFail = BarrierPredicates.botParticipation(required, List.of(evidenceBefore), head,
                    ReviewCurrency.AFTER_LAST_PUSH, pushedAt);
            var coveredHeadPass = BarrierPredicates.botParticipation(required, List.of(coveredHead), head,
                    ReviewCurrency.EXACT_SHA, null);
            var coveredOtherFail = BarrierPredicates.botParticipation(required, List.of(coveredOther), head,
                    ReviewCurrency.AFTER_LAST_PUSH, pushedAt);

            assertAll("Currency modes",
                    () -> assertTrue(afterPass.satisfied(), "carrier-less evidence after the push satisfies"),
                    () -> assertFalse(exactFail.satisfied(), "exact_sha refuses carrier-less evidence"),
                    () -> assertFalse(beforeFail.satisfied(), "evidence before the last push fails"),
                    () -> assertTrue(coveredHeadPass.satisfied(), "a covered HEAD satisfies exact_sha"),
                    () -> assertFalse(coveredOtherFail.satisfied(),
                            "evidence naming another commit never passes"));
        }

        @Test
        @DisplayName("a bot with no participation record is reported as missing")
        void missingRecord() {
            var bot = botKind();
            var head = head();
            var required = roster(new RequiredBot(bot, login("a"), ReviewedShaCarrier.STRUCTURED));

            var outcome = BarrierPredicates.botParticipation(required, List.of(), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);

            var missing = assertInstanceOf(ParticipationMissing.class, outcome,
                    "a missing record should fail Predicate 2");
            assertEquals("no_record", missing.missing().getFirst().reason(),
                    "the reason names the missing record");
        }

        @Test
        @DisplayName("a stale review fails beside a current one on another bot")
        void staleReviewFailsBesideCurrentOne() {
            var currentBot = botKind();
            var staleBot = botKind() + "x";
            var author = login("a");
            var head = head();
            var prNumber = Generators.integers(1, 9_999).next();
            var round = Generators.integers(1, 9).next();
            var current = participation(currentBot, State.PARTICIPATED, head, author, null).toBuilder()
                    .prNumber(prNumber).round(round).build();
            var stale = participation(staleBot, State.PARTICIPATED, head(), author, null).toBuilder()
                    .prNumber(prNumber).round(round).build();
            var required = new RequiredRoster(List.of(
                    new RequiredBot(currentBot, author, ReviewedShaCarrier.STRUCTURED),
                    new RequiredBot(staleBot, author, ReviewedShaCarrier.STRUCTURED)), RosterProvenance.ANSWERED);

            var outcome = BarrierPredicates.botParticipation(required, List.of(current, stale), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);

            var missing = assertInstanceOf(ParticipationMissing.class, outcome,
                    "the stale bot should fail beside the current one");
            assertAll("Per-bot currency",
                    () -> assertEquals(1, missing.missing().size(), "only the stale bot should be missing"),
                    () -> assertEquals(staleBot, missing.missing().getFirst().botKind(),
                            "the missing bot is the stale one"),
                    () -> assertEquals("stale_evidence", missing.missing().getFirst().reason(),
                            "the reason names the stale evidence"));
        }

        @Test
        @DisplayName("a later round's refusal supersedes an earlier round's participation")
        void laterRoundSupersedesEarlierRound() {
            var bot = botKind();
            var author = login("a");
            var head = head();
            var prNumber = Generators.integers(1, 9_999).next();
            var earlierRound = Generators.integers(1, 8).next();
            var earlier = participation(bot, State.PARTICIPATED, head, author, null).toBuilder()
                    .prNumber(prNumber).round(earlierRound).build();
            var later = participation(bot, State.REFUSED, head, author, null).toBuilder()
                    .prNumber(prNumber).round(earlierRound + 1).build();
            var required = roster(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED));

            var outcome = BarrierPredicates.botParticipation(required, List.of(earlier, later), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);

            var missing = assertInstanceOf(ParticipationMissing.class, outcome,
                    "the later round's refusal supersedes");
            assertEquals("state:refused", missing.missing().getFirst().reason(),
                    "the reason names the current round's refusal");
        }

        @Test
        @DisplayName("records of more than one pull request are refused")
        void mixedPullRequestsRefused() {
            var bot = botKind();
            var author = login("a");
            var head = head();
            var first = participation(bot, State.PARTICIPATED, head, author, null);
            var other = Generators.integers(1, 9_999).next();
            var prNumber = other == first.prNumber() ? other + 1 : other;
            var second = participation(bot, State.PARTICIPATED, head, author, null).toBuilder()
                    .prNumber(prNumber).build();
            var required = roster(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED));
            var mixed = List.of(first, second);

            assertThrows(IllegalArgumentException.class,
                    () -> BarrierPredicates.botParticipation(required, mixed, head,
                            ReviewCurrency.AFTER_LAST_PUSH, null),
                    "mixed pull-request records are refused");
        }

        @Test
        @DisplayName("the three review states are reviewed, vacuous and unreviewed_by_waiver")
        void threeReviewStates() {
            var bot = botKind();
            var author = login("a");
            var head = head();
            var reviewed = BarrierPredicates.botParticipation(
                    roster(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED)),
                    List.of(participation(bot, State.PARTICIPATED, head, author, null)), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);
            var vacuous = BarrierPredicates.botParticipation(
                    new RequiredRoster(List.of(), RosterProvenance.ANSWERED), List.of(), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);
            var unestablished = BarrierPredicates.botParticipation(
                    new RequiredRoster(List.of(), RosterProvenance.NEVER_ASKED), List.of(), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);
            var waiver = ReviewState.unreviewedByWaiver(waiverId(), head);
            var refusedId = waiverId();

            assertAll("Review states",
                    () -> assertEquals(ReviewState.Kind.REVIEWED,
                            ((ParticipationSatisfied) reviewed).reviewState().kind(),
                            "a satisfied non-empty roster is reviewed"),
                    () -> assertEquals(ReviewState.Kind.VACUOUS,
                            ((ParticipationSatisfied) vacuous).reviewState().kind(),
                            "an answered empty roster is vacuous"),
                    () -> assertInstanceOf(ParticipationUnestablished.class,
                            unestablished, "an unanswered empty roster is unestablished"),
                    () -> assertEquals(ReviewState.Kind.UNREVIEWED_BY_WAIVER, waiver.kind(),
                            "a review waiver records unreviewed_by_waiver"),
                    () -> assertEquals(head, waiver.uncoveredCommitSha(),
                            "the unreviewed state names the uncovered commit"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ReviewState(ReviewState.Kind.REVIEWED, refusedId, null),
                            "a reviewed state refuses a waiver id"));
        }

        @Test
        @DisplayName("a later record of the same key supersedes an earlier participating record")
        void supersededRecordFails() {
            var bot = botKind();
            var author = login("a");
            var head = head();
            var prNumber = Generators.integers(1, 9_999).next();
            var round = Generators.integers(1, 9).next();
            var earlier = participation(bot, State.PARTICIPATED, head, author, null).toBuilder()
                    .prNumber(prNumber).round(round).build();
            var later = participation(bot, State.REFUSED, head, author, null).toBuilder()
                    .prNumber(prNumber).round(round).build();
            var required = roster(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED));

            var outcome = BarrierPredicates.botParticipation(required, List.of(earlier, later), head,
                    ReviewCurrency.AFTER_LAST_PUSH, null);

            var missing = assertInstanceOf(ParticipationMissing.class, outcome,
                    "the later refused record supersedes the earlier one");
            assertEquals("state:refused", missing.missing().getFirst().reason(),
                    "the reason names the superseding state");
        }

        @Test
        @DisplayName("a required bot reads its author login and carrier from an effective record")
        void requiredBotFromEffectiveRecord() {
            var bot = botKind();
            var author = login("a");
            var effective = EffectiveRecord.builder().key(bot).enabled(true)
                    .members(Map.of("author_login", JsonNode.string(author),
                            "reviewed_sha_carrier", JsonNode.string("none")))
                    .memberLevels(Map.of()).changedLevels(Set.of()).build();

            var requiredBot = RequiredBot.fromEffectiveRecord(bot, effective);

            assertAll("Effective record",
                    () -> assertEquals(bot, requiredBot.botKind(), "the required bot names its kind"),
                    () -> assertEquals(author, requiredBot.authorLogin(), "the required bot names its login"),
                    () -> assertEquals(ReviewedShaCarrier.NONE, requiredBot.reviewedShaCarrier(),
                            "the required bot carries its carrier"));
        }
    }
}
