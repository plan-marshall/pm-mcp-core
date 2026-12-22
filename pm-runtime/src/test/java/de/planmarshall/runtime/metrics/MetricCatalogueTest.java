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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.MetricDefinition;
import de.planmarshall.core.config.MetricKind;
import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.store.WaitReason;

/**
 * The closed catalogue of the runtime's figures (Runtime Lifecycle Specification § The Runtime's Metrics): every figure
 * listed once with its kind, unit, labels and owner, the {@code work.waits} figure counted per {@link WaitReason}, and
 * the two refusals that keep a figure and a wait from escaping the catalogue.
 */
@EnableGeneratorController
@DisplayName("Metric catalogue")
class MetricCatalogueTest {

    @Nested
    @DisplayName("the catalogued figures")
    class Figures {

        @Test
        @DisplayName("lists each figure once, in name order, with a kind, a unit and an owner")
        void listedOnce() {
            var definitions = MetricCatalogue.definitions();
            var names = definitions.stream().map(MetricDefinition::name).toList();

            assertAll(
                    () -> assertEquals(names.size(), new HashSet<>(names).size(),
                            "the catalogue should list every figure once"),
                    () -> assertEquals(names.stream().sorted().toList(), names,
                            "the catalogue should list the figures in name order"),
                    () -> assertEquals(20, names.size(), "the catalogue should hold the specification's figures"),
                    () -> {
                        for (var definition : definitions) {
                            assertFalse(definition.unit().isBlank() || definition.owner().isBlank(),
                                    "a figure should name its unit and its owner");
                        }
                    });
        }

        @Test
        @DisplayName("names work.waits as the counter whose kind is the wait reason")
        void waitsIsTheWaitCounter() {
            var waits = MetricCatalogue.definitions().stream()
                    .filter(definition -> MetricCatalogue.WORK_WAITS.equals(definition.name())).findFirst()
                    .orElseThrow();

            assertAll(
                    () -> assertEquals(MetricKind.COUNTER, waits.kind(),
                            "the counted waits should be a counter"),
                    () -> assertEquals(List.of(MetricCatalogue.KIND), List.copyOf(waits.tagNames()),
                            "the waits should carry the kind label"),
                    () -> assertEquals(List.of(MetricCatalogue.KIND), List.copyOf(waits.requiredTagNames()),
                            "a wait recording should require its kind"));
        }

        @Test
        @DisplayName("counts one waits figure per reason of the closed enum")
        void oneFigurePerReason() {
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();

            for (var reason : WaitReason.values()) {
                registry.increment(MetricCatalogue.WORK_WAITS, MetricCatalogue.waitKind(reason));
            }

            var kinds = new ArrayList<String>();
            for (var value : registry.figures()) {
                value.tag(MetricCatalogue.KIND).ifPresent(kinds::add);
            }
            var expected = Arrays.stream(WaitReason.values()).map(WaitReason::wireName).sorted().toList();
            assertAll(
                    () -> assertEquals(WaitReason.values().length, kinds.size(),
                            "every reason should be one recorded instance"),
                    () -> assertEquals(expected, kinds.stream().sorted().toList(),
                            "the instances should be the thirteen reasons"),
                    () -> assertEquals(13, WaitReason.values().length, "the enum should hold thirteen reasons"));
        }
    }

    @Nested
    @DisplayName("a recording the catalogue does not declare")
    class Refusals {

        @Test
        @DisplayName("is refused with the figure named when the catalogue does not declare it")
        void unknownFigure() {
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.setGauge("work.handles", List.of(), 1D),
                    "a figure outside the catalogue should be refused");

            assertTrue(refusal.getMessage().contains("work.handles"),
                    "the refusal should name the figure outside the catalogue");
        }

        @Test
        @DisplayName("is refused with the label named when a wait carries no reason")
        void waitWithoutReason() {
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.increment(MetricCatalogue.WORK_WAITS, List.of()),
                    "a wait without a reason should be refused");

            assertTrue(refusal.getMessage().contains(MetricCatalogue.KIND),
                    "the refusal should name the missing kind label");
        }

        @Test
        @DisplayName("is refused with the value named when the kind is no wait reason")
        void undeclaredWaitReason() {
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();
            var tags = List.of(new MetricTag(MetricCatalogue.KIND, "waiting"));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.increment(MetricCatalogue.WORK_WAITS, tags),
                    "a wait reason outside the thirteen should be refused");

            assertTrue(refusal.getMessage().contains("waiting"),
                    "the refusal should name the undeclared reason");
        }

        @Test
        @DisplayName("is refused with the value named when the state is no job state")
        void undeclaredJobState() {
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();
            var tags = List.of(new MetricTag(MetricCatalogue.KIND, "build"),
                    new MetricTag(MetricCatalogue.STATE, "paused"));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.setGauge(MetricCatalogue.WORK_JOBS, tags, 1D),
                    "a job state outside the closed set should be refused");

            assertTrue(refusal.getMessage().contains("paused"),
                    "the refusal should name the undeclared state");
        }

        @Test
        @DisplayName("is refused with the label named when the label is outside the figure's set")
        void labelOutsideTheSet() {
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();
            var tags = List.of(new MetricTag(MetricCatalogue.KIND, WaitReason.BUILD.wireName()),
                    new MetricTag("model", "any"));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> registry.increment(MetricCatalogue.WORK_WAITS, tags),
                    "a label outside the closed set should be refused");

            assertTrue(refusal.getMessage().contains("model"),
                    "the refusal should name the label outside the set");
        }
    }
}
