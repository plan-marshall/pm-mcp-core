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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.MergeSync.BranchSyncState;
import de.planmarshall.workflow.finalize.MergeSync.PushDecision;
import de.planmarshall.workflow.finalize.MergeSync.RebaseReason;
import de.planmarshall.workflow.finalize.MergeSync.SyncDecision;
import de.planmarshall.workflow.finalize.MergeSync.SyncInput;
import de.planmarshall.workflow.finalize.MergeSync.SyncKind;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The merge sync decisions: the push decision per probe state, the explicit lease after an integrated foreign head
 * and the {@code merge.sync-base} decision with its control.
 */
@EnableGeneratorController
@DisplayName("MergeSync")
class MergeSyncTest {

    private static final String HEAD = "a".repeat(40);
    private static final String REMOTE = "b".repeat(40);
    private static final String LAST = "c".repeat(40);

    @Test
    @DisplayName("every probe state maps to its push decision")
    void everyProbeStateMapsToPushDecision() {
        assertAll("push decisions",
                () -> assertEquals(PushDecision.FIRST_PUSH, MergeSync.decidePush(BranchSyncState.NEVER_PUSHED, null, true),
                        "an unset recorded push is a first push"),
                () -> assertEquals(PushDecision.REWRITTEN_BY_REBASE,
                        MergeSync.decidePush(BranchSyncState.SYNCED, LAST, false),
                        "a recorded push that is no ancestor means a rewrite"),
                () -> assertEquals(PushDecision.REFIRE, MergeSync.decidePush(BranchSyncState.AHEAD, LAST, true),
                        "ahead refires the push"),
                () -> assertEquals(PushDecision.REFIRE, MergeSync.decidePush(BranchSyncState.NEVER_PUSHED, LAST, true),
                        "never_pushed refires without a pull request"),
                () -> assertEquals(PushDecision.SYNCED, MergeSync.decidePush(BranchSyncState.SYNCED, LAST, true),
                        "a synced branch stays synced"),
                () -> assertEquals(PushDecision.SYNC_REQUIRED, MergeSync.decidePush(BranchSyncState.BEHIND, LAST, true),
                        "behind requires a sync"),
                () -> assertEquals(PushDecision.SYNC_REQUIRED,
                        MergeSync.decidePush(BranchSyncState.DIVERGED, LAST, true), "diverged requires a sync"),
                () -> assertEquals(PushDecision.LANDED,
                        MergeSync.decidePush(BranchSyncState.REMOTE_ABSENT_LANDED, LAST, true),
                        "a landed branch reports landed"),
                () -> assertEquals(PushDecision.PUSH_STATE_UNKNOWN,
                        MergeSync.decidePush(BranchSyncState.REMOTE_ABSENT_UNVERIFIED, LAST, true),
                        "an unverified absent branch is unknown"));
    }

    @Test
    @DisplayName("the lease is the last recorded push or the integrated foreign head")
    void explicitLease() {
        assertAll("explicit lease",
                () -> assertEquals(Optional.of(LAST), MergeSync.pushLease(LAST, null),
                        "the last recorded push is the lease"),
                () -> assertEquals(Optional.of(REMOTE), MergeSync.pushLease(LAST, REMOTE),
                        "an integrated remote head is the lease"),
                () -> assertTrue(MergeSync.pushLease(null, null).isEmpty(),
                        "a first push takes no lease"));
    }

