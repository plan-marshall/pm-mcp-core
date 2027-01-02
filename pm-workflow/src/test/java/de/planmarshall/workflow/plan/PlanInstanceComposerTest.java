/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static de.planmarshall.workflow.plan.PlanFixtures.ASK_SITE;
import static de.planmarshall.workflow.plan.PlanFixtures.EVERY_PHASE;
import static de.planmarshall.workflow.plan.PlanFixtures.FINALIZE_STEPS;
import static de.planmarshall.workflow.plan.PlanFixtures.KEY_POINTS;
import static de.planmarshall.workflow.plan.PlanFixtures.QUESTIONS_ONLY;
import static de.planmarshall.workflow.plan.PlanFixtures.REMEDIATION_SITE;
import static de.planmarshall.workflow.plan.PlanFixtures.TEMPLATE_FILE;
import static de.planmarshall.workflow.plan.PlanFixtures.asking;
import static de.planmarshall.workflow.plan.PlanFixtures.askingAtEveryLevel;
import static de.planmarshall.workflow.plan.PlanFixtures.composer;
import static de.planmarshall.workflow.plan.PlanFixtures.composerWithoutRules;
import static de.planmarshall.workflow.plan.PlanFixtures.facts;
import static de.planmarshall.workflow.plan.PlanFixtures.request;
import static de.planmarshall.workflow.plan.PlanFixtures.start;
import static de.planmarshall.workflow.plan.PlanFixtures.withAdjudication;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.envelope.SizeTokenTable;
import de.planmarshall.workflow.plan.CompositionResult.Refusal;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.plan.PrunedElement.Kind;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.unit.UnitLoadResult;
import de.planmarshall.workflow.unit.UnitResolver;
import de.planmarshall.workflow.verify.DeclarationBounds;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The composition of a plan instance version (PM-IMPL-5, PM-WF-1, PM-EXT-7): a composed version passes Rules 1-12, the
 * compiled invariants and the header schema, names every pruned element with its reason and source fact and every
 * policy call with the provenance of its arguments; each event composes the version after the one in force; a
 * version that lacks the current state or a call-stack state is refused {@code position_not_contained}, one that
 * breaks a check {@code invariant_failed}, as a value, and the version in force stays.
 */
@EnableGeneratorController
@DisplayName("PlanInstanceComposer")
class PlanInstanceComposerTest {

    private static final InstancePosition AT_START = InstancePosition.at("finalize.push-barrier");

