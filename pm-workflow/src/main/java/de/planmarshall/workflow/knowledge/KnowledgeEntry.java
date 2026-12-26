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

import java.time.Instant;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One record of the index: what a source read of a lesson, an ADR or a decision, in the one form the search ranks.
 *
 * @param key          the key of the record in the index, unique over the kinds
 * @param kind         the kind of the record
 * @param identifier   the identifier a hit shows
 * @param title        the title
 * @param status       the status a hit shows
 * @param text         the text that is searched and excerpted; redacted already where the kind requires it
 * @param component    the module a lesson is about; {@code null} for a record whose modules are read from its text
 * @param at           the instant the recency compares; {@code null} when the record states none
 * @param link         the link that reads the record whole
 * @param successorKey the key of the record that replaced this one; {@code null} when none is named
 * @param successorUnknown whether this record was replaced by something the project does not hold
 * @param trust        how the untrusted mark of the record is decided
 * @since 0.1
 */
@Builder
record KnowledgeEntry(String key, KnowledgeKind kind, String identifier, String title, String status, String text,
@Nullable String component, @Nullable Instant at, String link, @Nullable String successorKey,
boolean successorUnknown, Trust trust) {

    KnowledgeEntry {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(identifier, "identifier");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(link, "link");
        Objects.requireNonNull(trust, "trust");
    }

    /**
     * How the untrusted mark of a record is decided.
     *
     * @since 0.1
     */
    sealed interface Trust permits Marked, ByFacts {
    }

    /**
     * The record states its own mark.
     *
     * @param untrusted whether the record derives from untrusted text
     * @since 0.1
     */
    record Marked(boolean untrusted) implements Trust {
    }

    /**
     * The mark is the one of the facts snapshot of a decision; a decision that names no snapshot is untrusted.
     *
     * @param scope       the scope of the decision log
     * @param factsDigest the digest of the snapshot; {@code null} when the decision names none
     * @since 0.1
     */
    record ByFacts(String scope, @Nullable String factsDigest) implements Trust {

        ByFacts {
            Objects.requireNonNull(scope, "scope");
        }
    }
}
