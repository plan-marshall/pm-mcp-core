/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.metrics;

import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.spi.UsageRow;
import de.planmarshall.core.spi.UsageRows;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The models' figures of the runtime (Runtime Lifecycle Specification § The Runtime's Metrics): the windows of tokens and
 * calls — the hour, today and the seven days — per model and role, filled from the task rows of the plans' metrics stores
 * and, for the plans the cleanup deleted, from the machine's usage aggregate.
 * <p>
 * A usage-aggregate row is written per cleanup deletion, per UTC day, project, model and role
 * (Store Schemas § Machine Stores, Usage aggregate), and a reader folds the rows of one day, project, model and role by
 * summation; that fold is this class's. Because the row is per day it keeps the {@code today} and {@code 7d} figures of a
 * deleted plan and not its hourly split (orchestrator decision 2026-12-11, grilling pass 4, D-13). A window is measured
 * only when every row it rests on was read and every token figure was measured: an unreadable store, and a window whose
 * rows carry an unmeasured total, answer {@code unavailable} — never {@code 0}; a measured {@code 0} is a figure of its
 * own.
 * <p>
 * {@link #fill(MetricsRegistry)} sets the {@code models.*} figures for the current hour, today and the seven days; it is
 * meant as the recording call of a start, so a restart shows the state the stores hold, and no caller exists yet.
 *
 * @since 0.1
 */
public final class ModelWindows {

    private final List<MetricsStore> stores;
    private final UsageRows usageRows;
    private final Clock clock;

    /** The window figures this class fills. */
    private static final Set<String> WINDOW_FIGURES = Set.of(MetricCatalogue.MODELS_CALLS,
            MetricCatalogue.MODELS_TOTAL_TOKENS, MetricCatalogue.MODELS_TOKENS_IN, MetricCatalogue.MODELS_TOKENS_OUT);

    /**
     * @param stores    the metrics stores of the plans the runtime holds
     * @param usageRows the port onto the machine's usage aggregate
     * @param clock     the clock that places the windows
     */
    public ModelWindows(List<MetricsStore> stores, UsageRows usageRows, Clock clock) {
        this.stores = List.copyOf(Objects.requireNonNull(stores, "stores"));
        this.usageRows = Objects.requireNonNull(usageRows, "usageRows");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * @return the windows of every model and role, or the answered absence when a source could not be read
     */
    public ModelWindowSet derive() {
        return derive(clock.instant());
    }

    /** One derivation over ONE instant, so no window moves under a fill that crosses a midnight. */
    private ModelWindowSet derive(Instant now) {
        var totals = new TreeMap<ModelRole, Windows>();
        try {
            for (var store : stores) {
                for (var row : store.snapshot().taskRows()) {
                    addRow(totals, row, now);
                }
            }
            for (var row : usageRows.rows()) {
                addAggregate(totals, row, now);
            }
        } catch (StoreRefusal | UncheckedIOException _) {
            return ModelWindowSet.unavailable();
        }
        return ModelWindowSet.of(flatten(totals, now));
    }

    /**
     * Sets the {@code models.*} figures for the current hour, today and the seven days of the derived windows. A source
     * that cannot be read marks the window figures it filled before unavailable, so the operator never reads a stale
     * number.
     *
     * @param registry the registry the figures are recorded into
     */
    public void fill(MetricsRegistry registry) {
        Objects.requireNonNull(registry, "registry");
        var now = clock.instant();
        var derived = derive(now);
        if (!derived.readable()) {
            markUnavailable(registry);
            return;
        }
        // The previous hour's instances are no figure of this fill: mark them unavailable before the current ones are set.
        markUnavailable(registry);
        var hour = now.truncatedTo(ChronoUnit.HOURS);
        for (var window : derived.windows()) {
            if (window.window() == Window.HOUR && !hour.equals(window.windowStart())) {
                continue;
            }
            var tags = List.of(new MetricTag("model", window.model()), new MetricTag("role", window.role()),
                    new MetricTag(MetricCatalogue.KIND, window.window().wireName()));
            registry.setGauge(MetricCatalogue.MODELS_CALLS, tags, window.calls());
            setOrUnavailable(registry, MetricCatalogue.MODELS_TOTAL_TOKENS, tags, window.tokens());
            setOrUnavailable(registry, MetricCatalogue.MODELS_TOKENS_IN, tags, window.tokensIn());
            setOrUnavailable(registry, MetricCatalogue.MODELS_TOKENS_OUT, tags, window.tokensOut());
        }
    }

    /** Marks the window figures a previous fill recorded unavailable, because this fill could not read its sources. */
    private static void markUnavailable(MetricsRegistry registry) {
        for (var value : registry.figures()) {
            if (WINDOW_FIGURES.contains(value.name())) {
                registry.setGaugeUnavailable(value.name(), value.tags());
            }
        }
    }

    private static void setOrUnavailable(MetricsRegistry registry, String figure, List<MetricTag> tags,
            @Nullable Long value) {
        if (value == null) {
            registry.setGaugeUnavailable(figure, tags);
        } else {
            registry.setGauge(figure, tags, value);
        }
    }

    private void addRow(Map<ModelRole, Windows> totals, MetricsRow row, Instant now) {
        if (row.model() == null || row.role() == null || row.model().isBlank() || row.role().isBlank()) {
            // A blank model or role is no label a figure can carry: the row is outside the windows, never a blank tag.
            return;
        }
        var instant = row.recordedAt();
        var key = new ModelRole(row.model(), row.role());
        var windows = totals.computeIfAbsent(key, ignored -> new Windows());
        var usage = row.usage();
        var total = usage.totalTokens().isPresent() ? usage.totalTokens().getAsLong() : null;
        var tokensIn = usage.tokensIn().isPresent() ? usage.tokensIn().getAsLong() : null;
        var tokensOut = usage.tokensOut().isPresent() ? usage.tokensOut().getAsLong() : null;
        windows.addRow(Window.HOUR, instant.truncatedTo(ChronoUnit.HOURS), total, tokensIn, tokensOut);
        addToDays(windows, Instant.ofEpochSecond(instant.getEpochSecond()).atZone(ZoneOffset.UTC).toLocalDate(),
                total, tokensIn, tokensOut, now);
    }

    private void addAggregate(Map<ModelRole, Windows> totals, UsageRow row, Instant now) {
        if (!row.day().equals(today(now)) && !inTheWeek(row.day(), now)) {
            return;
        }
        var key = new ModelRole(row.model(), row.role());
        var isToday = row.day().equals(today(now));
        var windows = totals.computeIfAbsent(key, ignored -> new Windows());
        windows.markAggregate(isToday);
        var dayStart = row.day().atStartOfDay(ZoneOffset.UTC).toInstant();
        // A floor total is no measured figure: the window reads unavailable rather than an exact lower bound.
        var total = row.totalIsFloor() ? null : row.totalTokens();
        if (isToday) {
            windows.addCalls(Window.TODAY, dayStart, row.calls());
            windows.addAggregate(Window.TODAY, dayStart, total, row.tokensIn(), row.tokensOut());
        }
        if (inTheWeek(row.day(), now)) {
            windows.addCalls(Window.SEVEN_DAYS, weekStart(now), row.calls());
            windows.addAggregate(Window.SEVEN_DAYS, weekStart(now), total, row.tokensIn(), row.tokensOut());
        }
    }

    /** Adds a row to the day and the seven-day window, when its day lies in them. */
    private void addToDays(Windows windows, LocalDate day, @Nullable Long total, @Nullable Long tokensIn,
            @Nullable Long tokensOut, Instant now) {
        if (day.equals(today(now))) {
            windows.addRow(Window.TODAY, day.atStartOfDay(ZoneOffset.UTC).toInstant(), total, tokensIn, tokensOut);
        }
        if (inTheWeek(day, now)) {
            windows.addRow(Window.SEVEN_DAYS, weekStart(now), total, tokensIn, tokensOut);
        }
    }

    private static boolean inTheWeek(LocalDate day, Instant now) {
        return !day.isBefore(today(now).minusDays(DAYS_IN_WINDOW - 1L)) && !day.isAfter(today(now));
    }

    private static LocalDate today(Instant now) {
        return now.atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static Instant weekStart(Instant now) {
        return today(now).minusDays(DAYS_IN_WINDOW - 1L).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static final long DAYS_IN_WINDOW = 7L;

    /**
     * @param totals the running sums of every model and role the sources name
     * @return the windows, an explicit zero for a window of a known model and role that no row matched — the sources
     *         were read, and nothing matched
     */
    private List<ModelWindow> flatten(Map<ModelRole, Windows> totals, Instant now) {
        var windows = new ArrayList<ModelWindow>();
        totals.forEach((key, value) -> {
            for (var window : Window.values()) {
                if (window == Window.HOUR && value.hasAggregateToday()) {
                    continue;
                }
                var start = startOf(window, now);
                var buckets = new ArrayList<>(value.buckets(window));
                var hourlyOfADeletedPlan = window == Window.HOUR && value.hasAggregate()
                        && !value.hasLiveRows();
                if (!hourlyOfADeletedPlan && buckets.stream().noneMatch(bucket -> bucket.start().equals(start))) {
                    buckets.add(new Bucket(start, 0, 0L, 0L, 0L));
                }
                for (var bucket : buckets) {
                    windows.add(ModelWindow.builder().model(key.model()).role(key.role()).window(window)
                            .windowStart(bucket.start()).calls(bucket.calls()).tokens(bucket.tokens())
                            .tokensIn(bucket.tokensIn()).tokensOut(bucket.tokensOut()).build());
                }
            }
        });
        windows.sort(Comparator.comparing(ModelWindow::model).thenComparing(ModelWindow::role)
                .thenComparing(ModelWindow::window).thenComparing(ModelWindow::windowStart));
        return List.copyOf(windows);
    }

    /** @return the start of the window a fill of the instant reads: the hour, today or the seven days */
    private static Instant startOf(Window window, Instant now) {
        return switch (window) {
            case HOUR -> now.truncatedTo(ChronoUnit.HOURS);
            case TODAY -> today(now).atStartOfDay(ZoneOffset.UTC).toInstant();
            case SEVEN_DAYS -> weekStart(now);
        };
    }

    /** A model and the role it served: the labels of the model figures (the aggregate has no harness). */
    private record ModelRole(String model, String role) implements Comparable<ModelRole> {

        @Override
        public int compareTo(ModelRole other) {
            var byModel = model.compareTo(other.model);
            return byModel == 0 ? role.compareTo(other.role) : byModel;
        }
    }

    /** The running sums of one model and role, one bucket per window start. */
    private static final class Windows {

        private final Map<Window, Map<Instant, Sums>> buckets = new LinkedHashMap<>();
        private boolean aggregate;
        private boolean aggregateToday;
        private boolean liveRows;

        private void markAggregate(boolean today) {
            aggregate = true;
            aggregateToday |= today;
        }

        /** @return whether a usage-aggregate row contributes to this model and role, so its hourly split is unknown */
        private boolean hasAggregate() {
            return aggregate;
        }

        /** @return whether an aggregate row can overlap the current day and therefore its current hour */
        private boolean hasAggregateToday() {
            return aggregateToday;
        }

        /** @return whether a stored task row of a live plan contributes to this model and role */
        private boolean hasLiveRows() {
            return liveRows;
        }

        private void addRow(Window window, Instant start, @Nullable Long total, @Nullable Long tokensIn,
                @Nullable Long tokensOut) {
            liveRows = true;
            var sums = bucket(window, start);
            sums.calls++;
            sums.add(total, tokensIn, tokensOut);
        }

        private void addCalls(Window window, Instant start, long calls) {
            bucket(window, start).calls += calls;
        }

        private void addAggregate(Window window, Instant start, @Nullable Long total, @Nullable Long tokensIn,
                @Nullable Long tokensOut) {
            bucket(window, start).add(total, tokensIn, tokensOut);
        }

        private Sums bucket(Window window, Instant start) {
            return buckets.computeIfAbsent(window, ignored -> new TreeMap<>())
                    .computeIfAbsent(start, ignored -> new Sums());
        }

        private List<Bucket> buckets(Window window) {
            var result = new ArrayList<Bucket>();
            buckets.getOrDefault(window, Map.of()).forEach((start, sums) -> result.add(sums.toBucket(start)));
            return result;
        }
    }

    /** One running bucket: its calls and the three token figures, each measured only while every row measured it. */
    private static final class Sums {

        private long calls;
        private long total;
        private long tokensIn;
        private long tokensOut;
        private boolean totalMeasured = true;
        private boolean inMeasured = true;
        private boolean outMeasured = true;

        private void add(@Nullable Long total, @Nullable Long tokensIn, @Nullable Long tokensOut) {
            if (total == null) {
                totalMeasured = false;
            } else {
                this.total += total;
            }
            if (tokensIn == null) {
                inMeasured = false;
            } else {
                this.tokensIn += tokensIn;
            }
            if (tokensOut == null) {
                outMeasured = false;
            } else {
                this.tokensOut += tokensOut;
            }
        }

        private Bucket toBucket(Instant start) {
            return new Bucket(start, calls, totalMeasured ? total : null, inMeasured ? tokensIn : null,
                    outMeasured ? tokensOut : null);
        }
    }

    /** One running bucket of a window: its calls and the token figures that were measured. */
    @Builder
    private record Bucket(Instant start, long calls, @Nullable Long tokens, @Nullable Long tokensIn,
    @Nullable Long tokensOut) {
    }

    /** The window of a model figure. The set is closed. */
    public enum Window {

        /** The current hour, and every hour a task row falls into. */
        HOUR("hour"),
        /** The UTC day the runtime is in. */
        TODAY("today"),
        /** The seven UTC days that end with the day the runtime is in. */
        SEVEN_DAYS("7d");

        private final String wireName;

        Window(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the window in a figure's label */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One window of one model and role.
     *
     * @param model       the model
     * @param role        the role the model served
     * @param window      the window
     * @param windowStart the instant the window starts at: the hour, or the UTC day
     * @param calls       the calls of the window; {@code null} when nothing measured them
     * @param tokens      the total tokens of the window; {@code null} when the rows carry an unmeasured total
     * @since 0.1
     */
    @Builder
    public record ModelWindow(String model, String role, Window window, Instant windowStart, @Nullable Long calls,
    @Nullable Long tokens, @Nullable Long tokensIn, @Nullable Long tokensOut) {

        /**
         * @throws NullPointerException if a name, the window or its start is {@code null}
         */
        public ModelWindow {
            Objects.requireNonNull(model, "model");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(window, "window");
            Objects.requireNonNull(windowStart, "windowStart");
        }

        /** @return whether the window carries a figure */
        public boolean isMeasured() {
            return calls != null;
        }
    }

    /**
     * The derived windows, or the answered absence of a source that could not be read.
     *
     * @param readable whether every source was read
     * @param windows  the windows; empty when a source could not be read
     * @since 0.1
     */
    public record ModelWindowSet(boolean readable, List<ModelWindow> windows) {

        /** @throws NullPointerException if the window list is {@code null} */
        public ModelWindowSet {
            windows = List.copyOf(Objects.requireNonNull(windows, "windows"));
        }

        /**
         * @param windows the derived windows
         * @return the set
         */
        public static ModelWindowSet of(List<ModelWindow> windows) {
            return new ModelWindowSet(true, windows);
        }

        /** @return the answered absence of an unreadable source */
        public static ModelWindowSet unavailable() {
            return new ModelWindowSet(false, List.of());
        }

        /**
         * @param model  the model
         * @param role   the role
         * @param window the window kind
         * @return the windows of that model, role and window kind, in start order
         */
        public List<ModelWindow> matching(String model, String role, Window window) {
            return windows.stream().filter(entry -> entry.model().equals(model) && entry.role().equals(role)
                    && entry.window() == window).toList();
        }
    }
}
