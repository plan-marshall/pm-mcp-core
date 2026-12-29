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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.DecisionBlocks.ScopeKind;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Decision;
import de.planmarshall.core.store.QuestionRecord.Origin;
import de.planmarshall.core.store.QuestionRecord.QuestionClass;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatRouting;
import de.planmarshall.workflow.chat.ChatRouting.DisabledReason;
import de.planmarshall.workflow.decision.DecisionScopes.ChatOffer;
import de.planmarshall.workflow.decision.DecisionScopes.EntryKind;
import de.planmarshall.workflow.decision.DecisionScopes.RoleState;
import de.planmarshall.workflow.decision.DecisionScopes.RoutedRole;
import de.planmarshall.workflow.decision.DecisionScopes.SubjectKind;

/**
 * The scopes of a decision (Model Work § Question Records &amp; Decisions; Domain Extensions § Setup Questions):
 * the setup and the entry share the plan path, with their own subject, stores, block and chat offer. The store paths,
 * the entry id form, the subject kinds and the closed wire names are the contract of the store and the specification;
 * the project, plan and epic ids are generated.
 */
// S5778 presumes a checked exception; the refusals here are unchecked IllegalArgumentException.
@SuppressWarnings("java:S5778")
@EnableGeneratorController
@DisplayName("Decision scopes")
class DecisionScopesTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String PLAN = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String EPIC = "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String ENTRY = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());

    @TempDir
    Path base;

    private DecisionScopes.Scope setup() {
        return DecisionScopes.setup(base, PROJECT);
    }

    private DecisionScopes.Scope entry() {
        return DecisionScopes.entry(base, PROJECT, new EntryId(ENTRY));
    }

    private DecisionScopes.Scope plan() {
        return DecisionScopes.plan(base, PROJECT, PLAN);
    }

    private DecisionScopes.Scope epic() {
        return DecisionScopes.epic(base, PROJECT, EPIC);
    }

    private static QuestionRecord asked(QuestionClass questionClass, String phase) {
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId("Q-001")
                .questionClass(questionClass).origin(Origin.SERVER).sourceEntity("decision-scopes-test")
                .phase(phase).questionSet("Q-001").revision(1).envelope("{}")
                .decision(new Decision("A decision", "A header", "A description", List.of(),
                        Reversibility.REVERSIBLE))
                .at(Instant.parse("2026-12-19T10:00:00Z")).build();
    }

    @Test
    @DisplayName("the setup and the entry write the stores of the workspace and the entry")
    void storesOfEachScope() {
        assertAll("Each scope names its question and decision store",
                () -> assertEquals("questions.jsonl", plan().questionLog().storePath(),
                        "a plan's question log lies at its path base"),
                () -> assertEquals("decision-log.jsonl", plan().decisionLog().storePath(),
                        "a plan's decision log lies at its path base"),
                () -> assertEquals("decision-log.jsonl", epic().decisionLog().storePath(),
                        "an epic's decision log lies at its path base"),
                () -> assertEquals("workspace/questions.jsonl", setup().questionLog().storePath(),
                        "the setup writes the workspace question log"),
                () -> assertEquals("workspace/decision-log.jsonl", setup().decisionLog().storePath(),
                        "the setup writes the workspace decision log"),
                () -> assertEquals("pending/" + ENTRY + "/questions.jsonl", entry().questionLog().storePath(),
                        "an entry writes its own question log"),
                () -> assertEquals("pending/" + ENTRY + "/decision-log.jsonl", entry().decisionLog().storePath(),
                        "an entry writes its own decision log"));
    }

    @Test
    @DisplayName("the setup is announced with its project and the entry with its entry")
    void announcementNamesItsSubject() {
        assertAll("Every scope announces its subject",
                () -> assertEquals(SubjectKind.PROJECT, setup().announcement().kind(),
                        "the setup names the project"),
                () -> assertEquals(PROJECT, setup().announcement().ref(), "the setup names its project id"),
                () -> assertEquals(SubjectKind.ENTRY, entry().announcement().kind(),
                        "the entry names the entry"),
                () -> assertEquals(ENTRY, entry().announcement().ref(), "the entry names its entry id"),
                () -> assertEquals(SubjectKind.PLAN, plan().announcement().kind(), "the plan names the plan"),
                () -> assertEquals(PLAN, plan().announcement().ref(), "the plan names its plan id"),
                () -> assertEquals(SubjectKind.EPIC, epic().announcement().kind(), "the epic names the epic"),
                () -> assertEquals(EPIC, epic().announcement().ref(), "the epic names its epic id"));
    }

    @Test
    @DisplayName("the setup blocks the setup and the entry the entry, never a plan")
    void setupAndEntryNeverHoldAPlan() {
        assertAll("Each scope blocks its own kind when it has no other runnable work",
                () -> assertEquals(DecisionBlocks.SETUP, setup().blocks(false, false, null),
                        "the setup blocks the setup"),
                () -> assertEquals(DecisionBlocks.ENTRY, entry().blocks(false, false, null),
                        "the entry blocks the entry"),
                () -> assertEquals(DecisionBlocks.PLAN, plan().blocks(false, false, null), "the plan blocks the plan"),
                () -> assertEquals(DecisionBlocks.EPIC, epic().blocks(false, false, null), "the epic blocks the epic"),
                () -> assertEquals(DecisionBlocks.SETUP, setup().blocks(false, false, DecisionBlocks.SETUP),
                        "a server-raised setup decision keeps its setup block"),
                () -> assertThrows(IllegalArgumentException.class, () -> setup().blocks(false, false,
                        DecisionBlocks.PLAN), "a setup declaration never holds a plan"),
                () -> assertThrows(IllegalArgumentException.class, () -> entry().blocks(false, false,
                        DecisionBlocks.PLAN), "an entry declaration never holds a plan"),
                () -> assertThrows(IllegalArgumentException.class, () -> entry().blocks(false, false,
                        DecisionBlocks.EPIC), "an entry declaration never holds an epic"));
    }

    @Test
    @DisplayName("the setup workflow question has no planning role and its chat is disabled with that reason")
    void setupChatDisabledWithoutPlanningRole() {
        var disabled = setup().chat(null, null, RoutedRole.qualifies());
        var offered = setup().chat("implement", null, RoutedRole.qualifies());
        var detail = Generators.letterStrings(10, 30).next();
        var unqualified = setup().chat("implement", null, new RoutedRole(RoleState.UNQUALIFIED, detail));
        var undefined = setup().chat("implement", null, new RoutedRole(RoleState.UNDEFINED, detail));

        assertAll("The setup offers chat only for a role that exists and qualifies",
                () -> assertFalse(disabled.offered(), "a workflow-raised setup question offers no chat"),
                () -> assertNull(disabled.role(), "a disabled chat names no role"),
                () -> assertEquals(DecisionScopes.NO_PLANNING_ROLE, disabled.disabledReason(),
                        "the disabled reason is no_planning_role"),
                () -> assertEquals(ChatRouting.NO_PLANNING_ROLE_DETAIL, disabled.disabledDetail(),
                        "the detail is the one of the routing"),
                () -> assertEquals(detail, unqualified.disabledDetail(), "the offer hands on the role's detail"),
                () -> assertTrue(offered.offered(), "a worker-asked setup question offers chat"),
                () -> assertEquals("implement", offered.role(), "the chat routes to the asking role"),
                () -> assertEquals(DecisionScopes.ROLE_UNQUALIFIED, unqualified.disabledReason(),
                        "an unqualified role disables chat with its reason"),
                () -> assertEquals(DecisionScopes.ROLE_UNDEFINED, undefined.disabledReason(),
                        "an undefined role disables chat with role_undefined"));
    }

    @Test
    @DisplayName("a server-raised plan, epic or entry decision routes chat to the subject's planning role")
    void planningRolesOfTheOtherScopes() {
        var detail = Generators.letterStrings(10, 30).next();
        var entry = entry();
        var qualifies = RoutedRole.qualifies();
        assertAll("Each subject names its planning role",
                () -> assertEquals(DecisionScopes.PLAN_PLANNING_ROLE,
                        plan().chat(null, null, RoutedRole.qualifies()).role(), "a plan routes chat to replan"),
                () -> assertEquals(DecisionScopes.EPIC_PLANNING_ROLE,
                        epic().chat(null, null, RoutedRole.qualifies()).role(), "an epic routes chat to decompose"),
                () -> assertEquals(DecisionScopes.ENTRY_PLANNING_ROLE,
                        entry().chat(null, EntryKind.PLAN, RoutedRole.qualifies()).role(),
                        "a plan entry routes chat to refine"),
                () -> assertEquals(DecisionScopes.EPIC_PLANNING_ROLE,
                        entry().chat(null, EntryKind.EPIC, RoutedRole.qualifies()).role(),
                        "an epic entry routes chat to decompose"),
                () -> assertEquals(DecisionScopes.ROLE_UNQUALIFIED,
                        plan().chat(null, null, new RoutedRole(RoleState.UNQUALIFIED, detail)).disabledReason(),
                        "an unqualified planning role disables chat"),
                () -> assertEquals(DecisionScopes.ROLE_UNDEFINED,
                        plan().chat(null, null, new RoutedRole(RoleState.UNDEFINED, detail)).disabledReason(),
                        "an undefined planning role disables chat"),
                () -> assertThrows(IllegalArgumentException.class, () -> entry.chat(null, null, qualifies),
                        "a server-raised entry decision needs its entry kind"));
    }

    @Test
    @DisplayName("a decision's chat on a harness that takes its tool set as advice is disabled with that reason")
    void advisoryToolSetDisablesTheDecisionsChat() {
        var advisory = new RoutedRole(RoleState.TOOL_SET_ADVISORY, Generators.letterStrings(10, 30).next());
        var asked = plan().chat("implement", null, advisory);
        var raised = epic().chat(null, null, advisory);

        assertAll("The fourth closed reason reaches a decision's chat",
                () -> assertFalse(asked.offered(), "a worker-asked decision should offer no chat"),
                () -> assertEquals(DecisionScopes.TOOL_SET_ADVISORY, asked.disabledReason(),
                        "the asked decision should name the reason"),
                () -> assertEquals(DecisionScopes.TOOL_SET_ADVISORY, raised.disabledReason(),
                        "the raised decision should name the reason"),
                // The literal is the State Catalogue's closed value.
                () -> assertEquals("tool_set_advisory", DecisionScopes.TOOL_SET_ADVISORY,
                        "the reason should be the catalogue's"));
    }

    @Test
    @DisplayName("each result of the chat's routing gives a decision's chat its role state and its detail")
    void routeGivesTheRoleState() {
        var detail = Generators.nonBlankStrings().next();

        var role = CoreGenerators.effectiveRoles(DecisionScopes.PLAN_PLANNING_ROLE).next();
        var withoutARole = new ChatRouting.Route.Disabled(DisabledReason.NO_PLANNING_ROLE, detail);

        assertAll("Every disabled reason of the routing has its role state",
                () -> assertEquals(RoutedRole.qualifies(),
                        RoutedRole.of(new ChatRouting.Route.Enabled(DecisionScopes.PLAN_PLANNING_ROLE, role, RoleForm.WARM)),
                        "an enabled route qualifies"),
                () -> assertEquals(new RoutedRole(RoleState.UNQUALIFIED, detail),
                        RoutedRole.of(new ChatRouting.Route.Disabled(DisabledReason.ROLE_UNQUALIFIED, detail)),
                        "an unqualified route is unqualified"),
                () -> assertEquals(new RoutedRole(RoleState.UNDEFINED, detail),
                        RoutedRole.of(new ChatRouting.Route.Disabled(DisabledReason.ROLE_UNDEFINED, detail)),
                        "an undefined route is undefined"),
                () -> assertEquals(new RoutedRole(RoleState.TOOL_SET_ADVISORY, detail),
                        RoutedRole.of(new ChatRouting.Route.Disabled(DisabledReason.TOOL_SET_ADVISORY, detail)),
                        "an advisory route is advisory"),
                () -> assertThrows(IllegalArgumentException.class, () -> RoutedRole.of(withoutARole),
                        "a subject without a role has no role state"));
    }

    @Test
    @DisplayName("a role that does not qualify, and a disabled chat, are never without their detail")
    void detailBelongsToTheDisabledOffer() {
        var text = Generators.letterStrings(10, 30).next();

        assertAll("The detail stands with a disabled chat alone",
                () -> assertThrows(IllegalArgumentException.class, () -> new RoutedRole(RoleState.UNDEFINED, null),
                        "an undefined role should need its detail"),
                () -> assertThrows(IllegalArgumentException.class, () -> new RoutedRole(RoleState.UNQUALIFIED, " "),
                        "a blank detail should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new RoutedRole(RoleState.QUALIFIES, text),
                        "a role that qualifies should have no detail"),
                () -> assertThrows(IllegalArgumentException.class, () -> ChatOffer.disabled(text, " "),
                        "a disabled chat should need its detail"),
                () -> assertThrows(IllegalArgumentException.class, () -> new ChatOffer(true, text, null, text),
                        "an offered chat should have no detail"));
    }

    @Test
    @DisplayName("only a plan answer in phases 3 to 6 or a task question changes the plan's intent")
    void onlyPlanIntentAnswersRecordAmendments() {
        assertAll("Intent amendments belong to later plan answers alone",
                () -> assertTrue(plan().changesPlanIntent(asked(QuestionClass.CLARIFICATION, "phase-5-execute")),
                        "a phase-5 plan answer changes intent"),
                () -> assertTrue(plan().changesPlanIntent(asked(QuestionClass.CLARIFICATION, "phase-3-outline")),
                        "a phase-3 plan answer changes intent"),
                () -> assertTrue(plan().changesPlanIntent(asked(QuestionClass.TASK, null)),
                        "a task question changes intent"),
                () -> assertFalse(plan().changesPlanIntent(asked(QuestionClass.CLARIFICATION, "phase-2-refine")),
                        "a refine answer goes to request.md"),
                () -> assertFalse(setup().changesPlanIntent(asked(QuestionClass.SETUP, null)),
                        "a setup answer creates no plan amendment"),
                () -> assertFalse(entry().changesPlanIntent(asked(QuestionClass.ASK, null)),
                        "an entry answer creates no plan amendment"));
    }

    @Test
    @DisplayName("the scope of a workspace entry resolves to the entry and its plan to the plan")
    void resolvesTheScope() {
        var workspace = setup();
        assertAll("The scope resolves by its kind",
                () -> assertEquals(ScopeKind.ENTRY, DecisionScopes.of(base, PROJECT, workspace.scope(),
                        new EntryId(ENTRY)).kind(), "a workspace with an entry is an entry scope"),
                () -> assertEquals(ScopeKind.SETUP, DecisionScopes.of(base, PROJECT, workspace.scope(), null).kind(),
                        "a workspace without an entry is the setup scope"),
                () -> assertEquals(ScopeKind.PLAN, DecisionScopes.of(base, PROJECT, plan().scope(), null).kind(),
                        "a plan scope stays a plan"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecisionScopes.of(base, PROJECT, plan().scope(), new EntryId(ENTRY)),
                        "an entry id on a plan scope is refused"));
    }
}
