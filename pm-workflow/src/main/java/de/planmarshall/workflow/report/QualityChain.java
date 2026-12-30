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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingPhase;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.Share;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportQualityChain;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.core.store.ReportQualityChain.Stage;
import de.planmarshall.core.store.ReportQualityChain.StepRow;
import de.planmarshall.core.store.ReportQualityChain.YieldFigures;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.plan.PrunedElement;

/**
 * Derives the quality chain of the report (PM-WF-30, Phase Workflows § Quality Chain): whether each finding-filing step
 * ran, what it found, and at which stage each finding was caught. Everything is counted per plan first; the figures of
 * the report come from the rows of all its plans, by the same function for one plan and for a corpus.
 */
@UtilityClass
class QualityChain {

    /** The reason of the second reading's figure for a plan with one. */
    static final String ONE_READING = "one_reading";

    private static final String NOT_COMPOSED = "not_composed";
    private static final String WHOLE_PLAN = "plan";
    private static final Set<Resolution> COMMITTED = Set.of(Resolution.FIXED, Resolution.ACCEPTED,
            Resolution.TAKEN_INTO_ACCOUNT);
    private static final Set<Resolution> RELEASED = Set.of(Resolution.REJECTED, Resolution.SUPPRESSED);
    private static final Set<Resolution> SCORED = Set.of(Resolution.FIXED, Resolution.REJECTED);
    private static final Set<Resolution> RECORDED = Set.of(Resolution.ACCEPTED, Resolution.TAKEN_INTO_ACCOUNT,
            Resolution.SUPPRESSED);

    /**
     * The chain of one plan. The figures over its findings stand apart for each producer and the version it had.
     *
     * @param steps         a row per finding-filing step
     * @param declared      the sources each of these steps says it files
     * @param isLedgerRead  whether the findings ledger could be read
     * @param unattributed  the findings of no step that ran
     * @param secondReading what only the second code reading found
     * @param distance      the findings per stage
     * @param apart         the findings of the sources without a stage
     */
    @Builder
    record Part(List<StepRow> steps, Map<String, List<String>> declared, boolean isLedgerRead,
    List<Share> unattributed, List<Share> secondReading, Map<Stage, List<Share>> distance,
    Map<FindingSourceKind, List<Share>> apart) {
    }

    /** A finding with the firing that filed it. */
    private record Filed(Finding finding, Firing firing) {
    }

    /** Who made a finding: a step, a review bot, or the source where neither can be told. */
    private record Producer(String name, String version) {
    }

    /** Where a finding came from: a step or else its source, since when, and the firing that filed it if that ran. */
    private record Origin(String name, Instant at, @Nullable Firing firing) {
    }

    /** The findings by the step that filed them, and all of them by their producer. */
    private record Attribution(Map<String, List<Filed>> bySteps, Map<Producer, List<Finding>> byProducer,
    Set<Finding> attributed) {
    }

    static Part examine(ReportWindow window, QualityInputs inputs) {
        var presences = new HashMap<String, Presence>();
        window.filing().forEach(step -> presences.put(step.name(), presence(window, step, inputs)));
        var attribution = attribute(window, inputs);
        var steps = window.filing().stream().map(step -> row(window, step, inputs, presences.get(step.name()),
                attribution.bySteps().getOrDefault(step.name(), List.of()))).toList();
        return Part.builder().steps(steps).declared(window.filing().stream().collect(Collectors.toMap(
                FinalizeStepDescriptor::name, FinalizeStepDescriptor::filesFindings)))
                .isLedgerRead(inputs.findings().content() != null)
                .unattributed(unattributed(inputs, attribution))
                .secondReading(secondReading(inputs, attribution.byProducer()))
                .distance(tally(Stage.class, List.of(Stage.values()), stage -> shares(attribution.byProducer(),
                        finding -> stageOf(finding).isPresent(), finding -> stageOf(finding).filter(stage::equals)
                                .isPresent(), zeroReason(window, presences, sources(stage)))))
                .apart(tally(FindingSourceKind.class, ReportQualityChain.SOURCES_APART,
                        source -> shares(attribution.byProducer(), _ -> true, finding -> finding.source() == source,
                                zeroReason(window, presences, Set.of(source))))).build();
    }

