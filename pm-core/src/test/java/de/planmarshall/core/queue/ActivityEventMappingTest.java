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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.JsonDocument;

/**
 * The events mapping a client profile declares is projected onto the closed activity kinds, so the runtime reads the
 * pointers and never the profile document (Client Profiles § What a Worker Does).
 */
// The contract of this class is the event-mapping documents, their JSON members, their JSON pointers and the harness
// kind names.
@DisplayName("Activity event mapping")
class ActivityEventMappingTest {

    private static final String EVENTS = """
            {
              "kind_pointer": "/type",
              "kinds": {
                "text": { "match": ["assistant"], "text": "/message/content" },
                "tool_call": { "match": ["tool_use"], "tool": "/name", "target": ["/input/path", "/input/command"] },
                "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": "/failed" },
                "file_changed": { "match": ["file"], "path": "/path" },
                "turn": { "match": ["result"], "stop_reason": "/stop_reason" }
              }
            }
            """;

    private static ActivityEventMapping mapping() {
        return ActivityEventMapping.of(JsonDocument.parse(EVENTS.getBytes(StandardCharsets.UTF_8), "events"))
                .orElseThrow();
    }

    @Test
    @DisplayName("a null events value is a harness without an event stream")
    void nullMapping() {
        assertTrue(ActivityEventMapping.of(
                        JsonDocument.parse("null".getBytes(StandardCharsets.UTF_8), "events")).isEmpty(),
                "A null events value yields no mapping");
    }

