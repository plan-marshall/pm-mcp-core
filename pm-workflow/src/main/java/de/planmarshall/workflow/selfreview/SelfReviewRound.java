/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Hunk;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.SelfReviewRoundLog;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
import de.planmarshall.core.store.SelfReviewRoundRecord.Site;
import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.sanity.SurfacerSelection.Selection;
import de.planmarshall.workflow.selfreview.RoundCandidate.Origin;

/**
 * One round of the pre-submission self-review (PM-WF-29, PM-EXT-5): what the detectors and the plan's own runs put
 * before the review tasks, and what their verdicts make of the step.
 * <p>
 * The hunks are measured against the plan's base in every round, so a guard an earlier round removed stays visible. A
 * delta round narrows only which files bring candidates: those that changed since the last reviewed round, each change
 * with the whole passage around it, and those of the footprint that name what changed. The reach is the one of the
 * detectors over the whole footprint.
 *
 * @param scope         what the round covers
 * @param domains       the domains detected over the realized footprint
 * @param selection     the surfacers that apply to the realized footprint
 * @param surfacers     the surfacers that ran, in the order of their registration
 * @param reach         what their detectors reached
 * @param candidates    what the review tasks look at
 * @param unknownTarget the defect class the outline names when no registered detector knows it; {@code null} otherwise
 * @param idleTarget    the defect class the outline names when a registered detector knows it and its surfacer has no
 *                      file in this change; {@code null} otherwise
 * @param consumers     who uses the changed symbols from outside the footprint
 * @since 0.1
 */
