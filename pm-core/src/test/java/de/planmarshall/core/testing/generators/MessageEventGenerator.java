/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.time.Instant;

import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageEvent.Sender;

/**
 * Generates a valid {@code message} {@link MessageEvent} with every optional member set: a generated message id and
 * instant of second precision (the one shape the codec writes), a plan sender, a kind of the closed set, a summary,
 * a body and a raw JSON payload. A test that needs another event or an absent optional member builds it from the
 * record's builder.
 *
 * @since 0.1
 */
public final class MessageEventGenerator implements TypedGenerator<MessageEvent> {

    @Override
    public MessageEvent next() {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        return MessageEvent.builder()
                .formatVersion(MessageEvent.FORMAT_VERSION)
                .event(MessageEvent.Event.MESSAGE)
                .messageId("msg-%04d".formatted(Generators.integers(1, 9_999).next()))
                .at(instant())
                .sender(new Sender(Scope.PLAN, "plan-" + suffix))
                .kind(Generators.enumValues(Kind.class).next())
                .summary("A summary of the message")
                .body("The body of the message")
                .payload("{\"kind_specific\":\"" + suffix + "\"}")
                .build();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    @Override
    public Class<MessageEvent> getType() {
        return MessageEvent.class;
    }
}
