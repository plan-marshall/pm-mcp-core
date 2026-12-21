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

import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.input.InputValidator;

/**
 * The facts and submission of the landing message (State Catalogue § {@code finalize.land-message}; Phase Workflows §
 * Landing Variants): the task reads the plan's change from the merge base to {@code HEAD} as the diff summary and the
 * recorded {@code pr_title}, keepable verbatim, and submits the landing commit's subject as {@code message:
 * commit_message[1..2000]}. The server checks the submission as a Conventional Commit without a {@code Co-Authored-By:}
 * line and fills the slot {@value #SLOT} only with a valid message, refusing {@value #INVALID_LINK_ARGS} otherwise.
 * <p>
 * The merge base and the diff summary from it to {@code HEAD} enter as values: this module never calls
 * {@code GitOperations}. The adapter that reads them over the merge-base operation is owed to the assembly
 * ({@code plan-marshall-mcp}).
 *
 * @since 0.1
 */
@UtilityClass
public final class LandingMessage {

    /** The slot the valid submission fills. */
    public static final String SLOT = "landing_message";

    /** The refusal code of an invalid submission. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The least code points of the landing message. */
    public static final int MIN_LENGTH = 1;

    /** The most code points of the landing message ({@code commit_message[1..2000]}). */
    public static final int MAX_LENGTH = 2000;

    /**
     * The diff summary of the plan's change from its merge base to {@code HEAD}: the facts of {@code git.diff-summary}.
     *
     * @param changedFileCount the number of changed files, at least 0
     * @param moduleScope      the module all changed files belong to; {@code null} when they span several or none
     * @param suggestedTypes   the Conventional Commit types the changes suggest; empty when none is suggested
     * @since 0.1
     */
    public record DiffSummary(int changedFileCount, @Nullable String moduleScope, Set<String> suggestedTypes) {

        /**
         * @throws IllegalArgumentException if the count is negative
         */
        public DiffSummary {
            if (changedFileCount < 0) {
                throw new IllegalArgumentException("changedFileCount must not be negative: " + changedFileCount);
            }
            suggestedTypes = Set.copyOf(Objects.requireNonNull(suggestedTypes, "suggestedTypes"));
        }
    }

    /**
     * The facts of the {@code finalize.land-message} task.
     *
     * @param diffSummary the change from the merge base to {@code HEAD}
     * @param prTitle     the recorded {@code metadata.pr_title}, keepable verbatim; {@code null} when none was recorded
     * @since 0.1
     */
    public record Facts(DiffSummary diffSummary, @Nullable String prTitle) {

        /**
         * @throws NullPointerException if the diff summary is {@code null}
         */
        public Facts {
            Objects.requireNonNull(diffSummary, "diffSummary");
        }
    }

    /**
     * Builds the facts of the landing-message task.
     *
     * @param change          the diff summary of the change from the merge base to {@code HEAD}
     * @param recordedPrTitle the recorded {@code metadata.pr_title}; kept verbatim, never trimmed or normalised
     * @return the task facts
     */
    public static Facts facts(DiffSummary change, @Nullable String recordedPrTitle) {
        Objects.requireNonNull(change, "change");
        return new Facts(change, recordedPrTitle);
    }

    /**
     * The result of a landing-message submission.
     *
     * @since 0.1
     */
    public sealed interface Submission permits Written, Refused {
    }

    /**
     * The valid submission filled the {@value #SLOT} slot with the message, kept verbatim.
     *
     * @param slot    the filled slot, {@value #SLOT}
     * @param message the message kept verbatim
     * @since 0.1
     */
    public record Written(String slot, String message) implements Submission {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Written {
            Objects.requireNonNull(slot, "slot");
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * The submission was refused and the slot is not filled.
     *
     * @param code   the refusal code, {@value #INVALID_LINK_ARGS}
     * @param detail the validator rule that refused the value
     * @since 0.1
     */
    public record Refused(String code, String detail) implements Submission {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
        }

        /** @return the filled slot, always empty for a refusal */
        public Optional<String> slotValue() {
            return Optional.empty();
        }
    }

    /**
     * Checks a landing-message submission and fills the {@value #SLOT} slot only for a valid message: a Conventional
     * Commit of 1 to 2000 code points without a {@code Co-Authored-By:} line. Any other value is refused
     * {@value #INVALID_LINK_ARGS}.
     *
     * @param message the submitted landing commit subject
     * @return the written slot with the message kept verbatim, or the refusal
     */
    public static Submission submit(@Nullable String message) {
        var refusal = InputValidator.validateText(new InputType.CommitMessage(MIN_LENGTH, MAX_LENGTH), message);
        if (refusal.isPresent()) {
            return new Refused(INVALID_LINK_ARGS, refusal.get().ruleId());
        }
        return new Written(SLOT, Objects.requireNonNull(message, "message"));
    }
}
