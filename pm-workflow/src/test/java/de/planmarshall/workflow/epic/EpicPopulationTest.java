/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.EpicQueueRow;

/**
 * {@link EpicPopulation} names the epic a staging check writes into and attributes every row to the epic of the queue
 * file it was read from, so a population holding another epic's row is visible to the check (ADR workflow-epic/004).
 * <p>
 * {@code EpicQueueRow} carries no epic id, so the attribution lives in the population: the factory {@code of} attributes
 * every row to the population's epic, and a member can name another epic, which the check refuses instead of comparing.
 */
@EnableGeneratorController
@DisplayName("Epic population")
class EpicPopulationTest {

    private static String id(String marker) {
        return marker + Generators.integers(1_000, 999_999).next();
    }

    private static EpicQueueRow row(String planId) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(0)
                .status(EpicQueueRow.Status.STAGED)
                .prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(), List.of()))
                .specSection("surface-check")
                .doneWhen("the row's declared surface is disjoint")
                .stagedAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH)
                .build();
    }

    @Nested
    @DisplayName("Own epic")
    class OwnEpic {

        @Test
        @DisplayName("the factory attributes every row to the population's epic")
        void attributesEveryRow() {
            var epicId = id("epic-a");
            var first = id("plan-a");
            var second = id("plan-b");

            var population = EpicPopulation.of(epicId, List.of(row(first), row(second)));

            assertAll(
                    () -> assertEquals(epicId, population.epicId(), "the population names its epic"),
                    () -> assertEquals(List.of(first, second),
                            population.rows().stream().map(EpicQueueRow::planId).toList(),
                            "the rows keep the order they were handed in"),
                    () -> assertTrue(population.foreignMembers().isEmpty(),
                            "no row is attributed to another epic"));
        }
    }

    @Nested
    @DisplayName("Foreign epic")
    class ForeignEpic {

        @Test
        @DisplayName("a row attributed to another epic is a foreign member")
        void foreignMember() {
            var epicId = id("epic-a");
            var foreignEpic = id("epic-b");
            var own = id("plan-a");
            var other = id("plan-b");

            var population = new EpicPopulation(epicId, List.of(
                    new EpicPopulation.Member(epicId, row(own)),
                    new EpicPopulation.Member(foreignEpic, row(other))));

            assertAll(
                    () -> assertEquals(List.of(own),
                            population.rows().stream().map(EpicQueueRow::planId).toList(),
                            "only the own epic's row is compared"),
                    () -> assertEquals(1, population.foreignMembers().size(),
                            "the other epic's row is a foreign member"),
                    () -> assertEquals(other, population.foreignMembers().getFirst().row().planId(),
                            "the foreign member names its row"),
                    () -> assertEquals(foreignEpic, population.foreignMembers().getFirst().epicId(),
                            "the foreign member names its epic"));
        }
    }

    @Nested
    @DisplayName("Validation")
    class Validation {

        @Test
        @DisplayName("an epic id outside the epic-id grammar is refused")
        void invalidEpicId() {
            var populationRow = row(id("plan-a"));
            var rows = List.of(populationRow);
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> EpicPopulation.of("Epic Id", rows),
                    "an epic id outside the grammar is refused");

            assertTrue(exception.getMessage().contains("epic_id"),
                    "the refusal names the epic_id field");
        }

        @Test
        @DisplayName("the population itself refuses an epic id outside the grammar")
        void invalidPopulationEpicId() {
            var members = List.<EpicPopulation.Member>of();
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> new EpicPopulation("Epic Id", members),
                    "an epic id outside the grammar is refused here too");

            assertTrue(exception.getMessage().contains("epic_id"),
                    "the refusal names the epic_id field");
        }

        @Test
        @DisplayName("a member with a null row is refused")
        void nullRow() {
            var epicId = id("epic-a");
            assertThrows(NullPointerException.class,
                    () -> new EpicPopulation.Member(epicId, null),
                    "a member needs a row");
        }
    }
}
