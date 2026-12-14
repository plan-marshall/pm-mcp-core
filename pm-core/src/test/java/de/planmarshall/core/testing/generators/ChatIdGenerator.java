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
import java.util.HexFormat;

import de.planmarshall.core.id.ChatId;

/**
 * Generates a valid {@link ChatId}: the {@code chat-} prefix and 16 lower-case hexadecimal digits drawn from a
 * generated long.
 *
 * @since 0.1
 */
public final class ChatIdGenerator implements TypedGenerator<ChatId> {

    @Override
    public ChatId next() {
        return new ChatId("chat-" + HexFormat.of().toHexDigits(Generators.longs().next()));
    }

    @Override
    public Class<ChatId> getType() {
        return ChatId.class;
    }
}
