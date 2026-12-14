/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.HarnessUsage.UnmeasuredReason;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsRow.CauseClass;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.store.UsageAggregate;
import de.planmarshall.core.store.UsageAggregate.ModelHarness;
import de.planmarshall.core.store.UsageAggregate.Population;
import de.planmarshall.workflow.plan.PlanTokens;

/**
 * The tokens section of a plan's completion report (PM-WF-14, Model Work § Usage Reporting &amp; Spend Classes): every
 * figure of the plan's usage, derived on read from its metrics rows through {@link PlanTokens} and
 * {@link UsageAggregate}, with the coverage the figures rest on and the plan's wall time.
 * <p>
 * The figures are carried per population ({@code model_job}, {@code model_task}), the only figures that may be summed
 * or compared, and within a population by phase, by role (with the harness, model and effort the role's rows pin), by
 * model and harness, by spend class and by cause class. The waste is read off those groupings: the rows of spend class
 * {@code no_product} and the retries and remediation by their cause class, never a figure of its own.
 * <p>
 * The section carries usage only: no cost, no limit, no budget line and no projection. A total over a population with
 * an unmeasured row is a floor and says so through its {@link Coverage}, and a population with no measured row has no
 * total at all, never a fabricated {@code 0}.
 *
 * @param populations the figures per population
 * @param wallTime    the plan's wall time, from its creation to its end
 * @since 0.1
 */
public record CompletionTokens(SortedMap<Population, PopulationTokens> populations, Duration wallTime) {

    /**
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the wall time is negative
     */
    public CompletionTokens {
        populations = Collections.unmodifiableSortedMap(
                new TreeMap<>(Objects.requireNonNull(populations, "populations")));
        Objects.requireNonNull(wallTime, "wallTime");
        if (wallTime.isNegative()) {
            throw new IllegalArgumentException("A plan's wall time is not negative");
        }
    }

    /**
     * @param planId   the plan the rows belong to
     * @param rows     the task rows of the plan's metrics store
     * @param wallTime the plan's wall time
     * @return the section, derived from the rows
     */
    public static CompletionTokens of(String planId, List<MetricsRow> rows, Duration wallTime) {
        Objects.requireNonNull(rows, "rows");
        var tokens = PlanTokens.of(planId, rows);
        var populations = new TreeMap<Population, PopulationTokens>();
        tokens.byPopulation().forEach((population, total) -> populations.put(population,
                PopulationTokens.of(population, rowsOf(rows, population), total)));
        return new CompletionTokens(populations, wallTime);
    }

    /**
     * @param population a population
     * @return the figures of that population; empty when the plan has no row of it
     */
    public Optional<PopulationTokens> population(Population population) {
        Objects.requireNonNull(population, "population");
        return Optional.ofNullable(populations.get(population));
    }

    /**
     * @param population the row population
     * @return the aggregate population of the row
     */
    private static Population populationOf(MetricsRow.Population population) {
        return switch (population) {
            case MODEL_JOB -> Population.MODEL_JOB;
            case MODEL_TASK -> Population.MODEL_TASK;
        };
    }

    /** @return the rows of one population, in their order */
    private static List<MetricsRow> rowsOf(List<MetricsRow> rows, Population population) {
        var selected = new ArrayList<MetricsRow>();
        for (var row : rows) {
            if (populationOf(row.population()) == population) {
                selected.add(row);
            }
        }
        return selected;
    }

