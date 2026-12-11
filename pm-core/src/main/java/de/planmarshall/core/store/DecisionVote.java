/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.RoleName;

/**
 * One vote of a quorum decision (Store Schemas Specification, Decision Log, the {@code vote} member of a
 * {@code question.adjudicate} record; Model Work Specification, Ask or Quorum): a listed role's answer from its vote
 * task, or the asking role's recommendation when the declaration lists it.
 * <p>
 * The vote is the input of the support per option the runtime derives for the operator ({@link DecisionSupport}): the
 * count, the roles and models, the band of the confidences and the dissent. A self-reported confidence stays a detail of
 * the vote and is never presented as the probability that an option is right.
 *
 * @param role          the role that voted
 * @param asker         whether the vote is the asking role's own recommendation rather than a vote task's answer
 * @param harness       the harness of a vote task; {@code null} for the asking role's vote
 * @param model         the model of a vote task; {@code null} for the asking role's vote
 * @param queueTaskId   the vote task, {@code qt-} and 16 hex digits; {@code null} for the asking role's vote
 * @param taskOutcome   the vote task's outcome; {@code null} for the asking role's vote
 * @param branchKey     the option chosen; {@code null} when the vote task left no valid answer
 * @param confidence    the voter's confidence, 0 to 100; {@code null} when the vote carries none
 * @param rationale     the voter's own words; {@code null} when the vote carries none
 * @since 0.1
 */
@Builder
public record DecisionVote(String role, boolean asker, @Nullable String harness, @Nullable String model,
@Nullable String queueTaskId, @Nullable Outcome taskOutcome, @Nullable String branchKey,
@Nullable Integer confidence, @Nullable String rationale) {
    private static final Pattern BRANCH_KEY = Pattern.compile("[a-z][a-z0-9_]{1,31}");
    private static final Pattern QUEUE_TASK_ID = Pattern.compile("qt-[0-9a-f]{16}");
    private static final int MAX_IDENTIFIER = 64;
    private static final int MAX_RATIONALE = 500;

    /**
     * The outcome of a vote task.
     *
     * @since 0.1
     */
    public enum Outcome {
        /** The task submitted its votes. */
        SUBMITTED("submitted"),
        /** The task reported itself infeasible. */
        INFEASIBLE("infeasible"),
        /** The task ended without a vote. */
        LOST("lost");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the outcome in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of an outcome in a record
         * @return the outcome of that name; empty if no outcome has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * @throws NullPointerException     if the role is {@code null}
     * @throws IllegalArgumentException if a value breaks its form or the confidence its bounds
     */
    public DecisionVote {
        Objects.requireNonNull(role, "role");
        if (!RoleName.PATTERN.matcher(role).matches()) {
            throw new IllegalArgumentException("Not a role: " + role);
        }
        requireForm(queueTaskId, QUEUE_TASK_ID, "queue task id (qt- and 16 hex digits)");
        requireForm(branchKey, BRANCH_KEY, "branch key");
        requireIdentifier(harness, "harness");
        requireIdentifier(model, "model");
        if ((confidence != null) && (confidence < 0 || confidence > 100)) {
            throw new IllegalArgumentException("A confidence lies between 0 and 100: " + confidence);
        }
        if (rationale != null && rationale.codePointCount(0, rationale.length()) > MAX_RATIONALE) {
            throw new IllegalArgumentException("A rationale has at most %d characters, not %d".formatted(MAX_RATIONALE,
                    rationale.codePointCount(0, rationale.length())));
        }
        if (asker && (queueTaskId != null || taskOutcome != null)) {
            throw new IllegalArgumentException("The asking role's vote names no vote task and no outcome: " + role);
        }
        if (!asker && queueTaskId == null) {
            throw new IllegalArgumentException("A vote task's vote names its queue task: " + role);
        }
    }

    /** @return whether the vote names an option */
    public boolean chose() {
        return branchKey != null;
    }

    private static void requireForm(@Nullable String value, Pattern pattern, String name) {
        if (value != null && !pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a %s: %s".formatted(name, value));
        }
    }

    /** A harness or model identifier is a free text of the record's schema; only its length is bounded here. */
    private static void requireIdentifier(@Nullable String value, String name) {
        if (value != null && value.codePointCount(0, value.length()) > MAX_IDENTIFIER) {
            throw new IllegalArgumentException("A %s has at most %d characters".formatted(name, MAX_IDENTIFIER));
        }
    }
}
