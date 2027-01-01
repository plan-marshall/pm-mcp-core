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
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.store.QualityReportRecord.Mode;

/**
 * The quality report {@code plans/<plan_id>/quality-report.json} of one plan (PM-IMPL-2, PM-WF-30). Each firing of the
 * report's step writes it once and replaces the one before it as a whole; the write is part of the caller's transaction
 * on the plan, so the digest sidecar of the plan covers it.
 *
 * @since 0.1
 */
public final class QualityReportStore {

    /** The name of the report below the plan directory. */
    public static final String FILE_NAME = "quality-report.json";

    private final JournalScope scope;

    /**
     * @param scope the plan scope whose report this is
     * @throws IllegalArgumentException if the scope is not a plan
     */
    public QualityReportStore(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        if (scope.type() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("Only a plan has a quality report, not a " + scope.type().wireName());
        }
    }

    /** @return the file, absolute and normalized */
    public Path store() {
        return scope.resolve(FILE_NAME);
    }

    /**
     * Reads the report without a lock.
     *
     * @return the report; empty when the step did not run for the plan
     * @throws StoreRefusal         if the file does not have the one shape of a report, or is the report of a corpus
     *                              or of another plan
     * @throws UncheckedIOException if the file exists and cannot be read
     */
    public Optional<QualityReportRecord> read() {
        var file = store();
        return StoreSnapshot.read(file).content().map(document -> {
            var report = QualityReportCodec.read(file, document);
            if (report.mode() != Mode.PLAN
                    || !report.plans().equals(List.of(Objects.requireNonNull(scope.scopeId())))) {
                throw StoreRefusal.unreadable(file, QualityReportRecord.FORMAT_VERSION,
                        "the report is not the one of the plan " + scope.scopeId(), null);
            }
            return report;
        });
    }

    /**
     * Replaces the report in a transaction of the plan; it is written when the caller commits the transaction.
     *
     * @param transaction an open transaction of this report's plan
     * @param report      the report
     * @throws IllegalArgumentException if the transaction belongs to another scope, or the report is one of a corpus or
     *                                  of another plan
     */
    public void replace(ScopeTransaction transaction, QualityReportRecord report) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(report, "report");
        WaiverLog.requireOwnScope(transaction, scope, "quality report");
        if (report.mode() != Mode.PLAN || !report.plans().equals(List.of(Objects.requireNonNull(scope.scopeId())))) {
            throw new IllegalArgumentException("The report is not the one of the plan " + scope.scopeId());
        }
        transaction.replace(FILE_NAME, QualityReportCodec.write(report));
    }
}