    /** The tasks of an accepted description submission ({@code plan.describe-tasks}), two tasks of one deliverable. */
    private static List<PlanTaskRecord> describedTasks() {
        var step = PlanTaskRecord.Step.builder().stepNumber(1).description(CoreGenerators.lowerCaseWords(1, 8).next())
                .status(PlanTaskRecord.StepStatus.PENDING).build();
        var first = PlanTaskRecord.builder().taskId("TASK-001").deliverableId("D1")
                .title(CoreGenerators.lowerCaseWords(1, 8).next()).profile(PlanTaskRecord.Profile.MODULE_TESTING)
                .status(PlanTaskRecord.Status.PENDING).dependsOn(List.of()).derivationDependsOn(List.of())
                .skills(List.of()).targetFiles(List.of("pm-core/src/test/java/A.java"))
                .verification(PlanTaskRecord.Verification.builder().commands(List.of("mvn test"))
                        .criteria(List.of("the test is green")).manual(false).build())
                .steps(List.of(step)).build();
        var second = first.toBuilder().taskId("TASK-002").profile(PlanTaskRecord.Profile.IMPLEMENTATION)
                .dependsOn(List.of("TASK-001")).derivationDependsOn(List.of("TASK-001")).build();
        var derived = List.of(first, second);
        VerificationDerivation port = EasyMock.createMock(VerificationDerivation.class);
        EasyMock.expect(port.derive(EasyMock.anyObject()))
                .andReturn(new VerificationDerivation.Derived(List.of("mvn test"), List.of())).anyTimes();
        EasyMock.replay(port);
        var submissions = derived.stream().map(task -> new TaskDescriptionSubmission.Submission(task.taskId(),
                CoreGenerators.lowerCaseWords(1, 8).next(), List.of(step), task.targetFiles(), task.dependsOn()))
                .toList();
        var result = TaskDescriptionSubmission.describe(derived,
                TaskDescriptionSubmission.orderTasks(derived, DeclarationBounds.METHOD_TEST_FIRST), submissions,
                SizeTokenTable.COMPILED_DEFAULTS, port, TaskDescriptionSubmission.Packing.builder()
                        .role("execute-implementer").tools(Set.of("pm.files.write"))
                        .moduleByDeliverable(Map.of("D1", "pm-core")).build());
        return assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                "the description of the tasks is accepted").tasks();
    }

    private static PlanInstance composed(CompositionResult result) {
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    private static CompositionResult.Refused refused(CompositionResult result) {
        return assertInstanceOf(CompositionResult.Refused.class, result, "the composition is refused");
    }

    private static PlanInstance version1() {
        return composed(composer().compose(start(facts().build())));
    }

    private static PolicyCall remediationCall(PlanInstance instance) {
        return instance.header().policyCalls().stream().filter(call -> REMEDIATION_SITE.equals(call.callSite()))
                .findFirst().orElseThrow();
    }

    private static StateBehavior.SubWorkflowCall remediationState(PlanInstance instance) {
        return assertInstanceOf(StateBehavior.SubWorkflowCall.class,
                instance.unit().states().get(REMEDIATION_SITE).behavior(),
                "the remediation call site composes as a call state");
    }

    private static List<String> allSteps() {
        return FINALIZE_STEPS.stream().map(CompositionRequest.Step::id).toList();
    }

    /** The pruned elements of the composition rules, without the variants the asking axis binds away. */
    private static List<PrunedElement> rulePrunes(PlanInstanceHeader header) {
        return header.pruned().stream().filter(prune -> prune.reason() != PruneReason.PLAN_DEFAULT).toList();
    }

    private static String askingCallee(PlanInstance instance) {
        return assertInstanceOf(StateBehavior.SubWorkflowCall.class,
                instance.unit().states().get(ASK_SITE).behavior(),
                "the asking call site composes as a call state").subWorkflowId();
    }

    private static String landingCallee(PlanInstance instance) {
        return assertInstanceOf(StateBehavior.SubWorkflowCall.class,
                instance.unit().states().get(PlanFixtures.LANDING_SITE).behavior(),
                "the landing call site composes as a call state").subWorkflowId();
    }

    private static PrunedElement planDefault(String variant, String sourceFact) {
        return new PrunedElement(Kind.CALL, ASK_SITE + "/" + variant, PruneReason.PLAN_DEFAULT, sourceFact);
    }

    /** @return whether the auto, job, call or question state of the instance routes the outcome to the target */
    private static boolean routes(PlanInstance instance, String state, String outcome, String target) {
        var transitions = switch (instance.unit().states().get(state).behavior()) {
            case StateBehavior.AutoStep step -> step.transitions();
            case StateBehavior.JobStep job -> job.transitions();
            case StateBehavior.SubWorkflowCall call -> call.transitions();
            case StateBehavior.QuestionWait question -> question.transitions();
            default -> List.<OutcomeTransition>of();
        };
        return transitions.stream().anyMatch(transition -> outcome.equals(transition.outcomeName())
                && target.equals(transition.targetStateId()));
    }

    /** @return the elements the composition pruned by lane */
    private static List<PrunedElement> otherLane(PlanInstanceHeader header) {
        return header.pruned().stream().filter(prune -> prune.reason() == PruneReason.OTHER_LANE).toList();
    }

    @Nested
    @DisplayName("Composed version")
    class Composed {

        @Test
        @DisplayName("version 1 passes every check and carries the header of the start event")
        void firstVersion() {
            var instance = version1();
            var header = instance.header();

            assertAll(
                    () -> assertEquals(1, instance.version(), "the first version is version 1"),
                    () -> assertEquals(CompositionEvent.START, header.event(),
                            "the start event composes the first version"),
                    () -> assertEquals(PlanFixtures.PLAN_ID, header.planId(), "the header names the requested plan"),
                    () -> assertEquals(PlanFixtures.COMPOSED_AT, header.composedAt(),
                            "the header records the composition time"),
                    () -> assertEquals(Lane.DEEP, header.lane(), "version 1 carries the lane of the facts"),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(header),
                            "the composed header passes its schema"),
                    () -> assertEquals(PlanInstanceComposer.PLAN_UNIT, instance.unit().id(),
                            "the version composes the plan unit"),
                    () -> assertEquals(1, instance.unit().version(), "the composed unit is version 1"),
                    () -> assertEquals(PlanFixtures.template().states().keySet(), instance.unit().states().keySet(),
                            "the composed states are the template's states"),
                    () -> assertEquals(HeaderJson.write(header),
                            Objects.requireNonNull(instance.unit().instance()).json(),
                            "the instance line carries the written header"));
        }

        @Test
        @DisplayName("a rule whose selector names nothing the template declares prunes nothing and is not listed")
        void selectorNamingNothing() {
            var header = version1().header();

            assertAll(
                    () -> assertEquals(List.of(), rulePrunes(header),
                            "a selector naming nothing prunes nothing"),
                    () -> assertEquals(allSteps(), header.steps().phase6(),
                            "the phase 6 steps keep the declared order"),
                    () -> assertEquals(PlanFixtures.VERIFICATION_STEPS, header.steps().phase5Verification(),
                            "the verification steps are the shipped ones"));
        }

        @Test
        @DisplayName("the text is the frontmatter, the workflow header, the instance line and the composed states, and "
                + "parses back")
        void text() {
            var instance = version1();
            var reparsed = PlanFixtures.parse("plan.v1.pmwf", instance.text(), UnitOrigin.DEFAULT);

            assertAll(
                    () -> assertTrue(instance.text().startsWith("---\n"), "the text opens with the frontmatter"),
                    () -> assertTrue(instance.text().contains("\ntype: instance\n"),
                            "the frontmatter declares type instance"),
                    () -> assertTrue(instance.text().contains("\n---\nworkflow plan version 1 format 1\ninstance {"),
                            "the header and instance line follow"),
                    () -> assertEquals(instance.unit().states().keySet(), reparsed.states().keySet(),
                            "the reparsed states match the composed states"),
                    () -> assertEquals(UnitType.INSTANCE, reparsed.frontmatter().type(),
                            "the parsed frontmatter declares an instance unit"),
                    () -> assertEquals(instance.unit().frontmatter().name(), reparsed.frontmatter().name(),
                            "the reparsed unit keeps the template name"),
                    () -> assertEquals(instance.header().planId(),
                            Objects.requireNonNull(reparsed.instance()).planId(),
                            "the reparsed instance line keeps the plan id"));
        }

        @Test
        @DisplayName("the composed version carries the template's frontmatter with the type instance, and the "
                + "template's start state")
        void instanceFrontmatter() {
            var template = PlanFixtures.template();

            var unit = version1().unit();

            assertAll(
                    () -> assertEquals(UnitType.WORKFLOW, template.frontmatter().type(),
                            "the template declares a workflow unit"),
                    () -> assertEquals(UnitType.INSTANCE, unit.frontmatter().type(),
                            "the composed unit declares an instance unit"),
                    () -> assertEquals(template.frontmatter().name(), unit.frontmatter().name(),
                            "the composed unit keeps the template name"),
                    () -> assertEquals(template.frontmatter().description(), unit.frontmatter().description(),
                            "the composed unit keeps the template description"),
                    () -> assertEquals(template.frontmatter().author(), unit.frontmatter().author(),
                            "the composed unit keeps the template author"),
                    () -> assertEquals(template.frontmatter().version(), unit.frontmatter().version(),
                            "the composed unit keeps the template version"),
                    () -> assertEquals(template.startState(), unit.startState(),
                            "the composed unit keeps the template start state"),
                    () -> assertEquals(template.entryBindings(), unit.entryBindings(),
                            "the composed unit keeps the template entry bindings"),
                    () -> assertEquals(1, unit.frontmatter().slots().size(),
                            "the composed unit keeps the template slot"),
                    () -> assertEquals(template.frontmatter().slots(), unit.frontmatter().slots(),
                            "the composed unit's slots are the template's"));
        }

        @Test
        @DisplayName("names the policy call with the template's arguments and the sub-units its calls reach")
        void policyCallsAndSubUnits() {
            var instance = version1();
            var call = remediationCall(instance);

            assertAll(
                    () -> assertEquals("remediation.ci-failure", call.unit(),
                            "the policy call names its unit"),
                    () -> assertNull(call.inUnit(), "the plan unit's call carries no unit"),
                    () -> assertEquals(BoundArgument.fromTemplate(new CallValue.EnumList(List.of("retry", "fix",
                                    "loop_back")), TEMPLATE_FILE), call.args().get("actions"),
                            "the call binds actions from the template"),
                    () -> assertEquals(BoundArgument.fromTemplate(new CallValue.IntValue(3), TEMPLATE_FILE),
                            call.args().get("fix_budget"),
                            "the call binds the fix budget from the template"),
                    () -> assertEquals(1, instance.header().policyCalls().size(),
                            "the version records one policy call"),
                    () -> assertEquals(List.of("git.commit_and_push", "remediation.ci-failure"),
                            instance.header().inputs().subUnits().stream().map(UnitReference::unit).toList(),
                            "the sub-units name the calls they serve"),
                    () -> assertEquals(List.of("plan", QUESTIONS_ONLY),
                            instance.header().inputs().templates().stream().map(UnitReference::unit).toList(),
                            "the templates name the plan and the asked variant"));
        }

        @Test
        @DisplayName("lists the adjudication unit the request supplies among the sub-units with its digest and origin, "
                + "although no call site calls it")
        void adjudicationUnit() {
            var text = PlanFixtures.subUnitText(InvariantFixtures.ADJUDICATION_FILE);

            var instance = composed(composer().compose(withAdjudication(start(facts().build()))));
            var subUnits = instance.header().inputs().subUnits();
            var adjudication = subUnits.getLast();
            var line = Objects.requireNonNull(instance.unit().instance()).inputs().subUnits().getLast();

            assertAll(
                    () -> assertEquals(List.of("git.commit_and_push", "remediation.ci-failure",
                                    DeclarationBounds.ADJUDICATION_UNIT), subUnits.stream().map(UnitReference::unit).toList(),
                            "the sub-units include the adjudication unit"),
                    () -> assertEquals(InvariantFixtures.ADJUDICATION_FILE, adjudication.file(),
                            "the adjudication unit names its file"),
                    () -> assertEquals(PlanFacts.sha256(text), adjudication.digest(),
                            "the adjudication unit records its digest"),
                    () -> assertEquals(UnitOrigin.DEFAULT, adjudication.origin(),
                            "the adjudication unit keeps its origin"),
                    () -> assertEquals(DeclarationBounds.ADJUDICATION_UNIT, line.unit(),
                            "the instance line names the adjudication unit"),
                    () -> assertEquals(PlanFacts.sha256(text), line.digest(),
                            "the instance line records the unit digest"),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                            "the header with the adjudication passes its schema"),
                    () -> assertFalse(instance.unit().states().values().stream()
                                    .map(StateNode::behavior)
                                    .anyMatch(behavior -> behavior instanceof StateBehavior.SubWorkflowCall call
                                            && DeclarationBounds.ADJUDICATION_UNIT.equals(call.subWorkflowId())),
                            "no call site calls the adjudication unit"));
        }

        @Test
        @DisplayName("a request without the adjudication unit lists no sub-unit beyond those its calls reach")
        void noAdjudicationUnitControl() {
            var instance = version1();

            assertFalse(instance.header().inputs().subUnits().stream().map(UnitReference::unit)
                            .anyMatch(DeclarationBounds.ADJUDICATION_UNIT::equals),
                    "a request without adjudication lists no such unit");
        }
    }

    @Nested
    @DisplayName("Events")
    class Events {

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = CompositionEvent.class, mode = EnumSource.Mode.EXCLUDE, names = "START")
        @DisplayName("each event after the start composes the version after the one in force")
        void nextVersion(CompositionEvent event) {
            var instance = composed(composer().compose(request(event, facts(event).build(), version1(), List.of(),
                    AT_START)));

            assertAll(
                    () -> assertEquals(2, instance.version(), "the next event composes version 2"),
                    () -> assertEquals(event, instance.header().event(), "the header records the composing event"),
                    () -> assertEquals(2, instance.unit().version(), "the composed unit advances to version 2"));
        }

        @Test
        @DisplayName("the event plan composes over the described tasks a version that holds their ids")
        void planEventHoldsTheDescribedTasks() {
            var described = describedTasks();
            var taskIds = described.stream().map(PlanTaskRecord::taskId).toList();
            var facts = facts(CompositionEvent.PLAN).tasks(taskIds).build();

            var instance = composed(composer().compose(request(CompositionEvent.PLAN, facts, version1(), List.of(),
                    AT_START)));

            assertAll(
                    () -> assertEquals(2, instance.version(), "the described tasks compose version 2"),
                    () -> assertEquals(CompositionEvent.PLAN, instance.header().event(),
                            "the header records the event plan"),
                    () -> assertEquals(List.of("TASK-001", "TASK-002"), facts.tasks(),
                            "the facts carry the described task ids"),
                    () -> assertEquals(facts.digest(), instance.header().inputs().planFactsDigest(),
                            "the version is composed from the facts with the tasks"),
                    () -> assertNotEquals(facts(CompositionEvent.PLAN).build().digest(),
                            instance.header().inputs().planFactsDigest(),
                            "the task list is counted in the version's inputs"));
        }

        @Test
        @DisplayName("the log line of version 1 carries diff_summary null, that of version 2 the summary against "
                + "version 1")
        void diffSummary() {
            var first = version1();
            var second = composed(composer().compose(request(CompositionEvent.WAIVER, facts().build(),
                    first, List.of(Waiver.met("W-2", "ci_check:build")), AT_START)));

            var firstRecord = CompositionRecord.composed(first, null, PlanFixtures.COMPOSED_AT);
            var secondRecord = CompositionRecord.composed(second, first, PlanFixtures.COMPOSED_AT);
            var secondSummary = Objects.requireNonNull(secondRecord.diffSummary(), "diffSummary");

            assertAll(
                    () -> assertNull(firstRecord.diffSummary(), "version 1 carries no diff summary"),
                    () -> assertTrue(firstRecord.toJson().contains("\"diff_summary\":null"),
                            "the first record writes a null diff_summary"),
                    () -> assertEquals(DiffSummary.between(first.header(), second.header()), secondSummary,
                            "version 2 carries the summary against version 1"),
                    () -> assertEquals(List.of(new WaivedGate("ci_check:build", "W-2")), secondSummary.gatesWaived(),
                            "the summary names the waived gate"),
                    () -> assertTrue(secondRecord.toJson().contains("\"gates_waived\":[{\"gate\":\"ci_check:build\","
                            + "\"waiver_id\":\"W-2\"}]"), "the second record writes the waived gate"));
        }

        @Test
        @DisplayName("the start event has no previous version, every other event needs one")
        void eventAndPrevious() {
            var previous = version1();
            var facts = facts().build();
            var otherPlan = "other-" + CoreGenerators.lowerCaseWords(1, 8).next();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> request(CompositionEvent.START, facts,
                            previous, List.of(), AT_START), "the start event refuses a previous version"),
                    () -> assertThrows(IllegalArgumentException.class, () -> request(CompositionEvent.PLAN, facts,
                            null, List.of(), AT_START), "a non-start event requires a previous version"),
                    () -> assertThrows(IllegalArgumentException.class, () -> request(otherPlan,
                                    CompositionEvent.PLAN, facts, previous, List.of(), AT_START),
                            "an event of another plan is refused"));
        }

        @ParameterizedTest(name = "{0} with {1}")
        @CsvSource({"FALLBACK, returned", "FALLBACK, handed_back", "EMPTY_HARVEST, empty_harvest"})
        @DisplayName("a fallback and an empty harvest are accepted with the post_run fact they compose")
        void postRunMatchesEvent(CompositionEvent event, String postRun) {
            var previous = version1();
            var facts = facts().postRun(postRun).build();

            var request = request(event, facts, previous, List.of(), AT_START);

            assertEquals(postRun, request.facts().postRun(), "the request carries the post_run fact");
        }

        @ParameterizedTest(name = "{0} with {1}")
        @CsvSource(value = {"FALLBACK, -", "FALLBACK, empty_harvest", "EMPTY_HARVEST, -", "EMPTY_HARVEST, returned",
                "PLAN, returned", "WAIVER, handed_back", "REPLAN, empty_harvest", "START, returned"}, nullValues = "-")
        @DisplayName("an event whose post_run fact it does not compose is refused, naming the event and the fact")
        void postRunContradictsEvent(CompositionEvent event, String postRun) {
            var previous = event == CompositionEvent.START ? null : version1();
            var facts = facts().postRun(postRun).build();

            var refused = assertThrows(IllegalArgumentException.class,
                    () -> request(event, facts, previous, List.of(), AT_START),
                    "an event refuses a post_run it does not compose");

            assertAll(
                    () -> assertTrue(refused.getMessage().contains("'" + event.wireName() + "'"),
                            "the refusal names the event"),
                    () -> assertTrue(refused.getMessage().contains(PlanFacts.POST_RUN_FACT),
                            "the refusal names the post_run fact"));
        }
    }

    @Nested
    @DisplayName("Rules")
    class Rules {

        /**
         * A land plan never authors a fix (PM-WATCH-PHASE-89): its instance prunes the fix and loop-back actions of
         * every remediation call with reason {@code land_lane} and binds every call to {@code actions=[retry]}.
         */
        @Test
        @DisplayName("land prunes fix and loop_back of the policy call and binds it to retry")
        void land() {
            var instance = composed(composer().compose(start(facts().lane(Lane.LAND).build())));

            assertAll(
                    () -> assertEquals(List.of(
                                    new PrunedElement(Kind.POLICY_ACTION, REMEDIATION_SITE + "/fix", PruneReason.LAND_LANE,
                                            "lane"),
                                    new PrunedElement(Kind.POLICY_ACTION, REMEDIATION_SITE + "/loop_back",
                                            PruneReason.LAND_LANE, "lane"),
                                    new PrunedElement(Kind.STEP, "default:finalize-step-simplify", PruneReason.LAND_LANE,
                                            "lane")), rulePrunes(instance.header()),
                            "land prunes the fix and loop-back actions"),
                    () -> assertEquals(BoundArgument.fromCompositionRule(new CallValue.EnumList(List.of("retry"))),
                            remediationCall(instance).args().get("actions"),
                            "the land rule binds the call to retry"),
                    () -> assertEquals(new CallValue.EnumList(List.of("retry")),
                            remediationState(instance).paramBindings().get("actions"),
                            "the composed call binds actions to retry"),
                    () -> assertEquals(BoundArgument.fromCompositionRule(new CallValue.IntValue(0)),
                            remediationCall(instance).args().get("fix_budget"),
                            "the land rule binds the fix budget to zero"));
        }

        @Test
        @DisplayName("a request plan keeps fix among the actions of its policy call")
        void requestPlanControl() {
            var instance = version1();

            assertEquals(new CallValue.EnumList(List.of("retry", "fix", "loop_back")),
                    remediationState(instance).paramBindings().get("actions"),
                    "a request plan keeps fix among its actions");
        }

        @Test
        @DisplayName("an empty push remote prunes the remote-bound steps from the step list and keeps the local gate")
        void localOnly() {
            var instance = composed(composer().compose(start(facts().configuration("derived.push_remote", "")
                    .build())));

            assertAll(
                    () -> assertEquals(List.of("default:push", "default:create-pr", "default:ci-verify",
                                    "default:automatic-review", "default:analysis-roundtrip"),
                            rulePrunes(instance.header()).stream().map(PrunedElement::id).toList(),
                            "the remote steps are pruned from the step list"),
                    () -> assertTrue(rulePrunes(instance.header()).stream()
                                    .allMatch(prune -> prune.reason() == PruneReason.LOCAL_ONLY),
                            "every pruned step carries the local-only reason"),
                    () -> assertEquals(List.of("default:finalize-step-simplify", "default:pre-push-quality-gate",
                                    "default:branch-cleanup", "default:lessons-capture", "default:emit-landing",
                                    "default:archive-plan"),
                            instance.header().steps().phase6(),
                            "the local gate and the post-run steps stay"));
        }

        @Test
        @DisplayName("the post-run-only form prunes every step below order 900 and keeps the post-run band")
        void postRun() {
            var instance = composed(composer().compose(request(CompositionEvent.FALLBACK,
                    facts().postRun("returned").build(), version1(), List.of(), AT_START)));

            assertAll(
                    () -> assertEquals(List.of("default:lessons-capture", "default:emit-landing",
                                    "default:archive-plan"), instance.header().steps().phase6(),
                            "the fallback keeps the post-run step band"),
                    () -> assertEquals(8, rulePrunes(instance.header()).size(),
                            "the post-run form prunes eight steps"),
                    () -> assertTrue(rulePrunes(instance.header()).stream().allMatch(prune ->
                                    prune.reason() == PruneReason.RETURNED && "post_run".equals(prune.sourceFact())),
                            "every pruned step names the post_run fact"),
                    () -> assertEquals(PlanFixtures.VERIFICATION_STEPS,
                            instance.header().steps().phase5Verification(),
                            "the verification steps survive the post-run prune"));
        }

        @Test
        @DisplayName("an element two rules prune is listed once, with the reason of the first rule")
        void prunedOnce() {
            var instance = composed(composer().compose(start(facts().lane(Lane.LAND)
                    .posture(PlanInstanceHeader.Posture.MINIMAL).build())));

            assertEquals(List.of(PruneReason.LAND_LANE), instance.header().pruned().stream()
                            .filter(prune -> "default:finalize-step-simplify".equals(prune.id()))
                            .map(PrunedElement::reason).toList(),
                    "the first rule's reason names a twice-pruned element");
        }
    }

    /**
     * The composition reads the realized change (ADR {@code workflow-plan/029}): only the event {@code realized} reads
     * the realized footprint as supplied, so the rule {@code no-code-delta} prunes simplify and the ADR proposal with
     * {@code no_code_delta} there; {@code start}, {@code outline}, {@code plan} and {@code replan} mask it; the operator
     * and post-run events after a version that read one carry it and must supply the same footprint. The facts here
     * set no posture, so the ADR proposal is pruned by no posture rule before {@code no-code-delta}, and the steps
     * name the ADR proposal beside the fixture's steps.
     */
    @Nested
    @DisplayName("Realized change")
    class RealizedChange {

        private static final String SIMPLIFY = "default:finalize-step-simplify";

        private static final String ADR_PROPOSE = "default:adr-propose";

        private static PlanFacts.Builder unpostured() {
            return PlanFacts.builder().lane(Lane.DEEP).configuration("integrations.sonar", "sonarcloud")
                    .configuration("derived.push_remote", "origin");
        }

        private static List<String> documentation() {
            return List.of("doc/" + WorkflowGenerators.identifiers(1, 12).next() + ".adoc",
                    WorkflowGenerators.identifiers(1, 12).next() + ".adoc");
        }

        /** @return the request of the fixture with the ADR proposal among its Phase 6 steps */
        private static CompositionRequest withAdrPropose(CompositionRequest request) {
            var steps = new ArrayList<CompositionRequest.Step>();
            for (var step : request.finalizeSteps()) {
                steps.add(step);
                if ("default:branch-cleanup".equals(step.id())) {
                    steps.add(new CompositionRequest.Step(ADR_PROPOSE, 80));
                }
            }
            return new CompositionRequest(request.planId(), request.event(), request.template(), request.templates(),
                    request.subUnits(), request.facts(), request.configHash(), request.providersDigest(),
                    request.waivers(), request.position(), request.previous(), request.verificationSteps(), steps);
        }

        private static PlanInstance compose(CompositionEvent event, PlanFacts facts, PlanInstance previous) {
            return composed(composer().compose(withAdrPropose(request(event, facts, previous, List.of(),
                    AT_START))));
        }

        private static PlanInstance startVersion() {
            return composed(composer().compose(withAdrPropose(start(unpostured().build()))));
        }

        private static PlanInstance realized(List<String> footprint) {
            return compose(CompositionEvent.REALIZED, unpostured().realizedFootprint(footprint).build(),
                    startVersion());
        }

        private static List<PrunedElement> noCodeDelta(PlanInstance instance) {
            return instance.header().pruned().stream().filter(prune -> prune.reason() == PruneReason.NO_CODE_DELTA)
                    .toList();
        }

        @Test
        @DisplayName("a realized version over a documentation-only footprint prunes simplify and the ADR proposal "
                + "with no_code_delta")
        void realizedPrunesWithoutCode() {
            var facts = unpostured().realizedFootprint(documentation()).build();

            var instance = compose(CompositionEvent.REALIZED, facts, startVersion());

            assertAll(
                    () -> assertEquals(CompositionEvent.REALIZED, instance.header().event(),
                            "the header records the realized event"),
                    () -> assertEquals(List.of(
                                    new PrunedElement(Kind.STEP, SIMPLIFY, PruneReason.NO_CODE_DELTA,
                                            PlanFacts.REALIZED_FOOTPRINT_FACT),
                                    new PrunedElement(Kind.STEP, ADR_PROPOSE, PruneReason.NO_CODE_DELTA,
                                            PlanFacts.REALIZED_FOOTPRINT_FACT)), noCodeDelta(instance),
                            "the two steps are pruned no_code_delta"),
                    () -> assertFalse(instance.header().steps().phase6().contains(SIMPLIFY),
                            "simplify leaves the Phase 6 steps"),
                    () -> assertFalse(instance.header().steps().phase6().contains(ADR_PROPOSE),
                            "the ADR proposal leaves the Phase 6 steps"),
                    () -> assertEquals(facts.realizedFootprintDigest().orElseThrow(),
                            instance.header().inputs().realizedFootprintDigest(),
                            "the header digest is that of the fact read"),
                    () -> assertEquals(facts.digest(), instance.header().inputs().planFactsDigest(),
                            "the plan facts digest is that of the facts read"),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                            "the realized header passes its schema"));
        }

        @Test
        @DisplayName("a realized footprint with a code file keeps simplify and the ADR proposal")
        void realizedWithCodeKeeps() {
            var footprint = new ArrayList<>(documentation());
            footprint.add("src/main/java/" + WorkflowGenerators.identifiers(1, 12).next() + ".java");

            var instance = realized(footprint);

            assertAll(
                    () -> assertEquals(List.of(), noCodeDelta(instance), "a change with code prunes nothing"),
                    () -> assertTrue(instance.header().steps().phase6().containsAll(List.of(SIMPLIFY, ADR_PROPOSE)),
                            "both steps stay among the Phase 6 steps"),
                    () -> assertEquals(PlanFacts.builder().realizedFootprint(footprint).build()
                                    .realizedFootprintDigest().orElseThrow(),
                            instance.header().inputs().realizedFootprintDigest(),
                            "the header digest is that of the fact read"));
        }

        @Test
        @DisplayName("an absent (unreadable) realized footprint keeps both steps and records no digest")
        void realizedWithoutFootprintKeeps() {
            var instance = compose(CompositionEvent.REALIZED, unpostured().build(), startVersion());

            assertAll(
                    () -> assertEquals(List.of(), noCodeDelta(instance), "an absent footprint prunes nothing"),
                    () -> assertTrue(instance.header().steps().phase6().containsAll(List.of(SIMPLIFY, ADR_PROPOSE)),
                            "both steps stay among the Phase 6 steps"),
                    () -> assertNull(instance.header().inputs().realizedFootprintDigest(),
                            "no footprint digest is recorded"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = CompositionEvent.class, names = {"START", "OUTLINE", "PLAN", "REPLAN"})
        @DisplayName("the start, outline, plan and replan versions prune nothing by code delta even when the request "
                + "supplies a footprint")
        void maskingEventsPruneNothing(CompositionEvent event) {
            var facts = unpostured().realizedFootprint(documentation()).build();
            var previous = event == CompositionEvent.START ? null : startVersion();

            var instance = composed(composer().compose(withAdrPropose(request(event, facts, previous, List.of(),
                    AT_START))));

            assertAll(
                    () -> assertEquals(List.of(), noCodeDelta(instance), "the masking event prunes nothing"),
                    () -> assertTrue(instance.header().steps().phase6().containsAll(List.of(SIMPLIFY, ADR_PROPOSE)),
                            "both steps stay among the Phase 6 steps"),
                    () -> assertNull(instance.header().inputs().realizedFootprintDigest(),
                            "a masking event records no footprint digest"),
                    () -> assertEquals(facts.withoutRealizedFootprint().digest(),
                            instance.header().inputs().planFactsDigest(),
                            "the plan facts digest is over the masked facts"));
        }

        @Test
        @DisplayName("a change_type of analysis prunes nothing: the change type is no fact")
        void changeTypeAnalysisPrunesNothing() {
            var footprint = new ArrayList<>(documentation());
            footprint.add("src/main/java/" + WorkflowGenerators.identifiers(1, 12).next() + ".java");
            // "change_type" and "analysis" are the removed fact and its exempting value, the contract of this control
            var facts = unpostured().configuration("change_type", "analysis").realizedFootprint(footprint).build();

            var instance = compose(CompositionEvent.REALIZED, facts, startVersion());

            assertAll(
                    () -> assertEquals(List.of(), rulePrunes(instance.header()),
                            "a change type of analysis prunes nothing"),
                    () -> assertTrue(instance.header().steps().phase6().contains(SIMPLIFY),
                            "simplify stays among the Phase 6 steps"));
        }

        @Test
        @DisplayName("a waiver after the realized version keeps the prunes when it supplies the same footprint")
        void waiverCarriesTheFootprint() {
            var footprint = documentation();
            var realized = realized(footprint);

            var waived = compose(CompositionEvent.WAIVER, unpostured().realizedFootprint(footprint).build(),
                    realized);

            assertAll(
                    () -> assertEquals(noCodeDelta(realized), noCodeDelta(waived),
                            "the waiver keeps the no_code_delta prunes"),
                    () -> assertEquals(realized.header().inputs().realizedFootprintDigest(),
                            waived.header().inputs().realizedFootprintDigest(),
                            "the waiver carries the footprint digest"),
                    () -> assertEquals(3, waived.version(), "the waiver composes version 3"));
        }

        @Test
        @DisplayName("a waiver after the realized version is refused when its footprint is missing or differs")
        void waiverWithoutTheFootprintRefused() {
            var realized = realized(documentation());
            var missing = unpostured().build();
            var differing = unpostured().realizedFootprint(documentation()).build();

            var refusedMissing = assertThrows(IllegalArgumentException.class, () -> request(CompositionEvent.WAIVER,
                    missing, realized, List.of(), AT_START), "a waiver without the footprint is refused");
            var refusedDiffering = assertThrows(IllegalArgumentException.class, () -> request(
                            CompositionEvent.WAIVER, differing, realized, List.of(), AT_START),
                    "a waiver with another footprint is refused");

            assertAll(
                    () -> assertTrue(refusedMissing.getMessage().contains(PlanFacts.REALIZED_FOOTPRINT_FACT),
                            "the refusal names the realized footprint"),
                    () -> assertTrue(refusedDiffering.getMessage().contains(
                                    Objects.requireNonNull(realized.header().inputs().realizedFootprintDigest())),
                            "the refusal names the digest read before"));
        }

        @Test
        @DisplayName("a waiver after a version that read no footprint is accepted and prunes nothing by code delta")
        void waiverAfterUnreadFootprintControl() {
            var waived = compose(CompositionEvent.WAIVER, unpostured().realizedFootprint(documentation()).build(),
                    startVersion());

            assertAll(
                    () -> assertEquals(List.of(), noCodeDelta(waived), "the waiver reads no footprint"),
                    () -> assertNull(waived.header().inputs().realizedFootprintDigest(),
                            "the waiver records no footprint digest"));
        }

        @Test
        @DisplayName("a replan after the realized version restores simplify and the ADR proposal")
        void replanRestores() {
            var footprint = documentation();
            var realized = realized(footprint);

            var replanned = compose(CompositionEvent.REPLAN, unpostured().realizedFootprint(footprint).build(),
                    realized);

            assertAll(
                    () -> assertEquals(List.of(), noCodeDelta(replanned), "the replan prunes nothing by code delta"),
                    () -> assertTrue(replanned.header().steps().phase6().containsAll(List.of(SIMPLIFY, ADR_PROPOSE)),
                            "both steps return to the Phase 6 steps"),
                    () -> assertNull(replanned.header().inputs().realizedFootprintDigest(),
                            "the replan records no footprint digest"));
        }

        @Test
        @DisplayName("the lane rule composes before no-code-delta at the realized event, so it names simplify")
        void otherRulesComposeAsBefore() {
            var facts = unpostured().lane(Lane.LAND).realizedFootprint(documentation()).build();

            var instance = compose(CompositionEvent.REALIZED, facts, startVersion());
            var stepPrunes = instance.header().pruned().stream().filter(prune -> prune.element() == Kind.STEP)
                    .toList();

            assertEquals(List.of(new PrunedElement(Kind.STEP, SIMPLIFY, PruneReason.LAND_LANE, "lane"),
                            new PrunedElement(Kind.STEP, ADR_PROPOSE, PruneReason.NO_CODE_DELTA,
                                    PlanFacts.REALIZED_FOOTPRINT_FACT)), stepPrunes,
                    "the land rule wins simplify, no-code-delta the ADR");
        }
    }

    @Nested
    @DisplayName("Waivers")
    class Waivers {

        @Test
        @DisplayName("a raise binds the budget of its policy with the waiver as the source")
        void raise() {
            var raised = Generators.integers(4, 5).next();
            var instance = composed(composer().compose(request(CompositionEvent.WAIVER, facts().build(),
                    version1(), List.of(Waiver.raise("W-1", "fix_budget:ci-failure", raised)), AT_START)));

            assertAll(
                    () -> assertEquals(BoundArgument.fromWaiver(new CallValue.IntValue(raised), "W-1"),
                            remediationCall(instance).args().get("fix_budget"),
                            "the waiver binds the fix budget of its policy"),
                    () -> assertEquals(new CallValue.IntValue(raised),
                            remediationState(instance).paramBindings().get("fix_budget"),
                            "the composed call binds the raised fix budget"),
                    () -> assertEquals(BoundArgument.fromTemplate(new CallValue.IntValue(1), TEMPLATE_FILE),
                            remediationCall(instance).args().get("retry_budget"),
                            "the call keeps the template retry budget"));
        }

        @Test
        @DisplayName("a raise of another policy binds nothing at this call")
        void raiseOfAnotherPolicy() {
            var instance = composed(composer().compose(request(CompositionEvent.WAIVER, facts().build(),
                    version1(), List.of(Waiver.raise("W-1", "fix_budget:qgate-findings",
                            Generators.integers(4, 5).next())), AT_START)));

            assertEquals(BoundArgument.fromTemplate(new CallValue.IntValue(3), TEMPLATE_FILE),
                    remediationCall(instance).args().get("fix_budget"),
                    "a raise of another policy binds nothing here");
        }

        @Test
        @DisplayName("a met waiver marks its gate waived with the waiver id")
        void met() {
            var instance = composed(composer().compose(request(CompositionEvent.WAIVER, facts().build(),
                    version1(), List.of(Waiver.met("W-2", "ci_check:build")), AT_START)));

            assertEquals(List.of(new WaivedGate("ci_check:build", "W-2")), instance.header().waivedGates(),
                    "a met waiver marks its gate waived");
        }

        @Test
        @DisplayName("a raise needs a ceiling and a met waiver takes none")
        @SuppressWarnings("java:S5778") // each lambda is one constructor call; its arguments are the case table
        void waiverShape() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new Waiver("W-1", "fix_budget:x",
                            Waiver.Mode.RAISE, null), "a raise without a ceiling is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Waiver("W-1", "ci_check:build",
                                    Waiver.Mode.MET, Generators.integers(1, 10).next()),
                            "a met waiver refuses a raised value"),
                    () -> assertNull(Waiver.met("W-1", "ci_check:build").value(), "a met waiver carries no value"),
                    () -> assertEquals(Optional.of(Waiver.Mode.RAISE), Waiver.Mode.fromWireName("raise"),
                            "the wire name raise maps to the raise mode"),
                    () -> assertEquals(Optional.empty(), Waiver.met("W-1", "ci_check:build").raisedUnit(),
                            "a met waiver carries no raised unit"));
        }
    }

    /**
     * The plan behaviour axes (PM-WF-25): the asking call site of the template calls the variant the nearest level
     * binds, else the shipped plan default, and every other variant of the axis is a pruned call with the reason
     * {@code plan_default} and the binding level as source fact; an override of the plan composes the version after
     * the one in force, unless it would not contain the plan's position. The binding cases compose without rules,
     * because the rules are not what these cases examine; with the shipped rules a variant that does not merge itself
     * composes as well, the engine settling the pruned merge execution (the cases of {@link MergeByOperator}).
     */
    @Nested
    @DisplayName("Axes")
    class Axes {

        private static final InstancePosition IN_MERGE_QUEUE = InstancePosition.at("finalize.merge-queue-wait");

        @Test
        @DisplayName("an axis set at plan, project and machine level binds the plan's variant and prunes the others "
                + "as calls with plan_default")
        void everyLevel() {
            var instance = composed(composerWithoutRules().compose(start(askingAtEveryLevel().build())));

            assertAll(
                    () -> assertEquals(EVERY_PHASE, askingCallee(instance),
                            "the plan level binds the every-phase variant"),
                    () -> assertEquals(List.of(planDefault(KEY_POINTS, "plan.axes.asking"),
                                    planDefault(QUESTIONS_ONLY, "plan.axes.asking")), instance.header().pruned(),
                            "the unbound variants are pruned as plan defaults"),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                            "the header with pruned variants passes its schema"),
                    () -> assertTrue(instance.header().inputs().templates().stream().map(UnitReference::unit)
                            .toList().contains(EVERY_PHASE), "the bound variant is among the templates"),
                    () -> assertFalse(instance.header().inputs().templates().stream().map(UnitReference::unit)
                                    .anyMatch(unit -> KEY_POINTS.equals(unit) || QUESTIONS_ONLY.equals(unit)),
                            "the other variants compose no template file"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanFacts.Level.class, names = {"PLAN", "PROJECT", "MACHINE"})
        @DisplayName("a level that alone sets the axis binds its variant, the machine's among them")
        void oneLevel(PlanFacts.Level level) {
            var instance = composed(composerWithoutRules().compose(start(asking(level, KEY_POINTS).build())));
            var source = level.wireName() + ".axes.asking";

            assertAll(
                    () -> assertEquals(KEY_POINTS, askingCallee(instance),
                            "the level alone binds the key-points variant"),
                    () -> assertEquals(List.of(planDefault(EVERY_PHASE, source), planDefault(QUESTIONS_ONLY, source)),
                            instance.header().pruned(),
                            "the other variants are pruned at the same level"));
        }

        @ParameterizedTest(name = "{0} waits after {1}")
        @CsvSource(delimiter = ';', value = {"ask.key-points;''", "ask.questions-only;''",
                "ask.every-phase;init,refine,plan,execute"})
        @DisplayName("an asking variant declaring its shipped wait_after, the empty list among them, compiles against"
                + " the asking schema and binds")
        void shippedWaitAfterBinds(String variant, String waitAfter) {
            var definition = PlanFixtures.subUnits().stream().map(CompositionRequest.SubUnit::definition)
                    .filter(unit -> variant.equals(unit.id())).findFirst().orElseThrow();
            var expected = waitAfter.isEmpty() ? List.<String>of() : List.of(waitAfter.split(","));

            var instance = composed(composerWithoutRules().compose(start(asking(PlanFacts.Level.PLAN, variant)
                    .build())));

            assertAll(
                    () -> assertEquals(new CallValue.EnumList(expected),
                            definition.declarations().get(DeclarationBounds.WAIT_AFTER).value(),
                            "the shipped wait_after compiles as declared"),
                    () -> assertEquals(List.of(), DeclarationBounds.check(definition),
                            "the variant's declarations pass the bounds check"),
                    () -> assertEquals(variant, askingCallee(instance), "the shipped variant itself is bound"));
        }

        @Test
        @DisplayName("the project's value wins over the machine's")
        void projectOverMachine() {
            var instance = composed(composerWithoutRules().compose(start(asking(PlanFacts.Level.PROJECT, EVERY_PHASE)
                    .axis(PlanFacts.Axis.ASKING, PlanFacts.Level.MACHINE, KEY_POINTS).build())));

            assertAll(
                    () -> assertEquals(EVERY_PHASE, askingCallee(instance),
                            "the project value wins over the machine's"),
                    () -> assertEquals(List.of(planDefault(KEY_POINTS, "project.axes.asking"),
                                    planDefault(QUESTIONS_ONLY, "project.axes.asking")), instance.header().pruned(),
                            "the machine variant is pruned as a plan default"));
        }

        @Test
        @DisplayName("where no level sets the axis, the shipped plan default stays bound")
        void shippedDefault() {
            var instance = version1();

            assertAll(
                    () -> assertEquals(QUESTIONS_ONLY, askingCallee(instance),
                            "the shipped default binds the questions-only variant"),
                    () -> assertEquals(List.of(planDefault(EVERY_PHASE, "shipped.axes.asking"),
                                    planDefault(KEY_POINTS, "shipped.axes.asking")), instance.header().pruned(),
                            "the other shipped variants are pruned"));
        }

        @Test
        @DisplayName("an override of the plan composes the override version, which binds the plan's new variant")
        void override() {
            var instance = composed(composerWithoutRules().compose(request(CompositionEvent.OVERRIDE,
                    asking(PlanFacts.Level.PLAN, EVERY_PHASE).build(), version1(), List.of(), AT_START)));

            assertAll(
                    () -> assertEquals(2, instance.version(), "the override composes version 2"),
                    () -> assertEquals(CompositionEvent.OVERRIDE, instance.header().event(),
                            "the header records the override event"),
                    () -> assertEquals(CompositionEvent.Trigger.OPERATOR, instance.header().event().trigger(),
                            "an override carries the operator trigger"),
                    () -> assertEquals(EVERY_PHASE, askingCallee(instance),
                            "the override binds the new every-phase variant"),
                    () -> assertEquals(List.of(planDefault(KEY_POINTS, "plan.axes.asking"),
                                    planDefault(QUESTIONS_ONLY, "plan.axes.asking")), instance.header().pruned(),
                            "the replaced variants are pruned as defaults"));
        }

        @Test
        @DisplayName("an override whose version would not contain the position is refused position_not_contained")
        void overrideOutsidePosition() {
            var refused = refused(composer().compose(request(CompositionEvent.OVERRIDE,
                    asking(PlanFacts.Level.PLAN, EVERY_PHASE).build(), version1(), List.of(), IN_MERGE_QUEUE)));

            assertAll(
                    () -> assertEquals(Refusal.POSITION_NOT_CONTAINED, refused.refusal(),
                            "the override is refused position_not_contained"),
                    () -> assertTrue(refused.violations().getFirst().contains("finalize.merge-queue-wait"),
                            "the violation names the merge-queue-wait state"));
        }

        @Test
        @DisplayName("an override to a variant that merges by itself keeps the position and is composed")
        void overrideInsidePositionControl() {
            var instance = composed(composer().compose(request(CompositionEvent.OVERRIDE,
                    asking(PlanFacts.Level.PLAN, QUESTIONS_ONLY).build(), version1(), List.of(), IN_MERGE_QUEUE)));

            assertAll(
                    () -> assertEquals(2, instance.version(), "the merging override composes version 2"),
                    () -> assertTrue(instance.unit().states().containsKey("finalize.merge-queue-wait"),
                            "the merge queue state survives the override"),
                    () -> assertEquals(List.of(), rulePrunes(instance.header()),
                            "the merging override prunes no rule"));
        }

        @Test
        @DisplayName("plan_facts_digest changes with the plan's overrides.json and stays for the same document")
        void overridesInDigest() {
            var first = """
                    {"format_version":1,"revision":1,"roles":{},"axes":{"asking":"ask.every-phase"}}""";
            var second = """
                    {"format_version":1,"revision":2,"roles":{},"axes":{"asking":"ask.every-phase"}}""";

            var withFirst = version(facts().overrides(first).build());
            var withFirstAgain = version(facts().overrides(first).build());
            var withSecond = version(facts().overrides(second).build());
            var without = version(facts().build());

            assertAll(
                    () -> assertEquals(withFirst, withFirstAgain,
                            "the same overrides document keeps its digest"),
                    () -> assertNotEquals(withFirst, withSecond,
                            "a new revision changes the plan facts digest"),
                    () -> assertNotEquals(withFirst, without,
                            "a document without overrides has another digest"));
        }

        private static String version(PlanFacts facts) {
            return composed(composer().compose(start(facts))).header().inputs().planFactsDigest();
        }
    }

    /**
     * The shipped rule {@code merge-by-operator}: an asking variant that declares {@code self_merge = false} loses the
     * merge execution, the states {@code finalize.merge-dispatch}, {@code finalize.merge-queue-wait} and
     * {@code finalize.merge-queue-exit}, and composes: the {@code pass} of {@code finalize.merge-barrier} into the
     * pruned dispatch is settled by the prune record, and the barrier's {@code pass_hand_back} leaves the merge to the
     * operator. One that merges by itself keeps the merge execution.
     */
    @Nested
    @DisplayName("Merge by operator")
    class MergeByOperator {

        private static final List<String> MERGE_EXECUTION = List.of("finalize.merge-dispatch",
                "finalize.merge-queue-wait", "finalize.merge-queue-exit");

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ask.every-phase", "ask.key-points"})
        @DisplayName("a variant that leaves the merge to the operator loses the merge execution behind the merge"
                + " barrier, lists it merge_by_operator, and verifies")
        void selfMergeFalse(String variant) {
            var instance = composed(composer().compose(start(asking(PlanFacts.Level.PLAN, variant).build())));

            assertAll(
                    () -> MERGE_EXECUTION.forEach(state -> assertFalse(instance.unit().states().containsKey(state),
                            "no merge execution state is composed")),
                    () -> assertEquals(MERGE_EXECUTION.stream().map(state -> new PrunedElement(Kind.STATE, state,
                                    PruneReason.MERGE_BY_OPERATOR, "axes.asking")).toList(),
                            rulePrunes(instance.header()),
                            "the merge execution is pruned by the operator rule"),
                    () -> assertTrue(instance.unit().states().keySet().containsAll(List.of("finalize.merge-gate",
                                    "finalize.merge-barrier", "finalize.hand-back")),
                            "the merge barrier and hand-back stay composed"),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                            "the variant with the merge pruned verifies"));
        }

        @Test
        @DisplayName("a variant that merges by itself keeps the merge execution")
        void selfMergeTrueControl() {
            var instance = composed(composer().compose(start(asking(PlanFacts.Level.PLAN, QUESTIONS_ONLY)
                    .build())));

            assertAll(
                    () -> assertTrue(instance.unit().states().keySet().containsAll(MERGE_EXECUTION),
                            "a self-merging variant keeps the merge execution"),
                    () -> assertEquals(List.of(), rulePrunes(instance.header()),
                            "a self-merging variant prunes no state"));
        }
    }

    /**
     * The lane routes at the {@code outline} event, over the merged plan unit of the invariant fixtures, which holds
     * both lanes: a {@code deep} version prunes exactly the light route with {@code other_lane}, a {@code light} version
     * keeps the deep route its escalation reaches, and the shared states before the split survive in both; the
     * {@code start} event prunes nothing by lane.
     */
    @Nested
    @DisplayName("Lane routes")
    class LaneRoutes {

        private static final InstancePosition AT_INIT = InstancePosition.of("phase-1-init", "init.begin");

        private static PlanFacts factsOf(Lane lane) {
            return facts().lane(lane).build();
        }

        private static CompositionResult atStart(Lane lane, List<InvariantFixtures.Mutation> mutations) {
            return PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(CompositionEvent.START,
                    factsOf(lane), null, AT_INIT, mutations));
        }

        /** @return version 1 of the passing units, the version in force at the outline event */
        private static PlanInstance mergedVersion1(Lane lane) {
            return composed(atStart(lane, List.of()));
        }

        private static CompositionResult atOutline(Lane lane, String position,
                List<InvariantFixtures.Mutation> mutations) {
            return PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(CompositionEvent.OUTLINE,
                    factsOf(lane), mergedVersion1(lane), InstancePosition.of("phase-3-outline", position),
                    mutations));
        }

        @ParameterizedTest(name = "lane {0}")
        @EnumSource(value = Lane.class, names = {"DEEP", "LIGHT"})
        @DisplayName("the same template at start, where the lane is not yet pruned by, prunes nothing by lane")
        void startPrunesNothingByLane(Lane lane) {
            var instance = mergedVersion1(lane);
            var template = InvariantFixtures.passingUnits(UnitOrigin.PROJECT).get("plan");

            assertAll(
                    () -> assertEquals(template.states().keySet(), instance.unit().states().keySet(),
                            "the template's states survive at the start event"),
                    () -> assertEquals(List.of(), otherLane(instance.header()),
                            "the start event prunes nothing by lane"));
        }

        @Test
        @DisplayName("a light version of a template whose light gate lacks the ratchet is refused with INV-INIT-2")
        void lightWithoutRatchetRefused() {
            var refused = refused(atOutline(Lane.LIGHT, "outline.light",
                    List.of(InvariantFixtures.WITHOUT_RATCHET)));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "the light version without the ratchet is refused"),
                    () -> assertTrue(refused.violations().contains("INV-INIT-2 in 'outline.light-gate': the ratchet"
                            + " transition 'deep' -> 'outline.escalate-exit' of 'outline.light-gate' is"
                            + " missing"), "the violations name the missing ratchet"));
        }

        @Test
        @DisplayName("version 1 of a template whose light gate lacks the ratchet is refused with INV-INIT-2, since the"
                + " lane is not yet pruned by at start")
        void startWithoutRatchetRefused() {
            var refused = refused(atStart(Lane.DEEP, List.of(InvariantFixtures.WITHOUT_RATCHET)));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "the start version without the ratchet is refused"),
                    () -> assertTrue(refused.violations().contains("INV-INIT-2 in 'outline.light-gate': the ratchet"
                            + " transition 'deep' -> 'outline.escalate-exit' of 'outline.light-gate' is"
                            + " missing"), "the violations name the missing ratchet"));
        }

        @Test
        @DisplayName("a deep version of a template whose light gate lacks the ratchet owes no ratchet, and the light"
                + " route the removal opens is refused with INV-OUTLINE-2 instead")
        void deepWithoutRatchetOwesNoRatchet() {
            var refused = refused(atOutline(Lane.DEEP, "outline.deep", List.of(InvariantFixtures.WITHOUT_RATCHET)));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "the deep version is refused for the opened route"),
                    () -> assertTrue(refused.violations().stream().anyMatch(violation -> violation.startsWith(
                            "INV-OUTLINE-2 in 'outline.light-gate'")), "the violations name INV-OUTLINE-2"),
                    () -> assertFalse(refused.violations().stream()
                                    .anyMatch(violation -> violation.startsWith("INV-INIT-2")),
                            "no violation names INV-INIT-2"));
        }
    }

    /**
     * The per-lane rework of the plan unit's phase calls, over {@code plan/per-lane-rework.pmwf}: a {@code deep}
     * version prunes the light call states and the light outline route with {@code other_lane} while its own calls keep
     * routing their rework to {@code outline.deep}, a {@code light} version keeps both routes and routes the light
     * calls' rework to the light envelope {@code outline.light}.
     */
    @Nested
    @DisplayName("Per-lane rework")
    class PerLaneRework {

        private static final InstancePosition AT_INIT = InstancePosition.at("init.ready");

        private static PlanFacts factsOf(Lane lane) {
            return facts().lane(lane).build();
        }

        private static PlanInstance version1(Lane lane) {
            return composed(PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(
                    CompositionEvent.START, factsOf(lane), null, AT_INIT)));
        }

        private static PlanInstance outline(Lane lane) {
            return composed(PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(
                    CompositionEvent.OUTLINE, factsOf(lane), version1(lane),
                    InstancePosition.at(lane == Lane.DEEP ? "outline.deep" : "outline.light"))));
        }

        @Test
        @DisplayName("a deep version prunes the light call states and the light outline route with other_lane, keeps"
                + " its own calls' rework on outline.deep, and verifies")
        void deepPrunesLightCalls() {
            var instance = outline(Lane.DEEP);

            assertAll(
                    () -> assertEquals(CompositionEvent.OUTLINE, instance.header().event(),
                            "the outline event composes the deep version"),
                    () -> assertEquals(List.of("outline.light", "outline.light-gate", "outline.light-approve",
                                    "phases.plan-light", "phases.execute-light"),
                            otherLane(instance.header()).stream().map(PrunedElement::id).toList(),
                            "the deep version prunes every light call state"),
                    () -> assertTrue(instance.unit().states().keySet().containsAll(List.of("phases.plan",
                                    "phases.execute", "outline.deep", "refine.analyze")),
                            "the deep route keeps its own call states"),
                    () -> assertTrue(routes(instance, "phases.plan", "fix_requested", "outline.deep"),
                            "the deep plan call re-enters the deep authoring entry"),
                    () -> assertTrue(routes(instance, "phases.execute", "loop_back", "outline.deep"),
                            "the deep execute call re-enters the deep authoring entry"),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                            "the deep per-lane version verifies"));
        }

        @Test
        @DisplayName("a light version keeps both routes and routes the light calls' rework to outline.light")
        void lightKeepsBothRoutes() {
            var instance = outline(Lane.LIGHT);

            assertAll(
                    () -> assertEquals(List.of(), otherLane(instance.header()),
                            "the light version prunes no state by lane"),
                    () -> assertTrue(routes(instance, "phases.plan", "fix_requested", "outline.deep"),
                            "the deep call state keeps its own rework entry"),
                    () -> assertTrue(routes(instance, "phases.plan-light", "fix_requested", "outline.light"),
                            "the light plan call re-enters the light authoring entry"),
                    () -> assertTrue(routes(instance, "phases.execute-light", "loop_back", "outline.light"),
                            "the light execute call re-enters the light authoring entry"),
                    () -> assertTrue(routes(instance, "outline.light-approve", "revise", "outline.light"),
                            "the revise answer re-enters the light envelope"),
                    () -> assertTrue(routes(instance, "outline.light-gate", "deep", "refine.analyze"),
                            "the light gate escalates into refine.analyze"),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                            "the light per-lane version verifies"));
        }
    }

    /**
     * The version as the set of files the specification states: the plan unit's file and one file per composed phase
     * sub-workflow and bound axis variant, all named by the header by digest, a pruned call composing no file.
     */
    @Nested
    @DisplayName("Composed set")
    class ComposedSet {

        private static final InstancePosition AT_INIT = InstancePosition.of("phase-1-init", "init.begin");

        private static PlanInstance merged() {
            return composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(CompositionEvent.START,
                    facts().build(), null, AT_INIT, List.of())));
        }

        private static PlanInstance perLane(CompositionEvent event, Lane lane, String position) {
            var previous = event == CompositionEvent.START ? null
                    : composed(PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(
                    CompositionEvent.START, facts().lane(lane).build(), null, InstancePosition.at("init.ready"))));
            return composed(PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(event,
                    facts().lane(lane).build(), previous, InstancePosition.at(position))));
        }

        @Test
        @DisplayName("the header names the plan unit's file and one composed file per phase unit, each by the digest "
                + "of its text, and the version composes exactly those files")
        void headerNamesTheSet() {
            var instance = merged();
            var composedUnits = instance.header().inputs().templates().stream()
                    .filter(reference -> reference.file() != null && reference.file().startsWith("instance/"))
                    .toList();

            assertAll(
                    () -> assertEquals(PlanInstanceStore.versionPath(1), composedUnits.getFirst().file(),
                            "the first composed file is the version path"),
                    () -> assertTrue(composedUnits.size() > 2, "the header names more than two composed files"),
                    () -> composedUnits.stream().skip(1).forEach(reference ->
                            assertEquals(reference.digest(), instance.composed(reference.unit()).orElseThrow()
                                    .digest(), "each composed file matches its header digest")),
                    () -> assertEquals(instance.units().size(), composedUnits.size() - 1,
                            "the header names every composed file"),
                    () -> instance.units().forEach(unit -> assertEquals(PlanFacts.sha256(unit.text()),
                            unit.digest(), "each composed unit carries the digest of its text")),
                    () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                            "the composed set passes the header schema"));
        }

        @Test
        @DisplayName("a composed phase file keeps the id, type, entries and exits of its template, repeats the "
                + "version, and carries no instance line")
        void phaseFileKeepsItsTemplate() {
            var instance = merged();
            var phase = instance.units().stream().filter(unit -> unit.unit().startsWith("phase-")).findFirst()
                    .orElseThrow();
            var template = InvariantFixtures.passingUnits(UnitOrigin.PROJECT).get(phase.unit());

            assertAll(
                    () -> assertEquals(template.id(), phase.definition().id(),
                            "the phase file keeps the template id"),
                    () -> assertEquals(template.scope(), phase.definition().scope(),
                            "the phase file keeps the template scope"),
                    () -> assertEquals(template.entryBindings(), phase.definition().entryBindings(),
                            "the phase file keeps the entry bindings"),
                    () -> assertEquals(template.frontmatter().entries(), phase.definition().frontmatter().entries(),
                            "the phase file keeps the template entries"),
                    () -> assertEquals(template.frontmatter().exits(), phase.definition().frontmatter().exits(),
                            "the phase file keeps the template exits"),
                    () -> assertEquals(UnitType.SUBWORKFLOW, phase.definition().frontmatter().type(),
                            "the phase file declares a sub-workflow unit"),
                    () -> assertEquals(1, phase.version(), "the phase file repeats version 1"),
                    () -> assertNull(phase.definition().instance(), "a composed phase file has no instance line"),
                    () -> assertTrue(phase.text().startsWith("---\n"), "the phase file opens with frontmatter"),
                    () -> assertTrue(phase.text().contains("version 1 format 1"),
                            "the phase file's header names version 1"));
        }

        @Test
        @DisplayName("a pruned call composes no file: the light calls of a deep version have neither a call state nor "
                + "a file, and a light version keeps both routes and their files")
        void prunedCallComposesNoFile() {
            var deep = perLane(CompositionEvent.OUTLINE, Lane.DEEP, "outline.deep");
            var light = perLane(CompositionEvent.OUTLINE, Lane.LIGHT, "outline.light");

            assertAll(
                    () -> assertFalse(deep.unit().states().containsKey("phases.plan-light"),
                            "a deep version drops the light call state"),
                    () -> assertTrue(deep.composed("phase-plan-light").isEmpty(),
                            "the deep version composes no light plan"),
                    () -> assertTrue(deep.composed("phase-execute-light").isEmpty(),
                            "the deep version composes no light execute"),
                    () -> assertTrue(deep.composed("phase-plan").isPresent(),
                            "the deep version composes its plan phase"),
                    () -> assertTrue(light.composed("phase-plan-light").isPresent(),
                            "the light version composes the light plan"),
                    () -> assertTrue(light.composed("phase-execute-light").isPresent(),
                            "the light version composes light execute"),
                    () -> assertEquals(deep.units().size() + 2, light.units().size(),
                            "the light version has two more files"));
        }

        @Test
        @DisplayName("the shared states before the lane split survive in both lanes' versions, and only the other "
                + "lane's call states are pruned")
        void sharedStatesSurvive() {
            var deep = perLane(CompositionEvent.OUTLINE, Lane.DEEP, "outline.deep");
            var light = perLane(CompositionEvent.OUTLINE, Lane.LIGHT, "outline.light");

            assertAll(
                    () -> assertTrue(deep.unit().states().containsKey("refine.analyze"),
                            "the deep version keeps its deep entry"),
                    () -> assertTrue(light.unit().states().containsKey("refine.analyze"),
                            "the light version keeps its escalation target"),
                    () -> assertTrue(deep.unit().states().containsKey("outline.deep"),
                            "the deep version keeps the deep route"),
                    () -> assertTrue(light.unit().states().containsKey("outline.deep"),
                            "the light version keeps the deep route"),
                    () -> assertTrue(light.unit().states().containsKey("phases.execute-light"),
                            "the light version keeps its execute call"),
                    () -> assertFalse(deep.unit().states().containsKey("phases.execute-light"),
                            "the deep version prunes the light execute call"));
        }

        @Test
        @DisplayName("a state pruned inside a composed unit has no state in its file, is listed in the header and is "
                + "reported not_in_plan")
        void prunedStateInsideAComposedUnit() {
            var rules = ((CompositionRules.Loaded) CompositionRules.parse("""
                    {"format_version": 1, "revision": "t1", "rules": [
                      {"id": "prune-a-nested-state",
                       "when": {"fact": "lane", "equals": "deep"},
                       "then": {"prune": [{"element": "state", "id": "execute.deliverable-build",
                                           "reason": "other_lane"}]}}]}
                    """.getBytes(StandardCharsets.UTF_8))).rules();
            var instance = composed(PlanFixtures.mergedComposer(rules).compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null, AT_INIT, List.of())));
            var phase = instance.composed("phase-5-execute").orElseThrow();
            var prunedState = PlanProcessStates.derive(instance, List.of()).stream()
                    .filter(node -> "execute.deliverable-build".equals(node.node())).findFirst().orElseThrow();

            assertAll(
                    () -> assertFalse(phase.definition().states().containsKey("execute.deliverable-build"),
                            "the phase file holds no pruned nested state"),
                    () -> assertTrue(instance.header().pruned().stream().anyMatch(pruned ->
                                    pruned.element() == PrunedElement.Kind.STATE
                                            && "execute.deliverable-build".equals(pruned.id())
                                            && pruned.reason() == PruneReason.OTHER_LANE),
                            "the header lists the nested prune other_lane"),
                    () -> assertEquals(PlanProcessStates.State.NOT_IN_PLAN, prunedState.state(),
                            "the pruned nested state is not in this plan"),
                    () -> assertEquals("not_in_plan", prunedState.state().wireName(),
                            "a pruned state yields the specification's wire value"),
                    () -> assertEquals("other_lane", prunedState.reason(),
                            "the pruned state names its prune reason"));
        }

        @Test
        @DisplayName("a call prune on an entry-bound call state is ignored: the call stays and its callee is composed")
        void entryBoundCallSurvivesAPrune() {
            var rules = ((CompositionRules.Loaded) CompositionRules.parse("""
                    {"format_version": 1, "revision": "t3", "rules": [
                      {"id": "prune-an-entry-call",
                       "when": {"fact": "lane", "equals": "deep"},
                       "then": {"prune": [{"element": "call", "id": "execute.land-entry/land",
                                           "reason": "other_lane"}]}}]}
                    """.getBytes(StandardCharsets.UTF_8))).rules();
            var instance = composed(PlanFixtures.mergedComposer(rules).compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null, AT_INIT, List.of())));
            var phase = instance.composed("phase-5-execute").orElseThrow();

            assertAll(
                    () -> assertTrue(phase.definition().states().containsKey("execute.land-entry"),
                            "the entry-bound call state stays"),
                    () -> assertTrue(instance.composed("land").isPresent(), "the callee land is composed"),
                    () -> assertFalse(instance.header().pruned().stream()
                                    .anyMatch(pruned -> "execute.land-entry/land".equals(pruned.id())),
                            "the header lists no prune of the call"));
        }

        @Test
        @DisplayName("a call the lane prunes reaches nothing, so a request that omits its callee still composes")
        void prunedCallWithOmittedCalleeComposes() {
            var start = composed(PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(
                    CompositionEvent.START, facts().lane(Lane.DEEP).build(), null, InstancePosition.at("init.ready"))));
            var outline = PlanFixtures.perLaneRequest(CompositionEvent.OUTLINE, facts().lane(Lane.DEEP).build(),
                    start, InstancePosition.at("outline.deep"));
            var withoutLightCalves = outline.subUnits().stream().filter(subUnit ->
                    !"phase-plan-light".equals(subUnit.definition().id())
                            && !"phase-execute-light".equals(subUnit.definition().id())).toList();
            var instance = composed(PlanFixtures.perLaneComposer().compose(new CompositionRequest(
                    outline.planId(), outline.event(), outline.template(), outline.templates(), withoutLightCalves,
                    outline.facts(), outline.configHash(), outline.providersDigest(), outline.waivers(),
                    outline.position(), outline.previous(), outline.verificationSteps(), outline.finalizeSteps())));

            assertAll(
                    () -> assertFalse(instance.unit().states().containsKey("phases.plan-light"),
                            "the pruned light plan call is gone"),
                    () -> assertTrue(instance.composed("phase-plan-light").isEmpty(),
                            "no light plan file is composed"),
                    () -> assertTrue(instance.composed("phase-execute-light").isEmpty(),
                            "no light execute file is composed"),
                    () -> assertTrue(instance.composed("phase-plan").isPresent(), "the deep plan file is composed"),
                    () -> assertFalse(instance.header().inputs().subUnits().stream()
                                    .anyMatch(reference -> "phase-plan-light".equals(reference.unit())),
                            "the header names no light plan sub-unit"));
        }

        @Test
        @DisplayName("a prune never removes a state an entry binds to, so a composed file keeps every entry")
        void entryStatesSurviveAPrune() {
            var rules = ((CompositionRules.Loaded) CompositionRules.parse("""
                    {"format_version": 1, "revision": "t2", "rules": [
                      {"id": "prune-an-entry-state",
                       "when": {"fact": "lane", "equals": "deep"},
                       "then": {"prune": [{"element": "state", "id": "finalize.create-pr",
                                           "reason": "other_lane"}]}}]}
                    """.getBytes(StandardCharsets.UTF_8))).rules();
            var instance = composed(PlanFixtures.mergedComposer(rules).compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null, AT_INIT, List.of())));
            var phase = instance.composed("phase-6-finalize").orElseThrow();

            assertAll(
                    () -> assertTrue(phase.definition().states().containsKey("finalize.create-pr"),
                            "the entry-bound create-pr state stays"),
                    () -> assertTrue(phase.definition().entryBindings().values().stream()
                                    .allMatch(binding -> phase.definition().states().containsKey(binding.stateId())),
                            "every entry binds a state the file holds"),
                    () -> assertFalse(instance.header().pruned().stream()
                                    .anyMatch(pruned -> "finalize.create-pr".equals(pruned.id())),
                            "the header lists no prune of create-pr"));
        }

        @Test
        @DisplayName("a kept call the request supplies no sub-unit for is refused, so no executable callee is left "
                + "unnamed")
        void unresolvedCallRefused() {
            var request = PlanFixtures.mergedRequest(CompositionEvent.START, facts().build(), null, AT_INIT,
                    List.of());
            var withoutLand = request.subUnits().stream()
                    .filter(subUnit -> !"land".equals(subUnit.definition().id())).toList();
            var refused = refused(PlanFixtures.mergedComposer().compose(new CompositionRequest(request.planId(),
                    request.event(), request.template(), request.templates(), withoutLand, request.facts(),
                    request.configHash(), request.providersDigest(), request.waivers(), request.position(),
                    request.previous(), request.verificationSteps(), request.finalizeSteps())));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "a kept call without a sub-unit is refused"),
                    () -> assertEquals(List.of("the call of 'land' names no sub-unit of the request"),
                            refused.violations(), "the refusal names the missing sub-unit"));
        }

        @Test
        @DisplayName("the header lists the policy calls of every composed phase with the unit that holds it, and the "
                + "plan unit's own call carries no unit")
        void nestedPolicyCallsInTheHeader() {
            var instance = merged();
            var composed = instance.header().policyCalls().stream()
                    .filter(call -> call.inUnit() != null).toList();

            assertAll(
                    () -> assertEquals(List.of("refine.remediate", "outline.remediate", "plan.remediate",
                                    "execute.remediate"),
                            composed.stream().map(PolicyCall::callSite).toList(),
                            "the composed calls follow the request's sub-units"),
                    () -> assertEquals(List.of("phase-2-refine", "phase-3-outline", "phase-4-plan", "phase-5-execute"),
                            composed.stream().map(PolicyCall::inUnit).distinct().toList(),
                            "each call names the composed unit that holds it"),
                    () -> assertEquals(new CallValue.IntValue(3),
                            composed.stream().filter(call -> "execute.remediate".equals(call.callSite()))
                                    .findFirst().orElseThrow().args().get("fix_budget").value(),
                            "the effective argument comes from the composed body"),
                    () -> assertTrue(instance.header().policyCalls().stream()
                                    .filter(call -> call.inUnit() == null).findFirst().isEmpty(),
                            "the merged plan unit holds no policy call of its own"));
        }

        @Test
        @DisplayName("the plan unit's policy call is listed before a composed unit's call in one version")
        void planUnitCallBeforeComposedCall() {
            var instance = composed(composer().compose(PlanFixtures.requestWithComposedPolicyCall()));
            var calls = instance.header().policyCalls();

            assertAll(
                    () -> assertEquals(2, calls.size(), "the version holds both calls"),
                    () -> assertEquals("finalize.remediate", calls.getFirst().callSite(),
                            "the plan unit's call is listed first"),
                    () -> assertNull(calls.getFirst().inUnit(), "the plan unit's call carries no unit"),
                    () -> assertEquals("ask.questions-only", calls.getLast().inUnit(),
                            "the composed unit's call follows"),
                    () -> assertEquals("questions-only.remediate", calls.getLast().callSite(),
                            "the composed call is the variant's"));
        }

        @Test
        @DisplayName("the plan unit's policy calls are listed before every composed unit's")
        void planUnitCallsFirst() {
            var planUnit = PolicyCall.of("finalize.remediate", "remediation.qgate-findings", Map.of());
            var composed = PolicyCall.of("execute.remediate", "remediation.qgate-findings", Map.of())
                    .withInUnit("phase-5-execute");

            assertEquals(List.of(planUnit, composed),
                    PlanInstanceComposer.policyCalls(List.of(planUnit), List.of(composed)),
                    "the plan unit's calls come first");
        }

        @Test
        @DisplayName("every policy call of a composed file's body has a header entry with equal arguments, both ways")
        void headerAndComposedBodyAgree() {
            var instance = merged();
            var body = new LinkedHashMap<String, BodyCall>();
            var header = new LinkedHashMap<String, BodyCall>();
            var duplicates = new ArrayList<String>();
            for (var unit : instance.units()) {
                unit.definition().states().values().stream().filter(InstancePruner::isPolicyCall)
                        .forEach(state -> {
                            var call = (StateBehavior.SubWorkflowCall) state.behavior();
                            if (body.put(unit.unit() + "/" + state.id(),
                                    new BodyCall(call.subWorkflowId(), call.paramBindings())) != null) {
                                duplicates.add(unit.unit() + "/" + state.id());
                            }
                        });
            }
            instance.header().policyCalls().stream().filter(call -> call.inUnit() != null).forEach(call -> {
                var args = call.args().entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().value()));
                if (header.put(call.inUnit() + "/" + call.callSite(), new BodyCall(call.unit(), args)) != null) {
                    duplicates.add(call.inUnit() + "/" + call.callSite());
                }
            });

            assertAll(
                    () -> assertFalse(body.isEmpty(), "the composed files hold policy calls"),
                    () -> assertEquals(List.of(), duplicates, "no call is listed twice"),
                    () -> assertEquals(body, header, "the header lists every body call with equal arguments"));
        }

        /** A policy call's callee and its effective arguments, the same shape from the body and the header. */
        private record BodyCall(String callee, Map<String, CallValue> args) {
        }

        @Test
        @DisplayName("a pruned call of a digest-bound unit reaches nothing: it composes no file (a digest-bound unit is "
                + "never a file) and adds no position; the composed-file case is `prunedCallComposesNoFile`")
        void prunedCallInsideAComposedUnit() {
            var rules = ((CompositionRules.Loaded) CompositionRules.parse("""
                    {"format_version": 1, "revision": "t1", "rules": [
                      {"id": "prune-replan-call",
                       "when": {"fact": "lane", "equals": "deep"},
                       "then": {"prune": [{"element": "call", "id": "execute.replan/replan",
                                           "reason": "other_lane"}]}}]}
                    """.getBytes(StandardCharsets.UTF_8))).rules();
            var instance = composed(PlanFixtures.mergedComposer(rules).compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null, AT_INIT, List.of())));
            var refused = refused(PlanFixtures.mergedComposer(rules).compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null,
                    InstancePosition.of("replan", "replan.assess"), List.of())));

            assertAll(
                    () -> assertTrue(instance.composed("phase-5-execute").isPresent(),
                            "the composed execute file is present"),
                    () -> assertTrue(instance.header().inputs().subUnits().stream()
                                    .noneMatch(reference -> "replan".equals(reference.unit())),
                            "replan is no bound sub-unit"),
                    () -> assertEquals(Refusal.POSITION_NOT_CONTAINED, refused.refusal(),
                            "the state of the pruned call is no position"),
                    () -> assertEquals(List.of("position: version 1 does not contain the state 'replan.assess' of "
                                    + "the unit 'replan'"),
                            refused.violations(), "the refusal names the state and its unit"),
                    () -> assertTrue(instance.header().pruned().stream().anyMatch(pruned ->
                                    pruned.element() == PrunedElement.Kind.CALL
                                            && "execute.replan/replan".equals(pruned.id())
                                            && pruned.reason() == PruneReason.OTHER_LANE),
                            "the prune records the pruned call"));
        }

        @Test
        @DisplayName("a raise on a nested policy call is followed into the header's policy calls")
        void nestedRaiseIsInTheHeader() {
            var raised = Generators.integers(4, 5).next();
            var start = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null, AT_INIT, List.of())));
            var instance = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.WAIVER, facts().build(), start, AT_INIT, List.of(),
                    List.of(Waiver.raise("W-1", "fix_budget:qgate-findings", raised)))));
            var nested = instance.header().policyCalls().stream()
                    .filter(call -> "phase-4-plan".equals(call.inUnit())
                            && "plan.remediate".equals(call.callSite())).findFirst().orElseThrow();
            var composedCall = assertInstanceOf(StateBehavior.SubWorkflowCall.class,
                    instance.composed("phase-4-plan").orElseThrow().definition()
                            .states().get("plan.remediate").behavior(),
                    "the nested call composes as a call state");

            assertAll(
                    () -> assertEquals(BoundArgument.fromWaiver(new CallValue.IntValue(raised), "W-1"),
                            nested.args().get("fix_budget"),
                            "the raise binds the nested fix budget"),
                    () -> assertEquals(new CallValue.IntValue(raised),
                            composedCall.paramBindings().get("fix_budget"),
                            "the nested call binds the raised budget"));
        }

        @Test
        @DisplayName("the position rule reads each state in its own unit: a state only a composed unit declares is "
                + "contained there and refused for the plan unit, and a call-stack frame is checked against its own unit")
        void positionIsPerUnit() {
            var inTheComposedUnit = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null,
                    InstancePosition.of("phase-6-finalize", "finalize.push-barrier"), List.of())));
            var frameOfTheComposedUnit = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null,
                    InstancePosition.of("phase-6-finalize", "finalize.push-barrier",
                            List.of(new InstancePosition.UnitState("phase-6-finalize", "finalize.push-barrier"))),
                    List.of())));
            var inThePlanUnit = refused(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null,
                    InstancePosition.of("plan", "finalize.push-barrier"), List.of())));
            var frameOfThePlanUnit = refused(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts().build(), null,
                    InstancePosition.of("phase-6-finalize", "finalize.push-barrier",
                            List.of(new InstancePosition.UnitState("plan", "finalize.push-barrier"))), List.of())));

            assertAll(
                    () -> assertTrue(inTheComposedUnit.composed("phase-6-finalize").isPresent(),
                            "the composed finalize file is present"),
                    () -> assertTrue(inTheComposedUnit.composed("phase-6-finalize").orElseThrow().definition()
                                    .states().containsKey("finalize.push-barrier"),
                            "the composed unit declares the state"),
                    () -> assertFalse(inTheComposedUnit.unit().states().containsKey("finalize.push-barrier"),
                            "the plan unit declares no such state"),
                    () -> assertTrue(frameOfTheComposedUnit.composed("phase-6-finalize").isPresent(),
                            "the contained frame is a position"),
                    () -> assertEquals(Refusal.POSITION_NOT_CONTAINED, inThePlanUnit.refusal(),
                            "a state of another unit is no position of the plan unit"),
                    () -> assertEquals(List.of("position: version 1 does not contain the state "
                                    + "'finalize.push-barrier' of the unit 'plan'"), inThePlanUnit.violations(),
                            "the refusal names the state and the unit the position names"),
                    () -> assertEquals(Refusal.POSITION_NOT_CONTAINED, frameOfThePlanUnit.refusal(),
                            "a call-stack frame is judged in its own unit"),
                    () -> assertEquals(List.of("position: version 1 does not contain the state "
                                    + "'finalize.push-barrier' of the unit 'plan'"), frameOfThePlanUnit.violations(),
                            "the refusal names the frame's own unit"));
        }

        @Test
        @DisplayName("a state only a pruned call reaches is no position of the version, so a version that no longer "
                + "contains the current state is refused position_not_contained")
        void positionOverTheSet() {
            var refused = refused(PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(
                    CompositionEvent.OUTLINE, facts().lane(Lane.DEEP).build(),
                    perLane(CompositionEvent.START, Lane.DEEP, "init.ready"),
                    InstancePosition.of("phase-plan-light", "phase-plan-light.begin"))));

            assertAll(
                    () -> assertEquals(Refusal.POSITION_NOT_CONTAINED, refused.refusal(),
                            "a pruned call state is no position"),
                    () -> assertTrue(refused.violations().contains(
                                    "position: version 2 does not contain the state 'phase-plan-light.begin' of the "
                                            + "unit 'phase-plan-light'"),
                            "the refusal names the pruned call's state"));
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        private static final InstancePosition AT_INIT = InstancePosition.of("phase-1-init", "init.begin");

        /** The facts under which the shipped rule {@code merge-by-operator} prunes the merge execution. */
        private static PlanFacts mergePruned() {
            return asking(PlanFacts.Level.PLAN, EVERY_PHASE).build();
        }

        /** @return version 1 of the merged fixture units, a deep plan */
        private static PlanInstance mergedInForce() {
            return composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(CompositionEvent.START,
                    facts().build(), null, AT_INIT, List.of())));
        }

        /**
         * @return the composition, after the version in force, of a light plan whose adopted template lacks the
         *         {@code light -> deep} ratchet of {@code outline.light-gate}, which INV-INIT-2 refuses
         */
        private static CompositionResult withoutRatchet(PlanInstance inForce) {
            return PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(CompositionEvent.CONFIG_ADOPTED,
                    facts().lane(Lane.LIGHT).build(), inForce, AT_INIT,
                    List.of(InvariantFixtures.WITHOUT_RATCHET)));
        }

        @Test
        @DisplayName("a version without the current state is refused position_not_contained")
        void currentStateMissing() {
            var refused = refused(composer().compose(request(CompositionEvent.CONFIG_ADOPTED,
                    mergePruned(), version1(), List.of(),
                    InstancePosition.at("finalize.merge-dispatch"))));

            assertAll(
                    () -> assertEquals(Refusal.POSITION_NOT_CONTAINED, refused.refusal(),
                            "the missing current state is refused"),
                    () -> assertEquals("position_not_contained", refused.refusal().wireName(),
                            "the refusal carries its wire name"),
                    () -> assertTrue(refused.violations().getFirst().contains("finalize.merge-dispatch"),
                            "the violation names the missing state"));
        }

        @Test
        @DisplayName("a version without a state of the call stack is refused position_not_contained")
        void callStackStateMissing() {
            var refused = refused(composer().compose(request(CompositionEvent.WAIVER,
                    mergePruned(), version1(), List.of(),
                    InstancePosition.of("plan", "finalize.push-barrier",
                            List.of(new InstancePosition.UnitState("plan", "finalize.merge-dispatch"))))));

            assertEquals(Refusal.POSITION_NOT_CONTAINED, refused.refusal(),
                    "a missing call stack state is refused");
        }

        @Test
        @DisplayName("a version that breaks a compiled invariant is refused invariant_failed")
        void invariantFailed() {
            var refused = refused(withoutRatchet(mergedInForce()));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "the broken compiled invariant is refused"),
                    () -> assertTrue(refused.violations().stream()
                                    .anyMatch(violation -> violation.startsWith("INV-INIT-2 in 'outline.light-gate'")),
                            "a violation names INV-INIT-2 at the gate"));
        }

        @Test
        @DisplayName("a header that breaks its schema is refused invariant_failed")
        void headerSchema() {
            var refused = refused(composer().compose(request("X", CompositionEvent.START, facts().build(), null,
                    List.of(), AT_START)));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "a header breaking its schema is refused"),
                    () -> assertTrue(refused.violations().stream()
                                    .anyMatch(violation -> violation.startsWith("header '/plan_id'")),
                            "a violation names the header's plan_id"));
        }

        @Test
        @DisplayName("a refused version composes nothing: the next composition follows the version in force")
        void versionInForceKept() {
            var inForce = mergedInForce();
            refused(withoutRatchet(inForce));

            var next = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.WAIVER, facts().build(), inForce, AT_INIT, List.of())));

            assertEquals(2, next.version(), "a refusal leaves the version in force");
        }
    }

    @Nested
    @DisplayName("Landing variant of the project")
    class Landing {

        @Test
        @DisplayName("a pull request the project cannot open refuses the composition with its reason")
        void landingRefused() {
            var refused = refused(composer().compose(start(facts().build()),
                    new LandingVariantValidation.Project(false, false)));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "The landing refusal is the invariant refusal"),
                    () -> assertTrue(refused.violations().stream()
                                    .anyMatch(violation -> violation.startsWith("landing: the variant "
                                            + "'landing.pull-request' does not fit the project:")),
                            "a violation names the unfitting variant"));
        }

        @Test
        @DisplayName("a pull request the project can open composes as it does without the check")
        void landingFits() {
            var withProject = composed(composer().compose(start(facts().build()),
                    new LandingVariantValidation.Project(true, false)));
            var withoutProject = composed(composer().compose(start(facts().build())));

            assertEquals(withoutProject.text(), withProject.text(), "A fitting project changes nothing");
        }

        @Test
        @DisplayName("a post-run-only composition skips the landing check")
        void postRunSkipsLanding() {
            var inForce = version1();

            var composed = composer().compose(request(CompositionEvent.FALLBACK,
                    facts().postRun("returned").build(), inForce, List.of(), AT_START),
                    new LandingVariantValidation.Project(false, false));

            assertEquals(2, composed(composed).version(), "The post-run form composes without a provider");
        }

        @Test
        @DisplayName("an override binding landing.main on a protected branch is refused")
        void overrideOfTheLandingIsChecked() {
            var refused = refused(composer().compose(
                    request(CompositionEvent.OVERRIDE,
                            facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build(),
                            version1(), List.of(), AT_START),
                    new LandingVariantValidation.Project(true, true)));

            assertTrue(refused.violations().stream()
                            .anyMatch(violation -> violation.startsWith("landing: the variant 'landing.main'")),
                    "the override's landing is checked");
        }

        @Test
        @DisplayName("a config-adopted binding landing.main on a protected branch is refused")
        void configAdoptedOfTheLandingIsChecked() {
            var refused = refused(composer().compose(
                    request(CompositionEvent.CONFIG_ADOPTED,
                            facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build(),
                            version1(), List.of(), AT_START),
                    new LandingVariantValidation.Project(true, true)));

            assertTrue(refused.violations().stream()
                            .anyMatch(violation -> violation.startsWith("landing: the variant 'landing.main'")),
                    "the adopted config's landing is checked");
        }

        @Test
        @DisplayName("landing.main on a protected base branch refuses the start composition with its reason")
        void landingMainOnAProtectedBranchRefused() {
            // The variant id and the prefix of the violation line are the contract of the landing check.
            var refused = refused(composer().compose(
                    start(facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build()),
                    new LandingVariantValidation.Project(true, true)));

            assertAll(
                    () -> assertEquals(Refusal.INVARIANT_FAILED, refused.refusal(),
                            "the landing refusal is the invariant refusal"),
                    () -> assertTrue(refused.violations().stream()
                                    .anyMatch(violation -> violation.startsWith("landing: the variant "
                                            + "'landing.main' does not fit the project:")),
                            "a violation names landing.main"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.plan.PlanInstanceComposerTest#landingImmuneEvents")
        @DisplayName("a later composition of a running plan is not refused by a project that changed since its start")
        void laterCompositionSkipsLanding(CompositionEvent event) {
            var inForce = version1();

            var composed = composer().compose(request(event, landingFacts(event), inForce, List.of(), AT_START),
                    new LandingVariantValidation.Project(false, true));

            assertEquals(2, composed(composed).version(), "the running plan composes its next version");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.plan.PlanInstanceComposerTest#landingCheckedEvents")
        @DisplayName("every event that can bind the variant runs the landing check")
        void everyBindingEventIsChecked(CompositionEvent event) {
            var bound = facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build();
            var request = event == CompositionEvent.START
                    ? start(bound)
                    : request(event, bound, version1(), List.of(), AT_START);

            var refused = refused(composer().compose(request, new LandingVariantValidation.Project(true, true)));

            assertTrue(refused.violations().stream()
                            .anyMatch(violation -> violation.startsWith("landing: the variant 'landing.main'")),
                    "the binding event's landing is checked");
        }

        @Test
        @DisplayName("the immune set is the answer to question 1 of PLAN-V2-243 (operator decision 2026-12-03)")
        void landingImmuneSetIsTheDecision() {
            // The literal set is the contract: the operator chose that outline and realized join the skipped events.
            var expected = Set.of(CompositionEvent.WAIVER, CompositionEvent.REPLAN, CompositionEvent.PLAN,
                    CompositionEvent.EMPTY_HARVEST, CompositionEvent.FALLBACK, CompositionEvent.OUTLINE,
                    CompositionEvent.REALIZED);
            var actual = PlanInstanceComposer.LANDING_IMMUNE;

            assertEquals(expected, actual, "the immune set is the recorded decision");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = CompositionEvent.class, names = {"WAIVER", "REPLAN", "PLAN", "EMPTY_HARVEST",
                "FALLBACK", "OUTLINE", "REALIZED"})
        @DisplayName("every immune event keeps the landing variant the previous version binds")
        void landingImmuneKeepsTheAdmittedVariant(CompositionEvent event) {
            var admitted = composed(PlanFixtures.landingComposer().compose(PlanFixtures.landingRequest(
                    CompositionEvent.START,
                    facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build(),
                    null, AT_START)));
            // The literal seven events are the contract, not the production set: dropping one from LANDING_IMMUNE
            // leaves its case here and fails it.
            var laterFacts = PlanFixtures.facts(event)
                    .axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.pull-request").build();

            var next = composed(PlanFixtures.landingComposer().compose(PlanFixtures.landingRequest(event,
                    laterFacts, admitted, AT_START), new LandingVariantValidation.Project(false, true)));

            var pinned = laterFacts.withBoundVariant(PlanFacts.Axis.LANDING, "landing.main");
            assertAll(
                    () -> assertEquals("landing.main", landingCallee(next),
                            "the admitted variant is kept, not the facts' one"),
                    () -> assertEquals(pinned.digest(), next.header().inputs().planFactsDigest(),
                            "the header digests the pinned landing variant"),
                    () -> assertNotEquals(laterFacts.digest(), next.header().inputs().planFactsDigest(),
                            "the header does not digest the facts' variant"));
        }

        @Test
        @DisplayName("a version whose plan unit calls no landing variant reads it from a composed file")
        void previousLandingVariantReadsComposedFiles() {
            var planUnit = PlanFixtures.template();
            var composedTree = PlanFixtures.parse("phase-landing.pmwf", """
                    ---
                    name: phase-landing
                    description: A phase that calls a landing variant.
                    type: subworkflow
                    icon: workflow.default
                    entry: main
                    exit: done
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow phase-landing version 1 format 1
                    scope subworkflow
                    entry main -> phase-landing.pass

                    state phase-landing.pass
                        call landing.main
                            done -> phase-landing.done

                    state phase-landing.done terminal done success
                    """, UnitOrigin.PROJECT);
            var previous = new PlanInstance(planUnit.version(), version1().header(), planUnit,
                    PlanFixtures.read(TEMPLATE_FILE), List.of(ComposedUnit.of(composedTree.id(), composedTree)), null);

            var variant = PlanInstanceComposer.previousLandingVariant(previous);

            assertEquals(Optional.of("landing.main"), variant, "the composed file's landing call is read");
        }

        @Test
        @DisplayName("an immune event pins a landing variant the previous version merged without a call")
        void landingImmunePinsAVariantMergedWithoutACall() {
            var admitted = composed(PlanFixtures.mergedLandingComposer().compose(PlanFixtures.mergedLandingRequest(
                    CompositionEvent.START,
                    facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build(),
                    null, AT_START)));
            var previous = PlanFixtures.mergedLandingVersion(admitted);
            var laterFacts = PlanFixtures.facts(CompositionEvent.WAIVER)
                    .axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.pull-request").build();

            var next = composed(PlanFixtures.mergedLandingComposer().compose(
                    PlanFixtures.mergedLandingRequest(CompositionEvent.WAIVER, laterFacts, previous, AT_START)));

            var pinned = laterFacts.withBoundVariant(PlanFacts.Axis.LANDING, "landing.main");
            assertAll(
                    () -> assertEquals(pinned.digest(), next.header().inputs().planFactsDigest(),
                            "the header digests the merged landing variant"),
                    () -> assertNotEquals(laterFacts.digest(), next.header().inputs().planFactsDigest(),
                            "the header does not digest the changed variant"));
        }

        @Test
        @DisplayName("an unmerged finalize phase does not read the shipped variant as merged")
        void landingImmuneKeepsTheFactsWhenThePhaseHoldsOnlyTheShippedSteps() {
            var admitted = composed(PlanFixtures.mergedLandingComposer().compose(PlanFixtures.mergedLandingRequest(
                    CompositionEvent.START,
                    facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build(),
                    null, AT_START)));
            var previous = PlanFixtures.unmergedLandingVersion(admitted);
            var laterFacts = PlanFixtures.facts(CompositionEvent.WAIVER)
                    .axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.main").build();

            var next = composed(PlanFixtures.mergedLandingComposer().compose(
                    PlanFixtures.mergedLandingRequest(CompositionEvent.WAIVER, laterFacts, previous, AT_START)));

            assertEquals(laterFacts.digest(), next.header().inputs().planFactsDigest(),
                    "the facts' variant stands when nothing was merged");
        }
    }

    /**
     * @return the composition events the landing check skips, derived from the set so a new event joins the cases
     */
    static Stream<CompositionEvent> landingImmuneEvents() {
        return PlanInstanceComposer.LANDING_IMMUNE.stream();
    }

    /**
     * @param event a composition event
     * @return the facts the event's composition needs, without a bound landing axis
     */
    private static PlanFacts landingFacts(CompositionEvent event) {
        return switch (event) {
            case FALLBACK -> facts().postRun("returned").build();
            case EMPTY_HARVEST -> facts().postRun("empty_harvest").build();
            default -> facts().build();
        };
    }

    /**
     * @return the composition events the landing check runs for, the complement of the immune set
     */
    static Stream<CompositionEvent> landingCheckedEvents() {
        return Stream.of(CompositionEvent.values()).filter(event -> !PlanInstanceComposer.LANDING_IMMUNE.contains(event));
    }

    @Nested
    @DisplayName("Adoption of a changed machine-level unit")
    class Adoption {

        private static UnitResolver resolverWithMachine(Map<String, WorkflowDefinition> machine) {
            return assertInstanceOf(UnitResolver.Accepted.class, UnitResolver.of(
                            InvariantFixtures.passingUnits(UnitOrigin.DEFAULT),
                            UnitLoadResult.verified(machine), UnitLoadResult.verified(Map.of())),
                    "the fixture compile and machine units verify").resolver();
        }

        @Test
        @DisplayName("a changed machine-level unit is adopted with config_adopted when the position is still contained")
        void configAdoptsChangedMachineUnit() {
            var position = InstancePosition.of("phase-1-init", "init.begin");
            var facts = facts().build();
            var previous = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts, null, position, List.of())));
            var changedText = InvariantFixtures.read(InvariantFixtures.INIT_FILE).replace(
                    "description: The init phase sub-workflow of the plan unit.",
                    "description: The changed machine copy of the init phase sub-workflow.");
            var changed = PlanFixtures.parse(InvariantFixtures.INIT_FILE, changedText, UnitOrigin.MACHINE);
            var machineResolver = resolverWithMachine(Map.of("phase-1-init", changed));

            var adopted = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.CONFIG_ADOPTED, facts, previous, position, List.of()), machineResolver));

            var adoptedRef = adopted.header().inputs().templates().stream()
                    .filter(reference -> "phase-1-init".equals(reference.unit())).findFirst().orElseThrow();
            var adoptedUnit = adopted.composed("phase-1-init").orElseThrow();
            assertAll(
                    () -> assertEquals(2, adopted.version(), "the adopted version is version 2"),
                    () -> assertEquals(CompositionEvent.CONFIG_ADOPTED, adopted.header().event(),
                            "the adopted version records the config_adopted event"),
                    () -> assertEquals(UnitOrigin.MACHINE, adoptedRef.origin(),
                            "the adopted machine unit carries the machine origin"),
                    () -> assertEquals("The changed machine copy of the init phase sub-workflow.",
                            adoptedUnit.definition().frontmatter().description(),
                            "the adopted version composes the changed machine copy"));
        }

        @Test
        @DisplayName("a changed machine-level unit that loses the plan's position is refused position_not_contained")
        void configRefusesChangedMachineUnitWithoutPosition() {
            var position = InstancePosition.of("phase-1-init", "init.begin");
            var facts = facts().build();
            var previous = composed(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.START, facts, null, position, List.of())));
            var changedText = InvariantFixtures.read(InvariantFixtures.INIT_FILE).replace(
                    "state init.begin\n", "state init.opened\n");
            var changed = PlanFixtures.parse(InvariantFixtures.INIT_FILE, changedText, UnitOrigin.MACHINE);
            var machineResolver = resolverWithMachine(Map.of("phase-1-init", changed));

            var refused = refused(PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(
                    CompositionEvent.CONFIG_ADOPTED, facts, previous, position, List.of()), machineResolver));

            assertAll(
                    () -> assertEquals(CompositionResult.Refusal.POSITION_NOT_CONTAINED, refused.refusal(),
                            "the refusal is position_not_contained"),
                    () -> assertTrue(refused.violations().stream().anyMatch(violation ->
                                    violation.contains("init.begin") && violation.contains("phase-1-init")),
                            "the refusal names the missing state and its unit"));
        }
    }

    @Nested
    @DisplayName("Routed plan unit")
    class RoutedPlanUnit {

        private static final InstancePosition AT_INIT = InstancePosition.of("phase-1-init", "p1.main");

        @ParameterizedTest
        @EnumSource(value = Lane.class, names = {"LAND", "ADOPT"})
        @DisplayName("composes the version after START in the land and adopt lanes over the routed plan unit")
        void versionAfterStartComposes(Lane lane) {
            var facts = facts().lane(lane).build();
            var composer = PlanFixtures.routedComposer();
            var startResult = composer.compose(PlanFixtures.routedRequest(CompositionEvent.START, facts, null,
                    AT_INIT));
            var started = switch (startResult) {
                case CompositionResult.Composed composed -> composed.instance();
                case CompositionResult.Refused refused -> throw new AssertionError("START refused: "
                        + refused.refusal() + " " + refused.violations());
            };

            var after = composer.compose(PlanFixtures.routedRequest(CompositionEvent.OUTLINE, facts, started, AT_INIT));

            switch (after) {
                case CompositionResult.Composed _ -> {
                    // the version after START composes
                }
                case CompositionResult.Refused refused -> throw new AssertionError("after START refused in "
                        + lane.wireName() + ": " + refused.refusal() + " " + refused.violations());
            }
        }
    }
}
