/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import static de.planmarshall.workflow.engine.ReplanFixtures.AT;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.workflow.execute.BaselineRedSource.Proof;
import de.planmarshall.workflow.execute.VerifySweepVerdict.Constituent;
import de.planmarshall.workflow.execute.VerifySweepVerdict.Exit;
import de.planmarshall.workflow.execute.VerifySweepVerdict.Input;
import de.planmarshall.workflow.plan.VerificationScope;

/**
 * The verdict of the verify sweep ({@link VerifySweepVerdict}): the exits of {@code execute.verify-sweep} from the
 * fates of its constituents, with the baseline-red proof over an EasyMock double of {@link BaselineRedSource}.
 */
@EnableGeneratorController
@DisplayName("Verify sweep verdict")
class VerifySweepVerdictTest {

    // The verification steps of Phase 5 are the contract of the state catalogue.
    private static final String TESTS = "module-tests";

    private static final String QUALITY = "quality-gate";

    private static Constituent step(String gate, Outcome outcome, boolean passedPerDeliverable) {
        return new Constituent(gate, "maven", outcome, passedPerDeliverable, List.of());
    }

    private static VerificationScope.Decision scope(VerificationScope.Kind kind, List<String> modules,
            List<String> unclaimed) {
        return VerificationScope.Decision.builder().kind(kind).modules(modules).noModule(List.of())
                .unclaimed(unclaimed).widenedBy(List.of()).reason(ExecuteTestData.text()).build();
    }

    private static VerificationScope.Decision nothingToBuild() {
        return scope(VerificationScope.Kind.MODULES, List.of(), List.of());
    }

    private static Input.InputBuilder sweep(Constituent... constituents) {
        return Input.builder().constituents(List.of(constituents)).worktreeSha(ExecuteTestData.worktreeSha())
                .commitsAfterMergeBase(2).ledger(List.of());
    }

