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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageEvent.Sender;

/**
 * The message event's constructor holds the schema's event coupling: a member of one event is refused on another, and
 * the record answers which event begins and which closes a message.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Message event")
class MessageEventTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    private static MessageEvent.MessageEventBuilder event(Event event) {
        return MessageEvent.builder().formatVersion(1).event(event).messageId("msg-0001").at(AT);
    }

    @Test
    @DisplayName("a member of one event is refused on another")
    void refusesTheMembersOfTheOtherEvents() {
        assertAll("the event coupling",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> event(Event.CLAIMED).by("epic-one").kind(Kind.ADVISORY).build(),
                        "a claimed event refuses a kind"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> event(Event.MESSAGE).by("epic-one").build(),
                        "a message event refuses a by"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> event(Event.CLAIMED).by("epic-one").outcome("done").build(),
                        "a claimed event refuses an outcome"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> event(Event.PROCESSED).by("epic-one").note("a correction").build(),
                        "a processed event refuses a note"));
    }

    @Test
    @DisplayName("a summary, a body and a note are refused above their bound")
    void refusesTheBounds() {
        assertAll("the bounds",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> event(Event.MESSAGE).summary("x".repeat(201)).build(),
                        "a summary above 200 characters is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> event(Event.MESSAGE).body("x".repeat(16385)).build(),
                        "a body above 16384 characters is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> event(Event.ANNOTATION).note("x".repeat(2001)).build(),
                        "a note above 2000 characters is refused"));
    }

    @Test
    @DisplayName("the message id and the sender id keep their grammars")
    void refusesTheIdentities() {
        assertAll("the identities",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> MessageEvent.builder().formatVersion(1).event(Event.MESSAGE).messageId("msg-1").at(AT)
                                .build(), "a message id needs four digits"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Sender(Scope.PLAN, "Plan One"), "a sender id keeps the identifier grammar"));
    }

    @Test
    @DisplayName("the record answers which event begins and which closes a message")
    void answersTheEventRoles() {
        assertAll("the event roles",
                () -> assertTrue(event(Event.MESSAGE).build().beginsMessage(), "the message event begins a message"),
                () -> assertFalse(event(Event.CLAIMED).build().beginsMessage(), "a claim begins no message"),
                () -> assertTrue(event(Event.PROCESSED).build().closesInbox(), "processed closes the inbox fold"),
                () -> assertFalse(event(Event.CLAIMED).build().closesInbox(), "a claim closes no inbox fold"),
                () -> assertTrue(event(Event.CONSUMED).build().closesMailbox(), "consumed closes the mailbox fold"));
    }
}
