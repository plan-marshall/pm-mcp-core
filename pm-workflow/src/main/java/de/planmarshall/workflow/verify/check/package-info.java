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
 * The checks of the static verifier, one class for each rule of the Workflow DSL's Static AST Verification Rules and,
 * where a rule mixes both, one for the part that holds for every workflow and one for the part that holds for a plan.
 * <p>
 * A {@link de.planmarshall.workflow.verify.check.RuleCheck} names the rule of the specification it implements, the part it
 * is ({@link de.planmarshall.workflow.verify.check.CheckPart}) and the
 * {@link de.planmarshall.workflow.verify.VerificationRule} constants it reports. It reads the unit from a
 * {@link de.planmarshall.workflow.verify.check.CheckContext} and writes into a
 * {@link de.planmarshall.workflow.verify.check.Findings}, which has no read side: no check sees what another found.
 * {@link de.planmarshall.workflow.verify.WorkflowValidator} holds the list and runs it in a fixed order.
 * <p>
 * A general check reads the graph and the registries of the language alone. Where the plan takes a case out of a
 * general rule (an abort terminal no transition reaches, a landing variant that returns through no exit), the general
 * check asks {@link de.planmarshall.workflow.verify.check.Exemptions} and names no state, phase or unit of a plan
 * itself; {@link de.planmarshall.workflow.verify.check.PlanExemptions} answers for the plan, from the vocabulary in
 * {@link de.planmarshall.workflow.verify.check.PlanVocabulary}. The split and its limits are recorded in ADR 057 of
 * {@code pm-workflow/doc/adr/workflow-verify}.
 */
@NullMarked
package de.planmarshall.workflow.verify.check;

import org.jspecify.annotations.NullMarked;
