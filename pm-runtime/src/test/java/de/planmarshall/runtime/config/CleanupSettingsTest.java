/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.runtime.config.CleanupSettings.Setting;
import de.planmarshall.runtime.config.CleanupSettings.Source;

/**
 * The cleanup and retention values of one project with their sources (Timeouts &amp; Budgets § One Cleanup and §
 * Retention &amp; Rotation): a project value wins over the machine's for the three plan-level durations, the machine
 * alone owns the report, unenrolment and reminder values, a value outside its compiled domain is refused, and every
 * value reports the level it came from. The bounds and the compiled defaults are the specification's contract and are
 * literal; the values around them are generated.
 */
@EnableGeneratorController
@DisplayName("Cleanup settings")
class CleanupSettingsTest {

    private static final Map<String, Object> NONE = Map.of();

    // The compiled floors and defaults of Timeouts & Budgets § One Cleanup and § Retention, the contract of the key.
    private static final int DURATION_FLOOR = 7;
    private static final int DURATION_DEFAULT = 30;
    private static final int REMIND_DEFAULT = 3;
    private static final int TASK_RECORDS_DEFAULT = 5;
    private static final int RETIRED_LESSON_BODIES_DEFAULT = 0;
    private static final int ARCH_CONSTRAINT_QUIET_DEFAULT = 90;
    private static final int WORKSPACE_ROWS_DEFAULT = 90;

    private static int daysAboveFloor() {
        return Generators.integers(DURATION_FLOOR + 1, 3650).next();
    }

    private static CleanupSettings resolve(Map<String, Object> machineCleanup, Map<String, Object> projectCleanup,
            Map<String, Object> machineRetention, Map<String, Object> projectRetention) {
        return CleanupSettings.resolve(machineCleanup, projectCleanup, machineRetention, projectRetention);
    }

    @Nested
    @DisplayName("resolving a project value over the machine's")
    class ProjectOverMachine {

        @Test
        @DisplayName("the project's three durations win, and each source says project")
        void projectWins() {
            var plans = daysAboveFloor();
            var epics = daysAboveFloor() + 1;
            var logs = daysAboveFloor() + 2;
            var machine = Map.<String, Object>of("plans_after_days", DURATION_FLOOR + 1, "epics_after_days",
                    DURATION_FLOOR + 2, "logs_after_days", DURATION_FLOOR + 3);

            var settings = resolve(machine,
                    Map.of("plans_after_days", plans, "epics_after_days", epics, "logs_after_days", logs), NONE, NONE);

            assertAll(
                    () -> assertEquals(new Setting<>(CleanupDuration.ofDays(plans), Source.PROJECT),
                            settings.plansAfterDays(), "the project's plan duration should win"),
                    () -> assertEquals(new Setting<>(CleanupDuration.ofDays(epics), Source.PROJECT),
                            settings.epicsAfterDays(), "the project's epic duration should win"),
                    () -> assertEquals(new Setting<>(CleanupDuration.ofDays(logs), Source.PROJECT),
                            settings.logsAfterDays(), "the project's log duration should win"));
        }

        @Test
        @DisplayName("a project value of the machine's report duration is refused")
        void projectReportDurationRefused() {
            Map<String, Object> project = Map.of("reports_after_days", DURATION_FLOOR + 1);
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> resolve(NONE, project, NONE, NONE), "a project report duration is refused");

            assertTrue(refusal.getMessage().contains("reports_after_days"),
                    "the refusal names the machine-only key");
        }

