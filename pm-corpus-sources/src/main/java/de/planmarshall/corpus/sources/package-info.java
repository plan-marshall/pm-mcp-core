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
 * The import of the public corpus sources (PM-WORK-6): the manifest and overlay of a pinned source, its fetch over git
 * ({@link de.planmarshall.corpus.sources.JGitSourceRepository}) or HTTPS
 * ({@link de.planmarshall.corpus.sources.HuggingFaceSourceRepository}, {@link de.planmarshall.corpus.sources.LfsBatchClient}),
 * the verification of every file against its pinned hash, the generation of items in the imported format
 * ({@link de.planmarshall.corpus.sources.CorpusImport}) and the validation of the sources beside the corpus's own items
 * ({@link de.planmarshall.corpus.sources.SourceValidator}).
 * <p>
 * The module is not shipped: no module of the release depends on it, a build rule bans it from every other module,
 * and only the local verification of plan-marshall-mcp runs it, so a public dataset is never fetched on an operator's
 * machine. The item format, its codec and the validator of the own items stay in {@code pm-core}.
 */
@NullMarked
package de.planmarshall.corpus.sources;

import org.jspecify.annotations.NullMarked;
