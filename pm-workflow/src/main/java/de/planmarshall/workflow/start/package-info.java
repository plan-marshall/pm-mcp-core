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
 * The write order of {@code start.create-scope} and its recovery (Store Schemas § Writes Outside the Scope; State
 * Catalogue § Starting from the Clients): {@link de.planmarshall.workflow.start.CreateScopeSequence} runs the order as
 * an {@link de.planmarshall.core.store.OrderedWrite}, the new scope first, and four
 * {@link de.planmarshall.core.store.CrossScopeReconciler}s derive the later writes from the live plans after a crash:
 * {@link de.planmarshall.workflow.start.CaptureRefReconciler},
 * {@link de.planmarshall.workflow.start.EpicRowStartedReconciler},
 * {@link de.planmarshall.workflow.start.LessonClaimReconciler} and
 * {@link de.planmarshall.workflow.start.MovedDocumentsReconciler}.
 * <p>
 * The package writes stores of {@code core.store} and calls git and the operator report through ports of {@code pm-core}; the assembly wires their adapters, registers the unit and writes the plan's
 * own record.
 * <p>
 * {@link de.planmarshall.workflow.start.EntryAbandonment} deletes an abandoned pending entry with its transcript.
 * Both it and the creation end a chat about the entry that is still open first, through
 * {@link de.planmarshall.core.spi.EntryChatEndPort}.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.workflow.start;

import org.jspecify.annotations.NullMarked;
