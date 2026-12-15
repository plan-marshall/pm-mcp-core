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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingCodec;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;

/**
 * The findings ledger {@code findings.jsonl} of a scope (Store Schemas § Findings Ledger Record (Versioned lines)): an
 * append-only, versioned JSONL store keyed by {@code finding_id}, over {@link JsonlStoreFile}.
 * <p>
 * Every change of a finding appends its full record again with a new {@code updated_at}; the earlier lines are its
 * history and are never rewritten. The current record of a finding is the last readable line with its
 * {@code finding_id}, so an unreadable last line falls back to the previous readable one. A read takes no lock; an
 * append is one short transaction on the scope lock under which the ledger lives.
 * <p>
 * The file lies at the scope's {@code findings.jsonl} as Filesystem Layout states it: a plan's
 * {@code plans/<plan_id>/findings.jsonl} or the workspace scope's {@code workspace/findings.jsonl}. An append validates
 * the record through the strict {@link FindingCodec}; a record the codec refuses is never written.
 *
 * @since 0.1
 */
public final class FindingLedger {

    /** The name of the ledger file in a plan or the workspace scope. */
    public static final String FILE_NAME = "findings.jsonl";

    private final JsonlStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * @param file        the scope's {@code findings.jsonl}
     * @param scopeLock   the lock of the owning scope
     * @param lockManager the lock manager of the runtime
     */
    public FindingLedger(Path file, LockKey scopeLock, LockManager lockManager) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(scopeLock, "scopeLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.storeFile = new JsonlStoreFile(file, scopeLock);
    }

    /**
     * @param base        the base directory of the runtime
     * @param projectId   the project
     * @param planId      the plan
     * @param lockManager the lock manager of the runtime
     * @return the ledger at the plan's {@code plans/<plan_id>/findings.jsonl}, guarded by the plan lock
     * @throws IllegalArgumentException if the project or plan id is not valid
     */
    public static FindingLedger ofPlan(Path base, String projectId, String planId, LockManager lockManager) {
        var lock = LockKey.plan(base, projectId, planId);
        var file = LockKey.projectStore(base, projectId).resolve("plans").resolve(planId).resolve(FILE_NAME);
        return new FindingLedger(file, lock, lockManager);
    }

    /**
     * @param base        the base directory of the runtime
     * @param projectId   the project
     * @param lockManager the lock manager of the runtime
     * @return the ledger at the workspace scope's {@code workspace/findings.jsonl}, guarded by the workspace lock
     * @throws IllegalArgumentException if the project id is not valid
     */
    public static FindingLedger ofWorkspace(Path base, String projectId, LockManager lockManager) {
        var lock = LockKey.workspace(base, projectId);
        var file = LockKey.projectStore(base, projectId).resolve("workspace").resolve(FILE_NAME);
        return new FindingLedger(file, lock, lockManager);
    }

    /** @return the ledger file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Appends the full record of a finding with a new {@code updated_at} under the scope lock.
     *
     * @param finding   the record to append
     * @param updatedAt the instant of this change
     * @param auditSink where the record of a tail repair is handed over
     * @return the record as it was written, with {@code updated_at} set
     * @throws IllegalArgumentException if the strict codec refuses the record; nothing is written then
     * @throws UncheckedIOException     if the ledger cannot be read or appended to
     * @throws InternalFaultException   if the lock of the ledger must not be acquired by the transaction
     */
    public Finding append(Finding finding, Instant updatedAt, AuditSink auditSink) {
        Objects.requireNonNull(finding, "finding");
        Objects.requireNonNull(updatedAt, "updatedAt");
        Objects.requireNonNull(auditSink, "auditSink");
        var record = finding.toBuilder().updatedAt(updatedAt).build();
        appendDocument(FindingCodec.write(record), auditSink);
        return record;
    }

    /**
     * Appends one written document under the scope lock, after the strict codec accepted it; a document the codec
     * refuses is never written and leaves the ledger unchanged.
     *
     * @param document  the written finding record, UTF-8 encoded
     * @param auditSink where the record of a tail repair is handed over
     * @throws IllegalArgumentException if the strict codec refuses the document; nothing is written then
     * @throws UncheckedIOException     if the ledger cannot be read or appended to
     * @throws InternalFaultException   if the lock of the ledger must not be acquired by the transaction
     */
    void appendDocument(byte[] document, AuditSink auditSink) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(auditSink, "auditSink");
        FindingCodec.read(document);
        ensureDirectory();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            storeFile.append(transaction, line(document), auditSink);
        }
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

    private List<Entry<Finding>> entries() {
        return storeFile.snapshot().decode(Finding.FORMAT_VERSION, bytes -> {
            try {
                return FindingCodec.read(bytes);
            } catch (IllegalArgumentException e) {
                throw StoreRefusal.unreadable(storeFile.store(), Finding.FORMAT_VERSION, e.getMessage(), e);
            }
        });
    }

    private static byte[] line(byte[] document) {
        var line = new byte[document.length + 1];
        System.arraycopy(document, 0, line, 0, document.length);
        line[document.length] = '\n';
        return line;
    }

    private void ensureDirectory() {
        var directory = storeFile.store().getParent();
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Findings ledger directory cannot be created: " + directory, e);
        }
    }
}
