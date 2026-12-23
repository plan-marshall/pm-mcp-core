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
 * The pending entries of the runtime outside the engine packages (PM-ARCH-4, PM-WF-10; Store Schemas § Pending Entry;
 * State Catalogue § Documents as a Source).
 * <p>
 * {@link de.planmarshall.runtime.entry.PendingEntryDirectoryReader} is the adapter of the engine's
 * {@link de.planmarshall.core.spi.PendingEntryReader} port over {@link de.planmarshall.core.store.PendingEntryStore}
 * of {@code core.store}; it implements the port outside the engine packages, as every engine port is (PM-IMPL-5), and
 * it is the entry's counterpart of {@code runtime.question.QuestionLogRecordReader}.
 * {@link de.planmarshall.runtime.entry.PendingEntryIndex} lists the entries of a project and resolves an entry by its
 * id alone. The intake of documents as a source is {@link de.planmarshall.runtime.entry.DocumentsCheck},
 * {@link de.planmarshall.runtime.entry.DocumentsIntake} and {@link de.planmarshall.runtime.entry.DocumentsListing}, and
 * {@link de.planmarshall.runtime.entry.LoopbackOnly} admits its acts by the listener a request arrived on.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.runtime.entry;

import org.jspecify.annotations.NullMarked;
