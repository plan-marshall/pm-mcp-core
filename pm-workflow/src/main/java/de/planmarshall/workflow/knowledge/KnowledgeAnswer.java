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

import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The answer of the knowledge search (PM-TOOL-3): the query echoed, the number of records that matched it, at most
 * {@value KnowledgeSearch#MAX_HITS} hits in their order, what was searched, and every source that was not searched or
 * searched only in part. An answer without a hit still names what was searched.
 *
 * @param query       the query, echoed
 * @param total       the number of records that matched the query, also those beyond the bound
 * @param hits        the hits in their order; a record in force stands directly ahead of the hit it replaced
 * @param searched    what was searched, one entry per kind
 * @param notSearched the sources that were not searched or searched only in part
 * @since 0.1
 */
@Builder
public record KnowledgeAnswer(KnowledgeQuery query, int total, List<Hit> hits, List<Searched> searched,
List<NotSearched> notSearched) implements KnowledgeSearch.Outcome {

    /** @throws NullPointerException if a component is {@code null} */
    public KnowledgeAnswer {
        Objects.requireNonNull(query, "query");
        hits = List.copyOf(Objects.requireNonNull(hits, "hits"));
        searched = List.copyOf(Objects.requireNonNull(searched, "searched"));
        notSearched = List.copyOf(Objects.requireNonNull(notSearched, "notSearched"));
    }

    /**
     * One hit.
     *
     * @param kind       the kind of the record
     * @param identifier its identifier: a lesson id, an ADR's directory and number, a decision's scope and id
     * @param title      its title
     * @param status     its status: a lesson's lifecycle status with the verdict of its retirement, an ADR's status
     *                   text, {@code decided} or the causes a decision was corrected for later
     * @param modules    the module ids the record names, ordered
     * @param excerpt    at most {@value KnowledgeRanking#EXCERPT_LENGTH} characters of its text around the match
     * @param link       the {@code pm://} URI or the path that reads the record whole
     * @param untrusted  whether a text of the hit derives from untrusted text, so that the delivery sets the
     *                   spotlighting delimiters around every text of the hit
     * @param successor  the record in force that replaced this one; {@code null} when none did
     * @since 0.1
     */
    @Builder
    public record Hit(KnowledgeKind kind, String identifier, String title, String status, List<String> modules,
    String excerpt, String link, boolean untrusted, @Nullable Successor successor) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Hit {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(identifier, "identifier");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(status, "status");
            modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
            Objects.requireNonNull(excerpt, "excerpt");
            Objects.requireNonNull(link, "link");
        }

        /** @return the record in force that replaced this one; empty when none did */
        public Optional<Successor> replacedBy() {
            return Optional.ofNullable(successor);
        }
    }

    /**
     * The record in force that replaced a hit: the last record of the chain its status or retirement starts.
     *
     * @param identifier the identifier of the record in force
     * @param title      its title
     * @param link       the link that reads it whole
     * @since 0.1
     */
    public record Successor(String identifier, String title, String link) {

        /** @throws NullPointerException if a component is {@code null} */
        public Successor {
            Objects.requireNonNull(identifier, "identifier");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(link, "link");
        }
    }

    /**
     * What was searched of one kind.
     *
     * @param kind    the kind
     * @param sources the number of sources that were read: lesson files, ADR files, decision logs
     * @param records the number of records they hold
     * @since 0.1
     */
    public record Searched(KnowledgeKind kind, int sources, int records) {

        /** @throws NullPointerException if the kind is {@code null} */
        public Searched {
            Objects.requireNonNull(kind, "kind");
        }
    }

    /**
     * A source that was not searched, or searched only in part.
     *
     * @param kind    the kind of the source
     * @param source  the source: a lesson id, the path of an ADR file, the scope of a decision log
     * @param reason  the closed reason of the source's reader
     * @param partial whether the readable part of the source was searched
     * @since 0.1
     */
    @Builder
    public record NotSearched(KnowledgeKind kind, String source, String reason, boolean partial) {

        /** @throws NullPointerException if a component is {@code null} */
        public NotSearched {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(reason, "reason");
        }
    }
}
