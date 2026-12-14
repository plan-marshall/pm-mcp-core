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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The ledger identity allocation is one above the highest number ever written, taken from the decoded record or the
 * top-level identity member of a refused line — the raw text only for a line that does not parse, so a line the codec
 * cannot read still holds its number when it does not parse, while a parsed object without a top-level id holds none —
 * and refuses a number too large for the next identity rather than wrapping it.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic ledger identities")
class EpicLedgerIdsTest {

    @TempDir
    Path base;

    private LockKey epicLock;
    private Path file;

    @BeforeEach
    void createFile() {
        epicLock = LockKey.epic(base, "project-one", "epic-one");
        file = base.resolve("inbox.jsonl");
    }

    private JsonlStoreFile store() {
        return new JsonlStoreFile(file, epicLock);
    }

    private void append(String line) {
        try {
            Files.write(file, (line + "\n").getBytes(UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("an absent store takes the first identity")
    void firstIdentity() {
        assertAll("the first identities",
                () -> assertEquals("msg-0001", EpicLedgerIds.nextMessageId(store()),
                        "the first message id is one"),
                () -> assertEquals("EI-1", EpicLedgerIds.nextItemId(store()), "the first item id is one"));
    }

    @Test
    @DisplayName("the next identity is one above the highest ever written")
    void aboveTheHighest() {
        append("{\"message_id\":\"msg-0004\",\"item_id\":\"EI-3\"}");
        append("{\"message_id\":\"msg-0002\",\"item_id\":\"EI-9\"}");

        assertAll("the highest identity",
                () -> assertEquals("msg-0005", EpicLedgerIds.nextMessageId(store()),
                        "the message id follows the highest"),
                () -> assertEquals("EI-10", EpicLedgerIds.nextItemId(store()), "the item id follows the highest"));
    }

    @Test
    @DisplayName("a line the codec cannot read still holds its number")
    void unparseableLineCounts() {
        append("{\"message_id\":\"msg-0007\",\"event\":");

        assertEquals("msg-0008", EpicLedgerIds.nextMessageId(store()),
                "the unparseable line's identity counts");
    }

    @Test
    @DisplayName("a line with trailing text after the JSON object is unparseable and holds its number")
    void trailingTextAfterObjectIsUnparseable() {
        append("{\"payload\":{}} \"message_id\":\"msg-0007\"");

        assertEquals("msg-0008", EpicLedgerIds.nextMessageId(store()),
                "the trailing text makes the line fall back to raw text");
    }

    @Test
    @DisplayName("a number too large for the next identity is refused, not wrapped")
    void overflowIsRefused() {
        append("{\"message_id\":\"msg-99999999999999999999\"}");

        var refusal = assertThrows(IllegalStateException.class, () -> EpicLedgerIds.nextMessageId(store()),
                "the allocation refuses an unrepresentable id");

        assertTrue(refusal.getMessage().contains("too large"), "the refusal names the oversized id");
    }

    @Test
    @DisplayName("the largest representable id is refused before one is added")
    void maximumIsRefused() {
        append("{\"message_id\":\"msg-9223372036854775807\"}");

        var refusal = assertThrows(IllegalStateException.class, () -> EpicLedgerIds.nextMessageId(store()),
                "the allocation refuses the largest id");

        assertTrue(refusal.getMessage().contains("exhausted"), "the refusal names the exhausted range");
    }

    @Test
    @DisplayName("a JSON-escaped identity counts as the id it spells")
    void escapedIdentityCounts() {
        append("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-000\\u0031\","
                + "\"at\":\"2026-12-11T09:00:00Z\"}");
        append("{\"format_version\":1,\"item_id\":\"EI-\\u0037\",\"register\":\"findings\"}");

        assertAll("the escaped identities",
                () -> assertEquals("msg-0002", EpicLedgerIds.nextMessageId(store()),
                        "the escaped message id counts"),
                () -> assertEquals("EI-8", EpicLedgerIds.nextItemId(store()), "the escaped item id counts"));
    }

    @Test
    @DisplayName("an identity nested in a payload is no record identity")
    void nestedIdentityIsIgnored() {
        append("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-0001\","
                + "\"at\":\"2026-12-11T09:00:00Z\","
                + "\"payload\":{\"message_id\":\"msg-99999999999999999999\"}}");
        append("{\"format_version\":1,\"event\":\"message\","
                + "\"payload\":{\"message_id\":\"msg-99999999999999999999\"}}");

        assertEquals("msg-0002", EpicLedgerIds.nextMessageId(store()),
                "the payload's nested identity is ignored");
    }

    @Test
    @DisplayName("a parsed line without a top-level id contributes no nested identity to the next allocation")
    void parsedLineWithoutTopLevelIdIgnoresNestedIdentity() {
        append("{\"format_version\":1,\"event\":\"message\","
                + "\"payload\":{\"message_id\":\"msg-99999999999999999999\"}}");

        assertEquals("msg-0001", EpicLedgerIds.nextMessageId(store()),
                "the parsed line holds no identity to allocate above");
    }

    @Test
    @DisplayName("the message id is formatted with the root locale")
    void rootLocaleFormatting() {
        var previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));

            assertEquals("msg-0001", EpicLedgerIds.nextMessageId(store()),
                    "the identity keeps ASCII digits under another locale");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    @DisplayName("a recovered identity outside the grammar is no identity")
    void invalidRecoveredIdentityIsIgnored() {
        append("{\"format_version\":1,\"item_id\":\"EI-\\u0037\",\"register\":\"findings\"}");
        append("{\"message_id\":\"not-an-id\"}");

        assertAll("the invalid identity",
                () -> assertEquals("msg-0001", EpicLedgerIds.nextMessageId(store()),
                        "an invalid recovered identity is ignored"),
                () -> assertEquals("EI-8", EpicLedgerIds.nextItemId(store()),
                        "the fallback still counts the escaped identity"));
    }

    @Test
    @DisplayName("a complete valid record keeps its escaped item id")
    void escapedIdentityOfAValidRecord() {
        append("{\"format_version\":1,\"item_id\":\"EI-\\u0037\",\"register\":\"findings\","
                + "\"statement\":\"A finding\",\"rules\":[],\"origin\":{\"kind\":\"observation\",\"ref\":null},"
                + "\"state\":\"open\",\"trigger\":null,\"promoted_to\":null,"
                + "\"opened_at\":\"2026-12-11T09:00:00Z\",\"updated_at\":\"2026-12-11T09:00:00Z\"}");

        assertEquals("EI-8", EpicLedgerIds.nextItemId(store()),
                "the valid record's decoded escaped id counts");
    }
}
