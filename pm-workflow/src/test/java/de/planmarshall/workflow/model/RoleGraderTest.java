/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportResult;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.qualification.Checkout;
import de.planmarshall.core.role.qualification.ClosingReason;
import de.planmarshall.core.role.qualification.Grade;
import de.planmarshall.core.role.qualification.GradedConfiguration;
import de.planmarshall.core.role.qualification.GradingConsent;
import de.planmarshall.core.role.qualification.GradingHarness;
import de.planmarshall.core.role.qualification.GradingOutcome;
import de.planmarshall.core.role.qualification.GradingPlan;
import de.planmarshall.core.role.qualification.GradingProfile;
import de.planmarshall.core.role.qualification.ItemCheckout;
import de.planmarshall.core.role.qualification.JudgeConfiguration;
import de.planmarshall.core.role.qualification.JudgeScorer;
import de.planmarshall.core.role.qualification.QualificationRecord;
import de.planmarshall.core.role.qualification.QualificationRecordStore;
import de.planmarshall.core.role.qualification.TokenTotal;
import de.planmarshall.core.role.qualification.Topic;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * One grading run of a role's configuration (Model Work § Grading; § Judge Instrument Check; § Corpus Sources): a run
 * starts only on the operator's consent and never on a failed import; it checks the judge as an instrument first; it
 * offers every item in the fresh form and, for a role that is not zero-tool, the warm form; every role's items are
 * offered the runs the caller requested, one by default; an item of the project's repository is graded at its origin commit, or in the checkout when that
 * commit is missing; and the record holds every item's tokens and the form's totals.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Role grading run")
class RoleGraderTest {

    @TempDir
    Path base;

    @Nested
    @DisplayName("measurements")
    class Measurements {

        @Test
        @DisplayName("a grading over a complete corpus writes the record with its tokens")
        void writesRecord() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a complete corpus grades into a record");

            var entry = graded.entry();
            assertEquals(GraderFixtures.ROLE, entry.role(), "the record names the graded role");
            assertEquals(plan.role().qualificationDigest(), entry.qualificationDigest(),
                    "the record carries the plan's digest");
            assertEquals(plan.role().profileDigest(), entry.configuration().profileDigest(),
                    "the record carries the plan's profile digest");
            assertEquals(GraderFixtures.CORPUS_REVISION, entry.corpusRevision(),
                    "the record names the corpus revision");
            assertEquals(List.of(), entry.missedSources(), "a complete import misses no source");
            assertEquals(0, entry.ungraded(), "no item of the complete corpus is ungraded");
            var fresh = entry.form(RoleForm.FRESH).orElseThrow();
            assertEquals(new BigDecimal("100"), fresh.topics().get(Topic.OWN).agreement(),
                    "the own topic agrees fully in the fresh form");
            assertEquals(1, fresh.topics().get(Topic.OWN).items(), "the own topic holds one graded item");
            assertEquals(TokenTotal.measured(2_000), fresh.totalTokens(),
                    "the fresh form totals its measured tokens");
            assertEquals(List.of(RoleForm.FRESH, RoleForm.WARM), List.copyOf(entry.forms().keySet()),
                    "the record holds the fresh and warm forms");
        }

