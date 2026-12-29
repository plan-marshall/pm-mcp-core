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
 * The self-review surfacer of the documentation domain over AsciiDoc (PM-EXT-5).
 *
 * <p>
 * {@link de.planmarshall.workflow.selfreview.asciidoc.DocumentationSurfacer} holds two detectors:
 * {@link de.planmarshall.workflow.selfreview.asciidoc.CountProseDetector} for a count or an ordinal a text states about
 * a list or a table, and {@link de.planmarshall.workflow.selfreview.asciidoc.ClosedSetProseDetector} for a text that
 * calls a set closed. Both read a document through {@code ProseStructure}, a line reader of its own, because the block
 * reader of {@code pm-core} is private to its package.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.workflow.selfreview.asciidoc;

import org.jspecify.annotations.NullMarked;
