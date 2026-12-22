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

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The pure decisions of the merge sync: the push decision from the branch-sync-state probe, the explicit push lease
 * and the {@code merge.sync-base} decision of when a rebase is required and when a push or no action follows (Phase
 * Workflows § Merge Path item 3; Workflow DSL § Six-Stage Execution Contract, Stage 6; State Catalogue §
 * {@code git.check-branch-parity}).
 * <p>
 * Every input enters as a value: the probe state, the recorded push, the remote head, the changed paths on the base
 * and the realized footprint (or {@code unresolvable}). The explicit lease is the last recorded push or the remote head
 * a server rebase integrated, never the remote-tracking ref. The decisions read no git, no clock and no store.
 *
 * @since 0.1
 */
@UtilityClass
public class MergeSync {

    /** The one fallback state a stepped-out push decision enters. */
    public static final String HAND_BACK = "finalize.hand-back";

    /** The gap cause of a server step-out. */
    public static final String STEPPED_OUT_CAUSE = "stepped_out";

    /** The closed states of {@code git.branch-sync-state} (Workflow DSL § Stage 6). */
    public enum BranchSyncState {
        /** The remote branch holds {@code HEAD}. */
        SYNCED("synced"),
        /** The remote branch is an ancestor of {@code HEAD}. */
        AHEAD("ahead"),
        /** {@code HEAD} is an ancestor of the remote branch. */
        BEHIND("behind"),
        /** Neither is an ancestor of the other. */
        DIVERGED("diverged"),
        /** The branch has no recorded push. */
        NEVER_PUSHED("never_pushed"),
        /** The remote branch is absent and no provider evidence says the branch landed. */
        REMOTE_ABSENT_UNVERIFIED("remote_absent_unverified"),
        /** The remote branch is absent and the provider evidence says the branch landed. */
        REMOTE_ABSENT_LANDED("remote_absent_landed");

        private final String wireName;

