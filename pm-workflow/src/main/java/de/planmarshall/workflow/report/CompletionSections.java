/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.ChangeMap;
import de.planmarshall.workflow.finalize.ChangeSize;
import de.planmarshall.workflow.finalize.OwnCallsSection;

/**
 * The ports whose readers fill the sections of a plan's completion report that this package does not read itself
 * (PM-WF-13, Runtime &amp; Interaction Model § Completion Report).
 * <p>
 * The deliverables done, the pull request with the size of its change, the re-planning records, the decisions taken,
 * the writers' own calls and the change map live in records whose readers belong to the owners of those records: this
 * package declares the port and the value it returns, and the assembly wires the owner's reader behind it. A section
 * whose port is not wired is reported as not built, never as an empty section — an empty list is a measured answer, an
 * unwired port is no answer.
 * <p>
 * The fix balance per remediation round is the same seam for the report PLAN-CL-85 fills.
 *
 * @param deliverables the reader of the deliverables done of the total; {@code null} until its owner wires one
 * @param pullRequest  the reader of the pull request and the size of its change; {@code null} until its owner wires one
 * @param replanning   the reader of the re-planning records; {@code null} until its owner wires one
 * @param decisions    the reader of the decisions taken; {@code null} until its owner wires one
 * @param ownCalls     the reader of the writers' own calls; {@code null} until its owner wires one
 * @param changeMap    the reader of the plan's change map; {@code null} until its owner wires one
 * @param fixBalance   the reader of the fix balance per remediation round; {@code null} until PLAN-CL-85 wires one
 * @since 0.1
 */
