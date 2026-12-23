/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.workflow.unit.UnitInForce.Awaits;
import de.planmarshall.workflow.unit.UnitInForce.Facts;
import de.planmarshall.workflow.unit.UnitInForce.Verdict;
import de.planmarshall.workflow.verify.AxisVariants;

/**
 * When a placed unit is in force (PM-WF-22, PM-WF-16): a new plan takes a project unit only once the base branch
 * holds it, a running plan once its worktree holds it after its sync, no plan takes a {@code landing.files} unit
 * before a commit holds it, and a machine unit is in force from its placing. The landing variants and the reasons are
 * the contract values.
 */
@DisplayName("UnitInForce")
class UnitInForceTest {

    /** The landing variants of the registry, so a variant added there is exercised here. */
    static List<String> landings() {
        return AxisVariants.LANDING_VARIANTS;
    }

    @Test
    @DisplayName("the verdict knows landing.files by the registry's name")
    void theFilesVariantIsARegisteredVariant() {
        assertTrue(AxisVariants.LANDING_VARIANTS.contains(UnitInForce.LANDING_FILES),
                "landing.files is a registered variant");
    }

    private static Facts project(String landing, boolean baseHoldsUnit, boolean worktreeHoldsUnit) {
        return Facts.builder().level(UnitResolver.Level.PROJECT).landing(landing).baseHoldsUnit(baseHoldsUnit)
                .worktreeHoldsUnit(worktreeHoldsUnit).build();
    }

    @Nested
    @DisplayName("a new plan")
    class NewPlan {

        @ParameterizedTest
        @CsvSource({"landing.pull-request,awaits_landing", "landing.main,awaits_landing",
                "landing.files,awaits_commit"})
        @DisplayName("takes a project unit only after its landing: before it the next level answers")
        void projectUnitOnlyOnceLanded(String landing, String reason) {
            var before = UnitInForce.forNewPlan(project(landing, false, false));
            var after = UnitInForce.forNewPlan(project(landing, true, false));

            assertAll("the unit under " + landing,
                    () -> assertFalse(before.inForce(), "before the landing the next level answers"),
                    () -> assertEquals(Optional.of(reason), before.waitsFor().map(Awaits::wireName),
                            "the verdict names what the unit waits for"),
                    () -> assertEquals(new Verdict(true, null), after, "once landed the unit is in force"));
        }

        @Test
        @DisplayName("never takes a landing.files unit that only a worktree or the checkout holds")
        void filesUnitNeedsACommit() {
            var uncommitted = UnitInForce.forNewPlan(project("landing.files", false, true));

            assertEquals(new Verdict(false, Awaits.COMMIT), uncommitted,
                    "no commit holds the unit, no new plan takes it");
        }
    }

    @Nested
    @DisplayName("a running plan")
    class RunningPlan {

        @ParameterizedTest
        @MethodSource("de.planmarshall.workflow.unit.UnitInForceTest#landings")
        @DisplayName("is due to adopt a project unit only after its sync with the base branch")
        void dueOnlyAfterTheSync(String landing) {
            var landedNotSynced = UnitInForce.forRunningPlan(project(landing, true, false));
            var synced = UnitInForce.forRunningPlan(project(landing, true, true));

            assertAll("the running plan under " + landing,
                    () -> assertEquals(new Verdict(false, Awaits.SYNC), landedNotSynced,
                            "landed but not synced: the plan keeps its unit"),
                    () -> assertEquals(new Verdict(true, null), synced, "after the sync the unit is due"));
        }

        @ParameterizedTest
        @CsvSource({"landing.pull-request,LANDING", "landing.main,LANDING", "landing.files,COMMIT"})
        @DisplayName("waits for the landing, or under landing.files for the commit, before any sync can bring it")
        void beforeTheLanding(String landing, Awaits reason) {
            var verdict = UnitInForce.forRunningPlan(project(landing, false, false));

            assertEquals(new Verdict(false, reason), verdict, "the unit has not reached the base branch");
        }

        @ParameterizedTest
        @CsvSource({"landing.pull-request,LANDING", "landing.main,LANDING", "landing.files,COMMIT"})
        @DisplayName("is not due for a file its worktree holds while the base branch does not")
        void aWorktreeFileAloneIsNotDue(String landing, Awaits reason) {
            var verdict = UnitInForce.forRunningPlan(project(landing, false, true));

            assertEquals(new Verdict(false, reason), verdict, "no commit of the base holds the unit");
        }
    }

    @Nested
    @DisplayName("the other levels")
    class OtherLevels {

        @ParameterizedTest
        @MethodSource("de.planmarshall.workflow.unit.UnitInForceTest#landings")
        @DisplayName("a machine unit is in force from its placing, for a new and for a running plan")
        void machineUnitFromItsPlacing(String landing) {
            var facts = Facts.builder().level(UnitResolver.Level.MACHINE).landing(landing).build();

            assertAll("the machine unit under " + landing,
                    () -> assertEquals(new Verdict(true, null), UnitInForce.forNewPlan(facts),
                            "a new plan takes the machine unit"),
                    () -> assertEquals(new Verdict(true, null), UnitInForce.forRunningPlan(facts),
                            "a running plan is due to adopt it"));
        }

        @Test
        @DisplayName("a compiled unit is always in force")
        void compiledUnitIsInForce() {
            var facts = Facts.builder().level(UnitResolver.Level.COMPILED).landing("landing.main").build();

            assertEquals(new Verdict(true, null), UnitInForce.forNewPlan(facts), "the compiled unit is in force");
        }
    }

    @Test
    @DisplayName("a verdict is in force or names what it waits for, never both and never neither")
    void verdictIsOneOrTheOther() {
        assertAll("the verdict's two forms",
                () -> assertThrows(IllegalArgumentException.class, () -> new Verdict(true, Awaits.SYNC),
                        "in force with a reason is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Verdict(false, null),
                        "not in force without a reason is refused"),
                () -> assertEquals(Optional.empty(), new Verdict(true, null).waitsFor(),
                        "a unit in force waits for nothing"));
    }
}
