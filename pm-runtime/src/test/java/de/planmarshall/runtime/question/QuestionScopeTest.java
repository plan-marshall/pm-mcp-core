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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;

/**
 * How a scope-qualified request resolves its scope (Store Schemas Specification, Question Record): the workspace for an
 * empty id, a pending entry for an entry id, else the plan or the epic whose store directory exists; an id that names
 * both is refused rather than guessed. The plan, epic and entry ids are the contract of the store layout.
 */
@EnableGeneratorController
@DisplayName("Question scope")
class QuestionScopeTest {

    private static final String PLAN = "fix-relay";
    private static final String EPIC = "epic-one";
    private static final String ENTRY = "ent-01234567";

    @TempDir
    Path temp;

    private Path base;

    @BeforeEach
    void createBase() throws IOException {
        base = temp.toRealPath();
    }

    private void createPlan(String planId) throws IOException {
        Files.createDirectories(JournalScope.plan(base, DecisionStore.PROJECT, planId).pathBase());
    }

    private void createEpic(String epicId) throws IOException {
        Files.createDirectories(JournalScope.epic(base, DecisionStore.PROJECT, epicId).pathBase());
    }

    @Test
    @DisplayName("an empty id is the workspace scope")
    void workspace() {
        var scope = QuestionScope.resolve(base, DecisionStore.PROJECT, null).orElseThrow();

        assertAll("An empty id is the workspace",
                () -> assertEquals(JournalScopeType.WORKSPACE, scope.scope().type(),
                        "the scope should be the workspace"),
                () -> assertNull(scope.entryId(), "the workspace should name no entry"),
                () -> assertEquals("workspace", scope.scopeId(), "the workspace should be recorded as workspace"));
    }

    @Test
    @DisplayName("a blank id and the workspace name are the workspace scope")
    void blankAndWorkspaceName() {
        var blank = QuestionScope.resolve(base, DecisionStore.PROJECT, "   ").orElseThrow();
        var named = QuestionScope.resolve(base, DecisionStore.PROJECT, QuestionScope.WORKSPACE).orElseThrow();

        assertAll(
                () -> assertEquals(JournalScopeType.WORKSPACE, blank.scope().type(),
                        "a blank id should be the workspace"),
                () -> assertEquals(JournalScopeType.WORKSPACE, named.scope().type(),
                        "the workspace name should be the workspace"));
    }

    @Test
    @DisplayName("a plan id is the plan scope")
    void plan() throws Exception {
        createPlan(PLAN);

        var scope = QuestionScope.resolve(base, DecisionStore.PROJECT, PLAN).orElseThrow();

        assertAll("A plan id is the plan",
                () -> assertEquals(JournalScopeType.PLAN, scope.scope().type(), "the scope should be the plan"),
                () -> assertEquals(PLAN, scope.scopeId(), "the scope should carry the plan id"));
    }

    @Test
    @DisplayName("an epic id is the epic scope")
    void epic() throws Exception {
        createEpic(EPIC);

        var scope = QuestionScope.resolve(base, DecisionStore.PROJECT, EPIC).orElseThrow();

        assertEquals(JournalScopeType.EPIC, scope.scope().type(), "the scope should be the epic");
    }

    @Test
    @DisplayName("an entry id is the entry of the workspace scope")
    void entry() {
        var scope = QuestionScope.resolve(base, DecisionStore.PROJECT, ENTRY).orElseThrow();

        assertAll("An entry id is the entry",
                () -> assertEquals(JournalScopeType.WORKSPACE, scope.scope().type(),
                        "the entry should belong to the workspace"),
                () -> assertEquals(ENTRY, scope.scopeId(), "the scope should carry the entry id"));
    }

    @Test
    @DisplayName("an id that names a plan and an epic is refused")
    void ambiguous() throws Exception {
        createPlan(PLAN);
        createEpic(PLAN);

        assertTrue(QuestionScope.resolve(base, DecisionStore.PROJECT, PLAN).isEmpty(),
                "an ambiguous id should resolve no scope");
    }

    @Test
    @DisplayName("an id that names no scope directory is refused")
    void unknown() {
        assertTrue(QuestionScope.resolve(base, DecisionStore.PROJECT, "no-such-scope").isEmpty(),
                "an unknown id should resolve no scope");
    }

    @Test
    @DisplayName("an id that is no identifier is refused")
    void invalid() {
        assertTrue(QuestionScope.resolve(base, DecisionStore.PROJECT, "not a scope").isEmpty(),
                "an invalid id should resolve no scope");
    }
}
