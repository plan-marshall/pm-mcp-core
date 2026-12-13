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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.WorkflowStatus.Activity;

/**
 * The typed {@code pause} member of the workflow state store and the activity derived from it (PM-WF-23, Runtime
 * Lifecycle § Pausing and Starting a Plan): the record's closed values and its device grammar, the member's
 * round-trip through the codec, and the one pure function that gives a plan's activity from the record and the phase.
 * The points, the channels and the device grammar are the schema's contract and stay literal; the instants that must
 * order each other are derived from the golden document's, the device ids are generated inside the grammar.
 */
@EnableGeneratorController
@DisplayName("The plan's pause record and its activity")
class PlanPauseRecordTest {

    /** The request instant of the fixtures: after the golden document's phase instant. */
    private static final Instant REQUESTED_AT = Instant.parse("2026-10-12T10:30:00Z");

    /** The instant the point was reached; after the request by construction. */
    private static final Instant REACHED_AT = REQUESTED_AT.plusSeconds(Generators.integers(1, 86_400).next());

    @Nested
    @DisplayName("the record")
    class Record {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"now", "after_task", "after_phase"})
        @DisplayName("each point of the schema is accepted (the closed set is the contract)")
        void pointsAccepted(String point) {
            var pause = new PlanPauseRecord(point, REQUESTED_AT, null, PlanPauseRecord.CLI, null);

            assertEquals(point, pause.point(), "the point should be kept as given");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"later", "", "after-phase", "NOW"})
        @DisplayName("an unknown point is refused, naming its member (grammar cases are the contract)")
        void unknownPointRefused(String point) {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new PlanPauseRecord(point, REQUESTED_AT, null, PlanPauseRecord.CLI, null),
                    "the point should be refused");

            assertTrue(refusal.getMessage().contains("pause.point"), "the refusal should name the point member");
        }

        @Test
        @DisplayName("a channel outside the closed set is refused, naming its member")
        void unknownChannelRefused() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new PlanPauseRecord(PlanPauseRecord.NOW, REQUESTED_AT, null, "quorum", null),
                    "the channel should be refused");

            assertTrue(refusal.getMessage().contains("pause.channel"), "the refusal should name the channel member");
        }

        @Test
        @DisplayName("a device id on the cli channel is refused, naming its member")
        void deviceOnCliRefused() {
            var device = deviceId();
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, REQUESTED_AT, null, PlanPauseRecord.CLI,
                            device),
                    "a device on the cli channel should be refused");

            assertTrue(refusal.getMessage().contains("pause.device_id"),
                    "the refusal should name the device member");
        }

        @Test
        @DisplayName("a device id outside the grammar is refused on the web channel too")
        void deviceGrammarRefused() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, REQUESTED_AT, null, PlanPauseRecord.WEB,
                            "dev-XYZ"),
                    "a device outside the grammar should be refused");

            assertTrue(refusal.getMessage().contains("pause.device_id"),
                    "the refusal should name the device member");
        }

        @Test
        @DisplayName("a reached instant before the request is refused, naming its member")
        void reachedBeforeRequestRefused() {
            var reachedBefore = REQUESTED_AT.minusSeconds(1);
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new PlanPauseRecord(PlanPauseRecord.NOW, REQUESTED_AT, reachedBefore,
                            PlanPauseRecord.CLI, null),
                    "a reached instant before the request should be refused");

            assertTrue(refusal.getMessage().contains("pause.reached_at"),
                    "the refusal should name the reached member");
        }

        @Test
        @DisplayName("a reaching record keeps its instant; a pausing one has none")
        void reachedOptional() {
            var reached = new PlanPauseRecord(PlanPauseRecord.NOW, REQUESTED_AT, REACHED_AT, PlanPauseRecord.CLI, null);
            var pausing = new PlanPauseRecord(PlanPauseRecord.NOW, REQUESTED_AT, null, PlanPauseRecord.CLI, null);

            assertAll(
                    () -> assertEquals(REACHED_AT, reached.reached().orElseThrow(),
                            "a reaching record should report its instant"),
                    () -> assertFalse(pausing.reached().isPresent(),
                            "a pausing record should report no instant"));
        }
    }

    @Nested
    @DisplayName("the typed member")
    class TypedMember {

        /** The pause member of the golden plan document, its five members in schema order. */
        private static final String PAUSE = "{\"point\":\"after_phase\",\"requested_at\":\"2026-10-12T10:30:00Z\","
                + "\"reached_at\":null,\"channel\":\"web\",\"device_id\":\"dev-0123456789ab\"}";

        @Test
        @DisplayName("a document with a pause carries the typed record and no retained member")
        void pauseIsTyped() {
            var status = read(withPause(PAUSE));

            var expected = new PlanPauseRecord(PlanPauseRecord.AFTER_PHASE, REQUESTED_AT, null, PlanPauseRecord.WEB,
                    "dev-0123456789ab");
            assertAll(
                    () -> assertEquals(expected, status.pause(), "the pause should be the typed record"),
                    () -> assertFalse(status.retained().containsKey("pause"),
                            "the pause should no longer be retained"));
        }

        @Test
        @DisplayName("a document without a pause carries no record, and the codec writes it back")
        void pauseIsAbsent() {
            var status = read(WorkflowStatusCodecTest.DOCUMENT);

            assertAll(
                    () -> assertFalse(status.pauseRecord().isPresent(), "a running plan should carry no pause"),
                    () -> assertEquals(new String(WorkflowStatusCodecTest.bytes(WorkflowStatusCodecTest.DOCUMENT), UTF_8),
                            new String(WorkflowStatusCodec.write(status), UTF_8),
                            "the absent pause should be written back as null"));
        }

        @Test
        @DisplayName("a pause on a scope that is not a plan is refused, naming its member")
        void pauseIsPlanOnly() {
            var pause = new PlanPauseRecord(PlanPauseRecord.NOW, REQUESTED_AT, null, PlanPauseRecord.CLI, null);
            var workspace = read(WorkflowStatusCodecTest.WORKSPACE).toBuilder().pause(pause);

            var refusal = assertThrows(IllegalArgumentException.class, workspace::build,
                    "a pause on a workspace should be refused");

            assertTrue(refusal.getMessage().contains("'pause'"), "the refusal should name the pause member");
        }

        private static WorkflowStatus read(String document) {
            return WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, WorkflowStatusCodecTest.bytes(document));
        }

        private static String withPause(String pause) {
            return WorkflowStatusCodecTest.DOCUMENT.replace("\"pause\":null", "\"pause\":" + pause);
        }
    }

    @Nested
    @DisplayName("the activity")
    class ActivityDerivation {

        private static final String RUNNING_PHASE = "phase-5-execute";

        @Test
        @DisplayName("a plan without a pause runs")
        void withoutPauseRuns() {
            var status = read(WorkflowStatusCodecTest.DOCUMENT).withPhase(RUNNING_PHASE);

            assertEquals(Activity.RUNNING, status.activity().orElseThrow(), "a plan without pause should run");
        }

        @Test
        @DisplayName("a pause that has not reached its point is pausing")
        void unreachedPauseIsPausing() {
            var status = withPause(unreached()).withPhase(RUNNING_PHASE);

            assertEquals(Activity.PAUSING, status.activity().orElseThrow(),
                    "a pause that has not reached its point should be pausing");
        }

        @Test
        @DisplayName("a pause that has reached its point is paused")
        void reachedPauseIsPaused() {
            var status = withPause(reached()).withPhase(RUNNING_PHASE);

            assertEquals(Activity.PAUSED, status.activity().orElseThrow(),
                    "a pause that reached its point should be paused");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"completed", "aborted"})
        @DisplayName("a terminal plan has none of the three activities, whatever its pause")
        void terminalPlanHasNoActivity(String phase) {
            var pausing = withPause(unreached()).withPhase(phase);
            var paused = withPause(reached()).withPhase(phase);

            assertAll(
                    () -> assertFalse(pausing.activity().isPresent(), "a terminal pausing plan should have none"),
                    () -> assertFalse(paused.activity().isPresent(), "a terminal paused plan should have none"));
        }

        @Test
        @DisplayName("a scope that is not a plan has no activity")
        void nonPlanHasNoActivity() {
            var workspace = read(WorkflowStatusCodecTest.WORKSPACE);

            assertFalse(workspace.activity().isPresent(), "a workspace should have no activity");
        }

        private static WorkflowStatus read(String document) {
            return WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, WorkflowStatusCodecTest.bytes(document));
        }

        private static WorkflowStatus withPause(String pause) {
            return read(WorkflowStatusCodecTest.DOCUMENT.replace("\"pause\":null", "\"pause\":" + pause));
        }

        private static String unreached() {
            return "{\"point\":\"after_task\",\"requested_at\":\"" + REQUESTED_AT + "\",\"reached_at\":null,"
                    + "\"channel\":\"cli\",\"device_id\":null}";
        }

        private static String reached() {
            return "{\"point\":\"after_task\",\"requested_at\":\"" + REQUESTED_AT + "\",\"reached_at\":\""
                    + REACHED_AT + "\",\"channel\":\"cli\",\"device_id\":null}";
        }
    }

    /** @return a device id inside the schema's grammar, {@code dev-} and twelve hexadecimal digits */
    static String deviceId() {
        var text = new StringBuilder("dev-");
        for (var index = 0; index < 12; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }
}
