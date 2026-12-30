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
 * The plan dialect of the shared workflow core (PM-IMPL-5): what the workflow language of the product adds to the
 * text format of {@code de.cuioss:workflow-core}, and the only package of the module that names a type of the core.
 * <ul>
 * <li><b>Dialect</b>: {@link de.planmarshall.workflow.dialect.PlanDialect} assembles the parts into the one value
 * the parser, the printer and the verifier of the core take.</li>
 * <li><b>Words and options</b>: {@link de.planmarshall.workflow.dialect.PlanWords} names the scopes, the unit
 * types, the link relations, the frontmatter keys, the reserved words and the types of the dialect, and its limits.
 * </li>
 * <li><b>Clauses</b>: {@link de.planmarshall.workflow.dialect.PlanClause} names each keyword the core does not know
 * with its place and its check.</li>
 * <li><b>Rules</b>: {@link de.planmarshall.workflow.dialect.PlanRules} names the rule ids of the dialect and turns a
 * rule id of the core into the refusal rule of the product.</li>
 * <li><b>Step kinds, atoms and actions</b>: {@link de.planmarshall.workflow.dialect.PlanStepKind},
 * {@link de.planmarshall.workflow.dialect.PlanAtom} and {@link de.planmarshall.workflow.dialect.PrimitiveAction}
 * declare what a state body, a guard and an action may name; none of them runs.</li>
 * <li><b>Reading and verifying</b>: {@link de.planmarshall.workflow.dialect.PlanUnitReader} reads a text with the
 * core into the tree of the product and prints it, and {@link de.planmarshall.workflow.dialect.PlanUnitVerifier}
 * holds units against the generic rules of the core.</li>
 * </ul>
 * The parser, the printer, the verifier and the interpreter of the product stay in force beside this package until
 * each of them has moved onto the core.
 */
@NullMarked
package de.planmarshall.workflow.dialect;

import org.jspecify.annotations.NullMarked;
