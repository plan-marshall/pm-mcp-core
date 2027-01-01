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
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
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
@EnableTestLogger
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

    private static final String BLOCKS = """
            {
              "kind_pointer": "/type",
              "blocks": { "pointer": "/message/content", "kind_pointer": "/type" },
              "kinds": {
                "text": { "match": ["text"], "text": "/text" },
                "tool_call": { "match": ["tool_use"], "tool": "/name", "target": ["/input/path"], "call_id": "/id" },
                "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": "/failed", "call_id": "/id" },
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

    private static ActivityEventMapper blockMapper() {
        var mapping = ActivityEventMapping.of(
                JsonDocument.parse(BLOCKS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        return new ActivityEventMapper(mapping, USAGE);
    }

    private static ActivityEventMapper.Mapped only(List<ActivityEventMapper.Mapped> mapped) {
        assertEquals(1, mapped.size(), "the line maps exactly one entry");
        return mapped.getFirst();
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
        var mapped = only(mapper().map("{\"type\":\"assistant\",\"message\":{\"content\":\"" + longText + "\"}}"));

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
                () -> assertFalse(mapper().map(toolLine).isEmpty(), "the control line is a mapped tool call"),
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
                () -> assertEquals(List.of(path), mapper().changedPaths(line), "the observation takes it as written"),
                () -> assertEquals("conf/password=" + SecretRedactor.REDACTED, only(mapper().map(line)).path(),
                        "the mapped entry holds it masked"),
                () -> assertTrue(mapper().changedPaths(toolLine).isEmpty(), "a tool call has no path"),
                () -> assertTrue(mapper().changedPaths("no JSON").isEmpty(), "an unmapped line has no path"));
    }

    @Test
    @DisplayName("a short text line is not marked truncated")
    void shortText() {
        var mapped = only(mapper().map("{\"type\":\"assistant\",\"message\":{\"content\":\"" + shortText + "\"}}"));

        assertAll(
                () -> assertFalse(mapped.truncated(), "a short text is not marked truncated"),
                () -> assertEquals(shortText, mapped.text(), "the short text is kept whole"));
    }

    @Test
    @DisplayName("a tool call keeps the tool's name and the first target, never the arguments")
    void toolCall() {
        var mapped = only(mapper().map("""
                {"type":"tool_use","name":"%s","input":{"file_path":"%s","pattern":"%s"}}
                """.formatted(toolName, filePath, argumentValue)));

        assertAll(
                () -> assertEquals(ActivityEntry.Kind.TOOL_CALL, mapped.kind(), "the mapped kind is a tool call"),
                () -> assertEquals(toolName, mapped.tool().name(), "the tool keeps its name"),
                () -> assertEquals(filePath, mapped.tool().target(), "the tool keeps the first target path"));
    }

    @Test
    @DisplayName("a tool call falls back to the next target pointer")
    void toolCallFallsBack() {
        var mapped = only(mapper().map("{\"type\":\"tool_use\",\"name\":\"bash\",\"input\":{\"command\":\""
                + command + "\"}}"));

        assertEquals(command, mapped.tool().target(), "the tool falls back to the command target");
    }

    @Test
    @DisplayName("a tool result keeps the size and the failure, never the content")
    void toolResult() {
        var mapped = only(mapper().map("{\"type\":\"tool_result\",\"size\":" + resultSize
                + ",\"failed\":true,\"content\":\"secret\"}"));

        assertAll(
                () -> assertEquals(ActivityEntry.Kind.TOOL_RESULT, mapped.kind(),
                        "the mapped kind is a tool result"),
                () -> assertEquals(resultSize, mapped.result().bytes(), "the result keeps the reported size"),
                () -> assertTrue(mapped.result().failed(), "the failed result is marked failed"),
                () -> assertFalse(String.valueOf(mapped).contains("secret"),
                        "the content stands in no entry"));
    }

    @Test
    @DisplayName("a tool result measures text, array and object content where the size pointer names the content")
    void toolResultMeasuresContent() {
        var contentEvents = EVENTS.replace("\"size\": \"/size\"", "\"size\": \"/content\"");
        var mapper = new ActivityEventMapper(ActivityEventMapping.of(JsonDocument.parse(
                contentEvents.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow(), USAGE);
        // UTF-8 and canonical JSON forms are the wire contract this measurement follows.
        var text = Generators.letterStrings(4, 12).next() + "ä";
        var arrayLine = "{\"type\":\"tool_result\",\"content\":[1,\"x\"],\"failed\":false}";
        var objectLine = "{\"type\":\"tool_result\",\"content\":{\"b\":2,\"a\":\"ü\"},\"failed\":true}";

        var textEntry = only(mapper.map("{\"type\":\"tool_result\",\"content\":\"" + text + "\",\"failed\":false}"));
        var arrayEntry = only(mapper.map(arrayLine));
        var objectEntry = only(mapper.map(objectLine));

        assertAll("the size measured from the content",
                () -> assertEquals(text.getBytes(StandardCharsets.UTF_8).length, textEntry.result().bytes(),
                        "a text counts its UTF-8 form"),
                () -> assertFalse(String.valueOf(textEntry).contains(text), "the text content is not kept"),
                () -> assertEquals("[1,\"x\"]".length(), arrayEntry.result().bytes(), "an array counts its JSON form"),
                () -> assertFalse(arrayEntry.result().failed(), "the array result did not fail"),
                () -> assertEquals("{\"a\":\"ü\",\"b\":2}".getBytes(StandardCharsets.UTF_8).length,
                        objectEntry.result().bytes(), "an object counts its canonical JSON form"),
                () -> assertTrue(objectEntry.result().failed(), "the object result failed"),
                () -> assertFalse(String.valueOf(objectEntry).contains("ü"), "the object content is not kept"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, ActivityEventMapper.class));
    }

    @Test
    @DisplayName("a recorded user line with two results gives two entries with the length of their contents")
    void recordedUserLineWithTwoResults() {
        var blocksWithContent = BLOCKS.replace("\"size\": \"/size\"", "\"size\": \"/content\"")
                .replace("\"is_error\": \"/failed\"", "\"is_error\": \"/is_error\"")
                .replace("\"call_id\": \"/id\"", "\"call_id\": \"/tool_use_id\"");
        var mapper = new ActivityEventMapper(ActivityEventMapping.of(JsonDocument.parse(
                blocksWithContent.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow(), USAGE);
        var firstContent = Generators.letterStrings(4, 12).next();
        var secondContent = Generators.letterStrings(4, 12).next();
        // The shape of a real claude user message: type, tool_use_id, content, is_error.
        var user = """
                {"type":"user","message":{"role":"user","content":[
                  {"type":"tool_result","tool_use_id":"toolu_1","content":"%s","is_error":false},
                  {"type":"tool_result","tool_use_id":"toolu_2","content":"%s","is_error":true}
                ]}}
                """.formatted(firstContent, secondContent);

        var entries = mapper.map(user);

        assertAll("a recorded user line with two results",
                () -> assertEquals(2, entries.size(), "the user line gives two results"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_RESULT, ActivityEntry.Kind.TOOL_RESULT),
                        entries.stream().map(ActivityEventMapper.Mapped::kind).toList(),
                        "both entries are tool results"),
                () -> assertEquals(List.of(firstContent.length(), secondContent.length()),
                        entries.stream().map(entry -> entry.result().bytes()).toList(),
                        "each result measures the length of its content"),
                () -> assertEquals(List.of("toolu_1", "toolu_2"),
                        entries.stream().map(ActivityEventMapper.Mapped::callId).toList(),
                        "each result keeps the id of its call"),
                () -> assertFalse(entries.getFirst().result().failed(), "the first result did not fail"),
                () -> assertTrue(entries.get(1).result().failed(), "the second result failed"),
                () -> assertFalse(String.valueOf(entries).contains(firstContent),
                        "the first content stands in no entry"),
                () -> assertFalse(String.valueOf(entries).contains(secondContent),
                        "the second content stands in no entry"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, ActivityEventMapper.class));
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
                () -> assertEquals(callId, only(mapper.map(call.formatted(callId))).callId(),
                        "the call keeps the harness's id"),
                () -> assertEquals(callId, only(mapper.map(result)).callId(),
                        "the result keeps the id of its call"),
                () -> assertNull(only(mapper().map(call.formatted(callId))).callId(),
                        "a profile without the pointer gives no id"),
                () -> assertNull(only(mapper.map(call.formatted(""))).callId(),
                        "an empty id leaves the entry without one"),
                () -> assertEquals(supplementary, only(mapper.map(call.formatted(supplementary))).callId(),
                        "a supplementary character counts once"),
                () -> assertNull(only(mapper.map(call.formatted(tooLong))).callId(),
                        "an id above the bound is left out, not cut"),
                () -> assertNull(only(mapper.map(call.formatted(callId).replace("\"id\"", "\"other\""))).callId(),
                        "a line without the id is still mapped"));
    }

    @Test
    @DisplayName("a file change keeps the path")
    void fileChanged() {
        var mapped = only(mapper().map("{\"type\":\"file\",\"path\":\"" + filePath + "\"}"));

        assertEquals(filePath, mapped.path(), "the file change keeps its path");
    }

    @Test
    @DisplayName("a turn maps its stop reason and reads its usage through the pointers")
    void turn() {
        var mapped = only(mapper().map("""
                {"type":"result","stop_reason":"max_tokens",
                 "usage":{"input_tokens":120,"output_tokens":30,"cache_read_input_tokens":7,"cost":99}}
                """));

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
                () -> assertNull(only(mapper().map("{\"type\":\"result\"}")).stopReason(),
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
                () -> assertTrue(mapper.map("{\"type\":\"tool_result\",\"size\":true}").isEmpty(),
                        "a tool result with a bad size maps no entry"),
                () -> assertTrue(mapper.map("").isEmpty(), "an empty line maps no entry"),
                () -> assertTrue(mapper.map(null).isEmpty(), "a null line maps no entry"));
    }

    @Test
    @DisplayName("a blocks array gives one entry per element in the order of the array")
    void blocksArray() {
        var line = """
                {"usage":{"input_tokens":5,"output_tokens":2},"stop_reason":"end_turn",
                 "message":{"model":"acme-model","content":[
                   {"type":"text","text":"%s"},
                   {"type":"tool_use","id":"c1","name":"%s","input":{"path":"%s"}},
                   {"type":"tool_result","id":"c1","size":%d,"failed":true},
                   {"type":"file","path":"%s"},
                   {"type":"result"}]}}
                """.formatted(shortText, toolName, filePath, resultSize, filePath);

        var mapped = blockMapper().map(line);

        assertAll("the entries of the blocks array",
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL,
                                ActivityEntry.Kind.TOOL_RESULT, ActivityEntry.Kind.FILE_CHANGED,
                                ActivityEntry.Kind.TURN), mapped.stream()
                                .map(ActivityEventMapper.Mapped::kind).toList(),
                        "the entries follow the order of the blocks"),
                () -> assertEquals(shortText, mapped.getFirst().text(), "the text block is read in its element"),
                () -> assertEquals(toolName, mapped.get(1).tool().name(), "the tool block is read in its element"),
                () -> assertEquals(filePath, mapped.get(1).tool().target(), "the tool target is in its element"),
                () -> assertEquals("c1", mapped.get(1).callId(), "the call id is read in its element"),
                () -> assertEquals(resultSize, mapped.get(2).result().bytes(), "the result is read in its element"),
                () -> assertTrue(mapped.get(2).result().failed(), "the result failure is read in its element"),
                () -> assertEquals(filePath, mapped.get(3).path(), "the file path is read in its element"),
                () -> assertEquals(ActivityEntry.StopReason.END_TURN, mapped.get(4).stopReason(),
                        "the stop reason stays a pointer into the line"),
                () -> assertTrue(mapped.get(4).usage().contains("\"input_tokens\":5"),
                        "the usage stays a pointer into the line"));
    }

    @Test
    @DisplayName("an assistant line gives its text and two calls, a user line two results paired by call id")
    void assistantAndUserLinesGiveSeveralEntriesWithCallIds() {
        var firstCall = Generators.letterStrings(3, 10).next();
        var secondCall = Generators.letterStrings(3, 10).next();
        var assistant = """
                {"message":{"content":[
                  {"type":"text","text":"%s"},
                  {"type":"tool_use","id":"%s","name":"%s","input":{"path":"%s"}},
                  {"type":"tool_use","id":"%s","name":"%s","input":{"path":"%s"}}
                ]}}
                """.formatted(shortText, firstCall, toolName, filePath, secondCall, command, argumentValue);
        var user = """
                {"message":{"content":[
                  {"type":"tool_result","id":"%s","size":%d,"failed":false},
                  {"type":"tool_result","id":"%s","size":%d,"failed":true}
                ]}}
                """.formatted(firstCall, resultSize, secondCall, resultSize + 1);
        var mapper = blockMapper();

        var assistantEntries = mapper.map(assistant);
        var userEntries = mapper.map(user);

        assertAll("the entries of the assistant and user lines",
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL,
                                ActivityEntry.Kind.TOOL_CALL),
                        assistantEntries.stream().map(ActivityEventMapper.Mapped::kind).toList(),
                        "the assistant line gives text and two calls in order"),
                () -> assertEquals(shortText, assistantEntries.getFirst().text(), "the text block is read"),
                () -> assertEquals(List.of(firstCall, secondCall),
                        assistantEntries.stream().skip(1).map(ActivityEventMapper.Mapped::callId).toList(),
                        "each call keeps its own call id"),
                () -> assertEquals(List.of(filePath, argumentValue),
                        assistantEntries.stream().skip(1).map(mapped -> mapped.tool().target()).toList(),
                        "each call reads its target in its element"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_RESULT, ActivityEntry.Kind.TOOL_RESULT),
                        userEntries.stream().map(ActivityEventMapper.Mapped::kind).toList(),
                        "the user line gives two results"),
                () -> assertEquals(List.of(firstCall, secondCall),
                        userEntries.stream().map(ActivityEventMapper.Mapped::callId).toList(),
                        "each result keeps the call id of its element"),
                () -> assertEquals(List.of(resultSize, resultSize + 1),
                        userEntries.stream().map(mapped -> mapped.result().bytes()).toList(),
                        "each result keeps its size"),
                () -> assertFalse(userEntries.getFirst().result().failed(), "the first result did not fail"),
                () -> assertTrue(userEntries.get(1).result().failed(), "the second result failed"));
    }

    @Test
    @DisplayName("a line without the blocks array is read through the line's own kind pointer")
    void lineWithoutArrayIsReadAsToday() {
        var line = "{\"type\":\"text\",\"text\":\"" + shortText + "\",\"message\":{\"content\":\"" + shortText + "\"}}";

        var mapped = only(blockMapper().map(line));

        assertAll(
                () -> assertEquals(ActivityEntry.Kind.TEXT, mapped.kind(), "the line is mapped as a whole"),
                () -> assertEquals(shortText, mapped.text(), "the line's own text pointer is read"));
    }

    @Test
    @DisplayName("a shared kind value gives one entry per kind, and a kind with no value gives none")
    void sharedKindValue() {
        var mapping = ActivityEventMapping.of(JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "kinds": {
                    "text": { "match": ["shared"], "text": "/text" },
                    "tool_call": { "match": ["shared"], "tool": "/name", "target": [] },
                    "tool_result": { "match": ["shared"], "size": "/size", "is_error": null },
                    "file_changed": { "match": ["shared"], "path": "/path" },
                    "turn": { "match": ["shared"], "stop_reason": null }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        var mapper = new ActivityEventMapper(mapping, USAGE);
        var complete = "{\"type\":\"shared\",\"text\":\"" + shortText + "\",\"name\":\"" + toolName
                + "\",\"size\":" + resultSize + ",\"path\":\"" + filePath + "\"}";
        var missingSome = "{\"type\":\"shared\",\"text\":\"" + shortText + "\",\"size\":" + resultSize + "}";

        assertAll("a value matched by several kinds",
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL,
                                ActivityEntry.Kind.TOOL_RESULT, ActivityEntry.Kind.FILE_CHANGED,
                                ActivityEntry.Kind.TURN),
                        mapper.map(complete).stream().map(ActivityEventMapper.Mapped::kind).toList(),
                        "the line gives one entry per kind in the closed order"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_RESULT,
                                ActivityEntry.Kind.TURN),
                        mapper.map(missingSome).stream().map(ActivityEventMapper.Mapped::kind).toList(),
                        "a kind whose required pointer gives nothing gives no entry"));
    }

    @Test
    @DisplayName("a blocks line still gives its line-level turn once behind its elements")
    void blocksLineGivesItsLineLevelTurnOnce() {
        var mapping = ActivityEventMapping.of(JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "blocks": { "pointer": "/message/content", "kind_pointer": "/type" },
                  "kinds": {
                    "text": { "match": ["text"], "text": "/text" },
                    "tool_call": { "match": ["tool_use"], "tool": "/name", "target": ["/input/path"] },
                    "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": null },
                    "file_changed": { "match": ["file"], "path": "/path" },
                    "turn": { "match": ["assistant", "result"], "stop_reason": "/stop_reason" }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        var mapper = new ActivityEventMapper(mapping, USAGE);
        var line = """
                {"type":"assistant","stop_reason":"tool_use","usage":{"input_tokens":5,"output_tokens":2},
                 "message":{"content":[
                   {"type":"text","text":"%s"},
                   {"type":"tool_use","name":"%s","input":{"path":"%s"}},
                   {"type":"tool_use","name":"%s","input":{"path":"%s"}}]}}
                """.formatted(shortText, toolName, filePath, command, argumentValue);
        var mapped = mapper.map(line);
        var blockTurn = mapper.map("{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"result\"}]}}");

        assertAll("the line turn behind the block entries",
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL,
                                ActivityEntry.Kind.TOOL_CALL, ActivityEntry.Kind.TURN),
                        mapped.stream().map(ActivityEventMapper.Mapped::kind).toList(),
                        "the line turn stands behind the block entries"),
                () -> assertEquals(ActivityEntry.StopReason.TOOL_USE, mapped.getLast().stopReason(),
                        "the line turn keeps the line stop reason"),
                () -> assertTrue(mapped.getLast().usage().contains("\"input_tokens\":5"),
                        "the line turn keeps the line usage"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TURN),
                        blockTurn.stream().map(ActivityEventMapper.Mapped::kind).toList(),
                        "a turn from a block is not doubled by the line"));
    }

    @Test
    @DisplayName("a block turn releases the slot reserved for the line turn")
    void blockTurnReleasesTheReservedSlot() {
        var mapping = ActivityEventMapping.of(JsonDocument.parse("""
                {
                  "kind_pointer": "/type",
                  "blocks": { "pointer": "/message/content", "kind_pointer": "/type" },
                  "kinds": {
                    "text": { "match": ["text"], "text": "/text" },
                    "tool_call": { "match": ["tool_use"], "tool": "/name", "target": [] },
                    "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": null },
                    "file_changed": { "match": ["file"], "path": "/path" },
                    "turn": { "match": ["assistant", "result"], "stop_reason": null }
                  }
                }
                """.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        var mapper = new ActivityEventMapper(mapping, USAGE);
        var line = new StringBuilder("{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"result\"}");
        for (var index = 0; index < ActivityEventMapper.MAX_ENTRIES_PER_LINE - 1; index++) {
            line.append(",{\"type\":\"text\",\"text\":\"x\"}");
        }
        line.append("]}}");

        var mapped = mapper.map(line.toString());

        assertAll("the released slot of a block turn",
                () -> assertEquals(ActivityEventMapper.MAX_ENTRIES_PER_LINE, mapped.size(),
                        "the block turn frees the reserved entry slot"),
                () -> assertEquals(ActivityEntry.Kind.TURN, mapped.getFirst().kind(),
                        "the block turn stays the first entry"),
                () -> assertEquals(ActivityEntry.Kind.TEXT, mapped.getLast().kind(),
                        "the last text entry is admitted"));
    }

    @Test
    @DisplayName("the whole text joins the texts of the blocks in order")
    void wholeTextJoinsBlocks() {
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + shortText
                + "\"},{\"type\":\"tool_use\",\"name\":\"" + toolName
                + "\",\"input\":{}},{\"type\":\"text\",\"text\":\"" + command + "\"}]}}";
        var toolOnly = "{\"message\":{\"content\":[{\"type\":\"tool_use\",\"name\":\"" + toolName
                + "\",\"input\":{}}]}}";

        assertAll("the joined text of the blocks",
                () -> assertEquals(Optional.of(shortText + "\n" + command), blockMapper().wholeText(line),
                        "the texts of the blocks are joined in order, kept apart"),
                () -> assertEquals(Optional.empty(), blockMapper().wholeText(toolOnly),
                        "a line of no text block has no text"));
    }

    @Test
    @DisplayName("a label at the start of the second block is not glued to the end of the first, and is masked")
    void blocksApartKeepALabelAtTheBlockStart() {
        var secret = Generators.letterStrings(12, 20).next();
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"done\"},"
                + "{\"type\":\"text\",\"text\":\"password=" + secret + "\"}]}}";
        var whole = blockMapper().wholeText(line).orElseThrow();
        var masked = SecretRedactor.redactText(whole).orElseThrow();

        assertAll("the blocks of the whole text",
                () -> assertEquals("done\npassword=" + secret, whole, "a line end keeps the blocks apart"),
                () -> assertEquals("done\npassword=" + SecretRedactor.REDACTED, masked,
                        "the label at the start of the second block is masked"));
    }

    @Test
    @DisplayName("the blocks kept apart are masked in the entries and in the text fed to the reply")
    void blocksApartAreMaskedInEntriesAndReply() {
        var secret = Generators.letterStrings(12, 20).next();
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"done\"},"
                + "{\"type\":\"text\",\"text\":\"password=" + secret + "\"}]}}";
        var mapper = blockMapper();

        var mapped = mapper.map(line);
        var reply = mapper.replyText(line, false);

        assertAll("the blocks kept apart",
                () -> assertEquals("password=" + SecretRedactor.REDACTED, mapped.get(1).text(),
                        "the label at the start of the second block masks its value in the entry"),
                () -> assertEquals(Optional.of("done\npassword=" + SecretRedactor.REDACTED), reply,
                        "the reply text keeps the line end and masks the value"));
    }

    @Test
    @DisplayName("a credential split across two blocks is masked before the reply line end is added")
    void splitCredentialInBlocksIsMaskedInTheReply() {
        var secret = Generators.letterStrings(12, 20).next();
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"pass\"},"
                + "{\"type\":\"text\",\"text\":\"word=" + secret + "\"}]}}";
        var mapper = blockMapper();

        var mapped = mapper.map(line);
        var reply = mapper.replyText(line, false);

        assertAll("a credential split across the blocks of a line",
                () -> assertEquals("pass", mapped.get(0).text(), "the first block keeps its text"),
                () -> assertEquals("word=" + SecretRedactor.REDACTED, mapped.get(1).text(),
                        "the split value is masked in its block"),
                () -> assertEquals(Optional.of("pass\nword=" + SecretRedactor.REDACTED), reply,
                        "the reply text masks the split value before adding the line end"),
                () -> assertFalse(reply.orElseThrow().contains(secret), "the reply text carries no secret"));
    }

    @Test
    @DisplayName("the key-block text of a split marker is read without the block line end")
    void keyBlockTextReadsASplitMarker() {
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"-----BEGIN PRIVATE \"},"
                + "{\"type\":\"text\",\"text\":\"KEY----- body\"}]}}";
        var keyBlockText = blockMapper().keyBlockText(line);

        assertAll("the separator-free key-block text",
                () -> assertEquals(Optional.of("-----BEGIN PRIVATE KEY----- body"), keyBlockText,
                        "the blocks are joined without a separator"),
                () -> assertTrue(SecretRedactor.leavesKeyBlockOpen(keyBlockText.orElseThrow(), false),
                        "the split begin marker opens the block"));
    }

    @Test
    @DisplayName("a key block marker split across two text blocks still masks its body (the PEM markers: contract)")
    void keyBlockMarkerSplitAcrossTextBlocks() {
        var body = Generators.letterStrings(12, 30).next();
        var after = Generators.letterStrings(4, 12).next();
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"-----BEGIN PRIVATE \"},"
                + "{\"type\":\"text\",\"text\":\"KEY----- " + body + " -----END PRIVATE KEY----- " + after
                + "\"}]}}";
        var mapper = blockMapper();

        var mapped = mapper.map(line);

        assertAll("a key block whose begin marker is split across two blocks",
                () -> assertEquals(2, mapped.size(), "the line gives both text entries"),
                () -> assertEquals(SecretRedactor.REDACTED, mapped.getFirst().text(),
                        "the first part of the begin marker is masked"),
                () -> assertFalse(mapped.get(1).text().contains(body),
                        "the body behind the split marker is masked"),
                () -> assertEquals(SecretRedactor.REDACTED + " " + after, mapped.get(1).text(),
                        "the text behind the end marker stays"),
                () -> assertTrue(mapper.wholeText(line).orElseThrow().contains(body),
                        "the reply text stays unmasked"));
    }

    @Test
    @DisplayName("a credential split across two text blocks is masked in both (the secrets: contract)")
    void credentialSplitAcrossTextBlocksIsMasked() {
        var secret = Generators.letterStrings(12, 30).next();
        var after = Generators.letterStrings(4, 12).next();
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"password=\"},"
                + "{\"type\":\"text\",\"text\":\"\\\"" + secret + "\\\" " + after + "\"}]}}";
        var mapper = blockMapper();

        var mapped = mapper.map(line);

        assertAll("a credential assignment split across two blocks",
                () -> assertEquals(2, mapped.size(), "the line gives both text entries"),
                () -> assertFalse(mapped.getFirst().text().contains(secret), "the first block leaks no secret"),
                () -> assertFalse(mapped.get(1).text().contains(secret), "the second block masks the value"),
                () -> assertEquals("\"" + SecretRedactor.REDACTED + "\" " + after, mapped.get(1).text(),
                        "the text behind the secret stays"),
                () -> assertTrue(mapper.wholeText(line).orElseThrow().contains(secret),
                        "the reply text stays unmasked"));
    }

    @Test
    @DisplayName("an escape split across two text blocks is removed inside a key marker (ANSI: contract)")
    void escapeSplitAcrossTextBlocksIsRemovedFromMarker() {
        var body = Generators.letterStrings(12, 30).next();
        var after = Generators.letterStrings(4, 12).next();
        var line = "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"-----BEGIN PRIVATE \\u001b[\"},"
                + "{\"type\":\"text\",\"text\":\"0mKEY----- " + body + " -----END PRIVATE KEY----- " + after
                + "\"}]}}";

        var mapped = blockMapper().map(line);

        assertAll("an escape split across two blocks inside a key marker",
                () -> assertEquals(2, mapped.size(), "the line gives both text entries"),
                () -> assertFalse(String.valueOf(mapped).contains(body), "the key body is masked"),
                () -> assertEquals(SecretRedactor.REDACTED + " " + after, mapped.get(1).text(),
                        "the text behind the end marker stays"));
    }

    @Test
    @DisplayName("the paths of the changed files of a line are read in the order of the line")
    void changedPathsOfBlocks() {
        var other = "src/" + Generators.letterStrings(1, 12).next() + ".java";
        var line = "{\"message\":{\"content\":[{\"type\":\"file\",\"path\":\"" + filePath
                + "\"},{\"type\":\"file\",\"path\":\"" + other + "\"}]}}";

        assertEquals(List.of(filePath, other), blockMapper().changedPaths(line),
                "every changed path is read in the order of the line");
    }

    @Test
    @DisplayName("changed paths come only from the entries the per-line bound admits")
    void changedPathsComeFromAdmittedEntries() {
        var within = new StringBuilder("{\"message\":{\"content\":[");
        for (var index = 0; index < ActivityEventMapper.MAX_ENTRIES_PER_LINE - 1; index++) {
            within.append(index > 0 ? "," : "").append("{\"type\":\"text\",\"text\":\"x\"}");
        }
        within.append(",{\"type\":\"file\",\"path\":\"").append(filePath).append("\"}]}}");
        var beyond = new StringBuilder("{\"message\":{\"content\":[");
        for (var index = 0; index < ActivityEventMapper.MAX_ENTRIES_PER_LINE; index++) {
            beyond.append(index > 0 ? "," : "").append("{\"type\":\"text\",\"text\":\"x\"}");
        }
        beyond.append(",{\"type\":\"file\",\"path\":\"").append(filePath).append("\"}]}}");
        var mapper = blockMapper();
        var withinMapped = mapper.map(within.toString());
        var beyondMapped = mapper.map(beyond.toString());

        assertAll("the changed paths of the admitted entries",
                () -> assertEquals(List.of(filePath), mapper.changedPaths(within.toString()),
                        "a path within the bound is admitted"),
                () -> assertEquals(ActivityEntry.Kind.FILE_CHANGED, withinMapped.getLast().kind(),
                        "the file entry is the last admitted entry"),
                () -> assertEquals(ActivityEventMapper.MAX_ENTRIES_PER_LINE, beyondMapped.size(),
                        "the per-line bound caps the entries"),
                () -> assertTrue(mapper.changedPaths(beyond.toString()).isEmpty(),
                        "a path dropped by the bound is not registered"));
    }

    @Test
    @DisplayName("a line of more blocks than the bound gives at most the bound of entries")
    void lineBound() {
        var blocks = new StringBuilder("{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"x\"}");
        for (var index = 1; index < ActivityEventMapper.MAX_ENTRIES_PER_LINE + 10; index++) {
            blocks.append(",{\"type\":\"text\",\"text\":\"x\"}");
        }
        blocks.append("]}}");

        assertEquals(ActivityEventMapper.MAX_ENTRIES_PER_LINE, blockMapper().map(blocks.toString()).size(),
                "an array of blocks is cut at the compiled bound of a line");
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
