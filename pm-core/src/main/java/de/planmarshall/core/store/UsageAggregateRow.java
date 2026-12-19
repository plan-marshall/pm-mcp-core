/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.UsageRow;

/**
 * One row of the machine's usage aggregate {@code <PM_MCP_BASE>/state/usage-aggregate.jsonl} (Store Schemas § Machine
 * Stores, Usage aggregate): what a deleted plan or an archived epic's deleted machine store used, per UTC day, project,
 * model and role, in tokens with their coverage. The rows survive the deletion so the models' windows keep counting the
 * deleted work.
 * <p>
 * A row names exactly one of {@code plan_id} and {@code epic_id}: a plan's row carries the deleted plan, an epic's row
 * the deleted epic, and a row with both or neither is refused naming both members. A token figure that could not be
 * measured is {@code unmeasured} — the {@code null} component that the codec writes as that word — never {@code 0};
 * {@code total_is_floor} is true exactly while {@code tasks_unmeasured} is above zero. The read port onto the rows is
 * {@link de.planmarshall.core.spi.UsageRows}.
 *
 * @param formatVersion   the format version of the document; 1
 * @param day             the UTC day the usage belongs to
 * @param projectId       the project
 * @param model           the model
 * @param role            the role the model served
 * @param calls           the model calls of the day, at least 0
 * @param tokensIn        the input tokens; {@code null} when unmeasured
 * @param tokensOut       the output tokens; {@code null} when unmeasured
 * @param totalTokens     the total tokens; {@code null} when unmeasured
 * @param tasks           the tasks of the day, at least 0
 * @param tasksUnmeasured the tasks whose usage was unmeasured, at most {@code tasks}
 * @param totalIsFloor    whether the total is a lower bound because a task of the day is unmeasured
 * @param planId          the deleted plan; {@code null} for an epic's row
 * @param epicId          the deleted epic; {@code null} for a plan's row
 * @param addedAt         the instant the row was appended
 * @since 0.1
 */
