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

import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatOrigin;

/**
 * Generates a valid {@link ChatOrigin}: a generated chat id and a turn id of {@code t-} and four to six digits.
 *
 * @since 0.1
 */
public final class ChatOriginGenerator implements TypedGenerator<ChatOrigin> {

    @Override
    public ChatOrigin next() {
        return new ChatOrigin(new ChatIdGenerator().next(),
                new TurnId("t-%04d".formatted(Generators.integers(0, 999_999).next())));
    }

    @Override
    public Class<ChatOrigin> getType() {
        return ChatOrigin.class;
    }
}
