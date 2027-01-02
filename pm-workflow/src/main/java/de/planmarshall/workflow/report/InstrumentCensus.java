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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.QualityReportRecord;
import de.planmarshall.core.store.QualityReportRecord.Note;
import de.planmarshall.core.store.QualityReportRecord.Status;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.State;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportFootprint;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.core.store.ReportReviews.Deficit;
import de.planmarshall.core.store.ReportReviews.GateVerdict;
import de.planmarshall.core.store.ReportReviews.PullRequestRow;
import de.planmarshall.core.store.ReportReviews.Reviewed;
import de.planmarshall.core.store.ReportReviews.ReviewedTree;
import de.planmarshall.core.store.ReportReviews.ReviewerRow;

/**
 * The instruments of a quality report (PM-WF-30, Phase Workflows § Instrument Contract): for every plan whether each
 * one measured and what it found, folded over the plans. The census counts them all, itself included.
 */
@UtilityClass
class InstrumentCensus {

    /**
     * What one instrument did for one plan.
     *
     * @param instrument  its name
     * @param declaration what it declares about itself
     * @param versions    the versions of what produced its input and its verdict
     * @param status      whether it measured
     * @param reason      why not; {@code null} when it did
     * @param notes       what it found
     */
    @Builder
    record Reading(String instrument, Instrument.Declaration declaration, List<String> versions, Status status,
    @Nullable String reason, List<Note> notes) {
    }

    /** Why an instrument did not measure. */
    private record Lack(Status status, @Nullable String reason) {
    }

    /** The built-in instruments over one plan. */
    static List<Reading> examine(PlanExamination plan, QualityInputs inputs, String engineVersion) {
        return Stream.of(Instrument.values()).map(instrument -> {
            var lack = lack(instrument, plan, inputs).orElseGet(() -> new Lack(Status.MEASURED, null));
            var versions = Stream.concat(Stream.of(engineVersion), producers(instrument, plan)).distinct().toList();
            return new Reading(instrument.wireName(), instrument.declaration(), versions, lack.status(),
                    lack.reason(), notes(instrument, plan));
        }).toList();
    }

    /** An aspect of a detected domain. */
    static Reading examine(RetrospectiveAspectInstrument aspect, QualityInputs inputs) {
        var result = aspect.examine(inputs);
        return new Reading(aspect.instrument(), aspect.declaration(),
                List.of(inputs.versionAt(aspect.instrument(), inputs.measuredUntil())),
                result.unmeasured() == null ? Status.MEASURED : Status.UNMEASURED, result.unmeasured(),
                result.findings().stream().map(found -> new Note(inputs.planId(), found.code(), found.detail()))
                        .toList());
    }

    /** An aspect whose domain detection could not be read. */
    static Reading unread(RetrospectiveAspectInstrument aspect, QualityInputs inputs, String reason) {
        return new Reading(aspect.instrument(), aspect.declaration(),
                List.of(inputs.versionAt(aspect.instrument(), inputs.measuredUntil())), Status.UNMEASURED, reason,
                List.of());
    }

    /** Who made the records an instrument reads, each with its version; nobody where the engine alone wrote them. */
    private static Stream<String> producers(Instrument instrument, PlanExamination plan) {
        var reviews = plan.reviews();
        return switch (instrument) {
            case POPULATIONS, PRESENCE, COVERAGE, FOOTPRINT, USAGE, CENSUS -> Stream.empty();
            case YIELD -> plan.chain().steps().stream()
                    .flatMap(step -> step.versions().stream().map(version -> step.stepId() + "@" + version));
            case SECOND_READING -> QualityChain.producers(List.of(plan.chain().secondReading()));
            case ESCAPE_DISTANCE -> QualityChain.producers(plan.chain().distance().values());
            case REVIEW_DEFICIT, REVIEWER_COVERAGE, GATE_ESCAPES, FALSE_POSITIVES, REVIEWED_TREE, BYPASS_AUDIT ->
                reviews == null ? Stream.empty() : reviews.versions().stream();
        };
    }