    @Test
    @DisplayName("each harness kind keeps its match values and its pointers")
    void projectsKinds() {
        var mapping = mapping();

        assertAll(
                () -> assertEquals("/type", mapping.kindPointer(),
                        "kind pointer is the JSON pointer /type"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT), mapping.kindsOf("assistant"),
                        "assistant matches the text kind"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_CALL), mapping.kindsOf("tool_use"),
                        "tool_use matches the tool_call kind"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_RESULT), mapping.kindsOf("tool_result"),
                        "tool_result matches the tool_result kind"),
                () -> assertEquals(List.of(ActivityEntry.Kind.FILE_CHANGED), mapping.kindsOf("file"),
                        "a file event maps to the file_changed kind"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TURN), mapping.kindsOf("result"),
                        "a result event maps to the turn kind"),
                () -> assertEquals(List.of(), mapping.kindsOf("unknown"),
                        "an unknown harness kind yields no kind"),
                () -> assertEquals(List.of(), mapping.kindsOf(null),
                        "a null harness kind yields no kind"),
                () -> assertEquals("/message/content",
                        mapping.kinds().get(ActivityEntry.Kind.TEXT).textPointer(),
                        "the text kind points at /message/content"),
                () -> assertEquals(2, mapping.kinds().get(ActivityEntry.Kind.TOOL_CALL).targetPointers().size(),
                        "the tool_call kind keeps two target pointers"),
                () -> assertEquals("/failed",
                        mapping.kinds().get(ActivityEntry.Kind.TOOL_RESULT).isErrorPointer(),
                        "the tool_result kind reads /failed"),
                () -> assertEquals("/stop_reason",
                        mapping.kinds().get(ActivityEntry.Kind.TURN).stopReasonPointer(),
                        "the turn kind reads /stop_reason"));
    }

    @Test
    @DisplayName("a call id pointer is read for a tool call and its result, and a profile without it has none")
    void callIdPointer() {
        var declared = ActivityEventMapping.of(JsonDocument.parse(EVENTS
                .replace("\"tool\": \"/name\"", "\"call_id\": \"/id\", \"tool\": \"/name\"")
                .replace("\"size\": \"/size\"", "\"call_id\": \"/tool_use_id\", \"size\": \"/size\"")
                .getBytes(StandardCharsets.UTF_8), "events")).orElseThrow().kinds();
        var undeclared = mapping().kinds();

        assertAll(
                () -> assertEquals("/id", declared.get(ActivityEntry.Kind.TOOL_CALL).callIdPointer(),
                        "the tool_call kind reads its id at /id"),
                () -> assertEquals("/tool_use_id", declared.get(ActivityEntry.Kind.TOOL_RESULT).callIdPointer(),
                        "the tool_result kind reads /tool_use_id"),
                () -> assertNull(undeclared.get(ActivityEntry.Kind.TOOL_CALL).callIdPointer(),
                        "a call without the pointer keeps none"),
                () -> assertNull(undeclared.get(ActivityEntry.Kind.TOOL_RESULT).callIdPointer(),
                        "a result without the pointer keeps none"));
    }

    @Test
    @DisplayName("a null stop_reason pointer is kept as no pointer")
    void nullStopReasonPointer() {
        var mapping = ActivityEventMapping.of(JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "kinds": {
                    "text": { "match": [], "text": "/text" },
                    "tool_call": { "match": [], "tool": "/tool", "target": [] },
                    "tool_result": { "match": [], "size": "/size", "is_error": null },
                    "file_changed": { "match": [], "path": "/path" },
                    "turn": { "match": [], "stop_reason": null }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();

        assertNull(mapping.kinds().get(ActivityEntry.Kind.TURN).stopReasonPointer(),
                "a null stop_reason keeps no pointer");
        assertNull(mapping.kinds().get(ActivityEntry.Kind.TOOL_RESULT).isErrorPointer(),
                "a null is_error keeps no pointer");
    }

    @Test
    @DisplayName("a profile that declares the kind egress maps no harness kind for it")
    void declaredEgressMapsNothing() {
        var mapping = ActivityEventMapping.of(JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "kinds": {
                    "text": { "match": [], "text": "/text" },
                    "tool_call": { "match": [], "tool": "/tool", "target": [] },
                    "tool_result": { "match": [], "size": "/size", "is_error": null },
                    "file_changed": { "match": [], "path": "/path" },
                    "turn": { "match": [], "stop_reason": null },
                    "egress": { "match": ["egress"], "destination": "/destination" }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();

        assertAll("an egress declaration maps nothing",
                () -> assertEquals(List.of(), mapping.kindsOf("egress"),
                        "a server kind is never mapped from the harness stream"),
                () -> assertFalse(mapping.kinds().containsKey(ActivityEntry.Kind.EGRESS),
                        "the egress kind is not part of the harness mapping"));
    }

    @Test
    @DisplayName("a value matched by two kinds yields both, in the closed order of the kinds")
    void sharedMatchYieldsBothKindsInOrder() {
        var mapping = ActivityEventMapping.of(JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "kinds": {
                    "text": { "match": ["shared"], "text": "/text" },
                    "tool_call": { "match": ["shared"], "tool": "/tool", "target": [] },
                    "tool_result": { "match": ["shared"], "size": "/size", "is_error": null },
                    "file_changed": { "match": ["shared"], "path": "/path" },
                    "turn": { "match": ["shared"], "stop_reason": null }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();

        assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL, ActivityEntry.Kind.TOOL_RESULT,
                        ActivityEntry.Kind.FILE_CHANGED, ActivityEntry.Kind.TURN), mapping.kindsOf("shared"),
                "every matching kind is given in the closed order");
    }

    @Test
    @DisplayName("a profile without blocks has no blocks member and a profile with it keeps both pointers")
    void blocksMember() {
        var withBlocks = ActivityEventMapping.of(JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "blocks": { "pointer": "/message/content", "kind_pointer": "/type" },
                  "kinds": {
                    "text": { "match": ["text"], "text": "/text" },
                    "tool_call": { "match": ["tool_use"], "tool": "/name", "target": [] },
                    "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": null },
                    "file_changed": { "match": ["file"], "path": "/path" },
                    "turn": { "match": ["result"], "stop_reason": null }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();

        assertAll(
                () -> assertNull(mapping().blocks(), "a profile without the member has no blocks"),
                () -> assertEquals("/message/content", withBlocks.blocks().pointer(),
                        "the blocks pointer is the declared one"),
                () -> assertEquals("/type", withBlocks.blocks().kindPointer(),
                        "the block kind pointer is the declared one"));
    }

    @Test
    @DisplayName("a blocks pointer that is not a JSON pointer is refused")
    void refusesNonPointerInBlocks() {
        var document = JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "blocks": { "pointer": "content", "kind_pointer": "/type" },
                  "kinds": {
                    "text": { "match": ["text"], "text": "/text" },
                    "tool_call": { "match": ["tool_use"], "tool": "/name", "target": [] },
                    "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": null },
                    "file_changed": { "match": ["file"], "path": "/path" },
                    "turn": { "match": ["result"], "stop_reason": null }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events");

        assertThrows(IllegalArgumentException.class, () -> ActivityEventMapping.of(document),
                "a blocks pointer without a slash is refused");
    }

    @Test
    @DisplayName("a kind pointer that is not a JSON pointer is refused")
    void refusesNonPointer() {
        var document = JsonDocument.parse("""
                {
                  "kind_pointer": "type",
                  "kinds": {
                    "text": { "match": [], "text": "/text" },
                    "tool_call": { "match": [], "tool": "/tool", "target": [] },
                    "tool_result": { "match": [], "size": "/size", "is_error": null },
                    "file_changed": { "match": [], "path": "/path" },
                    "turn": { "match": [], "stop_reason": null }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events");

        assertThrows(IllegalArgumentException.class, () -> ActivityEventMapping.of(document),
                "kind_pointer type is not a JSON pointer");
    }
}
