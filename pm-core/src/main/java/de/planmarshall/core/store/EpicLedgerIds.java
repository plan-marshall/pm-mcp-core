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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.JsonlStoreFile.Line;

/**
 * The store-assigned identities of the epic ledger's append-only records (Store Schemas § Epic Inbox &amp; Plan Mailbox
 * Records, § Findings and Watches Registers; PM-WATCH-STORE-32).
 * <p>
 * The next number is one above the highest ever written in the file, so an identity is never reused. The scan reads
 * every complete line of the store, including the lines no codec can read: the identity is taken from the line's own
 * text with its member's pattern, so a line that is malformed in another member still holds its number. A torn last
 * line is not a record — the next append cuts it off — so it holds no identity. The allocation runs under the lock of
 * the store, before its append.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicLedgerIds {

    /** The pattern of a message id inside a line, whatever else the line says. */
    private static final Pattern MESSAGE_ID = Pattern.compile("\"message_id\"\\s*:\\s*\"msg-([0-9]{4,})\"");

    /** The pattern of a register item id inside a line, whatever else the line says. */
    private static final Pattern ITEM_ID = Pattern.compile("\"item_id\"\\s*:\\s*\"EI-([0-9]+)\"");

    /** The prefix of a message id. */
    public static final String MESSAGE_PREFIX = "msg-";

    /** The prefix of a register item id. */
    public static final String ITEM_PREFIX = "EI-";

    /**
     * @param store a message log
     * @return the next message id, one above the highest ever written in the store
     * @throws IllegalStateException if a line holds a number too large for the next identity
     */
    public static String nextMessageId(JsonlStoreFile store) {
        return MESSAGE_PREFIX + "%04d".formatted(nextNumber(store, MESSAGE_ID));
    }

    /**
     * @param store a register store
     * @return the next item id, one above the highest ever written in the store
     * @throws IllegalStateException if a line holds a number too large for the next identity
     */
    public static String nextItemId(JsonlStoreFile store) {
        return ITEM_PREFIX + nextNumber(store, ITEM_ID);
    }

    private static long nextNumber(JsonlStoreFile store, Pattern pattern) {
        var lines = store.snapshot().lines();
        return highest(lines, pattern) + 1;
    }

    private static long highest(List<Line> lines, Pattern pattern) {
        var highest = 0L;
        for (var line : lines) {
            var text = new String(line.content(), StandardCharsets.UTF_8);
            var matcher = pattern.matcher(text);
            while (matcher.find()) {
                highest = Math.max(highest, number(matcher.group(1)));
            }
        }
        return highest;
    }

    /**
     * Reads the number of an id. A number the log's own grammar allows but a {@code long} cannot hold is refused rather
     * than wrapped: the next identity must stay above every id ever written, and an id beyond the representable range
     * leaves no such identity.
     */
    private static long number(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException _) {
            throw new IllegalStateException("The store holds an id too large to allocate after: " + digits);
        }
    }
}