    private static Optional<Lack> lack(Instrument instrument, PlanExamination plan, QualityInputs inputs) {
        var ledger = notRead(inputs.findings());
        var instance = unmeasured(plan.noPresence());
        return switch (instrument) {
            case POPULATIONS, CENSUS -> Optional.empty();
            case PRESENCE, COVERAGE -> instance;
            case YIELD -> ledger.or(() -> instance);
            case ESCAPE_DISTANCE -> ledger.or(() -> notRead(inputs.steps()));
            case SECOND_READING -> ledger.or(() -> notRead(inputs.codeReadings()))
                    .or(() -> withheld(QualityChain.secondReadingYield(List.of(plan.chain()))));
            case FOOTPRINT -> ReportFootprint.MEASURED.equals(plan.footprint().state()) ? Optional.empty()
                    : unmeasured(plan.footprint().state());
            case REVIEW_DEFICIT, REVIEWED_TREE -> participation(plan, inputs).or(() -> rosterUnread(inputs));
            case BYPASS_AUDIT -> participation(plan, inputs).or(() -> roster(inputs))
                    .or(() -> notRead(inputs.reviews().waivers()));
            case REVIEWER_COVERAGE -> participation(plan, inputs).or(() -> roster(inputs))
                    .or(() -> withheld(Objects.requireNonNull(plan.reviews()).plan().coverage()));
            case FALSE_POSITIVES -> participation(plan, inputs).or(() -> roster(inputs)).or(() -> ledger)
                    .or(() -> rates(Objects.requireNonNull(plan.reviews())));
            case GATE_ESCAPES -> participation(plan, inputs).or(() -> roster(inputs)).or(() -> ledger)
                    .or(() -> Optional.of(Objects.requireNonNull(plan.reviews()).plan().gateVerdict())
                            .filter(verdict -> verdict != GateVerdict.SUBSTANTIATED)
                            .map(verdict -> new Lack(Status.WITHHELD, verdict.wireName())));
            case USAGE -> notRead(inputs.usage().rows()).or(() -> notRead(inputs.steps()))
                    .or(() -> notRead(inputs.usage().reEntered()));
        };
    }

    private static Optional<Lack> notRead(StoreReading<?> reading) {
        return unmeasured(reading.content() == null ? reading.missing() : reading.partialReason());
    }

    private static Optional<Lack> unmeasured(@Nullable String reason) {
        return reason == null ? Optional.empty() : Optional.of(new Lack(Status.UNMEASURED, reason));
    }

    private static Optional<Lack> withheld(ReportCount count) {
        return count.state() == State.WITHHELD ? Optional.of(new Lack(Status.WITHHELD, count.withheldReason()))
                : Optional.empty();
    }

    /**
     * Withheld when the rates of the reviewers with findings all are; one that is published leaves something measured,
     * and no rate at all is an answer too.
     */
    private static Optional<Lack> rates(ReviewRetrospective.Part reviews) {
        var rates = reviews.reviewers().stream().map(ReviewerRow::falsePositives)
                .filter(rate -> rate.state() != State.UNMEASURABLE).toList();
        if (rates.isEmpty() || rates.stream().anyMatch(rate -> rate.state() != State.WITHHELD)) {
            return Optional.empty();
        }
        return Optional.of(new Lack(Status.WITHHELD, rates.stream()
                .map(ReportCount::withheldReason).filter(Objects::nonNull).distinct()
                .collect(Collectors.joining("; "))));
    }

    private static Optional<Lack> roster(QualityInputs inputs) {
        var reading = inputs.reviews().roster();
        if (reading.content() == null) {
            return unmeasured(reading.missing());
        }
        if (reading.partial()) {
            return unmeasured(reading.partialReason());
        }
        return reading.content().asked() ? Optional.empty()
                : Optional.of(new Lack(Status.WITHHELD, Deficit.UNESTABLISHED.wireName()));
    }

    private static Optional<Lack> rosterUnread(QualityInputs inputs) {
        return notRead(inputs.reviews().roster());
    }

    private static Optional<Lack> participation(PlanExamination plan, QualityInputs inputs) {
        var participation = inputs.reviews().participation();
        return unmeasured(plan.noReviews()).or(() -> notRead(participation));
    }

