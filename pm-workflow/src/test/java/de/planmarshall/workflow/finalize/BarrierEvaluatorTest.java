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

import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.BaseResultSource;
import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterClass;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterProvenance;
import de.planmarshall.core.findings.ReviewParticipationRecord.ShaSource;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Event;
import de.planmarshall.core.store.WaiverRecord.Mode;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.store.WaiverRecord.ReasonClass;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.BarrierEvaluator.BaselineRow;
import de.planmarshall.workflow.finalize.BarrierEvaluator.CheckRun;
import de.planmarshall.workflow.finalize.BarrierEvaluator.CiCompleteness;
import de.planmarshall.workflow.finalize.BarrierEvaluator.CiRead;
import de.planmarshall.workflow.finalize.BarrierEvaluator.Input;
import de.planmarshall.workflow.finalize.BarrierOutcome.HandBackReason;
import de.planmarshall.workflow.finalize.BarrierOutcome.Kind;
import de.planmarshall.workflow.finalize.BarrierPredicates.EvaluatedFindings;
import de.planmarshall.workflow.finalize.BarrierPredicates.IndeterminateFindings;
import de.planmarshall.workflow.finalize.BarrierPredicates.RequiredBot;
import de.planmarshall.workflow.finalize.BarrierPredicates.RequiredRoster;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewCurrency;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewState;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewedShaCarrier;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The Pre-Merge Review Barrier evaluator (Phase Workflows § Merge Path, item 5): each outcome, the waiver
 * consumptions, the base-red outcomes over {@code PLAN-AR-11}'s {@link BaseResultSource} as an EasyMock double, an
 * incomplete check read and the indeterminate counter.
 */
@EnableGeneratorController
@DisplayName("Barrier evaluator and outcomes")
class BarrierEvaluatorTest {

    private static String head() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static String worktreeSha() {
        return Generators.strings("0123456789abcdef", 64, 64).next();
    }

