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
 * The runtime side of the operator's decisions (PM-ARCH-4, PM-IMPL-5, PM-SEC-3): the adapter through which the daemon
 * hands the engine the question record a {@code question} state waits on
 * ({@link de.planmarshall.runtime.question.QuestionLogRecordReader} implements the engine port
 * {@link de.planmarshall.core.spi.QuestionRecordReader} over the question log
 * {@link de.planmarshall.core.store.QuestionLog} of {@code core.store}, ADR {@code core-store/032}); the open decisions
 * of every scope of a project, each with since when it waits ({@link de.planmarshall.runtime.question.OpenDecisions});
 * and the one scope-qualified answer endpoint both clients answer through, whose validation and recording are one
 * transaction of the decision's scope ({@link de.planmarshall.runtime.question.DecisionAnswerEndpoint}).
 * <p>
 * The read of the log is tri-state: {@code Open}, {@code Resolved} with the closed resolution outcome, or
 * {@code Unreadable}. The log is judged as a whole, so an absent log, a refused line, a torn tail and an unreadable store
 * are never taken for an open record (ADR {@code core-store/039}). The read takes no lock, writes nothing, and passes the
 * log path through the workspace confinement, where a refused path is a value (PM-SEC-2). The answer endpoint writes into
 * the caller's {@code ScopeTransaction}, so the answer is checked and recorded under the one lock of the decision's scope
 * (ADR {@code runtime-question/005}).
 * <p>
 * Specification:
 * <ul>
 * <li>{@code doc/specification/store-schemas/14-plan-instance-waivers-questions.adoc} § Question Record, § Answers from
 * the Terminal Client</li>
 * <li>{@code doc/specification/model-work/06-envelopes-questions-deadlines.adoc} § Question Records, § The Decision
 * Structure, § Delivery to the Operator, § Answers &amp; Amendments</li>
 * </ul>
 */
@NullMarked
package de.planmarshall.runtime.question;

import org.jspecify.annotations.NullMarked;