    private static Attribution attribute(ReportWindow window, QualityInputs inputs) {
        var attribution = new Attribution(new HashMap<>(), new LinkedHashMap<>(), new HashSet<>());
        var isPresenceKnown = inputs.presenceMissing().isEmpty();
        for (var finding : ledger(inputs)) {
            var origin = origin(window, finding, inputs);
            var firing = origin.firing();
            if (firing != null && isPresenceKnown) {
                attribution.bySteps().computeIfAbsent(origin.name(), _ -> new ArrayList<>())
                        .add(new Filed(finding, firing));
                attribution.attributed().add(finding);
            }
            attribution.byProducer().computeIfAbsent(producer(finding, origin, inputs), _ -> new ArrayList<>())
                    .add(finding);
        }
        return attribution;
    }

    /**
     * The step whose task filed a finding, else the only step that files its source and fired before it. A finding of
     * another phase, or one made before that step fired, is not of the step. A step is named without a firing when its
     * record cannot be read, and when the firing is skipped or still open.
     */
    private static Origin origin(ReportWindow window, Finding finding, QualityInputs inputs) {
        var steps = window.filing().stream().filter(step -> !window.isOutside(step)).toList();
        var task = finding.queueTaskId();
        for (var step : steps) {
            var byTask = recordOf(step.name(), inputs).map(StepRecord::firings).orElse(List.of()).stream()
                    .filter(firing -> task != null && firing.queueTaskIds().contains(task)).findFirst();
            if (byTask.isPresent()) {
                return new Origin(step.name(), byTask.get().firedAt(),
                        byTask.filter(QualityChain::didRun).orElse(null));
            }
        }
        var bySource = steps.stream().filter(step -> step.filesFindings().contains(finding.source().wireName()))
                .map(FinalizeStepDescriptor::name).toList();
        if (bySource.size() == 1 && (finding.phase() == null || finding.phase() == FindingPhase.PHASE_6_FINALIZE)) {
            var step = bySource.getFirst();
            var last = recordOf(step, inputs).map(StepRecord::firings).orElse(List.of()).reversed().stream()
                    .filter(firing -> !firing.firedAt().isAfter(finding.createdAt())).findFirst();
            if (last.isPresent()) {
                return new Origin(step, last.get().firedAt(), last.filter(QualityChain::didRun).orElse(null));
            }
            if (inputs.steps().content() == null) {
                return new Origin(step, finding.createdAt(), null);
            }
        }
        return new Origin(finding.source().wireName(), finding.createdAt(), null);
    }

    private static Producer producer(Finding finding, Origin origin, QualityInputs inputs) {
        var bot = finding.botKind();
        if (bot != null) {
            return new Producer(bot, inputs.versionAt(bot, finding.createdAt()));
        }
        var name = finding.source() == FindingSourceKind.REVIEW ? finding.source().wireName() : origin.name();
        return new Producer(name, inputs.versionAt(name, origin.at()));
    }

    /** A figure per producer: its findings a condition holds for, over those that count at all. */
    private static List<Share> shares(Map<Producer, List<Finding>> byProducer, Predicate<Finding> population,
            Predicate<Finding> matching, ZeroReason zeroReason) {
        return byProducer.entrySet().stream().map(entry -> {
            var counted = entry.getValue().stream().filter(population).toList();
            return new Share(entry.getKey().name(), entry.getKey().version(), ReportCount.measured(
                    counted.stream().filter(matching).count(), counted.size(), zeroReason));
        }).filter(share -> share.count().population() > 0).toList();
    }

    /** The findings; none when the ledger cannot be read, which the figures then say. */
    private static List<Finding> ledger(QualityInputs inputs) {
        return inputs.findings().orElse(List.of());
    }

    private static Optional<StepRecord> recordOf(String step, QualityInputs inputs) {
        return Optional.ofNullable(inputs.steps().orElse(Map.of()).get(step));
    }

