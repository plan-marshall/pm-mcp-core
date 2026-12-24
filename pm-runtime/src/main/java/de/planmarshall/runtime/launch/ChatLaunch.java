/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.launch;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.ChatCorePort;

/**
 * What makes a launch the launch of a chat's worker (Model Work § The Chat Worker, Tool Sets): the chat, the port its
 * pushed core is rendered through, and the core where the chat's binding rendered it already for this generation.
 * <p>
 * A launch with it runs with the class {@code read_only} whatever the class of the routed role, with the tools the
 * {@code read_only} class allows, and its prompt carries the chat skill, the core of the subject and the transcript
 * window. A generation the chat's binding primes hands its core in; a fresh worker of a turn, which no binding
 * primes, has the composer ask the port.
 *
 * @param chat   the chat whose worker is launched
 * @param core   the port the core of the chat's subject is rendered through
 * @param primed the core the chat's binding rendered for this generation; {@code null} when the composer renders it
 * @since 0.1
 */
public record ChatLaunch(ChatCorePort.Chat chat, ChatCorePort core, ChatCorePort.@Nullable Core primed) {

    /** @throws NullPointerException if the chat or the port is {@code null} */
    public ChatLaunch {
        Objects.requireNonNull(chat, "chat");
        Objects.requireNonNull(core, "core");
    }

    /** @return the core this generation is primed with: the one handed in, else rendered through the port now */
    public ChatCorePort.Core prime() {
        return primed == null ? Objects.requireNonNull(core.render(chat), "core") : primed;
    }
}
