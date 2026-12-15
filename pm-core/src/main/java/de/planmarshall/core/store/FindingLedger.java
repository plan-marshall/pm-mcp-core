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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingCodec;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;

/**
 * The findings ledger {@code findings.jsonl} of a scope (Store Schemas § Findings Ledger Record (Versioned lines)): an
 * append-only, versioned JSONL store keyed by {@code finding_id}, over {@link JsonlStoreFile}.
 * <p>
 * Every change of a finding appends its full record again with a new {@code updated_at}; the earlier lines are its
 * history and are never rewritten. The current record of a finding is the last readable line with its
 * {@code finding_id}, so an unreadable last line falls back to the previous readable one. A read takes no lock; an
 * append is never committed on its own: it adds one line as an append target to the caller's {@link ScopeTransaction},
 * which holds the lock of the scope, so the line is journaled, a torn tail is repaired first, and the digest sidecar of
 * the scope covers the ledger.
 * <p>
 * The file lies at the scope's {@code findings.jsonl} as Filesystem Layout states it: a plan's
 * {@code plans/<plan_id>/findings.jsonl} or the workspace scope's {@code workspace/findings.jsonl}. An append validates
 * the record through the strict {@link FindingCodec} before anything is staged; a record the codec refuses is never
 * written. A plan append refuses a plan that is not live (its status is absent) while holding the plan lock, so an
 * archived plan's active directory is never recreated; a live plan with no ledger yet takes its first append.
 *
 * @since 0.1
 */
public final class FindingLedger {

    /** The name of the ledger file in a plan or the workspace scope. */
    public static final String FILE_NAME = "findings.jsonl";

    private static final String WORKSPACE_DIRECTORY = "workspace";

    private final JournalScope scope;
    private final String storePath;

    /**
     * @param scope the plan or workspace scope whose ledger this is
     * @throws IllegalArgumentException if the scope is neither a plan nor the workspace
     */
    public FindingLedger(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        this.storePath = switch (scope.type()) {
            case PLAN -> FILE_NAME;
            case WORKSPACE -> Path.of(WORKSPACE_DIRECTORY, FILE_NAME).toString();
            case EPIC, MACHINE, LESSONS -> throw new IllegalArgumentException(
                    "A findings ledger lives in a plan or workspace scope, not " + scope.type().wireName());
        };
    }

    /** @return the ledger file, absolute and normalized */
    public Path store() {
        return scope.resolve(storePath);
    }

    /** @return the path of the ledger relative to the path base of its scope, as its journal and sidecar name it */
    public String storePath() {
        return storePath;
    }

    /**
     * Adds the full record of a finding with a new {@code updated_at} as an append target to a transaction of the
     * scope; it is written when the caller commits the transaction.
     *
     * @param transaction an open transaction of this ledger's scope, opened by the caller's lock transaction
     * @param finding     the record to append
     * @param updatedAt   the instant of this change
     * @return the record as it will be written, with {@code updated_at} set
     * @throws IllegalArgumentException if the strict codec refuses the record; nothing is written then, or if the
     *                                  transaction belongs to another scope
     * @throws IllegalStateException    if the transaction was committed, or the plan is not live
     */
    public Finding append(ScopeTransaction transaction, Finding finding, Instant updatedAt) {
        Objects.requireNonNull(finding, "finding");
        Objects.requireNonNull(updatedAt, "updatedAt");
        var updatedRecord = finding.toBuilder().updatedAt(updatedAt).build();
        appendDocument(transaction, FindingCodec.write(updatedRecord));
        return updatedRecord;
    }

    /**
     * Adds one written document as an append target to a transaction of the scope, after the strict codec accepted it;
     * a document the codec refuses is never written and leaves the ledger unchanged.
     *
     * @param transaction an open transaction of this ledger's scope, opened by the caller's lock transaction
     * @param document    the written finding record, UTF-8 encoded
     * @throws IllegalArgumentException if the strict codec refuses the document; nothing is written then, or if the
     *                                  transaction belongs to another scope
     * @throws IllegalStateException    if the transaction was committed, or the plan is not live
     */
    void appendDocument(ScopeTransaction transaction, byte[] document) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(document, "document");
        FindingCodec.read(document);
        WaiverLog.requireOwnScope(transaction, scope, "findings ledger");
        requireLivePlan();
        transaction.append(storePath, WaiverLog.line(document));
    }

    /**
     * @param findingId a finding id
     * @return the current record of the finding, the last readable line with its id; empty if the ledger holds none
     * @throws UncheckedIOException if the ledger exists and cannot be read
     */
    public Optional<Finding> current(String findingId) {
        Objects.requireNonNull(findingId, "findingId");
        Finding current = null;
        for (var entry : entries()) {
            if (entry instanceof Accepted<Finding> accepted && accepted.value().findingId().equals(findingId)) {
                current = accepted.value();
            }
        }
        return Optional.ofNullable(current);
    }

    /**
     * @param findingId a finding id
     * @return every readable record of the finding, in the order of the ledger, earliest first
     * @throws UncheckedIOException if the ledger exists and cannot be read
     */
    public List<Finding> history(String findingId) {
        Objects.requireNonNull(findingId, "findingId");
        var history = new ArrayList<Finding>();
        for (var entry : entries()) {
            if (entry instanceof Accepted<Finding> accepted && accepted.value().findingId().equals(findingId)) {
                history.add(accepted.value());
            }
        }
        return List.copyOf(history);
    }

    /**
     * @return every readable record of the ledger, in the order of the ledger, the history included
     * @throws UncheckedIOException if the ledger exists and cannot be read
     */
    public List<Finding> all() {
        var records = new ArrayList<Finding>();
        for (var entry : entries()) {
            if (entry instanceof Accepted<Finding> accepted) {
                records.add(accepted.value());
            }
        }
        return List.copyOf(records);
    }

    private void requireLivePlan() {
        if (scope.type() == JournalScopeType.PLAN && new WorkflowStatusStore(scope).read().isEmpty()) {
            throw new IllegalStateException(
                    "Findings cannot be appended to an ended or absent plan: " + scope.pathBase());
        }
    }

    private List<Entry<Finding>> entries() {
        return new JsonlStoreFile(store(), scope.lockKey()).snapshot().decode(Finding.FORMAT_VERSION, bytes -> {
            try {
                return FindingCodec.read(bytes);
            } catch (IllegalArgumentException e) {
                throw StoreRefusal.unreadable(store(), Finding.FORMAT_VERSION, e.getMessage(), e);
            }
        });
    }
}
