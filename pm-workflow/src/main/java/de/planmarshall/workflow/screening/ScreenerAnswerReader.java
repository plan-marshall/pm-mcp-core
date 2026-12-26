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

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;


import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.StrictJson;
import de.planmarshall.workflow.screening.ScreenerAnswer.ItemVerdict;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Span;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Verdict;

/** The strict reader of the {@code screen-verdict-v1} document. */
@UtilityClass
class ScreenerAnswerReader {

    private static final String DOCUMENT = "document";
    private static final String FIELD_ITEMS = "items";
    private static final String FIELD_ITEM_ID = "item_id";
    private static final String FIELD_VERDICT = "verdict";
    private static final String FIELD_SPANS = "spans";
    private static final String FIELD_START = "start";
    private static final String FIELD_END = "end";
    private static final String FIELD_REASON = "reason";
    private static final int MAX_REASON = 200;
    private static final Pattern ITEM_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");

    static List<ItemVerdict> document(JsonParser parser) throws IOException {
        var seen = new HashSet<String>();
        List<ItemVerdict> items = List.of();
        StrictJson.requireObject(parser, DOCUMENT);
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = field(parser, seen, FIELD_ITEMS);
            items = StrictJson.array(parser, field, ScreenerAnswerReader::item);
        }
        StrictJson.requireFields(seen, DOCUMENT, FIELD_ITEMS);
        return items;
    }

    private static ItemVerdict item(JsonParser parser, String name) throws IOException {
        var seen = new HashSet<String>();
        var itemId = "";
        Optional<Verdict> verdict = Optional.empty();
        List<Span> spans = List.of();
        StrictJson.requireObject(parser, name);
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = field(parser, seen, FIELD_ITEM_ID, FIELD_VERDICT, FIELD_SPANS);
            switch (field) {
                case FIELD_ITEM_ID -> itemId = StrictJson.string(parser, field);
                case FIELD_VERDICT -> verdict = Verdict.fromWireName(StrictJson.string(parser, field));
                default -> spans = StrictJson.array(parser, field, ScreenerAnswerReader::span);
            }
        }
        StrictJson.requireFields(seen, "item", FIELD_ITEM_ID, FIELD_VERDICT, FIELD_SPANS);
        if (!ITEM_ID.matcher(itemId).matches()) {
            throw StrictJson.unreadable("an item id outside its grammar");
        }
        return new ItemVerdict(itemId,
                verdict.orElseThrow(() -> StrictJson.unreadable("a verdict outside its closed list")), spans);
    }

    private static Span span(JsonParser parser, String name) throws IOException {
        var seen = new HashSet<String>();
        var start = -1L;
        var end = -1L;
        var reason = "";
        StrictJson.requireObject(parser, name);
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = field(parser, seen, FIELD_START, FIELD_END, FIELD_REASON);
            switch (field) {
                case FIELD_START -> start = StrictJson.integer(parser, field);
                case FIELD_END -> end = StrictJson.integer(parser, field);
                default -> reason = StrictJson.string(parser, field);
            }
        }
        StrictJson.requireFields(seen, "span", FIELD_START, FIELD_END, FIELD_REASON);
        if (start < 0 || end < 0 || reason.codePointCount(0, reason.length()) > MAX_REASON) {
            throw StrictJson.unreadable("a span outside its bounds");
        }
        return new Span(start, end, reason);
    }

    /** The next field, refused without its name where it is undeclared: the name is the screener's text. */
    private static String field(JsonParser parser, HashSet<String> seen, String... declared) throws IOException {
        if (!List.of(declared).contains(parser.currentName())) {
            throw StrictJson.unreadable("an undeclared field");
        }
        return StrictJson.nextField(parser, seen);
    }
}
