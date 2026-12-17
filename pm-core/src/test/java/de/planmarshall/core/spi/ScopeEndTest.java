/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.spi.ScopeEnd.Channel;
import de.planmarshall.core.spi.ScopeEnd.EpicEnd;
import de.planmarshall.core.spi.ScopeEnd.Outcome;
import de.planmarshall.core.spi.ScopeEnd.PlanCancel;
import de.planmarshall.core.spi.ScopeEnd.PlanEnd;
import de.planmarshall.core.spi.ScopeEnd.TerminalReason;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The request types of {@link ScopeEnd} validate their own closed lists: an identifier outside the plan and epic
 * grammar and the pending entry's form are refused, and a blank reason is refused where the end is the operator's, while
 * the integrity abort carries no such demand (PM-WF-23). The ids are generated; the grammar's boundary values and the
 * wire names of the closed lists are contract literals.
 */
@EnableGeneratorController
@DisplayName("Scope end port")
class ScopeEndTest {

    private static String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static String epicId() {
        return "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static String reason() {
        return CoreGenerators.lowerCaseWords(2, 6).next() + " reason";
    }

    @Nested
    @DisplayName("the plan end")
    class PlanEnds {

        @Test
        @DisplayName("a valid request keeps its components")
        void valid() {
            var planId = planId();
            var reason = reason();

            var request = new PlanEnd(planId, Outcome.CANCELLED, reason, Channel.CLI, null);

            assertAll("the request",
                    () -> assertEquals(planId, request.planId(), "the plan id must round-trip"),
                    () -> assertEquals(Outcome.CANCELLED, request.outcome(), "the outcome must round-trip"),
                    () -> assertEquals(reason, request.reason(), "the reason must round-trip"),
                    () -> assertEquals(Channel.CLI, request.channel(), "the channel must round-trip"),
                    () -> assertNull(request.deviceId(), "the device must be absent"));
        }

        @Test
        @DisplayName("a missing plan id, outcome, reason or channel is refused")
        void nullMembers() {
            var planId = planId();
            var reason = reason();

            assertAll("the null members",
                    () -> assertThrows(NullPointerException.class,
                            () -> new PlanEnd(null, Outcome.CANCELLED, reason, Channel.CLI, null),
                            "a null plan id must be refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new PlanEnd(planId, null, reason, Channel.CLI, null),
                            "a null outcome must be refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new PlanEnd(planId, Outcome.CANCELLED, null, Channel.CLI, null),
                            "a null reason must be refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new PlanEnd(planId, Outcome.CANCELLED, reason, null, null),
                            "a null channel must be refused"));
        }

        @Test
        @DisplayName("an id outside the identifier grammar, and the pending entry's form, are refused")
        void invalidIds() {
            var reason = reason();
            // Contract literal: the pending entry's form, ent- and hexadecimal digits
            var entryForm = "ent-12345678";

            assertAll("the id grammar",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new PlanEnd("../../other", Outcome.CANCELLED, reason, Channel.CLI, null),
                            "a traversal id must be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new PlanEnd("Plan_With_Capitals", Outcome.CANCELLED, reason, Channel.CLI, null),
                            "a name outside the grammar must be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new PlanEnd(entryForm, Outcome.CANCELLED, reason, Channel.CLI, null),
                            "the entry form must be refused"));
        }

        @ParameterizedTest
        @EnumSource(value = Outcome.class, names = {"CANCELLED", "ABANDONED", "RELEASED"})
        @DisplayName("an operator's outcome refuses a blank reason")
        void operatorOutcomeNeedsReason(Outcome outcome) {
            var planId = planId();

            assertThrows(IllegalArgumentException.class,
                    () -> new PlanEnd(planId, outcome, " ", Channel.CLI, null),
                    "an operator's end must need a stated reason");
        }

        @Test
        @DisplayName("the integrity abort carries no reason demand")
        void abortedAllowsBlankReason() {
            var request = new PlanEnd(planId(), Outcome.ABORTED, "", Channel.CLI, null);

            assertEquals(Outcome.ABORTED, request.outcome(), "the abort must be accepted with a blank reason");
        }

