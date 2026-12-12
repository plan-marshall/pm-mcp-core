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
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
import de.planmarshall.core.store.OutlineRecord.Profile;
import de.planmarshall.core.store.OutlineRecord.Verification;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The server-derived {@code change_type} (Phase Workflows Specification, Server-Derived {@code change_type}): one
 * deliverable of each type, mixed sets in the compiled priority order, the all-read-only sets, a re-derivation after an
 * accepted revision, and the {@code outline.change-type} record appended through the port in the accepting
 * transaction.
 *
 * @since 0.1
 */
// The contract of this class is the change-type wire names, their priority order and the derivation's rule.
@EnableGeneratorController
@DisplayName("ChangeTypeDerivation")
class ChangeTypeDerivationTest {

    @ParameterizedTest(name = "one {0} deliverable derives {1}")
    @CsvSource({
            "ANALYSIS, ANALYSIS",
            "FEATURE, FEATURE",
            "ENHANCEMENT, ENHANCEMENT",
            "BUG_FIX, BUG_FIX",
            "TECH_DEBT, TECH_DEBT",
            "VERIFICATION, VERIFICATION"})
    @DisplayName("one deliverable of a type derives that type")
    void oneDeliverable(OutlineRecord.ChangeType declared, ChangeType expected) {
        var decision = ChangeTypeDerivation.derive(outline(deliverable(1, declared)));

        assertAll(
                () -> assertEquals(expected, decision.changeType(), "the plan's type is the deliverable's type"),
                () -> assertEquals(List.of(expected), decision.deliverableTypes(),
                        "the evidence names the deliverable's type"));
    }

    @ParameterizedTest(name = "{0}, {1} derives {2}")
    @CsvSource({
            "BUG_FIX, FEATURE, FEATURE",
            "FEATURE, BUG_FIX, FEATURE",
            "TECH_DEBT, ENHANCEMENT, ENHANCEMENT",
            "BUG_FIX, TECH_DEBT, BUG_FIX",
            "ANALYSIS, ENHANCEMENT, ENHANCEMENT",
            "VERIFICATION, TECH_DEBT, TECH_DEBT"})
    @DisplayName("a mixed set derives the first mutating type in the priority order")
    void mixedSet(OutlineRecord.ChangeType first, OutlineRecord.ChangeType second, ChangeType expected) {
        var decision = ChangeTypeDerivation.derive(outline(deliverable(1, first), deliverable(2, second)));

        assertEquals(expected, decision.changeType(), "the first mutating type wins over the second");
    }

    @Test
    @DisplayName("the read-only set is analysis when one deliverable is an analysis, else verification")
    void readOnlySets() {
        var withAnalysis = ChangeTypeDerivation.derive(outline(deliverable(1, OutlineRecord.ChangeType.VERIFICATION),
                deliverable(2, OutlineRecord.ChangeType.ANALYSIS)));
        var withoutAnalysis = ChangeTypeDerivation.derive(outline(
                deliverable(1, OutlineRecord.ChangeType.VERIFICATION),
                deliverable(2, OutlineRecord.ChangeType.VERIFICATION)));

        assertAll(
                () -> assertEquals(ChangeType.ANALYSIS, withAnalysis.changeType(),
                        "one analysis deliverable makes the plan an analysis"),
                () -> assertEquals(ChangeType.VERIFICATION, withoutAnalysis.changeType(),
                        "a set of verifications makes the plan a verification"));
    }

    @Test
    @DisplayName("the evidence lists the declared types in the priority order")
    void evidenceInPriorityOrder() {
        var decision = ChangeTypeDerivation.derive(outline(deliverable(1, OutlineRecord.ChangeType.TECH_DEBT),
                deliverable(2, OutlineRecord.ChangeType.FEATURE),
                deliverable(3, OutlineRecord.ChangeType.BUG_FIX)));

        assertEquals(List.of(ChangeType.FEATURE, ChangeType.BUG_FIX, ChangeType.TECH_DEBT),
                decision.deliverableTypes(), "the evidence is sorted by the compiled priority order");
    }

    @Test
    @DisplayName("a revised outline is derived again and changes the plan's type")
    void revisionIsDerivedAgain() {
        var first = ChangeTypeDerivation.derive(outline(deliverable(1, OutlineRecord.ChangeType.FEATURE)));
        var revised = ChangeTypeDerivation.derive(outline(deliverable(1, OutlineRecord.ChangeType.BUG_FIX),
                deliverable(2, OutlineRecord.ChangeType.TECH_DEBT)));

        assertAll(
                () -> assertEquals(ChangeType.FEATURE, first.changeType(), "the first outline derives feature"),
                () -> assertEquals(ChangeType.BUG_FIX, revised.changeType(),
                        "the accepted revision is derived again"));
    }

    @Test
    @DisplayName("the outline.change-type record is appended through the port in the accepting transaction")
    void recordsThroughThePort() {
        OutlineChangeTypeRecorder recorder = createMock(OutlineChangeTypeRecorder.class);
        recorder.append(new OutlineChangeTypeDecision(ChangeType.FEATURE,
                List.of(ChangeType.FEATURE, ChangeType.BUG_FIX)));
        expectLastCall().once();
        replay(recorder);

        ChangeTypeDerivation.append(outline(deliverable(1, OutlineRecord.ChangeType.FEATURE),
                deliverable(2, OutlineRecord.ChangeType.BUG_FIX)), recorder);

        verify(recorder);
    }

    private static OutlineRecord outline(Deliverable... deliverables) {
        return new OutlineRecord("A summary of the solution " + WorkflowGenerators.identifiers(3, 12).next(), null,
                List.of(deliverables));
    }

    private static Deliverable deliverable(int number, OutlineRecord.ChangeType changeType) {
        var readOnly = changeType == OutlineRecord.ChangeType.ANALYSIS
                || changeType == OutlineRecord.ChangeType.VERIFICATION;
        return new Deliverable(number, "Deliverable %d".formatted(number),
                "Does a part of the work " + WorkflowGenerators.identifiers(3, 12).next(), changeType,
                ExecutionMode.AUTOMATED, "core", "pm-core", List.of(), null,
                List.of(readOnly ? Profile.VERIFICATION : Profile.IMPLEMENTATION),
                List.of(new AffectedFile("pm-core/src/main/java/D%d.java".formatted(number),
                        readOnly ? FileIntent.READ : FileIntent.WRITE_NEW, null)),
                "Changes the module as the outline says",
                List.of(new Verification("mvn verify", "the build is green")), List.of("AC-1"));
    }
}
