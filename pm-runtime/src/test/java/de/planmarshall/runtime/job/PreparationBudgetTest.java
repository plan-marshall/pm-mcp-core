/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.BuildTimings.Residue;
import de.planmarshall.core.store.BuildTimingsStore;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The budget of a preparation (PM-EXEC-4) in the order of its sources. Contract literals that stay: the budget key, the
 * floors, the factor 1.25 of a learned value and the descriptors that make a tree need a preparation.
 */
@EnableGeneratorController
@DisplayName("PreparationBudget")
class PreparationBudgetTest {

    private static final String KEY = "npm:prepare";

    @TempDir
    Path base;

    @TempDir
    Path tree;

    private final FileLockManager locks = new FileLockManager(_ -> {
    });
    private ProjectEnrolment enrolment;

    @BeforeEach
    void describe() throws IOException {
        enrolment = CoreGenerators.projectEnrolments().next().toBuilder().commandBudgets(new TreeMap<>()).build();
        Files.writeString(tree.resolve("package.json"), "{}");
        Files.writeString(tree.resolve("pyproject.toml"), "");
    }

    private JobBudget budget(ProjectEnrolment enrolled, BuildSystem buildSystem) {
        return new PreparationBudget(base, locks).of(enrolled,
                TreePreparation.needOf(tree, buildSystem).orElseThrow());
    }

    private Path timingsFile() throws IOException {
        var directory = Files.createDirectories(LockKey.projectStore(base, enrolment.projectId()));
        return directory.resolve("build-timings.json");
    }

    private static JobBudget expected(String key, long seconds, BudgetDerivation.Kind kind, Long observations) {
        return new JobBudget(key, seconds, new BudgetDerivation(kind, observations));
    }

    @Test
    @DisplayName("without any source it is the floor of the build system")
    void floor() {
        assertEquals(expected(KEY, 300, BudgetDerivation.Kind.FLOOR_DEFAULT, null), budget(enrolment, BuildSystem.NPM),
                "npm has the floor of 300 seconds");
        assertEquals(expected("pyproject:prepare", 330, BudgetDerivation.Kind.FLOOR_DEFAULT, null),
                budget(enrolment, BuildSystem.PYPROJECT), "pyproject has the floor of 330 seconds");
    }

    @Test
    @DisplayName("the learned value comes before the floor, the operator's before it, an escalation before both")
    void order() throws Exception {
        var store = new BuildTimingsStore(
                new AtomicStoreFile(timingsFile(), LockKey.buildTimings(base, enrolment.projectId())), locks);
        store.observe(KEY, Duration.ofSeconds(400), Residue.CLEAN, Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()));
        var operator = enrolment.toBuilder().commandBudgets(new TreeMap<>(Map.of(KEY, 700L))).build();

        var learned = budget(enrolment, BuildSystem.NPM);
        var set = budget(operator, BuildSystem.NPM);
        store.escalate(KEY, 450, 1800);
        var escalated = budget(operator, BuildSystem.NPM);

        assertEquals(expected(KEY, 500, BudgetDerivation.Kind.LEARNED, 1L), learned, "the learned value has its margin");
        assertEquals(expected(KEY, 700, BudgetDerivation.Kind.OPERATOR, null), set, "the operator's budget is taken");
        assertEquals(expected(KEY, 900, BudgetDerivation.Kind.ESCALATED, null), escalated, "the escalation is taken");
    }

    @Test
    @DisplayName("timings that cannot be read leave the floor")
    void unreadableTimings() throws Exception {
        Files.writeString(timingsFile(), "{");

        assertEquals(expected(KEY, 300, BudgetDerivation.Kind.FLOOR_DEFAULT, null), budget(enrolment, BuildSystem.NPM),
                "the preparation still starts");
    }

    @Test
    @DisplayName("a timings file the system refuses to read leaves the floor")
    void refusedTimings() throws Exception {
        Files.createDirectory(timingsFile());

        assertEquals(expected(KEY, 300, BudgetDerivation.Kind.FLOOR_DEFAULT, null), budget(enrolment, BuildSystem.NPM),
                "the preparation still has a budget");
    }
}
