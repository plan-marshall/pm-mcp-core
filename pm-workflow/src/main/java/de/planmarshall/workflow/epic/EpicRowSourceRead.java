/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;

/**
 * The row read of a start from an {@code epic_row} source ({@code source-epic-row.read}; State Catalogue §
 * Bootstrap and Lessons): under the epic lock the caller holds, it reads the queue row of the entry's {@code plan_id}
 * in the entry's {@code from_epic} and answers {@code bound} with the row's staged spec section and its {@code plan_id},
 * or refuses {@code row_unknown}, {@code row_not_launchable} (deliverable 2's launchability) or
 * {@code spec_unreadable} (the row's claim section not {@code parsed}).
 * <p>
 * A refusal creates nothing and names the reason the row is held with ({@link Refused#holdReason()}). On
 * {@code bound} it stores the row's staged
 * section as the source {@code epic-row.md} of kind {@code epic_row} with its manifest entry through
 * {@link PendingEntryStore#replaceSources} in the caller's transaction. The parse state is taken as a value; the
 * caller hands in the parsed claim sections and this class builds no parser.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicRowSourceRead {

    /** Refusal: no row of that id in that epic. */
    public static final String ROW_UNKNOWN = "row_unknown";
    /** Refusal: the row is not launchable. */
    public static final String ROW_NOT_LAUNCHABLE = "row_not_launchable";
    /** Refusal: the row's claim section is not parsed. */
    public static final String SPEC_UNREADABLE = "spec_unreadable";

    /** The source id of the row's staged section. */
    public static final String SOURCE_ID = "epic_row";
    /** The stored file name of the row's staged section. */
    public static final String SOURCE_FILE = "epic-row.md";

    /** What the row read answers. */
    public sealed interface Result permits EpicRowSourceRead.Bound, EpicRowSourceRead.Refused {
    }

    /**
     * The row is bound to the start.
     *
     * @param planId        the row's plan id
     * @param specSection   the row's staged spec section content
     * @param sectionAnchor the row's staged spec section anchor
     * @param sources       the entry's sources after the store
     */
    @Builder
    public record Bound(String planId, String specSection, String sectionAnchor, SourceManifest sources)
            implements Result {

        /** Validates the non-null components. */
        public Bound {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(specSection, "specSection");
            Objects.requireNonNull(sectionAnchor, "sectionAnchor");
            Objects.requireNonNull(sources, "sources");
        }
    }

    /**
     * The row read refused and created nothing.
     *
     * @param reason the refusal state: {@value #ROW_UNKNOWN}, {@value #ROW_NOT_LAUNCHABLE} or {@value #SPEC_UNREADABLE}
     * @param detail what the row waits for or is held with already; {@code null} where the reason is enough
     */
    public record Refused(String reason, @Nullable String detail) implements Result {

        /** @throws NullPointerException if the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }

        /**
         * The reason the refusal is reported with ({@link EpicNextWork#startRefused}): one of
         * {@link RefusedStartHolds#REASONS}, which the row is held with unless it has a hold already, or one of
         * {@link RefusedStartHolds#HOLDS_NOTHING}. It is never what the row waits for, which {@link #detail()} names
         * and which holds nothing either.
         *
         * @return the reason
         */
        public String holdReason() {
            return reason;
        }
    }

    /**
     * Reads the row and, when bound, stores the staged section as the entry's epic-row source.
     *
     * @param store           the epic's queue store
     * @param planId          the entry's {@code plan_id}
     * @param fromEpic        the entry's {@code from_epic}
     * @param facts           the launchability facts, including the claim-section parse state by plan id
     * @param sectionContent  the row's staged spec section content
     * @param at              the instant the source is stored
     * @param pending         the pending entry store
     * @param transaction     the caller's transaction
     * @param entryId         the entry
     * @return bound, or the refusal
     */
    @SuppressWarnings("java:S107") // the read's caller holds the transaction and supplies the store, facts and source content
    public static Result read(EpicQueueStore store, String planId, String fromEpic, EpicLaunchability.Facts facts,
            String sectionContent, Instant at, PendingEntryStore pending, ScopeTransaction transaction,
            EntryId entryId) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(fromEpic, "fromEpic");
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(sectionContent, "sectionContent");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(pending, "pending");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(entryId, "entryId");
        var found = store.read(planId);
        if (found.isEmpty()) {
            return new Refused(ROW_UNKNOWN, null);
        }
        var row = found.get();
        var rowsById = new LinkedHashMap<String, EpicQueueRow>();
        for (var listed : store.list().rows()) {
            rowsById.put(listed.planId(), listed);
        }
        rowsById.putIfAbsent(row.planId(), row);
        var verdict = EpicLaunchability.evaluate(row, rowsById, facts);
        if (verdict instanceof EpicLaunchability.Waiting waiting) {
            var unreadableExemption = row.held() == null
                    && EpicLaunchability.CLAIM_SECTION_UNREADABLE.equals(waiting.detail());
            if (!unreadableExemption) {
                return new Refused(ROW_NOT_LAUNCHABLE, detailOf(waiting));
            }
        }
        var parseState = facts.claimSections().getOrDefault(planId, EpicSpec.ClaimSectionState.ABSENT);
        if (parseState != EpicSpec.ClaimSectionState.PARSED) {
            return new Refused(SPEC_UNREADABLE, null);
        }
        var content = sectionContent.getBytes(StandardCharsets.UTF_8);
        var source = SourceManifest.Source.builder()
                .sourceId(SOURCE_ID)
                .kind(SourceManifest.Kind.EPIC_ROW)
                .reference(row.specSection())
                .origin("epic:" + fromEpic)
                .trust(SourceManifest.Trust.TRUSTED)
                .files(List.of(new SourceManifest.SourceFile(SOURCE_FILE, content.length, sha256(content))))
                .addedAt(at)
                .build();
        var existing = pending.readSources(entryId).orElse(SourceManifest.empty());
        var sources = new ArrayList<SourceManifest.Source>();
        for (var old : existing.sources()) {
            if (!SOURCE_ID.equals(old.sourceId())) {
                sources.add(old);
            }
        }
        sources.add(source);
        var manifest = new SourceManifest(existing.revision() + 1, sources);
        transaction.replace(PendingEntryStore.directoryPath(entryId) + "/" + PendingEntryStore.SOURCES
                + "/" + SOURCE_FILE, content);
        pending.replaceSources(transaction, entryId, manifest);
        return new Bound(planId, sectionContent, row.specSection(), manifest);
    }

    private static String detailOf(EpicLaunchability.Waiting waiting) {
        var detail = waiting.detail();
        return detail == null ? waiting.reason().wireName() : detail;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
