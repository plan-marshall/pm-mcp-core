/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The registry seam of the runtime's metrics (Runtime Lifecycle Specification § The Runtime's Metrics): the closed
 * catalogue it enforces, the answered absence {@code unavailable} of a gauge nothing measured, a counter's atomic
 * accumulation under concurrent callers, and the refusal of every recording the catalogue does not declare.
 * <p>
 * The figure and label names are the catalogue's vocabulary and therefore wire contracts; the values are generated.
 */
@EnableGeneratorController
@DisplayName("Metrics registry")
class MetricsRegistryTest {

    /** Fixture: a figure of the catalogue, its name a wire contract. */
    private static final String WAITS = "work.waits";
    private static final String WAITS_REASON = "build";
    private static final String JOBS = "work.jobs";
    private static final String UPTIME = "runtime.uptime";
    private static final String HEAP = "runtime.memory.heap";
    private static final String KIND = "kind";
    private static final String STATE = "state";

    private Instant measuredAt;
    private InMemoryMetricsRegistry registry;

    private static MetricDefinition counter(String name, Set<String> tags, Set<String> required) {
        return MetricDefinition.builder().name(name).kind(MetricKind.COUNTER).unit("count")
                .tagNames(tags).requiredTagNames(required).closedValues(Map.of()).owner("the waiter")
                .build();
    }

    private static MetricDefinition closedWaitCounter() {
        return MetricDefinition.builder().name(WAITS).kind(MetricKind.COUNTER).unit("count").tagNames(Set.of(KIND))
                .requiredTagNames(Set.of(KIND)).closedValues(Map.of(KIND, Set.of(WAITS_REASON)))
                .owner("the wait registrations").build();
    }

    private static MetricDefinition gauge(String name, String unit) {
        return MetricDefinition.builder().name(name).kind(MetricKind.GAUGE).unit(unit)
                .tagNames(Set.of()).requiredTagNames(Set.of()).closedValues(Map.of()).owner("the start sequence")
                .build();
    }

    @BeforeEach
    void createRegistry() {
        measuredAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        registry = InMemoryMetricsRegistry.of(List.of(counter(WAITS, Set.of(KIND), Set.of(KIND)),
                counter(JOBS, Set.of(KIND, STATE), Set.of(STATE)), gauge(UPTIME, "seconds"),
                gauge(HEAP, "bytes")), Clock.fixed(measuredAt, ZoneOffset.UTC));
    }

    @Nested
    @DisplayName("a gauge nothing measured")
    class Unavailable {

        @Test
        @DisplayName("reads unavailable until it is set, and the measurement is never a zero")
        void neverSet() {
            var before = registry.figure(UPTIME, List.of());

            registry.setGauge(UPTIME, List.of(), Generators.integers(1, 1_000).next());

            var after = registry.figure(UPTIME, List.of());
            assertAll(
                    () -> assertFalse(before.isMeasured(), "a gauge never set should read unavailable"),
                    () -> assertTrue(before.measuredValue().isEmpty(),
                            "an unavailable gauge should carry no value"),
                    () -> assertEquals(measuredAt, after.measuredAt(),
                            "a set gauge should carry the instant of the clock"),
                    () -> assertTrue(after.measuredValue().isPresent(),
                            "a set gauge should carry its measured value"));
        }

        @Test
        @DisplayName("is marked unavailable again by a gauge whose source answers nothing")
        void markedUnavailable() {
            registry.setGauge(HEAP, List.of(), Generators.integers(1, 1_000).next());

            registry.setGaugeUnavailable(HEAP, List.of());

            assertFalse(registry.figure(HEAP, List.of()).isMeasured(),
                    "a gauge marked unavailable should read unavailable");
        }

        @Test
        @DisplayName("records a zero increment as a measured zero, not unavailable")
        void zeroIncrementIsMeasured() {
            var tags = List.of(new MetricTag(KIND, WAITS_REASON));

            registry.increment(WAITS, tags, 0);

            var figure = registry.figure(WAITS, tags);
            assertAll(
                    () -> assertTrue(figure.isMeasured(), "a zero increment should be measured"),
                    () -> assertEquals(0D, figure.measuredValue().getAsDouble(),
                            "the counter should read zero"));
        }

        @Test
        @DisplayName("lists the figure of the catalogue that was never recorded")
        void listedInTheDefinitions() {
            var names = registry.definitions().stream().map(MetricDefinition::name).toList();

            assertEquals(List.of(HEAP, UPTIME, JOBS, WAITS), names,
                    "the definitions should list the catalogue in name order");
        }
    }

    @Nested
    @DisplayName("a counter under concurrent callers")
    class Atomicity {

