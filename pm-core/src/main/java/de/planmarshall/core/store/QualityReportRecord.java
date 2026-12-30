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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The quality report {@code quality-report.json} of a plan, or of a corpus of plans in the same shape (PM-WF-30, Store
 * Schemas § Quality Report Record). It holds what the report engine derived from records and nothing a model wrote. It
 * gates nothing: the member {@code gates_merge} of an instrument is always {@code false} and therefore no component.
 *
 * @param mode                whether it covers one plan or a corpus
 * @param plans               the plans it covers
 * @param computedAt          when it was computed
 * @param engineVersion       the version of the engine that computed it
 * @param populations         the plans with and without a plan instance
 * @param repairedLandings    the landed plans a later plan repairs, over the landed plans; {@code null} for one plan
 * @param qualityChain        the finding-filing steps and what they found
 * @param reviewRetrospective the reviews; {@code null} when no plan has any
 * @param reviewMissing       the plans without reviews, with the reason of each
 * @param footprint           the footprint reconciliation of each plan
 * @param spend               the tokens; {@code null} when no plan has readable usage rows
 * @param spendMissing        the plans whose usage rows could not be read, with the reason of each
 * @param instruments         every instrument, the census included
 * @param instrumentCensus    the instruments that measured, over all of them
 * @since 0.1
 */
