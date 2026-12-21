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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.config.RoleAssignmentValue;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PlanOverrides;
import de.planmarshall.core.store.PlanOverridesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.task.TestLocks;

/**
 * A plan's settings read with the origin of each value (PM-WF-25; Store Schemas § Project Configuration): the plan's own
 * value first, the project's and the machine's below it, the shipped {@code plan_defaults} where no level sets one, and
 * the unqualified marking of a role whose plan-level configuration has no qualification record.
 * <p>
 * The project and plan ids, the state names and the values are the fixture's contract; the instants are fixed.
 */
@EnableGeneratorController
@DisplayName("Plan settings")
class PlanSettingsTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final String PLAN = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final String MODEL = "model-" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final Instant AT = Instant.ofEpochSecond(
            Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    @TempDir
    Path base;

    private TestLocks locks;
    private JournalScope scope;
    private PlanOverridesStore store;
    private List<AuditEvent> events;

    @BeforeEach
    void setUp() {
        locks = new TestLocks();
        scope = JournalScope.plan(base, PROJECT, PLAN);
        store = new PlanOverridesStore(scope);
        events = new ArrayList<>();
        try {
            Files.createDirectories(scope.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeOverrides(Map<String, PlanOverrides.Role> roles, Map<PlanOverrides.Axis, String> axes,
            PlanOverrides.@Nullable Posture posture) {
        var values = PlanOverrides.builder()
                .roles(roles)
                .axes(axes)
                .posture(posture)
                .integrations(Map.of())
                .providers(PlanOverrides.Providers.none())
                .build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            store.write(transaction, values, PlanOverrides.NO_DOCUMENT,
                    new PlanOverrides.UpdatedBy(PlanOverrides.Channel.CLI, null), AT);
            transaction.commit();
        }
    }

    private PlanSettings.Read read(PlanAxisLevels axes, Map<String, RoleAssignmentValue> projectRoles,
            Map<String, RoleAssignmentValue> machineRoles, Set<String> qualified) {
        return PlanSettings.read(store, axes, projectRoles, machineRoles, qualified);
    }

    @Test
    @DisplayName("each value reports the origin of the level that set it")
    void eachValueReportsItsOrigin() {
        writeOverrides(Map.of("implement", new PlanOverrides.Role("opencode", null, null)),
                Map.of(PlanOverrides.Axis.LANDING, "landing.main"), null);
        var axes = PlanAxisLevels.builder()
                .level(PlanFacts.Level.PLAN, Map.of("landing", "landing.main"))
                .level(PlanFacts.Level.PROJECT, Map.of("method", "method.tests-after"))
                .build();
        var read = read(axes, Map.of("implement", RoleAssignmentValue.of("opencode", MODEL, "high")),
                Map.of(), Set.of("implement"));

        assertAll("the origins",
                () -> assertEquals(PlanSettings.Source.PLAN, read.value("landing").orElseThrow().source(),
                        "the plan's own landing is the plan's"),
                () -> assertEquals(PlanSettings.Source.PROJECT, read.value("method").orElseThrow().source(),
                        "the project's method is the project's"),
                () -> assertEquals(PlanSettings.Source.DEFAULT, read.value("asking").orElseThrow().source(),
                        "an axis no level sets is the shipped default"),
                () -> assertEquals(PlanSettings.Source.PLAN, read.value("role.implement.harness").orElseThrow()
                        .source(), "the plan's harness is the plan's"),
                () -> assertEquals(PlanSettings.Source.PROJECT, read.value("role.implement.model").orElseThrow()
                        .source(), "an absent plan model defers to the project"),
                () -> assertEquals(PlanSettings.Source.PROJECT, read.value("role.implement.effort").orElseThrow()
                        .source(), "an absent plan effort defers to the project"));
    }

    @Test
    @DisplayName("an absent override defers to the next level and its revision is carried")
    void absentOverrideDefers() {
        writeOverrides(Map.of(), Map.of(), null);
        var axes = PlanAxisLevels.builder()
                .level(PlanFacts.Level.PROJECT, Map.of("landing", "landing.files"))
                .level(PlanFacts.Level.MACHINE, Map.of("landing", "landing.main"))
                .build();

        var read = read(axes, Map.of(), Map.of(), Set.of());

        assertAll("the defers",
                () -> assertEquals(PlanSettings.Source.PROJECT, read.value("landing").orElseThrow().source(),
                        "the project wins over the machine"),
                () -> assertEquals("landing.files", read.value("landing").orElseThrow().value(),
                        "the project's variant is the one in force"),
                () -> assertEquals(1L, read.revision(), "the write's revision is carried"));
    }

    @Test
    @DisplayName("a machine value applies where the plan and the project set none")
    void machineValueApplies() {
        writeOverrides(Map.of(), Map.of(), null);
        var axes = PlanAxisLevels.builder()
                .level(PlanFacts.Level.MACHINE, Map.of("asking", "ask.every-phase"))
                .build();

        var read = read(axes, Map.of(), Map.of(), Set.of());

        assertEquals(PlanSettings.Source.MACHINE, read.value("asking").orElseThrow().source(),
                "the machine's value is the machine's");
    }

    @Test
    @DisplayName("the posture reports its level")
    void postureReportsItsLevel() {
        writeOverrides(Map.of(), Map.of(), PlanOverrides.Posture.MINIMAL);
        var axes = PlanAxisLevels.builder()
                .level(PlanFacts.Level.PLAN, Map.of(PlanAxisLevels.POSTURE_KEY, "minimal"))
                .build();

        var read = read(axes, Map.of(), Map.of(), Set.of());

        assertAll("the posture",
                () -> assertEquals("minimal", read.value(PlanAxisLevels.POSTURE_KEY).orElseThrow().value(),
                        "the posture's value is read"),
                () -> assertEquals(PlanSettings.Source.PLAN, read.value(PlanAxisLevels.POSTURE_KEY).orElseThrow()
                        .source(), "the plan set the posture"));
    }

    @Test
    @DisplayName("a plan role configuration without a qualification record is shown unqualified")
    void unqualifiedRoleIsShown() {
        writeOverrides(Map.of("implement", new PlanOverrides.Role("opencode", MODEL, null)),
                Map.of(), null);
        var axes = PlanAxisLevels.builder().build();

        var read = read(axes, Map.of(), Map.of(), Set.of());

        assertAll("the qualification",
                () -> assertTrue(read.unqualified().contains("implement"),
                        "a plan override without a record is unqualified"),
                () -> assertEquals(1, read.unqualified().size(), "only the plan's own role is marked"));
    }

    @Test
    @DisplayName("a qualified plan role configuration is not marked")
    void qualifiedRoleIsNotMarked() {
        writeOverrides(Map.of("implement", new PlanOverrides.Role("opencode", null, null)), Map.of(), null);
        var axes = PlanAxisLevels.builder().build();

        var read = read(axes, Map.of(), Map.of(), Set.of("implement"));

        assertTrue(read.unqualified().isEmpty(), "a qualified role is no unqualified one");
    }

    @Test
    @DisplayName("the plan's providers and integration variants report the plan as their origin")
    void providersAndIntegrationsReportThePlan() {
        var values = PlanOverrides.builder()
                .roles(Map.of())
                .axes(Map.of())
                .integrations(Map.of("ci", PlanOverrides.Integration.NATIVE))
                .providers(new PlanOverrides.Providers(List.of("sonar"), List.of("coderabbit")))
                .build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            store.write(transaction, values, PlanOverrides.NO_DOCUMENT,
                    new PlanOverrides.UpdatedBy(PlanOverrides.Channel.CLI, null), AT);
            transaction.commit();
        }

        var read = read(PlanAxisLevels.builder().build(), Map.of(), Map.of(), Set.of());

        assertAll("the providers",
                () -> assertEquals("sonar", read.value("providers.code_analysis").orElseThrow().value(),
                        "the code-analysis provider is read"),
                () -> assertEquals(PlanSettings.Source.PLAN, read.value("providers.code_analysis").orElseThrow()
                        .source(), "the plan set the provider"),
                () -> assertEquals("coderabbit", read.value("providers.review_bots").orElseThrow().value(),
                        "the review bot is read"),
                () -> assertEquals("native", read.value("integration.ci").orElseThrow().value(),
                        "the integration's variant is read"));
    }
}