        @Test
        @DisplayName("a project value of the machine's unenrolment and reminder values is refused")
        void projectMachineOnlyValuesRefused() {
            Map<String, Object> unenrolled = Map.of("unenrolled_after_days", DURATION_FLOOR + 1);
            Map<String, Object> remind = Map.of("remind_after_days", 2);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> resolve(NONE, unenrolled, NONE, NONE),
                            "a project unenrolment duration should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> resolve(NONE, remind, NONE, NONE),
                            "a project reminder should be refused"));
        }

        @Test
        @DisplayName("a project retention value wins over the machine's default and says project")
        void projectRetentionWins() {
            var projectRows = Generators.integers(1, 365).next();

            var settings = resolve(NONE, NONE, Map.of("workspace_rows_days", 90),
                    Map.of("workspace_rows_days", projectRows));

            assertEquals(new Setting<>(projectRows, Source.PROJECT), settings.workspaceRowsDays(),
                    "the project's workspace retention should win");
        }
    }

    @Nested
    @DisplayName("refusing a value outside the domain of its key")
    class RefusingValues {

        @Test
        @DisplayName("never and the floor 7 are accepted, and 6 is refused")
        void durationFloor() {
            var never = resolve(Map.of("plans_after_days", "never"), NONE, NONE, NONE);
            var atFloor = resolve(Map.of("plans_after_days", DURATION_FLOOR), NONE, NONE, NONE);
            Map<String, Object> belowFloor = Map.of("plans_after_days", DURATION_FLOOR - 1);

            assertAll(
                    () -> assertEquals(CleanupDuration.never(), never.plansAfterDays().value(),
                            "never should be accepted"),
                    () -> assertEquals(CleanupDuration.ofDays(DURATION_FLOOR), atFloor.plansAfterDays().value(),
                            "the floor should be accepted"),
                    () -> assertThrows(IllegalArgumentException.class, () -> resolve(belowFloor, NONE, NONE, NONE),
                            "a duration below the floor should be refused"));
        }

        @Test
        @DisplayName("a retention value of 0 is accepted and a negative one is refused")
        void retentionFloor() {
            var zero = resolve(NONE, NONE, Map.of("task_records_days", 0), NONE);
            Map<String, Object> negative = Map.of("task_records_days", -1);

            assertAll(
                    () -> assertEquals(0, zero.taskRecordsPeriod(), "a retention of zero should be accepted"),
                    () -> assertThrows(IllegalArgumentException.class, () -> resolve(NONE, NONE, negative, NONE),
                            "a negative retention should be refused"));
        }

        @Test
        @DisplayName("a reminder below 1 is refused and 1 is accepted")
        void reminderFloor() {
            var floor = resolve(Map.of("remind_after_days", 1), NONE, NONE, NONE);
            Map<String, Object> belowFloor = Map.of("remind_after_days", 0);

            assertAll(
                    () -> assertEquals(1, floor.remindAfterDays().value(), "a reminder of 1 should be accepted"),
                    () -> assertThrows(IllegalArgumentException.class, () -> resolve(belowFloor, NONE, NONE, NONE),
                            "a reminder below 1 should be refused"));
        }

        @Test
        @DisplayName("a value of the wrong type is refused")
        void wrongType() {
            Map<String, Object> machine = Map.of("plans_after_days", true);

            assertThrows(IllegalArgumentException.class, () -> resolve(machine, NONE, NONE, NONE),
                    "a non-integer duration should be refused");
        }
    }

    @Nested
    @DisplayName("reporting the source of each value")
    class Sources {

        @Test
        @DisplayName("the compiled default is default and a machine value is machine")
        void defaultAndMachine() {
            var settings = resolve(Map.of("plans_after_days", DURATION_FLOOR + 1), NONE, NONE, NONE);

            assertAll(
                    () -> assertEquals(new Setting<>(CleanupDuration.ofDays(DURATION_DEFAULT),
                            Source.DEFAULT), settings.logsAfterDays(), "an absent value is the default"),
                    () -> assertEquals(new Setting<>(CleanupDuration.ofDays(DURATION_FLOOR + 1),
                            Source.MACHINE), settings.plansAfterDays(), "a machine value says machine"),
                    () -> assertEquals(Source.DEFAULT, settings.reportsAfterDays().source(),
                            "an absent report duration is the default"),
                    () -> assertEquals(REMIND_DEFAULT, settings.remindAfterDays().value(),
                            "the compiled reminder default applies"),
                    () -> assertEquals(TASK_RECORDS_DEFAULT, settings.taskRecordsDays().value(),
                            "the compiled task-records default applies"),
                    () -> assertEquals(RETIRED_LESSON_BODIES_DEFAULT, settings.retiredLessonBodiesDays().value(),
                            "the compiled retired-bodies default applies"),
                    () -> assertEquals(ARCH_CONSTRAINT_QUIET_DEFAULT, settings.archConstraintQuietDays().value(),
                            "the compiled quiet-window default applies"),
                    () -> assertEquals(WORKSPACE_ROWS_DEFAULT, settings.workspaceRowsDays().value(),
                            "the compiled workspace-rows default applies"));
        }

        @Test
        @DisplayName("the durations build the machine's cleanup durations")
        void durations() {
            var plans = daysAboveFloor();
            var settings = resolve(Map.of("plans_after_days", plans, "epics_after_days", DURATION_FLOOR,
                    "logs_after_days", DURATION_FLOOR, "reports_after_days", DURATION_FLOOR, "unenrolled_after_days",
                    DURATION_FLOOR, "remind_after_days", 1), NONE, NONE, NONE);

            var durations = settings.durations();

            assertAll(
                    () -> assertEquals(CleanupDuration.ofDays(plans), durations.plansAfterDays(),
                            "the plan duration should be carried"),
                    () -> assertEquals(1, durations.remindAfterDays(), "the reminder should be carried"));
        }
    }
}
