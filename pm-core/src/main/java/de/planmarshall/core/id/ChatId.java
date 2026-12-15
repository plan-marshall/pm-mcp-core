/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.id;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The {@code chat_id} of a chat: {@code chat-} and 16 random lower-case hexadecimal digits,
 * {@code ^chat-[0-9a-f]{16}$} (identifiers registry, entry {@code id-chat-id}).
 * <p>
 * The id is minted at {@code chat.open}, is unique across every chat and is never reused. It names the chat's record
 * and is kept with its transcript for as long as its subject keeps it.
 *
 * @param value the id in its one written form
 * @since 0.1
 */
public record ChatId(String value) {

    /** The grammar of the id: the prefix {@code chat-} and 16 lower-case hexadecimal digits. */
    public static final Pattern PATTERN = Pattern.compile("^chat-[0-9a-f]{16}$");

    private static final int DRAWN_BYTES = 8;
    private static final RandomGenerator RANDOM = new SecureRandom();

    /**
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is not {@code chat-} and 16 lower-case hexadecimal digits
     */
    public ChatId {
        Objects.requireNonNull(value, "value");
        if (!PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a chat id (^chat-[0-9a-f]{16}$): " + value);
        }
    }

    /**
     * @param value a string that may be a chat id
     * @return the id; empty if the string is not one
     */
    public static Optional<ChatId> parse(@Nullable String value) {
        return value != null && PATTERN.matcher(value).matches() ? Optional.of(new ChatId(value)) : Optional.empty();
    }

    /**
     * @return a new id with 16 random digits
     */
    public static ChatId random() {
        return random(RANDOM);
    }

    /**
     * @param random the source of the digits
     * @return a new id with 16 digits drawn from the source
     */
    public static ChatId random(RandomGenerator random) {
        Objects.requireNonNull(random, "random");
        var bytes = new byte[DRAWN_BYTES];
        random.nextBytes(bytes);
        return new ChatId("chat-" + HexFormat.of().formatHex(bytes));
    }

    /** @return the id in its one written form */
    @Override
    public String toString() {
        return value;
    }
}
