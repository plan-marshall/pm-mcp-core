/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.queue.QueueTaskRecord.SignalName;

/**
 * An activity {@code signal} entry round-trips, and an {@code agent_started} entry with any action but {@code restart}
 * is refused (Store Schemas § Activity Journal).
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the assertion table names one throwing builder call per case, by design
@DisplayName("Activity entry")
class ActivityEntryTest {

    @Test
    @DisplayName("an agent_started signal entry round-trips")
    void agentStarted() {
        var seq = Generators.integers(1, 100).next();
        var attempt = Generators.integers(1, 10).next();
        var entry = ActivityEntry.builder()
                .seq(seq)
                .attempt(attempt)
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.SIGNAL)
                .signal(new ActivityEntry.Signal(SignalName.AGENT_STARTED, SignalAction.RESTART))
                .at(QueueFixtures.AT)
                .build();

        var read = ActivityEntryCodec.read(Path.of("activity.jsonl"), ActivityEntryCodec.write(entry));

        assertEquals(entry, read, "signal entry round-trips through the codec");
    }

    @Test
    @DisplayName("a model_differs entry round-trips")
    void modelDiffers() {
        var launch = "launch-" + Generators.letterStrings(1, 32).next();
        var served = "served-" + Generators.letterStrings(1, 32).next();
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                .launchModel(launch)
                .servedModel(served)
                .at(QueueFixtures.AT)
                .build();

        var read = ActivityEntryCodec.read(Path.of("activity.jsonl"), ActivityEntryCodec.write(entry));

        assertEquals(entry, read, "model_differs entry round-trips through the codec");
    }

    @Test
    @DisplayName("an egress entry round-trips")
    void egress() {
        var destination = Generators.letterStrings(3, 32).next() + ":443";
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.EGRESS)
                .egress(new ActivityEntry.Egress(destination))
                .at(QueueFixtures.AT)
                .build();

        var read = ActivityEntryCodec.read(Path.of("activity.jsonl"), ActivityEntryCodec.write(entry));

        assertEquals(entry, read, "egress entry round-trips through the codec");
    }

    @Test
    @DisplayName("an agent_started entry with any other action is refused")
    void agentStartedWithAnotherAction() {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new ActivityEntry.Signal(SignalName.AGENT_STARTED, SignalAction.SHOW),
                "agent_started with action show is refused");

        assertEquals("An 'agent_started' signal always takes the action 'restart', not 'show'",
                refusal.getMessage(), "refusal names the required restart action");
    }

    private static ActivityEntry.ActivityEntryBuilder harnessEntry(ActivityEntry.Kind kind) {
        return ActivityEntry.builder().seq(Generators.integers(1, 100).next()).attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.HARNESS).kind(kind).at(QueueFixtures.AT);
    }

    private static ActivityEntry.ActivityEntryBuilder toolCall() {
        return harnessEntry(ActivityEntry.Kind.TOOL_CALL)
                .tool(new ActivityEntry.Tool(Generators.letterStrings(3, 12).next(), null));
    }

    @Test
    @DisplayName("a tool call and its result round-trip with the same call id")
    void callId() {
        var callId = "call_" + Generators.letterStrings(1, 32).next();
        var call = toolCall().callId(callId).build();
        var result = harnessEntry(ActivityEntry.Kind.TOOL_RESULT)
                .result(new ActivityEntry.Result(Generators.integers(0, 1000).next(), false)).callId(callId).build();

        var readCall = ActivityEntryCodec.read(Path.of("activity.jsonl"), ActivityEntryCodec.write(call));
        var readResult = ActivityEntryCodec.read(Path.of("activity.jsonl"), ActivityEntryCodec.write(result));

        assertAll(
                () -> assertEquals(call, readCall, "the call round-trips through the codec"),
                () -> assertEquals(result, readResult, "the result round-trips through the codec"),
                () -> assertEquals(readCall.callId(), readResult.callId(), "the result names the id of its call"));
    }

    @Test
    @DisplayName("an entry without a call id leaves the member out and reads back without one")
    void withoutCallId() {
        var entry = toolCall().build();

        var written = ActivityEntryCodec.write(entry);

        assertAll(
                () -> assertFalse(new String(written, StandardCharsets.UTF_8).contains("call_id"),
                        "the member is left out and is not null"),
                () -> assertEquals(entry, ActivityEntryCodec.read(Path.of("activity.jsonl"), written),
                        "an entry without the member is read"));
    }

    @Test
    @DisplayName("a call id on another kind, an empty one and one above the bound are refused")
    void callIdRules() {
        var callId = Generators.letterStrings(1, 32).next();
        var turn = harnessEntry(ActivityEntry.Kind.TURN).callId(callId);
        var empty = toolCall().callId("");
        var longest = "c".repeat(ActivityEntry.CALL_ID_BOUND);
        var tooLong = toolCall().callId(longest + "c");
        // the bound counts characters as the schema does, not the two units a supplementary one takes
        var supplementary = "\ud83d\ude80".repeat(ActivityEntry.CALL_ID_BOUND);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, turn::build, "a turn has no call id"),
                () -> assertThrows(IllegalArgumentException.class, empty::build, "an empty call id is refused"),
                () -> assertThrows(IllegalArgumentException.class, tooLong::build, "an id above the bound is refused"),
                () -> assertEquals(longest, toolCall().callId(longest).build().callId(),
                        "an id at the bound is admitted"),
                () -> assertEquals(supplementary, toolCall().callId(supplementary).build().callId(),
                        "a supplementary character counts once"));
    }

    @Test
    @DisplayName("a kind is recorded by its own source")
    void sourceOfKind() {
        var text = Generators.letterStrings(1, 20).next();
        assertThrows(IllegalArgumentException.class, () -> ActivityEntry.builder()
                        .seq(1)
                        .attempt(1)
                        .source(ActivityEntry.Source.SERVER)
                        .kind(ActivityEntry.Kind.TEXT)
                        .text(text)
                        .at(QueueFixtures.AT)
                        .build(),
                "a text entry cannot be recorded by the server");
    }
}
