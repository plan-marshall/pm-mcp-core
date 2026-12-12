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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The ledger identity allocation is one above the highest number ever written, taken from the raw text of every complete
 * line — a line the codec cannot read still holds its number — and refuses a number too large for the next identity
 * rather than wrapping it.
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
    @DisplayName("a number too large for the next identity is refused, not wrapped")
    void overflowIsRefused() {
        append("{\"message_id\":\"msg-99999999999999999999\"}");

        var refusal = assertThrows(IllegalStateException.class, () -> EpicLedgerIds.nextMessageId(store()),
                "the allocation refuses an unrepresentable id");

        assertTrue(refusal.getMessage().contains("too large"), "the refusal names the oversized id");
    }
}
