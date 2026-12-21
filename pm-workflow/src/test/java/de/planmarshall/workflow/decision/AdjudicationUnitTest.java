/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.model.AvailabilityGuard;
import de.planmarshall.workflow.model.QualificationLookup;

/**
 * The adjudication unit's check, vote tasks, end and vote-wait bound (Model Work § The Adjudication; State Catalogue §
 * Unit {@code adjudicate.decisions}; deliverable 2): one vote task per listed role other than the asking role, the
 * check's ordered refusals, the end on the last vote or on the bound with a missing vote, and the new revision after
 * <em>none fits</em>.
 */
@EnableGeneratorController
@DisplayName("Adjudication unit")
class AdjudicationUnitTest {

    private static final String SITE = "adjudicate.decisions";
    private static final DecisionDeclaration.Quorum QUORUM = QuorumFixtures.quorum(
            List.of("quorum-a", "quorum-b"), 90);

    private static EffectiveRole a() {
        return QuorumFixtures.readOnly("quorum-a", "model-a");
    }

    private static EffectiveRole b() {
        return QuorumFixtures.readOnly("quorum-b", "model-b");
    }

    private static RoleResolver resolver() {
        return QuorumFixtures.resolverOf(a(), b());
    }

    private static AdjudicationUnit.CheckInput input(int revision, List<DecisionPart> parts,
            Map<String, DecisionDeclaration> declarations, String askingRole, RoleResolver resolver,
            QualificationLookup lookup, AvailabilityGuard guard, AdjudicationUnit.CalibrationGate calibration) {
        return AdjudicationUnit.CheckInput.builder().questionSet(QuorumFixtures.QUESTION).askingRole(askingRole)
                .revision(revision).parts(parts).declarations(declarations)
                .source(AdjudicationUnit.DeclarationSource.compiled(SITE)).roles(resolver)
                .qualifications(lookup).guard(guard).calibration(calibration).site(SITE).build();
    }

    private static AdjudicationUnit.CheckInput standardInput(String question, String askingRole,
            AdjudicationUnit.CalibrationGate calibration) {
        return input(1, List.of(QuorumFixtures.onePart(question, "alpha")),
                Map.of("approach", QUORUM), askingRole, resolver(), QuorumFixtures.qualified(),
                QuorumFixtures.noGuard(), calibration);
    }

    private static AdjudicationUnit.Ineligible ineligible(AdjudicationUnit.CheckResult result) {
        return assertInstanceOf(AdjudicationUnit.Ineligible.class, result, "the check should escalate");
    }

    private static AdjudicationUnit.Eligible eligible(AdjudicationUnit.CheckResult result) {
        return assertInstanceOf(AdjudicationUnit.Eligible.class, result, "the check should pass");
    }

    @Nested
    @DisplayName("Vote tasks")
    class VoteTasks {

        @Test
        @DisplayName("one vote task is created per listed role, covering every question that lists it")
        void oneTaskPerRoleCoveringItsQuestions() {
            var first = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var second = QuorumFixtures.onePart(QuorumFixtures.SECOND_QUESTION, "alpha");
            Map<String, DecisionDeclaration> declaration = Map.of("approach", QUORUM);
            var result = eligible(AdjudicationUnit.check(AdjudicationUnit.CheckInput.builder()
                    .questionSet(QuorumFixtures.QUESTION).revision(1).parts(List.of(first, second))
                    .declarations(declaration).source(AdjudicationUnit.DeclarationSource.compiled(SITE))
                    .roles(resolver()).qualifications(QuorumFixtures.qualified()).guard(QuorumFixtures.noGuard())
                    .calibration(AdjudicationUnit.CalibrationGate.NONE).site(SITE).build()));

            assertAll("Each listed role gets one task over its questions",
                    () -> assertEquals(2, result.tasks().size(), "two listed roles create two tasks"),
                    () -> assertEquals("vote-Q-001-quorum-a", result.tasks().getFirst().entityKey(),
                            "the entity key names the set and the role"),
                    () -> assertEquals(List.of("Q-001", "Q-002"), result.tasks().getFirst().questionIds(),
                            "the first role covers both questions in order"),
                    () -> assertEquals("quorum-b", result.tasks().get(1).role(), "the second role votes too"));
        }

