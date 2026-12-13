/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The landing envelope of one plan (Phase Workflows Specification, Landing Envelope): the closed set of members the
 * specification's bullets name, each carried as the raw JSON text it was read with.
 * <p>
 * The envelope is deliberately not a typed tree: the members whose shape the specification states are checked by
 * {@link LandingEnvelopeCodec}, and the members it only names ({@code steps}, {@code waivers_and_gaps}, {@code review},
 * {@code fix_balance}) stay untyped below their coarse kind — {@code steps} and {@code fix_balance} arrays of open
 * objects, {@code waivers_and_gaps} and {@code review} open objects — bounded only by this closed top level, so a later
 * writer ({@code PLAN-CL-85}) fills a shape by changing the codec, the schema file and the parity test together (grilling
 * pass 3, A-1). The drawer that keeps the raw text is the one thing the record guarantees: what was read is written again
 * unchanged.
 * <p>
 * The member order is the schema file's, so a written document is byte-stable for the same members.
 *
 * @param members the member of the envelope and its raw JSON text, in the order of the schema file
 * @since 0.1
 */
public record LandingEnvelope(Map<String, String> members) {

    /**
     * @throws NullPointerException     if the map or a member is {@code null}
     * @throws IllegalArgumentException if a member is not one the envelope declares, a declared member is missing, or a
     *                                  member's text is no JSON value
     */
    public LandingEnvelope {
        Objects.requireNonNull(members, "members");
        var copy = new LinkedHashMap<String, String>();
        members.forEach((name, value) -> copy.put(
                Objects.requireNonNull(name, "member name"),
                Objects.requireNonNull(value, "member text")));
        for (var name : copy.keySet()) {
            if (!LandingEnvelopeCodec.MEMBERS.contains(name)) {
                throw new IllegalArgumentException("The landing envelope declares no member '%s'".formatted(name));
            }
        }
        for (var name : LandingEnvelopeCodec.REQUIRED) {
            if (!copy.containsKey(name)) {
                throw new IllegalArgumentException("The landing envelope requires the member '%s'".formatted(name));
            }
        }
        members = Collections.unmodifiableMap(copy);
    }

    /**
     * @param name a member of the envelope
     * @return the member's raw JSON text; empty when the member is absent
     */
    public Optional<String> member(String name) {
        Objects.requireNonNull(name, "name");
        return Optional.ofNullable(members.get(name));
    }

    /**
     * @return the members of the envelope, in the order of the schema file
     */
    public List<String> names() {
        return List.copyOf(members.keySet());
    }
}
