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
import java.util.Objects;
import java.util.stream.Stream;

import de.planmarshall.core.store.QualityReportRecord;
import de.planmarshall.core.store.QualityReportRecord.Mode;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;

/**
 * The engine of the post-run quality report (PM-WF-30, Phase Workflows § Post-Run Quality Report). It derives the
 * report of a plan, or of a corpus of plans, from the records the caller read, by one function for both. It runs in the
 * process, starts no task, calls no model and gates nothing: a store it could not read makes a figure a lower bound or
 * an instrument unmeasured, and never the step fail.
 *
 * @since 0.1
 */
public final class QualityReportEngine {

    private final ReportWindow window;
    private final List<RetrospectiveAspectInstrument> aspects;
    private final String version;

    /**
     * @param roster  the registered finalize steps, the one of the report among them
     * @param aspects the aspects the domains add
     * @param version the version of this engine
     * @throws IllegalArgumentException if the step of the report is not registered, or two instruments have one name
     */
    public QualityReportEngine(List<FinalizeStepDescriptor> roster, List<RetrospectiveAspectInstrument> aspects,
            String version) {
        this.window = new ReportWindow(roster);
        this.aspects = List.copyOf(aspects);
        this.version = Objects.requireNonNull(version, "version");
        var names = Stream.concat(Stream.of(Instrument.values()).map(Instrument::wireName),
                aspects.stream().map(RetrospectiveAspectInstrument::instrument)).toList();
        if (names.stream().distinct().count() != names.size()) {
            throw new IllegalArgumentException("Two instruments have one name: " + names);
        }
    }

    /**
     * @param inputs the records of a plan
     * @return the report of that plan, computed at the instant its records were read
     */
    public QualityReportRecord report(QualityInputs inputs) {
        return CorpusFold.fold(Mode.PLAN, List.of(examine(inputs)), inputs.measuredUntil(), version);
    }

    /**
     * @param plans      the records of each plan
     * @param computedAt when they are folded
     * @return the report of the corpus
     * @throws IllegalArgumentException if there is no plan, or one is given twice
     */
    public QualityReportRecord corpus(List<QualityInputs> plans, Instant computedAt) {
        if (plans.isEmpty()) {
            throw new IllegalArgumentException("A report needs a plan");
        }
        return CorpusFold.fold(Mode.CORPUS, plans.stream().map(this::examine).toList(), computedAt, version);
    }

    private PlanExamination examine(QualityInputs records) {
        var inputs = window.inside(records);
        var plan = PlanExamination.builder().planId(inputs.planId()).noPresence(inputs.presenceMissing().orElse(null))
                .measuredUntil(inputs.measuredUntil()).chain(QualityChain.examine(window, inputs))
                .reviews(ReviewRetrospective.examine(window, inputs).orElse(null))
                .noReviews(ReviewRetrospective.missing(inputs).orElse(null))
                .footprint(FootprintSection.of(inputs)).usage(UsageSection.examine(window, inputs).orElse(null))
                .usageMissing(inputs.usage().rows().missing()).landing(inputs.landing()).instruments(List.of()).build();
        var domains = inputs.detectedDomains();
        var domainsUnread = domains.content() == null ? domains.missing() : domains.partialReason();
        var detected = aspects.stream().flatMap(aspect -> {
            if (domainsUnread != null) {
                return Stream.of(InstrumentCensus.unread(aspect, inputs, domainsUnread));
            }
            return domains.content().contains(aspect.domainId())
                    ? Stream.of(InstrumentCensus.examine(aspect, inputs)) : Stream.empty();
        });
        return plan.toBuilder().instruments(Stream.concat(
                InstrumentCensus.examine(plan, inputs, version).stream(), detected).toList()).build();
    }
}
