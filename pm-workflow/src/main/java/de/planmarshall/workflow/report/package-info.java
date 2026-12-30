/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The operator reports: the logic the local API and the web client call to read the reports an ended or running scope
 * sent, and the completion report of an ended plan (PM-WF-21, PM-WF-13).
 * <p>
 * The package holds:
 * <ul>
 * <li>the read side of the report journal of {@code pm-core}: {@link de.planmarshall.workflow.report.ReportService}
 * lists the unread reports newest first ({@link de.planmarshall.workflow.report.ReportList}), pages through every
 * state by cursor, marks reports read through the journal's one marking act, and answers the payloads of the
 * {@code report.sent} and {@code report.read} events;</li>
 * <li>the representation of one report, {@link de.planmarshall.workflow.report.ReportLinks}, with the addresses of its
 * project, epic and plan as {@link de.planmarshall.workflow.engine.EntityAddress} values and its detail link;</li>
 * <li>the completion report of an ended plan, {@link de.planmarshall.workflow.report.PlanCompletionReport}, built
 * read-only from the plan's archive entry and its records, its port-read sections
 * ({@link de.planmarshall.workflow.report.CompletionSections}), the text of its fix balance
 * ({@link de.planmarshall.workflow.report.FixBalanceSection}) and its tokens section
 * ({@link de.planmarshall.workflow.report.CompletionTokens});</li>
 * <li>the engine of the quality report of a plan or a corpus
 * ({@link de.planmarshall.workflow.report.QualityReportEngine}, PM-WF-30), which derives every figure from the records
 * it is handed ({@link de.planmarshall.workflow.report.QualityInputs}) and gates nothing.</li>
 * </ul>
 * The routes, the event stream and the {@code pm-api} representation types are the assembly's; this package is the
 * logic they call. Everything here reads stores and records by path and holds no state of its own.
 */
@NullMarked
package de.planmarshall.workflow.report;

import org.jspecify.annotations.NullMarked;