@Builder
public record CompletionSections(@Nullable DeliverablesReader deliverables, @Nullable PullRequestReader pullRequest,
@Nullable ReplanningReader replanning, @Nullable DecisionsReader decisions,
@Nullable OwnCallsReader ownCalls, @Nullable ChangeMapReader changeMap,
@Nullable FixBalanceReader fixBalance) {

    /** The name of the plan directory in every null check of the ports. */
    private static final String PLAN_DIRECTORY = "planDirectory";

    /** The name of a record reference in every null check of the ports' values. */
    private static final String REFERENCE = "reference";

    /** @return the ports of a report whose sections are all reported as not built */
    public static CompletionSections unwired() {
        return builder().build();
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the deliverables done; empty when no reader is wired behind the port
     */
    public Optional<Deliverables> readDeliverables(Path planDirectory) {
        Objects.requireNonNull(planDirectory, PLAN_DIRECTORY);
        return deliverables == null ? Optional.empty() : Optional.of(deliverables.read(planDirectory));
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the pull request and the size of its change; empty when no reader is wired behind the port
     */
    public Optional<PullRequest> readPullRequest(Path planDirectory) {
        Objects.requireNonNull(planDirectory, PLAN_DIRECTORY);
        return pullRequest == null ? Optional.empty() : Optional.of(pullRequest.read(planDirectory));
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the re-planning records; empty when no reader is wired behind the port
     */
    public Optional<List<Replanning>> readReplanning(Path planDirectory) {
        Objects.requireNonNull(planDirectory, PLAN_DIRECTORY);
        return replanning == null ? Optional.empty() : Optional.of(List.copyOf(replanning.read(planDirectory)));
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the decisions taken; empty when no reader is wired behind the port
     */
    public Optional<List<Decision>> readDecisions(Path planDirectory) {
        Objects.requireNonNull(planDirectory, PLAN_DIRECTORY);
        return decisions == null ? Optional.empty() : Optional.of(List.copyOf(decisions.read(planDirectory)));
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the writers' own calls, shortcuts first whatever order the reader answers; empty when no reader is
     *         wired behind the port
     */
    public Optional<List<OwnCallsSection.Listed>> readOwnCalls(Path planDirectory) {
        Objects.requireNonNull(planDirectory, PLAN_DIRECTORY);
        return ownCalls == null ? Optional.empty()
                : Optional.of(OwnCallsSection.ordered(ownCalls.read(planDirectory)));
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the change map in the state it was computed with; empty when no reader is wired behind the port
     */
    public Optional<ChangeMap> readChangeMap(Path planDirectory) {
        Objects.requireNonNull(planDirectory, PLAN_DIRECTORY);
        return changeMap == null ? Optional.empty() : Optional.of(changeMap.read(planDirectory));
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the fix balance per remediation round; empty when no seam is wired
     */
    public Optional<List<FixBalanceRound>> readFixBalance(Path planDirectory) {
        Objects.requireNonNull(planDirectory, PLAN_DIRECTORY);
        return fixBalance == null ? Optional.empty() : Optional.of(List.copyOf(fixBalance.read(planDirectory)));
    }

    /**
     * Reads the deliverables done of the total from the plan's records.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface DeliverablesReader {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return the deliverables done of the total
         */
        Deliverables read(Path planDirectory);
    }

    /**
     * Reads the pull request and the size of the plan's change from the plan's records.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface PullRequestReader {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return the pull request with the size of its change
         */
        PullRequest read(Path planDirectory);
    }

    /**
     * Reads the re-planning records of the plan.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ReplanningReader {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return the re-planning records, in the order of the plan
         */
        List<Replanning> read(Path planDirectory);
    }

    /**
     * Reads the decisions the plan took.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface DecisionsReader {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return the decisions, in the order of the plan, without the records of the decision point
         *         {@code execute.own-call}: those are the own calls and stand in their own section
         */
        List<Decision> read(Path planDirectory);
    }

    /**
     * Reads the own calls the writers of the plan stated, for example with {@link OwnCallsSection#of(List)} from the
     * plan's task records.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface OwnCallsReader {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return the own calls, in any order; empty when the writers stated none
         */
        List<OwnCallsSection.Listed> read(Path planDirectory);
    }

    /**
     * Reads the change map of the plan.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ChangeMapReader {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return the change map of the plan's last finalize pass, in whatever state
         */
        ChangeMap read(Path planDirectory);
    }

    /**
     * Reads the fix balance per remediation round.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface FixBalanceReader {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return one round per remediation round of the plan
         */
        List<FixBalanceRound> read(Path planDirectory);
    }

    /**
     * The deliverables of a plan at its end.
     *
     * @param done       the deliverables done
     * @param total      the deliverables the plan held
     * @param endedPhase the phase the plan ended in; {@code null} when it ended with every deliverable done, and set
     *                   when it ended before any deliverable was done
     * @since 0.1
     */
    public record Deliverables(int done, int total, @Nullable String endedPhase) {

        /**
         * @throws IllegalArgumentException if the counts are negative or more deliverables are done than the plan holds
         */
        public Deliverables {
            if (done < 0 || total < 0 || done > total) {
                throw new IllegalArgumentException("The deliverables done lie between 0 and the total: %s of %s"
                        .formatted(done, total));
            }
        }
    }

    /**
     * The pull request of a plan and what its change holds.
     *
     * @param reference        the pull request as the plan records it, e.g. {@code #123}
     * @param changeSize       the size of the change the plan's last capture measured
     * @param unplannedChanges the files the realized footprint holds and no deliverable named
     * @since 0.1
     */
    public record PullRequest(String reference, ChangeSize changeSize, int unplannedChanges) {

        /** @throws NullPointerException if a value is {@code null} */
        public PullRequest {
            Objects.requireNonNull(reference, REFERENCE);
            Objects.requireNonNull(changeSize, "changeSize");
        }
    }

    /**
     * One re-planning record of a plan.
     *
     * @param reference  the record the plan cites
     * @param action     the action the record names
     * @param rationale  the rationale the record states
     * @since 0.1
     */
    public record Replanning(String reference, String action, String rationale) {

        /** @throws NullPointerException if a value is {@code null} */
        public Replanning {
            Objects.requireNonNull(reference, REFERENCE);
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(rationale, "rationale");
        }
    }

    /**
     * One decision the plan took.
     *
     * @param reference the decision record the plan cites
     * @param title     the one-line title of the decision
     * @param text      the decision as the record states it
     * @since 0.1
     */
    public record Decision(String reference, String title, String text) {

        /** @throws NullPointerException if a value is {@code null} */
        public Decision {
            Objects.requireNonNull(reference, REFERENCE);
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * The fix balance of one remediation round.
     *
     * @param round      the number of the round in the plan
     * @param cleared    the findings the round's fix resolved
     * @param introduced the findings the round's fix introduced
     * @param netWorse   whether the round introduced more findings than it cleared
     * @since 0.1
     */
    @Builder
    public record FixBalanceRound(int round, int cleared, int introduced, boolean netWorse) {

        /**
         * @throws IllegalArgumentException if the round is not positive, a count is negative, or the two counts
         *                                  disagree with the verdict
         */
        public FixBalanceRound {
            if (round < 1 || cleared < 0 || introduced < 0) {
                throw new IllegalArgumentException("A fix balance round is positive and its counts are not negative");
            }
            if (netWorse != (introduced > cleared)) {
                throw new IllegalArgumentException("A round is net worse exactly while it introduced more findings");
            }
        }
    }
}