        BranchSyncState(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the state */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a wire name
         * @return the state of that name; empty if none has it
         */
        public static Optional<BranchSyncState> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The closed push decisions of the push barrier (Workflow DSL § Stage 6). */
    public enum PushDecision {
        /** The branch has never been pushed: push and set upstream. */
        FIRST_PUSH("first_push"),
        /** A server rebase rewrote the branch: push with the explicit lease. */
        REWRITTEN_BY_REBASE("rewritten_by_rebase"),
        /** The remote branch is behind the local head: push. */
        REFIRE("refire"),
        /** The remote branch holds commits the plan lacks: rebase first. */
        SYNC_REQUIRED("sync_required"),
        /** The remote branch already holds {@code HEAD}. */
        SYNCED("synced"),
        /** The remote branch is absent because the branch landed. */
        LANDED("landed"),
        /** The remote state cannot be established. */
        PUSH_STATE_UNKNOWN("push_state_unknown");

        private final String wireName;

        PushDecision(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the decision */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed kinds of the {@code merge.sync-base} decision. */
    public enum SyncKind {
        /** Rebase the plan branch onto the base head. */
        REBASE("rebase"),
        /** Push the local head without a rebase. */
        PUSH("pushed"),
        /** The remote head is one the plan has not pushed. */
        FOREIGN_HEAD("foreign_head"),
        /** Neither a rebase nor a push is required. */
        NOT_REQUIRED("not_required");

        private final String wireName;

        SyncKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the kind */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed reasons of a required rebase. */
    public enum RebaseReason {
        /** The last dispatch was refused {@code behind}. */
        BEHIND_REFUSAL("behind"),
        /** The provider currently reports the branch behind. */
        PROVIDER_BEHIND("provider_behind"),
        /** The base changed a path of the plan's realized footprint. */
        FOOTPRINT_CHANGED("footprint_changed"),
        /** The gate entry followed a base that is no ancestor of {@code HEAD}. */
        FOLLOWED_BASE_NOT_ANCESTOR("followed_base_not_ancestor"),
        /** The barrier ended {@code baseline_cleared} on a base head that is no ancestor of {@code HEAD}. */
        BASELINE_CLEARED("baseline_cleared");

        private final String wireName;

        RebaseReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the reason */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The {@code merge.sync-base} decision.
     *
     * @param kind   the closed kind
     * @param reason the rebase reason; present only for {@code REBASE}
     * @since 0.1
     */
    public record SyncDecision(SyncKind kind, @Nullable RebaseReason reason) {

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if a rebase lacks its reason or another kind carries one
         */
        public SyncDecision {
            Objects.requireNonNull(kind, "kind");
            if (kind == SyncKind.REBASE && reason == null) {
                throw new IllegalArgumentException("a rebase decision names its reason");
            }
            if (kind != SyncKind.REBASE && reason != null) {
                throw new IllegalArgumentException("only a rebase decision carries a reason");
            }
        }

        /** @return whether the sync rebases */
        public boolean rebases() {
            return kind == SyncKind.REBASE;
        }
    }

    /**
     * The inputs of the {@code merge.sync-base} decision.
     *
     * @param refusedBehind          whether the last dispatch was refused {@code behind}
     * @param providerReportsBehind  whether the provider currently reports the branch behind
     * @param baseChangedPaths       the paths the base changed since the merge base
     * @param realizedFootprint      the realized footprint, or {@code unresolvable}
     * @param followedBaseNotAncestor whether the gate entry followed a base that is no ancestor of {@code HEAD}
     * @param baselineCleared        whether the barrier ended {@code baseline_cleared} on a base head no ancestor of
     *                               {@code HEAD}
     * @param baseIsAncestorOfHead   whether the base head is already an ancestor of {@code HEAD}
     * @param headSha                the local {@code HEAD}
     * @param lastRecordedPushSha    the commit of the last recorded push; {@code null} when none
     * @param remoteHeadSha          the head the provider reports for the pull request; {@code null} when unknown
     * @param remoteHeadIsAncestor   whether the reported remote head is an ancestor of {@code HEAD}
     * @since 0.1
     */
    @Builder
    public record SyncInput(boolean refusedBehind, boolean providerReportsBehind, Set<String> baseChangedPaths,
    RealizedFootprint realizedFootprint, boolean followedBaseNotAncestor, boolean baselineCleared,
    boolean baseIsAncestorOfHead, String headSha, @Nullable String lastRecordedPushSha,
    @Nullable String remoteHeadSha, boolean remoteHeadIsAncestor) {

        /**
         * @throws NullPointerException if a required component is null
         */
        public SyncInput {
            baseChangedPaths = Set.copyOf(Objects.requireNonNull(baseChangedPaths, "baseChangedPaths"));
            Objects.requireNonNull(realizedFootprint, "realizedFootprint");
            Objects.requireNonNull(headSha, "headSha");
        }
    }

    /**
     * The explicit push lease: the last recorded push, or the remote head a server rebase integrated, never the
     * remote-tracking ref.
     *
     * @param lastRecordedPushSha   the commit of the last recorded push; {@code null} when none
     * @param integratedRemoteHeadSha the remote head a server rebase integrated; {@code null} when none
     * @return the expected remote head of the leased push; empty when neither value exists (a first push)
     */
    public static Optional<String> pushLease(@Nullable String lastRecordedPushSha,
            @Nullable String integratedRemoteHeadSha) {
        if (integratedRemoteHeadSha != null && !integratedRemoteHeadSha.isBlank()) {
            return Optional.of(integratedRemoteHeadSha);
        }
        if (lastRecordedPushSha != null && !lastRecordedPushSha.isBlank()) {
            return Optional.of(lastRecordedPushSha);
        }
        return Optional.empty();
    }

    /**
     * Decides the push action from the probe state and the recorded push.
     *
     * @param state                  the probe state; {@code null} when the probe did not run
     * @param branchPushedAtSha      the commit of the last recorded push ({@code branch_pushed_at}); {@code null} when
     *                               the branch has never been pushed
     * @param lastPushIsAncestorOfHead whether the recorded last push is an ancestor of {@code HEAD}
     * @return the push decision
     */
    public static PushDecision decidePush(@Nullable BranchSyncState state, @Nullable String branchPushedAtSha,
            boolean lastPushIsAncestorOfHead) {
        if (branchPushedAtSha == null || branchPushedAtSha.isBlank()) {
            return PushDecision.FIRST_PUSH;
        }
        if (!lastPushIsAncestorOfHead) {
            return PushDecision.REWRITTEN_BY_REBASE;
        }
        if (state == null) {
            return PushDecision.PUSH_STATE_UNKNOWN;
        }
        return switch (state) {
            case AHEAD, NEVER_PUSHED -> PushDecision.REFIRE;
            case SYNCED -> PushDecision.SYNCED;
            case BEHIND, DIVERGED -> PushDecision.SYNC_REQUIRED;
            case REMOTE_ABSENT_LANDED -> PushDecision.LANDED;
            case REMOTE_ABSENT_UNVERIFIED -> PushDecision.PUSH_STATE_UNKNOWN;
        };
    }

    /**
     * The hand-back of a push decision that steps out: the fallback state and the gap of the plan.
     *
     * @param targetState  the state the engine routes to, {@code finalize.hand-back}
     * @param gapCause     the gap cause, {@code stepped_out}
     * @param stepOutCause the cause of the step-out, the wire name of the push decision
     * @since 0.1
     */
    public record PushStepOut(String targetState, String gapCause, String stepOutCause) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public PushStepOut {
            Objects.requireNonNull(targetState, "targetState");
            Objects.requireNonNull(gapCause, "gapCause");
            Objects.requireNonNull(stepOutCause, "stepOutCause");
        }
    }

    /**
     * The hand-back a push decision leads to. A remote state that cannot be established
     * ({@link PushDecision#PUSH_STATE_UNKNOWN}: the parity state {@code remote_absent_unverified} or a state the probe
     * does not recognise) is the server step-out of {@code git.commit_and_push}: the plan enters
     * {@code finalize.hand-back} with the gap {@code cause: stepped_out} and
     * {@code step_out_cause: push_state_unknown}, never {@code provider_refused}. Every other decision pushes, syncs
     * or is done and hands nothing back.
     *
     * @param decision the push decision
     * @return the hand-back of the decision; empty when the decision does not step out
     */
    public static Optional<PushStepOut> pushStepOut(PushDecision decision) {
        Objects.requireNonNull(decision, "decision");
        if (decision == PushDecision.PUSH_STATE_UNKNOWN) {
            return Optional.of(new PushStepOut(HAND_BACK, STEPPED_OUT_CAUSE, decision.wireName()));
        }
        return Optional.empty();
    }

    /**
     * Decides {@code merge.sync-base}: whether the plan branch rebases, pushes without a rebase, meets a foreign head
     * or needs neither.
     *
     * @param input the decision inputs
     * @return the sync decision
     */
    public static SyncDecision decideSync(SyncInput input) {
        Objects.requireNonNull(input, "input");
        if (isForeignHead(input)) {
            return new SyncDecision(SyncKind.FOREIGN_HEAD, null);
        }
        if (!input.baseIsAncestorOfHead()) {
            if (input.refusedBehind()) {
                return new SyncDecision(SyncKind.REBASE, RebaseReason.BEHIND_REFUSAL);
            }
            if (input.providerReportsBehind()) {
                return new SyncDecision(SyncKind.REBASE, RebaseReason.PROVIDER_BEHIND);
            }
            if (touchesFootprint(input)) {
                return new SyncDecision(SyncKind.REBASE, RebaseReason.FOOTPRINT_CHANGED);
            }
            if (input.followedBaseNotAncestor()) {
                return new SyncDecision(SyncKind.REBASE, RebaseReason.FOLLOWED_BASE_NOT_ANCESTOR);
            }
            if (input.baselineCleared()) {
                return new SyncDecision(SyncKind.REBASE, RebaseReason.BASELINE_CLEARED);
            }
        }
        if (input.lastRecordedPushSha() == null || !input.headSha().equals(input.lastRecordedPushSha())
                || (input.remoteHeadSha() != null && !input.remoteHeadSha().equals(input.headSha()))) {
            return new SyncDecision(SyncKind.PUSH, null);
        }
        return new SyncDecision(SyncKind.NOT_REQUIRED, null);
    }

    private static boolean isForeignHead(SyncInput input) {
        var remote = input.remoteHeadSha();
        return remote != null && !remote.equals(input.headSha())
                && !remote.equals(input.lastRecordedPushSha()) && !input.remoteHeadIsAncestor();
    }

    private static boolean touchesFootprint(SyncInput input) {
        if (input.baseChangedPaths().isEmpty()) {
            return false;
        }
        if (input.realizedFootprint() instanceof RealizedFootprint.Unresolvable) {
            return true;
        }
        var footprint = new LinkedHashSet<>(
                ((RealizedFootprint.Resolved) input.realizedFootprint()).paths());
        return input.baseChangedPaths().stream().anyMatch(footprint::contains);
    }
}