        @Test
        @DisplayName("the asking role is not given a task; when it is the only listed role no task is created")
        void askingRoleIsNotGivenATask() {
            var parts = List.of(QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha"));
            var withBoth = eligible(AdjudicationUnit.check(input(1, parts, Map.of("approach", QUORUM), "quorum-a",
                    resolver(), QuorumFixtures.qualified(), QuorumFixtures.noGuard(),
                    AdjudicationUnit.CalibrationGate.NONE)));
            var onlyAsker = eligible(AdjudicationUnit.check(input(1, parts,
                    Map.of("approach", QuorumFixtures.quorum(List.of("quorum-a"), 90)), "quorum-a", resolver(),
                    QuorumFixtures.qualified(), QuorumFixtures.noGuard(), AdjudicationUnit.CalibrationGate.NONE)));

            assertAll("The asking role votes without a task",
                    () -> assertEquals(1, withBoth.tasks().size(), "only the other role gets a vote task"),
                    () -> assertEquals("quorum-b", withBoth.tasks().getFirst().role(), "the other role votes"),
                    () -> assertTrue(onlyAsker.tasks().isEmpty(),
                            "the only-asker plan creates no vote task"));
        }

        @Test
        @DisplayName("a new revision after none fits gets one new vote task per role at the new revision")
        void newRevisionAfterNoneFits() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var firstRevision = eligible(AdjudicationUnit.check(input(1, List.of(part), Map.of("approach", QUORUM),
                    null, resolver(), QuorumFixtures.qualified(), QuorumFixtures.noGuard(),
                    AdjudicationUnit.CalibrationGate.NONE)));
            var revisionLines = NoneFitsAndLater.quorumRevision(List.of(QuorumFixtures.asked(QuorumFixtures.QUESTION,
                            QuorumFixtures.QUESTION, null)), 1, QuorumFixtures.decisionWithRevisits(null), true, false,
                    QuorumFixtures.AT.plusSeconds(1));
            var secondRevision = eligible(AdjudicationUnit.check(input(2, List.of(part), Map.of("approach", QUORUM),
                    null, resolver(), QuorumFixtures.qualified(), QuorumFixtures.noGuard(),
                    AdjudicationUnit.CalibrationGate.NONE)));
            var rationale = Generators.letterStrings(10, 40).next();
            var oldBallots = List.of(oldBallot("quorum-a", DecisionVote.Outcome.SUBMITTED, rationale),
                    oldBallot("quorum-b", DecisionVote.Outcome.SUBMITTED, rationale));
            var fromOldOnly = QuorumRule.decide(List.of(QuorumRule.QuestionVote.builder()
                    .questionId(QuorumFixtures.QUESTION).part(part).score(90).revision(2)
                    .listedRoles(List.of("quorum-a", "quorum-b")).ballots(oldBallots).build()), null);
            var controlAtOwnRevision = QuorumRule.decide(List.of(QuorumRule.QuestionVote.builder()
                    .questionId(QuorumFixtures.QUESTION).part(part).score(90).revision(1)
                    .listedRoles(List.of("quorum-a", "quorum-b")).ballots(oldBallots).build()), null);

            assertAll("A new revision gets new tasks and leaves the old votes out",
                    () -> assertEquals(2, revisionLines.revision(), "none fits prepares revision two"),
                    () -> assertEquals(1, firstRevision.revision(), "the first check was at revision one"),
                    () -> assertEquals(2, secondRevision.revision(), "the new check is at revision two"),
                    () -> assertEquals(2, secondRevision.tasks().size(), "one new task per listed role"),
                    () -> assertTrue(secondRevision.tasks().stream().allMatch(task -> task.revision() == 2),
                            "every new task names revision two"),
                    () -> assertEquals(1, firstRevision.tasks().getFirst().revision(),
                            "the old task named revision one"),
                    () -> assertInstanceOf(QuorumRule.Escalated.class, fromOldOnly,
                            "old-revision ballots do not decide revision two"),
                    () -> assertEquals(QuorumRule.ROLE_UNAVAILABLE,
                            assertInstanceOf(QuorumRule.Escalated.class, fromOldOnly,
                                    "old-revision ballots count as missing").reason(),
                            "the old votes are not counted"),
                    () -> assertTrue(assertInstanceOf(QuorumRule.Escalated.class, fromOldOnly,
                                    "old-revision ballots count as missing").questions().getFirst().ballots()
                                    .stream().allMatch(ballot -> ballot.choice() == null),
                            "old-revision ballots keep no countable choice"),
                    () -> assertInstanceOf(QuorumRule.Decided.class, controlAtOwnRevision,
                            "the same ballots decide their own revision"));
        }

