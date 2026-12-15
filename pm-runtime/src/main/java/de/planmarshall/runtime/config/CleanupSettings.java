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

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.CompiledDefaults;
import de.planmarshall.core.config.ConfigValueDomain;
import de.planmarshall.core.config.EffectiveConfigKey;
import de.planmarshall.core.config.EffectiveConfigKeys;
import de.planmarshall.core.config.ProjectValueProposal;

/**
 * The cleanup and retention values of one project with the source of each (Timeouts &amp; Budgets § One Cleanup and §
 * Retention &amp; Rotation; Store Schemas § Project Values over Machine Values): the five cleanup durations, the
 * cleanup reminder and the four retention periods. Every value is the project's own when the project records one, the
 * machine's when it does not, and the compiled default otherwise; the same one rule of
 * {@link ProjectValueProposal} decides every project value over the machine's (ADR
 * {@code core-config/010-one-rule-decides-every-project-value-over-the-machine-s}).
 * <p>
 * The three plan-level durations — {@code plans_after_days}, {@code epics_after_days} and {@code logs_after_days} —
 * and the four retention periods are per-project values; {@code reports_after_days}, {@code unenrolled_after_days} and
 * {@code remind_after_days} belong to the machine alone, so a project value of one of them is refused. A value is
 * checked against the compiled domain of its key: a cleanup duration is {@code 7} days or more, or {@code never}; a
 * retention period is {@code 0} or more; the reminder is at least {@code 1} day.
 * <p>
 * A compiled default is read from {@link CompiledDefaults}, the table every effective-configuration computation starts
 * from. The owner constants of {@link CleanupDuration} and of this record stay and are held equal to their rows by
 * {@code CleanupDurationDefaultPinTest}; this resolver reads no compiled default of its own for a key the table holds.
 * The machine-only reminder {@code remind_after_days} is no effective key and stays with
 * {@link CleanupDurations#DEFAULT_REMIND_DAYS}.
 *
 * @param plansAfterDays           the days a finished plan is kept, with its source
 * @param epicsAfterDays           the days a finished epic is kept, with its source
 * @param logsAfterDays            the days a log of ended work is kept, with its source
 * @param reportsAfterDays         the days a read report is kept, with its source; the machine's alone
 * @param unenrolledAfterDays      the days an unenrolled project's store is kept, with its source; the machine's alone
 * @param remindAfterDays          after how many days a postponed cleanup asks again, with its source; the machine's
 *                                 alone
 * @param taskRecordsDays          the days ended queue task and job records are kept, with its source
 * @param retiredLessonBodiesDays  the days a retired lesson body is kept, with its source
 * @param archConstraintQuietDays  the quiet window of the {@code arch-constraint} lessons, with its source
 * @param workspaceRowsDays        the days the workspace scope's technical rows are kept, with its source
 * @since 0.1
 */
