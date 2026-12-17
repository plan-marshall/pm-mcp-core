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
 * The model verification corpus as a shipped module reads it: the format of a corpus item and its codec, and the
 * validation of the corpus's own items.
 * <p>
 * A role configuration is graded on an operator's machine against the corpus's own items alone, which the release ships
 * (PM-WORK-6). An item is an {@link ImportedItem}, in the format of a corpus item; the items the local verification
 * of the project's own development generates from public datasets have the same format with a fetched provenance. The
 * public datasets, their manifests and overlays, their fetch and the generation of their items are no part of this
 * package nor of any shipped module: they live in the repository {@code pm-mcp-verification}, which no other repository
 * depends on. {@link CorpusFields} holds the formats the item shares with a source manifest, and {@link CorpusValidator} checks
 * the corpus's own items and any further directory of items against the item schema of the corpus.
 * <p>
 * Specification: {@code doc/specification/model-work/01-roles-and-configuration.adoc} § Role Qualification.
 */
@NullMarked
package de.planmarshall.core.role.corpus;

import org.jspecify.annotations.NullMarked;