    /**
     * The firings in which a step ran, or claimed an outcome that was refused. A skipped firing did not run, and one
     * that is still open has not yet.
     */
    private static List<Firing> ran(String step, QualityInputs inputs) {
        return recordOf(step, inputs).map(StepRecord::firings).orElse(List.of()).stream()
                .filter(QualityChain::didRun).toList();
    }

    private static boolean didRun(Firing firing) {
        return firing.refused() != null || firing.outcome() != Firing.Outcome.RUNNING
                && firing.outcome() != Firing.Outcome.SKIPPED;
    }

    /** The last firing in which a step ran. */
    static Optional<Firing> lastRun(String step, QualityInputs inputs) {
        var firings = ran(step, inputs);
        return firings.isEmpty() ? Optional.empty() : Optional.of(firings.getLast());
    }

    /** A figure over the one ledger of the plan; a lower bound without a value when it cannot be read. */
    private static ReportCount counted(QualityInputs inputs, long value, long population, ZeroReason zeroReason) {
        return inputs.findings().content() == null ? ReportCount.floor(0, population).over(0, 1)
                : ReportCount.measured(value, population, zeroReason).over(1, 1);
    }

    private static Presence presence(ReportWindow window, FinalizeStepDescriptor step, QualityInputs inputs) {
        if (inputs.presenceMissing().isPresent()) {
            return Presence.INDETERMINATE;
        }
        if (window.isOutside(step)) {
            return Presence.AFTER_WINDOW;
        }
        var last = lastRun(step.name(), inputs);
        if (last.isPresent()) {
            return last.get().refused() == null ? Presence.FIRED : Presence.FIRED_BUT_REFUSED;
        }
        return recordOf(step.name(), inputs).isPresent()
                || window.inForce(step, inputs).steps().phase6().contains(step.name()) ? Presence.ADMITTED_NOT_FIRED
                : Presence.NOT_ADMITTED;
    }

    private static boolean hasFired(@Nullable Presence presence) {
        return presence == Presence.FIRED || presence == Presence.FIRED_BUT_REFUSED;
    }

    private static StepRow row(ReportWindow window, FinalizeStepDescriptor step, QualityInputs inputs,
            Presence presence, List<Filed> filed) {
        var inWindow = presence == Presence.AFTER_WINDOW ? Optional.<StepRecord>empty() : recordOf(step.name(), inputs);
        var firings = inWindow.isEmpty() ? List.<Firing>of() : ran(step.name(), inputs);
        var versions = firings.stream().flatMap(firing -> versions(step, firing, inputs, filed).stream()).distinct()
                .toList();
        return StepRow.builder().planId(inputs.planId()).stepId(step.name()).presence(presence)
                .reason(switch (presence) {
                    case NOT_ADMITTED -> pruneReason(window, step, inputs);
                    case ADMITTED_NOT_FIRED -> inWindow.map(QualityChain::reasonNotRun).orElse(null);
                    case FIRED, FIRED_BUT_REFUSED, AFTER_WINDOW, INDETERMINATE -> null;
                }).firings(firings.size())
                .assuranceVerdict(inWindow.map(each -> Objects.requireNonNullElse(
                        each.assuranceVerdict(), StepRow.UNADJUDICATED)).orElse(null))
                .structuralLimit(step.cannotReach()).versions(versions)
                .found(hasFired(presence) ? found(step, inputs, firings, filed) : null).build();
    }

    /** Why a step with a record never ran: the reason it was skipped for, else the outcome of its last firing. */
    private static String reasonNotRun(StepRecord step) {
        var reason = step.skipReason();
        return reason == null ? step.firings().getLast().outcome().wireName() : reason;
    }

    private static String pruneReason(ReportWindow window, FinalizeStepDescriptor step, QualityInputs inputs) {
        return window.inForce(step, inputs).pruned().stream()
                .filter(pruned -> pruned.element() == PrunedElement.Kind.STEP && pruned.id().equals(step.name()))
                .map(pruned -> pruned.reason().wireName()).findFirst().orElse(NOT_COMPOSED);
    }

