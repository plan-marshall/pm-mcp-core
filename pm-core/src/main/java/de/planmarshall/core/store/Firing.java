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

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * One firing of a finalize step (Phase Workflows § Step Records, Re-Fire &amp; Loop-Back Rules): the entry of a
 * beginning state that opened it, its cause, the loop-back iteration it belongs to, the job and queue tasks it holds,
 * its outcome ({@code running} while open and settled once) and its optional completion head, productivity,
 * refusal reason and simplify proposals.
 * <p>
 * The record is the schema's {@code steps.*.firings[]} entry: the compact constructor checks every closed value and
 * every pattern, copies the lists into unmodifiable copies and refuses a missing required component; the optional
 * members are {@code null} when absent.
 *
 * @param firedAt           the instant the firing opened
 * @param cause             why the firing opened
 * @param loopBackIteration the loop-back iteration the firing belongs to, at least 0
 * @param jobId             the job of the firing (build, ci, git or project script); {@code null} when the step runs
 *                          none
 * @param queueTaskIds      the queue tasks of the firing's model states, in creation order
 * @param outcome           the firing outcome; {@code running} while open, settled once
 * @param headAtCompletion  the head at completion; {@code null} until settled with a head
 * @param productive        whether the firing produced a commit or filed a finding; {@code null} while it runs
 * @param refused           the reason a requested outcome change was refused; {@code null} when none was refused
 * @param proposals         the simplify proposal records of the firing; empty for every other step
 * @since 0.1
 */
@Builder(toBuilder = true)
@With
public record Firing(Instant firedAt, Cause cause, long loopBackIteration, @Nullable String jobId,
List<String> queueTaskIds, Outcome outcome, @Nullable String headAtCompletion, @Nullable Boolean productive,
@Nullable String refused, List<Proposal> proposals) {

    private static final Pattern JOB_ID = Pattern.compile("^[bcgp]-[0-9a-f]{16}$");
    private static final Pattern QUEUE_TASK_ID = Pattern.compile("^qt-[0-9a-f]{16}$");
    private static final Pattern HEAD = Pattern.compile("^[0-9a-f]{40}([0-9a-f]{24})?$");

    /**
     * @throws NullPointerException     if a required component or element is {@code null}
     * @throws IllegalArgumentException if a closed value or a pattern lies outside the schema
     */
    public Firing {
        Objects.requireNonNull(firedAt, "fired_at");
        Objects.requireNonNull(cause, "cause");
        requireNotNegative(loopBackIteration, "loop_back_iteration");
        if (jobId != null) {
            requireMatch(JOB_ID, jobId, "job_id");
        }
        queueTaskIds = List.copyOf(Objects.requireNonNull(queueTaskIds, "queueTaskIds"));
        for (var queueTaskId : queueTaskIds) {
            requireMatch(QUEUE_TASK_ID, queueTaskId, "queue_task_ids");
        }
        Objects.requireNonNull(outcome, "outcome");
        if (headAtCompletion != null) {
            requireMatch(HEAD, headAtCompletion, "head_at_completion");
        }
        proposals = List.copyOf(Objects.requireNonNull(proposals, "proposals"));
    }

    /** The closed causes of a firing. */
    public enum Cause {

        /** The first firing of the step in this plan instance. */
        FIRST("first"),

        /** A loop-back of the plan. */
        LOOP_BACK("loop_back"),

        /** A failure of an earlier attempt. */
        FAILURE("failure"),

        /** An error of an earlier attempt. */
        ERROR("error"),

        /** The step's inputs changed and its verdict was re-fired. */
        INPUT_CHANGED("input_changed");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the store
         * @return the cause of that value; empty if none has it
         */
        public static Optional<Cause> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The closed outcomes of a firing. {@code running} is the open firing; every other value settles it once. */
    public enum Outcome {

        /** The firing is open. */
        RUNNING("running"),

        /** The firing completed done. */
        DONE("done"),

        /** The firing completed failed. */
        FAILED("failed"),

        /** The firing completed skipped. */
        SKIPPED("skipped"),

        /** A remediation policy's waived terminal completed the firing. */
        WAIVED("waived");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the store
         * @return the outcome of that value; empty if none has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One proposal record of the firing's {@code submit:simplify}.
     *
     * @param proposalId  the proposal id, {@code ^SP-[0-9]+$}
     * @param file        the changed file
     * @param change      the change, at most 4000 characters
     * @param rationale   the rationale, at most 2000 characters
     * @param disposition the disposition of the proposal
     * @since 0.1
     */
    @Builder
    public record Proposal(String proposalId, String file, String change, String rationale,
    Disposition disposition) {

        private static final Pattern PROPOSAL_ID = Pattern.compile("^SP-[0-9]+$");
        private static final int MAX_CHANGE = 4000;
        private static final int MAX_RATIONALE = 2000;

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the id or a bound lies outside the schema
         */
        public Proposal {
            requireMatch(PROPOSAL_ID, Objects.requireNonNull(proposalId, "proposal_id"), "proposal_id");
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(change, "change");
            Objects.requireNonNull(rationale, "rationale");
            Objects.requireNonNull(disposition, "disposition");
            if (change.codePointCount(0, change.length()) > MAX_CHANGE) {
                throw new IllegalArgumentException("change is longer than " + MAX_CHANGE + " characters");
            }
            if (rationale.codePointCount(0, rationale.length()) > MAX_RATIONALE) {
                throw new IllegalArgumentException("rationale is longer than " + MAX_RATIONALE + " characters");
            }
        }

        /** The closed dispositions of a simplify proposal. */
        public enum Disposition {

            /** The proposal is open. */
            OPEN("open"),

            /** The apply link accepted the proposal. */
            ACCEPTED("accepted"),

            /** The apply link declined the proposal. */
            DECLINED("declined");

            private final String wireName;

            Disposition(String wireName) {
                this.wireName = wireName;
            }

            /** @return the value in the store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName a value of the store
             * @return the disposition of that value; empty if none has it
             */
            public static Optional<Disposition> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    private static void requireNotNegative(long value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException("'%s' must be at least 0: %d".formatted(name, value));
        }
    }

    private static void requireMatch(Pattern pattern, String value, String name) {
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' does not match %s: %s".formatted(name, pattern, value));
        }
    }
}
