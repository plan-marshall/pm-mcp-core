/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

/**
 * The caller side of the domain tie rule and the once-only narrowing ({@link DomainTieRule}): a tie takes the port's
 * union without a question, and the narrowing runs once per plan.
 */
@EnableGeneratorController
@DisplayName("Domain tie rule and single narrowing")
class DomainTieRuleTest {

    private static List<String> paths() {
        return List.of("pm-core/src/main/java/" + Generators.letterStrings(4, 12).next() + ".java",
                "doc/" + Generators.letterStrings(4, 12).next() + ".adoc");
    }

    @Test
    @DisplayName("takes the union of the tied candidates as the plan's domains")
    void tieTakesTheUnion() {
        var files = paths();
        DomainDetectionPort port = createMock(DomainDetectionPort.class);
        expect(port.detect(files)).andReturn(new DomainDetectionPort.Detection(List.of("documentation", "java"),
                true)).once();
        replay(port);

        var classification = DomainTieRule.classify(port, files);

        verify(port);
        assertAll("The tie",
                () -> assertEquals(List.of("documentation", "java"), classification.domains(),
                        "The union of the tied candidates is written"),
                () -> assertTrue(classification.tied(), "The classification names the tie"));
    }

    @Test
    @DisplayName("takes the one detected domain of an unambiguous detection")
    void unambiguousDetection() {
        var files = paths();
        DomainDetectionPort port = createMock(DomainDetectionPort.class);
        expect(port.detect(files)).andReturn(new DomainDetectionPort.Detection(List.of("java"), false)).once();
        replay(port);

        var classification = DomainTieRule.classify(port, files);

        assertAll("The unambiguous detection",
                () -> assertEquals(List.of("java"), classification.domains(), "The detected domain is written"),
                () -> assertFalse(classification.tied(), "No tie is named for one domain"));
    }

    @Test
    @DisplayName("narrows once and names the removed domains")
    void narrowsOnce() {
        var files = paths();
        var domains = List.of("documentation", "java");
        DomainDetectionPort port = createMock(DomainDetectionPort.class);
        expect(port.narrow(domains, files)).andReturn(List.of("java")).once();
        replay(port);

        var narrowing = DomainTieRule.narrowOnce(port, domains, files, false);

        verify(port);
        var narrowed = assertInstanceOf(DomainTieRule.Narrowed.class, narrowing, "The first narrowing runs");
        assertAll("The narrowing pass",
                () -> assertEquals(List.of("java"), narrowed.domains(), "The narrowed set is returned"),
                () -> assertEquals(List.of("documentation"), narrowed.removed(),
                        "The removed domain is named as evidence"),
                () -> assertEquals("outline.domain-narrowing", DomainTieRule.NARROWING_DECISION_POINT,
                        "The decision point is outline.domain-narrowing"));
    }

    @Test
    @DisplayName("refuses a second narrowing with already_narrowed and calls no port")
    void refusesTheSecondNarrowing() {
        var domains = List.of("documentation", "java");
        DomainDetectionPort port = createMock(DomainDetectionPort.class);
        replay(port);

        var narrowing = DomainTieRule.narrowOnce(port, domains, paths(), true);

        verify(port);
        var refused = assertInstanceOf(DomainTieRule.Refused.class, narrowing, "The second narrowing is refused");
        assertAll("The refusal",
                () -> assertEquals("already_narrowed", refused.reason(), "The reason is already_narrowed"),
                () -> assertEquals(domains, refused.domains(), "The domain set stays as it is"));
    }

    @Test
    @DisplayName("refuses a narrowing that answers a domain the plan does not hold")
    void narrowingNeverWidens() {
        var files = paths();
        var domains = List.of("java");
        DomainDetectionPort port = createMock(DomainDetectionPort.class);
        expect(port.narrow(domains, files)).andReturn(List.of("java", "documentation")).once();
        replay(port);

        assertThrows(IllegalStateException.class, () -> DomainTieRule.narrowOnce(port, domains, files, false),
                "A widening narrowing is refused");
    }
}
