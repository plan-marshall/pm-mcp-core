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
 * per Scope): the catalogue name, the scope the event belongs to, the sequence id that increases within the stream, the
 * instant it happened and the payload data the catalogue names.
 *
 * @param name  the catalogue name of the event
 * @param scope the scope the event belongs to
 * @param seq   the sequence id within the stream, from 1
 * @param at    when the event happened
 * @param data  the payload, never a model-facing representation and never a secret
 * @since 0.1
 */
@Builder
public record ScopeEvent(String name, Scope scope, long seq, Instant at, Map<String, Object> data) {

    /** @throws NullPointerException if a required component is {@code null}; a blank name or non-positive seq fails */
    public ScopeEvent {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(at, "at");
        data = Map.copyOf(Objects.requireNonNull(data, "data"));
        if (name.isBlank()) {
            throw new IllegalArgumentException("An event name is not blank");
        }
        if (seq < 1) {
            throw new IllegalArgumentException("An event sequence is at least 1: " + seq);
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
