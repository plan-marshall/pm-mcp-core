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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * {@link EpicActGuard} answers whether an epic offers an act of Model Work § An Epic's Actions. An epic has ended when
 * its header's lifecycle is {@code terminal} or its machine scope records a terminal reason; an ended epic refuses
 * every writing act with {@code epic_ended}, a released project with {@code project_released} before it, and chat
 * stays offered; an active and a decomposing epic offer every act. The completeness test derives its expected set from
 * {@link EpicAct} at run time, so an act added without a rule fails it (R15 (4)).
 */
@EnableGeneratorController
@DisplayName("Epic act guard")
class EpicActGuardTest {

    private static EpicHeader header(Lifecycle lifecycle) {
        var suffix = Generators.integers(1_000, 999_999).next();
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId("epic-" + suffix)
                .title("Epic " + suffix)
                .createdAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(Generators.integers(1, 8).next())
                .autoStart(Generators.booleans().next())
                .overlapMaxFiles(Generators.integers(0, 5).next())
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL ? TerminalReason.COMPLETED : null)
                .build();
    }

    @Nested
    @DisplayName("Ended")
    class Ended {

        @Test
        @DisplayName("a terminal epic refuses every writing act with epic_ended and keeps chat")
        void terminal() {
            var header = header(Lifecycle.TERMINAL);
            for (var act : EpicAct.values()) {
                var expected = act == EpicAct.CHAT ? Optional.empty() : Optional.of(PlanActRefusal.EPIC_ENDED);
                assertEquals(expected, EpicActGuard.refusal(header, null, false, act),
                        "a terminal epic refuses writing acts with epic_ended");
            }
        }

        @Test
        @DisplayName("an epic ended released refuses every writing act with epic_ended, its header active")
        void released() {
            var header = header(Lifecycle.ACTIVE);
            for (var act : EpicAct.values()) {
                var expected = act == EpicAct.CHAT ? Optional.empty() : Optional.of(PlanActRefusal.EPIC_ENDED);
                assertEquals(expected, EpicActGuard.refusal(header, "released", false, act),
                        "a released epic refuses writing acts with epic_ended");
            }
        }

        @Test
        @DisplayName("a released project refuses writing acts with project_released before epic_ended")
        void projectReleasedGoesFirst() {
            var terminal = header(Lifecycle.TERMINAL);
            var active = header(Lifecycle.ACTIVE);
            for (var act : EpicAct.values()) {
                var expected = act == EpicAct.CHAT ? Optional.empty()
                        : Optional.of(PlanActRefusal.PROJECT_RELEASED);
                assertAll("project_released goes before epic_ended",
                        () -> assertEquals(expected, EpicActGuard.refusal(terminal, null, true, act),
                                "a terminal epic of a released project answers project_released"),
                        () -> assertEquals(expected, EpicActGuard.refusal(active, null, true, act),
                                "an active epic of a released project answers project_released"));
            }
        }
    }

    @Nested
    @DisplayName("Live")
    class Live {

        @Test
        @DisplayName("an active epic offers every act")
        void active() {
            var header = header(Lifecycle.ACTIVE);
            for (var act : EpicAct.values()) {
                assertTrue(EpicActGuard.offers(header, null, false, act), "every act is offered on an active epic");
            }
        }

        @Test
        @DisplayName("a decomposing epic offers every act")
        void decomposing() {
            var header = header(Lifecycle.DECOMPOSING);
            for (var act : EpicAct.values()) {
                assertTrue(EpicActGuard.offers(header, null, false, act),
                        "every act is offered on a decomposing epic");
            }
        }
    }

    @Nested
    @DisplayName("Completeness")
    class Completeness {

        @Test
        @DisplayName("every writing act carries a rule for an ended epic")
        void everyWritingActHasARule() {
            var expected = EnumSet.allOf(EpicAct.class);
            expected.remove(EpicAct.CHAT);
            assertEquals(expected, EnumSet.copyOf(EpicActGuard.refusedWhenEnded()),
                    "every writing act carries an ended rule");
        }

        @Test
        @DisplayName("chat stays offered on an ended epic")
        void chatStaysOffered() {
            assertTrue(EpicActGuard.offers(header(Lifecycle.TERMINAL), null, false, EpicAct.CHAT),
                    "chat stays offered on an ended epic");
        }

        @Test
        @DisplayName("chat is the one read-only act, the others write")
        void readOnly() {
            assertAll(
                    () -> assertTrue(EpicAct.CHAT.readOnly(), "chat is the read-only act"),
                    () -> assertFalse(EpicAct.ARCHIVE.readOnly(), "archive is not the read-only act"));
        }

        @Test
        @DisplayName("the closed refusal list holds the four reasons of the contract")
        void closedRefusalList() {
            var actual = java.util.Arrays.stream(PlanActRefusal.values()).map(PlanActRefusal::wireName).toList();

            assertEquals(List.of("plan_ended", "epic_ended", "project_released", "act_not_available"), actual,
                    "the four refusal reasons are the closed list");
        }
    }
}