    private static int prNumber() {
        return Generators.integers(1, 9_999).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static String botKind() {
        return "b" + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
    }

    private static String login() {
        return "a" + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
    }

    private static String checkName() {
        return "check-" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
    }

    private static String waiverId() {
        return "W-" + Generators.integers(1, 99_000).next();
    }

    private static String fingerprint() {
        return "fp-" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
    }

    private static String fingerprintOtherThan(String other) {
        var candidate = fingerprint();
        while (candidate.equals(other)) {
            candidate = fingerprint();
        }
        return candidate;
    }

    private static WaiverRecord met(String id, String gate) {
        return WaiverRecord.builder().event(Event.WAIVED).waiverId(id).gate(gate).mode(Mode.MET)
                .reason(CoreGenerators.lowerCaseWords(3, 10).next()).reasonClass(ReasonClass.UNKNOWN)
                .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 10).next()))
                .at(instant()).build();
    }

    private static Finding untriagedFinding() {
        var base = CoreGenerators.findings().next();
        return base.toBuilder().source(FindingSourceKind.REVIEW).findingType(null)
                .provider("p" + CoreGenerators.lowerCaseWords(3, 10).next()).security(null)
                .submittedSeverity(null).blocking(true).status(FindingStatus.OPEN).disposition(null)
                .suppressReason(null).resolution(Resolution.PENDING).providerRef(null)
                .transmitOutcome(TransmitOutcome.SENT).raisedAtHead(head()).build();
    }

    private static Input.InputBuilder input() {
        BaseResultSource base = EasyMock.createMock(BaseResultSource.class);
        replay(base);
        return Input.builder()
                .findingsRead(new EvaluatedFindings(List.of()))
                .waiverLines(List.of())
                .required(new RequiredRoster(List.of(), RosterProvenance.ANSWERED))
                .participationRecords(List.of())
                .prNumber(prNumber())
                .headSha(head())
                .worktreeSha(worktreeSha())
                .currency(ReviewCurrency.AFTER_LAST_PUSH)
                .branchPushedAt(null)
                .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of()))
                .baselineRows(List.of())
                .baseResultSource(base)
                .baseHead(head())
                .headContainsBaseHead(false)
                .operatorPaths(List.of())
                .realizedFootprint(RealizedFootprint.resolved(List.of()))
                .askingVariantLeavesMergeToOperator(false)
                .evaluatedAt(instant())
                .lastEvaluatedAt(null);
    }

    private static ReviewParticipationRecord participation(String bot, String author, String head, int prNumber) {
        return ReviewParticipationRecord.builder()
                .formatVersion(ReviewParticipationRecord.FORMAT_VERSION)
                .prNumber(prNumber)
                .round(1)
                .botKind(bot)
                .state(State.PARTICIPATED)
                .rosterClass(RosterClass.REQUIRED)
                .rosterProvenance(RosterProvenance.ANSWERED)
                .headAtObservation(head)
                .coveredCommitSha(head)
                .shaSource(ShaSource.STRUCTURED)
                .reviewerLogin(author)
                .evidence(null)
                .refusal(null)
                .observedAt(instant())
                .build();
    }

    @Nested
    @DisplayName("passing outcomes")
    class Passing {

        @Test
        @DisplayName("a clean barrier passes with the vacuous review state")
        void cleanBarrierPasses() {
            var outcome = BarrierEvaluator.evaluate(input().build());

            assertAll("Passing barrier",
                    () -> assertEquals(Kind.PASS, outcome.kind(), "the barrier should pass"),
                    () -> assertTrue(outcome.satisfied(), "the pass outcome is satisfied"),
                    () -> assertEquals(ReviewState.Kind.VACUOUS, outcome.reviewState().kind(),
                            "the answered empty roster is vacuous"),
                    () -> assertTrue(outcome.retryCounter().isEmpty(), "a pass is not counted"),
                    () -> assertTrue(outcome.gapCause().isEmpty(), "a pass records no gap cause"));
        }

        @Test
        @DisplayName("the asking variant turns a pass into pass_hand_back")
        void askingVariantHandsBack() {
            var outcome = BarrierEvaluator.evaluate(input().askingVariantLeavesMergeToOperator(true).build());

            assertAll("Asking variant",
                    () -> assertEquals(Kind.PASS_HAND_BACK, outcome.kind(), "the barrier should hand back"),
                    () -> assertEquals(HandBackReason.ASKING_VARIANT, outcome.handBackReason(),
                            "the reason names the asking variant"),
                    () -> assertEquals(Optional.of("merge_by_operator"), outcome.gapCause(),
                            "the gap cause names merge_by_operator"));
        }

        @Test
        @DisplayName("a realized footprint touching an operator path hands back")
        void operatorPathHandsBack() {
            var matched = "pm-core/secret/" + Generators.letterStrings(3, 8).next() + ".java";
            var outcome = BarrierEvaluator.evaluate(input()
                    .operatorPaths(List.of("pm-core/secret/**"))
                    .realizedFootprint(RealizedFootprint.resolved(List.of(matched))).build());

            assertAll("Operator path",
                    () -> assertEquals(Kind.PASS_HAND_BACK, outcome.kind(), "the barrier should hand back"),
                    () -> assertEquals(HandBackReason.OPERATOR_PATH, outcome.handBackReason(),
                            "the reason names the operator path"),
                    () -> assertEquals(List.of(new BarrierOutcome.OperatorPathMatch(matched, "pm-core/secret/**")),
                            outcome.operatorPathsMatched(), "the matched path is listed with its glob"),
                    () -> assertEquals(Optional.of("operator_path"), outcome.gapCause(),
                            "the gap cause names the operator path"));
        }

        @Test
        @DisplayName("a double-star operator glob matches direct and nested children")
        void operatorPathDoubleStarMatchesBothDepths() {
            var direct = "src/Writer.java";
            var nested = "src/sub/Writer.java";
            var other = "src/sub/Reader.java";
            var outcome = BarrierEvaluator.evaluate(input()
                    .operatorPaths(List.of("src/**/Writer.java"))
                    .realizedFootprint(RealizedFootprint.resolved(List.of(direct, nested, other))).build());

            assertAll("Operator double star",
                    () -> assertEquals(Kind.PASS_HAND_BACK, outcome.kind(), "the barrier should hand back"),
                    () -> assertEquals(List.of(
                                    new BarrierOutcome.OperatorPathMatch(direct, "src/**/Writer.java"),
                                    new BarrierOutcome.OperatorPathMatch(nested, "src/**/Writer.java")),
                            outcome.operatorPathsMatched(), "both the direct and the nested child match"));
        }

        @Test
        @DisplayName("a directory operator path matches its children and a shared prefix does not")
        void directoryOperatorPath() {
            var child = "pm-core/secret/" + Generators.letterStrings(3, 8).next() + ".java";
            var cousin = "pm-core/secretary/" + Generators.letterStrings(3, 8).next() + ".java";

            var plain = BarrierEvaluator.evaluate(input().operatorPaths(List.of("pm-core/secret"))
                    .realizedFootprint(RealizedFootprint.resolved(List.of(child))).build());
            var slashed = BarrierEvaluator.evaluate(input().operatorPaths(List.of("pm-core/secret/"))
                    .realizedFootprint(RealizedFootprint.resolved(List.of(child))).build());
            var cousinOnly = BarrierEvaluator.evaluate(input().operatorPaths(List.of("pm-core/secret"))
                    .realizedFootprint(RealizedFootprint.resolved(List.of(cousin))).build());

            assertAll("Directory operator path",
                    () -> assertEquals(Kind.PASS_HAND_BACK, plain.kind(), "the directory matches its child"),
                    () -> assertEquals(List.of(new BarrierOutcome.OperatorPathMatch(child, "pm-core/secret")),
                            plain.operatorPathsMatched(), "the matched pair names both paths"),
                    () -> assertEquals(Kind.PASS_HAND_BACK, slashed.kind(),
                            "the trailing slash names the same directory"),
                    () -> assertEquals(Kind.PASS, cousinOnly.kind(),
                            "a path sharing only a prefix does not match"));
        }

        @Test
        @DisplayName("the glob translator covers star, question, class, escape and double star")
        void operatorPathGlobTranslator() {
            assertAll("Glob forms",
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("src/A.java", "src/*.java"),
                            "a star matches within its segment"),
                    () -> assertFalse(BarrierEvaluator.matchesGitPathspecGlob("src/sub/A.java", "src/*.java"),
                            "a star crosses no slash"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("src/Ab.java", "src/A?.java"),
                            "a question mark matches one character"),
                    () -> assertFalse(BarrierEvaluator.matchesGitPathspecGlob("src/Abc.java", "src/A?.java"),
                            "a question mark matches no second character"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("src/A.java", "src/[AB].java"),
                            "a bracket class matches one of its characters"),
                    () -> assertFalse(BarrierEvaluator.matchesGitPathspecGlob("src/C.java", "src/[AB].java"),
                            "a bracket class rejects a character outside it"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("a?b", "a\\?b"),
                            "an escaped character matches itself"),
                    () -> assertFalse(BarrierEvaluator.matchesGitPathspecGlob("axb", "a\\?b"),
                            "an escaped question mark matches no other character"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("src/A.java", "src/**"),
                            "a trailing double star matches every descendant"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("a/b/Writer.java", "**/Writer.java"),
                            "a leading double star matches every depth"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("src/Writer.java", "src/**/Writer.java"),
                            "a middle double star matches the direct child"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("src/sub/Writer.java",
                            "src/**/Writer.java"), "a middle double star matches a nested child"),
                    () -> assertTrue(BarrierEvaluator.matchesGitPathspecGlob("a/b/secret", "secret"),
                            "a slash-less name matches a segment at any depth"));
        }

        @Test
        @DisplayName("an unmeasured realized footprint counts as an operator-path match")
        void unresolvableFootprintHandsBack() {
            var outcome = BarrierEvaluator.evaluate(input()
                    .operatorPaths(List.of("pm-core/**"))
                    .realizedFootprint(RealizedFootprint.unresolvable()).build());

            assertAll("Unmeasured footprint",
                    () -> assertEquals(Kind.PASS_HAND_BACK, outcome.kind(), "the barrier should hand back"),
                    () -> assertEquals(HandBackReason.FOOTPRINT_UNMEASURED, outcome.handBackReason(),
                            "the reason names the unmeasured footprint"),
                    () -> assertEquals(Optional.of("operator_path"), outcome.gapCause(),
                            "the gap cause is operator_path"));
        }
    }

    @Nested
    @DisplayName("predicate failures and waivers")
    class Predicates {

        @Test
        @DisplayName("an unhandled finding fails the barrier as findings_untriaged")
        void unhandledFindingFails() {
            var finding = untriagedFinding();
            var outcome = BarrierEvaluator.evaluate(input()
                    .findingsRead(new EvaluatedFindings(List.of(finding))).build());

            assertAll("Findings untriaged",
                    () -> assertEquals(Kind.FINDINGS_UNTRIAGED, outcome.kind(),
                            "the barrier should fail on untriaged findings"),
                    () -> assertFalse(outcome.satisfied(), "the outcome is not satisfied"),
                    () -> assertEquals(finding.findingId(), outcome.unhandledFindings().getFirst().findingId(),
                            "the fact names the finding id"));
        }

        @Test
        @DisplayName("a findings waiver admits the finding and records its consumption")
        void findingsWaiverConsumed() {
            var finding = untriagedFinding();
            var id = waiverId();
            var head = head();
            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head)
                    .findingsRead(new EvaluatedFindings(List.of(finding)))
                    .waiverLines(List.of(met(id, "findings:review"))).build());

            assertAll("Findings waiver",
                    () -> assertEquals(Kind.PASS, outcome.kind(), "the waiver should admit the finding"),
                    () -> assertEquals(1, outcome.consumptions().size(),
                            "the waiver should record one consumption"),
                    () -> assertEquals(id, outcome.consumptions().getFirst().waiverId(),
                            "the consumption names the waiver"),
                    () -> assertEquals(List.of(finding.findingId()), outcome.consumptions().getFirst().covered(),
                            "the consumption names the covered finding"));
        }

        @Test
        @DisplayName("a required bot without evidence fails as evidence_missing")
        void missingEvidenceFails() {
            var bot = botKind();
            var author = login();
            var outcome = BarrierEvaluator.evaluate(input()
                    .required(new RequiredRoster(List.of(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED)),
                            RosterProvenance.ANSWERED)).build());

            assertAll("Evidence missing",
                    () -> assertEquals(Kind.EVIDENCE_MISSING, outcome.kind(),
                            "the barrier should fail on missing evidence"),
                    () -> assertFalse(outcome.satisfied(), "missing evidence is never satisfied"),
                    () -> assertEquals(bot, outcome.missingBots().getFirst().botKind(),
                            "the missing bot is listed"));
        }

        @Test
        @DisplayName("one general review waiver admits two missing bots in one consumption")
        void generalReviewWaiverOneConsumption() {
            var first = botKind();
            var second = botKind() + "x";
            var author = login();
            var id = waiverId();
            var head = head();
            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head)
                    .required(new RequiredRoster(List.of(
                                    new RequiredBot(first, author, ReviewedShaCarrier.STRUCTURED),
                                    new RequiredBot(second, author, ReviewedShaCarrier.STRUCTURED)),
                            RosterProvenance.ANSWERED))
                    .waiverLines(List.of(met(id, "review_evidence"))).build());

            assertAll("General review waiver",
                    () -> assertEquals(Kind.PASS, outcome.kind(), "the review waiver admits both bots"),
                    () -> assertEquals(1, outcome.consumptions().size(),
                            "the evaluation records one consumption per waiver"),
                    () -> assertEquals(Set.of(first, second), Set.copyOf(outcome.consumptions().getFirst().covered()),
                            "the consumption covers both bots"),
                    () -> assertEquals(ReviewState.Kind.UNREVIEWED_BY_WAIVER, outcome.reviewState().kind(),
                            "the merge is marked unreviewed"));
        }

        @Test
        @DisplayName("a review waiver admits a missing bot and marks the merge unreviewed")
        void reviewWaiverAdmitsMissingBot() {
            var bot = botKind();
            var author = login();
            var id = waiverId();
            var head = head();
            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head)
                    .required(new RequiredRoster(List.of(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED)),
                            RosterProvenance.ANSWERED))
                    .waiverLines(List.of(met(id, "review_evidence:" + bot))).build());

            assertAll("Review waiver",
                    () -> assertEquals(Kind.PASS, outcome.kind(), "the review waiver should admit the bot"),
                    () -> assertEquals(ReviewState.Kind.UNREVIEWED_BY_WAIVER, outcome.reviewState().kind(),
                            "the merge should be marked unreviewed"),
                    () -> assertEquals(id, outcome.reviewState().waiverId(),
                            "the review state names the waiver"),
                    () -> assertEquals(head, outcome.reviewState().uncoveredCommitSha(),
                            "the review state names the uncovered commit"),
                    () -> assertEquals(1, outcome.consumptions().size(),
                            "the review waiver records a consumption"));
        }

        @Test
        @DisplayName("an analysis_gate waiver does not admit missing review evidence")
        void analysisGateWaiverDoesNotAdmitEvidenceMissing() {
            var bot = botKind();
            var author = login();
            var provider = "p" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
            var outcome = BarrierEvaluator.evaluate(input()
                    .required(new RequiredRoster(List.of(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED)),
                            RosterProvenance.ANSWERED))
                    .waiverLines(List.of(met(waiverId(), "analysis_gate:" + provider))).build());

            assertAll("Analysis gate waiver",
                    () -> assertEquals(Kind.EVIDENCE_MISSING, outcome.kind(),
                            "the analysis waiver never admits missing review evidence"),
                    () -> assertEquals(bot, outcome.missingBots().getFirst().botKind(),
                            "the missing bot is still listed"));
        }

        @Test
        @DisplayName("an unestablished roster fails until a review waiver admits it")
        void unestablishedRosterFails() {
            var input = input().required(new RequiredRoster(List.of(), RosterProvenance.NEVER_ASKED));
            var failing = BarrierEvaluator.evaluate(input.build());
            var waived = BarrierEvaluator.evaluate(input.waiverLines(List.of(met(waiverId(), "review_evidence"))).build());

            assertAll("Unestablished roster",
                    () -> assertEquals(Kind.EVIDENCE_MISSING, failing.kind(),
                            "an unanswered roster fails the barrier"),
                    () -> assertEquals("unestablished", failing.reason(), "the reason names the roster"),
                    () -> assertEquals(Kind.PASS, waived.kind(), "a review waiver admits the roster"),
                    () -> assertEquals(ReviewState.Kind.UNREVIEWED_BY_WAIVER, waived.reviewState().kind(),
                            "the waived merge is marked unreviewed"));
        }

        @Test
        @DisplayName("a satisfied bot roster passes as reviewed")
        void reviewedRosterPasses() {
            var bot = botKind();
            var author = login();
            var head = head();
            var pr = prNumber();
            var outcome = BarrierEvaluator.evaluate(input()
                    .prNumber(pr)
                    .headSha(head)
                    .required(new RequiredRoster(List.of(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED)),
                            RosterProvenance.ANSWERED))
                    .participationRecords(List.of(participation(bot, author, head, pr))).build());

            assertAll("Reviewed roster",
                    () -> assertEquals(Kind.PASS, outcome.kind(), "the barrier should pass"),
                    () -> assertEquals(ReviewState.Kind.REVIEWED, outcome.reviewState().kind(),
                            "the satisfied roster is reviewed"));
        }

        @Test
        @DisplayName("a qualifying record of another pull request satisfies no required bot")
        void otherPullRequestRecordIgnored() {
            var bot = botKind();
            var author = login();
            var head = head();
            var pr = prNumber();
            var otherPr = pr + 1;
            var outcome = BarrierEvaluator.evaluate(input()
                    .prNumber(pr)
                    .headSha(head)
                    .required(new RequiredRoster(List.of(new RequiredBot(bot, author, ReviewedShaCarrier.STRUCTURED)),
                            RosterProvenance.ANSWERED))
                    .participationRecords(List.of(participation(bot, author, head, otherPr))).build());

            assertAll("Other pull request",
                    () -> assertEquals(Kind.EVIDENCE_MISSING, outcome.kind(),
                            "the other pull request's record does not satisfy Predicate 2"),
                    () -> assertEquals(bot, outcome.missingBots().getFirst().botKind(),
                            "the required bot is missing"));
        }
    }

    @Nested
    @DisplayName("CI and baseline outcomes")
    class CiAndBaseline {

        @Test
        @DisplayName("a red required check without a baseline row fails as ci_failed")
        void redRequiredCheckFails() {
            var check = checkName();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint())).build();
            var outcome = BarrierEvaluator.evaluate(input()
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red))).build());

            assertAll("Red required check",
                    () -> assertEquals(Kind.CI_FAILED, outcome.kind(), "the barrier should fail on the red check"),
                    () -> assertFalse(outcome.satisfied(), "a red required check is never satisfied"),
                    () -> assertEquals(List.of(check), outcome.failedChecks(),
                            "the failing check is listed"));
        }

        @Test
        @DisplayName("two baseline rows whose union covers a red check clear it on the base")
        void baselineRowsUnionCoverCheck() {
            var check = checkName();
            var head = head();
            var baseHead = head();
            var worktree = worktreeSha();
            var first = fingerprint();
            var second = fingerprintOtherThan(first);
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(first, second)).build();
            BaseResultSource source = EasyMock.createMock(BaseResultSource.class);
            expect(source.read(check, baseHead)).andReturn(Optional.of(BaseResultSource.Result.passed(check, baseHead)));
            replay(source);

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree).baseHead(baseHead).baseResultSource(source)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(first)),
                            new BaselineRow(check, worktree, Set.of(second)))).build());

            assertEquals(Kind.BASELINE_CLEARED, outcome.kind(),
                    "the union of baseline rows covers the red check");
            verify(source);
        }

        @Test
        @DisplayName("a baseline row bound to the head commit rather than the worktree digest does not cover")
        void baselineRowBoundToCommitShaDoesNotCover() {
            var check = checkName();
            var head = head();
            var worktree = worktreeSha();
            var fingerprint = fingerprint();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint)).build();

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, head, Set.of(fingerprint)))).build());

            assertEquals(Kind.CI_FAILED, outcome.kind(),
                    "a baseline row bound to the commit SHA does not cover");
        }

        @Test
        @DisplayName("a red non-required check does not fail the barrier")
        void redOptionalCheckIgnored() {
            var check = checkName();
            var red = CheckRun.builder().name(check).required(false).green(false)
                    .failureFingerprints(Set.of(fingerprint())).build();
            var outcome = BarrierEvaluator.evaluate(input()
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red))).build());

            assertEquals(Kind.PASS, outcome.kind(), "a non-required red check should not block");
        }

        @Test
        @DisplayName("a ci_check waiver admits the red check with a consumption")
        void ciCheckWaiverAdmitsRedCheck() {
            var check = checkName();
            var head = head();
            var id = waiverId();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint())).build();
            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .waiverLines(List.of(met(id, "ci_check:" + check))).build());

            assertAll("CI check waiver",
                    () -> assertEquals(Kind.PASS, outcome.kind(), "the waiver should admit the red check"),
                    () -> assertEquals(1, outcome.consumptions().size(),
                            "the waiver records one consumption"),
                    () -> assertEquals(List.of(check), outcome.consumptions().getFirst().covered(),
                            "the consumption names the check"));
        }

        @Test
        @DisplayName("a covered red that is green at the base head is baseline_cleared")
        void coveredRedClearsOnBase() {
            var check = checkName();
            var head = head();
            var baseHead = head();
            var worktree = worktreeSha();
            var fingerprint = fingerprint();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint)).build();
            BaseResultSource source = EasyMock.createMock(BaseResultSource.class);
            expect(source.read(check, baseHead)).andReturn(Optional.of(BaseResultSource.Result.passed(check, baseHead)));
            replay(source);

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree).baseHead(baseHead).baseResultSource(source)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(fingerprint))))
                    .headContainsBaseHead(false).build());

            assertAll("Baseline cleared",
                    () -> assertEquals(Kind.BASELINE_CLEARED, outcome.kind(), "the outcome should be baseline_cleared"),
                    () -> assertFalse(outcome.satisfied(), "baseline_cleared is never a pass"),
                    () -> assertEquals(baseHead, outcome.baseCommit(), "the facts name the base commit read"),
                    () -> assertEquals(List.of(check), outcome.failedChecks(), "the checks are listed"),
                    () -> assertEquals(Optional.of(RetryCounters.RetryRule.MERGE_BARRIER_INDETERMINATE),
                            outcome.retryCounter(), "baseline_cleared is counted as indeterminate"));
            verify(source);
        }

        @Test
        @DisplayName("an earlier waiver consumption survives a baseline_red_required outcome")
        void consumptionsSurviveBaselineRedRequired() {
            var finding = untriagedFinding();
            var id = waiverId();
            var check = checkName();
            var head = head();
            var baseHead = head();
            var worktree = worktreeSha();
            var fingerprint = fingerprint();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint)).build();
            BaseResultSource source = EasyMock.createMock(BaseResultSource.class);
            expect(source.read(check, baseHead)).andReturn(Optional.of(new BaseResultSource.Result(check, baseHead,
                    false, List.of())));
            replay(source);

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree).baseHead(baseHead).baseResultSource(source)
                    .findingsRead(new EvaluatedFindings(List.of(finding)))
                    .waiverLines(List.of(met(id, "findings:review")))
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(fingerprint)))).build());

            assertAll("Baseline red consumption",
                    () -> assertEquals(Kind.BASELINE_RED_REQUIRED, outcome.kind(),
                            "the outcome should be baseline_red_required"),
                    () -> assertEquals(1, outcome.consumptions().size(),
                            "the findings waiver consumption is kept"),
                    () -> assertEquals(List.of(finding.findingId()), outcome.consumptions().getFirst().covered(),
                            "the consumption names the waived finding"));
            verify(source);
        }

        @Test
        @DisplayName("an earlier waiver consumption survives a baseline_cleared outcome")
        void consumptionsSurviveBaselineCleared() {
            var finding = untriagedFinding();
            var id = waiverId();
            var check = checkName();
            var head = head();
            var baseHead = head();
            var worktree = worktreeSha();
            var fingerprint = fingerprint();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint)).build();
            BaseResultSource source = EasyMock.createMock(BaseResultSource.class);
            expect(source.read(check, baseHead)).andReturn(Optional.of(BaseResultSource.Result.passed(check, baseHead)));
            replay(source);

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree).baseHead(baseHead).baseResultSource(source)
                    .findingsRead(new EvaluatedFindings(List.of(finding)))
                    .waiverLines(List.of(met(id, "findings:review")))
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(fingerprint)))).build());

            assertAll("Baseline cleared consumption",
                    () -> assertEquals(Kind.BASELINE_CLEARED, outcome.kind(),
                            "the outcome should be baseline_cleared"),
                    () -> assertEquals(1, outcome.consumptions().size(),
                            "the findings waiver consumption is kept"),
                    () -> assertEquals(List.of(finding.findingId()), outcome.consumptions().getFirst().covered(),
                            "the consumption names the waived finding"));
            verify(source);
        }

        @Test
        @DisplayName("a covered red still red on the base is baseline_red_required")
        void coveredRedStillRedOnBase() {
            var check = checkName();
            var head = head();
            var baseHead = head();
            var worktree = worktreeSha();
            var fingerprint = fingerprint();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint)).build();
            BaseResultSource source = EasyMock.createMock(BaseResultSource.class);
            expect(source.read(check, baseHead)).andReturn(Optional.of(new BaseResultSource.Result(check, baseHead,
                    false, List.of())));
            replay(source);

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree).baseHead(baseHead).baseResultSource(source)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(fingerprint)))).build());

            assertAll("Baseline red required",
                    () -> assertEquals(Kind.BASELINE_RED_REQUIRED, outcome.kind(),
                            "the outcome should be baseline_red_required"),
                    () -> assertFalse(outcome.satisfied(), "baseline_red_required is never satisfied"),
                    () -> assertEquals(baseHead, outcome.baseCommit(), "the facts name the base commit read"),
                    () -> assertEquals(List.of(check), outcome.failedChecks(), "the checks are listed"),
                    () -> assertEquals(Optional.of("baseline_red"), outcome.gapCause(),
                            "the gap cause names baseline_red"));
            verify(source);
        }

        @Test
        @DisplayName("a covered red with no base result is baseline_red_required")
        void coveredRedAbsentOnBase() {
            var check = checkName();
            var head = head();
            var baseHead = head();
            var worktree = worktreeSha();
            var fingerprint = fingerprint();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint)).build();
            BaseResultSource source = EasyMock.createMock(BaseResultSource.class);
            expect(source.read(check, baseHead)).andReturn(Optional.empty());
            replay(source);

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree).baseHead(baseHead).baseResultSource(source)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(fingerprint)))).build());

            assertAll("Absent base result",
                    () -> assertEquals(Kind.BASELINE_RED_REQUIRED, outcome.kind(),
                            "an absent base result leaves baseline_red_required"),
                    () -> assertFalse(outcome.satisfied(), "an absent base result is never satisfied"));
            verify(source);
        }

        @Test
        @DisplayName("a red green at a base head HEAD contains fails as ci_failed")
        void grantedBaseGreenContainedFails() {
            var check = checkName();
            var head = head();
            var baseHead = head();
            var worktree = worktreeSha();
            var fingerprint = fingerprint();
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprint)).build();
            BaseResultSource source = EasyMock.createMock(BaseResultSource.class);
            expect(source.read(check, baseHead)).andReturn(Optional.of(BaseResultSource.Result.passed(check, baseHead)));
            replay(source);

            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head).worktreeSha(worktree).baseHead(baseHead).baseResultSource(source)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(fingerprint))))
                    .headContainsBaseHead(true).build());

            assertAll("Base head contained",
                    () -> assertEquals(Kind.CI_FAILED, outcome.kind(), "the red is not the base's"),
                    () -> assertEquals(List.of(check), outcome.failedChecks(), "the failing check is listed"));
            verify(source);
        }

        @Test
        @DisplayName("a second red check beside a covered one ends ci_failed")
        void secondUncoveredRedCheckFails() {
            var coveredName = checkName();
            var uncoveredName = checkName() + "x";
            var head = head();
            var worktree = worktreeSha();
            var coveredFingerprint = fingerprint();
            var uncoveredFingerprint = fingerprintOtherThan(coveredFingerprint);
            var covered = CheckRun.builder().name(coveredName).required(true).green(false)
                    .failureFingerprints(Set.of(coveredFingerprint)).build();
            var uncovered = CheckRun.builder().name(uncoveredName).required(true).green(false)
                    .failureFingerprints(Set.of(uncoveredFingerprint)).build();

            var outcome = BarrierEvaluator.evaluate(input().headSha(head).worktreeSha(worktree)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(covered, uncovered)))
                    .baselineRows(List.of(new BaselineRow(coveredName, worktree, Set.of(coveredFingerprint)))).build());

            assertAll("Second red check",
                    () -> assertEquals(Kind.CI_FAILED, outcome.kind(), "the uncovered red check fails"),
                    () -> assertTrue(outcome.failedChecks().contains(uncoveredName),
                            "the uncovered check is listed"),
                    () -> assertFalse(outcome.failedChecks().contains(coveredName),
                            "the covered check is not the failure"));
        }

        @Test
        @DisplayName("a fingerprint the base does not show ends ci_failed")
        void uncoveredFingerprintFails() {
            var check = checkName();
            var head = head();
            var worktree = worktreeSha();
            var fingerprintA = fingerprint();
            var fingerprintB = fingerprintOtherThan(fingerprintA);
            var red = CheckRun.builder().name(check).required(true).green(false)
                    .failureFingerprints(Set.of(fingerprintA, fingerprintB)).build();

            var outcome = BarrierEvaluator.evaluate(input().headSha(head).worktreeSha(worktree)
                    .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of(red)))
                    .baselineRows(List.of(new BaselineRow(check, worktree, Set.of(fingerprintA)))).build());

            assertAll("Uncovered fingerprint",
                    () -> assertEquals(Kind.CI_FAILED, outcome.kind(), "an uncovered fingerprint fails"),
                    () -> assertEquals(List.of(check), outcome.failedChecks(), "the failing check is listed"));
        }

        @Test
        @DisplayName("a check read without completeness never counts as green")
        void incompleteCheckReadIsIndeterminate() {
            var check = checkName();
            var green = CheckRun.builder().name(check).required(true).green(true)
                    .failureFingerprints(Set.of()).build();
            var missing = BarrierEvaluator.evaluate(input()
                    .ciRead(new CiRead(null, List.of(green))).build());
            var incomplete = BarrierEvaluator.evaluate(input()
                    .ciRead(new CiRead(CiCompleteness.INCOMPLETE, List.of(green))).build());

            assertAll("Incomplete check read",
                    () -> assertEquals(Kind.INDETERMINATE, missing.kind(), "a missing completeness is indeterminate"),
                    () -> assertEquals(Kind.INDETERMINATE, incomplete.kind(), "an incomplete read is indeterminate"),
                    () -> assertEquals(List.of(RetryCounters.RetryRule.MERGE_BARRIER_INDETERMINATE),
                            List.of(missing.retryCounter().orElseThrow()),
                            "the indeterminate read is counted"));
        }
    }

    @Nested
    @DisplayName("the indeterminate store")
    class Indeterminate {

        @Test
        @DisplayName("an unevaluable findings store is indeterminate and counted")
        void indeterminateStoreCounted() {
            var reason = "ledger " + CoreGenerators.lowerCaseWords(3, 10).next();
            var outcome = BarrierEvaluator.evaluate(input()
                    .findingsRead(new IndeterminateFindings(reason)).build());

            assertAll("Indeterminate store",
                    () -> assertEquals(Kind.INDETERMINATE, outcome.kind(), "the barrier should be indeterminate"),
                    () -> assertFalse(outcome.satisfied(), "indeterminate is never a pass"),
                    () -> assertTrue(outcome.reason().contains(reason),
                            "the reason names the store failure"),
                    () -> assertEquals(Optional.of(RetryCounters.RetryRule.MERGE_BARRIER_INDETERMINATE),
                            outcome.retryCounter(), "the indeterminate outcome is counted"),
                    () -> assertEquals(EnumSet.allOf(Resolution.class), outcome.resolutionCounts().keySet(),
                            "the findings figures are carried on indeterminate"));
        }

        @Test
        @DisplayName("waiver consumptions and findings figures survive an incomplete CI read")
        void consumptionsSurviveIndeterminateCi() {
            var finding = untriagedFinding();
            var id = waiverId();
            var head = head();
            var outcome = BarrierEvaluator.evaluate(input()
                    .headSha(head)
                    .findingsRead(new EvaluatedFindings(List.of(finding)))
                    .waiverLines(List.of(met(id, "findings:review")))
                    .ciRead(new CiRead(null, List.of())).build());

            assertAll("Indeterminate CI figures",
                    () -> assertEquals(Kind.INDETERMINATE, outcome.kind(), "the incomplete read is indeterminate"),
                    () -> assertEquals(1, outcome.consumptions().size(),
                            "the earlier findings waiver consumption is kept"),
                    () -> assertEquals(1, outcome.consumptions().getFirst().covered().size(),
                            "the consumption names the waived finding"),
                    () -> assertEquals(EnumSet.allOf(Resolution.class), outcome.resolutionCounts().keySet(),
                            "the resolution figures are carried through"));
        }

        @Test
        @DisplayName("a late ACCEPT finding and its figure are carried on a passing outcome")
        void lateAcceptCarriedOnPass() {
            var base = CoreGenerators.findings().next();
            var lastEvaluation = instant();
            var accepted = base.toBuilder().source(FindingSourceKind.SELF_REVIEW).findingType(null)
                    .provider(null).security(null).submittedSeverity(null).blocking(false)
                    .status(FindingStatus.RESOLVED).disposition(Disposition.ACCEPT).suppressReason(null)
                    .resolution(Resolution.ACCEPTED).createdAt(lastEvaluation.plusSeconds(30))
                    .updatedAt(lastEvaluation.plusSeconds(30)).build();
            var outcome = BarrierEvaluator.evaluate(input()
                    .findingsRead(new EvaluatedFindings(List.of(accepted)))
                    .evaluatedAt(lastEvaluation.plusSeconds(120)).lastEvaluatedAt(lastEvaluation).build());

            assertAll("Late accept figure",
                    () -> assertEquals(Kind.PASS, outcome.kind(), "the barrier should pass"),
                    () -> assertEquals(1, outcome.lateAccepts().size(), "the late accept is carried"),
                    () -> assertEquals(accepted.findingId(), outcome.lateAccepts().getFirst().findingId(),
                            "the carried figure names the finding"),
                    () -> assertEquals(1, outcome.resolutionCounts().get(Resolution.ACCEPTED),
                            "the resolution figure counts the accept"));
        }
    }
}