        private static QuorumRule.Ballot oldBallot(String role, DecisionVote.Outcome outcome, String rationale) {
            return QuorumRule.Ballot.builder().role(role).asker(false).harness("opencode").model("model-" + role)
                    .queueTaskId("qt-%016x".formatted(Generators.longs(0, 0xFFFFFFFFFFFFFFFL).next()))
                    .taskOutcome(outcome).revision(1).choice(new QuorumRule.Option("alpha")).confidence(95)
                    .rationale(rationale).build();
        }
    }

    @Nested
    @DisplayName("Check refusals")
    class CheckRefusals {

        @Test
        @DisplayName("a kind declared ask escalates kind_ask without a vote task")
        void kindAsk() {
            var ask = new DecisionDeclaration.Ask(new SourceLocation("adjudicate-decisions.pmwf", 16, 1));
            var refused = ineligible(AdjudicationUnit.check(input(1,
                    List.of(QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha")),
                    Map.of("approach", ask), null, resolver(), QuorumFixtures.qualified(), QuorumFixtures.noGuard(),
                    AdjudicationUnit.CalibrationGate.NONE)));

            assertAll("An ask kind goes to the operator",
                    () -> assertEquals(AdjudicationUnit.KIND_ASK, refused.reason(),
                            "the reason should be kind_ask"),
                    () -> assertEquals(QuorumFixtures.QUESTION, refused.questionId(),
                            "the refusal names the question"));
        }

        @Test
        @DisplayName("a kind without a declaration is ask and escalates kind_ask")
        void undeclaredKindIsAsk() {
            var refused = ineligible(AdjudicationUnit.check(input(1,
                    List.of(QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha")), Map.of(), null, resolver(),
                    QuorumFixtures.qualified(), QuorumFixtures.noGuard(), AdjudicationUnit.CalibrationGate.NONE)));

            assertEquals(AdjudicationUnit.KIND_ASK, refused.reason(), "a missing line means ask");
        }

        @Test
        @DisplayName("quorum_invalid is refused before calibration and names the declaration")
        void quorumInvalidBeforeCalibration() {
            var refused = ineligible(AdjudicationUnit.check(input(1,
                    List.of(QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha")),
                    Map.of("approach", QUORUM), null, QuorumFixtures.resolverOf(a()), QuorumFixtures.unqualified(),
                    QuorumFixtures.noGuard(),
                    (kind, declaration) -> AdjudicationUnit.Calibration.CALIBRATION_FAILED)));

            assertAll("An invalid declaration wins over calibration",
                    () -> assertEquals(AdjudicationUnit.QUORUM_INVALID, refused.reason(),
                            "the reason should be quorum_invalid"),
                    () -> assertTrue(refused.detail().contains("decide approach -> quorum"),
                            "the refusal names the declaration"));
        }

        @Test
        @DisplayName("an uncalibrated declaration escalates calibration_failed and a demoted one live_corrections")
        void calibrationRefusals() {
            var failed = ineligible(AdjudicationUnit.check(standardInput(QuorumFixtures.QUESTION, null,
                    (kind, declaration) -> AdjudicationUnit.Calibration.CALIBRATION_FAILED)));
            var demoted = ineligible(AdjudicationUnit.check(standardInput(QuorumFixtures.QUESTION, null,
                    (kind, declaration) -> AdjudicationUnit.Calibration.LIVE_CORRECTIONS)));

            assertAll("The calibration gate refuses in the check order",
                    () -> assertEquals(AdjudicationUnit.CALIBRATION_FAILED, failed.reason(),
                            "an uncalibrated declaration escalates calibration_failed"),
                    () -> assertEquals(AdjudicationUnit.LIVE_CORRECTIONS, demoted.reason(),
                            "a demoted declaration escalates live_corrections"));
        }

        @Test
        @DisplayName("role_unavailable before role_unqualified and calibration before availability")
        void refusalOrder() {
            var parts = List.of(QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha"));
            var unavailable = ineligible(AdjudicationUnit.check(input(1, parts, Map.of("approach", QUORUM), null,
                    resolver(), QuorumFixtures.unqualified(), QuorumFixtures.guardHolds(Set.of("quorum-a")),
                    AdjudicationUnit.CalibrationGate.NONE)));
            var calibration = ineligible(AdjudicationUnit.check(input(1, parts, Map.of("approach", QUORUM), null,
                    resolver(), QuorumFixtures.unqualified(), QuorumFixtures.guardHolds(Set.of("quorum-a")),
                    (kind, declaration) -> AdjudicationUnit.Calibration.CALIBRATION_FAILED)));

            assertAll("The refusals follow the specification's order",
                    () -> assertEquals(AdjudicationUnit.ROLE_UNAVAILABLE, unavailable.reason(),
                            "availability comes before qualification"),
                    () -> assertEquals(AdjudicationUnit.CALIBRATION_FAILED, calibration.reason(),
                            "calibration comes before availability"));
        }

        @Test
        @DisplayName("role_unqualified when a listed role has no valid qualification record")
        void roleUnqualified() {
            var refused = ineligible(AdjudicationUnit.check(input(1,
                    List.of(QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha")),
                    Map.of("approach", QUORUM), null, resolver(), QuorumFixtures.qualifiedExcept(Set.of("quorum-b")),
                    QuorumFixtures.noGuard(), AdjudicationUnit.CalibrationGate.NONE)));

            assertEquals(AdjudicationUnit.ROLE_UNQUALIFIED, refused.reason(),
                    "an unqualified listed role escalates role_unqualified");
        }

        @Test
        @DisplayName("below_score when the listed asking role's confidence is below the score")
        void belowScore() {
            var low = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha", 89, "not sure enough",
                    DecisionPart.DecisionKind.APPROACH,
                    QuorumFixtures.option("alpha", "Alpha"), QuorumFixtures.option("beta", "Beta"));
            var atScore = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha", 90, "exactly sure enough",
                    DecisionPart.DecisionKind.APPROACH,
                    QuorumFixtures.option("alpha", "Alpha"), QuorumFixtures.option("beta", "Beta"));
            var refused = ineligible(AdjudicationUnit.check(input(1, List.of(low), Map.of("approach", QUORUM),
                    "quorum-a", resolver(), QuorumFixtures.qualified(), QuorumFixtures.noGuard(),
                    AdjudicationUnit.CalibrationGate.NONE)));
            var passed = eligible(AdjudicationUnit.check(input(1, List.of(atScore), Map.of("approach", QUORUM),
                    "quorum-a", resolver(), QuorumFixtures.qualified(), QuorumFixtures.noGuard(),
                    AdjudicationUnit.CalibrationGate.NONE)));
            var lowUnlisted = eligible(AdjudicationUnit.check(input(1, List.of(low), Map.of("approach", QUORUM),
                    "quorum-c", resolver(), QuorumFixtures.qualified(), QuorumFixtures.noGuard(),
                    AdjudicationUnit.CalibrationGate.NONE)));

            assertAll("The asking role's confidence is checked only where it is listed",
                    () -> assertEquals(AdjudicationUnit.BELOW_SCORE, refused.reason(),
                            "a confidence below the score escalates below_score"),
                    () -> assertFalse(passed.tasks().isEmpty(),
                            "a confidence exactly at the score passes the check"),
                    () -> assertFalse(lowUnlisted.tasks().isEmpty(),
                            "an unlisted asking role's confidence is no check input"));
        }
    }

    @Nested
    @DisplayName("Vote wait and end")
    class VoteWaitAndEnd {

        private AdjudicationUnit.VoteWait voteWait() {
            return AdjudicationUnit.voteWait(90, QuorumFixtures.AT);
        }

        private AdjudicationUnit.VoteTaskState task(String role, boolean ended) {
            return new AdjudicationUnit.VoteTaskState(AdjudicationUnit.entityKey(QuorumFixtures.QUESTION, role),
                    role, ended);
        }

        @Test
        @DisplayName("the vote wait is read from the unit's declaration and the compiled bounds")
        void voteWaitFromDeclaration() {
            var unit = unitFixture();
            assertAll("The vote wait is the declaration's bounded value",
                    () -> assertEquals(900, AdjudicationUnit.voteWaitSeconds(unit),
                            "the fixture unit declares the shipped vote wait"),
                    () -> assertEquals(60, AdjudicationUnit.requireVoteWaitSeconds(60),
                            "the lower bound is admitted"),
                    () -> assertEquals(1800, AdjudicationUnit.requireVoteWaitSeconds(1800),
                            "the upper bound is admitted"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> AdjudicationUnit.requireVoteWaitSeconds(59),
                            "a vote wait below the bound is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> AdjudicationUnit.requireVoteWaitSeconds(1801),
                            "a vote wait above the bound is refused"),
                    () -> assertEquals(QuorumFixtures.AT.plusSeconds(90), voteWait().deadline(),
                            "the deadline is counted from the set's creation"));
        }

        @Test
        @DisplayName("the unit ends on the last vote")
        void endsOnLastVote() {
            var wait = voteWait();
            var first = task("quorum-a", true);
            var second = task("quorum-b", false);
            var waiting = AdjudicationUnit.end(wait, List.of(first, second), QuorumFixtures.AT.plusSeconds(30));
            var collected = AdjudicationUnit.end(wait, List.of(first, task("quorum-b", true)),
                    QuorumFixtures.AT.plusSeconds(30));

            assertAll("The vote step ends on the last vote",
                    () -> assertEquals(AdjudicationUnit.VoteEndState.WAITING, waiting.state(),
                            "one open task waits before the deadline"),
                    () -> assertFalse(waiting.ended(), "the unit does not end while a task is open"),
                    () -> assertEquals(AdjudicationUnit.VoteEndState.COLLECTED, collected.state(),
                            "the unit collects when every task ended"),
                    () -> assertTrue(collected.ended(), "the unit ends when every task ended"),
                    () -> assertTrue(collected.missing().isEmpty(), "no vote is missing when all ended"));
        }

        @Test
        @DisplayName("the unit ends on the bound and the open tasks are missing votes")
        void endsOnBoundWithMissingVote() {
            var wait = voteWait();
            var first = task("quorum-a", true);
            var second = task("quorum-b", false);
            var expired = AdjudicationUnit.end(wait, List.of(first, second), wait.deadline());

            assertAll("The bound ends the vote step with missing votes",
                    () -> assertEquals(AdjudicationUnit.VoteEndState.EXPIRED, expired.state(),
                            "reaching the bound expires the open task"),
                    () -> assertTrue(expired.ended(), "the unit ends at the bound"),
                    () -> assertEquals(List.of("quorum-b"), expired.missing().stream()
                                    .map(AdjudicationUnit.VoteTaskState::role).toList(),
                            "the open task is the missing vote"));
        }
    }

    private static WorkflowDefinition unitFixture() {
        try (var in = AdjudicationUnitTest.class.getClassLoader()
                     .getResourceAsStream("unit-fixtures/defaults/adjudicate-decisions.pmwf")) {
            var source = new String(Objects.requireNonNull(in, "fixture unit").readAllBytes(),
                    StandardCharsets.UTF_8);
            var parsed = assertInstanceOf(ParseResult.Parsed.class,
                    WorkflowParser.parse("adjudicate-decisions.pmwf", source, UnitOrigin.PROJECT),
                    "the adjudication fixture parses");
            return parsed.definition();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
