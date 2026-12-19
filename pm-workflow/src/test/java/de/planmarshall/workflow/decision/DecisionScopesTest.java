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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.DecisionBlocks.ScopeKind;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Decision;
import de.planmarshall.core.store.QuestionRecord.Origin;
import de.planmarshall.core.store.QuestionRecord.QuestionClass;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.workflow.decision.DecisionScopes.SubjectKind;

/**
 * The scopes of a decision (Model Work § Question Records &amp; Decisions; Domain Extensions § Setup Questions):
 * the setup and the entry share the plan path, with their own subject, stores, block and chat offer. The project and
 * plan ids, the entry id form and the store paths are the contract of the store; the rest is generated.
 */
@EnableGeneratorController
@DisplayName("Decision scopes")
class DecisionScopesTest {

    private static final String PROJECT = "project-a";
    private static final String PLAN = "fix-relay";
    private static final String EPIC = "epic-one";
    private static final String ENTRY = "ent-01234567";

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
        var disabled = setup().chat(null, true);
        var offered = setup().chat("implement", true);
        var unqualified = setup().chat("implement", false);

        assertAll("The setup offers chat only for a role that exists and qualifies",
                () -> assertFalse(disabled.offered(), "a workflow-raised setup question offers no chat"),
                () -> assertNull(disabled.role(), "a disabled chat names no role"),
                () -> assertEquals(DecisionScopes.NO_PLANNING_ROLE, disabled.disabledReason(),
                        "the disabled reason is no_planning_role"),
                () -> assertTrue(offered.offered(), "a worker-asked setup question offers chat"),
                () -> assertEquals("implement", offered.role(), "the chat routes to the asking role"),
                () -> assertEquals(DecisionScopes.ROLE_UNQUALIFIED, unqualified.disabledReason(),
                        "an unqualified role disables chat with its reason"));
    }

    @Test
    @DisplayName("a server-raised plan, epic or entry decision routes chat to the subject's planning role")
    void planningRolesOfTheOtherScopes() {
        assertAll("Each subject names its planning role",
                () -> assertEquals(DecisionScopes.PLAN_PLANNING_ROLE, plan().chat(null, true).role(),
                        "a plan routes chat to replan"),
                () -> assertEquals(DecisionScopes.EPIC_PLANNING_ROLE, epic().chat(null, true).role(),
                        "an epic routes chat to decompose"),
                () -> assertEquals(DecisionScopes.ENTRY_PLANNING_ROLE, entry().chat(null, true).role(),
                        "an entry routes chat to refine"),
                () -> assertEquals(DecisionScopes.ROLE_UNQUALIFIED, plan().chat(null, false).disabledReason(),
                        "an unqualified planning role disables chat"));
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
                        "a plan scope stays a plan"));
    }
}
