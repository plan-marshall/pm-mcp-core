/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.question;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord.Continuation;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;

/**
 * The resume gate (Model Work § Continuing after a Question, Resume refused): whether a suspended task's stored harness
 * session may be resumed by a new generation, or which {@link FallbackReason} refuses it.
 * <p>
 * The gate is pure: the caller hands in the stored facts of the suspension and the current facts of the role, the
 * harness and the plan's worktree as values, and the gate answers the first refusal in one closed order:
 * <ol>
 * <li>{@code session_missing} — no stored session id was recorded (or it is blank);</li>
 * <li>{@code resume_expired} — the suspension's resume limit is absent or {@code at} is after {@code resume_until};</li>
 * <li>{@code configuration_changed} — the role's configuration digest differs from the one stored at the suspension;</li>
 * <li>{@code harness_changed} — the enrolled harness version differs from the version stored at the suspension;</li>
 * <li>{@code worktree_moved} — the plan's worktree head differs from the head stored at the suspension.</li>
 * </ol>
 * The acknowledgement loss {@code resume_unacknowledged} happens after the gate admitted the resume and a new generation
 * was offered the task without acknowledging it; {@link #unacknowledged()} names that reason.
 * <p>
 * The gate reads no store and no clock: the caller supplies every value, including the instant.
 *
 * @since 0.1
 */
@UtilityClass
public final class ResumeGate {

    /**
     * The facts of one suspension the gate compares. Every comparison fact is checked fail-closed: a missing session
     * id refuses {@code session_missing}, an absent resume limit refuses {@code resume_expired}, an unknown stored
     * configuration digest refuses {@code configuration_changed}, an unknown stored harness version refuses
     * {@code harness_changed} and an unknown stored worktree head refuses {@code worktree_moved}; an unknown fact is
     * never accepted as if it matched.
     *
     * @param sessionId       the stored harness session, or {@code null} when none was recorded
     * @param suspendedAt     when the worker suspended, or {@code null} when unknown; carried beside the limit, not
     *                        itself compared because the stored limit is explicit
     * @param resumeUntil     the end of the suspension's window, or {@code null} when unknown
     * @param suspendedDigest the role's configuration digest at the suspension, or {@code null} when unknown
     * @param suspendedHead   the worktree head at the suspension, or {@code null} when unknown
     * @param harnessVersion  the enrolled harness version at the suspension, or {@code null} when unknown
     * @since 0.1
     */
    @Builder
    public record Suspended(@Nullable String sessionId, @Nullable Instant suspendedAt, @Nullable Instant resumeUntil,
    @Nullable String suspendedDigest, @Nullable String suspendedHead, @Nullable String harnessVersion) {

        /**
         * Projects the stored continuation of a suspended task and the harness version the caller read from the
         * suspended generation's job record.
         *
         * @param continuation   the queue task record's continuation
         * @param harnessVersion the enrolled harness version at the suspension, or {@code null} when unknown
         * @return the suspended facts
         * @throws NullPointerException if the continuation is {@code null}
         */
        public static Suspended of(Continuation continuation, @Nullable String harnessVersion) {
            Objects.requireNonNull(continuation, "continuation");
            return new Suspended(continuation.sessionId(), continuation.suspendedAt(), continuation.resumeUntil(),
                    continuation.suspendedDigest(), continuation.suspendedHead(), harnessVersion);
        }
    }

    /**
     * The current facts of the role, the harness and the worktree the caller hands in for the resume.
     *
     * @param configurationDigest the role's current configuration digest
     * @param harnessVersion      the currently enrolled harness version
     * @param worktreeHead        the current head of the plan's worktree
     * @since 0.1
     */
    public record Current(String configurationDigest, String harnessVersion, String worktreeHead) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Current {
            Objects.requireNonNull(configurationDigest, "configurationDigest");
            Objects.requireNonNull(harnessVersion, "harnessVersion");
            Objects.requireNonNull(worktreeHead, "worktreeHead");
        }
    }

    /**
     * Decides whether a suspension may be resumed at the instant.
     *
     * @param suspended the stored facts of the suspension
     * @param current   the current facts of the role, harness and worktree
     * @param at        the instant of the resume decision
     * @return the fallback reason that refuses the resume, empty when the session is intact
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<FallbackReason> refuse(Suspended suspended, Current current, Instant at) {
        Objects.requireNonNull(suspended, "suspended");
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(at, "at");
        if (suspended.sessionId() == null || suspended.sessionId().isBlank()) {
            return Optional.of(FallbackReason.SESSION_MISSING);
        }
        if (suspended.resumeUntil() == null || at.isAfter(suspended.resumeUntil())) {
            return Optional.of(FallbackReason.RESUME_EXPIRED);
        }
        if (suspended.suspendedDigest() == null
                || !suspended.suspendedDigest().equals(current.configurationDigest())) {
            return Optional.of(FallbackReason.CONFIGURATION_CHANGED);
        }
        if (suspended.harnessVersion() == null || !suspended.harnessVersion().equals(current.harnessVersion())) {
            return Optional.of(FallbackReason.HARNESS_CHANGED);
        }
        if (suspended.suspendedHead() == null || !suspended.suspendedHead().equals(current.worktreeHead())) {
            return Optional.of(FallbackReason.WORKTREE_MOVED);
        }
        return Optional.empty();
    }

    /**
     * @return the fallback reason of a resumed generation that did not acknowledge the answer within its deadline
     */
    public static FallbackReason unacknowledged() {
        return FallbackReason.RESUME_UNACKNOWLEDGED;
    }
}