    /** What an instrument found, said in words of the closed vocabularies of its section. */
    private static List<Note> notes(Instrument instrument, PlanExamination plan) {
        var notes = new ArrayList<Note>();
        if (instrument == Instrument.PRESENCE) {
            plan.chain().steps().stream().filter(step -> step.presence() == Presence.ADMITTED_NOT_FIRED
                    || step.presence() == Presence.FIRED_BUT_REFUSED)
                    .forEach(step -> notes.add(new Note(plan.planId(), step.presence().wireName(), step.stepId())));
        } else if (instrument == Instrument.FOOTPRINT) {
            plan.footprint().modifyShortfall()
                    .forEach(path -> notes.add(new Note(plan.planId(), "modify_shortfall", path)));
            plan.footprint().unplanned().forEach(path -> notes.add(new Note(plan.planId(), "unplanned", path)));
            if (plan.footprint().deliverablesUnread() != null) {
                notes.add(new Note(plan.planId(), "deliverables_unread", plan.footprint().deliverablesUnread()));
            }
        } else if (plan.reviews() != null) {
            notes.addAll(notes(instrument, plan.planId(), plan.reviews()));
        }
        return notes;
    }

    private static List<Note> notes(Instrument instrument, String planId, ReviewRetrospective.Part reviews) {
        var verdict = reviews.plan();
        return switch (instrument) {
            case REVIEW_DEFICIT -> verdict.deficit() == Deficit.CLEAN ? List.of()
                    : List.of(new Note(planId, verdict.deficit().wireName(), "the reviews of the plan"));
            case GATE_ESCAPES -> verdict.gateVerdict() == GateVerdict.SUBSTANTIATED ? List.of()
                    : List.of(new Note(planId, verdict.gateVerdict().wireName(), "the gates before the review"));
            case FALSE_POSITIVES -> reviews.reviewers().stream().flatMap(reviewer -> reviewer.contradictions().stream()
                    .map(code -> new Note(planId, code, reviewer.botKind()))).toList();
            case REVIEWED_TREE -> reviews.pullRequests().stream()
                    .filter(row -> row.reviewedTree() == ReviewedTree.STALE
                            || row.reviewedTree() == ReviewedTree.UNESTABLISHED)
                    .map(row -> new Note(planId, row.reviewedTree().wireName(), reviewed(row))).toList();
            case BYPASS_AUDIT -> reviews.pullRequests().stream().flatMap(row -> row.bypasses().stream()
                    .map(bypass -> new Note(planId, bypass.kind().wireName(), "#%d: %s".formatted(row.prNumber(),
                            bypass.waiverId() == null ? bypass.botKind()
                                    : bypass.botKind() + " by " + bypass.waiverId())))).toList();
            default -> List.of();
        };
    }

    private static String reviewed(PullRequestRow row) {
        if (row.reviewedTree() == ReviewedTree.UNESTABLISHED) {
            return "#%d: no review is known to cover %s".formatted(row.prNumber(), row.mergedHead());
        }
        return "#%d: %s was reviewed, %s was merged".formatted(row.prNumber(), String.join(", ", row.reviews().stream()
                .map(Reviewed::commit).filter(Objects::nonNull).distinct().toList()), row.mergedHead());
    }

    /** The instruments of all plans, each once: its versions, its weakest status and everything it found. */
    static List<QualityReportRecord.Instrument> fold(List<PlanExamination> plans) {
        var readings = plans.stream().flatMap(plan -> plan.instruments().stream()).toList();
        return new LinkedHashSet<>(readings.stream().map(Reading::instrument).toList()).stream()
                .map(name -> fold(name, readings.stream().filter(each -> each.instrument().equals(name)).toList()))
                .toList();
    }

    private static QualityReportRecord.Instrument fold(String name, List<Reading> readings) {
        var declaration = readings.getFirst().declaration();
        var reasons = readings.stream().map(Reading::reason).filter(Objects::nonNull).distinct()
                .collect(Collectors.joining("; "));
        return QualityReportRecord.Instrument.builder().instrument(name)
                .versions(readings.stream().flatMap(each -> each.versions().stream()).distinct().sorted().toList())
                .proves(declaration.proves()).falsifiablePreconditions(declaration.falsifiablePreconditions())
                .selfIncluded(declaration.notIncludedReason() == null)
                .selfIncludedReason(declaration.notIncludedReason())
                .status(readings.stream().map(Reading::status).max(Comparator.naturalOrder()).orElseThrow())
                .reason(reasons.isEmpty() ? null : reasons)
                .findings(readings.stream().flatMap(reading -> reading.notes().stream()).toList()).build();
    }

    /** The instruments that measured for every plan, over all of them. */
    static ReportCount count(List<QualityReportRecord.Instrument> instruments) {
        return ReportCount.measured(instruments.stream().filter(each -> each.status() == Status.MEASURED).count(),
                instruments.size(), ZeroReason.NO_COUNT);
    }
}