    @Test
    @DisplayName("the sync decisions cover every rebase reason, the push, a foreign head and the control")
    void syncDecisions() {
        var behind = sync().refusedBehind(true).build();
        var providerBehind = sync().providerReportsBehind(true).build();
        var footprint = sync().baseChangedPaths(Set.of("src/A.java")).build();
        var unresolvable = sync().baseChangedPaths(Set.of("src/A.java"))
                .realizedFootprint(RealizedFootprint.unresolvable()).build();
        var followed = sync().followedBaseNotAncestor(true).build();
        var baseline = sync().baselineCleared(true).build();
        var push = sync().headSha(HEAD).lastRecordedPushSha(LAST).build();
        var foreign = sync().remoteHeadSha(REMOTE).remoteHeadIsAncestor(false).build();
        var notRequired = sync().build();
        var baseAncestor = sync().refusedBehind(true).baseIsAncestorOfHead(true).build();

        assertAll("sync decisions",
                () -> assertEquals(new SyncDecision(SyncKind.REBASE, RebaseReason.BEHIND_REFUSAL),
                        MergeSync.decideSync(behind), "a behind refusal rebases"),
                () -> assertEquals(new SyncDecision(SyncKind.REBASE, RebaseReason.PROVIDER_BEHIND),
                        MergeSync.decideSync(providerBehind), "a provider behind report rebases"),
                () -> assertEquals(new SyncDecision(SyncKind.REBASE, RebaseReason.FOOTPRINT_CHANGED),
                        MergeSync.decideSync(footprint), "a footprint change rebases"),
                () -> assertEquals(new SyncDecision(SyncKind.REBASE, RebaseReason.FOOTPRINT_CHANGED),
                        MergeSync.decideSync(unresolvable), "an unresolvable footprint fails closed to a rebase"),
                () -> assertEquals(new SyncDecision(SyncKind.REBASE, RebaseReason.FOLLOWED_BASE_NOT_ANCESTOR),
                        MergeSync.decideSync(followed), "a followed non-ancestor base rebases"),
                () -> assertEquals(new SyncDecision(SyncKind.REBASE, RebaseReason.BASELINE_CLEARED),
                        MergeSync.decideSync(baseline), "baseline_cleared rebases"),
                () -> assertEquals(SyncKind.PUSH, MergeSync.decideSync(push).kind(),
                        "a local head differing from the recorded push pushes"),
                () -> assertEquals(SyncKind.FOREIGN_HEAD, MergeSync.decideSync(foreign).kind(),
                        "a remote head the plan has not pushed is a foreign head"),
                () -> assertEquals(SyncKind.NOT_REQUIRED, MergeSync.decideSync(notRequired).kind(),
                        "an unchanged head and base need nothing"),
                () -> assertEquals(SyncKind.NOT_REQUIRED, MergeSync.decideSync(baseAncestor).kind(),
                        "a base that is already an ancestor is never rebased"));
        assertFalse(new SyncDecision(SyncKind.NOT_REQUIRED, null).rebases(), "not_required does not rebase");
    }

    @Test
    @DisplayName("the control: checks_failed on an in-sync branch with an unchanged footprint is not_required")
    void checksFailedControl() {
        var input = SyncInput.builder().refusedBehind(false).baseChangedPaths(Set.of("README.md"))
                .realizedFootprint(RealizedFootprint.resolved(List.of("src/A.java")))
                .baseIsAncestorOfHead(false).headSha(HEAD).lastRecordedPushSha(HEAD).remoteHeadSha(HEAD)
                .build();

        var decision = MergeSync.decideSync(input);

        assertEquals(SyncKind.NOT_REQUIRED, decision.kind(),
                "an unrelated base change needs no rebase");
        assertFalse(decision.rebases(), "not_required does not rebase");
    }

    private static SyncInput.SyncInputBuilder sync() {
        return SyncInput.builder().refusedBehind(false).baseChangedPaths(Set.of())
                .realizedFootprint(RealizedFootprint.resolved(List.of("src/A.java")))
                .followedBaseNotAncestor(false).baselineCleared(false).baseIsAncestorOfHead(false)
                .headSha(HEAD).lastRecordedPushSha(HEAD).remoteHeadSha(HEAD).remoteHeadIsAncestor(true);
    }

    @Test
    @DisplayName("push_state_unknown hands the plan back stepped_out with step_out_cause push_state_unknown")
    void pushStateUnknownStepsOut() {
        var recorded = WorkflowGenerators.commitShas().next();
        var unverified = MergeSync.decidePush(BranchSyncState.REMOTE_ABSENT_UNVERIFIED, recorded, true);
        var unrecognised = MergeSync.decidePush(null, recorded, true);

        var handBack = MergeSync.pushStepOut(unverified).orElseThrow();

        // The state id, the gap cause and the step-out cause are the contract of State Catalogue, finalize.push.
        assertAll("the push_state_unknown hand-back",
                () -> assertEquals(PushDecision.PUSH_STATE_UNKNOWN, unverified,
                        "remote_absent_unverified is push_state_unknown"),
                () -> assertEquals(PushDecision.PUSH_STATE_UNKNOWN, unrecognised,
                        "an unrecognised state is push_state_unknown"),
                () -> assertEquals("finalize.hand-back", handBack.targetState(),
                        "the step-out enters finalize.hand-back"),
                () -> assertEquals("stepped_out", handBack.gapCause(), "the gap cause is stepped_out"),
                () -> assertEquals("push_state_unknown", handBack.stepOutCause(),
                        "the step-out cause is push_state_unknown"),
                () -> assertEquals(MergeSync.pushStepOut(unrecognised), MergeSync.pushStepOut(unverified),
                        "both unknown states hand back alike"));
    }

    @ParameterizedTest
    @EnumSource(value = PushDecision.class, mode = EnumSource.Mode.EXCLUDE, names = "PUSH_STATE_UNKNOWN")
    @DisplayName("a push decision that pushes, syncs or is done hands nothing back")
    void otherPushDecisionsDoNotStepOut(PushDecision decision) {
        assertTrue(MergeSync.pushStepOut(decision).isEmpty(), "only an unknown push state steps out");
    }
}
