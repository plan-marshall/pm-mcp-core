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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.RemediationAction;
import de.planmarshall.workflow.engine.RemediationOutcome;

/**
 * The closed action set and the per-class outcome vocabulary of the remediation policy units (Workflow DSL
 * Specification § Remediation Policy Units), and the invariants of the unit contract over the fixture copies.
 */
@EnableGeneratorController
@DisplayName("Remediation policy units contract")
class RemediationPolicyContractTest {

    // The unit ids, the action and outcome wire names and the mutation anchors are the specification's contract.
    private static final String CI_FILE = InvariantFixtures.CI_REMEDIATION_FILE;
    private static final String MERGE_FILE = "remediation-merge-conflict.pmwf";

    static List<Arguments> unitRows() {
        return List.of(
                Arguments.of("remediation.ci-failure",
                        Set.of("retry", "fix", "loop_back", "request_waiver"),
                        Set.of("resolved", "waived", "exhausted", "fix_requested")),
                Arguments.of("remediation.review-findings",
                        Set.of("retry", "fix", "loop_back", "request_waiver"),
                        Set.of("resolved", "waived", "exhausted", "fix_requested")),
                Arguments.of("remediation.analysis",
                        Set.of("retry", "fix", "request_waiver"),
                        Set.of("resolved", "waived", "exhausted")),
                Arguments.of("remediation.build-failure",
                        Set.of("retry", "fix"),
                        Set.of("resolved", "exhausted", "fix_requested")),
                Arguments.of("remediation.merge-conflict",
                        Set.of("retry", "fix"),
                        Set.of("resolved", "exhausted")),
                Arguments.of("remediation.qgate-findings",
                        Set.of("fix", "request_waiver"),
                        Set.of("resolved", "waived", "exhausted", "fix_requested")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unitRows")
    @DisplayName("each unit of the specification table has its admitted actions and outcomes")
    void unitRowsMatchTheSpecificationTable(String unitId, Set<String> actions, Set<String> outcomes) {
        assertAll("the table row",
                () -> assertEquals(actions, RemediationAction.admittedBy(unitId).orElseThrow()
                                .stream().map(RemediationAction::wireName).collect(Collectors.toSet()),
                        "the admitted actions match the specification table"),
                () -> assertEquals(outcomes, RemediationOutcome.admittedBy(unitId).orElseThrow()
                                .stream().map(RemediationOutcome::wireName).collect(Collectors.toSet()),
                        "the admitted outcomes match the specification table"));
    }

    @Test
    @DisplayName("the closed action set carries the four actions and the retry reason enumeration")
    void closedActionSet() {
        assertAll("the action vocabulary",
                () -> assertEquals(List.of("retry", "fix", "loop_back", "request_waiver"),
                        List.of(RemediationAction.values()).stream().map(RemediationAction::wireName).toList(),
                        "the closed action set is complete and ordered"),
                () -> assertEquals(RemediationAction.RETRY_REASONS, Set.of("flaky", "infra", "timeout"),
                        "the retry reasons are the closed enumeration"),
                () -> assertEquals(Set.of("resolved", "waived", "exhausted", "fix_requested"),
                        List.of(RemediationOutcome.values()).stream().map(RemediationOutcome::wireName)
                                .collect(Collectors.toSet()),
                        "the domain outcomes are the closed set"));
    }

    @Test
    @DisplayName("the CI-failure and merge-conflict fixture copies pass the verifier and their invariants")
    void fixtureCopiesPass() {
        assertAll("both fixture copies",
                () -> assertEquals(List.of(), check(parse(CI_FILE, source(CI_FILE))).stream().toList(),
                        "the CI-failure fixture passes"),
                () -> assertEquals(List.of(), check(parse(MERGE_FILE, source(MERGE_FILE))).stream().toList(),
                        "the merge-conflict fixture passes"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unitRows")
    @DisplayName("a unit declares every bindable action its class admits, and none beside them (INV-REM-1)")
    void declaredActionsAreTheClassActions(String unitId, Set<String> actions, Set<String> outcomes) {
        var bindable = new TreeSet<>(actions);
        bindable.remove("request_waiver");
        var foreign = new TreeSet<>(RemediationAction.BINDABLE);
        foreign.removeAll(bindable);

        assertAll("the declared actions of " + unitId,
                () -> assertEquals(List.of(), actionViolations(unitId, bindable),
                        "every admitted bindable action may be declared"),
                () -> assertAll("each action of another class", foreign.stream().map(action -> () -> {
                    var declared = new TreeSet<>(bindable);
                    declared.add(action);
                    assertTrue(actionViolations(unitId, declared).stream()
                                    .anyMatch(message -> message.contains(unitId) && message.contains("admits only")),
                            "an action the class does not admit is refused");
                })));
    }

    /** @return the messages of INV-REM-1 on the actions of a unit of the given id that declares the given ones */
    private static List<String> actionViolations(String unitId, Set<String> declared) {
        var text = source(CI_FILE).replace("remediation.ci-failure", unitId)
                .replace("list<enum[retry|fix|loop_back]>", "list<enum[" + String.join("|", declared) + "]>");
        return check(parse(unitId.substring(unitId.indexOf('.') + 1) + ".pmwf", text)).stream()
                .filter(violation -> violation.id() == InvariantId.INV_REM_1).map(InvariantViolation::message)
                .filter(message -> message.contains("declares the actions")).toList();
    }

    @Test
    @DisplayName("a copy binding an action outside the closed set is refused with the unit named")
    void actionOutsideTheSetRefused() {
        var mutated = mutate(CI_FILE, source(CI_FILE),
                "input_type: list<enum[retry|fix|loop_back]>", "input_type: list<enum[retry|fix|deploy]>");

        var found = check(parse(CI_FILE, mutated));

        assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_1
                        && violation.message().contains("remediation.ci-failure")
                        && violation.message().contains("deploy")),
                "the unit and the unknown action are named");
    }

    @Test
    @DisplayName("the merge-conflict unit offered request_waiver is refused with the unit named")
    void mergeConflictRequestWaiverRefused() {
        var mutated = mutate(MERGE_FILE, source(MERGE_FILE),
                "        infeasible -> remediation-merge.conservative",
                "        request_waiver -> remediation-merge.exhausted\n"
                        + "        infeasible -> remediation-merge.conservative");

        var found = check(parse(MERGE_FILE, mutated));

        assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_1
                        && violation.message().contains("remediation.merge-conflict")
                        && violation.message().contains("request_waiver")),
                "the non-waivable unit may not offer request_waiver");
    }

    @Test
    @DisplayName("the merge-conflict unit offered request_waiver in its bound actions is refused")
    void mergeConflictBoundRequestWaiverRefused() {
        var mutated = mutate(MERGE_FILE, source(MERGE_FILE),
                "input_type: list<enum[retry|fix]>", "input_type: list<enum[retry|fix|request_waiver]>");

        var found = check(parse(MERGE_FILE, mutated));

        assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_1
                        && violation.message().contains("remediation.merge-conflict")
                        && violation.message().contains("does not admit")),
                "the non-waivable unit may not bind request_waiver");
    }

