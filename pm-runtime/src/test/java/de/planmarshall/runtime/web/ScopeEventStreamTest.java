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
import java.util.ArrayList;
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
    private static final Set<String> CATALOGUE = Set.of("state.entered", "needs_operator.changed", "step.closed",
            "stream.closed", "device_revoked");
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
    @DisplayName("a reset between published events does not consume a sequence number")
    void resetDoesNotConsumeSequenceNumber() {
        var stream = stream();
        var first = publish(stream, "state.entered");

        var reset = stream.resume(null).getFirst();
        var second = publish(stream, "needs_operator.changed");

        assertAll("a reset leaves the published sequence untouched",
                () -> assertEquals(ScopeEventStream.RESET, reset.name(), "the answered frame is a reset"),
                () -> assertEquals(first.seq(), reset.seq(), "the reset carries the last published sequence"),
                () -> assertEquals(first.seq() + 1, second.seq(),
                        "the events around a reset carry consecutive sequence numbers"));
    }

    @Test
    @DisplayName("unknown zero id on a fresh stream yields one reset event")
    void unknownZeroIdOnFreshStreamYieldsReset() {
        var stream = stream();

        var resumed = stream.resume(RUNTIME + ":0");

        assertAll("an unknown zero sequence names no held event",
                () -> assertEquals(1, resumed.size(), "the unknown zero id yields one reset event"),
                () -> assertEquals(ScopeEventStream.RESET, resumed.getFirst().name(), "the answer is a reset event"));
    }

    @Test
    @DisplayName("only a reset event may carry sequence zero")
    void zeroSequenceIsReservedForReset() {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new ScopeEvent("state.entered", SCOPE, 0, AT, Map.of()),
                "a published event at sequence zero is refused");
        var reset = new ScopeEvent(ScopeEventStream.RESET, new ScopeEvent.Scope("stream", RUNTIME, null), 0, AT,
                Map.of());

        assertAll("sequence zero belongs to the reset envelope alone",
                () -> assertTrue(refusal.getMessage().contains("Only a reset"), "the refusal names the reset rule"),
                () -> assertEquals(0L, reset.seq(), "the reset event carries sequence zero"));
    }

    @Test
    @DisplayName("a closed stream carries its reason and refuses a further publish")
    void closedStreamCarriesReason() {
        var stream = stream();
        var first = publish(stream, "state.entered");
        stream.close("device_revoked");
        var closedEvent = stream.resume(stream.idOf(first)).getLast();
        var invalid = stream();
        var reasonRefusal = assertThrows(IllegalArgumentException.class,
                () -> invalid.close("not_a_catalogue_reason"),
                "a close reason outside the catalogue is refused");

        assertAll("a closed stream carries its reason and refuses a further publish",
                () -> assertTrue(stream.isClosed(), "the stream reports itself closed"),
                () -> assertEquals("device_revoked", stream.closedReason().orElseThrow(),
                        "the closed stream carries its reason"),
                () -> assertEquals(ScopeEventStream.STREAM_CLOSED, closedEvent.name(),
                        "the closed stream produces the stream.closed event"),
                () -> assertEquals("device_revoked", closedEvent.data().get("reason"),
                        "the stream.closed event carries the reason"),
                () -> assertEquals("not_a_catalogue_reason", reasonRefusal.getMessage()
                                .substring(reasonRefusal.getMessage().indexOf(':') + 2),
                        "the refusal names the invalid close reason"),
                () -> assertThrows(IllegalStateException.class, () -> publish(stream, "state.entered"),
                        "a closed stream refuses a further publish"));
    }

    @Test
    @DisplayName("the reset event carries a real instant, never the epoch")
    void resetCarriesRealInstant() {
        var stream = stream();

        var reset = stream.resume(null).getFirst();

        assertTrue(reset.at().isAfter(Instant.EPOCH), "the reset event carries a real instant");
    }

    @Test
    @DisplayName("concurrent publishes and resumes are serialised without losing an event")
    void concurrentPublishesAndResumes() throws Exception {
        var stream = stream();
        var first = publish(stream, "state.entered");
        var threads = new ArrayList<Thread>();
        for (var worker = 0; worker < 4; worker++) {
            threads.add(Thread.startVirtualThread(() -> {
                for (var index = 0; index < 50; index++) {
                    publish(stream, "state.entered");
                    stream.resume(RUNTIME + ":1");
                }
            }));
        }
        for (var thread : threads) {
            thread.join();
        }

        var all = stream.resume(stream.idOf(first));

        assertAll("concurrent publishes and resumes are serialised",
                () -> assertEquals(200, all.size(), "every published event is delivered"),
                () -> assertEquals(200, all.stream().map(ScopeEvent::seq).distinct().count(),
                        "every event carries a distinct sequence"));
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
