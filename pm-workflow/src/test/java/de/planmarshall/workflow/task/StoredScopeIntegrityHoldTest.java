/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.Integrity;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The lock-free integrity-hold reader of the task protocol (State Catalogue § Conditions, {@code integrity_breach}): a
 * stored condition of that kind answers held on every scope type, another condition or no condition answers not held,
 * an unreadable status answers held (the gate fails closed, PLAN-CL-17 D6), a missing status answers not held, and the
 * hold of one scope does not read as the hold of another.
 * <p>
 * The condition kinds, the digests and the facts are the contract the status store persists; the project, the plan and
 * the epic ids are generated.
 */
@EnableGeneratorController
@DisplayName("Stored scope integrity hold")
class StoredScopeIntegrityHoldTest {

    /** The condition kind the reader answers on (State Catalogue § Conditions); the contract, not a fixture value. */
    private static final String INTEGRITY_BREACH = "integrity_breach";

    /** The kind of another condition, whose self-remedy runs while the scope works. */
    private static final String CONFIG_DRIFT = "config_drift";

    /** The facts of a condition, a JSON object as the store persists it. */
    private static final String FACTS = "{\"causes\":[]}";

    private static final String RECORDED_DIGEST = "a".repeat(64);
    private static final String CURRENT_DIGEST = "b".repeat(64);
    private static final Instant AT = Instant.parse("2026-12-13T10:00:00Z");

    @TempDir
    Path base;

    private String project;
    private String planId;
    private String otherPlanId;
    private String epicId;

    @BeforeEach
    void draw() {
        project = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        otherPlanId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private StoredScopeIntegrityHold hold() {
        return new StoredScopeIntegrityHold(base, project);
    }

    private JournalScope journalOf(Scope scope) {
        return switch (scope.type()) {
            case PLAN -> JournalScope.plan(base, project, Objects.requireNonNull(scope.id(), "planId"));
            case EPIC -> JournalScope.epic(base, project, Objects.requireNonNull(scope.id(), "epicId"));
            case WORKSPACE -> JournalScope.workspace(base, project);
            case MACHINE -> JournalScope.machine(base);
        };
    }

    private Scope scopeOf(ScopeType type) {
        return switch (type) {
            case PLAN -> new Scope(ScopeType.PLAN, planId);
            case EPIC -> new Scope(ScopeType.EPIC, epicId);
            case WORKSPACE -> new Scope(ScopeType.WORKSPACE, null);
            case MACHINE -> new Scope(ScopeType.MACHINE, null);
        };
    }

    private static JournalScopeType journalTypeOf(ScopeType type) {
        return switch (type) {
            case PLAN -> JournalScopeType.PLAN;
            case EPIC -> JournalScopeType.EPIC;
            case WORKSPACE -> JournalScopeType.WORKSPACE;
            case MACHINE -> JournalScopeType.MACHINE;
        };
    }

    private static String phaseOf(ScopeType type) {
        return switch (type) {
            case PLAN -> "phase-5-execute";
            case EPIC -> "epic";
            case WORKSPACE -> "workspace";
            case MACHINE -> "machine";
        };
    }

    private WorkflowStatus status(Scope scope, @Nullable PendingCondition condition) {
        return WorkflowStatus.builder()
                .scopeType(journalTypeOf(scope.type()))
                .scopeId(scope.id())
                .phase(phaseOf(scope.type()))
                .state("execute.first")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .pendingCondition(condition)
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
    }

    private static PendingCondition breach() {
        return PendingCondition.builder()
                .kind(INTEGRITY_BREACH)
                .remedyAttempts(0)
                .integrities(List.of(new Integrity("store_tampered", "mcp/status.json", RECORDED_DIGEST, CURRENT_DIGEST)))
                .facts(FACTS)
                .raisedAt(AT)
                .build();
    }

    private static PendingCondition otherCondition() {
        return PendingCondition.builder()
                .kind(CONFIG_DRIFT)
                .remedyAttempts(0)
                .integrities(List.of())
                .facts(FACTS)
                .raisedAt(AT)
                .build();
    }

    private void writeStatus(Scope scope, @Nullable PendingCondition condition) {
        var store = new WorkflowStatusStore(journalOf(scope));
        try {
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), WorkflowStatusCodec.write(status(scope, condition)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ScopeType.class)
    @DisplayName("an integrity breach holds the scope of every scope type")
    void breachHoldsEveryScopeType(ScopeType type) {
        var scope = scopeOf(type);
        writeStatus(scope, breach());

        assertTrue(hold().isHeld(scope), "the breach holds the scope of a task");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ScopeType.class)
    @DisplayName("Matched control: another condition leaves the scope's tasks offerable")
    void otherConditionHoldsNoScopeType(ScopeType type) {
        var scope = scopeOf(type);
        writeStatus(scope, otherCondition());

        assertFalse(hold().isHeld(scope), "another condition leaves the scope unheld");
    }

    @Test
    @DisplayName("a scope without a condition is not held")
    void noConditionIsNotHeld() {
        var scope = scopeOf(ScopeType.PLAN);
        writeStatus(scope, null);

        assertFalse(hold().isHeld(scope), "a scope without a condition is not held");
    }

    @Test
    @DisplayName("a scope without a status document is not held")
    void missingStatusIsNotHeld() {
        assertFalse(hold().isHeld(scopeOf(ScopeType.PLAN)), "a missing status holds nothing");
    }

    @Test
    @DisplayName("an unreadable status document is held: the gate fails closed (PLAN-CL-17 D6)")
    void unreadableStatusIsHeld() {
        var scope = scopeOf(ScopeType.PLAN);
        var store = new WorkflowStatusStore(journalOf(scope));
        try {
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), "not a status".getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        assertTrue(hold().isHeld(scope), "an unreadable status holds its scope closed");
    }

    @Test
    @DisplayName("the breach of one plan does not read as the breach of another")
    void holdIsPerScope() {
        writeStatus(scopeOf(ScopeType.PLAN), breach());
        var otherPlan = new Scope(ScopeType.PLAN, otherPlanId);
        writeStatus(otherPlan, null);

        assertAll(
                () -> assertTrue(hold().isHeld(scopeOf(ScopeType.PLAN)), "the breached plan is held"),
                () -> assertFalse(hold().isHeld(otherPlan), "the other plan stays offerable"));
    }

    @Test
    @DisplayName("the port's never constant holds no scope")
    void neverHoldsNoScope() {
        assertFalse(ScopeIntegrityHold.NEVER.isHeld(scopeOf(ScopeType.EPIC)), "the never constant holds nothing");
    }

    @Test
    @DisplayName("a read without a scope is refused")
    void nullScopeIsRefused() {
        var hold = hold();
        assertThrows(NullPointerException.class, () -> hold.isHeld(null), "a null scope is refused");
    }
}
