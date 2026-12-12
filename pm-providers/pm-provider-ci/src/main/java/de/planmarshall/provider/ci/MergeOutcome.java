/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The closed outcome of {@code ci.merge} and of {@code ci.enqueue}: a merge the forge accepted, an enqueue the
 * membership read counted, an enqueue whose membership read is empty or failed, a head that moved since the barrier
 * evaluated it, or a refusal with its closed class.
 * <p>
 * Every member is an {@link de.planmarshall.provider.http.Result.Outcome#OK} value: a moved head and a not-mergeable
 * refusal are members here, never a failed {@code Result}, because the shared base maps {@code 405}, {@code 406},
 * {@code 409} and {@code 422} all to {@code REJECTED} and the outcome could not tell them apart. {@code REJECTED} stays
 * for a pull request on another origin and for blank input, both before anything is sent.
 * <p>
 * The asymmetry of the two acts is the specification's: a merge counts as merged only from {@code ci.pr-observe}, so
 * {@code ci.merge} answers {@link Kind#ACCEPTED} and never {@code merged}; an enqueue counts only from the observed
 * {@code ci.queue-membership}, which the adapter reads itself after an accepted call, so
 * {@link Kind#ENQUEUED_INDETERMINATE} is the answer when that read finds no entry or fails.
 *
 * @param kind           the member of the outcome
 * @param mergeCommitSha the merge commit the forge reported; {@code null} outside {@link Kind#ACCEPTED}, and inside it
 *                       when a fast-forward or auto-merge project returns none
 * @param refusal        the closed class of a {@link Kind#NOT_MERGEABLE} refusal; {@code null} for every other member
 * @since 0.1
 */
public record MergeOutcome(Kind kind, @Nullable String mergeCommitSha, @Nullable MergeRefusal refusal) {

    /** The closed member of a merge or enqueue outcome. */
    public enum Kind {
        /** The forge took the merge; the merge commit id is optional. */
        ACCEPTED,
        /** The forge took the enqueue and the membership read found the pull request. */
        ENQUEUED,
        /** The forge took the enqueue and the membership read is empty or failed; not counted as enqueued. */
        ENQUEUED_INDETERMINATE,
        /** The head is no longer the expected head; nothing was merged or enqueued. */
        HEAD_MOVED,
        /** The forge refused the merge or the enqueue; {@link MergeOutcome#refusal()} names the closed class. */
        NOT_MERGEABLE
    }

    /**
     * @param kind           the member
     * @param mergeCommitSha the merge commit, or {@code null}
     * @param refusal        the refusal, or {@code null}
     * @throws NullPointerException     if the kind is {@code null}, or a refusal is missing for a not-mergeable outcome
     * @throws IllegalArgumentException if a member carries a value it does not own
     */
    public MergeOutcome {
        Objects.requireNonNull(kind, "kind");
        if (mergeCommitSha != null && mergeCommitSha.isBlank()) {
            throw new IllegalArgumentException("a merge commit is never blank");
        }
        if (mergeCommitSha != null && kind != Kind.ACCEPTED) {
            throw new IllegalArgumentException("only an accepted merge carries a merge commit");
        }
        if (kind == Kind.NOT_MERGEABLE) {
            Objects.requireNonNull(refusal, "refusal");
        } else if (refusal != null) {
            throw new IllegalArgumentException("only a not-mergeable outcome carries a refusal");
        }
    }

    /**
     * @param mergeCommitSha the merge commit the forge reported, or {@code null}
     * @return the accepted member
     */
    public static MergeOutcome accepted(@Nullable String mergeCommitSha) {
        return new MergeOutcome(Kind.ACCEPTED, mergeCommitSha, null);
    }

    /**
     * @return the enqueued member
     */
    public static MergeOutcome enqueued() {
        return new MergeOutcome(Kind.ENQUEUED, null, null);
    }

    /**
     * @return the enqueue member whose membership read found no entry or failed
     */
    public static MergeOutcome enqueuedIndeterminate() {
        return new MergeOutcome(Kind.ENQUEUED_INDETERMINATE, null, null);
    }

    /**
     * @return the head-moved member
     */
    public static MergeOutcome headMoved() {
        return new MergeOutcome(Kind.HEAD_MOVED, null, null);
    }

    /**
     * @param refusal the closed class of the refusal
     * @return the not-mergeable member
     */
    public static MergeOutcome notMergeable(MergeRefusal refusal) {
        return new MergeOutcome(Kind.NOT_MERGEABLE, null, refusal);
    }

    /**
     * @return the merge commit; empty outside an accepted merge and for a project that returns none
     */
    public Optional<String> mergeCommit() {
        return Optional.ofNullable(mergeCommitSha);
    }
}