    static Stream<Arguments> exits() {
        return Stream.of(
                Arguments.of("every constituent green", sweep(step(TESTS, Outcome.SUCCEEDED, true),
                        step(QUALITY, Outcome.SUCCEEDED, false)), Exit.ALL_GREEN),
                Arguments.of("a red step that was green in every deliverable build", sweep(
                        step(TESTS, Outcome.FAILED, true), step(QUALITY, Outcome.SUCCEEDED, false)),
                        Exit.RED_INTERACTION),
                Arguments.of("a red step that no deliverable build ran", sweep(step(TESTS, Outcome.SUCCEEDED, true),
                        step(QUALITY, Outcome.FAILED, false)), Exit.RED),
                Arguments.of("an interaction beside another red step", sweep(step(TESTS, Outcome.FAILED, true),
                        step(QUALITY, Outcome.FAILED, false)), Exit.RED),
                Arguments.of("an interaction in a plan of one commit", sweep(step(TESTS, Outcome.FAILED, true))
                        .commitsAfterMergeBase(1), Exit.RED),
                Arguments.of("an interaction the relocation override widened", sweep(
                        step(TESTS, Outcome.FAILED, true)).relocationOverride(true), Exit.RED),
                Arguments.of("a sweep without a constituent and without a scope decision", sweep(), Exit.RED),
                Arguments.of("an empty sweep whose scope builds nothing", sweep().scope(nothingToBuild()),
                        Exit.ALL_GREEN),
                Arguments.of("an empty sweep whose scope names a module", sweep().scope(scope(
                        VerificationScope.Kind.MODULES, List.of(ExecuteTestData.text()), List.of())), Exit.RED),
                Arguments.of("an empty sweep whose scope leaves a path unclaimed", sweep().scope(scope(
                        VerificationScope.Kind.MODULES, List.of(), List.of(ExecuteTestData.text()))), Exit.RED),
                Arguments.of("an empty sweep over the whole tree", sweep().scope(scope(
                        VerificationScope.Kind.WHOLE_TREE, List.of(), List.of())), Exit.RED),
                Arguments.of("an empty sweep whose scope is not known", sweep().scope(scope(
                        VerificationScope.Kind.INDETERMINATE, List.of(), List.of())), Exit.RED),
                Arguments.of("an empty sweep of a refused build map", sweep().scope(scope(
                        VerificationScope.Kind.REFUSED, List.of(), List.of())), Exit.RED),
                Arguments.of("an empty sweep of a stale tree", sweep().scope(nothingToBuild()).staleTree(true),
                        Exit.RED),
                Arguments.of("a cancelled empty sweep", sweep().scope(nothingToBuild()).cancelled(true),
                        Exit.CANCELLED),
                Arguments.of("a red step beside a scope that builds nothing", sweep(
                        step(TESTS, Outcome.FAILED, false)).scope(nothingToBuild()), Exit.RED),
                Arguments.of("a green sweep of a stale tree", sweep(step(TESTS, Outcome.SUCCEEDED, true))
                        .staleTree(true), Exit.RED),
                Arguments.of("a sweep the server or the operator cancelled", sweep(
                        step(TESTS, Outcome.SUCCEEDED, true)).cancelled(true), Exit.CANCELLED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("exits")
    @DisplayName("each exit follows the table of constituent fates")
    void exitFollowsTheTable(String name, Input.InputBuilder given, Exit expected) {
        var verdict = VerifySweepVerdict.of(given.build(), null);

        assertAll(name,
                () -> assertEquals(expected, verdict.exit(), "The sweep ends with the exit of the table"),
                () -> assertEquals(expected == Exit.RED || expected == Exit.CANCELLED
                                ? Optional.of(RemediationCause.SWEEP) : Optional.empty(), verdict.remediationCause(),
                        "Only red and cancelled write the cause sweep"),
                () -> assertEquals(expected == Exit.RED || expected == Exit.RED_INTERACTION,
                        verdict.triageRequired(), "A red sweep asks for triage"));
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.class, names = {"SUCCEEDED", "FAILED"}, mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a constituent that ended without a verdict is red, never green and never an interaction")
    void constituentWithoutAVerdictIsRed(Outcome unjudged) {
        var verdict = VerifySweepVerdict.of(sweep(step(TESTS, unjudged, true)).build(), null);

        assertAll("The constituent without a verdict",
                () -> assertEquals(Exit.RED, verdict.exit(), "The sweep should be red"),
                () -> assertEquals(List.of(TESTS), verdict.charged(), "The step is charged to the plan"),
                () -> assertTrue(verdict.triageRequired(), "The red asks for triage"));
    }

    @Test
    @DisplayName("a red constituent the baseline already shows is charged to nobody and degrades the verdict")
    void baselineRedIsChargedToNobody() {
        var given = sweep(step(TESTS, Outcome.FAILED, false)).build();
        BaselineRedSource baseline = createMock(BaselineRedSource.class);
        expect(baseline.proof(TESTS, given.worktreeSha())).andReturn(Proof.BASELINE_ONLY);
        replay(baseline);

        var verdict = VerifySweepVerdict.of(given, baseline);

        assertAll("The baseline-red constituent",
                () -> assertEquals(Exit.ALL_GREEN, verdict.exit(), "The sweep should be all green"),
                () -> assertTrue(verdict.charged().isEmpty(), "Nothing is charged to the plan"),
                () -> assertEquals(List.of(TESTS), verdict.baselineRed(), "The baseline failure is listed"),
                // degraded is the assurance verdict of the store schema
                () -> assertEquals("degraded", verdict.assuranceVerdict(), "The verdict is degraded"),
                () -> assertTrue(verdict.triageRequired(), "The baseline failure asks for triage"),
                () -> assertTrue(verdict.remediationCause().isEmpty(), "No remediation cause is written"));
    }

    @Test
    @DisplayName("the same failure absent from the baseline is charged to the plan (matched control)")
    void sameFailureOutsideTheBaselineIsCharged() {
        var given = sweep(step(TESTS, Outcome.FAILED, false)).build();
        BaselineRedSource baseline = createMock(BaselineRedSource.class);
        expect(baseline.proof(TESTS, given.worktreeSha())).andReturn(Proof.PLAN_CAUSED);
        replay(baseline);

        var verdict = VerifySweepVerdict.of(given, baseline);

        assertAll("The plan-caused constituent",
                () -> assertEquals(Exit.RED, verdict.exit(), "The sweep should be red"),
                () -> assertEquals(List.of(TESTS), verdict.charged(), "The step is charged to the plan"),
                // full is the assurance verdict of the store schema
                () -> assertEquals("full", verdict.assuranceVerdict(), "The verdict is not degraded"),
                () -> assertTrue(verdict.baselineRed().isEmpty(), "No baseline failure is listed"));
    }

    private static ChangeLedgerRecord baselineRow(String gate, String worktreeSha) {
        return ExecuteTestData.baselineRow(gate, worktreeSha, AT);
    }

    @Test
    @DisplayName("a build row of the gate recorded after the proof ends the fallback")
    void laterBuildRowEndsTheProof() {
        var sha = ExecuteTestData.worktreeSha();
        var rebuilt = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(sha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(TESTS).buildSystem("maven")
                .outcome(Outcome.FAILED).recordedAt(AT).build();
        var given = sweep(step(TESTS, Outcome.FAILED, false)).worktreeSha(sha)
                .ledger(List.of(baselineRow(TESTS, sha), rebuilt)).build();

        assertEquals(Exit.RED, VerifySweepVerdict.of(given, null).exit(), "The later failed build is charged");
    }

    @Test
    @DisplayName("a failed row of another or an unmeasured tree, and a red module, end the proof before them")
    void laterFailedRowOfAnyTreeEndsTheProof() {
        var sha = ExecuteTestData.worktreeSha();
        var proof = baselineRow(TESTS, sha);
        var failed = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(ExecuteTestData.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(TESTS).buildSystem("maven")
                .outcome(Outcome.FAILED).recordedAt(AT).build();
        var module = failed.toBuilder().worktreeSha(sha).modules(List.of(ExecuteTestData.text())).build();
        var given = sweep(step(TESTS, Outcome.FAILED, false)).worktreeSha(sha).ledger(List.of(proof)).build();

        assertAll("The failed row after the proof",
                () -> assertEquals(List.of(), chargedAfter(given, proof), "The proof alone charges nobody"),
                () -> assertEquals(List.of(TESTS), chargedAfter(given, proof, failed),
                        "A failed row of another tree ends the proof"),
                () -> assertEquals(List.of(TESTS), chargedAfter(given, proof, ExecuteTestData.unmeasured(failed)),
                        "A failed row of an unmeasured tree ends it"),
                () -> assertEquals(List.of(TESTS), chargedAfter(given, proof, module),
                        "A failed row of one module ends the proof"));
    }

    private static List<String> chargedAfter(Input given, ChangeLedgerRecord... rows) {
        return VerifySweepVerdict.of(given.toBuilder().ledger(List.of(rows)).build(), null).charged();
    }

    @Test
    @DisplayName("without a handed-in proof the recorded baseline_red row of the same tree is the fallback")
    void recordedRowIsTheFallback() {
        var sha = ExecuteTestData.worktreeSha();
        var bound = sweep(step(TESTS, Outcome.FAILED, false)).worktreeSha(sha)
                .ledger(List.of(baselineRow(TESTS, sha))).build();
        var otherTree = bound.toBuilder().ledger(List.of(baselineRow(TESTS, ExecuteTestData.worktreeSha()))).build();
        var otherGate = bound.toBuilder().ledger(List.of(baselineRow(QUALITY, sha))).build();
        BaselineRedSource unproven = createMock(BaselineRedSource.class);
        expect(unproven.proof(TESTS, sha)).andReturn(Proof.NOT_PROVEN);
        replay(unproven);

        assertAll("The recorded baseline row",
                () -> assertEquals(Exit.ALL_GREEN, VerifySweepVerdict.of(bound, null).exit(),
                        "The row of the same tree and gate passes"),
                () -> assertEquals(Exit.ALL_GREEN, VerifySweepVerdict.of(bound, unproven).exit(),
                        "A source without a proof falls back to it"),
                () -> assertEquals(Exit.RED, VerifySweepVerdict.of(otherTree, null).exit(),
                        "A row of another tree proves nothing"),
                () -> assertEquals(Exit.RED, VerifySweepVerdict.of(otherGate, null).exit(),
                        "A row of another gate proves nothing"));
    }

    @Test
    @DisplayName("a recorded proof of a module-scoped run covers the modules it names and never a wider run")
    void narrowerProofDoesNotCoverAWiderRun() {
        var sha = ExecuteTestData.worktreeSha();
        var module = ExecuteTestData.text();
        var whole = step(TESTS, Outcome.FAILED, false);
        var narrow = whole.toBuilder().modules(List.of(module)).build();
        var ledger = List.of(baselineRow(TESTS, sha).toBuilder().modules(List.of(module)).build());

        assertAll("The scope of the recorded proof",
                () -> assertEquals(Exit.ALL_GREEN, VerifySweepVerdict.of(sweep(narrow).worktreeSha(sha)
                        .ledger(ledger).build(), null).exit(), "The run of the same module passes"),
                () -> assertEquals(Exit.RED, VerifySweepVerdict.of(sweep(whole).worktreeSha(sha)
                        .ledger(ledger).build(), null).exit(), "The run of the whole tree is charged"));
    }

    @Test
    @DisplayName("a baseline proof never turns a constituent without a verdict or a stale tree green")
    void baselineNeverCoversAMissingVerdict() {
        var kind = Generators.fixedValues(Outcome.CANCELLED, Outcome.INDETERMINATE, Outcome.TIMED_OUT).next();
        var sha = ExecuteTestData.worktreeSha();
        var unjudged = sweep(step(TESTS, kind, false)).worktreeSha(sha).ledger(List.of(baselineRow(TESTS, sha)))
                .build();
        var stale = sweep(step(TESTS, Outcome.FAILED, false)).worktreeSha(sha).staleTree(true)
                .ledger(List.of(baselineRow(TESTS, sha))).build();

        assertAll("The limits of the baseline rule",
                () -> assertEquals(Exit.RED, VerifySweepVerdict.of(unjudged, null).exit(),
                        "A missing verdict stays red"),
                () -> assertNotEquals(Exit.ALL_GREEN, VerifySweepVerdict.of(stale, null).exit(),
                        "A stale tree is never all_green"),
                () -> assertFalse(VerifySweepVerdict.of(stale, null).charged().contains(TESTS),
                        "The baseline failure is still not charged"));
    }
}