    /**
     * The figures of one population.
     *
     * @param population         the population
     * @param total              the population's total with its split and its coverage
     * @param byPhase            the figure per phase
     * @param byRole             the figure per role, with the harness, model and effort the role pins
     * @param byModelAndHarness  the figure per model and harness
     * @param bySpendClass       the figure per spend class; the waste is the class {@code no_product}
     * @param byCauseClass       the figure per cause class; the retries and remediation are read off it
     * @param coverage           what the population's total rests on
     * @since 0.1
     */
    @Builder
    public record PopulationTokens(Population population, UsageAggregate total,
            SortedMap<Phase, UsageAggregate> byPhase, SortedMap<String, RoleUsage> byRole,
            SortedMap<ModelHarness, UsageAggregate> byModelAndHarness,
            SortedMap<SpendClass, UsageAggregate> bySpendClass,
            SortedMap<CauseClass, UsageAggregate> byCauseClass, Coverage coverage) {

        /** @throws NullPointerException if a value is {@code null} */
        public PopulationTokens {
            Objects.requireNonNull(population, "population");
            Objects.requireNonNull(total, "total");
            byPhase = Collections.unmodifiableSortedMap(new TreeMap<>(byPhase));
            byRole = Collections.unmodifiableSortedMap(new TreeMap<>(byRole));
            byModelAndHarness = Collections.unmodifiableSortedMap(new TreeMap<>(byModelAndHarness));
            bySpendClass = Collections.unmodifiableSortedMap(new TreeMap<>(bySpendClass));
            byCauseClass = Collections.unmodifiableSortedMap(new TreeMap<>(byCauseClass));
            Objects.requireNonNull(coverage, "coverage");
        }

        /**
         * @param population the population
         * @param rows       the rows of that population only
         * @param total      the population's total, derived from the same rows
         * @return the figures of the population
         * @throws IllegalArgumentException if a row is of another population or carries no phase
         */
        static PopulationTokens of(Population population, List<MetricsRow> rows, UsageAggregate total) {
            return PopulationTokens.builder()
                    .population(population)
                    .total(total)
                    .byPhase(UsageAggregate.byPhase(rows))
                    .byRole(rolesOf(rows))
                    .byModelAndHarness(UsageAggregate.byModelAndHarness(rows))
                    .bySpendClass(UsageAggregate.bySpendClass(rows))
                    .byCauseClass(UsageAggregate.byCauseClass(rows))
                    .coverage(new Coverage(total.totalTokens(), total.totalIsFloor(), total.rowsUnmeasured(),
                            total.unmeasuredReasons()))
                    .build();
        }

        /** @return the figure per role, each with the harness, model and effort its rows pin */
        private static SortedMap<String, RoleUsage> rolesOf(List<MetricsRow> rows) {
            var byRole = UsageAggregate.byRole(rows);
            var roles = new TreeMap<String, RoleUsage>();
            byRole.forEach((role, aggregate) -> roles.put(role, new RoleUsage(role,
                    pin(rows, role, MetricsRow::harness), pin(rows, role, MetricsRow::model),
                    pin(rows, role, MetricsRow::effort), aggregate)));
            return roles;
        }

        /** @return the value the rows of one role pin for one dimension, {@code null} where they pin none */
        private static @Nullable String pin(List<MetricsRow> rows, String role,
                Function<MetricsRow, String> dimension) {
            return rows.stream().filter(row -> role.equals(row.role())).map(dimension)
                    .filter(Objects::nonNull).findFirst().orElse(null);
        }

        /** @return the waste of spend class {@code no_product}; empty when no task was spent on nothing */
        public Optional<UsageAggregate> noProduct() {
            return Optional.ofNullable(bySpendClass.get(SpendClass.NO_PRODUCT));
        }
    }

    /**
     * The figure of one role, with the harness, model and effort the role's rows pin.
     *
     * @param role    the role
     * @param harness the harness the role pins; {@code null} where the rows pin none
     * @param model   the model the role pins; {@code null} where the rows pin none
     * @param effort  the effort the role pins; {@code null} where the rows pin none
     * @param usage   the figure of the role
     * @since 0.1
     */
    @Builder
    public record RoleUsage(String role, @Nullable String harness, @Nullable String model, @Nullable String effort,
            UsageAggregate usage) {

        /** @throws NullPointerException if the role or the figure is {@code null} */
        public RoleUsage {
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(usage, "usage");
        }
    }

    /**
     * What a population's total rests on: whether it is a floor, and why the unmeasured rows are unmeasured.
     *
     * @param totalTokens     the total, {@code null} when no row of the population was measured
     * @param totalIsFloor    whether the total is a lower bound because a row is unmeasured
     * @param unmeasuredTasks the rows whose total is unmeasured
     * @param reasons         how many unmeasured rows name each reason
     * @since 0.1
     */
    @Builder
    public record Coverage(@Nullable Long totalTokens, boolean totalIsFloor, long unmeasuredTasks,
            Map<UnmeasuredReason, Long> reasons) {

        /**
         * @throws NullPointerException     if the reasons are {@code null}
         * @throws IllegalArgumentException if the counts disagree with the floor marker
         */
        public Coverage {
            var counts = new EnumMap<UnmeasuredReason, Long>(UnmeasuredReason.class);
            counts.putAll(Objects.requireNonNull(reasons, "reasons"));
            reasons = Collections.unmodifiableMap(counts);
            if (unmeasuredTasks < 0) {
                throw new IllegalArgumentException("A count of unmeasured tasks is not negative");
            }
            if (totalIsFloor != (unmeasuredTasks > 0)) {
                throw new IllegalArgumentException("A total is a floor exactly while a task is unmeasured");
            }
        }
    }

    /** @return the populations, in their order, without a figure of another population */
    static List<Population> populationsOf(List<MetricsRow> rows) {
        var populations = new TreeMap<Population, Boolean>();
        rows.forEach(row -> populations.put(populationOf(row.population()), Boolean.TRUE));
        return List.copyOf(populations.keySet());
    }
}