@Builder
public record UsageAggregateRow(int formatVersion, LocalDate day, String projectId, String model, String role,
long calls, @Nullable Long tokensIn, @Nullable Long tokensOut, @Nullable Long totalTokens, long tasks,
long tasksUnmeasured, boolean totalIsFloor, @Nullable String planId, @Nullable String epicId, Instant addedAt) {

    /** The one format version of the usage-aggregate document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of a project, plan or epic identifier, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern IDENTIFIER = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /** The longest model identifier a row admits. */
    static final int MAX_MODEL_LENGTH = 128;

    /** The longest role name a row admits. */
    static final int MAX_ROLE_LENGTH = 64;

    /**
     * @throws NullPointerException     if the day, the project, the model, the role or the added instant is {@code null}
     * @throws IllegalArgumentException if the format version is another one, a member breaks its grammar, a count or
     *                                  a measured token figure is negative, {@code tasks_unmeasured} exceeds
     *                                  {@code tasks}, the floor marker disagrees with the unmeasured count, or the row
     *                                  does not name exactly one of {@code plan_id} and {@code epic_id}
     */
    public UsageAggregateRow {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(day, "day");
        requireIdentifier(projectId, "project_id");
        requireText(model, MAX_MODEL_LENGTH, "model");
        requireText(role, MAX_ROLE_LENGTH, "role");
        requireNonNegative(calls, "calls");
        requireNonNegative(tasks, "tasks");
        requireNonNegative(tasksUnmeasured, "tasks_unmeasured");
        requireNonNegative(tokensIn, "tokens_in");
        requireNonNegative(tokensOut, "tokens_out");
        requireNonNegative(totalTokens, "total_tokens");
        if (tasksUnmeasured > tasks) {
            throw new IllegalArgumentException("'tasks_unmeasured' exceeds 'tasks'");
        }
        if (totalIsFloor != (tasksUnmeasured > 0)) {
            throw new IllegalArgumentException("'total_is_floor' is true exactly while 'tasks_unmeasured' is above 0");
        }
        if ((planId == null) == (epicId == null)) {
            throw new IllegalArgumentException(
                    "A usage aggregate row names exactly one of 'plan_id' and 'epic_id', not both and not neither");
        }
        if (planId != null) {
            requireIdentifier(planId, "plan_id");
        }
        if (epicId != null) {
            requireIdentifier(epicId, "epic_id");
        }
        Objects.requireNonNull(addedAt, "added_at");
    }

    /**
     * @return the row as the read port {@link de.planmarshall.core.spi.UsageRows} answers it
     */
    public UsageRow toUsageRow() {
        return new UsageRow(day, projectId, model, role, calls, tokensIn, tokensOut, totalTokens, tasks,
                tasksUnmeasured, totalIsFloor);
    }

    /**
     * Aggregates a plan's or epic's metrics task rows into the usage aggregate rows the deletion keeps, one per UTC day,
     * model and role, in the model's and role's order. A row whose model or role is absent or blank carries no label a
     * figure can carry and is left out.
     *
     * @param metrics    the task rows of the scope's metrics store
     * @param projectId  the project
     * @param planId     the deleted plan; {@code null} for an epic
     * @param epicId     the deleted epic; {@code null} for a plan
     * @param addedAt    the instant the rows are appended
     * @return the rows, sorted by day, model and role
     * @throws IllegalArgumentException if neither or both of the plan and the epic are named
     */
    public static List<UsageAggregateRow> fromMetrics(Collection<MetricsRow> metrics, String projectId,
            @Nullable String planId, @Nullable String epicId, Instant addedAt) {
        Objects.requireNonNull(metrics, "metrics");
        if ((planId == null) == (epicId == null) || projectId == null) {
            throw new IllegalArgumentException(
                    "A usage aggregate row names a project and exactly one of 'plan_id' and 'epic_id'");
        }
        var groups = new LinkedHashMap<Key, List<MetricsRow>>();
        for (var row : metrics) {
            if (row.model() == null || row.model().isBlank() || row.role() == null || row.role().isBlank()) {
                continue;
            }
            var day = row.recordedAt().atZone(ZoneOffset.UTC).toLocalDate();
            groups.computeIfAbsent(new Key(day, row.model(), row.role()), _ -> new ArrayList<>()).add(row);
        }
        var result = new ArrayList<UsageAggregateRow>();
        groups.entrySet().stream().sorted(Map.Entry.comparingByKey(Key.ORDER)).forEach(entry -> {
            var rows = entry.getValue();
            var key = entry.getKey();
            var calls = rows.size();
            var tasks = (long) rows.size();
            var tasksUnmeasured = rows.stream().filter(row -> row.usage().totalTokens().isEmpty()).count();
            var total = sum(rows, row -> row.usage().totalTokens());
            var tokensIn = sum(rows, row -> row.usage().tokensIn());
            var tokensOut = sum(rows, row -> row.usage().tokensOut());
            result.add(UsageAggregateRow.builder().formatVersion(FORMAT_VERSION).day(key.day()).projectId(projectId)
                    .model(key.model()).role(key.role()).calls(calls).tokensIn(tokensIn).tokensOut(tokensOut)
                    .totalTokens(total).tasks(tasks).tasksUnmeasured(tasksUnmeasured)
                    .totalIsFloor(tasksUnmeasured > 0).planId(planId).epicId(epicId).addedAt(addedAt).build());
        });
        return List.copyOf(result);
    }

    private static @Nullable Long sum(List<MetricsRow> rows, Function<MetricsRow, OptionalLong> part) {
        var measured = 0;
        long total = 0;
        for (var row : rows) {
            var value = part.apply(row);
            if (value.isEmpty()) {
                return null;
            }
            total += value.getAsLong();
            measured++;
        }
        return measured == 0 ? null : Long.valueOf(total);
    }

    private static void requireIdentifier(@Nullable String value, String name) {
        Objects.requireNonNull(value, name);
        if (!IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' is not an identifier: %s".formatted(name, value));
        }
    }

    private static void requireText(String value, int maxLength, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException("'%s' must not be blank".formatted(name));
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException("'%s' is longer than %d characters".formatted(name, maxLength));
        }
    }

    private static void requireNonNegative(long value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException("'%s' must not be negative: %d".formatted(name, value));
        }
    }

    private static void requireNonNegative(@Nullable Long value, String name) {
        if (value != null && value < 0) {
            throw new IllegalArgumentException("'%s' must not be negative: %d".formatted(name, value));
        }
    }

    /** The aggregation key: one UTC day, model and role. */
    private record Key(LocalDate day, String model, String role) {

        private static final Comparator<Key> ORDER = Comparator.comparing(Key::day).thenComparing(Key::model)
                .thenComparing(Key::role);
    }
}
