/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.WorkflowStatus.LastRetry;
import de.planmarshall.workflow.verify.RemediationAction;

/**
 * The validation of a model's remediation choice (Workflow DSL Specification § Unit Template item 6; State Catalogue
 * § Deciding the Remedy): the action is one {@code decide} offered ({@link RemediationOffer.Outcome#offered()}), so an
 * action that is spent, unbound or was never offered is refused whatever its text says; a {@code retry} reason from the
 * closed enumeration and not already answered over the same fingerprints, a {@code fix} summary of 1 to 500 characters,
 * a {@code loop_back} remediation summary and a {@code request_waiver} rationale of 1 to 2000 characters; a
 * {@code fix} or {@code loop_back} is refused {@code fix_unchanged} unless its artifact is known to have changed since
 * the previous attempt. A refusal names the field it concerns.
 *
 * @since 0.1
 */
@UtilityClass
public class RemediationChoice {

    /** The refusal code of an action the decision did not offer. */
    public static final String ACTION_NOT_OFFERED = "action_not_offered";

    /** The refusal code of an artifact that is unchanged, or of which nothing shows that it changed. */
    public static final String FIX_UNCHANGED = "fix_unchanged";

    /** The refusal code of a retry that repeats over the same fingerprints. */
    public static final String RETRY_NOT_APPLICABLE = "retry_not_applicable";

    /** The minimum length of a fix summary. */
    public static final int SUMMARY_MIN = 1;

    /** The maximum length of a fix summary. */
    public static final int SUMMARY_MAX = 500;

    /** The minimum length of a loop-back summary or waiver rationale. */
    public static final int TEXT_MIN = 1;

    /** The maximum length of a loop-back summary or waiver rationale. */
    public static final int TEXT_MAX = 2000;

    private static final String ACTION = "action";

    /**
     * The outcome of validating a model's choice.
     *
     * @since 0.1
     */
    public sealed interface Validation permits Accepted, Refused {
    }

    /**
     * An accepted choice.
     *
     * @param action the accepted action
     * @param detail the accepted detail (retry reason, fix summary, loop-back summary or waiver rationale)
     * @since 0.1
     */
    public record Accepted(RemediationAction action, String detail) implements Validation {

