/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.Locale;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.BaseResultSource;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterProvenance;
import de.planmarshall.workflow.finalize.BarrierEvaluator.CiCompleteness;
import de.planmarshall.workflow.finalize.BarrierEvaluator.CiRead;
import de.planmarshall.workflow.finalize.BarrierEvaluator.Input;
import de.planmarshall.workflow.finalize.BarrierOutcome.Kind;
import de.planmarshall.workflow.finalize.BarrierPredicates.EvaluatedFindings;
import de.planmarshall.workflow.finalize.BarrierPredicates.RequiredRoster;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewCurrency;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The operator-path directory rule of the Pre-Merge Review Barrier (PLAN-CL-55 deliverable 7): an operator path
 * without a glob character names a file or a directory, so a realized path below it hands back with gap cause
 * {@code operator_path} while a path sharing only a string prefix passes. This test uses only the barrier API present
 * at {@code 2e4b02acc}, where it fails because the barrier passes.
 */
@EnableGeneratorController
@DisplayName("Operator path directory rule")
class OperatorPathDirectoryTest {

    private static String head() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static String worktreeSha() {
        return Generators.strings("0123456789abcdef", 64, 64).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static String word() {
        return Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
    }

    private static Input.InputBuilder input() {
        BaseResultSource base = EasyMock.createMock(BaseResultSource.class);
        replay(base);
        return Input.builder()
                .findingsRead(new EvaluatedFindings(List.of()))
                .waiverLines(List.of())
                .required(new RequiredRoster(List.of(), RosterProvenance.ANSWERED))
                .participationRecords(List.of())
                .prNumber(Generators.integers(1, 9_999).next())
                .headSha(head())
                .worktreeSha(worktreeSha())
                .currency(ReviewCurrency.AFTER_LAST_PUSH)
                .branchPushedAt(null)
                .ciRead(new CiRead(CiCompleteness.COMPLETE, List.of()))
                .baselineRows(List.of())
                .baseResultSource(base)
                .baseHead(head())
                .headContainsBaseHead(false)
                .operatorPaths(List.of())
                .realizedFootprint(RealizedFootprint.resolved(List.of()))
                .askingVariantLeavesMergeToOperator(false)
                .evaluatedAt(instant())
                .lastEvaluatedAt(null);
    }

    @Test
    @DisplayName("an operator path naming a directory hands back with operator_path")
    void directoryOperatorPathHandsBack() {
        var child = "pm-core/secret/" + word() + ".java";
        var plain = BarrierEvaluator.evaluate(input().operatorPaths(List.of("pm-core/secret"))
                .realizedFootprint(RealizedFootprint.resolved(List.of(child))).build());
        var slashed = BarrierEvaluator.evaluate(input().operatorPaths(List.of("pm-core/secret/"))
                .realizedFootprint(RealizedFootprint.resolved(List.of(child))).build());

        assertAll("Directory operator path",
                () -> assertEquals(Kind.PASS_HAND_BACK, plain.kind(),
                        "the directory operator path hands back"),
                () -> assertEquals("operator_path", plain.gapCause().orElseThrow(),
                        "the gap cause names operator_path"),
                () -> assertEquals(Kind.PASS_HAND_BACK, slashed.kind(),
                        "the trailing slash names the same directory"));
    }

    @Test
    @DisplayName("a path sharing only a prefix with the directory passes")
    void sharedPrefixDoesNotMatch() {
        var cousin = "pm-core/secretary/" + word() + ".java";
        var outcome = BarrierEvaluator.evaluate(input().operatorPaths(List.of("pm-core/secret"))
                .realizedFootprint(RealizedFootprint.resolved(List.of(cousin))).build());

        assertAll("Shared prefix control",
                () -> assertEquals(Kind.PASS, outcome.kind(), "the shared prefix is no directory match"),
                () -> assertEquals(List.of(), outcome.operatorPathsMatched(),
                        "no matched path is listed"));
    }
}
