/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 7: the calls of the unit through the catalog form no cycle.
 *
 * @since 0.1
 */
public final class CallGraphCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.CALL_GRAPH_DAG);

    private final WorkflowCatalog catalog;

    /**
     * @param catalog the registered sub-workflow catalog
     */
    public CallGraphCheck(WorkflowCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public int specificationRule() {
        return 7;
    }

    @Override
    public CheckPart part() {
        return CheckPart.GENERAL;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        checkCallGraphDag(context.definition(), findings);
    }

    private void checkCallGraphDag(WorkflowDefinition definition, Findings findings) {
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var callStack = new ArrayList<String>();
                callStack.add(definition.id());
                checkDagDfs(state, call.subWorkflowId(), callStack, findings);
            }
        }
    }

    private void checkDagDfs(StateNode rootState, String calleeId, List<String> callStack,
            Findings findings) {
        if (callStack.contains(calleeId)) {
            var cyclePath = new ArrayList<>(callStack);
            cyclePath.add(calleeId);
            findings.add(Violation.builder()
                    .rule(VerificationRule.CALL_GRAPH_DAG)
                    .stateId(rootState.id())
                    .location(rootState.location())
                    .message("the sub-workflow call graph contains a cycle: %s"
                            .formatted(String.join(" -> ", cyclePath)))
                    .build());
            return;
        }
        if (callStack.size() >= 5) {
            var depthPath = new ArrayList<>(callStack);
            depthPath.add(calleeId);
            findings.add(Violation.builder()
                    .rule(VerificationRule.CALL_GRAPH_DAG)
                    .stateId(rootState.id())
                    .location(rootState.location())
                    .message("the sub-workflow call stack exceeds the maximum depth 5: %s"
                            .formatted(String.join(" -> ", depthPath)))
                    .build());
            return;
        }
        var calleeOpt = catalog.find(calleeId);
        if (calleeOpt.isPresent()) {
            callStack.add(calleeId);
            for (var state : calleeOpt.get().states().values()) {
                if (state.behavior() instanceof StateBehavior.SubWorkflowCall nextCall) {
                    checkDagDfs(rootState, nextCall.subWorkflowId(), callStack, findings);
                }
            }
            callStack.removeLast();
        }
    }
}
