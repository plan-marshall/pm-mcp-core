/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.epic.EpicNextWork;

// Every datum in this class is a contract: inline DSL sources, primitive ids, rule names and refusal messages.
@DisplayName("Additional Rules Coverage")
class AdditionalRulesTest {

    private final WorkflowValidator validator = new WorkflowValidator(
            TestPrimitives.registry(),
            List.of("verify.entry"),
            TestPrimitives.entityKinds(),
            QuestionClassRegistry.defaults(),
            SchemaRegistry.defaults(),
            TestPrimitives.catalog());

    private static final String DONE_TERMINAL = """

            state verify.done terminal done success
            """;

    private static WorkflowDefinition unit(String scope, String states) {
        return VerifyFixtures.parseSource("inline.pmwf", VerifyFixtures.inlineUnit("verify.inline", scope, states));
    }

    private List<Violation> violations(WorkflowDefinition def) {
        return validator.verify(def).violations();
    }

    /** The rule, state and message of a violation: everything of it but the source location. */
    private record RuleStateMessage(VerificationRule rule, String stateId, String message) {

        static RuleStateMessage of(Violation violation) {
            return new RuleStateMessage(violation.rule(), violation.stateId(), violation.message());
        }
    }

    private static List<RuleStateMessage> violationsOf(VerificationRule rule, String stateId, String... messages) {
        return Arrays.stream(messages).map(message -> new RuleStateMessage(rule, stateId, message)).toList();
    }

    private static List<RuleStateMessage> found(WorkflowValidator verifier, WorkflowDefinition definition) {
        return verifier.verify(definition).violations().stream().map(RuleStateMessage::of).toList();
    }

    private static List<RuleStateMessage> found(VerificationResult result) {
        return result.violations().stream().map(RuleStateMessage::of).toList();
    }

    private List<RuleStateMessage> found(WorkflowDefinition definition) {
        return found(validator, definition);
    }

    @Test
    @DisplayName("STATE_EXISTS: start state missing in definition, so no state is reachable")
    void stateExistsMissingStartState() {
        var def = VerifyFixtures.parseSource("missing-start.pmwf", """
                ---
                name: verify.inline
                description: A unit written for the tests of pm-workflow.
                type: workflow
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow verify.inline version 1 format 1
                scope plan
                start verify.missing

                state verify.entry terminal done success
                """);

        assertEquals(List.of(
                        new RuleStateMessage(VerificationRule.REACHABILITY, "verify.entry",
                                "the state 'verify.entry' is not reachable from the start state 'verify.missing'"),
                        new RuleStateMessage(VerificationRule.STATE_EXISTS, "verify.missing",
                                "the start state 'verify.missing' does not exist in the unit")),
                found(def),
                "a missing start state is refused and nothing is reachable");
    }

