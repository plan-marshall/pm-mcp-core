/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.OutcomeReason;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.provider.git.GitOperations;
import de.planmarshall.provider.git.GitOperations.CommitInfo;
import de.planmarshall.provider.git.GitOperations.MergeBaseInput;
import de.planmarshall.provider.git.GitOperations.RemoteInput;

/**
 * {@code git.branch-sync-state}: classifies the plan's recorded branch against the remote branch, fetching the remote
 * ref first (Workflow DSL § Six-Stage Execution Contract, Stage 6; State Catalogue § {@code git.check-branch-parity}).
 * <p>
 * The probe classifies the recorded branch name, never the ambient {@code HEAD} of the checkout: it fetches the remote
 * ref under the recorded branch name, resolves the local branch and the fetched remote branch, and compares them with
 * the merge-base operation of {@link GitOperations}. The closed states are {@code synced} (the remote branch holds
 * {@code HEAD}), {@code ahead} (the remote branch is an ancestor of {@code HEAD}), {@code behind} ({@code HEAD} is an
 * ancestor of the remote branch), {@code diverged} (neither is an ancestor of the other), {@code never_pushed} (the
 * branch has no recorded push), {@code remote_absent_unverified} (the remote branch is absent and no provider evidence
 * says it landed) and {@code remote_absent_landed} (the remote branch is absent and the caller supplied the provider
 * evidence that the pull request merged). A failed fetch or a revision that cannot be resolved ends
 * {@code failed} with a closed reason.
 * <p>
 * Specification: {@code doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc} (Stage 6) and
 * {@code doc/specification/state-catalogue/05-git-commit-and-push.adoc} ({@code git.check-branch-parity}).
 *
 * @since 0.1
 */
