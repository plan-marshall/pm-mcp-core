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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The typed {@code pause} member of the status document (PM-WF-23, Store Schemas § Workflow State Store): a status that
 * carries one is read and written back in the canonical form, and a pause outside the schema is refused with the member
 * named. The document is the canonical form of a plan status, its pause in the schema's position between
 * {@code phase_entered_at} and {@code main_sha}; its member names, its closed values and the device grammar are the
 * schema's contract and stay literal.
 */
@DisplayName("The typed pause of the status document")
class PlanPauseCodecTest {

    // Fixture path: the file a refusal names.
    private static final Path FILE = Path.of("/base/projects/p/plans/pause-plan/mcp/status.json");

    /** The request instant of the fixture, after the document's phase instant. */
    private static final Instant REQUESTED_AT = Instant.parse("2026-10-12T10:30:00Z");

    /** The instant the point was reached, after the request by construction. */
    private static final Instant REACHED_AT = REQUESTED_AT.plusSeconds(3_600);

    /** The canonical form of the plan status, its pause the web act of the fixture. */
    private static String document(String pause) {
        return "{\"format_version\":1,\"scope_type\":\"plan\",\"scope_id\":\"pause-plan\","
                + "\"created_at\":\"2026-10-12T09:00:00Z\",\"phase_entered_at\":\"2026-10-12T10:00:00Z\","
                + "\"pause\":" + pause + ","
                + "\"phase\":\"phase-5-execute\",\"terminal_reason\":null,\"instance_version\":null,"
                + "\"setup_aspect\":null,\"state\":\"execute.step\",\"call_stack\":[],\"slots\":{},"
                + "\"loop_back_iteration\":0,\"retry_counters\":{},\"commit_attempt_caps\":null,"
                + "\"outline_loop_backs\":0,\"outline_review_revisions\":0,\"policy_counters\":{},\"waiver_requests\":[],"
                + "\"active_jobs\":{},\"active_job\":null,\"active_tasks\":{},\"pending_condition\":null,"
                + "\"updated_at\":\"2026-10-12T10:04:00Z\"}";
    }

    /** The pause member of the fixture: pausing, requested on the web channel from a paired device. */
    static final String PAUSING = "{\"point\":\"after_task\",\"requested_at\":\"" + REQUESTED_AT
            + "\",\"reached_at\":null,\"channel\":\"web\",\"device_id\":\"dev-0123456789ab\"}";

    /** The same pause once its point was reached. */
    static final String PAUSED = "{\"point\":\"after_task\",\"requested_at\":\"" + REQUESTED_AT
            + "\",\"reached_at\":\"" + REACHED_AT + "\",\"channel\":\"web\",\"device_id\":\"dev-0123456789ab\"}";

    @Test
    @DisplayName("a status with a pausing pause round-trips through the codec")
    void pausingPauseRoundTrip() {
        var fixture = document(PAUSING);

        var status = read(fixture);
        var written = WorkflowStatusCodec.write(status);

        assertEquals(status, read(new String(written, UTF_8)), "a pausing pause should round-trip");
    }

    @Test
    @DisplayName("a status with a reached pause round-trips through the codec")
    void reachedPauseRoundTrip() {
        var fixture = document(PAUSED);

        var status = read(fixture);
        var written = WorkflowStatusCodec.write(status);

        assertEquals(status, read(new String(written, UTF_8)), "a reached pause should round-trip");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("a pause outside the schema is refused, naming its member")
    void pauseRefusals(String caseName, String pause, String named) {
        var document = document(pause);
        var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                "the pause is refused, naming its member");

        assertTrue(refusal.getMessage().contains(named), "the refusal should name the member");
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("an unknown point", PAUSING.replace("\"after_task\"", "\"later\""),
                        "'pause.point' has the undeclared value 'later'"),
                Arguments.of("a reached instant before the request",
                        PAUSING.replace("\"reached_at\":null", "\"reached_at\":\"" + REQUESTED_AT.minusSeconds(60) + "\""),
                        "'pause.reached_at' is before 'pause.requested_at'"),
                Arguments.of("a device on the cli channel",
                        PAUSING.replace("\"channel\":\"web\"", "\"channel\":\"cli\""),
                        "'pause.device_id' is the web channel's"));
    }

    private static WorkflowStatus read(String fixture) {
        return WorkflowStatusCodec.read(FILE, fixture.getBytes(UTF_8));
    }
}
