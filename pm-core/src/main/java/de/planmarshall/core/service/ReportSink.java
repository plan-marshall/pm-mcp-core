/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import java.io.UncheckedIOException;
import java.util.Map;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;

/**
 * Where a transition hands over the report to the operator it owes (PM-WF-21). The transition calls it after its own
 * transaction committed and outside it, so the report never belongs to the transaction it reports; the report journal
 * implements the port and allocates the report's identity.
 * <p>
 * The port takes the kind of the report, where it came from, the arguments of its two texts and the path of the detail
 * the kind carries. The texts and the subject key are the kind's: a caller supplies the arguments alone, never a key.
 * The journal stamps the sink-call instant as {@code created_at} (its {@code clock} at the append) and
 * {@code sent_at} as the instant the journal appended the report.
 * <p>
 * The durable window this repository covers is a stop between the intent write and the journal append: the journal
 * writes the complete {@code report} event into the intent file beside it inside this call before appending it, and a
 * stop leaves the report owed there; the next append or read act of the journal, or {@code ReportJournal.recoverOwed}
 * called at a start, writes it once under the identity the intent already carries. The window between the committed transition and
 * the sink call is not covered here: a stop between them leaves no intent, and the caller-side durable record and the
 * start hook that calls {@code recoverOwed} are owed outside to {@code plan-marshall-mcp}
 * ({@code doc/plans/owed-outside.adoc}). Once the intent was persisted, a caller that hands a report over again after
 * a failed append gets a second report: the next append recovers the report the intent still holds and then allocates
 * a new id for the retry, and the fold keeps both; a failure before the intent was written leaves no report to recover.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ReportSink {

    /**
     * Hands one report over. The journal writes the complete event into its intent beside the journal before it appends
     * the report: a stop between that intent write and the append leaves the report owed in the intent, and the next
     * append or a start hook calling {@code ReportJournal.recoverOwed} writes it once. A stop before this call is not
     * covered here (the caller-side durable record and the start hook are owed outside to {@code plan-marshall-mcp}).
     * A caller that calls again after a failed append gets a second report: the retry first recovers the intent's
     * report under its id and then appends its own new report.
     *
     * @param kind        the kind of the report
     * @param from        where the report came from
     * @param subjectArgs the arguments of the subject text, by name
     * @param bodyArgs    the arguments of the body text, by name
     * @param detail      the local-API path of the record the report is about; {@code null} where there is none
     * @return the report as the journal wrote it, with its identity and both instants
     * @throws UncheckedIOException if the report cannot be written; once the intent was persisted it stays owed and
     *                              the next append writes it under its id, while a retry appends a second report of its
     *                              own; a failure before the intent was written leaves no report to recover
     */
    ReportEvent report(ReportKind kind, ReportFrom from, Map<String, String> subjectArgs,
            Map<String, String> bodyArgs, @Nullable String detail);
}
