/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.ActivityEventMapping;
import de.planmarshall.core.queue.SecretRedactor;

/**
 * The runtime maps a line of a worker's output stream onto the closed activity kinds through the harness's pointers and
 * never keeps a tool result's content or a whole argument list (Client Profiles § What a Worker Does).
 * <p>
 * The text samples, the file path, the tool names, the command and the argument value are generated; the pointer
 * document, the event kinds and the measured usage numbers are the wire contract the mapper reads.
 */
@EnableGeneratorController
@DisplayName("Activity event mapper")
class ActivityEventMapperTest {

    private static final String EVENTS = """
            {
              "kind_pointer": "/type",
              "kinds": {
                "text": { "match": ["assistant"], "text": "/message/content" },
                "tool_call": { "match": ["tool_use"], "tool": "/name", "target": ["/input/file_path", "/input/command"] },
                "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": "/failed" },
                "file_changed": { "match": ["file"], "path": "/path" },
                "turn": { "match": ["result"], "stop_reason": "/stop_reason" }
              }
            }
            """;

    private static final Map<String, String> USAGE = usagePointers();

    private String shortText;

    private String filePath;

    private String toolName;

    private String command;

    private String argumentValue;

    private int resultSize;

    @BeforeEach
    void draw() {
        shortText = Generators.letterStrings(1, 40).next();
        filePath = "src/" + Generators.letterStrings(1, 12).next() + ".java";
        toolName = Generators.letterStrings(3, 12).next();
        command = Generators.letterStrings(3, 20).next() + " " + Generators.letterStrings(3, 12).next();
        argumentValue = Generators.letterStrings(1, 20).next();
        resultSize = Generators.integers(1, 100_000).next();
    }

    private static Map<String, String> usagePointers() {
        var pointers = new LinkedHashMap<String, String>();
        pointers.put("input_tokens", "/usage/input_tokens");
        pointers.put("output_tokens", "/usage/output_tokens");
        pointers.put("cache_read", "/usage/cache_read_input_tokens");
        pointers.put("cache_creation", "not_applicable");
        pointers.put("model", "/message/model");
        return pointers;
    }

