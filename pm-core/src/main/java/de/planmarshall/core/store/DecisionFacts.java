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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.toon.ToonEncoder;
import de.planmarshall.core.toon.ToonValue;

/**
 * The facts snapshots {@code decision-facts/<facts_digest>.toon} of a plan or epic scope's store (and
 * {@code workspace/decision-facts/<facts_digest>.toon} for the workspace scope; Store Schemas § Decision Log, Facts
 * Snapshot): the facts of a judgment decision written once per distinct content, where {@code facts_digest} is the
 * SHA-256 of the canonical TOON text the file holds.
 * <p>
 * The snapshot is immutable: an existing file is never written again, and a snapshot whose task closed without a
 * decision is kept with the others; snapshots go only with their scope's store, or in the workspace scope with their
 * decisions or, once nothing references them and the retention period has passed, on their own with the periodic
 * sweep. The snapshot is written as a create target of the caller's {@link ScopeTransaction}, so the file and the
 * decision record's {@code evidence.facts_digest} are committed together. The canonical TOON text is produced by
 * {@link ToonEncoder}.
 *
 * @since 0.1
 */
@UtilityClass
public final class DecisionFacts {

    /** The directory of the facts snapshots below the path base of a scope. */
    public static final String DIRECTORY = "decision-facts";

    /** The suffix of a facts snapshot file. */
    public static final String SUFFIX = ".toon";

    /**
     * What writing a facts snapshot found.
     *
     * @param digest    the SHA-256 of the canonical TOON text, the file's name without the suffix
     * @param toon      the canonical TOON text the snapshot holds
     * @param file      the snapshot file, absolute and normalized
     * @param storePath the snapshot path relative to the path base of the scope
     * @param created   whether this call added the snapshot as a create target of the transaction; false when the
     *                  snapshot existed already or was a target of the transaction already
     * @since 0.1
     */
    @Builder
    public record Snapshot(String digest, String toon, Path file, String storePath, boolean created) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Snapshot {
            Objects.requireNonNull(digest, "digest");
            Objects.requireNonNull(toon, "toon");
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(storePath, "storePath");
        }
    }

    /**
     * Writes the facts snapshot of one distinct content to {@code decision-facts/<facts_digest>.toon} of the
     * transaction's scope. An existing file is never written again; a snapshot already a target of the transaction is
     * not added twice.
     *
     * @param transaction an open transaction of the scope the snapshot belongs to
     * @param facts       the facts as their TOON value
     * @return the snapshot, with whether this call created its target
     * @throws IllegalArgumentException if the scope of the transaction is no plan, epic or workspace scope or does not
     *                                  own the snapshot path
     * @throws IllegalStateException    if the transaction was committed
     * @throws UncheckedIOException     if the snapshot directory cannot be created
     */
    public static Snapshot write(ScopeTransaction transaction, ToonValue facts) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(facts, "facts");
        var type = transaction.scope().type();
        if (type != JournalScopeType.PLAN && type != JournalScopeType.EPIC
                && type != JournalScopeType.WORKSPACE) {
            throw new IllegalArgumentException(
                    "A decision facts snapshot lives in a plan, epic or workspace scope, not " + type.wireName());
        }
        var toon = ToonEncoder.encode(facts);
        var bytes = toon.getBytes(StandardCharsets.UTF_8);
        var digest = StoreDigest.of(bytes).sha256();
        var directory = transaction.scope().type() == JournalScopeType.WORKSPACE
                ? "workspace/" + DIRECTORY : DIRECTORY;
        var storePath = directory + '/' + digest + SUFFIX;
        var file = transaction.scope().resolve(storePath);
        transaction.requireOpen();
        var created = false;
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS) && !transaction.isTarget(file)) {
            try {
                Files.createDirectories(file.getParent());
            } catch (IOException e) {
                throw new UncheckedIOException("The decision facts directory cannot be created", e);
            }
            transaction.create(storePath, bytes);
            created = true;
        }
        return new Snapshot(digest, toon, file, storePath, created);
    }
}