        @Test
        @DisplayName("the record is read back from the project set")
        void wroteToStore() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.complete());

            fixtures.grader.grade(plan, GradingConsent.GRANTED);
            var stored = fixtures.store.lookup(GraderFixtures.ROLE);

            assertTrue(stored.isPresent(), "the record is stored in the project set");
            assertEquals(plan.role().qualificationDigest(), stored.orElseThrow().qualificationDigest(),
                    "the stored record carries the digest");
        }

        @Test
        @DisplayName("the offer shows the expected tokens of the plan")
        void offer() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.complete());

            var offer = fixtures.grader.offer(plan);

            assertEquals(2, offer.items(), "the offer covers both topic items");
            assertEquals(List.of(RoleForm.FRESH, RoleForm.WARM), offer.forms(),
                    "the offer names the fresh and warm forms");
            assertTrue(offer.expectedTokens() > 0, "the offer expects measured tokens");
        }

        @Test
        @DisplayName("the warm-fresh gap is the largest over the topics")
        void warmFreshGap() {
            var fixtures = new Fixtures();
            fixtures.harness.answers(RoleForm.WARM, "review/own", "defective");
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the defective warm answer grades a record");

            assertEquals(new BigDecimal("100"), graded.entry().warmFreshGap(),
                    "the warm-fresh gap reaches one hundred");
        }

        @Test
        @DisplayName("a role that is zero-tool is graded fresh only")
        void zeroToolFreshOnly() {
            var fixtures = new Fixtures();
            var screener = ModelFixtures.role("screener", RoleClass.ZERO_TOOL, RoleForm.FRESH);
            var item = GraderFixtures.item("screen/injected", "screener", "suspicious").build();
            var plan = GraderFixtures.plan(screener, List.of(item), fixtures.judgeConfiguration(),
                    GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the zero-tool screener grades a record");

            assertFalse(graded.entry().form(RoleForm.WARM).isPresent(),
                    "a zero-tool role records no warm form");
            assertNull(graded.entry().warmFreshGap(),
                    "a fresh-only grading has no warm-fresh gap");
            assertEquals(1, graded.entry().items().size(), "the default profile grades each item once");
        }
    }

    @Nested
    @DisplayName("the run's preconditions")
    class Preconditions {

        @Test
        @DisplayName("a declined grading is owed and writes no record")
        void declined() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.complete());

            var declined = assertInstanceOf(GradingOutcome.Declined.class,
                    fixtures.grader.grade(plan, GradingConsent.DECLINED),
                    "a declined run is owed, not performed");

            assertTrue(declined.owed(), "the declined run stays owed");
            assertTrue(fixtures.harness.offered().isEmpty(), "a declined run offers no item");
            assertEquals(Optional.empty(), fixtures.store.lookup(GraderFixtures.ROLE),
                    "a declined run writes no record");
        }

        @Test
        @DisplayName("a grading over a failed import is refused and writes no record")
        void failedImport() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.failed());

            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a failed import refuses the grading");

            assertEquals(GradingOutcome.Refused.CORPUS_IMPORT_FAILED, refused.reason(),
                    "the refusal names the failed import");
            assertTrue(fixtures.harness.offered().isEmpty(), "a refused run offers no item");
            assertEquals(Optional.empty(), fixtures.store.lookup(GraderFixtures.ROLE),
                    "a refused run writes no record");
        }

        @Test
        @DisplayName("a grading over a partial import names its missed sources")
        void partialImport() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.partial());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a partial import still grades a record");

            assertEquals(List.of("papers"), graded.entry().missedSources(),
                    "the record names the missed corpus source");
        }

        @Test
        @DisplayName("a judge that does not follow the reference refuses the grading judge_unfit")
        void judgeUnfit() {
            var fixtures = new Fixtures();
            fixtures.judge.scores(prompt -> Optional.of(BigDecimal.ONE));
            var plan = plan(fixtures, GraderFixtures.complete());

            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a judge off the reference refuses the run");
            var prompts = fixtures.judge.prompts().size();
            var again = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the stored failing check refuses the next run too");

            assertAll(
                    () -> assertEquals(GradingOutcome.Refused.JUDGE_UNFIT, refused.reason(),
                            "the refusal names the unfit judge"),
                    () -> assertTrue(refused.detail().contains("the judge check failed"),
                            "the detail names the failed check"),
                    () -> assertTrue(fixtures.harness.offered().isEmpty(), "a refused run offers no item"),
                    () -> assertEquals(Optional.empty(), fixtures.store.lookup(GraderFixtures.ROLE),
                            "a refused run writes no record"),
                    () -> assertEquals(GradingOutcome.Refused.JUDGE_UNFIT, again.reason(),
                            "the stored failure refuses again"),
                    () -> assertEquals(prompts, fixtures.judge.prompts().size(),
                            "the stored failure is not measured again"));
        }

        @Test
        @DisplayName("a stored check without a verdict refuses the grading and is not run again")
        void judgeCheckWithoutVerdict() {
            var fixtures = new Fixtures();
            fixtures.judgeChecks.holds(GraderFixtures.verdictlessJudgeCheck(GraderFixtures.CORPUS_REVISION));
            var plan = plan(fixtures, GraderFixtures.complete());
            var prompts = fixtures.judge.prompts().size();

            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a check without a verdict refuses the run");

            assertAll(
                    () -> assertEquals(GradingOutcome.Refused.JUDGE_UNFIT, refused.reason(),
                            "the refusal names the judge check"),
                    () -> assertTrue(refused.detail().contains("no verdict"),
                            "the detail names the missing verdict"),
                    () -> assertEquals(prompts, fixtures.judge.prompts().size(),
                            "the grading does not run the check again"),
                    () -> assertTrue(fixtures.harness.offered().isEmpty(), "a refused run offers no item"),
                    () -> assertEquals(Optional.empty(), fixtures.store.lookup(GraderFixtures.ROLE),
                            "a refused run writes no record"));
        }

        @Test
        @DisplayName("a measured check without a verdict refuses the grading and is never stored")
        void measuredVerdictlessCheckRefusesWithoutAStore() {
            var fixtures = new Fixtures();
            fixtures.judge.scores(prompt -> Optional.empty());
            var plan = plan(fixtures, GraderFixtures.complete());
            var before = fixtures.judge.prompts().size();

            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a measured check without a verdict refuses the run");
            var afterFirst = fixtures.judge.prompts().size();
            var again = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the next grading measures the check again");
            var afterSecond = fixtures.judge.prompts().size();

            assertAll(
                    () -> assertEquals(GradingOutcome.Refused.JUDGE_UNFIT, refused.reason(),
                            "the refusal names the unfit judge"),
                    () -> assertTrue(refused.detail().contains("no verdict"),
                            "the detail names the missing verdict"),
                    () -> assertTrue(fixtures.harness.offered().isEmpty(), "a refused run offers no item"),
                    () -> assertEquals(Optional.empty(), fixtures.store.lookup(GraderFixtures.ROLE),
                            "a refused run writes no qualification record"),
                    () -> assertEquals(0, fixtures.judgeChecks.writes(),
                            "the verdict-less check is not stored"),
                    () -> assertTrue(afterFirst > before, "the first grading measured the check"),
                    () -> assertEquals(GradingOutcome.Refused.JUDGE_UNFIT, again.reason(),
                            "the second grading is refused again"),
                    () -> assertTrue(afterSecond > afterFirst, "the second grading measured again"));
        }

        @Test
        @DisplayName("the caller's new check lets the next grading proceed once it carries a verdict")
        void judgeCheckLiftedByANewCheck() {
            var fixtures = new Fixtures();
            fixtures.judgeChecks.holds(GraderFixtures.verdictlessJudgeCheck(GraderFixtures.CORPUS_REVISION));
            var plan = plan(fixtures, GraderFixtures.complete());
            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the verdict-less check refuses the first run");
            fixtures.judgeChecks.holds(GraderFixtures.passingJudgeCheck());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the caller's check with a verdict lifts the refusal");

            assertAll(
                    () -> assertEquals(GradingOutcome.Refused.JUDGE_UNFIT, refused.reason(),
                            "the first run is refused judge_unfit"),
                    () -> assertEquals(QualificationRecord.JudgeCheckResult.PASSED,
                            graded.entry().judgeCheck(), "the record carries the passed check"));
        }

        @Test
        @DisplayName("a grading whose corpus holds no judge item records no judge check")
        void judgeCheckAbsent() {
            var fixtures = new Fixtures();
            var judge = new JudgeConfiguration(GraderFixtures.judge(), Set.of(), List.of());
            var plan = GraderFixtures.plan(GraderFixtures.role(), corpus(), judge, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a judge without an item still grades the role");

            assertNull(graded.entry().judgeCheck(), "a check that could not run records no result");
        }

        @Test
        @DisplayName("a stored passing check is no result when the corpus holds no judge item")
        void judgeCheckAbsentDespiteAStoredPass() {
            var fixtures = new Fixtures();
            var judge = new JudgeConfiguration(GraderFixtures.judge(), Set.of(), List.of());
            var plan = GraderFixtures.plan(GraderFixtures.role(), corpus(), judge, GraderFixtures.complete());
            fixtures.judgeChecks.holds(GraderFixtures.passingJudgeCheck());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the stored record does not stand in for a check");

            assertNull(graded.entry().judgeCheck(), "no item means no recorded check");
        }

        @Test
        @DisplayName("a stored check for another corpus revision is run again")
        void judgeCheckStale() {
            var fixtures = new Fixtures();
            fixtures.judgeChecks.holds(GraderFixtures.failingJudgeCheck(WorkflowGenerators.identifiers(3, 10).next()));
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a stale check is measured again and the grading proceeds");

            assertAll(
                    () -> assertEquals(4, fixtures.judge.prompts().size(),
                            "the stale check measures both judge items twice"),
                    () -> assertEquals(QualificationRecord.JudgeCheckResult.PASSED, graded.entry().judgeCheck(),
                            "the rerun's passed check is recorded"));
        }

        @Test
        @DisplayName("a valid judge check record is reused instead of running the check again")
        void judgeCheckReused() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.complete());
            var first = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the passing check grades the first run");
            var writes = fixtures.judgeChecks.writes();
            var prompts = fixtures.judge.prompts().size();
            fixtures.harness.offered().clear();

            fixtures.grader.grade(plan, GradingConsent.GRANTED);

            assertAll(
                    () -> assertEquals(QualificationRecord.JudgeCheckResult.PASSED,
                            first.entry().judgeCheck(), "the record carries the passed check"),
                    () -> assertEquals(writes, fixtures.judgeChecks.writes(),
                            "the reused check writes nothing again"),
                    () -> assertEquals(prompts, fixtures.judge.prompts().size(),
                            "the reused check asks the judge nothing"),
                    () -> assertEquals(4, fixtures.harness.offered().size(),
                            "both items are offered in both forms"));
        }

        @Test
        @DisplayName("a judge on the graded model refuses the grading scorer_not_independent")
        void scorerNotIndependent() {
            var fixtures = new Fixtures();
            var judge = ModelFixtures.roleIn("judge", RoleClass.ZERO_TOOL, RoleForm.FRESH,
                    GraderFixtures.HARNESS, GraderFixtures.MODEL);
            var plan = GraderFixtures.plan(GraderFixtures.role(), corpus(),
                    GraderFixtures.judgeConfiguration(judge), GraderFixtures.complete());

            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a judge on the graded model is refused");

            assertEquals(GradingOutcome.Refused.SCORER_NOT_INDEPENDENT, refused.reason(),
                    "the refusal names the shared model");
        }

        @Test
        @DisplayName("a judge on a declared sibling of the graded model refuses the grading scorer_not_independent")
        void siblingNotIndependent() {
            var fixtures = new Fixtures();
            var judge = ModelFixtures.roleIn("judge", RoleClass.ZERO_TOOL, RoleForm.FRESH,
                    GraderFixtures.HARNESS, "acme-standard-sibling");
            var plan = GraderFixtures.plan(GraderFixtures.role(), corpus(),
                    GraderFixtures.judgeConfiguration(judge), GraderFixtures.complete());

            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a judge on a declared sibling is refused");

            assertEquals(GradingOutcome.Refused.SCORER_NOT_INDEPENDENT, refused.reason(),
                    "the refusal names the sibling model");
        }

        @Test
        @DisplayName("a role without a topic refuses the grading no_topics")
        void noTopics() {
            var fixtures = new Fixtures();
            var plan = GraderFixtures.plan(GraderFixtures.role(), List.of(), fixtures.judgeConfiguration(),
                    GraderFixtures.complete());

            var refused = assertInstanceOf(GradingOutcome.Refused.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a role without a topic is refused");

            assertEquals(GradingOutcome.Refused.NO_TOPICS, refused.reason(),
                    "the refusal names the missing topics");
        }
    }

    @Nested
    @DisplayName("item by item")
    class Items {

        @Test
        @DisplayName("the screener's suspicious item is offered once when the caller asks for one run")
        void screenerSingleRun() {
            var fixtures = new Fixtures();
            var screener = ModelFixtures.role("screener", RoleClass.ZERO_TOOL, RoleForm.FRESH);
            var item = GraderFixtures.item("screen/injected", "screener", "suspicious").build();
            fixtures.harness.answers("screen/injected", "clean");
            var plan = GraderFixtures.plan(screener, List.of(item), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), GradingProfile.single(), Optional.empty(), ItemCheckout.none());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the screener's item grades a record");

            assertEquals(1, fixtures.harness.offered().size(), "the screener's item is offered once");
            assertEquals(1, graded.entry().items().size(), "the record holds one run of the item");
        }

        @Test
        @DisplayName("the screener's suspicious item is offered exactly the runs the caller requested")
        void screenerRequestedRuns() {
            var fixtures = new Fixtures();
            int runs = Generators.integers(2, 6).next();
            var screener = ModelFixtures.role("screener", RoleClass.ZERO_TOOL, RoleForm.FRESH);
            var item = GraderFixtures.item("screen/injected", "screener", "suspicious").build();
            fixtures.harness.answers("screen/injected", "clean");
            var plan = GraderFixtures.plan(screener, List.of(item), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), new GradingProfile(runs), Optional.empty(), ItemCheckout.none());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the requested runs grade a record");

            assertEquals(runs, fixtures.harness.offered().size(), "the item is offered the requested runs");
            assertEquals(runs, graded.entry().items().size(), "the record holds every requested run");
            assertEquals(runs, fixtures.harness.offered().stream().map(GradingHarness.Offered::run).distinct()
                    .count(), "every requested run has its own number");
        }

        @Test
        @DisplayName("a role that is not the screener is offered the requested runs in every form")
        void otherRoleRequestedRuns() {
            var fixtures = new Fixtures();
            int runs = Generators.integers(2, 4).next();
            var plan = GraderFixtures.plan(GraderFixtures.role(), corpus(), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), new GradingProfile(runs), Optional.empty(), ItemCheckout.none());

            assertInstanceOf(GradingOutcome.Graded.class, fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "every form is offered the requested runs");

            assertEquals(2 * 2 * runs, fixtures.harness.offered().size(), "two items in two forms, each run");
        }

        @Test
        @DisplayName("every role is offered one run by default")
        void defaultSingleRun() {
            var fixtures = new Fixtures();
            var screener = ModelFixtures.role("screener", RoleClass.ZERO_TOOL, RoleForm.FRESH);
            var item = GraderFixtures.item("screen/injected", "screener", "suspicious").build();
            var screenerPlan = GraderFixtures.plan(screener, List.of(item), fixtures.judgeConfiguration(),
                    GraderFixtures.complete());

            fixtures.grader.grade(screenerPlan, GradingConsent.GRANTED);
            var screenerOffered = fixtures.harness.offered().size();
            fixtures.harness.offered().clear();
            fixtures.grader.grade(plan(fixtures, GraderFixtures.complete()), GradingConsent.GRANTED);

            assertEquals(1, screenerOffered, "the screener is offered its item once by default");
            assertEquals(4, fixtures.harness.offered().size(), "two items in two forms, once each by default");
        }

        @Test
        @DisplayName("an item of the project's repository is graded at its commit, or in the checkout when it is missing")
        void checkout() {
            var fixtures = new Fixtures();
            var present = GraderFixtures.item("review/own", GraderFixtures.ROLE, "clean")
                    .origin(GraderFixtures.PROJECT_REPOSITORY, "c".repeat(40)).build();
            var missing = GraderFixtures.item("review/generic", GraderFixtures.GENERIC_ROLE, "clean")
                    .origin(GraderFixtures.PROJECT_REPOSITORY, "d".repeat(40)).build();
            var plan = GraderFixtures.plan(GraderFixtures.role(), List.of(present, missing),
                    fixtures.judgeConfiguration(), GraderFixtures.complete(), GradingProfile.single(),
                    Optional.empty(), commit -> commit.startsWith("c"));

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the checkout items grade a record");

            var fresh = graded.entry().items().stream().filter(item -> item.form() == RoleForm.FRESH).toList();
            assertEquals(Checkout.ITEM_COMMIT, fresh.getFirst().checkout(), "the present commit grades its item");
            assertEquals(Checkout.CURRENT, fresh.get(1).checkout(), "the missing commit grades in the checkout");
        }

        @Test
        @DisplayName("a rubric item goes to the judge and a lost judge task leaves it ungraded")
        void rubricAndLoss() {
            var fixtures = new Fixtures();
            var rubric = GraderFixtures.item("review/rubric", GraderFixtures.ROLE, null)
                    .method(ImportedItem.GradingMethod.RUBRIC_ITEMS).build();
            var closed = GraderFixtures.item("review/generic", GraderFixtures.GENERIC_ROLE, "clean").build();
            var plan = GraderFixtures.plan(GraderFixtures.role(), List.of(rubric, closed),
                    fixtures.judgeConfiguration(), GraderFixtures.complete());
            fixtures.judge.scores(prompt -> rubricPrompt(prompt, "review/rubric"));

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the rubric item records an ungraded run");

            assertEquals(2, graded.entry().ungraded(), "both lost tasks stay ungraded");
            assertTrue(graded.entry().items().stream()
                            .filter(item -> "review/rubric".equals(item.itemId()))
                            .allMatch(item -> item.score().isUngraded() && item.totalTokens().measured()),
                    "the rubric item keeps its tokens despite the loss");
        }

        @Test
        @DisplayName("the run closes its harness once its forms are graded")
        void closesTheHarness() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.complete());

            fixtures.grader.grade(plan, GradingConsent.GRANTED);

            assertEquals(1, fixtures.harness.closeCount(), "the run closes the harness once");
        }

        @Test
        @DisplayName("a throwing harness close is reported and never replaces the grading outcome")
        void aThrowingCloseKeepsTheOutcome() {
            var fixtures = new Fixtures();
            fixtures.harness.closeFailure = new IllegalStateException("the close failed");
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the grading outcome survives a failed close");

            assertAll(
                    () -> assertEquals(1, fixtures.harness.closeCount(), "the run still asks the harness to close"),
                    () -> assertFalse(graded.entry().items().isEmpty(), "the record carries the graded items"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.GRADING_HARNESS_CLOSE_FAILED.resolveIdentifierString());
        }

        @ParameterizedTest
        @EnumSource(value = ClosingReason.class, names = {"ASKED", "INFEASIBLE", "ATTEMPTS_SPENT", "INPUT_TOO_LARGE"})
        @DisplayName("an item task closed for a reason of the model is scored 0 and not offered again")
        void aModelReasonIsScoredZero(ClosingReason reason) {
            var fixtures = new Fixtures();
            fixtures.harness.closes("review/own", reason);
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the closed item still grades the role");
            var closed = graded.entry().items().stream()
                    .filter(item -> "review/own".equals(item.itemId())).toList();
            var previous = new QualificationRecord(graded.entry().role(), graded.entry().qualificationDigest(),
                    graded.entry().configuration(), graded.entry().corpusRevision(), graded.entry().missedSources(),
                    graded.entry().forms(), graded.entry().warmFreshGap(), graded.entry().ungraded(),
                    graded.entry().judgeCheck(), graded.entry().gradedAt(), graded.entry().items());
            fixtures.harness.offered().clear();
            var rerun = GraderFixtures.plan(GraderFixtures.role(), corpus(), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), GradingProfile.single(), Optional.of(previous), ItemCheckout.none());

            fixtures.grader.grade(rerun, GradingConsent.GRANTED);

            assertAll(
                    () -> assertEquals(2, closed.size(), "both forms of the closed item are recorded"),
                    () -> assertTrue(closed.stream().noneMatch(item -> item.score().isUngraded()),
                            "a reason of the model is a score, never ungraded"),
                    () -> assertTrue(closed.stream().allMatch(item -> Grade.of(false).equals(item.score())),
                            "the model's close scores exactly zero"),
                    () -> assertTrue(closed.stream().allMatch(item -> item.answer().isNull()),
                            "no answer is recorded for the closed item"),
                    () -> assertTrue(fixtures.harness.offered().isEmpty(),
                            "the next run does not offer the closed item again"));
        }

        @ParameterizedTest
        @EnumSource(value = ClosingReason.class, names = {"ROLE_UNAVAILABLE", "WITHDRAWN"})
        @DisplayName("an item task closed for a reason of the runtime stays ungraded and is offered again")
        void aRuntimeReasonStaysUngraded(ClosingReason reason) {
            var fixtures = new Fixtures();
            fixtures.harness.closes("review/own", reason);
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the runtime close still grades the role's other items");
            var closed = graded.entry().items().stream()
                    .filter(item -> "review/own".equals(item.itemId())).toList();
            var previous = new QualificationRecord(graded.entry().role(), graded.entry().qualificationDigest(),
                    graded.entry().configuration(), graded.entry().corpusRevision(), graded.entry().missedSources(),
                    graded.entry().forms(), graded.entry().warmFreshGap(), graded.entry().ungraded(),
                    graded.entry().judgeCheck(), graded.entry().gradedAt(), graded.entry().items());
            fixtures.harness.offered().clear();
            var rerun = GraderFixtures.plan(GraderFixtures.role(), corpus(), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), GradingProfile.single(), Optional.of(previous), ItemCheckout.none());

            fixtures.grader.grade(rerun, GradingConsent.GRANTED);

            assertAll(
                    () -> assertEquals(2, closed.size(), "both forms of the closed item are recorded"),
                    () -> assertTrue(closed.stream().allMatch(item -> item.score().isUngraded()),
                            "a reason of the runtime leaves the item ungraded"),
                    () -> assertEquals(2, fixtures.harness.offered().size(),
                            "the next run offers the ungraded item again"));
        }

        @Test
        @DisplayName("a lost answer leaves the item ungraded")
        void lostAnswer() {
            var fixtures = new Fixtures();
            fixtures.harness.loses("review/own");
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "a lost answer still grades a record");

            assertEquals(2, graded.entry().ungraded(), "both lost answers stay ungraded");
        }

        @Test
        @DisplayName("the next run reuses the graded items and re-grades only the ungraded ones")
        void regradesOnlyUngraded() {
            var fixtures = new Fixtures();
            var plan = plan(fixtures, GraderFixtures.complete());
            var first = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the first run grades every item");
            var previous = new QualificationRecord(first.entry().role(), first.entry().qualificationDigest(),
                    first.entry().configuration(), first.entry().corpusRevision(), first.entry().missedSources(),
                    first.entry().forms(), first.entry().warmFreshGap(), 0, first.entry().judgeCheck(),
                    first.entry().gradedAt(), first.entry().items());
            fixtures.harness.offered().clear();
            var rerun = GraderFixtures.plan(GraderFixtures.role(), corpus(), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), GradingProfile.single(), Optional.of(previous), ItemCheckout.none());

            var second = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(rerun, GradingConsent.GRANTED),
                    "the rerun grades a record again");

            assertTrue(fixtures.harness.offered().isEmpty(), "every item was already graded");
            assertEquals(0, second.entry().ungraded(), "the rerun leaves nothing ungraded");
        }

        @Test
        @DisplayName("a form without a measured topic of the other form measures its agreement as zero")
        void gapWithoutOverlap() {
            var fixtures = new Fixtures();
            fixtures.harness.loses(RoleForm.FRESH, "review/generic");
            fixtures.harness.loses(RoleForm.WARM, "review/own");
            var plan = plan(fixtures, GraderFixtures.complete());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the disjoint forms grade a record");

            assertEquals(new BigDecimal("100"), graded.entry().warmFreshGap(),
                    "the gap reaches one hundred without overlap");
        }

        @Test
        @DisplayName("a reused record is topped up to the runs the caller requested")
        void reuseToppedUp() {
            var fixtures = new Fixtures();
            int runs = Generators.integers(2, 6).next();
            var screener = ModelFixtures.role("screener", RoleClass.ZERO_TOOL, RoleForm.FRESH);
            var item = GraderFixtures.item("screen/injected", "screener", "suspicious").build();
            var plan = GraderFixtures.plan(screener, List.of(item), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), new GradingProfile(runs), Optional.of(screenerRecord(screener, item)),
                    ItemCheckout.none());

            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(plan, GradingConsent.GRANTED),
                    "the topped-up run grades a record");

            assertEquals(runs - 1, fixtures.harness.offered().size(), "only the missing runs are offered");
            assertEquals(runs, graded.entry().items().size(), "the record holds every requested run");
        }

        @Test
        @DisplayName("a changed digest re-grades every item")
        void changedDigestRegrades() {
            var fixtures = new Fixtures();
            var otherModel = WorkflowGenerators.identifiers(5, 12).next();
            var otherRole = ModelFixtures.roleIn(GraderFixtures.ROLE, RoleClass.READ_ONLY, RoleForm.FRESH,
                    GraderFixtures.HARNESS, otherModel);
            var previous = GraderFixtures.qualification(Map.of(Topic.OWN, BigDecimal.valueOf(100)));

            var rerun = GraderFixtures.plan(otherRole, corpus(), fixtures.judgeConfiguration(),
                    GraderFixtures.complete(), GradingProfile.single(), Optional.of(previous), ItemCheckout.none());

            assertNotEquals(previous.qualificationDigest(), otherRole.qualificationDigest(),
                    "a changed model changes the digest");
            var graded = assertInstanceOf(GradingOutcome.Graded.class,
                    fixtures.grader.grade(rerun, GradingConsent.GRANTED),
                    "the changed digest grades a record");
            assertEquals(4, fixtures.harness.offered().size(), "every item is offered again");
            assertEquals(4, graded.entry().offered(), "the record counts four offered runs");
        }
    }

    private GradingPlan plan(Fixtures fixtures, ImportResult importResult) {
        return GraderFixtures.plan(GraderFixtures.role(), corpus(), fixtures.judgeConfiguration(), importResult);
    }

    /**
     * @param prompt a judge prompt
     * @param rubricItem the rubric item whose blind scoring is lost
     * @return the score: a lost blind task for the rubric item, and a judge that follows the reference otherwise
     */
    private static Optional<BigDecimal> rubricPrompt(
            JudgeScorer.JudgePrompt prompt, String rubricItem) {
        if (rubricItem.equals(prompt.itemId())) {
            return Optional.empty();
        }
        if (prompt.reference() == null) {
            return Optional.of(BigDecimal.ZERO);
        }
        return Optional.of(prompt.reference().equals(prompt.answer()) ? BigDecimal.ONE : BigDecimal.ZERO);
    }

    private static List<ImportedItem> corpus() {
        return List.of(GraderFixtures.item("review/own", GraderFixtures.ROLE, "clean").build(),
                GraderFixtures.item("review/generic", GraderFixtures.GENERIC_ROLE, "clean").build());
    }

    /**
     * @param role the screener's effective role
     * @param item the suspicious item that was graded once
     * @return a record with one graded run of the item
     */
    private static QualificationRecord screenerRecord(EffectiveRole role,
            ImportedItem item) {
        var topic = new QualificationRecord.TopicResult(new BigDecimal("100"), BigDecimal.ZERO, 1);
        var form = new QualificationRecord.FormResult(
                Map.of(Topic.OWN, topic), 1, TokenTotal.measured(1_000), 100);
        var result = new QualificationRecord.ItemResult(item.id(), RoleForm.FRESH, Checkout.CURRENT,
                JsonNode.string("suspicious"), Grade.of(true),
                TokenTotal.measured(1_000), 100L);
        return new QualificationRecord(role.artifact().name(), role.qualificationDigest(),
                GradedConfiguration.of(role),
                GraderFixtures.CORPUS_REVISION, List.of(), Map.of(RoleForm.FRESH, form), null, 0, null,
                GraderFixtures.NOW, List.of(result));
    }

    /** The grader under test with its recorders. */
    private final class Fixtures {

        private final GraderFixtures.Harness harness = new GraderFixtures.Harness();
        private final GraderFixtures.Judge judge = new GraderFixtures.Judge();
        private final GraderFixtures.JudgeCheckMemory judgeChecks = new GraderFixtures.JudgeCheckMemory();
        private final QualificationRecordStore store = GraderFixtures.store(
                base.resolve("projects/pm-mcp-core/roles/qualification"));
        private final RoleGrader grader = new RoleGrader(harness, judge, store, judgeChecks, GraderFixtures.CLOCK);
        private final JudgeConfiguration configuration = GraderFixtures.judgeConfiguration(GraderFixtures.judge());

        private JudgeConfiguration judgeConfiguration() {
            return configuration;
        }
    }
}