public final class GitBranchSyncStatePrimitive
        implements Primitive<GitBranchSyncStatePrimitive.Params, GitBranchSyncStatePrimitive.Outcome> {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "git.branch-sync-state";

    /** The state of the classification in the result facts. */
    public static final String STATE_FACT = "state";

    /** The local head commit of the classification in the result facts. */
    public static final String HEAD_FACT = "head_sha";

    /** The remote head commit of the classification in the result facts, when the remote branch exists. */
    public static final String REMOTE_FACT = "remote_sha";

    private static final String REF_HEADS = "refs/heads/";
    private static final String REF_REMOTES = "refs/remotes/";
    private static final String GIT_OUTCOME_FACT = "git_outcome";

    private final GitOperations git;

    /**
     * @param git the git contract the probe reads through
     */
    public GitBranchSyncStatePrimitive(GitOperations git) {
        this.git = Objects.requireNonNull(git, "git");
    }

    @Override
    public String id() {
        return PRIMITIVE_ID;
    }

    @Override
    public Class<Params> parameterType() {
        return Params.class;
    }

    @Override
    public Class<Outcome> outcomeType() {
        return Outcome.class;
    }

    @Override
    public AwaitedEvent awaitedEvent() {
        return AwaitedEvent.NONE;
    }

    @Override
    public PrimitiveResult<Outcome> execute(WorkflowExecutionContext context, Params parameters) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(parameters, "parameters");
        var root = parameters.root();
        var remote = parameters.remote();
        var branch = parameters.branchName();
        var fetched = git.fetch(new RemoteInput(root, remote,
                List.of(REF_HEADS + branch + ":" + REF_REMOTES + remote + "/" + branch), null));
        if (fetched.outcome() != GitOutcome.OK) {
            return failed(Reason.FETCH_FAILED, Map.of(GIT_OUTCOME_FACT, fetched.outcome().name()));
        }
        var local = headOf(root, REF_HEADS + branch);
        if (local.failed() || local.head() == null) {
            return failed(Reason.RESOLVE_FAILED, Map.of("revision", REF_HEADS + branch));
        }
        var localHead = local.head();
        if (parameters.branchPushedAtSha() == null) {
            return state(Outcome.NEVER_PUSHED, localHead, null);
        }
        var remoteHead = headOf(root, REF_REMOTES + remote + "/" + branch);
        if (remoteHead.failed()) {
            return failed(Reason.RESOLVE_FAILED, Map.of("revision", REF_REMOTES + remote + "/" + branch));
        }
        if (remoteHead.head() == null) {
            var outcome = parameters.landedEvidence() ? Outcome.REMOTE_ABSENT_LANDED
                    : Outcome.REMOTE_ABSENT_UNVERIFIED;
            return state(outcome, localHead, null);
        }
        var remoteHeadSha = remoteHead.head();
        if (localHead.equals(remoteHeadSha)) {
            return state(Outcome.SYNCED, localHead, remoteHeadSha);
        }
        var base = git.mergeBase(new MergeBaseInput(root, localHead, remoteHeadSha));
        if (base.outcome() != GitOutcome.OK) {
            if (base.outcome() == GitOutcome.CONFLICT) {
                return state(Outcome.DIVERGED, localHead, remoteHeadSha);
            }
            return failed(Reason.MERGE_BASE_FAILED, Map.of(GIT_OUTCOME_FACT, base.outcome().name()));
        }
        var mergeBase = base.value();
        if (Objects.equals(mergeBase, remoteHeadSha)) {
            return state(Outcome.AHEAD, localHead, remoteHeadSha);
        }
        if (Objects.equals(mergeBase, localHead)) {
            return state(Outcome.BEHIND, localHead, remoteHeadSha);
        }
        return state(Outcome.DIVERGED, localHead, remoteHeadSha);
    }

    private Lookup headOf(Path root, String revision) {
        GitResult<List<CommitInfo>> log = git.log(root, revision, 1);
        if (log.outcome() == GitOutcome.OK && log.value() != null && !log.value().isEmpty()) {
            return new Lookup(false, log.value().getFirst().id());
        }
        if (log.outcome() == GitOutcome.NOT_FOUND) {
            return new Lookup(false, null);
        }
        return new Lookup(true, null);
    }

    /** The outcome of one revision lookup: a read failure is kept apart from a confirmed absent revision. */
    private record Lookup(boolean failed, @Nullable String head) {
    }

    private static PrimitiveResult<Outcome> state(Outcome outcome, String headSha, @Nullable String remoteSha) {
        var facts = new LinkedHashMap<String, Object>();
        facts.put(STATE_FACT, outcome.wireName());
        facts.put(HEAD_FACT, headSha);
        if (remoteSha != null) {
            facts.put(REMOTE_FACT, remoteSha);
        }
        return new PrimitiveResult<>(outcome, facts, null);
    }

    private static PrimitiveResult<Outcome> failed(Reason reason, Map<String, Object> facts) {
        return new PrimitiveResult<>(Outcome.FAILED, facts, null, reason);
    }

    /**
     * The inputs of the probe.
     *
     * @param root              the worktree root
     * @param remote            the configured remote, for example {@code origin}
     * @param branchName        the plan's recorded branch name, never the ambient {@code HEAD}
     * @param branchPushedAtSha the commit of the last recorded push ({@code branch_pushed_at}); {@code null} when the
     *                          branch has never been pushed
     * @param landedEvidence    whether the provider evidence says the branch landed (a merged pull request for the
     *                          head branch); only consulted when the remote branch is absent
     * @since 0.1
     */
    @Builder
    public record Params(Path root, String remote, String branchName, @Nullable String branchPushedAtSha,
    boolean landedEvidence) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the remote or the branch name is blank
         */
        public Params {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(remote, "remote");
            Objects.requireNonNull(branchName, "branchName");
            if (remote.isBlank() || branchName.isBlank()) {
                throw new IllegalArgumentException("remote and branchName must not be blank");
            }
        }
    }

    /**
     * The outcomes of {@code git.branch-sync-state}: the closed classification states plus {@code failed}.
     *
     * @since 0.1
     */
    public enum Outcome implements PrimitiveOutcome {

        /** The remote branch holds {@code HEAD}. */
        SYNCED("synced", OutcomeClass.SUCCESS),
        /** The remote branch is an ancestor of {@code HEAD}: the plan has commits to push. */
        AHEAD("ahead", OutcomeClass.SUCCESS),
        /** {@code HEAD} is an ancestor of the remote branch: the remote holds commits the plan's branch lacks. */
        BEHIND("behind", OutcomeClass.SUCCESS),
        /** Neither the remote branch nor {@code HEAD} is an ancestor of the other. */
        DIVERGED("diverged", OutcomeClass.SUCCESS),
        /** The branch has no recorded push. */
        NEVER_PUSHED("never_pushed", OutcomeClass.SUCCESS),
        /** The remote branch is absent and no provider evidence says the branch landed. */
        REMOTE_ABSENT_UNVERIFIED("remote_absent_unverified", OutcomeClass.SUCCESS),
        /** The remote branch is absent and the provider evidence says the branch landed. */
        REMOTE_ABSENT_LANDED("remote_absent_landed", OutcomeClass.SUCCESS),
        /** The probe could not classify the branch; the {@link Reason} says why. */
        FAILED("failed", OutcomeClass.FAILURE) {

            @Override
            public Optional<Class<? extends OutcomeReason>> reasonType() {
                return Optional.of(Reason.class);
            }
        };

        private final String wireName;

        private final OutcomeClass outcomeClass;

        Outcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }

        /**
         * @param wireName the name of a state
         * @return the outcome of that name; empty if none has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The closed reason of {@link Outcome#FAILED}.
     *
     * @since 0.1
     */
    public enum Reason implements OutcomeReason {

        /** The fetch of the remote ref failed. */
        FETCH_FAILED("fetch_failed"),
        /** The local branch revision could not be resolved. */
        RESOLVE_FAILED("resolve_failed"),
        /** The merge-base operation failed. */
        MERGE_BASE_FAILED("merge_base_failed");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }
}
