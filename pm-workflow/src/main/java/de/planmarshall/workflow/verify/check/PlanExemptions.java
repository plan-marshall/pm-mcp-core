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

import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * The cases a plan takes out of the general rules: the abort terminals and the reserved targets, which the engine owns;
 * the default route of {@code lost}; the landing variants, composed into the finalize phase; and the resident workspace
 * and machine units, which rest instead of ending.
 *
 * @since 0.1
 */
public final class PlanExemptions implements Exemptions {

    private final WorkflowCatalog catalog;

    /**
     * @param catalog the registered sub-workflow catalog, which tells whether only plan units call a sub-workflow
     */
    public PlanExemptions(WorkflowCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public boolean engineOwnedTarget(String target) {
        return PlanVocabulary.isReservedTarget(target) || PlanVocabulary.isAbortTerminal(target);
    }

    @Override
    public boolean engineEntered(String stateId) {
        return PlanVocabulary.ABORT_TERMINALS.contains(stateId);
    }

    @Override
    public boolean lostRoutedByDefault(WorkflowDefinition definition) {
        return PlanVocabulary.routesLostByDefault(definition, catalog);
    }

    @Override
    public boolean stopPointsApart(WorkflowDefinition definition) {
        return PlanVocabulary.isLandingVariant(definition) || definition.scope() == WorkflowScope.MACHINE;
    }

    @Override
    public boolean restsWithoutStopPoint(WorkflowDefinition definition) {
        return definition.scope() == WorkflowScope.WORKSPACE;
    }

    @Override
    public boolean exitPathsApart(WorkflowDefinition definition) {
        return definition.scope() == WorkflowScope.WORKSPACE || definition.scope() == WorkflowScope.MACHINE;
    }

    @Override
    public boolean returnsWithoutExit(WorkflowDefinition definition) {
        return PlanVocabulary.isLandingVariant(definition);
    }
}
