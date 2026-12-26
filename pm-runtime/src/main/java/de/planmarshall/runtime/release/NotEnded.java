/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.release;

import java.util.Objects;

/**
 * Something of a released project that its release could not end; the release stays open for it and is taken up again
 * by its next call.
 *
 * @param subject what is left: {@code plan}, {@code epic}, {@code entry} or {@code setup_run}
 * @param id      the id of the plan, epic or entry; the project's id for a run
 * @param reason  why it did not end
 * @since 0.1
 */
public record NotEnded(String subject, String id, String reason) {

    /** @throws NullPointerException if a component is {@code null} */
    public NotEnded {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(reason, "reason");
    }

    /**
     * @param subject what is left
     * @param id      its id
     * @param failure the failure that kept it
     * @return the item with the failure's message as its reason
     */
    static NotEnded of(String subject, String id, RuntimeException failure) {
        var message = failure.getMessage();
        return new NotEnded(subject, id, message == null ? failure.getClass().getSimpleName() : message);
    }

    /** @return the item as the log names it, for example {@code plan add-login (not_offered)} */
    @Override
    public String toString() {
        return "%s %s (%s)".formatted(subject, id, reason);
    }
}