    @Test
    @DisplayName("SCHEMA_BINDING: link parameter with unregistered schema")
    void schemaBindingUnregistered() {
        // A schema-typed free parameter never equals the text component of a parameter record, so Rule 1's
        // parameter equivalence refuses it as well; the plan scope of ebe82b3 is a workspace unit here because a
        // plan unit admits no resting link state (Rule 10).
        var def = unit("workspace", """
                state verify.entry
                    link submit choose [submit] (note: schema[unregistered-schema], comment: text)
                        do test.choose
                            chosen -> verify.done
                            declined -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(List.of(
                        new RuleStateMessage(VerificationRule.PARAMETER_EQUIVALENCE, "verify.entry",
                                "the link 'choose' of the primitive 'test.choose' declares the free parameter 'note' as"
                                        + " SchemaRef[schemaName=unregistered-schema], but the parameter record"
                                        + " declares a text"),
                        new RuleStateMessage(VerificationRule.SCHEMA_BINDING, "verify.entry",
                                "the schema 'unregistered-schema' of the parameter 'note' is not registered")),
                found(def),
                "an unregistered link schema is refused as a free parameter");
    }

    @Test
    @DisplayName("ENTITY_KIND_BINDING: return evaluation primitive missing")
    void entityKindMissingReturnEvalPrimitive() {
        var customKinds = TestPrimitives.entityKinds().with(new EntityKind("custom", null, "missing.eval"));
        var customVal = new WorkflowValidator(TestPrimitives.registry(), List.of("verify.entry"),
                customKinds, QuestionClassRegistry.defaults(), SchemaRegistry.defaults(), TestPrimitives.catalog());

        var def = unit("plan", """
                state verify.entry
                    job llm custom role reviewer
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.ENTITY_KIND_BINDING, "verify.entry",
                "the return-evaluation primitive 'missing.eval' of the entity kind 'custom' is not registered"),
                found(customVal, def),
                "a kind with an unregistered primitive is reported");
    }

    @Test
    @DisplayName("ENTITY_KIND_BINDING: ask on entity kind without entity unit")
    void entityKindAskWithoutEntityUnit() {
        var customKinds = TestPrimitives.entityKinds()
                .with(new EntityKind("screen", null, "test.evaluate-change"));
        var customVal = new WorkflowValidator(TestPrimitives.registry(), List.of("verify.entry"),
                customKinds, QuestionClassRegistry.defaults(), SchemaRegistry.defaults(), TestPrimitives.catalog());

        var def = unit("plan", """
                state verify.entry
                    job llm screen role reviewer ask
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.ENTITY_KIND_BINDING, "verify.entry",
                "the state 'verify.entry' declares 'ask' on the entity kind 'screen', which has no entity unit"),
                found(customVal, def),
                "an ask on a kind without an entity unit is refused");
    }

    @Test
    @DisplayName("ENTITY_KIND_BINDING: each clause primitive not registered")
    void entityKindEachPrimitiveMissing() {
        var def = unit("plan", """
                state verify.entry
                    job llm change role reviewer each test.missing
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.ENTITY_KIND_BINDING, "verify.entry",
                "the primitive 'test.missing' of the each clause is not registered"),
                found(def),
                "an each clause naming an unregistered primitive is refused");
    }

    @Test
    @DisplayName("ENTITY_KIND_BINDING: role each in unit not adjudicate.decisions")
    void entityKindRoleEachNotInAdjudicateDecisions() {
        var def = unit("plan", """
                state verify.entry
                    job llm change role each test.list-changes ask
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.ENTITY_KIND_BINDING, "verify.entry",
                "the form 'role each' is admitted only in the unit 'adjudicate.decisions', but found in"
                        + " 'verify.inline'",
                "the state 'verify.entry' declares 'ask' on a 'role each' state"),
                found(def),
                "role each outside its unit and an ask on it are refused");
    }

    @Test
    @DisplayName("ENTITY_KIND_BINDING: ask fresh on a role each state is refused like ask")
    void entityKindAskFreshOnRoleEach() {
        var def = unit("plan", """
                state verify.entry
                    job llm change role each test.list-changes ask fresh
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.ENTITY_KIND_BINDING, "verify.entry",
                "the form 'role each' is admitted only in the unit 'adjudicate.decisions', but found in"
                        + " 'verify.inline'",
                "the state 'verify.entry' declares 'ask' on a 'role each' state"),
                found(def),
                "ask fresh on role each is refused beside the form itself");
    }

    @Test
    @DisplayName("ROLE_NAME_GRAMMAR: consult role with invalid grammar")
    void roleNameGrammarInvalidConsultRole() {
        var def = unit("plan", """
                state verify.entry
                    job llm change role reviewer
                    consult role too-long-role-name-that-exceeds-maximum-allowed-length-thirty-two
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.ROLE_NAME_GRAMMAR, "verify.entry",
                "the consulted role 'too-long-role-name-that-exceeds-maximum-allowed-length-thirty-two' of the"
                        + " state 'verify.entry' does not match the role-name grammar"),
                found(def),
                "a consulted role outside the role-name grammar is refused");
    }

    @Test
    @DisplayName("JOB_STARTING_OUTCOME: job-starting outcome targets non-job state")
    void jobStartingOutcomeTargetsNonJob() {
        var def = unit("plan", """
                state verify.entry
                    auto test.enqueue
                        enqueued -> verify.nonjob
                        skipped -> verify.done

                state verify.nonjob
                    auto test.prepare
                        done -> verify.done
                        skipped -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.JOB_STARTING_OUTCOME, "verify.entry",
                "the job-starting outcome 'enqueued' of the primitive 'test.enqueue' targets 'verify.nonjob',"
                        + " which is not a job state"),
                found(def),
                "a job-starting outcome targeting a non-job state is refused");
    }

    @Test
    @DisplayName("JOB_STARTING_OUTCOME: non-job-starting outcome targets job state")
    void jobStartingOutcomeNonJobOutcomeTargetsJob() {
        var def = unit("plan", """
                state verify.entry
                    auto test.enqueue
                        enqueued -> verify.targetjob
                        skipped -> verify.targetjob

                state verify.targetjob
                    job test.build
                        succeeded -> verify.done
                        failed -> verify.done
                        cancelled -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.JOB_STARTING_OUTCOME, "verify.entry",
                "the outcome 'skipped' of the primitive 'test.enqueue' does not start a job, but targets the"
                        + " job state 'verify.targetjob'"),
                found(def),
                "a non-job outcome targeting a job state is refused");
    }

    @Test
    @DisplayName("MODEL_JOB_OUTCOMES: routing unknown outcome, twice, and missing lost")
    void modelJobOutcomesDefects() {
        var def = unit("workspace", """
                state verify.entry
                    job llm change role reviewer
                        approved -> verify.done
                        approved -> verify.done
                        bogus -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.MODEL_JOB_OUTCOMES, "verify.entry",
                "the state 'verify.entry' routes the outcome 'approved' twice",
                "the state 'verify.entry' routes the outcome 'bogus', which the return-evaluation primitive"
                        + " 'test.evaluate-change' does not have",
                "the state 'verify.entry' does not route the reserved outcome 'lost'"),
                found(def),
                "duplicate, unknown and missing lost outcomes refused");
    }

    /** A unit of the given scope whose one state calls {@code callee}; it is read only as a caller, never verified. */
    private static WorkflowDefinition caller(String id, String scope, String callee) {
        return VerifyFixtures.parseSource(id + ".pmwf", VerifyFixtures.frontmatter(scope) + """
                workflow %s version 1 format 1
                scope %s
                start caller.invoke

                state caller.invoke
                    call %s()
                        done -> caller.done
                        stepped_out -> caller.done

                state caller.done terminal done success
                """.formatted(id, scope, callee));
    }

    /**
     * The sub-workflow {@code verify.reviewed}: its task state routes {@code approved} back to itself and leaves
     * {@code lost} undeclared, so the default {@code lost} route is its only exit; the state its entry binds branches
     * to it and to the terminal state of its exit.
     */
    private static final WorkflowDefinition REVIEWED = VerifyFixtures.parseSource("reviewed.pmwf", """
            ---
            name: verify.reviewed
            description: A unit written for the tests of pm-workflow.
            type: subworkflow
            icon: workflow.default
            entry: main
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow verify.reviewed version 1 format 1
            scope subworkflow
            entry main -> verify.branch

            state verify.branch
                auto test.prepare
                    done -> verify.entry
                    skipped -> verify.done

            state verify.entry
                job llm change role reviewer
                    approved -> verify.entry

            state verify.done terminal done success
            """);

    /** Verifies {@link #REVIEWED} against a catalog of the callers and the entity unit of its task state. */
    private static List<RuleStateMessage> foundWithCallers(WorkflowDefinition... callers) {
        var units = new ArrayList<>(List.of(callers));
        units.add(TestPrimitives.catalog().find("entity").orElseThrow());
        var verifier = new WorkflowValidator(TestPrimitives.registry(), List.of("verify.entry"),
                TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
                new WorkflowCatalog(units));
        return found(verifier, REVIEWED);
    }

    private static final List<RuleStateMessage> LOST_ROUTED_ITSELF = List.of(
            new RuleStateMessage(VerificationRule.MODEL_JOB_OUTCOMES, "verify.entry",
                    "the state 'verify.entry' does not route the reserved outcome 'lost'"),
            new RuleStateMessage(VerificationRule.EXIT_PATH, "verify.entry",
                    "the state 'verify.entry' has no path to a terminal state"));

    @Test
    @DisplayName("MODEL_JOB_OUTCOMES and EXIT_PATH: a sub-workflow reached only from plan units takes the default lost route (ADR 025)")
    void lostOmittedUnderPlanUnitsOnly() {
        assertEquals(List.of(), foundWithCallers(caller("verify.plan-a", "plan", "verify.reviewed")),
                "a sole plan caller leaves the sub-workflow free of findings");
        assertEquals(List.of(), foundWithCallers(caller("verify.plan-a", "plan", "verify.middle"),
                caller("verify.plan-b", "plan", "verify.reviewed"),
                caller("verify.middle", "subworkflow", "verify.reviewed")),
                "plan callers through a sub-workflow raise no finding either");
    }

    @Test
    @DisplayName("MODEL_JOB_OUTCOMES and EXIT_PATH: a sub-workflow with a caller chain outside the plan units routes lost (ADR 025)")
    void lostOmittedOutsidePlanUnitsOnly() {
        assertEquals(LOST_ROUTED_ITSELF, foundWithCallers(),
                "a sub-workflow with no caller routes lost itself");
        assertEquals(LOST_ROUTED_ITSELF, foundWithCallers(caller("verify.plan-a", "plan", "verify.reviewed"),
                caller("verify.epic-a", "epic", "verify.reviewed")), "a direct epic caller");
        assertEquals(LOST_ROUTED_ITSELF, foundWithCallers(caller("verify.plan-a", "plan", "verify.middle"),
                caller("verify.middle", "subworkflow", "verify.reviewed"),
                caller("verify.workspace-a", "workspace", "verify.middle")), "a workspace caller through a sub-workflow");
        assertEquals(LOST_ROUTED_ITSELF, foundWithCallers(caller("verify.middle", "subworkflow", "verify.reviewed")),
                "a sub-workflow caller without a caller of its own");
        assertEquals(LOST_ROUTED_ITSELF, foundWithCallers(caller("verify.entity-a", "entity", "verify.reviewed")),
                "an entity caller routes lost rather than defaulting it");
    }

    @Test
    @DisplayName("QUESTION_OUTCOMES: routing unknown outcome, twice, and missing outcome")
    void questionOutcomesDefects() {
        var def = unit("plan", """
                state verify.entry
                    question review
                        approve -> verify.done
                        approve -> verify.done
                        bogus -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.QUESTION_OUTCOMES, "verify.entry",
                "the question state 'verify.entry' routes the outcome 'approve' of the question class"
                        + " 'review' twice",
                "the question state 'verify.entry' routes the outcome 'bogus', which the question class"
                        + " 'review' does not have",
                "the question state 'verify.entry' does not route the outcome 'revise' of the question class"
                        + " 'review'"),
                found(def),
                "duplicate, unknown and missing question outcomes refused");
    }

    @Test
    @DisplayName("LINK_COMPATIBILITY: engine-owned relation, inadmissible form, parameters and the escalate identifier")
    void linkCompatibilityDefects() {
        var def = unit("workspace", """
                state verify.entry
                    link consult other (note: text[1..80], comment: text)
                        do test.choose
                            chosen -> verify.done
                            declined -> verify.done
                    link submit pick [noop] ()
                        do test.proceed
                            done -> verify.done
                    link submit proceed [submit] ()
                        do test.proceed
                            done -> verify.done
                    link retry again [noop] (note: text[1..80], comment: text)
                        do test.choose
                            chosen -> verify.done
                            declined -> verify.done
                    link escalate appeal (note: text[1..80], comment: text)
                        do test.choose
                            chosen -> verify.done
                            declined -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.LINK_COMPATIBILITY, "verify.entry",
                "the relation CONSULT is engine-owned and must not be declared in a link clause",
                "the link 'pick' of relation SUBMIT does not admit the form NOOP",
                "the link 'proceed' has form 'submit' but declares no parameters",
                "the link 'again' has form 'noop' but declares parameters",
                "the link 'appeal' of relation ESCALATE must name 'request_waiver'"),
                found(def),
                "engine-owned relation plus inadmissible link forms refused");
    }

    @Test
    @DisplayName("ABORT_TERMINAL_TARGETING: targeting plan.aborted or epic.aborted improperly")
    void abortTerminalTargetingDefects() {
        var def = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> plan.aborted
                        skipped -> epic.aborted

                state plan.aborted terminal aborted failure

                state epic.aborted terminal aborted failure
                """);

        assertEquals(violationsOf(VerificationRule.ABORT_TERMINAL_TARGETING, "verify.entry",
                "the abort terminal 'plan.aborted' must not be targeted by any declared transition",
                "the abort terminal 'epic.aborted' may only be targeted by 'cancel_landed' of 'epic.next-work'"),
                found(def),
                "targeting both abort terminals by a transition is refused");
    }

    @Test
    @DisplayName("ABORT_TERMINAL_TARGETING: abort_landed is refused and every epic-ending outcome is admitted")
    void abortTerminalTargetingAdmitsCancelLanded() {
        var admitted = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> epic.next-work
                        skipped -> verify.done

                state epic.next-work
                    auto test.land-work
                        landed -> verify.done
                        cancel_landed -> epic.aborted

                state epic.aborted terminal aborted failure
                """ + DONE_TERMINAL);
        var refusedAbort = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> epic.next-work
                        skipped -> verify.done

                state epic.next-work
                    auto test.land-work
                        landed -> verify.done
                        abort_landed -> epic.aborted

                state epic.aborted terminal aborted failure
                """ + DONE_TERMINAL);

        var refused = validator.verify(refusedAbort).violations();
        var ending = Arrays.stream(EpicNextWork.Outcome.values())
                .filter(outcome -> EpicNextWork.terminalState(cancelledHeader(), outcome)
                        .filter("epic.aborted"::equals).isPresent())
                .map(EpicNextWork.Outcome::wireName).toList();

        assertAll("the abort terminal admits cancel_landed only",
                () -> assertEquals(List.of("cancel_landed"), ending,
                        "EpicNextWork names cancel_landed for epic.aborted"),
                () -> assertEquals(List.of(), validator.verify(admitted).violations(),
                        "cancel_landed of epic.next-work is admitted"),
                () -> assertTrue(refused.stream().anyMatch(violation ->
                                violation.rule() == VerificationRule.ABORT_TERMINAL_TARGETING
                                        && violation.message().contains("'cancel_landed'")),
                        "abort_landed is refused with the rule's name"));
    }

    @Test
    @DisplayName("ABORT_TERMINAL_TARGETING: every outcome of EpicNextWork ending an epic is admitted")
    void everyEpicEndingOutcomeIsAdmitted() {
        var endings = new LinkedHashMap<String, String>();
        for (var outcome : EpicNextWork.Outcome.values()) {
            EpicNextWork.terminalState(completedHeader(), outcome)
                    .or(() -> EpicNextWork.terminalState(cancelledHeader(), outcome))
                    .ifPresent(target -> endings.put(outcome.wireName(), target));
        }
        var routes = endings.entrySet().stream()
                .map(entry -> "        " + entry.getKey() + " -> " + entry.getValue())
                .collect(Collectors.joining("\n"));
        var admitted = unit("plan", """
                                state verify.entry
                                    auto test.prepare
                                        done -> epic.next-work
                                        skipped -> verify.done
                
                                state epic.next-work
                                    auto test.land-work
                %s
                                state epic.archived terminal done success
                                state epic.aborted terminal aborted failure
                                """.formatted(routes) + DONE_TERMINAL);
        var ending = List.copyOf(endings.keySet());

        assertAll("the epic-ending outcomes are admitted",
                () -> assertEquals(List.of("archive_landed", "cancel_landed"), ending,
                        "EpicNextWork names the two epic-ending outcomes"),
                () -> assertTrue(validator.verify(admitted).violations().stream()
                                .noneMatch(violation ->
                                        violation.rule() == VerificationRule.ABORT_TERMINAL_TARGETING),
                        "the abort-terminal rule admits every epic-ending outcome"));
    }

    private static EpicHeader cancelledHeader() {
        return epicEndingHeader("epic-cancelled", EpicHeader.TerminalReason.CANCELLED);
    }

    private static EpicHeader completedHeader() {
        return epicEndingHeader("epic-completed", EpicHeader.TerminalReason.COMPLETED);
    }

    private static EpicHeader epicEndingHeader(String epicId, EpicHeader.TerminalReason reason) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("An ended epic")
                .createdAt(Instant.parse("2026-12-30T00:00:00Z"))
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(1)
                .autoStart(false)
                .overlapMaxFiles(0)
                .lifecycle(EpicHeader.Lifecycle.TERMINAL)
                .terminalReason(reason)
                .build();
    }

    @Test
    @DisplayName("LEAF_TASK_CONSTRAINT: worker unit transitions and consultation constraints")
    void leafTaskConstraints() {
        var workerDef = VerifyFixtures.parseSource("worker.pmwf", """
                ---
                name: worker-task
                description: A unit written for the tests of pm-workflow.
                type: system
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow worker-task version 1 format 1
                scope entity
                start verify.entry

                state verify.entry
                    skill pm/verify/start
                    link next proceed ()
                        do test.proceed
                            done -> verify.model

                state verify.model
                    job llm change role reviewer
                        approved -> verify.done
                        lost -> verify.done

                state verify.done terminal done success
                """);
        assertEquals(List.of(
                        new RuleStateMessage(VerificationRule.LEAF_TASK_CONSTRAINT, "verify.entry",
                                "a worker unit link transition must not enter a model job state"),
                        new RuleStateMessage(VerificationRule.OPERATOR_LINKS_APART, "verify.entry",
                                "the resting link state 'verify.entry' declares links in the worker unit 'worker-task'; "
                                        + "a model acts only through the links of its task entity, never through a "
                                        + "declared link clause"),
                        new RuleStateMessage(VerificationRule.LEAF_TASK_CONSTRAINT, "verify.model",
                                "a worker unit must not contain a model job state")),
                found(workerDef),
                "a worker unit's model job and declared links are all refused");

        var consultDef = VerifyFixtures.parseSource("consultation.pmwf", """
                ---
                name: consultation
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow consultation version 1 format 1
                scope subworkflow
                entry main -> verify.entry

                state verify.entry
                    skill pm/verify/start
                    link next consult:review ()
                        do test.proceed
                            done -> verify.target

                state verify.target
                    job llm change role reviewer
                    consult role auditor
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(
                        new RuleStateMessage(VerificationRule.LINK_ID_UNIQUE, "verify.entry",
                                "the link 'consult:review' of the state 'verify.entry' repeats the identifier of the"
                                        + " implicit link"),
                        new RuleStateMessage(VerificationRule.LEAF_TASK_CONSTRAINT, "verify.entry",
                                "a consultation task must not offer a consult link"),
                        new RuleStateMessage(VerificationRule.LEAF_TASK_CONSTRAINT, "verify.target",
                                "a consultation task must not consult further roles")),
                found(consultDef),
                "consulting links on a consultation task are refused");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: a resting link of a sub-workflow must declare a skill")
    void subWorkflowRestingLink() {
        var subwfDef = VerifyFixtures.parseSource("subwf.pmwf", """
                ---
                name: subwf.test
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow subwf.test version 1 format 1
                scope subworkflow
                entry main -> verify.entry

                state verify.entry
                    link next proceed ()
                        do test.proceed
                            done -> verify.done

                state verify.done terminal done success
                """);
        assertEquals(violationsOf(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                "the resting link state 'verify.entry' of a sub-workflow must declare a skill"),
                found(subwfDef),
                "a resting link of a sub-workflow needs a declared skill");
    }

    private static final String PLAN_RETURN = """

            state plan.return terminal returned failure
            """;

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: unregistered callee and scope mismatch")
    void subWorkflowCalleeRegistrationAndScope() {
        var unregisteredDef = unit("plan", """
                state verify.entry
                    call missing.subwf()
                        done -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(violationsOf(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                "the called sub-workflow 'missing.subwf' is not registered"),
                found(unregisteredDef),
                "a call to an unregistered sub-workflow is refused");

        var callWsDef = unit("plan", """
                state verify.entry
                    call test.workspace-unit()
                        done -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);
        assertEquals(List.of(new RuleStateMessage(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                                "the called workflow 'test.workspace-unit' has scope WORKSPACE, expected SUBWORKFLOW"),
                        new RuleStateMessage(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                                "the call routes the outcome 'done', which is not in the exit contract of"
                                        + " 'test.workspace-unit'"),
                        new RuleStateMessage(VerificationRule.INTERFACE_CALLED_UNIT, "verify.entry",
                                "the call targets 'test.workspace-unit', which declares no entry; a unit without"
                                        + " entries is never called")),
                found(callWsDef),
                "a call to a workspace unit with its exit contract is refused");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: the exit contract is the exits the callee declares plus stepped_out")
    void subWorkflowExitContractFromDeclaredExits() {
        var routed = unit("plan", """
                state verify.entry
                    call remediation.test-waiver()
                        done -> verify.done
                        waived -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);
        assertEquals(List.of(), violations(routed), "a call routing every declared exit verifies clean");

        var unrouted = unit("plan", """
                state verify.entry
                    call remediation.test-waiver()
                        done -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);
        assertEquals(callContract("verify.entry",
                "the call does not route the exit outcome 'waived' of 'remediation.test-waiver'"),
                found(unrouted),
                "a call that skips a declared exit outcome is refused");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: a settled exit outcome counts as routed")
    void settledCallExitCountsAsRouted() {
        var missingWaived = unit("plan", """
                state verify.entry
                    call remediation.test-waiver()
                        done -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);
        var missingSteppedOut = unit("plan", """
                state verify.entry
                    call remediation.test-waiver()
                        done -> verify.done
                        waived -> verify.done
                """ + DONE_TERMINAL);

        assertAll(
                () -> assertEquals(List.of(), found(validator.verify(missingWaived,
                                Map.of("verify.entry", Set.of("waived")))),
                        "a settled declared exit counts as routed"),
                () -> assertEquals(List.of(), found(validator.verify(missingSteppedOut,
                                Map.of("verify.entry", Set.of("stepped_out")))),
                        "a settled stepped_out counts as routed"),
                () -> assertEquals(callContract("verify.entry",
                                "the call does not route the exit outcome 'waived' of 'remediation.test-waiver'"),
                        found(missingWaived), "without a record the exit stays unrouted"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("de.planmarshall.workflow.verify.AdditionalRulesTest#unsettledCallPrunes")
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: an exit no record settles is still refused")
    void unsettledCallExitStillRefused(String description, Map<String, Set<String>> settled) {
        var missingWaived = unit("plan", """
                state verify.entry
                    call remediation.test-waiver()
                        done -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);

        assertEquals(callContract("verify.entry",
                        "the call does not route the exit outcome 'waived' of 'remediation.test-waiver'"),
                found(validator.verify(missingWaived, settled)),
                "an exit no record settles is still refused: " + description);
    }

    static Stream<Arguments> unsettledCallPrunes() {
        return Stream.of(
                Arguments.of("no record", Map.<String, Set<String>>of()),
                Arguments.of("a record of another state", Map.of("verify.done", Set.of("waived"))),
                Arguments.of("a record of another outcome", Map.of("verify.entry", Set.of("failed"))));
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: input mismatches for enum, int and list")
    void subWorkflowParamMismatches() {
        var def = unit("plan", """
                state verify.entry
                    call git.commit_and_push(push = invalid_val, attempts = 99, targets = [invalid_target], extra = true_val)
                        done -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                "the value 'invalid_val' of input 'push' is not in the allowed enum values [enabled,"
                        + " disabled] of 'git.commit_and_push'",
                "the integer value 99 of input 'attempts' is out of range [1..5] for 'git.commit_and_push'",
                "the list value 'invalid_target' of input 'targets' is not in the allowed enum values"
                        + " [origin, mirror] of 'git.commit_and_push'",
                "the input binding 'extra' names an undeclared input of 'git.commit_and_push'"),
                found(def),
                "enum, integer, list and unknown input bindings are refused");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: an input with a default, a fallback or the optional form may be omitted")
    void subWorkflowInputMayBeOmitted() {
        var def = unit("plan", """
                state verify.entry
                    call git.commit_and_push(push = enabled, targets = [origin])
                        done -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);

        assertEquals(List.of(), found(def), () -> "attempts carries a default");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: an optional input and a fallback input may be omitted")
    void subWorkflowOptionalAndFallbackInputsMayBeOmitted() {
        var def = unit("plan", """
                state verify.entry
                    call git.commit_and_push(push = enabled, targets = [origin])
                        done -> verify.fallback
                        stepped_out -> plan.return

                state verify.fallback
                    call test.fallback()
                        done -> verify.done
                        stepped_out -> plan.return
                """ + PLAN_RETURN + DONE_TERMINAL);

        assertEquals(List.of(), found(fallbackValidator(), def),
                () -> "an optional input and a fallback input may be omitted");
    }

    /**
     * @return a validator over {@link TestPrimitives#catalog()} plus a sub-workflow whose only input carries a
     *         fallback, so the omission of a fallback input is read at the contract of that unit
     */
    private static WorkflowValidator fallbackValidator() {
        var fallback = VerifyFixtures.parseSource("test.fallback.pmwf", """
                ---
                name: test.fallback
                description: A unit with a fallback input, written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                input: mode
                input_type: enum[strict|lenient]
                input_fallback: project.review.mode
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow test.fallback version 1 format 1
                scope subworkflow
                entry main -> test.fallback.done

                state test.fallback.done terminal done success

                state test.fallback.stepped-out terminal stepped_out stepped_out
                """);
        var units = new ArrayList<>(TestPrimitives.catalog().definitions());
        units.add(fallback);
        return new WorkflowValidator(TestPrimitives.registry(), List.of("verify.entry"),
                TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
                new WorkflowCatalog(units));
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: missing required inputs and exit outcomes")
    void subWorkflowMissingParamsAndOutcomes() {
        var def = unit("plan", """
                state verify.entry
                    call git.commit_and_push()
                        bogus -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                "the call routes the outcome 'bogus', which is not in the exit contract of"
                        + " 'git.commit_and_push'",
                "the call does not route the exit outcome 'done' of 'git.commit_and_push'",
                "the call does not route the exit outcome 'stepped_out' of 'git.commit_and_push'",
                "the call omits the required input 'push' of 'git.commit_and_push'",
                "the call omits the required input 'targets' of 'git.commit_and_push'"),
                found(def),
                "a call omitting inputs and exit outcomes is refused");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: stepped_out is owed by a call to a sub-workflow without a resting link")
    void subWorkflowSteppedOutImplicitWithoutRestingLink() {
        var def = unit("plan", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                """ + DONE_TERMINAL);

        var found = violations(def);

        assertEquals(List.of(new RuleStateMessage(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                        "the call does not route the exit outcome 'stepped_out' of 'test.depth5'")),
                found.stream().map(RuleStateMessage::of).toList(),
                "a call to a sub-workflow owes the stepped_out outcome");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: routing stepped_out to a sub-workflow without a resting link passes")
    void subWorkflowSteppedOutRoutedWithoutRestingLink() {
        var def = unit("plan", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> plan.return

                state plan.return terminal returned failure
                """ + DONE_TERMINAL);

        assertEquals(List.of(), violations(def), "routing stepped_out to a plan fallback verifies clean");
    }

    @Test
    @DisplayName("SUBWORKFLOW_CALL_CONTRACT: stepped_out owed by a call to a stepping-out sub-workflow but not routed")
    void subWorkflowSteppedOutMissing() {
        var def = unit("subworkflow", """
                state verify.entry
                    call git.commit_and_push(push = enabled, attempts = 2, targets = [origin])
                        done -> verify.done
                """ + DONE_TERMINAL);

        var found = violations(def);

        assertEquals(List.of(new RuleStateMessage(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, "verify.entry",
                        "the call does not route the exit outcome 'stepped_out' of 'git.commit_and_push'")),
                found.stream().map(RuleStateMessage::of).toList(),
                "a stepping-out callee leaves the stepped_out route owed");
    }

    @Test
    @DisplayName("QUESTION_CLASS_BINDING: question class not registered")
    void questionClassUnregistered() {
        var customQuestions = new QuestionClassRegistry(List.of(
                new QuestionClass("clarification", Set.of("answered")),
                new QuestionClass("review", Set.of("approve", "revise")),
                new QuestionClass("task", Set.of("answered")),
                new QuestionClass("setup", Set.of("answered"))));
        var customVal = new WorkflowValidator(TestPrimitives.registry(), List.of("verify.entry"),
                TestPrimitives.entityKinds(), customQuestions, SchemaRegistry.defaults(), TestPrimitives.catalog());

        var def = unit("workspace", """
                state verify.entry
                    question ask
                        answered -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(violationsOf(VerificationRule.QUESTION_CLASS_BINDING, "verify.entry",
                "the question class 'ask' of the state 'verify.entry' is not registered"),
                found(customVal, def),
                "an unregistered question class on a state is refused");
    }

    @Test
    @DisplayName("QUESTION_OUTCOMES: review class bijection and missing outcome")
    void questionAskOutcomes() {
        var passing = unit("workspace", """
                state verify.entry
                    question review
                        approve -> verify.done
                        revise -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(passing), "a bijective review question state verifies clean");

        var missing = unit("workspace", """
                state verify.entry
                    question review
                        approve -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(violationsOf(VerificationRule.QUESTION_OUTCOMES, "verify.entry",
                "the question state 'verify.entry' does not route the outcome 'revise' of the question class"
                        + " 'review'"),
                found(missing),
                "a review question skipping the revise outcome is refused");
    }

    private static List<RuleStateMessage> stepCompletion(String stateId, String... messages) {
        return violationsOf(VerificationRule.STEP_COMPLETION, stateId, messages);
    }

    @Test
    @DisplayName("STEP_COMPLETION: a duplicate in one firing and waived outside a remediation call")
    void stepCompletionDefects() {
        var def = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> verify.second
                            completes step:x as done
                        skipped -> verify.done
                            completes step:x as waived

                state verify.second
                    auto test.prepare
                        done -> verify.done
                            completes step:x as done
                        skipped -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(List.of(
                        new RuleStateMessage(VerificationRule.STEP_COMPLETION, "verify.entry",
                                "the step 'step:x' is completed as waived on a transition that is not the 'waived' outcome of a call to a remediation unit"),
                        new RuleStateMessage(VerificationRule.STEP_COMPLETION, "verify.second",
                                "the step 'step:x' is completed twice in one firing from 'verify.entry'")),
                found(def),
                "a duplicate completion and a stray waiver are refused");
    }

    @Test
    @DisplayName("STEP_COMPLETION: done on a non-SUCCESS class and on an unresolvable outcome")
    void stepCompletionDoneAdmission() {
        var classDef = unit("plan", """
                state verify.entry
                    job test.build
                        succeeded -> verify.done
                            completes step:y as done
                        failed -> verify.done
                            completes step:y as done
                        cancelled -> verify.done
                            completes step:y as failed
                """ + DONE_TERMINAL);
        assertEquals(stepCompletion("verify.entry",
                "the step 'step:y' is completed as done on an outcome of class FAILURE, which is not SUCCESS"),
                found(classDef),
                "a done completion on a FAILURE outcome is refused");

        var unknownDef = unit("plan", """
                state verify.entry
                    auto test.missing
                        done -> verify.done
                            completes step:z as done
                """ + DONE_TERMINAL);
        assertEquals(List.of(
                        new RuleStateMessage(VerificationRule.PRIMITIVE_BINDING, "verify.entry",
                                "the primitive 'test.missing' of the auto is not registered"),
                        new RuleStateMessage(VerificationRule.STEP_COMPLETION, "verify.entry",
                                "the step 'step:z' is completed on the outcome 'done', whose class cannot be established")),
                found(unknownDef),
                "an unregistered auto and an unclassed completion are refused");
    }

    @Test
    @DisplayName("STEP_COMPLETION: the classes of a task outcome, a call outcome and stepped_out admit completions")
    void stepCompletionOutcomeClasses() {
        var def = VerifyFixtures.parseSource("classify.pmwf", """
                ---
                name: verify.classify
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow verify.classify version 1 format 1
                scope subworkflow
                entry main -> verify.entry

                state verify.entry
                    job llm change role reviewer
                        approved -> verify.invocation
                            completes verify:model as done
                        lost -> verify.done
                            completes verify:model as failed
                            completes verify:call as skipped

                state verify.invocation
                    call git.commit_and_push(push = enabled, attempts = 2, targets = [origin])
                        done -> verify.done
                            completes verify:call as done
                        stepped_out -> verify.stepped-out

                state verify.done terminal done success

                state verify.stepped-out terminal stepped_out stepped_out
                """);

        assertEquals(List.of(), violations(def), "task, call and stepped_out outcomes admit completions");
    }

    @Test
    @DisplayName("STEP_COMPLETION: a question resolution outcome has no class and admits no completion")
    void stepCompletionQuestionOutcomeHasNoClass() {
        var def = unit("plan", """
                state verify.entry
                    question review
                        approve -> verify.done
                            completes verify:q as done
                        revise -> verify.done
                            completes verify:q as done
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the step 'verify:q' is completed on the outcome 'approve', whose class cannot be established",
                "the step 'verify:q' is completed on the outcome 'revise', whose class cannot be established"),
                found(def),
                "question outcomes have no class, so completions are refused");
    }

    @Test
    @DisplayName("STEP_COMPLETION: a firing path that completes no step is refused")
    void stepCompletionNoCompletionOnAPath() {
        var def = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> verify.done
                            completes step:s as done
                        skipped -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the step 'step:s' is not completed on a firing path from 'verify.entry' that ends with the outcome 'skipped' into 'verify.done'"),
                found(def),
                "a firing path completing no step is refused");
    }

    @Test
    @DisplayName("STEP_COMPLETION: an UNSETTLED outcome ends the firing early without a completion")
    void stepCompletionEarlyEndOnUnsettled() {
        var def = unit("plan", """
                state verify.entry
                    auto test.fix
                        fixed -> verify.done
                            completes step:s as done
                        fix_requested -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(List.of(), violations(def), "an unsettled outcome ends the firing without a completion");
    }

    @Test
    @DisplayName("STEP_COMPLETION: entering an implicit-failed state completes the open step as failed")
    void stepCompletionImplicitFailed() {
        var passing = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> verify.done
                            completes step:s as done
                        skipped -> plan.return

                state plan.return terminal returned failure
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(passing), "entering an implicit-failed state completes the open step");

        var completing = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> verify.done
                            completes step:s as done
                        skipped -> plan.return
                            completes step:s as failed

                state plan.return terminal returned failure
                """ + DONE_TERMINAL);
        assertEquals(stepCompletion("verify.entry",
                "the step 'step:s' is completed on the transition into 'plan.return', whose entry records the open firing as failed"),
                found(completing),
                "a completion on the failed-entry transition is refused");
    }

    @Test
    @DisplayName("STEP_COMPLETION: skipped is refused on a FAILURE outcome other than a task's infeasible")
    void stepCompletionSkippedAdmission() {
        var def = unit("plan", """
                state verify.entry
                    job test.build
                        succeeded -> verify.done
                            completes step:s as done
                        failed -> verify.done
                            completes step:s as skipped
                        cancelled -> verify.done
                            completes step:s as failed
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the step 'step:s' is completed as skipped on an outcome of class FAILURE"),
                found(def),
                "a skipped completion on a FAILURE outcome is refused");
    }

    @Test
    @DisplayName("STEP_COMPLETION: waived is admitted on the waived outcome of a call to a remediation unit")
    void stepCompletionWaivedOnRemediationCall() {
        var def = unit("plan", """
                state verify.entry
                    call remediation.test-waiver()
                        done -> verify.done
                            completes step:s as done
                        waived -> verify.done
                            completes step:s as waived
                        stepped_out -> plan.return

                state plan.return terminal returned failure
                """ + DONE_TERMINAL);

        assertEquals(List.of(), violations(def), "a waiver on a remediation call's waived outcome passes");
    }

    @Test
    @DisplayName("STEP_COMPLETION: waived is refused on a call to a unit that is no remediation unit")
    void stepCompletionWaivedOutsideRemediation() {
        var def = unit("plan", """
                state verify.entry
                    call git.commit_and_push(push = enabled, attempts = 2, targets = [origin])
                        done -> verify.done
                            completes step:s as waived
                        stepped_out -> plan.return

                state plan.return terminal returned failure
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the step 'step:s' is completed as waived on a transition that is not the 'waived' outcome of a call to a remediation unit"),
                found(def),
                "a waiver outside a remediation call is refused");
    }

    @Test
    @DisplayName("Cycle measure STEP_LIST: a hub of a unit with a step list passes, and each firing completes its step")
    void stepListOnHubOfUnitWithStepList() {
        var def = unit("plan", """
                state verify.entry
                    auto test.next-step
                        first -> verify.one
                        second -> verify.two
                        settled -> verify.done

                state verify.one
                    auto test.prepare
                        done -> verify.entry
                            completes step:one as done
                        skipped -> verify.entry
                            completes step:one as skipped

                state verify.two
                    auto test.prepare
                        done -> verify.entry
                            completes step:two as done
                        skipped -> verify.entry
                            completes step:two as skipped
                """ + DONE_TERMINAL);

        assertEquals(List.of(), violations(def), "a hub whose unit names a step list verifies clean");
    }

    @Test
    @DisplayName("Cycle measure STEP_LIST: a hub of a unit without a step list is refused")
    void stepListOnUnitWithoutStepList() {
        var def = unit("plan", """
                state verify.entry
                    auto test.next-step
                        first -> verify.done
                        second -> verify.done
                        settled -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the cycle measure STEP_LIST of the state 'verify.entry' is admitted only on the dispatch hub of a unit with a step list, but the unit 'verify.inline' completes no step"),
                found(def),
                "a hub of a unit without a step list is refused");
    }

    @Test
    @DisplayName("Cycle measure ARCHIVE_STEPS: admitted in an epic unit on the archive path that commits and lands (ADR 022)")
    void archiveStepsInEpicUnit() {
        var def = unit("epic", """
                state verify.entry
                    auto test.next-work
                        archive_uncommitted -> verify.commit
                        archived -> verify.done

                state verify.commit
                    call git.commit_and_push(push = enabled, attempts = 2, targets = [origin])
                        done -> verify.land
                        stepped_out -> verify.land

                state verify.land
                    job test.build
                        succeeded -> verify.entry
                        failed -> verify.entry
                        cancelled -> verify.entry
                """ + DONE_TERMINAL);

        assertEquals(List.of(), violations(def), "an epic archive path that commits and lands verifies clean");
    }

    @Test
    @DisplayName("Cycle measure ARCHIVE_STEPS: refused on an archive path that neither commits nor lands (ADR 022)")
    void archiveStepsWithoutCommitAndLanding() {
        var def = unit("epic", """
                state verify.entry
                    auto test.next-work
                        archive_uncommitted -> verify.done
                        archived -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the cycle measure ARCHIVE_STEPS of the state 'verify.entry' is admitted only on an archive path that commits, but no cycle through it passes a call of 'git.commit_and_push'",
                "the cycle measure ARCHIVE_STEPS of the state 'verify.entry' is admitted only on an archive path that lands, but no cycle through it passes a job state"),
                found(def),
                "an archive path that neither commits nor lands is refused");
    }

    @Test
    @DisplayName("Cycle measure ARCHIVE_STEPS: a commit call off every cycle through the state does not count (ADR 022)")
    void archiveStepsWithCommitOffTheCycle() {
        var def = unit("epic", """
                state verify.entry
                    auto test.next-work
                        archive_uncommitted -> verify.land
                        archived -> verify.commit

                state verify.land
                    job test.build
                        succeeded -> verify.entry
                        failed -> verify.entry
                        cancelled -> verify.entry

                state verify.commit
                    call git.commit_and_push(push = enabled, attempts = 2, targets = [origin])
                        done -> verify.done
                        stepped_out -> verify.wait

                state verify.wait
                    job test.build
                        succeeded -> verify.done
                        failed -> verify.done
                        cancelled -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the cycle measure ARCHIVE_STEPS of the state 'verify.entry' is admitted only on an archive path that commits, but no cycle through it passes a call of 'git.commit_and_push'"),
                found(def),
                "a commit off every cycle through the archive state is void");
    }

    @Test
    @DisplayName("Cycle measure STEP_LIST: a pass that settles two steps is refused at the hub's outcome (ADR 022)")
    void stepListPassSettlingTwoSteps() {
        var def = unit("plan", """
                state verify.entry
                    auto test.next-step
                        first -> verify.one
                        second -> verify.two
                        settled -> verify.done

                state verify.one
                    auto test.prepare
                        done -> verify.entry
                            completes step:one as done
                            completes step:other as done
                        skipped -> verify.entry
                            completes step:one as skipped
                            completes step:other as skipped

                state verify.two
                    auto test.prepare
                        done -> verify.entry
                            completes step:two as done
                        skipped -> verify.entry
                            completes step:two as skipped
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the cycle measure STEP_LIST of the state 'verify.entry' requires every pass to settle one step, but a pass that leaves it with the outcome 'first' settles more than one"),
                found(def),
                "a pass settling two steps at the hub is refused");
    }

    @Test
    @DisplayName("Cycle measure STEP_LIST: a step completed twice on a pass is refused beside the firing that completes it twice")
    void stepListPassSettlingOneStepTwice() {
        var def = unit("plan", """
                state verify.entry
                    auto test.next-step
                        first -> verify.one
                        second -> verify.two
                        settled -> verify.done

                state verify.one
                    auto test.prepare
                        done -> verify.again
                            completes step:x as done
                        skipped -> verify.entry
                            completes step:x as skipped

                state verify.again
                    auto test.proceed
                        done -> verify.entry
                            completes step:x as done

                state verify.two
                    auto test.prepare
                        done -> verify.entry
                            completes step:two as done
                        skipped -> verify.entry
                            completes step:two as skipped
                """ + DONE_TERMINAL);

        var expected = new ArrayList<RuleStateMessage>();
        expected.addAll(stepCompletion("verify.entry",
                "the cycle measure STEP_LIST of the state 'verify.entry' requires every pass to settle one step once, but a pass that leaves it with the outcome 'first' completes the step 'step:x' twice"));
        expected.addAll(stepCompletion("verify.again",
                "the step 'step:x' is completed twice in one firing from 'verify.one'"));
        assertEquals(expected, found(def), "a pass settling one step twice is refused beside its firing");
    }

    @Test
    @DisplayName("Cycle measure STEP_LIST: a step completed twice on a pass is refused where no opening begins it")
    void stepListPassCompletingOneStepTwiceWithoutOpening() {
        var def = unit("plan", """
                state verify.entry
                    auto test.next-step
                        first -> verify.one
                            completes step:x as failed
                        second -> verify.two
                        settled -> verify.done

                state verify.one
                    auto test.prepare
                        done -> verify.entry
                            completes step:x as failed
                        skipped -> verify.entry
                            completes step:x as failed

                state verify.two
                    auto test.prepare
                        done -> verify.entry
                            completes step:two as done
                        skipped -> verify.entry
                            completes step:two as skipped
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the cycle measure STEP_LIST of the state 'verify.entry' requires every pass to settle one step once, but a pass that leaves it with the outcome 'first' completes the step 'step:x' twice"),
                found(def),
                "settling one step twice without an opening is refused");
    }

    @Test
    @DisplayName("Cycle measure STEP_LIST: a path that hands its step back or leaves the step list is no pass")
    void stepListPathsThatAreNoPass() {
        var def = unit("plan", """
                state verify.entry
                    auto test.next-step
                        first -> verify.one
                        second -> verify.fix
                        settled -> verify.done

                state verify.one
                    auto test.prepare
                        done -> verify.entry
                            completes step:one as done
                        skipped -> plan.return

                state verify.fix
                    auto test.fix
                        fixed -> verify.entry
                            completes step:fix as done
                        fix_requested -> verify.entry

                state plan.return terminal returned failure
                """ + DONE_TERMINAL);

        assertEquals(List.of(), violations(def), "a hand-back or a leaving path is no pass at all");
    }

    @Test
    @DisplayName("Cycle measure ARCHIVE_STEPS: refused outside an epic unit")
    void archiveStepsOutsideEpicUnit() {
        var def = unit("plan", """
                state verify.entry
                    auto test.next-work
                        archive_uncommitted -> verify.done
                        archived -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the cycle measure ARCHIVE_STEPS of the state 'verify.entry' is admitted only in an epic unit, but the unit has scope PLAN"),
                found(def),
                "archive steps outside an epic unit are refused");
    }

    @Test
    @DisplayName("Cycle measure ATTEMPT_CAP: a FAILURE exhaustion outcome that leaves the cycle passes")
    void attemptCapLeavingTheCycle() {
        var def = unit("plan", """
                state verify.entry
                    auto test.capped
                        retry -> verify.entry
                        exhausted -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(List.of(), violations(def), "an exhaustion outcome leaving the cycle verifies clean");
    }

    @Test
    @DisplayName("Cycle measure ATTEMPT_CAP: refused when the exhaustion transition does not leave the cycle")
    void attemptCapNotLeavingTheCycle() {
        var def = unit("plan", """
                state verify.entry
                    auto test.capped
                        retry -> verify.done
                        exhausted -> verify.entry
                """ + DONE_TERMINAL);

        assertEquals(stepCompletion("verify.entry",
                "the exhaustion transition 'exhausted' of the attempt cap of the state 'verify.entry' does not leave the cycle"),
                found(def),
                "an exhaustion transition staying in the cycle is refused");
    }

    private static List<RuleStateMessage> callContract(String stateId, String... messages) {
        return Arrays.stream(messages)
                .map(message -> new RuleStateMessage(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, stateId, message))
                .toList();
    }

    private static final String STEPPED_OUT_TERMINAL = """

            state verify.stepped-out terminal stepped_out stepped_out
            """;

    @Test
    @DisplayName("Rule 6 stepped_out target: a success terminal is refused in every scope")
    void steppedOutToSuccessTerminal() {
        var def = unit("plan", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> verify.done
                """ + DONE_TERMINAL);

        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'verify.done', which is a terminal state of class SUCCESS"),
                found(def),
                "stepped_out routed to a success terminal is refused");
    }

    @Test
    @DisplayName("Rule 6 stepped_out target: a plan unit routes it to the phase's fallback state only")
    void steppedOutInPlanUnit() {
        var handBack = unit("plan", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> finalize.hand-back

                state finalize.hand-back terminal handed_back failure
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(handBack), "a plan unit routing stepped_out to hand-back verifies clean");

        var failureTerminal = unit("plan", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> verify.failed

                state verify.failed terminal failed failure
                """ + DONE_TERMINAL);
        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'verify.failed', which is not the phase's fallback state 'plan.return' or 'finalize.hand-back'"),
                found(failureTerminal),
                "stepped_out away from the phase fallback state is refused");
    }

    @Test
    @DisplayName("Rule 6 stepped_out target: an epic unit routes it to a resting state of the unit")
    void steppedOutInEpicUnit() {
        var resting = unit("epic", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> verify.rest

                state verify.rest
                    job test.build
                        succeeded -> verify.done
                        failed -> verify.done
                        cancelled -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(resting), "an epic unit routing stepped_out to a resting state passes");

        var chained = unit("epic", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> verify.retry

                state verify.retry
                    auto test.prepare
                        done -> verify.done
                        skipped -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'verify.retry', which is not a resting state of the unit"),
                found(chained),
                "stepped_out to a chained epic state is refused");
    }

    @Test
    @DisplayName("Rule 6 stepped_out target: a sub-workflow continues the step-out or handles the failure")
    void steppedOutInSubWorkflow() {
        var continuing = unit("subworkflow", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> verify.stepped-out
                """ + STEPPED_OUT_TERMINAL + DONE_TERMINAL);
        assertEquals(List.of(), violations(continuing), "a sub-workflow continuing the step-out verifies clean");

        var chained = unit("subworkflow", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> verify.retry

                state verify.retry
                    auto test.prepare
                        done -> verify.done
                        skipped -> verify.stepped-out
                """ + STEPPED_OUT_TERMINAL + DONE_TERMINAL);
        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'verify.retry', which is neither a terminal of class STEPPED_OUT or FAILURE nor a link state that continues the step-out"),
                found(chained),
                "stepped_out to a chained sub-workflow state is refused");
    }

    /**
     * A remediation unit whose call routes {@code stepped_out} to {@code target}, a state with the given id that runs
     * the given {@code auto} primitive, routing every outcome of it onwards.
     */
    private static WorkflowDefinition remediationUnit(String unitId, String target, String auto) {
        var outcomes = TestPrimitives.CHECK_BUDGETS.equals(auto) ? """
                        budget_left -> verify.done
                        exhausted_wait -> verify.stepped-out
                        exhausted -> verify.stepped-out
                """ : """
                        done -> verify.done
                        skipped -> verify.stepped-out
                """;
        return VerifyFixtures.parseSource("remediation.pmwf", """
                ---
                name: %1$s
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                entry main -> verify.entry

                state verify.entry
                    call test.depth5()
                        done -> verify.done
                        stepped_out -> %2$s

                state %2$s
                    auto %3$s
                """.formatted(unitId, target, auto) + outcomes + STEPPED_OUT_TERMINAL + DONE_TERMINAL);
    }

    private static final String NOT_THE_BUDGET_RE_CHECK = "which is neither a terminal of class STEPPED_OUT or"
            + " FAILURE, nor a link state that continues the step-out, nor the budget re-check"
            + " 'remediation-<class>.budget-check' running 'remediation.check-budgets'";

    @Test
    @DisplayName("Rule 6 stepped_out target: a remediation unit may route it to its budget re-check (ADR 024)")
    void steppedOutInRemediationUnit() {
        var budgetCheck = remediationUnit("remediation.inline", "remediation-inline.budget-check",
                TestPrimitives.CHECK_BUDGETS);
        assertEquals(List.of(), violations(budgetCheck), "a remediation unit routing to its budget re-check passes");

        var unmarked = remediationUnit("remediation.inline", "verify.recheck", TestPrimitives.PREPARE);
        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'verify.recheck', " + NOT_THE_BUDGET_RE_CHECK),
                found(unmarked),
                "a re-check without the budget-check marking is refused");
    }

    @Test
    @DisplayName("Rule 6 stepped_out target: the budget re-check is told by its state id and its primitive together")
    void steppedOutToBudgetCheckByIdAndPrimitive() {
        var wrongPrimitive = remediationUnit("remediation.inline", "remediation-inline.budget-check",
                TestPrimitives.PREPARE);
        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'remediation-inline.budget-check', " + NOT_THE_BUDGET_RE_CHECK),
                found(wrongPrimitive),
                "a budget-check id with another primitive is refused");

        var wrongId = remediationUnit("remediation.inline", "remediation-inline.recheck",
                TestPrimitives.CHECK_BUDGETS);
        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'remediation-inline.recheck', " + NOT_THE_BUDGET_RE_CHECK),
                found(wrongId),
                "a budget-check primitive under another id is refused");
    }

    @Test
    @DisplayName("Rule 6 stepped_out target: the budget re-check is admitted only inside a remediation unit")
    void steppedOutToBudgetCheckOutsideRemediationUnit() {
        var def = remediationUnit("verify.inline", "remediation-inline.budget-check", TestPrimitives.CHECK_BUDGETS);

        assertEquals(callContract("verify.entry",
                "the call routes 'stepped_out' to 'remediation-inline.budget-check', which is neither a terminal of"
                        + " class STEPPED_OUT or FAILURE nor a link state that continues the step-out"),
                found(def),
                "a budget re-check outside a remediation unit is refused");
    }

    @Test
    @DisplayName("Rule 6: the outcome stepped_out is declared only by a terminal of class STEPPED_OUT")
    void steppedOutDeclaredByWrongClass() {
        var def = unit("subworkflow", """
                state verify.entry
                    auto test.prepare
                        done -> verify.done
                        skipped -> verify.out

                state verify.out terminal stepped_out failure
                """ + DONE_TERMINAL);

        assertEquals(callContract("verify.out",
                "the terminal 'verify.out' declares the outcome 'stepped_out' with the class FAILURE; only a terminal of class STEPPED_OUT declares it"),
                found(def),
                "a FAILURE terminal declaring stepped_out is refused");
    }

    @Test
    @DisplayName("Rule 6: a single guarded done is refused, the complementary pair is admitted")
    void singleGuardedDone() {
        var def = unit("subworkflow", """
                state verify.entry
                    call git.commit_and_push(push = enabled, attempts = 2, targets = [origin])
                        done -> verify.done
                            guard result.pushed
                        stepped_out -> verify.stepped-out
                """ + STEPPED_OUT_TERMINAL + DONE_TERMINAL);

        assertEquals(callContract("verify.entry",
                "the call routes the exit outcome 'done' of 'git.commit_and_push' once under a result guard; a guarded 'done' is admitted only as the complementary pair"),
                found(def),
                "a single guarded done without its complement is refused");
    }

    @Test
    @DisplayName("Rule 6: a result guard on a link of a state that is no call is refused")
    void resultGuardOnLink() {
        var def = unit("workspace", """
                state verify.entry
                    link next proceed ()
                        do test.proceed
                            done -> verify.done
                                guard not result.pushed
                """ + DONE_TERMINAL);

        assertEquals(callContract("verify.entry",
                "a result guard is admitted only on the outcome 'done' of a call, but found on the outcome 'done' of the state 'verify.entry', which is no call"),
                found(def),
                "a result guard on a link outcome that is no call is refused");
    }

    @Test
    @DisplayName("Rule 6: a guarded done on a callee without a result schema is refused once per call")
    void resultGuardOnCalleeWithoutSchema() {
        var def = unit("subworkflow", """
                state verify.entry
                    call test.depth5()
                        done -> verify.done
                            guard result.pushed
                        done -> verify.done
                            guard not result.pushed
                        stepped_out -> verify.stepped-out
                """ + STEPPED_OUT_TERMINAL + DONE_TERMINAL);

        assertEquals(callContract("verify.entry",
                "the call guards the outcome 'done' on the result of 'test.depth5', which declares no result schema"),
                found(def),
                "a guard on a callee without a result schema is refused");
    }

    @Test
    @DisplayName("ENTITY_KIND_BINDING: the entity unit of a kind is resolved against the catalog")
    void entityUnitResolvedAgainstCatalog() {
        var unresolved = unit("plan", """
                state verify.entry
                    job llm unresolved role reviewer
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(new RuleStateMessage(VerificationRule.ENTITY_KIND_BINDING, "verify.entry",
                        "the entity unit 'test.no-such-unit' of the entity kind 'unresolved' is not registered")),
                found(unresolved),
                "an entity unit missing from the catalog is refused");

        var resolved = unit("plan", """
                state verify.entry
                    job llm change role reviewer
                        approved -> verify.done
                        lost -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(resolved), "a registered entity unit resolves without any finding");
    }

    @Test
    @DisplayName("OPERATOR_LINKS_APART: an operator wait is admitted in every scope, a worker unit declares no link")
    void operatorLinksApart() {
        var plan = unit("plan", """
                state verify.entry
                    link next proceed ()
                        do test.proceed
                            done -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(plan), "an operator wait in a plan unit verifies clean");

        var epic = unit("epic", """
                state verify.entry
                    link next proceed ()
                        do test.proceed
                            done -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(epic), "an operator wait in an epic unit verifies clean");

        var workspace = unit("workspace", """
                state verify.entry
                    link next proceed ()
                        do test.proceed
                            done -> verify.entry
                """);
        assertEquals(List.of(), violations(workspace), "an operator wait in a workspace unit verifies clean");

        var worker = VerifyFixtures.parseSource("worker.pmwf", """
                ---
                name: worker-task
                description: The task protocol unit, written with a link for the verifier tests.
                type: task
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                exit: done
                ---
                workflow worker-task version 1 format 1
                scope entity
                start verify.entry

                state verify.entry
                    link next proceed ()
                        do test.proceed
                            done -> verify.done

                state verify.done terminal done success
                """);
        assertEquals(List.of(new RuleStateMessage(VerificationRule.OPERATOR_LINKS_APART, "verify.entry",
                        "the resting link state 'verify.entry' declares links in the worker unit 'worker-task'; "
                                + "a model acts only through the links of its task entity, never through a declared link "
                                + "clause")),
                found(worker),
                "a worker unit declaring a resting link is refused");
    }

    @Test
    @DisplayName("CYCLE_AWAITED_EVENT 11b: a question state awaits the answer, so its resolution edge counts")
    void questionStateAwaitsAnswer() {
        var looping = unit("workspace", """
                state verify.entry
                    question ask
                        answered -> verify.entry
                """);
        assertEquals(List.of(), violations(looping), "a question state awaiting its answer counts as a cycle");
    }

    @Test
    @DisplayName("CYCLE_AWAITED_EVENT 11a: a measured engine-chained cycle passes, an unmeasured one is refused")
    void engineChainedCycleMeasure() {
        var measured = unit("plan", """
                state verify.entry
                    auto test.capped
                        retry -> verify.entry
                        exhausted -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(), violations(measured), "an engine-chained cycle with a measure verifies clean");

        var unmeasured = unit("plan", """
                state verify.entry
                    auto test.prepare
                        done -> verify.entry
                        skipped -> verify.done
                """ + DONE_TERMINAL);
        assertEquals(List.of(new RuleStateMessage(VerificationRule.CYCLE_AWAITED_EVENT, "verify.entry",
                        "the engine-chained cycle 'verify.entry -> verify.entry' has no cycle measure")),
                found(unmeasured),
                "an engine-chained cycle without a measure is refused");
    }
}
