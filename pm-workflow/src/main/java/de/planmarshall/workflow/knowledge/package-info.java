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
 * The knowledge search over what a project already knows (PM-TOOL-3): its lessons, active and retired, its
 * architecture decision records (ADRs) and the decision-log records of its plans, epics and workspace, archived plans
 * included.
 * <p>
 * {@link de.planmarshall.workflow.knowledge.KnowledgeSearch} answers a
 * {@link de.planmarshall.workflow.knowledge.KnowledgeQuery} with a
 * {@link de.planmarshall.workflow.knowledge.KnowledgeAnswer}: at most twenty hits, ranked by text relevance, then a
 * match on the module, then recency, with the record in force listed directly ahead of the record it replaced. The
 * index is kept per project in memory and is brought up to date before every query from the sources that changed
 * since; a source that cannot be read is named in the answer. No model takes part and no search library is used (ADR
 * {@code workflow-knowledge/001}).
 * <p>
 * {@link de.planmarshall.workflow.knowledge.AdrFiles} reads a project's ADR files into
 * {@link de.planmarshall.workflow.knowledge.AdrRecord}s, which also give the values of {@code facts.adr_index}.
 * Serving the resource {@code pm://project/knowledge}, its TOON form and the spotlighting delimiters of a hit marked
 * untrusted are the assembly's, outside this module.
 */
@NullMarked
package de.planmarshall.workflow.knowledge;

import org.jspecify.annotations.NullMarked;
