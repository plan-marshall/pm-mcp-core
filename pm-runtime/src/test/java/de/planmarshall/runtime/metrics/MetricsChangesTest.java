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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.MetricDefinition;
import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricValue;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The snapshot and the changed-figure feed (Runtime Lifecycle Specification § The Runtime's Metrics): the snapshot lists
 * every figure of the catalogue at one instant, the feed answers nothing inside its interval or without a change, a
 * burst inside one interval yields one set with the latest values, and the first call after a connection yields the
 * snapshot.
 * <p>
 * The clock is an EasyMock double, so every interval boundary is exact; the figure names are the catalogue's.
 */
@EnableGeneratorController
@DisplayName("Metrics snapshot and changes")
class MetricsChangesTest {

    private static MetricsRegistry registry() {
        return MetricCatalogue.inMemoryRegistry();
    }

    private static Instant start() {
        return Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    }

    private static List<MetricTag> waitTags(WaitReason reason) {
        return MetricCatalogue.waitKind(reason);
    }

    @Nested
    @DisplayName("the snapshot")
    class Snapshot {

        @Test
        @DisplayName("lists every figure of the catalogue, an unmeasured one as unavailable")
        void everyFigure() {
            var registry = registry();

            var snapshot = MetricsSnapshot.capture(registry);

            var names = MetricCatalogue.definitions().stream().map(MetricDefinition::name).toList();
            assertAll(
                    () -> assertEquals(names.size(), snapshot.figures().size(),
                            "the snapshot should list every figure of the catalogue"),
                    () -> assertEquals(names, snapshot.figures().stream().map(MetricValue::name).sorted().toList(),
                            "the snapshot should name every catalogue figure"),
                    () -> assertTrue(snapshot.figures().stream().noneMatch(MetricValue::isMeasured),
                            "a figure nothing recorded should read unavailable"));
        }

        @Test
        @DisplayName("carries the recorded value of the instance")
        void recordedValue() {
            var registry = registry();
            var tags = waitTags(WaitReason.BUILD);
            registry.increment(MetricCatalogue.WORK_WAITS, tags);

            var snapshot = MetricsSnapshot.capture(registry);

            assertEquals(1D, snapshot.figure(MetricCatalogue.WORK_WAITS, tags).orElseThrow()
                    .measuredValue().orElseThrow(), "the snapshot should carry the counted wait");
        }

        @Test
        @DisplayName("finds a figure whose labels the caller gives in another order")
        void labelOrder() {
            var registry = registry();
            var role = CoreGenerators.lowerCaseWords(2, 20).next();
            registry.setGauge(MetricCatalogue.WORK_TASKS, List.of(new MetricTag("role", role),
                    new MetricTag(MetricCatalogue.STATE, "queued")), 2D);

            var snapshot = MetricsSnapshot.capture(registry);

            assertTrue(snapshot.figure(MetricCatalogue.WORK_TASKS, List.of(
                    new MetricTag(MetricCatalogue.STATE, "queued"), new MetricTag("role", role)))
                    .isPresent(), "the lookup should ignore the caller's label order");
        }
    }

    @Nested
    @DisplayName("the change feed")
    class Changes {

        @Test
        @DisplayName("yields the whole snapshot on the first call after a connection")
        void firstCall() {
            var registry = registry();
            Clock clock = createMock(Clock.class);
            expect(clock.instant()).andReturn(start());
            replay(clock);

            var first = new MetricsChanges(registry, clock).drain();

            assertAll(
                    () -> assertTrue(first.isPresent(), "the first call should yield a set"),
                    () -> assertEquals(MetricCatalogue.definitions().size(), first.orElseThrow().figures().size(),
                            "the first call should be the whole snapshot"));
        }

        @Test
        @DisplayName("yields nothing inside the interval and one set with the latest values after it")
        void burst() {
            var registry = registry();
            var beginning = start();
            Clock clock = createMock(Clock.class);
            expect(clock.instant()).andReturn(beginning)
                    .andReturn(beginning.plusMillis(400))
                    .andReturn(beginning.plusSeconds(1));
            replay(clock);
            var changes = new MetricsChanges(registry, clock);
            changes.drain();
            registry.increment(MetricCatalogue.WORK_WAITS, waitTags(WaitReason.BUILD));
            var inside = changes.drain();
            registry.increment(MetricCatalogue.WORK_WAITS, waitTags(WaitReason.BUILD));

            var afterInterval = changes.drain();

            assertAll(
                    () -> assertTrue(inside.isEmpty(), "a call inside the interval should yield nothing"),
                    () -> assertTrue(afterInterval.isPresent(), "a call after the interval should yield the change"),
                    () -> assertEquals(1, afterInterval.orElseThrow().figures().size(),
                            "one changed figure should be one entry"),
                    () -> assertEquals(2D, afterInterval.orElseThrow()
                                    .figure(MetricCatalogue.WORK_WAITS, waitTags(WaitReason.BUILD)).orElseThrow()
                                    .measuredValue().orElseThrow(),
                            "the change set should carry the latest value"));
        }

        @Test
        @DisplayName("yields nothing in an interval without a change")
        void noChange() {
            var registry = registry();
            var beginning = start();
            Clock clock = createMock(Clock.class);
            expect(clock.instant()).andReturn(beginning).andReturn(beginning.plusSeconds(1));
            replay(clock);
            var changes = new MetricsChanges(registry, clock);
            changes.drain();

            assertFalse(changes.drain().isPresent(), "an interval without a change should yield nothing");
        }

        @Test
        @DisplayName("yields nothing when a figure is re-recorded with an unchanged value")
        void unchangedValue() {
            var registry = registry();
            registry.setGauge(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of(), 1_024D);
            var beginning = start();
            Clock clock = createMock(Clock.class);
            expect(clock.instant()).andReturn(beginning).andReturn(beginning.plusSeconds(1));
            replay(clock);
            var changes = new MetricsChanges(registry, clock);
            changes.drain();

            registry.setGauge(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of(), 1_024D);

            assertFalse(changes.drain().isPresent(),
                    "a re-recorded but unchanged value should yield nothing");
        }

        @Test
        @DisplayName("yields the snapshot again after a reconnect")
        void reconnect() {
            var registry = registry();
            var beginning = start();
            Clock clock = createMock(Clock.class);
            expect(clock.instant()).andReturn(beginning).andReturn(beginning.plusMillis(300)).andReturn(beginning);
            replay(clock);
            var changes = new MetricsChanges(registry, clock);
            changes.drain();

            changes.reconnect();

            assertEquals(MetricCatalogue.definitions().size(), changes.drain().orElseThrow().figures().size(),
                    "a reconnect should yield the whole snapshot again");
        }
    }
}
