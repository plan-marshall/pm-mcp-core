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
 * The primitive SPI and the engine ports: the interface every deterministic server operation implements, and the
 * interfaces through which the workflow engine causes and observes what lies outside the status store. The
 * plan-domain primitives of {@code pm-workflow} and the {@code git.*} and {@code ci.*} primitives of the provider
 * modules build against the primitive SPI; the engine of {@code pm-workflow} consumes the engine ports.
 * <p>
 * The contract: a {@link de.planmarshall.core.spi.Primitive} has a canonical name, a parameter record whose free
 * components carry {@link de.planmarshall.core.spi.FreeParam}, and a closed enum of
 * {@link de.planmarshall.core.spi.PrimitiveOutcome outcomes}, each of one
 * {@link de.planmarshall.core.spi.OutcomeClass}; an outcome that explains a failure, a skip or an indeterminacy may
 * declare a closed enum of {@link de.planmarshall.core.spi.OutcomeReason reasons}, carried as data in the
 * {@link de.planmarshall.core.spi.PrimitiveResult}. It runs for a
 * {@link de.planmarshall.core.spi.WorkflowExecutionContext} and returns a
 * {@link de.planmarshall.core.spi.PrimitiveResult}. It declares the event it waits for
 * ({@link de.planmarshall.core.spi.AwaitedEvent}) and the measure that ends a cycle through its state
 * ({@link de.planmarshall.core.spi.CycleMeasure}).
 * <p>
 * The command: one primitive run is the value of a {@link de.planmarshall.core.spi.Command}, which names the
 * primitive, its bound input record and the {@link de.planmarshall.core.spi.Provenance cause} of the advance, and of
 * the {@link de.planmarshall.core.spi.CommandSettlement} it settles to, which carries the result as flat plain values.
 * The engine returns both on the step of the advance and never persists them; neither prints an input or a fact
 * value.
 * <p>
 * The registry: {@link de.planmarshall.core.spi.PrimitiveRegistry} holds the primitives the assembly passes to its
 * constructor and refuses a primitive whose declarations are malformed or contradict each other.
 * <p>
 * The bounds of the awaiting primitives: {@link de.planmarshall.core.spi.BoundSource} is the closed list of where the
 * bound of a wait comes from, {@link de.planmarshall.core.spi.AwaitingBound} is one reference to a source with the name
 * it may take, {@link de.planmarshall.core.spi.AwaitingBounds} is one row for a primitive group,
 * {@link de.planmarshall.core.spi.AwaitingBoundsTable} holds the rows of an assembly keyed by group, and
 * {@link de.planmarshall.core.spi.AwaitingBoundsCheck} returns the {@link de.planmarshall.core.spi.BoundViolation
 * violations} of a registry and of a table whose awaiting primitives are not bounded, including every row no
 * registered primitive uses. The rows are the assembly's
 * declaration; this package holds the type and the check.
 * <p>
 * The engine ports: the workflow engine starts the job of a {@code job} state through
 * {@link de.planmarshall.core.spi.JobStarter}, creates the queue tasks of a {@code job llm} state through
 * {@link de.planmarshall.core.spi.QueueTaskCreator}, ends and fences the workers of a plan and cancels its jobs through
 * {@link de.planmarshall.core.spi.WorkerEndPort}, reads the question record a {@code question} state rests on
 * through {@link de.planmarshall.core.spi.QuestionRecordReader}, reads the pending entry record of a plan or epic
 * bootstrap addressed by its {@code entry_id} through {@link de.planmarshall.core.spi.PendingEntryReader}, and reads
 * every instant it persists or compares from {@link de.planmarshall.core.spi.WorkflowClock}. Each start and each
 * creation is an explicit side effect of the state that owns it, and what it returns is bound in the status store in
 * the same transaction, so a run depends on persisted state only. Their values are records that check the identifier
 * grammars ({@code job_id}, {@code queue_task_id}, {@code question_id}); the {@code entry_id} arrives as the typed
 * {@link de.planmarshall.core.store.EntryId}, which owns its grammar. A refused start, an unreadable question
 * record and an unreadable or deleted entry record are explicit results, never exceptions or a default.
 * {@code pm-runtime} implements the ports; no class of this module does. {@link de.planmarshall.core.spi.ScopeEnd} is
 * the one port that runs the other way: the runtime calls it to end a plan or an epic and the engine's own end act
 * implements it, so no class of {@code pm-core} or {@code pm-runtime} implements it either. The epic archive's
 * {@link de.planmarshall.core.spi.EpicLedgerResolverPort} and
 * {@link de.planmarshall.core.spi.EpicArchiveLandingPort} carry the directories of the ledger move and the landing facts
 * the archive outcomes read.
 * <p>
 * The sub-package {@link de.planmarshall.core.spi.validation} holds the content validators a primitive runs over
 * submitted text.
 * <p>
 * Requirements: PM-IMPL-5, PM-ARCH-4.
 */
@NullMarked
package de.planmarshall.core.spi;

import org.jspecify.annotations.NullMarked;