@Builder(toBuilder = true)
public record QualityReportRecord(Mode mode, List<String> plans, Instant computedAt, String engineVersion,
Populations populations, @Nullable ReportCount repairedLandings, ReportQualityChain qualityChain,
@Nullable ReportReviews reviewRetrospective, List<Missing> reviewMissing, List<ReportFootprint> footprint,
@Nullable ReportSpend spend, List<Missing> spendMissing, List<Instrument> instruments, ReportCount instrumentCensus) {

    /** The one format version of the document. */
    public static final int FORMAT_VERSION = 1;

    /** The name of the instrument that counts the instruments, itself included. */
    public static final String CENSUS = "census";

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the parts contradict each other
     */
    public QualityReportRecord {
        Objects.requireNonNull(mode, "mode");
        plans = List.copyOf(plans);
        Objects.requireNonNull(computedAt, "computedAt");
        Objects.requireNonNull(engineVersion, "engineVersion");
        Objects.requireNonNull(populations, "populations");
        Objects.requireNonNull(qualityChain, "qualityChain");
        reviewMissing = List.copyOf(reviewMissing);
        footprint = List.copyOf(footprint);
        spendMissing = List.copyOf(spendMissing);
        instruments = List.copyOf(instruments);
        Objects.requireNonNull(instrumentCensus, "instrumentCensus");
        require(!plans.isEmpty() && new HashSet<>(plans).size() == plans.size(), "a report covers plans, each once");
        require(mode == Mode.CORPUS || plans.size() == 1, "the report of a plan covers one plan");
        require((mode == Mode.CORPUS) == (repairedLandings != null), "only a corpus counts repaired landings");
        require(populations.all().equals(new TreeSet<>(plans)), "every plan is in one of the two populations");
        require(plans.containsAll(names(reviewMissing)) && plans.containsAll(names(spendMissing)),
                "a section is missing for a plan of the report");
        require((names(reviewMissing).size() == plans.size()) == (reviewRetrospective == null),
                "the reviews are missing exactly when every plan names why");
        require((names(spendMissing).size() == plans.size()) == (spend == null),
                "the usage is missing exactly when every plan names why");
        require(names(spendMissing).size() == spendMissing.size(), "the usage of a plan is missing once");
        var reviewed = reviewRetrospective == null ? List.<String>of()
                : reviewRetrospective.plans().stream().map(ReportReviews.PlanRow::planId).toList();
        require(isEachOnce(plans, Stream.concat(reviewed.stream(), reviewMissing.stream().map(Missing::planId))),
                "every plan has its reviews or says why they are missing");
        require(isEachOnce(plans, footprint.stream().map(ReportFootprint::planId)), "every plan has one footprint");
        require(plans.containsAll(rows(qualityChain, instruments)) && new HashSet<>(reviewed)
                .containsAll(rows(reviewRetrospective)), "every row belongs to a plan of its section");
        require(new HashSet<>(instruments.stream().map(Instrument::instrument).toList()).size() == instruments.size(),
                "every instrument is listed once");
        require(instruments.stream().anyMatch(each -> CENSUS.equals(each.instrument()))
                && instrumentCensus.population() == instruments.size(),
                "the census counts every instrument and itself");
    }

    private static boolean isEachOnce(List<String> plans, Stream<String> named) {
        return plans.stream().sorted().toList().equals(named.sorted().toList());
    }

    private static Set<String> rows(ReportQualityChain chain, List<Instrument> instruments) {
        return Stream.concat(chain.steps().stream().map(ReportQualityChain.StepRow::planId), instruments.stream()
                .flatMap(each -> each.findings().stream()).map(Note::planId)).collect(Collectors.toSet());
    }

    private static Set<String> rows(@Nullable ReportReviews reviews) {
        return reviews == null ? Set.of() : Stream.concat(
                reviews.pullRequests().stream().map(ReportReviews.PullRequestRow::planId),
                reviews.reviewers().stream().map(ReportReviews.ReviewerRow::planId)).collect(Collectors.toSet());
    }

    private static TreeSet<String> names(List<Missing> missing) {
        return new TreeSet<>(missing.stream().map(Missing::planId).toList());
    }

    private static void require(boolean holds, String rule) {
        if (!holds) {
            throw new IllegalArgumentException(rule);
        }
    }

    /** What a report covers. */
    public enum Mode implements WireNamed {
        /** One plan. */
        PLAN("plan"),
        /** Several plans, folded from the report of each. */
        CORPUS("corpus");

        private final String wireName;

        Mode(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /** Whether an instrument measured, the weakest last. */
    public enum Status implements WireNamed {
        /** It measured. */
        MEASURED("measured"),
        /** It measured and does not publish the figure. */
        WITHHELD("withheld"),
        /** It could not read its input. */
        UNMEASURED("unmeasured");

        private final String wireName;

        Status(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The two populations of the plans, never mixed.
     *
     * @param withPlanInstance the plans whose instance says which steps were admitted
     * @param indeterminate    the plans without one, or whose instance or step records could not be read
     */
    public record Populations(List<String> withPlanInstance, List<String> indeterminate) {

        /**
         * @throws NullPointerException     if a list is {@code null}
         * @throws IllegalArgumentException if a plan is in both
         */
        public Populations {
            withPlanInstance = List.copyOf(withPlanInstance);
            indeterminate = List.copyOf(indeterminate);
            if (indeterminate.stream().anyMatch(withPlanInstance::contains)) {
                throw new IllegalArgumentException("a plan is in one population");
            }
        }

        private TreeSet<String> all() {
            var all = new TreeSet<>(withPlanInstance);
            all.addAll(indeterminate);
            return all;
        }
    }

    /**
     * A plan without a section, and why.
     *
     * @param planId the plan
     * @param reason why its section is missing
     */
    public record Missing(String planId, String reason) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public Missing {
            Objects.requireNonNull(planId, "planId");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("a missing section names its reason");
            }
        }
    }

    /**
     * One instrument of the report.
     *
     * @param instrument               its name
     * @param versions                 the versions of what produced its input and its verdict
     * @param proves                   what its result proves
     * @param falsifiablePreconditions the preconditions the condition it audits can falsify
     * @param selfIncluded             whether its own output is in the population it measures
     * @param selfIncludedReason       why not; {@code null} when it is
     * @param status                   whether it measured
     * @param reason                   why it did not measure; {@code null} when it did
     * @param findings                 what it found, also when it could not measure
     */
    @Builder(toBuilder = true)
    public record Instrument(String instrument, List<String> versions, String proves,
    List<String> falsifiablePreconditions, boolean selfIncluded, @Nullable String selfIncludedReason, Status status,
    @Nullable String reason, List<Note> findings) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a reason is missing or given for nothing
         */
        public Instrument {
            require(!instrument.isBlank(), "an instrument has a name");
            versions = List.copyOf(versions);
            Objects.requireNonNull(proves, "proves");
            falsifiablePreconditions = List.copyOf(falsifiablePreconditions);
            Objects.requireNonNull(status, "status");
            findings = List.copyOf(findings);
            require(!versions.isEmpty(), "an instrument names its version");
            require(selfIncluded == (selfIncludedReason == null),
                    "an instrument outside its own population, and only that, says why");
            require((status == Status.MEASURED) == (reason == null), "an instrument that did not measure says why");
        }
    }

    /**
     * Something an instrument found in a plan.
     *
     * @param planId the plan
     * @param code   what kind of finding it is
     * @param detail what it is about
     */
    public record Note(String planId, String code, String detail) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the code is blank
         */
        public Note {
            Objects.requireNonNull(planId, "planId");
            require(!code.isBlank(), "a finding of an instrument has a code");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
