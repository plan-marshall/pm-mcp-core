/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

/**
 * A query of the knowledge search (PM-TOOL-3): the text {@code q} of {@value #MIN_LENGTH} to {@value #MAX_LENGTH}
 * characters, and the two parameters that narrow, a module and a kind.
 * <p>
 * {@code q} is text and never a pattern: the search compares its words and builds no regular expression from it.
 * {@link #parse(String, String, String)} decides a query from its raw parameters and refuses a value outside the
 * bounds as a value, before any source is touched.
 *
 * @param q      the text, {@value #MIN_LENGTH} to {@value #MAX_LENGTH} characters
 * @param module the module a hit has to name; {@code null} when the query does not narrow by module
 * @param kind   the kind a hit has to be of; {@code null} when the query does not narrow by kind
 * @since 0.1
 */
public record KnowledgeQuery(String q, @Nullable String module, @Nullable KnowledgeKind kind) {

    /** The shortest text of a query, in characters. */
    public static final int MIN_LENGTH = 1;

    /** The longest text of a query and the longest module of a query, in characters. */
    public static final int MAX_LENGTH = 200;

    /**
     * @throws NullPointerException     if the text is {@code null}
     * @throws IllegalArgumentException if the text or the module lies outside its bounds
     */
    public KnowledgeQuery {
        Objects.requireNonNull(q, "q");
        refusal(q, module).ifPresent(refused -> {
            throw new IllegalArgumentException("'%s' is refused: %s".formatted(refused.member(), refused.reason()));
        });
    }

    /**
     * What parsing the raw parameters of a query found.
     *
     * @since 0.1
     */
    public sealed interface Parsed permits Accepted, Refused {
    }

    /**
     * The parameters form a query.
     *
     * @param query the query
     * @since 0.1
     */
    public record Accepted(KnowledgeQuery query) implements Parsed {

        /** @throws NullPointerException if the query is {@code null} */
        public Accepted {
            Objects.requireNonNull(query, "query");
        }
    }

    /**
     * A parameter lies outside its bounds; nothing was searched.
     *
     * @param member the parameter that was refused: {@code q}, {@code module} or {@code kind}
     * @param reason the closed reason: {@code required}, {@code too_long}, {@code blank} or {@code unknown}
     * @since 0.1
     */
    public record Refused(String member, String reason) implements Parsed, KnowledgeSearch.Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(member, "member");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * @param q      the raw text; {@code null} when the caller gave none
     * @param module the raw module; {@code null} when the caller gave none
     * @param kind   the raw kind, {@code lesson}, {@code adr} or {@code decision}; {@code null} when the caller gave
     *               none
     * @return the query, or the parameter that was refused with its reason
     */
    public static Parsed parse(@Nullable String q, @Nullable String module, @Nullable String kind) {
        if (q == null) {
            return new Refused("q", "required");
        }
        var refused = refusal(q, module);
        if (refused.isPresent()) {
            return refused.get();
        }
        if (kind == null) {
            return new Accepted(new KnowledgeQuery(q, module, null));
        }
        var known = KnowledgeKind.fromWireName(kind);
        if (known.isEmpty()) {
            return new Refused("kind", "unknown");
        }
        return new Accepted(new KnowledgeQuery(q, module, known.get()));
    }

    private static Optional<Refused> refusal(String q, @Nullable String module) {
        var length = q.codePointCount(0, q.length());
        if (length < MIN_LENGTH) {
            return Optional.of(new Refused("q", "required"));
        }
        if (length > MAX_LENGTH) {
            return Optional.of(new Refused("q", "too_long"));
        }
        if (module != null && module.isBlank()) {
            return Optional.of(new Refused("module", "blank"));
        }
        if (module != null && module.codePointCount(0, module.length()) > MAX_LENGTH) {
            return Optional.of(new Refused("module", "too_long"));
        }
        return Optional.empty();
    }
}