    /**
     * The version of a step for a finding, with those of the reviewers when it files their comments: what it found is
     * theirs. A reviewer the caller handed no version for is left out.
     */
    private static String version(FinalizeStepDescriptor step, Instant firedAt, Instant foundAt,
            QualityInputs inputs) {
        var reviewers = new TreeSet<String>();
        if (step.filesFindings().contains(FindingSourceKind.REVIEW.wireName())) {
            Optional.ofNullable(inputs.reviews().roster()).ifPresent(roster -> reviewers.addAll(roster.enabled()));
            ledger(inputs).stream().map(Finding::botKind).filter(Objects::nonNull).forEach(reviewers::add);
        }
        return Stream.concat(Stream.of(inputs.versionAt(step.name(), firedAt)), reviewers.stream()
                .filter(bot -> !QualityInputs.UNSTATED.equals(inputs.versionAt(bot, foundAt)))
                .map(bot -> bot + "@" + inputs.versionAt(bot, foundAt))).collect(Collectors.joining("+"));
    }

    /** The versions one firing found something under, else the one it ran under. */
    private static List<String> versions(FinalizeStepDescriptor step, Firing firing, QualityInputs inputs,
            List<Filed> filed) {
        var found = filed.stream().filter(each -> each.firing().equals(firing))
                .map(each -> version(step, firing.firedAt(), each.finding().createdAt(), inputs)).distinct().sorted()
                .toList();
        return found.isEmpty() ? List.of(version(step, firing.firedAt(), firing.firedAt(), inputs)) : found;
    }

    /**
     * What a step found over its firings, with the firings of each of its versions as a population of their own. A
     * firing during which a reviewer changed counts for both versions, whose figures are never added.
     */
    private static YieldFigures found(FinalizeStepDescriptor step, QualityInputs inputs, List<Firing> firings,
            List<Filed> filed) {
        var populations = new TreeMap<String, Integer>();
        firings.forEach(firing -> versions(step, firing, inputs, filed)
                .forEach(version -> populations.merge(version, 1, Integer::sum)));
        return figures((matching, zeroReason) -> ReportCount.sumByProducer(populations.entrySet().stream()
                .map(entry -> new Share(step.name(), entry.getKey(), counted(inputs, filed.stream()
                        .filter(each -> version(step, each.firing().firedAt(), each.finding().createdAt(), inputs)
                                .equals(entry.getKey()))
                        .map(Filed::finding).filter(matching).count(), entry.getValue(), zeroReason)))
                .toList()), source -> step.filesFindings().contains(source.wireName()) ? ZeroReason.FIRED
                : ZeroReason.STRUCTURAL);
    }

    /** Counts the findings a condition holds for. */
    @FunctionalInterface
    private interface Counter {
        ReportCount count(Predicate<Finding> matching, ZeroReason zeroReason);
    }

    private static YieldFigures figures(Counter counter, Function<FindingSourceKind, ZeroReason> ofSource) {
        return YieldFigures.builder()
                .byResolution(tally(Resolution.class, List.of(Resolution.values()),
                        each -> counter.count(finding -> finding.resolution() == each, ZeroReason.FIRED)))
                .bySource(tally(FindingSourceKind.class, List.of(FindingSourceKind.values()),
                        each -> counter.count(finding -> finding.source() == each, ofSource.apply(each))))
                .bySeverity(tally(Severity.class, List.of(Severity.values()),
                        each -> counter.count(finding -> finding.severity() == each, ZeroReason.FIRED)))
                .bySuppressReason(tally(SuppressReason.class, List.of(SuppressReason.values()),
                        each -> counter.count(finding -> finding.suppressReason() == each, ZeroReason.FIRED)))
                .scored(counter.count(finding -> SCORED.contains(finding.resolution()), ZeroReason.FIRED))
                .recordedDecisions(counter.count(finding -> RECORDED.contains(finding.resolution()), ZeroReason.FIRED))
                .committed(counter.count(QualityChain::isCommitted, ZeroReason.FIRED))
                .released(counter.count(QualityChain::isReleased, ZeroReason.FIRED)).build();
    }

    private static <E extends Enum<E>, V> Map<E, V> tally(Class<E> type, Collection<E> members,
            Function<E, V> figure) {
        var tally = new EnumMap<E, V>(type);
        members.forEach(member -> tally.put(member, figure.apply(member)));
        return tally;
    }

