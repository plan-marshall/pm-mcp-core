/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.web;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The scope event stream: an opaque event name is checked against the injected catalogue, a reconnect resumes within
 * the 1000-event buffer and answers {@code reset} outside it or after a runtime start, and a closed stream carries its
 * reason.
 */
@DisplayName("Scope event stream")
class ScopeEventStreamTest {

    private static final Instant AT = Instant.parse("2026-10-29T08:00:00Z");
    private static final String RUNTIME = "runtime-1";
    private static final Set<String> CATALOGUE = Set.of("state.entered", "needs_operator.changed", "step.closed");
    private static final ScopeEvent.Scope SCOPE = new ScopeEvent.Scope("plan", "plan-fixture", "project-fixture");

    private static ScopeEventStream stream() {
        return new ScopeEventStream(RUNTIME, CATALOGUE);
    }

    private static ScopeEvent publish(ScopeEventStream stream, String name) {
        return stream.publish(name, SCOPE, Map.of("node_id", "execute.task"), AT);
    }

    @Test
    @DisplayName("a name outside the injected catalogue is refused and a name inside passes")
    void catalogueMembershipIsChecked() {
        var stream = stream();

        assertThrows(IllegalArgumentException.class,
                () -> publish(stream, "event.not.in.catalogue"), "a name outside the catalogue is refused");
        var accepted = publish(stream, "state.entered");

        assertAll(
                () -> assertEquals("state.entered", accepted.name(), "an injected name passes as a control"),
                () -> assertEquals(1, stream.bufferedCount(), "the accepted event is held in the buffer"));
    }

    @Test
    @DisplayName("a reconnect resumes and receives exactly the missed events")
    void resumeReceivesExactlyMissedEvents() {
        var stream = stream();
        publish(stream, "state.entered");
        var second = publish(stream, "needs_operator.changed");
        publish(stream, "step.closed");
        publish(stream, "state.entered");

        var missed = stream.resume(stream.idOf(second));

        assertAll(
                () -> assertEquals(2, missed.size(), "the resume returns the two missed events"),
                () -> assertEquals(List.of(3L, 4L), missed.stream().map(ScopeEvent::seq).toList(),
                        "the missed events carry their sequence ids in order"),
                () -> assertEquals("step.closed", missed.getFirst().name(), "the first missed event is returned"));
    }

    @Test
    @DisplayName("an id older than the buffer yields one reset event")
    void idOlderThanBufferYieldsReset() {
        var stream = stream();
        var first = publish(stream, "state.entered");
        for (var i = 0; i < ScopeEventStream.BUFFER_CAPACITY; i++) {
            publish(stream, "state.entered");
        }

        var resumed = stream.resume(stream.idOf(first));

        assertAll(
                () -> assertEquals(1, resumed.size(), "an evicted id yields one reset event"),
                () -> assertEquals(ScopeEventStream.RESET, resumed.getFirst().name(), "the event is a reset"));
    }

    @Test
    @DisplayName("an id of a previous runtime yields one reset event")
    void idOfPreviousRuntimeYieldsReset() {
        var stream = stream();
        publish(stream, "state.entered");

        var resumed = stream.resume("runtime-previous:1");

        assertAll(
                () -> assertEquals(1, resumed.size(), "an id of another runtime yields one reset event"),
                () -> assertEquals(ScopeEventStream.RESET, resumed.getFirst().name(),
                        "the previous runtime id yields a reset"));
    }

    @Test
    @DisplayName("a resume from the reset event id receives the next publication")
    void resumeFromResetReceivesNextPublication() {
        var stream = stream();
        var reset = stream.resume(null).getFirst();
        var published = publish(stream, "state.entered");

        var resumed = stream.resume(stream.idOf(reset));

        assertAll(
                () -> assertEquals(1, resumed.size(), "the next publication follows the reset id"),
                () -> assertEquals(published, resumed.getFirst(), "the delivered event is the publication"));
    }

    @Test
    @DisplayName("a closed stream carries its reason and refuses a further publish")
    void closedStreamCarriesReason() {
        var stream = stream();
        stream.close("device_revoked");

        assertAll(
                () -> assertTrue(stream.isClosed(), "the stream reports itself closed"),
                () -> assertEquals("device_revoked", stream.closedReason().orElseThrow(),
                        "the closed stream carries its reason"),
                () -> assertThrows(IllegalArgumentException.class, () -> publish(stream, "state.entered"),
                        "a closed stream refuses a further publish"));
    }

    @Test
    @DisplayName("the buffer holds 1000 events and no more")
    void bufferHolds1000EventsAndNoMore() {
        var stream = stream();
        for (var i = 0; i < ScopeEventStream.BUFFER_CAPACITY + 5; i++) {
            publish(stream, "state.entered");
        }

        var fromSix = stream.resume(RUNTIME + ":6");

        assertAll(
                () -> assertEquals(1000, stream.bufferedCount(), "the buffer holds exactly 1000 events"),
                () -> assertEquals(999, fromSix.size(), "the resume after the oldest held id returns 999 events"),
                () -> assertEquals(7L, fromSix.getFirst().seq(), "the first event after the oldest is number seven"),
                () -> assertEquals(ScopeEventStream.RESET, stream.resume(RUNTIME + ":5").getFirst().name(),
                        "an evicted id yields the reset frame"));
    }
}
