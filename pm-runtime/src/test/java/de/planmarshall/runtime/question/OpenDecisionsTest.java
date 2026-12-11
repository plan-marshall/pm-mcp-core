/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The open decisions across scopes (Model Work Specification, Delivery to the Operator): every scope of the project store
 * — plans, epics, pending entries and the workspace — with since when each decision waits, and what it blocks from the
 * runtime's answer about the scope's work. The ids, the times and the envelopes are the contract of the store.
 */
@EnableGeneratorController
@DisplayName("Open decisions")
class OpenDecisionsTest {

    private static final String PLAN = "fix-relay";
    private static final String OTHER_PLAN = "other-plan";
    private static final String EPIC = "epic-one";
    private static final String ENTRY = "ent-01234567";
    private static final String SET = "Q-001";

    @TempDir
    Path temp;

    private Path base;
    private FileLockManager locks;

    @BeforeEach
    void createRuntime() throws IOException {
        base = temp.toRealPath();
        locks = new FileLockManager(event -> {
            // a lock acquisition of these tests records nothing
        });
    }

    private JournalScope plan(String planId) {
        var scope = JournalScope.plan(base, DecisionStore.PROJECT, planId);
        DecisionStore.create(scope);
        return scope;
    }

    private JournalScope epic() {
        var scope = JournalScope.epic(base, DecisionStore.PROJECT, EPIC);
        DecisionStore.create(scope);
        return scope;
    }

    private void askAndDeliver(JournalScope scope) {
        DecisionStore.append(locks, scope, DecisionStore.asked(SET, SET, DecisionStore.LANE_PART),
                DecisionStore.delivered(SET, 1));
    }

    @Test
    @DisplayName("the open decisions of every scope are listed, the earliest waiting first")
    void listsEveryScope() {
        askAndDeliver(plan(PLAN));
        askAndDeliver(epic());
        DecisionStore.createEntry(base, ENTRY);
        DecisionStore.appendToEntry(locks, JournalScope.workspace(base, DecisionStore.PROJECT), ENTRY,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART), DecisionStore.delivered(SET, 1));
        var workspace = JournalScope.workspace(base, DecisionStore.PROJECT);
        DecisionStore.create(workspace);
        DecisionStore.append(locks, workspace, DecisionStore.asked(SET, SET, DecisionStore.LANE_PART),
                DecisionStore.delivered(SET, 1, Instant.parse("2026-10-19T08:00:00Z")));

        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(DecisionStore.quiet());

        assertAll("Every scope contributes its open decision",
                () -> assertEquals(4, decisions.size(), "four scopes should have an open decision"),
                () -> assertEquals(JournalScopeType.WORKSPACE, decisions.getFirst().scopeType(),
                        "the earliest decision should be the workspace's"),
                () -> assertEquals(Instant.parse("2026-10-19T08:00:00Z"), decisions.getFirst().since(),
                        "the workspace decision should wait since its delivery"),
                () -> assertEquals(DecisionStore.AT, decisions.get(1).since(),
                        "the plan decision should wait since its delivery"),
                () -> assertEquals(List.of(DecisionBlocks.PLAN, DecisionBlocks.EPIC, DecisionBlocks.ENTRY),
                        decisions.stream().skip(1).map(decision -> decision.structure().blocks()).toList(),
                        "the other decisions should block their scopes"),
                () -> assertEquals("fix-relay/" + SET, decisions.get(1).structure().address().toString(),
                        "the plan decision should carry its address"));
    }

    @Test
    @DisplayName("a decision that was never delivered is no open decision of the operator")
    void skipsUndeliveredDecisions() {
        var other = plan(OTHER_PLAN);
        DecisionStore.append(locks, other, DecisionStore.asked(SET, SET, DecisionStore.LANE_PART));

        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(DecisionStore.quiet());

        assertTrue(decisions.isEmpty(), "an undelivered decision should not be listed");
    }

    @Test
    @DisplayName("a closed decision is no open decision")
    void skipsClosedDecisions() {
        var scope = plan(PLAN);
        DecisionStore.append(locks, scope, DecisionStore.asked(SET, SET, DecisionStore.LANE_PART),
                DecisionStore.delivered(SET, 1),
                QuestionRecord.builder().event(QuestionEvent.WITHDRAWN).questionId(SET).reason("removed_by_revision")
                        .at(DecisionStore.AT).build());

        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(DecisionStore.quiet());

        assertTrue(decisions.isEmpty(), "a withdrawn decision should not be listed");
    }

    @Test
    @DisplayName("a plan directory without its workflow state is no live plan")
    void skipsAPlanThatIsNoLivePlan() throws IOException {
        askAndDeliver(plan(PLAN));
        var orphan = JournalScope.plan(base, DecisionStore.PROJECT, "orphan-plan");
        java.nio.file.Files.createDirectories(orphan.pathBase());
        java.nio.file.Files.createDirectories(orphan.journalFile().getParent());
        DecisionStore.append(locks, orphan, DecisionStore.asked(SET, SET, DecisionStore.LANE_PART),
                DecisionStore.delivered(SET, 1));

        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(DecisionStore.quiet());

        assertAll("A plan without its state is no live plan",
                () -> assertEquals(1, decisions.size(), "only the live plan should be listed"),
                () -> assertEquals("fix-relay/Q-001", decisions.getFirst().structure().address().toString(),
                        "the live plan's decision should be the listed one"));
    }

    @Test
    @DisplayName("a directory that names no plan is skipped, not failing the listing")
    void skipsAStrayDirectory() throws IOException {
        askAndDeliver(plan(PLAN));
        java.nio.file.Files.createDirectories(
                de.planmarshall.core.store.LockKey.projectStore(base, DecisionStore.PROJECT).resolve("plans")
                        .resolve("not a plan id"));

        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(DecisionStore.quiet());

        assertEquals(1, decisions.size(), "the stray directory should not fail the listing");
    }

    @Test
    @DisplayName("the scope's work decides what the decision blocks")
    void derivesWhatTheDecisionBlocks() {
        askAndDeliver(plan(PLAN));
        var busy = DecisionStore.activity(true, true, DecisionBlocks.SETUP);

        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(busy);

        assertAll("The declared value wins and the asking task is derived",
                () -> assertEquals(DecisionBlocks.SETUP, decisions.getFirst().structure().blocks(),
                        "the declared value should be shown"),
                () -> assertEquals(1, decisions.size(), "one decision should be listed"));
    }

    @Test
    @DisplayName("a scope activity without a declaration derives the asking task")
    void derivesTheAskingTask() {
        askAndDeliver(plan(PLAN));
        var waiting = DecisionStore.activity(true, true, null);

        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(waiting);

        assertEquals(DecisionBlocks.TASK, decisions.getFirst().structure().blocks(),
                "a waiting asking task should block the task");
    }
}