    static boolean isCommitted(Finding finding) {
        return COMMITTED.contains(finding.resolution());
    }

    static boolean isReleased(Finding finding) {
        return RELEASED.contains(finding.resolution());
    }

    /** The findings of no step that ran. Whether a step ran cannot be told for a plan without an instance. */
    private static List<Share> unattributed(QualityInputs inputs, Attribution attribution) {
        return inputs.presenceMissing().map(reason -> withheld(ledger(inputs).size(), reason))
                .orElseGet(() -> shares(attribution.byProducer(), _ -> true,
                        finding -> !attribution.attributed().contains(finding), ZeroReason.FIRED));
    }

    /** A figure of the whole plan that is held back. */
    static List<Share> withheld(int population, String reason) {
        return List.of(new Share(WHOLE_PLAN, QualityInputs.UNSTATED, ReportCount.withheld(population, reason)));
    }

    /** Who made the findings of some figures, each with its version; nobody for a figure of the whole plan. */
    static Stream<String> producers(Collection<List<Share>> figures) {
        return figures.stream().flatMap(List::stream).filter(share -> !WHOLE_PLAN.equals(share.producer()))
                .map(Share::label);
    }

    private static List<Share> secondReading(QualityInputs inputs, Map<Producer, List<Finding>> byProducer) {
        Predicate<Finding> isCounted = finding -> finding.reading() != null && isCommitted(finding);
        if (inputs.codeReadings() < 2) {
            return withheld((int) ledger(inputs).stream().filter(isCounted).count(), ONE_READING);
        }
        var first = ledger(inputs).stream().filter(finding -> finding.reading() == Finding.Reading.FIRST).toList();
        return shares(byProducer, isCounted, finding -> finding.reading() == Finding.Reading.SECOND
                && first.stream().noneMatch(other -> duplicates(finding, other)), ZeroReason.FIRED);
    }

    /** The duplicate test of the closed suppression reasons: the same file, and there the same line or rule. */
    private static boolean duplicates(Finding finding, Finding other) {
        return finding.filePath() != null && finding.filePath().equals(other.filePath())
                && (finding.line() != null && finding.line().equals(other.line())
                || finding.ruleId() != null && finding.ruleId().equals(other.ruleId()));
    }

    /** The stage that catches findings of a source; empty for a source that has no place in their order. */
    static Optional<Stage> stageOf(Finding finding) {
        return Stage.of(finding.source(), finding.botKind() != null);
    }

    private static Set<FindingSourceKind> sources(Stage stage) {
        return Arrays.stream(FindingSourceKind.values()).filter(source -> Stream.of(true, false)
                .anyMatch(isByBot -> Stage.of(source, isByBot).filter(stage::equals).isPresent()))
                .collect(Collectors.toSet());
    }

    /** Why none of the sources filed anything: no step for it, none admitted, none run, or nothing found. */
    private static ZeroReason zeroReason(ReportWindow window, Map<String, Presence> presences,
            Set<FindingSourceKind> sources) {
        var steps = window.filing().stream().filter(step -> sources.stream()
                .anyMatch(source -> step.filesFindings().contains(source.wireName())))
                .map(step -> Objects.requireNonNull(presences.get(step.name()))).toList();
        if (steps.isEmpty() || steps.contains(Presence.INDETERMINATE)) {
            return ZeroReason.NO_COUNT;
        }
        if (steps.stream().anyMatch(QualityChain::hasFired)) {
            return ZeroReason.FIRED;
        }
        return steps.contains(Presence.ADMITTED_NOT_FIRED) ? ZeroReason.STARVED : ZeroReason.GATED;
    }