@Builder
public record CleanupSettings(Setting<CleanupDuration> plansAfterDays, Setting<CleanupDuration> epicsAfterDays,
Setting<CleanupDuration> logsAfterDays, Setting<CleanupDuration> reportsAfterDays,
Setting<CleanupDuration> unenrolledAfterDays, Setting<Integer> remindAfterDays, Setting<Integer> taskRecordsDays,
Setting<Integer> retiredLessonBodiesDays, Setting<Integer> archConstraintQuietDays,
Setting<Integer> workspaceRowsDays) {

    /**
     * @throws NullPointerException if a setting is {@code null}
     */
    public CleanupSettings {
        require(plansAfterDays, "plansAfterDays");
        require(epicsAfterDays, "epicsAfterDays");
        require(logsAfterDays, "logsAfterDays");
        require(reportsAfterDays, "reportsAfterDays");
        require(unenrolledAfterDays, "unenrolledAfterDays");
        require(remindAfterDays, "remindAfterDays");
        require(taskRecordsDays, "taskRecordsDays");
        require(retiredLessonBodiesDays, "retiredLessonBodiesDays");
        require(archConstraintQuietDays, "archConstraintQuietDays");
        require(workspaceRowsDays, "workspaceRowsDays");
    }

    private static void require(Setting<?> setting, String name) {
        Objects.requireNonNull(setting, name);
    }

    /** The compiled default of {@code retention.task_records_days}, in days. */
    public static final int DEFAULT_TASK_RECORDS_DAYS = 5;

    /** The compiled default of {@code retention.retired_lesson_bodies_days}, in days. */
    public static final int DEFAULT_RETIRED_LESSON_BODIES_DAYS = 0;

    /** The compiled default of {@code retention.arch_constraint_quiet_days}, in days. */
    public static final int DEFAULT_ARCH_CONSTRAINT_QUIET_DAYS = 90;

    /** The compiled default of {@code retention.workspace_rows_days}, in days. */
    public static final int DEFAULT_WORKSPACE_ROWS_DAYS = 90;

    private static final String KEY_PLANS_AFTER_DAYS = "plans_after_days";
    private static final String KEY_EPICS_AFTER_DAYS = "epics_after_days";
    private static final String KEY_LOGS_AFTER_DAYS = "logs_after_days";
    private static final String KEY_REPORTS_AFTER_DAYS = "reports_after_days";
    private static final String KEY_UNENROLLED_AFTER_DAYS = "unenrolled_after_days";
    private static final String KEY_REMIND_AFTER_DAYS = "remind_after_days";
    private static final String KEY_TASK_RECORDS_DAYS = "task_records_days";
    private static final String KEY_RETIRED_LESSON_BODIES_DAYS = "retired_lesson_bodies_days";
    private static final String KEY_ARCH_CONSTRAINT_QUIET_DAYS = "arch_constraint_quiet_days";
    private static final String KEY_WORKSPACE_ROWS_DAYS = "workspace_rows_days";

    private static final String CLEANUP_KEY_PREFIX = "local-config.cleanup.";
    private static final String RETENTION_KEY_PREFIX = "local-config.retention.";

    /**
     * Where a resolved value came from.
     *
     * @since 0.1
     */
    public enum Source {
        /** The project's own {@code local-config.json}. */
        PROJECT("project"),
        /** The machine's {@code machine-config.json}. */
        MACHINE("machine"),
        /** The compiled default of the key. */
        DEFAULT("default");

        private final String wireName;

        Source(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the source in the specification and in the runtime status */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a source
         * @return the source of that name; empty if no source has it
         */
        public static Optional<Source> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One resolved value and the level it came from.
     *
     * @param value  the effective value
     * @param source the level it was read from
     * @param <T>    the type of the value
     * @since 0.1
     */
    public record Setting<T>(T value, Source source) {

        /**
         * @throws NullPointerException if the value or the source is {@code null}
         */
        public Setting {
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(source, "source");
        }
    }

    /**
     * Resolves every value from the raw configuration blocks, each value with the level it came from.
     *
     * @param machineCleanup          the {@code cleanup} object of {@code machine-config.json}; empty when it records
     *                                none
     * @param projectCleanup          the {@code cleanup} object of the project's {@code local-config.json}; empty when
     *                                it records none
     * @param machineRetentionDefaults the {@code project_defaults.retention} object of {@code machine-config.json};
     *                                empty when it records none
     * @param projectRetention        the {@code retention} object of the project's {@code local-config.json}; empty
     *                                when it records none
     * @return the resolved values
     * @throws IllegalArgumentException if a project records a value of a machine-only key, or a value lies outside the
     *                                 domain of its key
     */
    public static CleanupSettings resolve(Map<String, Object> machineCleanup, Map<String, Object> projectCleanup,
            Map<String, Object> machineRetentionDefaults, Map<String, Object> projectRetention) {
        Objects.requireNonNull(machineCleanup, "machineCleanup");
        Objects.requireNonNull(projectCleanup, "projectCleanup");
        Objects.requireNonNull(machineRetentionDefaults, "machineRetentionDefaults");
        Objects.requireNonNull(projectRetention, "projectRetention");
        requireNoProjectValue(projectCleanup, KEY_REPORTS_AFTER_DAYS);
        requireNoProjectValue(projectCleanup, KEY_UNENROLLED_AFTER_DAYS);
        requireNoProjectValue(projectCleanup, KEY_REMIND_AFTER_DAYS);
        var plans = duration(machineCleanup, projectCleanup, KEY_PLANS_AFTER_DAYS);
        var epics = duration(machineCleanup, projectCleanup, KEY_EPICS_AFTER_DAYS);
        var logs = duration(machineCleanup, projectCleanup, KEY_LOGS_AFTER_DAYS);
        var reports = machineDuration(machineCleanup, KEY_REPORTS_AFTER_DAYS);
        var unenrolled = machineDuration(machineCleanup, KEY_UNENROLLED_AFTER_DAYS);
        var remind = machineDays(machineCleanup, KEY_REMIND_AFTER_DAYS, CleanupDurations.DEFAULT_REMIND_DAYS);
        var tasks = retention(machineRetentionDefaults, projectRetention, KEY_TASK_RECORDS_DAYS,
                compiledRetention(KEY_TASK_RECORDS_DAYS));
        var retired = retention(machineRetentionDefaults, projectRetention, KEY_RETIRED_LESSON_BODIES_DAYS,
                compiledRetention(KEY_RETIRED_LESSON_BODIES_DAYS));
        var arch = retention(machineRetentionDefaults, projectRetention, KEY_ARCH_CONSTRAINT_QUIET_DAYS,
                compiledRetention(KEY_ARCH_CONSTRAINT_QUIET_DAYS));
        var rows = retention(machineRetentionDefaults, projectRetention, KEY_WORKSPACE_ROWS_DAYS,
                compiledRetention(KEY_WORKSPACE_ROWS_DAYS));
        return CleanupSettings.builder().plansAfterDays(plans).epicsAfterDays(epics).logsAfterDays(logs)
                .reportsAfterDays(reports).unenrolledAfterDays(unenrolled).remindAfterDays(remind)
                .taskRecordsDays(tasks).retiredLessonBodiesDays(retired).archConstraintQuietDays(arch)
                .workspaceRowsDays(rows).build();
    }

    /** @return the durations of the one cleanup, as the cleanup reads them */
    public CleanupDurations durations() {
        return CleanupDurations.builder().plansAfterDays(plansAfterDays.value())
                .epicsAfterDays(epicsAfterDays.value()).logsAfterDays(logsAfterDays.value())
                .reportsAfterDays(reportsAfterDays.value()).unenrolledAfterDays(unenrolledAfterDays.value())
                .remindAfterDays(remindAfterDays.value()).build();
    }

    /** @return the days ended queue task and job records are kept */
    public int taskRecordsPeriod() {
        return taskRecordsDays.value();
    }

    /** @return the days a retired lesson body is kept */
    public int retiredLessonBodiesPeriod() {
        return retiredLessonBodiesDays.value();
    }

    /** @return the quiet window of the {@code arch-constraint} lessons, in days */
    public int archConstraintQuietPeriod() {
        return archConstraintQuietDays.value();
    }

    /** @return the days the workspace scope's technical rows are kept */
    public int workspaceRowsPeriod() {
        return workspaceRowsDays.value();
    }

    private static void requireNoProjectValue(Map<String, Object> project, String key) {
        if (project.containsKey(key)) {
            throw new IllegalArgumentException(
                    "The cleanup value '%s' belongs to the machine alone; a project records no such value: %s"
                            .formatted(key, project.get(key)));
        }
    }

    /** A duration of the three plan-level kinds: the project's value, the machine's, or the compiled default. */
    private static Setting<CleanupDuration> duration(Map<String, Object> machine, Map<String, Object> project,
            String key) {
        var machineValue = machine.containsKey(key) ? durationValue(key, machine.get(key), Source.MACHINE)
                : compiledDuration(key);
        var projectValue = project.containsKey(key) ? durationValue(key, project.get(key), Source.PROJECT) : null;
        var proposal = new ProjectValueProposal<>(machineValue, projectValue);
        return new Setting<>(proposal.effective(), source(projectValue, machine.containsKey(key)));
    }

    private static Setting<CleanupDuration> machineDuration(Map<String, Object> machine, String key) {
        var machineValue = machine.containsKey(key) ? durationValue(key, machine.get(key), Source.MACHINE)
                : compiledDuration(key);
        return new Setting<>(ProjectValueProposal.following(machineValue).effective(),
                machine.containsKey(key) ? Source.MACHINE : Source.DEFAULT);
    }

    private static CleanupDuration compiledDuration(String key) {
        var value = CompiledDefaults.valueOf(cleanupDefaultKey(key))
                .orElseThrow(() -> new IllegalStateException("The compiled table has no default for '" + key + "'"));
        if (value.isString() && "never".equals(value.text().orElseThrow())) {
            return CleanupDuration.never();
        }
        return CleanupDuration.ofDays(Math.toIntExact(value.integerValue().orElseThrow()));
    }

    private static int compiledRetention(String key) {
        return Math.toIntExact(CompiledDefaults.valueOf(RETENTION_KEY_PREFIX + key)
                .orElseThrow(() -> new IllegalStateException("The compiled table has no default for '" + key + "'"))
                .integerValue().orElseThrow());
    }

    private static String cleanupDefaultKey(String key) {
        return switch (key) {
            case KEY_PLANS_AFTER_DAYS, KEY_EPICS_AFTER_DAYS, KEY_LOGS_AFTER_DAYS -> CLEANUP_KEY_PREFIX + key;
            case KEY_REPORTS_AFTER_DAYS, KEY_UNENROLLED_AFTER_DAYS -> CLEANUP_KEY_PREFIX + KEY_PLANS_AFTER_DAYS;
            default -> throw new IllegalArgumentException("The compiled table has no cleanup value '" + key + "'");
        };
    }

    private static CleanupDuration durationValue(String key, @Nullable Object raw, Source source) {
        if (raw instanceof String text && "never".equals(text)) {
            return CleanupDuration.never();
        }
        var days = days(key, raw, source);
        return CleanupDuration.ofDays(days);
    }

    private static Setting<Integer> machineDays(Map<String, Object> machine, String key, int defaultValue) {
        if (machine.containsKey(key)) {
            var value = wholeNumber(key, machine.get(key), Source.MACHINE);
            if (value < CleanupDurations.MIN_REMIND_DAYS) {
                throw outside(key, value, Source.MACHINE);
            }
            return new Setting<>(value, Source.MACHINE);
        }
        return new Setting<>(defaultValue, Source.DEFAULT);
    }

    private static Setting<Integer> retention(Map<String, Object> machineDefaults, Map<String, Object> project,
            String key, int defaultValue) {
        var effectiveKey = RETENTION_KEY_PREFIX + key;
        var machineValue = machineDefaults.containsKey(key)
                ? days(effectiveKey, machineDefaults.get(key), Source.MACHINE) : defaultValue;
        var projectValue = project.containsKey(key) ? days(effectiveKey, project.get(key), Source.PROJECT) : null;
        var proposal = new ProjectValueProposal<>(machineValue, projectValue);
        return new Setting<>(proposal.effective(), source(projectValue, machineDefaults.containsKey(key)));
    }

    /** The level a value came from: the project's when it records one, the machine's when it records one, else the
     * compiled default. */
    private static Source source(@Nullable Object projectValue, boolean machineRecordsValue) {
        if (projectValue != null) {
            return Source.PROJECT;
        }
        return machineRecordsValue ? Source.MACHINE : Source.DEFAULT;
    }

    /**
     * Reads a whole number of days and checks it against the domain of its key. A value outside the domain — a
     * duration below {@code 7}, a retention period below {@code 0}, a reminder below {@code 1}, a non-integer — is
     * refused, naming the key, the value and the level it was read from.
     */
    private static int days(String key, @Nullable Object raw, Source source) {
        var value = wholeNumber(key, raw, source);
        var registered = registered(key);
        admit(registered, value, source);
        return value;
    }

    private static int wholeNumber(String key, @Nullable Object raw, Source source) {
        if (raw instanceof Integer integer) {
            return integer;
        }
        if (raw instanceof Long number) {
            try {
                return Math.toIntExact(number);
            } catch (ArithmeticException _) {
                throw outside(key, raw, source);
            }
        }
        throw outside(key, raw, source);
    }

    private static void admit(EffectiveConfigKey registered, int value, Source source) {
        if (!admits(registered.domain(), value)) {
            throw outside(registered.key(), value, source);
        }
    }

    private static boolean admits(ConfigValueDomain domain, int value) {
        return switch (domain) {
            case ConfigValueDomain.IntegerRange range -> (range.min() == null || value >= range.min())
                    && (range.max() == null || value <= range.max());
            case ConfigValueDomain.Enumeration enumeration -> enumeration.values().contains(Integer.toString(value));
            case ConfigValueDomain.Union union -> union.alternatives().stream().anyMatch(part -> admits(part, value));
            case ConfigValueDomain.Bool _, ConfigValueDomain.Text _, ConfigValueDomain.ListOf _,
                ConfigValueDomain.Object _ -> false;
        };
    }

    private static EffectiveConfigKey registered(String key) {
        var effectiveKey = key.startsWith(RETENTION_KEY_PREFIX) || key.startsWith(CLEANUP_KEY_PREFIX) ? key
                : cleanupKey(key);
        return EffectiveConfigKeys.find(effectiveKey)
                .orElseThrow(() -> new IllegalArgumentException("The compiled table has no key '" + effectiveKey + "'"));
    }

    /**
     * The effective key of a cleanup value: the three plan-level durations have their own keys, and the machine-only
     * report and unenrolment durations share the schema definition of the plan duration, so its key carries their
     * domain.
     */
    private static String cleanupKey(String key) {
        return switch (key) {
            case KEY_PLANS_AFTER_DAYS, KEY_EPICS_AFTER_DAYS, KEY_LOGS_AFTER_DAYS -> CLEANUP_KEY_PREFIX + key;
            case KEY_REPORTS_AFTER_DAYS, KEY_UNENROLLED_AFTER_DAYS -> CLEANUP_KEY_PREFIX + KEY_PLANS_AFTER_DAYS;
            default -> throw new IllegalArgumentException("The compiled table has no cleanup value '" + key + "'");
        };
    }

    private static IllegalArgumentException outside(String key, @Nullable Object raw, Source source) {
        return new IllegalArgumentException(
                "The value '%s' of '%s' recorded at the %s level lies outside its domain"
                        .formatted(raw, key, source.wireName()));
    }
}
