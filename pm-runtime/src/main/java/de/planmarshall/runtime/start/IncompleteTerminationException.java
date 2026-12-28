/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.IOException;
import java.io.Serial;
import java.util.List;

/**
 * The failure of {@link DrainParticipant#terminateRemaining()} for a participant that ended a part of what still ran:
 * it names what was terminated apart from what was not, so the drain outcome reports the first as terminated and the
 * second as a failure.
 *
 * @since 0.1
 */
public final class IncompleteTerminationException extends IOException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient List<String> terminated;

    /**
     * @param terminated what was terminated all the same
     * @param failed     what could not be terminated; named in the message
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if nothing failed
     */
    public IncompleteTerminationException(List<String> terminated, List<String> failed) {
        if (failed.isEmpty()) {
            throw new IllegalArgumentException("A termination without a failure is complete");
        }
        super("not terminated: " + String.join(", ", failed));
        this.terminated = List.copyOf(terminated);
    }

    /** @return what was terminated all the same, for the drain outcome */
    public List<String> terminated() {
        return terminated;
    }
}
