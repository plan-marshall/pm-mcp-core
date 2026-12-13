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
 * The journal stamps {@code created_at}, the instant the thing happened, when the transition calls the port and
 * {@code sent_at}, the instant the journal appended the report, when the journal holds it.
 * <p>
 * The report is delivered at least once: a stop between the transition and the append leaves the report in the
 * journal's durable intent, and the next start writes it once under the identity the intent already carries.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ReportSink {

    /**
     * @param kind        the kind of the report
     * @param from        where the report came from
     * @param subjectArgs the arguments of the subject text, by name
     * @param bodyArgs    the arguments of the body text, by name
     * @param detail      the local-API path of the record the report is about; {@code null} where there is none
     * @return the report as the journal wrote it, with its identity and both instants
     * @throws UncheckedIOException if the report cannot be written; the caller keeps its own intent then and hands the
     *                              report over again later
     */
    ReportEvent report(ReportKind kind, ReportFrom from, Map<String, String> subjectArgs,
            Map<String, String> bodyArgs, @Nullable String detail);
}
