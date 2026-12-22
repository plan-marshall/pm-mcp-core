/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The post-merge resync of the epic branch (Model Work § Epic Landing): after the landing merged, fetch and
 * make a merge commit of the new default branch into the epic branch inside the shared epic worktree, keeping the
 * worktree and every post-snapshot ledger write. A reset of the branch, a rebase and a creation of the branch are
 * refused by construction; the operation set carries only the fetch and the merge.
 * <p>
 * The server never moves the primary checkout: when the primary checkout has the default branch checked out and is
 * behind the merged landing, {@link #primaryCheckoutBehind} answers the fact that names {@code git pull} for the
 * operator, and nothing else.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicBranchResync {

    /** The refusal of a reset of the epic branch. */
    public static final String RESET_REFUSED = "reset_refused";

    /** The refusal of a rebase of the epic branch. */
    public static final String REBASE_REFUSED = "rebase_refused";

    /** The refusal of a recreation of the epic branch. */
    public static final String RECREATE_REFUSED = "recreate_refused";

    /** The command the operator runs on the primary checkout when it is behind. */
    public static final String PRIMARY_CHECKOUT_COMMAND = "git pull";

    private static final String DEFAULT_BRANCH = "defaultBranch";

    /**
     * The inputs of one post-merge resync.
     *
     * @param defaultBranch      the project's default branch
     * @param epicBranch         the fixed epic branch
     * @param landedHead         the default branch's head after the merged landing
     * @param epicBranchHead     the epic branch head the resync starts from
     * @param postSnapshotPaths  the paths the post-snapshot ledger writes touched
     */
    @Builder
    public record Request(String defaultBranch, String epicBranch, String landedHead, String epicBranchHead,
    List<String> postSnapshotPaths) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Request {
            Objects.requireNonNull(defaultBranch, DEFAULT_BRANCH);
            Objects.requireNonNull(epicBranch, "epicBranch");
            Objects.requireNonNull(landedHead, "landedHead");
            Objects.requireNonNull(epicBranchHead, "epicBranchHead");
            postSnapshotPaths = List.copyOf(Objects.requireNonNull(postSnapshotPaths, "postSnapshotPaths"));
        }
    }

    /** The operations the resync may perform; reset, rebase and recreate are not among them. */
    public enum Operation {
        /** Fetch the default branch. */
        FETCH(null),
        /** Make a merge commit of the new default branch into the epic branch inside the worktree. */
        MERGE_DEFAULT_INTO_EPIC(null),
        /** A reset of the epic branch: refused by construction. */
        RESET(RESET_REFUSED),
        /** A rebase of the epic branch: refused by construction. */
        REBASE(REBASE_REFUSED),
        /** A recreation of the epic branch: refused by construction. */
        RECREATE(RECREATE_REFUSED);

        private final @Nullable String refusalReason;

        Operation(@Nullable String refusalReason) {
            this.refusalReason = refusalReason;
        }

        /** @return whether the operation belongs to the resync plan */
        public boolean inResync() {
            return refusalReason == null;
        }

        /** @return the refusal reason of an operation outside the resync, or {@code null} for a planned one */
        public @Nullable String refusalReason() {
            return refusalReason;
        }
    }

    /**
     * The decision over one operation: allowed, or refused with a named reason.
     *
     * @since 0.1
     */
    public sealed interface Decision permits Decision.Allowed, Decision.Refused {

        /**
         * The operation is part of the resync.
         *
         * @param operation the allowed operation
         */
        record Allowed(Operation operation) implements Decision {
        }

        /**
         * The operation is refused by construction.
         *
         * @param reason the refusal code
         */
        record Refused(String reason) implements Decision {
        }
    }

    /**
     * The resync plan: fetch, then the merge commit of the new default branch into the epic branch.
     *
     * @param steps                  the operations, in order
     * @param keepsWorktree          always {@code true}: the worktree is kept
     * @param keepsPostSnapshotWrites always {@code true}: the post-snapshot writes are kept
     * @param postSnapshotPaths      the post-snapshot paths the resync keeps
     * @param defaultBranch          the default branch merged into the epic branch
     * @param epicBranch             the epic branch
     * @param mergeFirstParent       the epic branch head the merge commit keeps as its first parent
     * @param mergeSecondParent      the landed default branch head merged into the epic branch
     */
    @Builder
    public record ResyncPlan(List<Operation> steps, boolean keepsWorktree, boolean keepsPostSnapshotWrites,
    List<String> postSnapshotPaths, String defaultBranch, String epicBranch, String mergeFirstParent,
    String mergeSecondParent) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ResyncPlan {
            steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
            postSnapshotPaths = List.copyOf(Objects.requireNonNull(postSnapshotPaths, "postSnapshotPaths"));
            Objects.requireNonNull(defaultBranch, DEFAULT_BRANCH);
            Objects.requireNonNull(epicBranch, "epicBranch");
            Objects.requireNonNull(mergeFirstParent, "mergeFirstParent");
            Objects.requireNonNull(mergeSecondParent, "mergeSecondParent");
        }
    }

    /**
     * What the primary checkout shows for the behind fact.
     *
     * @param checkedOutBranch              the branch checked out in the primary checkout, or {@code null} when detached
     * @param defaultBranch                 the project's default branch
     * @param localHead                     the primary checkout's local head of the branch
     * @param landedHead                    the default branch's head after the merged landing
     * @param localHeadIsAncestorOfLanded   whether the local head is an ancestor of the landed head
     */
    @Builder
    public record PrimaryCheckoutObservation(@Nullable String checkedOutBranch, String defaultBranch,
    String localHead, String landedHead, boolean localHeadIsAncestorOfLanded) {

        /**
         * @throws NullPointerException if a non-nullable component is {@code null}
         */
        public PrimaryCheckoutObservation {
            Objects.requireNonNull(defaultBranch, DEFAULT_BRANCH);
            Objects.requireNonNull(localHead, "localHead");
            Objects.requireNonNull(landedHead, "landedHead");
        }
    }

    /**
     * The {@code primary_checkout_behind} fact: the primary checkout has the default branch checked out and is behind
     * the merged landing, so the operator is told to run {@code git pull}. The server never moves the primary
     * checkout.
     *
     * @param branch      the default branch
     * @param localHead   the primary checkout's local head
     * @param landedHead  the landed head
     * @param command     the command named for the operator
     * @since 0.1
     */
    @Builder
    public record PrimaryCheckoutBehind(String branch, String localHead, String landedHead, String command) {
    }

    /**
     * Plans the post-merge resync: fetch, then a merge commit of the new default branch into the epic branch inside
     * the worktree, keeping the worktree and every post-snapshot write.
     *
     * @param request the resync inputs
     * @return the plan
     */
    public static ResyncPlan plan(Request request) {
        Objects.requireNonNull(request, "request");
        return new ResyncPlan(List.of(Operation.FETCH, Operation.MERGE_DEFAULT_INTO_EPIC), true, true,
                request.postSnapshotPaths(), request.defaultBranch(), request.epicBranch(), request.epicBranchHead(),
                request.landedHead());
    }

    /**
     * Decides one operation: the fetch and the merge are allowed, while a reset, a rebase and a recreation are
     * refused by construction.
     *
     * @param operation the operation
     * @return the decision
     */
    public static Decision decide(Operation operation) {
        Objects.requireNonNull(operation, "operation");
        return operation.inResync() ? new Decision.Allowed(operation)
                : new Decision.Refused(Objects.requireNonNull(operation.refusalReason()));
    }

    /**
     * Decides the {@code primary_checkout_behind} fact.
     *
     * @param observation what the primary checkout shows
     * @return the fact, present when the primary checkout has the default branch checked out and is behind the
     *         merged landing; empty otherwise
     */
    public static Optional<PrimaryCheckoutBehind> primaryCheckoutBehind(PrimaryCheckoutObservation observation) {
        Objects.requireNonNull(observation, "observation");
        var checkedOut = observation.checkedOutBranch();
        if (checkedOut == null || !checkedOut.equals(observation.defaultBranch())) {
            return Optional.empty();
        }
        if (!observation.localHeadIsAncestorOfLanded()
                || observation.localHead().equals(observation.landedHead())) {
            return Optional.empty();
        }
        return Optional.of(new PrimaryCheckoutBehind(observation.defaultBranch(), observation.localHead(),
                observation.landedHead(), PRIMARY_CHECKOUT_COMMAND));
    }
}
