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

import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import de.planmarshall.core.store.StoreRefusal;

/**
 * Something of a released project that its release could not end; the release stays open for it and is taken up again
 * by its next call.
 *
 * @param subject what is left: {@code plan}, {@code epic}, {@code entry}, {@code setup_run}, {@code entries} or
 *                {@code live_work} for a listing that failed, or {@code project} for a release a new enrolment
 *                overtook
 * @param id      the id of the plan, epic or entry; else the project's id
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
     * Makes one end. A store that refuses or cannot be read, and an end the engine could not carry through, keep the
     * item and none of the others.
     *
     * @param subject what is ended
     * @param id      its id
     * @param end     the end; answers why the item is kept, empty when it ended
     * @return the item with the reason that kept it; empty when it ended
     */
    static Optional<NotEnded> after(String subject, String id, Supplier<Optional<String>> end) {
        try {
            return end.get().map(reason -> new NotEnded(subject, id, reason));
        } catch (StoreRefusal | IllegalArgumentException | UncheckedIOException | IllegalStateException e) {
            var message = e.getMessage();
            return Optional.of(new NotEnded(subject, id, message == null ? e.getClass().getSimpleName() : message));
        }
    }

    /** @return the item as the log names it, for example {@code plan add-login (not_offered)} */
    @Override
    public String toString() {
        return "%s %s (%s)".formatted(subject, id, reason);
    }
}