        /** @throws NullPointerException if a component is {@code null} */
        public Accepted {
            Objects.requireNonNull(action, ACTION);
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * A refused choice, naming the field and the reason code.
     *
     * @param field  the invalid field ({@code action}, {@code reason}, {@code summary}, {@code remediation_summary},
     *               {@code rationale} or {@code artifact})
     * @param code   the refusal code
     * @param message what is wrong
     * @since 0.1
     */
    public record Refused(String field, String code, String message) implements Validation {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * What the comparison of the worktree or artifact with the one of the previous attempt gave.
     *
     * @since 0.1
     */
    public enum ArtifactComparison {
        /** The artifact differs, or there is no previous attempt it could equal. */
        CHANGED,
        /** The artifact is the one of the previous attempt. */
        UNCHANGED,
        /** The comparison could not be made; it never reads as a change. */
        NOT_COMPARED
    }

    /**
     * The context of a validation attempt: what the decision offered, the comparison of the artifact and the prior
     * retry, if any.
     *
     * @param offered             the actions {@code decide} offered
     * @param artifact            the comparison of the artifact with the previous attempt's
     * @param lastRetry           the last retry and the fingerprints it answered, or {@code null}
     * @param currentFingerprints the fingerprints of the current failures
     * @since 0.1
     */
    @Builder
    public record AttemptContext(Set<RemediationAction> offered, ArtifactComparison artifact,
    @Nullable LastRetry lastRetry, Set<String> currentFingerprints) {

        /** @throws NullPointerException if a required component is {@code null} */
        public AttemptContext {
            offered = Set.copyOf(Objects.requireNonNull(offered, "offered"));
            Objects.requireNonNull(artifact, "artifact");
            currentFingerprints = Set.copyOf(Objects.requireNonNull(currentFingerprints, "currentFingerprints"));
        }
    }

    /**
     * Validates one model choice.
     *
     * @param action            the chosen action, or {@code null}
     * @param reason            the retry reason (for {@code retry})
     * @param summary           the fix summary (for {@code fix})
     * @param remediationSummary the loop-back summary (for {@code loop_back})
     * @param rationale         the waiver rationale (for {@code request_waiver})
     * @param context           the attempt context
     * @return the accepted choice or the refusal
     * @throws NullPointerException if the context is {@code null}
     */
    public static Validation validate(@Nullable RemediationAction action, @Nullable String reason,
            @Nullable String summary, @Nullable String remediationSummary, @Nullable String rationale,
            AttemptContext context) {
        Objects.requireNonNull(context, "context");
        if (action == null) {
            return new Refused(ACTION, "choice_required", "the choice names no action");
        }
        if (!context.offered().contains(action)) {
            return new Refused(ACTION, ACTION_NOT_OFFERED,
                    "the decision did not offer '%s'".formatted(action.wireName()));
        }
        return switch (action) {
            case RETRY -> validateRetry(reason, context.lastRetry(), context.currentFingerprints());
            case FIX -> validateFix(summary, context.artifact());
            case LOOP_BACK -> validateLoopBack(remediationSummary, context.artifact());
            case REQUEST_WAIVER -> validateWaiver(rationale);
        };
    }

    private static Validation validateRetry(@Nullable String reason, @Nullable LastRetry lastRetry,
            Set<String> currentFingerprints) {
        if (reason == null || !RemediationAction.isRetryReason(reason)) {
            return new Refused("reason", "invalid_reason",
                    "the retry reason must be one of " + RemediationAction.RETRY_REASONS);
        }
        if (lastRetry != null && lastRetry.reason().equals(reason)
                && lastRetry.fingerprints().stream().anyMatch(currentFingerprints::contains)) {
            return new Refused("reason", RETRY_NOT_APPLICABLE,
                    "the same fingerprints already failed after a retry with the reason '%s'".formatted(reason));
        }
        return new Accepted(RemediationAction.RETRY, reason);
    }

    private static Validation validateFix(@Nullable String summary, ArtifactComparison artifact) {
        var length = summary == null ? 0 : summary.codePointCount(0, summary.length());
        if (length < SUMMARY_MIN || length > SUMMARY_MAX) {
            return new Refused("summary", "invalid_summary",
                    "the fix summary must be %d to %d characters".formatted(SUMMARY_MIN, SUMMARY_MAX));
        }
        if (artifact != ArtifactComparison.CHANGED) {
            return unchanged(artifact);
        }
        return new Accepted(RemediationAction.FIX, summary);
    }

    private static Validation validateLoopBack(@Nullable String remediationSummary, ArtifactComparison artifact) {
        var length = remediationSummary == null ? 0 : remediationSummary.codePointCount(0,
                remediationSummary.length());
        if (length < TEXT_MIN || length > TEXT_MAX) {
            return new Refused("remediation_summary", "invalid_summary",
                    "the remediation summary must be %d to %d characters".formatted(TEXT_MIN, TEXT_MAX));
        }
        if (artifact != ArtifactComparison.CHANGED) {
            return unchanged(artifact);
        }
        return new Accepted(RemediationAction.LOOP_BACK, remediationSummary);
    }

    private static Refused unchanged(ArtifactComparison artifact) {
        return new Refused("artifact", FIX_UNCHANGED, artifact == ArtifactComparison.UNCHANGED
                ? "the artifact is unchanged since the previous attempt"
                : "the artifact was not compared with the previous attempt's, so no change is shown");
    }

    private static Validation validateWaiver(@Nullable String rationale) {
        var length = rationale == null ? 0 : rationale.codePointCount(0, rationale.length());
        if (length < TEXT_MIN || length > TEXT_MAX) {
            return new Refused("rationale", "invalid_rationale",
                    "the waiver rationale must be %d to %d characters".formatted(TEXT_MIN, TEXT_MAX));
        }
        return new Accepted(RemediationAction.REQUEST_WAIVER, rationale);
    }
}