        @Test
        @DisplayName("the outcomes are the four specified values and only three are the operator's")
        void outcomes() {
            var operatorActs = List.of(Outcome.CANCELLED, Outcome.ABANDONED, Outcome.RELEASED);

            assertAll("the outcomes",
                    () -> assertEquals(4, Outcome.values().length, "the plan outcome list has four members"),
                    () -> assertEquals(List.of("cancelled", "abandoned", "released", "aborted"),
                            List.of(Outcome.values()).stream().map(Outcome::wireName).toList(),
                            "the wire names must be the specified ones"),
                    () -> assertEquals(operatorActs, List.of(Outcome.values()).stream()
                                    .filter(Outcome::operatorAct).toList(),
                            "the operator's ends must be the three operator outcomes"));
        }
    }

    @Nested
    @DisplayName("the hold-conditioned plan cancel")
    class PlanCancels {

        private PlanCancel request(String planId, String reason) {
            return new PlanCancel(planId, "hold-" + planId, "stalled", Instant.EPOCH, "execute.run", List.of(),
                    null, reason, Channel.CLI, null);
        }

        @Test
        @DisplayName("a valid request keeps its components")
        void valid() {
            var planId = planId();
            var reason = reason();
            var request = request(planId, reason);

            assertAll("the request",
                    () -> assertEquals(planId, request.planId(), "the plan id must round-trip"),
                    () -> assertEquals(reason, request.reason(), "the reason must round-trip"),
                    () -> assertNull(request.deviceId(), "the device must be absent"));
        }

        @Test
        @DisplayName("a blank reason and invalid plan id are refused")
        void invalid() {
            var planId = planId();
            var reason = reason();

            assertAll("the invalid request",
                    () -> assertThrows(IllegalArgumentException.class, () -> request(planId, " "),
                            "a blank reason must be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> request("../other", reason),
                            "a traversal id must be refused"));
        }
    }

    @Nested
    @DisplayName("the epic end")
    class EpicEnds {

        @Test
        @DisplayName("a valid request keeps its components")
        void valid() {
            var epicId = epicId();
            var reason = reason();

            var request = new EpicEnd(epicId, TerminalReason.CANCELLED, reason);

            assertAll("the request",
                    () -> assertEquals(epicId, request.epicId(), "the epic id must round-trip"),
                    () -> assertEquals(TerminalReason.CANCELLED, request.terminalReason(),
                            "the terminal reason must round-trip"),
                    () -> assertEquals(reason, request.reason(), "the reason must round-trip"));
        }

        @Test
        @DisplayName("a missing epic id, terminal reason or reason is refused")
        void nullMembers() {
            var epicId = epicId();
            var reason = reason();

            assertAll("the null members",
                    () -> assertThrows(NullPointerException.class,
                            () -> new EpicEnd(null, TerminalReason.CANCELLED, reason),
                            "a null epic id must be refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new EpicEnd(epicId, null, reason),
                            "a null terminal reason must be refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new EpicEnd(epicId, TerminalReason.CANCELLED, null),
                            "a null reason must be refused"));
        }

        @Test
        @DisplayName("an epic id outside the grammar, and the pending entry's form, are refused")
        void invalidIds() {
            var reason = reason();

            assertAll("the id grammar",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EpicEnd("../other", TerminalReason.CANCELLED, reason),
                            "a traversal id must be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EpicEnd("ent-12345678abcdef", TerminalReason.CANCELLED, reason),
                            "the entry form must be refused"));
        }

        @Test
        @DisplayName("the operator's cancel refuses a blank reason; the integrity abort does not")
        void reasonDemand() {
            var epicId = epicId();

            assertAll("the reason demand",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EpicEnd(epicId, TerminalReason.CANCELLED, "  "),
                            "the operator's cancel must need a stated reason"),
                    () -> assertEquals(TerminalReason.ABORTED,
                            new EpicEnd(epicId, TerminalReason.ABORTED, "").terminalReason(),
                            "the abort must be accepted with a blank reason"));
        }

        @Test
        @DisplayName("the terminal reasons are the two specified values, the cancel the operator's")
        void terminalReasons() {
            assertAll("the terminal reasons",
                    () -> assertEquals(List.of("cancelled", "aborted"),
                            List.of(TerminalReason.values()).stream().map(TerminalReason::wireName).toList(),
                            "the wire names must be the specified ones"),
                    () -> assertEquals(List.of(TerminalReason.CANCELLED), List.of(TerminalReason.values()).stream()
                                    .filter(TerminalReason::operatorAct).toList(),
                            "the operator's ends must be the cancel"));
        }
    }

    @Test
    @DisplayName("the answers are ended and the three refusals with their causes")
    void answers() {
        assertAll("the answers",
                () -> assertEquals(new ScopeEnd.Ended(), ScopeEnd.Result.ended(),
                        "the ended answer must be the port's answer"),
                () -> assertEquals(new ScopeEnd.Refused(ScopeEnd.Cause.NOT_OFFERED),
                        ScopeEnd.Result.refused(ScopeEnd.Cause.NOT_OFFERED), "a refusal keeps its cause"),
                () -> assertEquals(List.of("unknown_scope", "already_ended", "not_offered", "hold_changed"),
                        List.of(ScopeEnd.Cause.values()).stream().map(ScopeEnd.Cause::wireName).toList(),
                        "the causes must be the specified ones"),
                () -> assertEquals(List.of("cli", "web"),
                        List.of(Channel.values()).stream().map(Channel::wireName).toList(),
                        "the channels must be the two clients"));
    }
}