    /** The section over the rows of all plans. */
    static ReportQualityChain derive(List<Part> parts) {
        var steps = parts.stream().flatMap(part -> part.steps().stream()).toList();
        var inWindow = steps.stream().filter(step -> step.presence() != Presence.INDETERMINATE
                && step.presence() != Presence.AFTER_WINDOW).toList();
        var admitted = inWindow.stream().filter(step -> step.presence() != Presence.NOT_ADMITTED).count();
        var fired = inWindow.stream().filter(step -> step.presence() == Presence.FIRED).count();
        return ReportQualityChain.builder().steps(steps)
                .coverage(ReportCount.measured(fired, inWindow.size(),
                        admitted == 0 ? ZeroReason.GATED : ZeroReason.STARVED))
                .admitted(ReportCount.measured(admitted, inWindow.size(), ZeroReason.GATED))
                .found(pooled(steps.stream().filter(StepRow::fired).toList(), parts.getFirst().declared()))
                .unattributed(figure(parts, Part::unattributed)).secondReadingYield(secondReadingYield(parts))
                .escapeDistance(tally(Stage.class, List.of(Stage.values()),
                        stage -> figure(parts, part -> Objects.requireNonNull(part.distance().get(stage)))))
                .apart(tally(FindingSourceKind.class, ReportQualityChain.SOURCES_APART,
                        source -> figure(parts, part -> Objects.requireNonNull(part.apart().get(source)))))
                .build();
    }

    static ReportCount secondReadingYield(List<Part> parts) {
        return figure(parts, Part::secondReading);
    }

    /** A figure over the findings of all plans, each plan with its one ledger. */
    private static ReportCount figure(List<Part> parts, Function<Part, List<Share>> shares) {
        return ReportCount.sumByProducer(parts.stream().flatMap(part -> shares.apply(part).stream()).toList())
                .over((int) parts.stream().filter(Part::isLedgerRead).count(), parts.size());
    }

    private static YieldFigures pooled(List<StepRow> fired, Map<String, List<String>> declared) {
        return YieldFigures.builder()
                .byResolution(tally(Resolution.class, List.of(Resolution.values()),
                        each -> sum(fired, found -> found.byResolution().get(each))))
                .bySource(tally(FindingSourceKind.class, List.of(FindingSourceKind.values()),
                        each -> sum(declaring(fired, each, declared), found -> found.bySource().get(each))))
                .bySeverity(tally(Severity.class, List.of(Severity.values()),
                        each -> sum(fired, found -> found.bySeverity().get(each))))
                .bySuppressReason(tally(SuppressReason.class, List.of(SuppressReason.values()),
                        each -> sum(fired, found -> found.bySuppressReason().get(each))))
                .scored(sum(fired, YieldFigures::scored)).recordedDecisions(sum(fired, YieldFigures::recordedDecisions))
                .committed(sum(fired, YieldFigures::committed)).released(sum(fired, YieldFigures::released)).build();
    }

    /** The steps that say they file findings of a source, or did; all of them when none does. */
    private static List<StepRow> declaring(List<StepRow> fired, FindingSourceKind source,
            Map<String, List<String>> declared) {
        var declaring = fired.stream().filter(step -> declared.getOrDefault(step.stepId(), List.of())
                .contains(source.wireName()) || hasFound(Objects.requireNonNull(
                Objects.requireNonNull(step.found()).bySource().get(source)))).toList();
        return declaring.isEmpty() ? fired : declaring;
    }

    private static boolean hasFound(ReportCount count) {
        var value = count.value();
        return value != null && value > 0 || count.strata().stream().anyMatch(stratum -> hasFound(stratum.count()));
    }

    /** Adds one figure of the steps that ran, apart for each version of a step. All steps of a plan read one ledger. */
    static ReportCount sum(List<StepRow> fired, Function<YieldFigures, @Nullable ReportCount> figure) {
        var counts = fired.stream().map(step -> Objects.requireNonNull(figure.apply(
                Objects.requireNonNull(step.found())))).toList();
        var sum = ReportCount.sumByProducer(IntStream.range(0, fired.size()).mapToObj(index -> new Share(
                fired.get(index).stepId(), fired.get(index).versions().getLast(), counts.get(index))).toList());
        if (sum.storesReached() == null) {
            return sum;
        }
        var read = IntStream.range(0, fired.size()).filter(index -> Objects.equals(
                counts.get(index).storesReached(), counts.get(index).storesExpected()))
                .mapToObj(index -> fired.get(index).planId()).distinct().count();
        return sum.toBuilder().storesReached((int) read)
                .storesExpected((int) fired.stream().map(StepRow::planId).distinct().count()).build();
    }
}
