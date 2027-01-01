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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WaiverConsumptionRecord;
import de.planmarshall.workflow.finalize.FootprintReconciliation.DeliverableScope;
import de.planmarshall.workflow.plan.PlanInstanceHeader;

/**
 * The records of one plan the quality report is derived from (PM-WF-30, Phase Workflows § Post-Run Quality Report). The
 * caller reads the stores; the engine reads nothing else, and no text a model wrote counts as evidence.
 *
 * @param planId          the plan
 * @param measuredUntil   when the stores were read
 * @param instances       the versions of the plan instance in their order; an empty list for a plan without one
 * @param steps           the step records of the finalize phase, by step
 * @param findings        the findings ledger
 * @param codeReadings    how many code readings the plan ran
 * @param footprint       what the footprint section is reconciled from
 * @param reviews         what the review section is derived from
 * @param usage           what the usage section is derived from
 * @param landing         whether the plan landed, and what it repairs
 * @param detectedDomains the domains detected over the realized footprint, never the recorded ones
 * @param versions        the versions of a step, a reviewer or an aspect, each from an instant on, in their order
 * @since 0.1
 */
@Builder(toBuilder = true)
public record QualityInputs(String planId, Instant measuredUntil, StoreReading<List<PlanInstanceHeader>> instances,
StoreReading<Map<String, StepRecord>> steps, StoreReading<List<Finding>> findings,
StoreReading<Integer> codeReadings, Footprint footprint, Reviews reviews, Usage usage, Landing landing,
StoreReading<Set<String>> detectedDomains, Map<String, List<ProducerVersion>> versions) {

    /** The version of a producer the caller handed none for. */
    public static final String UNSTATED = "unstated";

    /** Why nothing can be said about the presence of the steps of a plan that has no instance. */
    static final String NO_PLAN_INSTANCE = "no_plan_instance";

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the number of readings is negative
     */
    public QualityInputs {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(measuredUntil, "measuredUntil");
        Objects.requireNonNull(instances, "instances");
        Objects.requireNonNull(steps, "steps");
        Objects.requireNonNull(findings, "findings");
        Objects.requireNonNull(codeReadings, "codeReadings");
        Objects.requireNonNull(footprint, "footprint");
        Objects.requireNonNull(reviews, "reviews");
        Objects.requireNonNull(usage, "usage");
        Objects.requireNonNull(landing, "landing");
        Objects.requireNonNull(detectedDomains, "detectedDomains");
        Objects.requireNonNull(versions, "versions");
        if (detectedDomains.content() != null) {
            detectedDomains = new StoreReading<>(Set.copyOf(detectedDomains.content()), null,
                    detectedDomains.partialReason());
        }
        versions = Map.copyOf(versions);
        if (codeReadings.content() != null && codeReadings.content() < 0) {
            throw new IllegalArgumentException("a plan runs no negative number of readings");
        }
    }

    /** @return why the presence of the steps cannot be told; empty when it can */
    Optional<String> presenceMissing() {
        var unread = instances.missing();
        if (unread != null) {
            return Optional.of(unread);
        }
        return instances.orElse(List.of()).isEmpty() ? Optional.of(NO_PLAN_INSTANCE)
                : Optional.ofNullable(steps.missing());
    }

    /**
     * @param producer a step, a reviewer or an aspect
     * @param at       an instant
     * @return the version the producer had then
     */
    String versionAt(String producer, Instant at) {
        var spans = versions.getOrDefault(producer, List.of());
        if (spans.isEmpty()) {
            return UNSTATED;
        }
        return spans.reversed().stream().filter(span -> !span.from().isAfter(at)).findFirst().orElse(spans.getFirst())
                .version();
    }

    /**
     * What the footprint section is reconciled from.
     *
     * @param references   the reference record with the persisted capture
     * @param changeLedger the change ledger
     * @param deliverables the expected modifications of each deliverable
     */
    public record Footprint(StoreReading<ReferencesRecord> references,
    StoreReading<List<ChangeLedgerRecord>> changeLedger, StoreReading<List<DeliverableScope>> deliverables) {

        /** @throws NullPointerException if a component is {@code null} */
        public Footprint {
            Objects.requireNonNull(references, "references");
            Objects.requireNonNull(changeLedger, "changeLedger");
            Objects.requireNonNull(deliverables, "deliverables");
            if (deliverables.content() != null) {
                deliverables = new StoreReading<>(List.copyOf(deliverables.content()), null,
                        deliverables.partialReason());
            }
        }
    }

    /**
     * What the review section is derived from.
     *
     * @param roster        the reviewers bound at the composition of the plan; a reading of
     *                      {@link Roster#neverAsked()} when nobody was asked
     * @param participation the participation records
     * @param pullRequests  every pull request of the plan, a superseded one too
     * @param waivers       the consumed waivers of the plan
     */
    @Builder
    public record Reviews(StoreReading<Roster> roster, StoreReading<List<ReviewParticipationRecord>> participation,
    StoreReading<List<PullRequest>> pullRequests, StoreReading<List<WaiverConsumptionRecord>> waivers) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Reviews {
            Objects.requireNonNull(roster, "roster");
            Objects.requireNonNull(participation, "participation");
            Objects.requireNonNull(pullRequests, "pullRequests");
            Objects.requireNonNull(waivers, "waivers");
        }
    }

    /**
     * The reviewers a team enabled.
     *
     * @param asked    whether a team was asked for its roster
     * @param required those a merge needs
     * @param optional the others
     */
    public record Roster(boolean asked, Set<String> required, Set<String> optional) {

        /**
         * @param required those a merge needs
         * @param optional the others
         */
        public Roster(Set<String> required, Set<String> optional) {
            this(true, required, optional);
        }

        /** @throws NullPointerException if a set is {@code null} */
        public Roster {
            required = Set.copyOf(required);
            optional = Set.copyOf(optional);
            if (!asked && (!required.isEmpty() || !optional.isEmpty())) {
                throw new IllegalArgumentException("nobody was asked for a reviewer");
            }
        }

        /** @return the value of a roster nobody was asked for */
        public static Roster neverAsked() {
            return new Roster(false, Set.of(), Set.of());
        }

        /** @return every enabled reviewer, the required ones first, each group in alphabetical order */
        List<String> enabled() {
            if (!asked) {
                return List.of();
            }
            var others = optional.stream().filter(bot -> !required.contains(bot)).sorted();
            return Stream.concat(required.stream().sorted(), others).toList();
        }
    }

    /**
     * A pull request of the plan.
     *
     * @param number     its number
     * @param mergedHead the head that was merged; {@code null} when it was not merged
     * @param byFinalize whether the finalize phase of the plan merged it
     */
    public record PullRequest(int number, @Nullable String mergedHead, boolean byFinalize) {
    }

    /**
     * What the usage section is derived from.
     *
     * @param rows      the usage rows of the tasks, written at the end of every job
     * @param reEntered the phases the plan entered more than once
     */
    public record Usage(StoreReading<List<MetricsRow>> rows, StoreReading<Set<MetricsRow.Phase>> reEntered) {

        /** @throws NullPointerException if a component is {@code null} */
        public Usage {
            Objects.requireNonNull(rows, "rows");
            Objects.requireNonNull(reEntered, "reEntered");
            if (reEntered.content() != null) {
                reEntered = new StoreReading<>(Set.copyOf(reEntered.content()), null, reEntered.partialReason());
            }
        }
    }

    /**
     * Whether the work of the plan landed.
     *
     * @param landed  whether it landed
     * @param repairs the landed plan whose work it repairs; {@code null} when it names none
     */
    public record Landing(StoreReading<Boolean> landed, @Nullable String repairs) {

        /** @throws NullPointerException if a component is {@code null} */
        public Landing {
            Objects.requireNonNull(landed, "landed");
        }
    }

    /**
     * A version of a producer.
     *
     * @param from    since when it was used
     * @param version the version
     */
    public record ProducerVersion(Instant from, String version) {

        /** @throws NullPointerException if a component is {@code null} */
        public ProducerVersion {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(version, "version");
        }
    }
}