    @Test
    @DisplayName("a copy declaring an outcome its class does not admit is refused with the unit named")
    void outcomeNotAdmittedRefused() {
        var mutated = mutate(MERGE_FILE, source(MERGE_FILE),
                "state remediation-merge.exhausted terminal exhausted failure", """
                state remediation-merge.exhausted terminal exhausted failure
                
                state remediation-merge.waived terminal waived success""");

        var found = check(parse(MERGE_FILE, mutated));

        assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_1
                        && violation.message().contains("remediation.merge-conflict")
                        && violation.message().contains("does not admit the outcome 'waived'")),
                "the unit and the inadmissible outcome are named");
    }

    @Test
    @DisplayName("the waiver wait is entered only from the decision task's request_waiver")
    void waiverWaitEnteredOnlyFromRequestWaiver() {
        var budgetEntry = qgateMutated(
                "        exhausted_wait -> remediation-qgate.exhausted\n",
                "        exhausted_wait -> remediation-qgate.waiver-wait\n");
        var selfEntry = qgateMutated("        declined -> remediation-qgate.exhausted\n",
                "        declined -> remediation-qgate.waiver-wait\n");

        assertAll("both entries refused",
                () -> assertTrue(budgetEntry.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_3
                                && violation.message().contains("remediation.qgate-findings")
                                && violation.message().contains("enters the waiver wait")),
                        "the budget-check entry is refused and the unit named"),
                () -> assertTrue(selfEntry.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_3
                                && violation.message().contains("remediation.qgate-findings")
                                && violation.message().contains("enters the waiver wait")),
                        "the waiver wait's self entry is refused"));
    }

    @Test
    @DisplayName("a declined and a cancelled waiver wait each route to the exhausted terminal")
    void declinedAndCancelledRouteToExhausted() {
        var declined = qgateMutated("        declined -> remediation-qgate.exhausted\n",
                "        declined -> remediation-qgate.budget-check\n");
        var cancelled = qgateMutated("        cancelled -> remediation-qgate.exhausted\n",
                "        cancelled -> remediation-qgate.budget-check\n");

        assertAll("both routes refused",
                () -> assertTrue(declined.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_3
                                && violation.message().contains("routes 'declined' to 'remediation-qgate.budget-check'")
                                && violation.message().contains("not to the exhausted terminal")),
                        "a declined waiver may not continue to budget-check"),
                () -> assertTrue(cancelled.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_3
                                && violation.message().contains("routes 'cancelled' to 'remediation-qgate.budget-check'")
                                && violation.message().contains("not to the exhausted terminal")),
                        "a cancelled waiver may not continue to budget-check"));
    }

    @Test
    @DisplayName("a template that declares the removed waiver_wait_seconds input is refused")
    void waiverWaitInputRefused() {
        var mutated = qgateMutated("input: fix_budget\ninput_type: int[0..5]\n", """
                input: fix_budget
                input_type: int[0..5]
                input: waiver_wait_seconds
                input_type: int[0..86400]
                """);

        assertTrue(mutated.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_1
                        && violation.message().contains("remediation.qgate-findings")
                        && violation.message().contains("'waiver_wait_seconds'")),
                "the removed input is refused with its name and the unit");
    }

    private static String source(String file) {
        return InvariantFixtures.read(file);
    }

    private static String mutate(String file, String text, String find, String replace) {
        var mutation = new InvariantFixtures.Mutation("test mutation", file, find, replace);
        return mutation.apply(text);
    }

    private static WorkflowDefinition parse(String file, String text) {
        return InvariantFixtures.parse(file, text, UnitOrigin.DEFAULT);
    }

    private static List<InvariantViolation> check(WorkflowDefinition unit) {
        var entityKinds = MERGE_FILE.equals(fileOf(unit))
                ? InvariantFixtures.entityKinds()
                .with(new EntityKind("remediation-decision", null, "test.evaluate-merge-decision"))
                : InvariantFixtures.entityKinds();
        var rules = InvariantFixtures.validator(entityKinds).verify(unit);
        var invariants = InvariantFixtures.invariants(List.of(unit), CompiledInvariants.Subject.PROJECT_REPLACEMENT);
        return invariants.check(unit, rules, List.of(), null);
    }

    private static String fileOf(WorkflowDefinition unit) {
        return "remediation.merge-conflict".equals(unit.id()) ? MERGE_FILE : CI_FILE;
    }

    private static List<InvariantViolation> qgateMutated(String find, String replace) {
        var text = new InvariantFixtures.Mutation("qgate mutation", InvariantFixtures.REMEDIATION_FILE, find, replace)
                .apply(InvariantFixtures.read(InvariantFixtures.REMEDIATION_FILE));
        var unit = parse(InvariantFixtures.REMEDIATION_FILE, text);
        return new ArrayList<>(check(unit));
    }
}
