/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.web;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One event of a scope's stream: the closed envelope of the runtime's events (Runtime &amp; Interaction Model § Events
 * per Scope): the catalogue name, the scope the event belongs to, the sequence id within the stream, the instant it
 * happened and the payload data the catalogue names. A reset event carries the last published sequence (0 before the
 * first published event) and never consumes one.
 *
 * @param name  the catalogue name of the event
 * @param scope the scope the event belongs to
 * @param seq   the event's sequence id within the stream, from 1; a reset event carries the last published sequence, 0
 *              before any event
 * @param at    when the event happened
 * @param data  the payload, never a model-facing representation and never a secret
 * @since 0.1
 */
@Builder
public record ScopeEvent(String name, Scope scope, long seq, Instant at, Map<String, Object> data) {

    /** @throws NullPointerException if a required component is {@code null}; a blank name fails */
    public ScopeEvent {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(at, "at");
        data = Map.copyOf(Objects.requireNonNull(data, "data"));
        if (name.isBlank()) {
            throw new IllegalArgumentException("An event name is not blank");
        }
        if (seq < 0 || (seq == 0 && !ScopeEventStream.RESET.equals(name))) {
            throw new IllegalArgumentException("Only a reset may carry sequence 0: " + seq);
        }
    }

    /**
     * The scope an event belongs to.
     *
     * @param kind      the kind of the scope, such as {@code plan}, {@code epic} or {@code machine}
     * @param id        the id of the scope
     * @param projectId the project the scope belongs to; {@code null} where none applies
     * @since 0.1
     */
    public record Scope(String kind, String id, @Nullable String projectId) {

        /** @throws NullPointerException if the kind or the id is {@code null}; a blank value fails */
        public Scope {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            if (kind.isBlank() || id.isBlank()) {
                throw new IllegalArgumentException("A scope names its kind and its id, never blank");
            }
        }
    }
}
