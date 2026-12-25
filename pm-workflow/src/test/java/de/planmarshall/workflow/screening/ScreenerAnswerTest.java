/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.screening.ScreenerAnswer.ItemVerdict;
import de.planmarshall.workflow.screening.ScreenerAnswer.Lost;
import de.planmarshall.workflow.screening.ScreenerAnswer.Returned;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Span;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Verdict;

/** The screener's input and output documents. The JSON is the contract: {@code batch-v1}, {@code screen-verdict-v1}. */
@DisplayName("Documents of the screener")
class ScreenerAnswerTest {

    private static final String SHA = "0".repeat(64);

    private static SourceBatch.Item item(int number, String text) {
        return SourceBatch.Item.builder().itemId("file-" + number).kind("issue").source("github.com")
                .fields(Map.of("file", "issue.md")).text(text).sha256(SHA).build();
    }

    @Test
    @DisplayName("reads a valid verdict document with its spans")
    void readsVerdicts() {
        var answer = ScreenerAnswer.read("""
                {"items":[{"item_id":"file-1","verdict":"clean","spans":[]},
                {"item_id":"file-2","verdict":"suspicious","spans":[{"start":3,"end":9,"reason":"override"}]}]}""");

        assertEquals(new Returned(List.of(new ItemVerdict("file-1", Verdict.CLEAN, List.of()),
                        new ItemVerdict("file-2", Verdict.SUSPICIOUS, List.of(new Span(3, 9, "override"))))), answer,
                "both verdicts should be read");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"", "clean", "[]", "{}", "{\"items\":{}}", "{\"items\":[]} {}", "{\"items\":[],\"SECRET\":1}",
            "{\"items\":[{\"item_id\":\"a\",\"verdict\":\"clean\"}]}",
            "{\"items\":[{\"item_id\":\"a\",\"verdict\":\"SECRET\",\"spans\":[]}]}",
            "{\"items\":[{\"item_id\":\"SECRET one\",\"verdict\":\"clean\",\"spans\":[]}]}",
            "{\"items\":[{\"item_id\":\"a\",\"verdict\":\"clean\",\"spans\":[{\"start\":-1,\"end\":2,\"reason\":\"x\"}]}]}",
            "{\"items\":[{\"item_id\":\"a\",\"verdict\":\"clean\",\"spans\":[{\"start\":1,\"end\":2}]}]}",
            "{\"items\":[{\"item_id\":\"a\",\"verdict\":\"clean\",\"spans\":[], SECRET"})
    @DisplayName("loses an output that does not validate, without repeating what the output says")
    void invalidOutput(String document) {
        var lost = assertInstanceOf(Lost.class, ScreenerAnswer.read(document), "the output should be no verdict");

        assertAll("an invalid output",
                () -> assertEquals("invalid_output", lost.cause(), "the cause should be named"),
                () -> assertFalse(String.valueOf(lost.detail()).contains("SECRET"), "the output is not repeated"));
    }

    @Test
    @DisplayName("bounds the reason of a span at 200 characters")
    void reasonBound() {
        var document = "{\"items\":[{\"item_id\":\"a\",\"verdict\":\"suspicious\",\"spans\":"
                + "[{\"start\":0,\"end\":1,\"reason\":\"%s\"}]}]}";

        assertAll("the bound",
                () -> assertInstanceOf(Returned.class, ScreenerAnswer.read(document.formatted("r".repeat(200))),
                        "200 characters should be read"),
                () -> assertInstanceOf(Lost.class, ScreenerAnswer.read(document.formatted("r".repeat(201))),
                        "201 characters should be refused"));
    }

    @Test
    @DisplayName("takes a cause as a code only")
    void causeIsACode() {
        assertThrows(IllegalArgumentException.class, () -> new Lost("Timed out!", null),
                "a free text should be refused as a cause");
    }

    @Test
    @DisplayName("writes a batch as batch-v1")
    void writesTheBatch() {
        assertEquals("{\"batch_id\":\"BT-7\",\"items\":[{\"item_id\":\"file-1\",\"kind\":\"issue\","
                + "\"source\":\"github.com\",\"fields\":{\"file\":\"issue.md\"},\"text\":\"a\\nb\",\"sha256\":\""
                + SHA + "\"}]}", new SourceBatch("BT-7", List.of(item(1, "a\nb"))).json(),
                "the document should have the fields of the schema");
    }

    @Test
    @DisplayName("splits a batch above the bound in item order, an oversized text being a part of its own")
    void splits() {
        var half = "x".repeat(SourceBatch.SPLIT_BOUND_BYTES / 2);
        var batch = new SourceBatch("BT-1", List.of(item(1, half), item(2, half), item(3, "y"),
                item(4, half + half + half), item(5, "z")));

        assertEquals(List.of(List.of("file-1", "file-2"), List.of("file-3"), List.of("file-4"), List.of("file-5")),
                batch.parts().stream().map(part -> part.items().stream().map(SourceBatch.Item::itemId).toList())
                        .toList(), "every item should be in exactly one part");
    }

    @Test
    @DisplayName("refuses a batch without an item")
    void emptyBatch() {
        List<SourceBatch.Item> none = List.of();

        assertThrows(IllegalArgumentException.class, () -> new SourceBatch("BT-1", none),
                "a batch without an item should be refused");
    }
}
