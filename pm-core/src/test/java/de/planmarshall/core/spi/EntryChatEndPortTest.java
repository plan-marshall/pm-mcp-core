/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.EntryChatEndPort.EndRequest;
import de.planmarshall.core.spi.EntryChatEndPort.EndResult;
import de.planmarshall.core.spi.EntryChatEndPort.Event;
import de.planmarshall.core.store.EntryId;

/**
 * The values of the port that ends a pending entry's open chat before the entry moves or is deleted (PM-WF-24).
 */
@EnableGeneratorController
@DisplayName("The port that ends an entry's chat")
class EntryChatEndPortTest {

    @Test
    @DisplayName("a request names its entry and its event, and refuses a missing one")
    void requestNamesEntryAndEvent() {
        var entryId = EntryId.random();
        var event = Generators.enumValues(Event.class).next();

        var request = new EndRequest(entryId, event);

        assertAll(
                () -> assertEquals(entryId, request.entryId(), "the request should name its entry"),
                () -> assertEquals(event, request.event(), "the request should name its event"),
                () -> assertThrows(NullPointerException.class, () -> new EndRequest(null, event),
                        "a request without an entry should be refused"),
                () -> assertThrows(NullPointerException.class, () -> new EndRequest(entryId, null),
                        "a request without an event should be refused"));
    }

    @Test
    @DisplayName("an ended result counts its chats, and a refusal states its reason")
    void resultsCarryTheirFacts() {
        var chats = Generators.integers(0, 3).next();
        var reason = Generators.letterStrings(5, 40).next();

        assertAll(
                () -> assertEquals(chats, new EndResult.Ended(chats).chats(), "the result should count its chats"),
                () -> assertEquals(reason, new EndResult.Refused(reason).reason(),
                        "the refusal should state its reason"),
                () -> assertThrows(IllegalArgumentException.class, () -> new EndResult.Ended(-1),
                        "a negative number of chats should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new EndResult.Refused(" "),
                        "a blank reason should be refused"),
                () -> assertThrows(NullPointerException.class, () -> new EndResult.Refused(null),
                        "a missing reason should be refused"));
    }
}