@Builder
public record SelfReviewRound(RoundScope.Reviewable scope, List<String> domains, Selection selection,
List<Surfacer> surfacers, SurfacerReach reach, List<RoundCandidate> candidates, @Nullable String unknownTarget,
@Nullable String idleTarget, ExternalConsumers consumers) {

    /** The name of the candidates that are a change since the last reviewed round. */
    public static final String FIX_PASSAGE = "fix_passage";

    private static final String FACT_SCOPE = "scope";
    private static final String CHANGED_SINCE_LAST_REVIEWED = "changed since the last reviewed round";

    /** The reason of a round in which a review task submitted no verdict. */
    public static final String NOT_SUBMITTED = "not_submitted";

    /**
     * Copies the lists.
     *
     * @throws NullPointerException if a required component is {@code null}
     */
    public SelfReviewRound {
        Objects.requireNonNull(scope, FACT_SCOPE);
        domains = List.copyOf(Objects.requireNonNull(domains, "domains"));
        Objects.requireNonNull(selection, "selection");
        surfacers = List.copyOf(Objects.requireNonNull(surfacers, "surfacers"));
        Objects.requireNonNull(reach, "reach");
        Objects.requireNonNull(consumers, "consumers");
        candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
    }

    /**
     * Opens a round.
     *
     * @param registered the registered surfacers of every domain
     * @param input      what the round reads
     * @param lookup     finds the consumers of the changed symbols
     * @return the round, ready for its review tasks
     */
    public static SelfReviewRound open(Collection<? extends Surfacer> registered, RoundInput input,
            ConsumerLookup lookup) {
        Objects.requireNonNull(registered, "registered");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(lookup, "lookup");
        var footprint = input.surface().footprintPaths();
        var selection = SurfacerSelection.select(registered.stream().map(Surfacer::registration).toList(), List.of(),
                input.detectedDomains(), SurfacerSelection.contentClassesOf(footprint));
        var applicable = selection.applicable().stream().map(SurfacerSelection.RegisteredSurfacer::domainId)
                .collect(Collectors.toSet());
        var surfacers = registered.stream().filter(surfacer -> applicable.contains(surfacer.domainId()))
                .map(Surfacer.class::cast).toList();
        var detected = new ArrayList<SurfaceCandidate>();
        var kept = new ArrayList<RoundCandidate>();
        var closure = closure(surfacers, input);
        var writers = new HashMap<SurfaceCandidate, String>();
        var narrowed = narrowed(input, closure);
        for (var detector : detectors(surfacers)) {
            var found = detector.detect(input.surface());
            writers.putAll(writers(detector, input));
            detected.addAll(found);
            found.stream().filter(candidate -> narrowed.isEmpty() || !footprint.contains(candidate.path())
                    || narrowed.get().contains(candidate.path()))
                    .map(candidate -> new RoundCandidate(candidate, Origin.DETECTED, writers.get(candidate)))
                    .forEach(kept::add);
        }
        var target = input.targetClass();
        var seeding = detectors(surfacers).stream().filter(detector -> detector.name().equals(target)).toList();
        var isRegistered = registered.stream().flatMap(surfacer -> surfacer.detectors().stream())
                .anyMatch(detector -> detector.name().equals(target));
        var known = kept.stream().map(RoundCandidate::candidate).collect(Collectors.toCollection(HashSet::new));
        var seeded = seeding.stream().flatMap(detector -> detector.seed(input.surface()).stream()).toList();
        detected.addAll(seeded);
        seeded.stream().filter(known::add)
                .forEach(candidate -> kept.add(new RoundCandidate(candidate, Origin.SEEDED, writers.get(candidate))));
        passages(surfacers, input).forEach(each -> kept.add(new RoundCandidate(each, Origin.PASSAGE, null)));
        closure.forEach(each -> kept.add(new RoundCandidate(each, Origin.REFERENCE, null)));
        RunDiagnostics.of(input.diagnostics(), input.worktree(), input.surface().footprint())
                .forEach(each -> kept.add(new RoundCandidate(each, Origin.DIAGNOSTIC, null)));
        return SelfReviewRound.builder().scope(input.scope())
                .domains(input.detectedDomains().stream().sorted().toList()).selection(selection)
                .surfacers(surfacers).reach(SurfacerReach.of(surfacers, footprint, detected)).candidates(kept)
                .unknownTarget(isRegistered ? null : target)
                .idleTarget(isRegistered && seeding.isEmpty() ? target : null)
                .consumers(ExternalConsumers.of(changedSymbols(surfacers, input.surface().footprint()),
                        Set.copyOf(footprint), lookup))
                .build();
    }

    private static List<Detector> detectors(List<Surfacer> surfacers) {
        return surfacers.stream().flatMap(surfacer -> surfacer.detectors().stream()).toList();
    }

    private static List<DeclaredSymbol> changedSymbols(List<Surfacer> surfacers,
            List<ChangedContent> files) {
        return files.stream().flatMap(file -> surfacers.stream()
                .filter(surfacer -> surfacer.contentClasses().contains(file.contentClass()))
                .flatMap(surfacer -> surfacer.changedSymbols(file).stream())).toList();
    }

    /** The files of the footprint that name what changed since the last reviewed round. */
    private static List<SurfaceCandidate> closure(List<Surfacer> surfacers, RoundInput input) {
        return input.scope() instanceof RoundScope.Delta(_, var changed)
                ? ReferenceClosure.of(input.surface().footprint(), changed.stream().map(ChangedFile::path).toList(),
                changedSymbols(surfacers, input.sinceAnchor()))
                : List.of();
    }

    /**
     * The files that bring candidates to a delta round; empty for a full round, which narrows nothing. A changed file
     * the plan added, or one the fix deleted that the plan's change does not know, can have been moved there, so each
     * deleted file can be the one it was before.
     */
    private static Optional<Set<String>> narrowed(RoundInput input, List<SurfaceCandidate> closure) {
        if (!(input.scope() instanceof RoundScope.Delta(_, var changed))) {
            return Optional.empty();
        }
        var paths = new HashSet<String>();
        changed.forEach(file -> paths.addAll(input.surface().earlierPaths(file.path())));
        closure.forEach(candidate -> paths.add(candidate.path()));
        var known = input.surface().footprintPaths();
        input.sinceAnchor().stream().filter(file -> file.head() == null && !known.contains(file.path()))
                .forEach(gone -> input.surface().files(gone.contentClass()).stream()
                        .filter(file -> file.head() == null).forEach(file -> paths.add(file.path())));
        return Optional.of(paths);
    }

    /** Every hunk since the last reviewed round, widened to its passage; two hunks of one passage are one place. */
    private static List<SurfaceCandidate> passages(List<Surfacer> surfacers, RoundInput input) {
        if (!(input.scope() instanceof RoundScope.Delta(_, var changed))) {
            return List.of();
        }
        var passages = new ArrayList<SurfaceCandidate>();
        for (var file : changed) {
            if (isForeign(input, file.path())) {
                continue;
            }
            var head = input.surface().footprint().stream().filter(each -> each.path().equals(file.path())).findFirst()
                    .flatMap(ChangedContent::atHead).or(() -> sinceAnchor(input, file.path())
                    .flatMap(ChangedContent::atHead));
            if (head.isPresent()) {
                file.hunks().stream().map(hunk -> passage(surfacers, file.path(), head.get(), hunk)).distinct()
                        .map(lines -> SurfaceCandidate.atHead(FIX_PASSAGE, file.path(), lines, "changed lines",
                                CHANGED_SINCE_LAST_REVIEWED))
                        .forEach(passages::add);
            } else {
                var removed = deleted(input, file.path());
                if (removed.isPresent()) {
                    passages.add(removed.get());
                } else {
                    passages.addAll(changedLines(file));
                }
            }
        }
        return passages;
    }

    /** The changed lines of a file whose text was not handed: the hunks as they stand, without a wider passage. */
    private static List<SurfaceCandidate> changedLines(ChangedFile file) {
        if (file.hunks().isEmpty()) {
            return List.of(SurfaceCandidate.atHead(FIX_PASSAGE, file.path(), new LineRange(1, 1), "changed file",
                    CHANGED_SINCE_LAST_REVIEWED));
        }
        return file.hunks().stream().map(hunk -> {
            var first = Math.max(1, hunk.newStart());
            var last = Math.max(first, hunk.newStart() + Math.max(hunk.newCount() - 1, 0));
            return SurfaceCandidate.atHead(FIX_PASSAGE, file.path(), new LineRange(first, last), "changed lines",
                    CHANGED_SINCE_LAST_REVIEWED);
        }).toList();
    }

    /** Whether a changed file came with a merge: it is outside the plan's change, and none of its versions is there. */
    private static boolean isForeign(RoundInput input, String path) {
        return !input.versions().isEmpty() && !input.surface().footprintPaths().contains(path)
                && input.versions().stream().noneMatch(version -> version.path().equals(path));
    }

    /** The two texts of a file the fix changed; one it put back to the base is in no footprint. */
    private static Optional<ChangedContent> sinceAnchor(RoundInput input, String path) {
        return input.sinceAnchor().stream().filter(each -> each.path().equals(path)).findFirst();
    }

    /** A file the fix deleted, as it was at the last reviewed round. */
    private static Optional<SurfaceCandidate> deleted(RoundInput input, String path) {
        var before = sinceAnchor(input, path).filter(each -> each.head() == null).flatMap(ChangedContent::atBase);
        return before.map(text -> {
            var lines = text.lines().toList();
            return SurfaceCandidate.builder().detector(FIX_PASSAGE).path(path)
                    .lines(new LineRange(1, Math.max(1, lines.size()))).cause("deleted file")
                    .reason("deleted since the last reviewed round")
                    .removed(IntStream.rangeClosed(1, lines.size())
                            .mapToObj(line -> new SecurityGuardRemoved.RemovedLine(line, lines.get(line - 1)))
                            .toList())
                    .build();
        });
    }

    private static LineRange passage(List<Surfacer> surfacers, String path, String text, Hunk hunk) {
        var length = text.split("\n", -1).length;
        // a deletion leaves no line: what stands on both sides of it is what it has to fit
        var first = Math.clamp(hunk.newStart(), 1, length);
        var last = Math.clamp((long) hunk.newStart() + Math.max(hunk.newCount() - 1, hunk.newCount() == 0 ? 1 : 0),
                first, length);
        var lines = new LineRange(first, last);
        var contentClass = SurfacerSelection.contentClassOf(path);
        return surfacers.stream().filter(surfacer -> surfacer.contentClasses().contains(contentClass)).findFirst()
                .map(surfacer -> surfacer.enclosingPassage(text, lines))
                .orElseGet(() -> EnclosingPassage.paragraph(text, lines));
    }

    /**
     * The step or task after whose change each candidate was missing for good. The files are rebuilt as each change
     * left them, from the last one back, because a guard can move into another file before it is deleted there. Only
     * the number of equal parts tells whether a change removed one, because it can have moved the one that was left.
     */
    private static Map<SurfaceCandidate, String> writers(Detector detector, RoundInput input) {
        var writers = new HashMap<SurfaceCandidate, String>();
        var pending = new HashMap<>(detector.removals(input.surface()));
        if (pending.isEmpty()) {
            return writers;
        }
        var later = parts(detector, input.surface());
        Map<Detector.Removal, Detector.Removal> open = new LinkedHashMap<>();
        for (var removal : later) {
            open.put(removal, removal);
        }
        var versions = input.versions().stream().filter(version -> detector.contentClasses()
                .contains(SurfacerSelection.contentClassOf(version.path()))).toList();
        var replay = new SurfaceReplay(input.surface(), versions);
        if (!replay.isKnown()) {
            // a guard can have moved through each of the files, so no writer is certain
            return writers;
        }
        var unsure = new HashSet<SurfaceCandidate>();
        for (var written : replay.ends()) {
            var files = replay.after(written);
            var earlier = parts(detector, files);
            var still = stillMissing(open, earlier, later);
            pending.values().removeIf(each -> !still.keySet().containsAll(each));
            if (pending.isEmpty()) {
                break;
            }
            open = still;
            later = earlier;
            for (var candidate : pending.keySet()) {
                if (replay.isUnseen(candidate.path(), written, files)) {
                    // nobody knows what the file held then, so only an earlier change can be named
                    unsure.add(candidate);
                } else if (written == 0) {
                    // missing before the first change: a file whose texts were not handed lost it
                    writers.remove(candidate);
                } else {
                    writers.put(candidate, versions.get(written - 1).writer());
                    unsure.remove(candidate);
                }
            }
        }
        writers.keySet().removeAll(unsure);
        return writers;
    }

    private static List<Detector.Removal> parts(Detector detector, ReviewSurface surface) {
        return detector.removals(surface).values().stream().flatMap(List::stream)
                .sorted(Comparator.comparing(Detector.Removal::at)).toList();
    }

    /**
     * The removals that were missing one change earlier too, each with the one that was missing then in its place:
     * itself, or an equal one that this change wrote back while it took this one.
     */
    private static Map<Detector.Removal, Detector.Removal> stillMissing(Map<Detector.Removal, Detector.Removal> open,
            List<Detector.Removal> earlier, List<Detector.Removal> later) {
        var writtenBack = new ArrayList<>(earlier);
        writtenBack.removeAll(later);
        var still = new LinkedHashMap<Detector.Removal, Detector.Removal>();
        open.forEach((removal, current) -> {
            var equal = writtenBack.stream().filter(current::isLike).findFirst();
            if (earlier.contains(current)) {
                still.put(removal, current);
            } else if (equal.isPresent()) {
                writtenBack.remove(equal.get());
                still.put(removal, equal.get());
            }
        });
        return still;
    }

    /** @return whether the detectors covered the change; {@code REVIEWED} says only that a review can count */
    public Outcome coverage() {
        return switch (selection.outcome()) {
            case NOT_RUN -> Outcome.NOT_RUN;
            case NOT_COVERED -> Outcome.NOT_COVERED;
            case REVIEWED -> reach.examinedAny() ? Outcome.REVIEWED : Outcome.NOT_COVERED;
        };
    }

    /** @return why the detectors did not cover the change; empty when they did */
    public Optional<String> uncoveredReason() {
        if (coverage() == Outcome.REVIEWED) {
            return Optional.empty();
        }
        var reason = selection.reason();
        return Optional.of((reason == null ? SurfacerSelection.Reason.ZERO_DETECTORS : reason).wireName());
    }

    /**
     * The facts of the review tasks.
     *
     * @param history the stored rounds of the plan
     * @return the coverage, the candidates, the consumers and what the earlier rounds published
     */
    public Map<String, Object> facts(SelfReviewRoundLog.Lines history) {
        var earlier = history.rounds();
        var facts = new LinkedHashMap<String, Object>();
        switch (scope) {
            case RoundScope.Full(var reason) -> {
                facts.put(FACT_SCOPE, Scope.FULL.wireName());
                facts.put("scope_reason", reason.wireName());
            }
            case RoundScope.Delta(var anchor, _) -> {
                facts.put(FACT_SCOPE, Scope.DELTA.wireName());
                facts.put("anchor", anchor);
            }
        }
        facts.put("coverage", coverage().wireName());
        uncoveredReason().ifPresent(reason -> facts.put("coverage_reason", reason));
        facts.put("surfacers", surfacers.stream().map(each -> Map.of("domain", each.domainId(), "scope_statement",
                each.scopeStatement(), "structural_limit", each.structuralLimit(), "delta_coverage",
                each.deltaCoverage())).toList());
        var classes = new LinkedHashMap<String, Object>();
        reach.classes().forEach((name, each) -> classes.put(name, Map.of("state", each.state().wireName(), "files",
                each.files(), "files_with_candidates", each.filesWithCandidates(), "detectors", each.detectors())));
        facts.put("content_classes", classes);
        facts.put("unapplicable", reach.unapplicable());
        facts.put("not_scanned", reach.notScanned());
        facts.put("examined_zero", reach.examinedZero());
        facts.put("candidates", candidates.stream().map(RoundCandidate::asFact).toList());
        if (unknownTarget != null) {
            facts.put("unknown_target_class", unknownTarget);
        }
        if (idleTarget != null) {
            facts.put("unapplicable_target_class", idleTarget);
        }
        facts.put("symbols", consumers.asFacts());
        facts.put("consumers_not_derived", consumers.notDerived());
        facts.put("earlier_rounds", earlier.stream().map(round -> Map.of("round", round.round(), "cohort_size",
                round.cohortSize(), "findings_total", round.findingsTotal(), "findings_self_seeded",
                round.findingsSelfSeeded(), "repeat_sites", round.repeatSites())).toList());
        facts.put("earlier_rounds_unreadable", history.refused().size() + (history.tornTailOffset() == null ? 0 : 1));
        return facts;
    }

    /**
     * Closes the round over the tasks it expects and the findings it raised. A task without a verdict leaves the round
     * {@code not_run} and closes nothing, unless a blocking finding or the findings of another task decide it. A
     * blocking finding decides also over a change no detector covered; what was not covered stays named in the record.
     *
     * @param closing the expected tasks, the verdicts and the findings
     * @param history the stored rounds of the plan; a line that cannot be read keeps its number, and its candidates are
     *                in no total
     * @return the line to store; its {@code mayClose} says whether the step is done
     */
    public SelfReviewRoundRecord close(RoundClosing closing, SelfReviewRoundLog.Lines history) {
        var earlier = history.rounds();
        Objects.requireNonNull(closing, "closing");
        var covered = coverage();
        var decided = closing.verdict().orElse(null);
        Outcome outcome;
        RoundOutcome verdict;
        if (decided == RoundOutcome.FINDINGS) {
            outcome = Outcome.REVIEWED;
            verdict = RoundOutcome.FINDINGS;
        } else if (decided == null) {
            outcome = Outcome.NOT_RUN;
            verdict = null;
        } else if (covered == Outcome.REVIEWED) {
            outcome = Outcome.REVIEWED;
            verdict = decided;
        } else {
            outcome = covered;
            verdict = null;
        }
        return SelfReviewRoundRecord.builder()
                .round(Math.max(history.entries().size(),
                        earlier.stream().mapToInt(SelfReviewRoundRecord::round).max().orElse(0)) + 1)
                .at(closing.at()).base(closing.base()).headAtCompletion(closing.head())
                .scope(scope instanceof RoundScope.Delta ? Scope.DELTA : Scope.FULL)
                .anchor(scope instanceof RoundScope.Delta(var anchor, _) ? anchor : null)
                .outcome(outcome).reason(outcome == Outcome.REVIEWED ? null : reason(closing, decided))
                .verdict(verdict).mayClose(scope instanceof RoundScope.Full && verdict != null && verdict.clean())
                .domains(domains).detectors(detectorNames()).unapplicable(reach.unapplicable())
                .notScanned(reach.notScanned())
                .uncoveredContentClasses(selection.uncoveredContentClasses().stream().sorted().toList())
                .unknownTargetClass(unknownTarget).cohortSize(candidates.size())
                .cohortSizeTotal(candidates.size()
                        + earlier.stream().mapToInt(SelfReviewRoundRecord::cohortSize).sum())
                .findings(closing.findings().stream().map(finding -> site(finding, closing.fixCommits(), earlier))
                        .toList())
                .observedOutOfSurface(closing.observedOutOfSurface()).consumersNotDerived(consumers.notDerived())
                .build();
    }

    /** Why the change was not reviewed: a task closed without a verdict, or the detectors did not cover it. */
    private String reason(RoundClosing closing, @Nullable RoundOutcome decided) {
        var closed = closing.unsubmittedReason();
        if (decided == null) {
            return closed == null ? NOT_SUBMITTED : closed;
        }
        return uncoveredReason().orElse(closed == null ? NOT_SUBMITTED : closed);
    }

    private List<String> detectorNames() {
        return selection.applicable().stream().flatMap(surfacer -> surfacer.detectors().stream())
                .filter(name -> !reach.unapplicable().contains(name)).toList();
    }

    private static Site site(Finding finding, Set<String> fixCommits, List<SelfReviewRoundRecord> earlier) {
        var path = finding.filePath();
        // a line without a file names no place
        var line = path == null ? null : finding.line();
        var introduced = finding.introducedBy();
        var repeats = path == null ? 0 : (int) earlier.stream().filter(round -> round.findings().stream()
                .anyMatch(site -> path.equals(site.path()) && Objects.equals(site.line(), line))).count();
        return Site.builder().findingId(finding.findingId()).path(path).line(line)
                .selfSeeded(introduced != null && fixCommits.contains(introduced.commitSha())).repeatCount(repeats)
                .build();
    }
}
