/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;

/**
 * The lookup of an operator's act at a wait, including a link whose id carries a consent kind behind a colon.
 */
@DisplayName("Operator links")
class OperatorLinksTest {

    @Test
    @DisplayName("finds a link whose id carries a consent kind behind a colon")
    void findsConsentKindLink() {
        // The link id with its consent kind is the contract of a multi-consent state.
        var linkId = "yes:model_advice";
        var other = LinkSpec.builder().rel(LinkRelation.NEXT).idPattern("no:model_advice").form(LinkForm.NOOP)
                .freeParams(List.of()).guard(null).action(new LinkAction.ExecutePrimitive("catalogue.consent"))
                .transitions(List.of()).location(new SourceLocation("catalogue.pmwf", 2, 1)).build();
        var link = LinkSpec.builder().rel(LinkRelation.NEXT).idPattern(linkId).form(LinkForm.NOOP)
                .freeParams(List.of()).guard(null).action(new LinkAction.ExecutePrimitive("catalogue.consent"))
                .transitions(List.of()).location(new SourceLocation("catalogue.pmwf", 1, 1)).build();
        var links = new StateBehavior.InteractiveLinks(List.of(other, link));
        var act = new EngineEvent.OperatorAct("catalogue.consent", linkId, Map.of());

        var found = OperatorLinks.linkOf(links, act);

        assertEquals(link, found, "the link with the consent kind is found");
    }
}
