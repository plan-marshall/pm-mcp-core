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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import de.planmarshall.core.discovery.FileInventorySource;
import de.planmarshall.core.store.AuditCodec;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.NotSearched;

/**
 * The ADRs of the project's checkout as a source of the knowledge index (PM-TOOL-3): one unit per tracked ADR file,
 * read through {@link AdrFiles}. The tracked files come as the value {@link FileInventorySource}, which the assembly
 * supplies; a listing that did not examine the whole working tree is named as searched in part.
 *
 * @since 0.1
 */
final class AdrSource implements KnowledgeSource {

    private static final String KEY_PREFIX = "adr:";

    private final Path checkout;
    private final Supplier<FileInventorySource> files;

    AdrSource(Path checkout, Supplier<FileInventorySource> files) {
        this.checkout = Objects.requireNonNull(checkout, "checkout");
        this.files = Objects.requireNonNull(files, "files");
    }

    @Override
    public KnowledgeKind kind() {
        return KnowledgeKind.ADR;
    }

    @Override
    public Listing list() {
        var inventory = files.get();
        var units = new ArrayList<Unit>();
        var paths = AdrFiles.adrPaths(inventory.tracked());
        // The successor of an ADR is resolved against the listed paths, so the listing is part of every stamp.
        // Each path stands behind its length, so no two listings give the same text.
        var listing = new StringBuilder().append(inventory.complete());
        paths.forEach(path -> listing.append(path.length()).append(':').append(path));
        var listed = AuditCodec.sha256Hex(listing.toString().getBytes(UTF_8));
        for (var path : paths) {
            units.add(new Unit(path, FileStamps.of(checkout.resolve(path)) + '|' + listed));
        }
        var notSearched = inventory.complete() ? List.<NotSearched>of()
                : List.of(NotSearched.builder().kind(KnowledgeKind.ADR).source("tracked files")
                .reason("listing_incomplete").partial(true).build());
        return new Listing(units, notSearched);
    }

    @Override
    public Reading read(Unit unit, Listing listing) {
        var known = listing.units().stream().map(Unit::key).collect(Collectors.toUnmodifiableSet());
        var reading = AdrFiles.readOne(checkout, unit.key(), known, listing.notSearched().isEmpty());
        var entries = reading.records().stream().map(AdrSource::entry).toList();
        var notSearched = reading.notRead().stream().map(notRead -> NotSearched.builder().kind(KnowledgeKind.ADR)
                .source(notRead.path()).reason(notRead.reason().wireName()).partial(false).build()).toList();
        return new Reading(entries, notSearched, entries.size());
    }

    private static KnowledgeEntry entry(AdrRecord adr) {
        var date = adr.date();
        var supersededBy = adr.supersededBy();
        return KnowledgeEntry.builder().key(KEY_PREFIX + adr.path()).kind(KnowledgeKind.ADR)
                .identifier(adr.identifier()).title(adr.title()).status(adr.status()).text(adr.text())
                .at(date == null ? null : date.atStartOfDay(ZoneOffset.UTC).toInstant()).link(adr.path())
                .successorKey(supersededBy == null ? null : KEY_PREFIX + supersededBy)
                .successorUnknown(adr.successorUnknown())
                .trust(new KnowledgeEntry.Marked(false)).build();
    }
}