    private static ActivityEventMapper mapper() {
        var mapping = ActivityEventMapping.of(
                JsonDocument.parse(EVENTS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        return new ActivityEventMapper(mapping, USAGE);
    }

    @Test
    @DisplayName("a pointer with a malformed escape resolves as absent")
    void malformedEscapeResolvesAsAbsent() {
        var escaped = JsonDocument.parse("{\"a/b\":1}".getBytes(StandardCharsets.UTF_8), "line");
        var literal = JsonDocument.parse("{\"a~2b\":1}".getBytes(StandardCharsets.UTF_8), "line");

        assertAll(
                () -> assertTrue(ActivityEventMapper.resolve(escaped, "/a~1b").isPresent(),
                        "the escaped pointer resolves the member"),
                () -> assertTrue(ActivityEventMapper.resolve(literal, "/a~2b").isEmpty(),
                        "a malformed escape names no member, even as a literal key"));
    }

    @Test
    @DisplayName("the model a line reports is read whatever kind the line maps to")
    void servedModel() {
        var model = Generators.letterStrings(3, 24).next();
        var assistant = "{\"type\":\"assistant\",\"message\":{\"content\":\"" + shortText
                + "\",\"model\":\"" + model + "\"}}";
        var result = "{\"type\":\"result\",\"stop_reason\":\"end_turn\"}";

        assertAll(
                () -> assertEquals(Optional.of(model), mapper().servedModel(assistant),
                        "the model of an assistant line is read"),
                () -> assertTrue(mapper().servedModel(result).isEmpty(),
                        "a result line without a model reads empty"),
                () -> assertTrue(new ActivityEventMapper(null, USAGE).servedModel(assistant).isPresent(),
                        "the reading needs no events mapping"));
    }

    @Test
    @DisplayName("a model the line reports as null is not reported")
    void servedModelNull() {
        var mapper = new ActivityEventMapper(null, Map.of("model", "/message/model"));

        assertTrue(mapper.servedModel("{\"message\":{\"model\":null}}").isEmpty(),
                "a null model reads as not reported");
    }

    @Test
    @DisplayName("a harness without an event stream maps nothing")
    void noMapping() {
        assertFalse(new ActivityEventMapper(null, Map.of()).mapsEvents(),
                "a mapper without event mapping reports no events");
        assertTrue(new ActivityEventMapper(null, Map.of()).map("{\"type\":\"assistant\"}").isEmpty(),
                "a mapper without event mapping maps no line");
    }

    @Test
    @DisplayName("a text line is mapped and cut to the compiled bound")
    void textLine() {
        var longText = Generators.letterStrings(ActivityEntry.TEXT_BOUND + 10, ActivityEntry.TEXT_BOUND + 10).next();
        var mapped = mapper().map("{\"type\":\"assistant\",\"message\":{\"content\":\"" + longText + "\"}}")
                .orElseThrow();

        assertAll(
                () -> assertEquals(ActivityEntry.Kind.TEXT, mapped.kind(), "the mapped kind is text"),
                () -> assertEquals(ActivityEntry.TEXT_BOUND, mapped.text().length(),
                        "the text is cut to the compiled bound"),
                () -> assertTrue(mapped.truncated(), "the cut text is marked truncated"));
    }

    @Test
    @DisplayName("the whole text of a text line is read uncut, and no other line has one")
    void wholeText() {
        var longText = Generators.letterStrings(ActivityEntry.TEXT_BOUND + 10, ActivityEntry.TEXT_BOUND + 10).next();
        var line = "{\"type\":\"assistant\",\"message\":{\"content\":\"" + longText + "\"}}";
        var toolLine = "{\"type\":\"tool_use\",\"name\":\"" + toolName + "\",\"input\":{}}";

        assertAll("the whole text of a line",
                () -> assertEquals(Optional.of(longText), mapper().wholeText(line), "the text of the line is not cut"),
                () -> assertTrue(mapper().map(toolLine).isPresent(), "the control line is a mapped tool call"),
                () -> assertEquals(Optional.empty(), mapper().wholeText(toolLine), "a tool call has no text"),
                () -> assertEquals(Optional.empty(), mapper().wholeText("no JSON"), "an unmapped line has no text"),
                () -> assertEquals(Optional.empty(), new ActivityEventMapper(null, Map.of()).wholeText(line),
                        "a harness without events reports no text"));
    }

    // The label form is one the redactor masks; the event types are those of the profile of this test.
    @Test
    @DisplayName("the path of a changed file is read unmasked for the observation, and masked in the mapped entry")
    void changedPath() {
        var path = "conf/password=" + Generators.letterStrings(12, 20).next();
        var line = "{\"type\":\"file\",\"path\":\"" + path + "\"}";
        var toolLine = "{\"type\":\"tool_use\",\"name\":\"" + toolName + "\",\"input\":{}}";

        assertAll("the path of a line",
                () -> assertEquals(Optional.of(path), mapper().changedPath(line), "the observation takes it as written"),
                () -> assertEquals("conf/password=" + SecretRedactor.REDACTED, mapper().map(line).orElseThrow().path(),
                        "the mapped entry holds it masked"),
                () -> assertEquals(Optional.empty(), mapper().changedPath(toolLine), "a tool call has no path"),
                () -> assertEquals(Optional.empty(), mapper().changedPath("no JSON"), "an unmapped line has no path"));
    }

    @Test
    @DisplayName("a short text line is not marked truncated")
    void shortText() {
        var mapped = mapper().map("{\"type\":\"assistant\",\"message\":{\"content\":\"" + shortText + "\"}}")
                .orElseThrow();

        assertAll(
                () -> assertFalse(mapped.truncated(), "a short text is not marked truncated"),
                () -> assertEquals(shortText, mapped.text(), "the short text is kept whole"));
    }

    @Test
    @DisplayName("a tool call keeps the tool's name and the first target, never the arguments")
    void toolCall() {
        var mapped = mapper().map("""
                {"type":"tool_use","name":"%s","input":{"file_path":"%s","pattern":"%s"}}
                """.formatted(toolName, filePath, argumentValue)).orElseThrow();

        assertAll(
                () -> assertEquals(ActivityEntry.Kind.TOOL_CALL, mapped.kind(), "the mapped kind is a tool call"),
                () -> assertEquals(toolName, mapped.tool().name(), "the tool keeps its name"),
                () -> assertEquals(filePath, mapped.tool().target(), "the tool keeps the first target path"));
    }

    @Test
    @DisplayName("a tool call falls back to the next target pointer")
    void toolCallFallsBack() {
        var mapped = mapper().map("{\"type\":\"tool_use\",\"name\":\"bash\",\"input\":{\"command\":\"" + command + "\"}}")
                .orElseThrow();

        assertEquals(command, mapped.tool().target(), "the tool falls back to the command target");
    }

    @Test
    @DisplayName("a tool result keeps the size and the failure, never the content")
    void toolResult() {
        var mapped = mapper().map("{\"type\":\"tool_result\",\"size\":" + resultSize
                + ",\"failed\":true,\"content\":\"secret\"}")
                .orElseThrow();

        assertAll(
                () -> assertEquals(ActivityEntry.Kind.TOOL_RESULT, mapped.kind(),
                        "the mapped kind is a tool result"),
                () -> assertEquals(resultSize, mapped.result().bytes(), "the result keeps the reported size"),
                () -> assertTrue(mapped.result().failed(), "the failed result is marked failed"));
    }

    @Test
    @DisplayName("a call and its result carry the harness's id of the call where the profile points to it")
    void callId() {
        var callId = "toolu_" + Generators.letterStrings(4, 24).next();
        var mapper = new ActivityEventMapper(ActivityEventMapping.of(JsonDocument.parse(EVENTS
                .replace("\"tool\": \"/name\"", "\"call_id\": \"/id\", \"tool\": \"/name\"")
                .replace("\"size\": \"/size\"", "\"call_id\": \"/tool_use_id\", \"size\": \"/size\"")
                .getBytes(StandardCharsets.UTF_8), "events")).orElseThrow(), USAGE);
        var call = "{\"type\":\"tool_use\",\"id\":\"%s\",\"name\":\"" + toolName + "\"}";
        var result = "{\"type\":\"tool_result\",\"tool_use_id\":\"" + callId + "\",\"size\":" + resultSize + "}";
        var tooLong = "c".repeat(ActivityEntry.CALL_ID_BOUND + 1);
        var supplementary = "\ud83d\ude80".repeat(ActivityEntry.CALL_ID_BOUND);

        assertAll(
                () -> assertEquals(callId, mapper.map(call.formatted(callId)).orElseThrow().callId(),
                        "the call keeps the harness's id"),
                () -> assertEquals(callId, mapper.map(result).orElseThrow().callId(),
                        "the result keeps the id of its call"),
                () -> assertNull(mapper().map(call.formatted(callId)).orElseThrow().callId(),
                        "a profile without the pointer gives no id"),
                () -> assertNull(mapper.map(call.formatted("")).orElseThrow().callId(),
                        "an empty id leaves the entry without one"),
                () -> assertEquals(supplementary, mapper.map(call.formatted(supplementary)).orElseThrow().callId(),
                        "a supplementary character counts once"),
                () -> assertNull(mapper.map(call.formatted(tooLong)).orElseThrow().callId(),
                        "an id above the bound is left out, not cut"),
                () -> assertNull(mapper.map(call.formatted(callId).replace("\"id\"", "\"other\"")).orElseThrow().callId(),
                        "a line without the id is still mapped"));
    }

    @Test
    @DisplayName("a file change keeps the path")
    void fileChanged() {
        var mapped = mapper().map("{\"type\":\"file\",\"path\":\"" + filePath + "\"}").orElseThrow();

        assertEquals(filePath, mapped.path(), "the file change keeps its path");
    }

    @Test
    @DisplayName("a turn maps its stop reason and reads its usage through the pointers")
    void turn() {
        var mapped = mapper().map("""
                {"type":"result","stop_reason":"max_tokens",
                 "usage":{"input_tokens":120,"output_tokens":30,"cache_read_input_tokens":7,"cost":99}}
                """).orElseThrow();

        assertAll(
                () -> assertEquals(ActivityEntry.Kind.TURN, mapped.kind(), "the mapped kind is a turn"),
                () -> assertEquals(ActivityEntry.StopReason.MAX_TOKENS, mapped.stopReason(),
                        "the stop reason is max tokens"),
                () -> assertEquals("{\"cache_creation\":\"not_applicable\",\"cache_read\":7,"
                        + "\"cost_usd\":\"unmeasured\",\"input_tokens\":120,\"output_tokens\":30,"
                        + "\"reasoning\":\"unmeasured\",\"tool_uses\":\"unmeasured\"}", mapped.usage(),
                        "the usage is read through the pointers"));
    }

    @Test
    @DisplayName("an unknown stop reason is other and an absent one is null")
    void stopReason() {
        assertAll(
                () -> assertEquals(ActivityEntry.StopReason.OTHER,
                        ActivityEventMapper.stopReason("pause_turn"), "an unknown stop reason maps to other"),
                () -> assertNull(mapper().map("{\"type\":\"result\"}").orElseThrow().stopReason(),
                        "an absent stop reason stays null"),
                () -> assertEquals(ActivityEntry.StopReason.REFUSAL,
                        ActivityEventMapper.stopReason("refusal"), "a refusal stop reason is mapped"));
    }

    @Test
    @DisplayName("a line that matches no kind, is malformed, or lacks a field is counted, not shown")
    void unmapped() {
        var mapper = mapper();

        assertAll(
                () -> assertTrue(mapper.map("{\"type\":\"unknown\"}").isEmpty(),
                        "an unknown kind maps no entry"),
                () -> assertTrue(mapper.map("not json").isEmpty(), "a malformed line maps no entry"),
                () -> assertTrue(mapper.map("{\"type\":\"tool_use\",\"input\":{}}").isEmpty(),
                        "a tool call without a name maps no entry"),
                () -> assertTrue(mapper.map("{\"type\":\"tool_result\",\"size\":\"big\"}").isEmpty(),
                        "a tool result with a bad size maps no entry"),
                () -> assertTrue(mapper.map("").isEmpty(), "an empty line maps no entry"),
                () -> assertTrue(mapper.map(null).isEmpty(), "a null line maps no entry"));
    }

    @Test
    @DisplayName("a JSON pointer resolves escapes and array indices")
    void pointerResolution() {
        var root = JsonDocument.parse("""
                {"a/b":{"c~d":[10,20]}}
                """.getBytes(StandardCharsets.UTF_8), "line");

        assertAll(
                () -> assertEquals(10, ActivityEventMapper.resolve(root, "/a~1b/c~0d/0").orElseThrow()
                        .integerValue().orElse(-1), "the pointer resolves the escaped first element"),
                () -> assertEquals(20, ActivityEventMapper.resolve(root, "/a~1b/c~0d/1").orElseThrow()
                        .integerValue().orElse(-1), "the pointer resolves the escaped second element"),
                () -> assertTrue(ActivityEventMapper.resolve(root, "/a~1b/c~0d/2").isEmpty(),
                        "an index past the array end resolves to nothing"),
                () -> assertTrue(ActivityEventMapper.resolve(root, "a/b").isEmpty(),
                        "a pointer without a leading slash resolves nothing"));
    }
}