        @Test
        @DisplayName("loses no increment of the threads that record at the same time")
        void concurrentIncrements() throws Exception {
            var threads = 8;
            var perThread = Generators.integers(100, 1_000).next();
            var start = new CountDownLatch(1);
            var done = new CountDownLatch(threads);
            for (var index = 0; index < threads; index++) {
                Thread.ofVirtual().start(() -> {
                    try {
                        start.await();
                        for (var increment = 0; increment < perThread; increment++) {
                            registry.increment(WAITS, List.of(new MetricTag(KIND, WAITS_REASON)));
                        }
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertTrue(done.await(30, TimeUnit.SECONDS), "every recording thread should finish its share");

            var value = registry.figure(WAITS, List.of(new MetricTag(KIND, WAITS_REASON))).measuredValue();
            assertEquals(threads * (long) perThread, (long) value.orElseThrow(),
                    "concurrent increments should sum to their whole number");
        }
    }

    @Nested
    @DisplayName("a recording outside the catalogue")
    class Refusals {

        @Test
        @DisplayName("is refused with the figure named when the catalogue does not declare it")
        void unknownFigure() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.increment("work.handles", List.of(), 1),
                    "a figure outside the catalogue should be refused");

            assertTrue(refusal.getMessage().contains("work.handles"),
                    "the refusal should name the figure it does not declare");
        }

        @Test
        @DisplayName("is refused with the label named when the label is outside the figure's closed set")
        void unknownLabel() {
            var tags = List.of(new MetricTag(KIND, WAITS_REASON), new MetricTag("model", "any"));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.increment(WAITS, tags, 1),
                    "a label outside the closed set should be refused");

            assertTrue(refusal.getMessage().contains("model"),
                    "the refusal should name the label outside the set");
        }

        @Test
        @DisplayName("is refused with the label named when the figure requires a label the recording omits")
        void missingRequiredLabel() {
            List<MetricTag> noLabels = List.of();

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.increment(WAITS, noLabels, 1),
                    "a wait without its reason should be refused");

            assertTrue(refusal.getMessage().contains(KIND),
                    "the refusal should name the required label");
        }

        @Test
        @DisplayName("is refused when the operation's kind is not the figure's kind")
        void wrongKind() {
            var tags = List.of(new MetricTag(KIND, WAITS_REASON));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.setGauge(WAITS, tags, 1D),
                    "a gauge operation on a counter should be refused");

            assertTrue(refusal.getMessage().contains("counter"),
                    "the refusal should name the figure's actual kind");
        }

        @Test
        @DisplayName("is refused with the value named when the label's closed set does not declare it")
        void undeclaredLabelValue() {
            var closed = InMemoryMetricsRegistry.of(List.of(closedWaitCounter()),
                    Clock.fixed(measuredAt, ZoneOffset.UTC));
            var tags = List.of(new MetricTag(KIND, "waiting"));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> closed.increment(WAITS, tags),
                    "a value outside the label's closed set should be refused");

            assertTrue(refusal.getMessage().contains("waiting"),
                    "the refusal should name the undeclared value");
        }

        @Test
        @DisplayName("is refused when the counter's total would pass the exact range of a double")
        void exactCounterRange() {
            var tooLarge = 9_007_199_254_740_993L;
            var tags = List.of(new MetricTag(KIND, WAITS_REASON));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.increment(WAITS, tags, tooLarge),
                    "an increment past 2^53 should be refused");

            assertTrue(refusal.getMessage().contains(WAITS),
                    "the refusal should name the figure that cannot hold it");
        }

        @Test
        @DisplayName("is refused when two exact increments would pass the range together")
        void exactCounterRangeAcrossIncrements() {
            var tags = List.of(new MetricTag(KIND, WAITS_REASON));
            registry.increment(WAITS, tags, 9_007_199_254_740_991L);
            registry.increment(WAITS, tags, 1L);

            assertThrows(IllegalArgumentException.class,
                    () -> registry.increment(WAITS, tags, 1L),
                    "an increment that would round the total should be refused");

            assertEquals(9_007_199_254_740_992D,
                    registry.figure(WAITS, tags).measuredValue().orElseThrow(),
                    "the refused increment should leave the total exact");
        }

        @Test
        @DisplayName("is refused when the gauge's value is not a finite number")
        void nonFiniteGauge() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.setGauge(UPTIME, List.of(), Double.NaN),
                    "a gauge that is not a finite number should be refused");

            assertTrue(refusal.getMessage().contains(UPTIME),
                    "the refusal should name the figure it could not set");
        }

        @Test
        @DisplayName("is refused when the timer records a negative duration")
        void negativeDuration() {
            var timer = MetricDefinition.builder().name("work.drain").kind(MetricKind.TIMER).unit("milliseconds")
                    .tagNames(Set.of()).requiredTagNames(Set.of()).closedValues(Map.of()).owner("the drain").build();
            var withTimer = InMemoryMetricsRegistry.of(List.of(timer), Clock.fixed(measuredAt, ZoneOffset.UTC));

            assertThrows(IllegalArgumentException.class, () -> withTimer.recordTimer("work.drain", List.of(), -1L),
                    "a negative duration should be refused");
        }
    }
}
