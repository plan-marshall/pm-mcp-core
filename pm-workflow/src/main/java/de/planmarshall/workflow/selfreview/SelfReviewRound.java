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
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Hunk;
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
            writers.putAll(writers(detector, found, input));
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
            var head = input.surface().footprint().stream().filter(each -> each.path().equals(file.path())).findFirst()
                    .flatMap(ChangedContent::atHead);
            if (head.isPresent()) {
                file.hunks().stream().map(hunk -> passage(surfacers, file.path(), head.get(), hunk)).distinct()
                        .map(lines -> SurfaceCandidate.atHead(FIX_PASSAGE, file.path(), lines, "changed lines",
                                "changed since the last reviewed round"))
                        .forEach(passages::add);
            } else {
                deleted(input, file.path()).ifPresent(passages::add);
            }
        }
        return passages;
    }

    /** A file the fix deleted, as it was at the last reviewed round. */
    private static Optional<SurfaceCandidate> deleted(RoundInput input, String path) {
        return input.sinceAnchor().stream().filter(each -> each.path().equals(path) && each.head() == null).findFirst()
                .flatMap(ChangedContent::atBase).map(text -> {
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
     * left them, from the last one back, because a guard can move into another file before it is deleted there.
     */
    private static Map<SurfaceCandidate, String> writers(Detector detector, List<SurfaceCandidate> found,
            RoundInput input) {
        var writers = new HashMap<SurfaceCandidate, String>();
        var pending = found.stream().filter(candidate -> !candidate.removed().isEmpty())
                .collect(Collectors.toCollection(ArrayList::new));
        var versions = input.versions().stream().filter(version -> detector.contentClasses()
                .contains(SurfacerSelection.contentClassOf(version.path()))).toList();
        for (var written : ends(versions)) {
            var missing = detector.detect(after(input.surface(), versions, written));
            pending.removeIf(candidate -> missing.stream().noneMatch(each -> each.path().equals(candidate.path())
                    && each.removed().equals(candidate.removed())));
            for (var candidate : pending) {
                if (written == 0) {
                    // missing before the first change: a file whose texts were not handed lost it
                    writers.remove(candidate);
                } else {
                    writers.put(candidate, versions.get(written - 1).writer());
                }
            }
        }
        return writers;
    }

    /** The number of versions after each change, from the last one back to none; one change can write several files. */
    private static List<Integer> ends(List<RoundInput.FileVersion> versions) {
        return IntStream.rangeClosed(0, versions.size()).map(back -> versions.size() - back)
                .filter(count -> count == 0 || count == versions.size()
                        || !versions.get(count).writer().equals(versions.get(count - 1).writer()))
                .boxed().toList();
    }

    /**
     * The surface as the first changes left it. A file without a text of its own stands as it is at the head, a renamed
     * one has the text the last change left under its old or its new path, and a file that a change wrote and a later
     * one took back is part of the change in between.
     */
    private static ReviewSurface after(ReviewSurface surface, List<RoundInput.FileVersion> versions, int written) {
        var handed = versions.stream().map(RoundInput.FileVersion::path).collect(Collectors.toSet());
        var texts = new HashMap<String, @Nullable String>();
        versions.subList(0, written).forEach(version -> texts.put(version.path(), version.text()));
        var own = new HashSet<>(surface.footprintPaths());
        var files = new ArrayList<ChangedContent>();
        for (var file : surface.footprint()) {
            var before = file.basePath();
            var paths = before == null || own.contains(before) ? List.of(file.path()) : List.of(file.path(), before);
            var last = last(versions.subList(0, written), paths);
            if (last.isPresent()) {
                add(files, file, last.get().text());
            } else {
                add(files, file, paths.stream().anyMatch(handed::contains) ? file.base() : file.head());
            }
        }
        surface.footprint().stream().map(ChangedContent::basePath).filter(Objects::nonNull).forEach(own::add);
        var context = new ArrayList<ChangedContent>();
        for (var file : surface.context()) {
            if (texts.containsKey(file.path())) {
                own.add(file.path());
                add(files, file, texts.get(file.path()));
            } else {
                context.add(file);
            }
        }
        texts.entrySet().stream().filter(entry -> entry.getValue() != null && !own.contains(entry.getKey()))
                .map(entry -> new ChangedContent(entry.getKey(), null, null, entry.getValue())).forEach(files::add);
        return new ReviewSurface(files, context);
    }

    /**
     * What the last change that wrote one of the paths left. A move writes both of them, and the text is under one; it
     * counts when no other change came in between.
     */
    private static Optional<RoundInput.FileVersion> last(List<RoundInput.FileVersion> written, List<String> paths) {
        var latest = paths.stream().map(path -> IntStream.range(0, written.size())
                        .filter(index -> written.get(index).path().equals(path)).max())
                .flatMapToInt(OptionalInt::stream).boxed().sorted(Comparator.reverseOrder()).toList();
        if (latest.isEmpty()) {
            return Optional.empty();
        }
        var end = latest.getFirst();
        var last = written.get(end);
        return latest.stream().filter(index -> written.subList(index, end).stream()
                        .allMatch(version -> version.writer().equals(last.writer())))
                .map(written::get).filter(version -> version.text() != null).findFirst().or(() -> Optional.of(last));
    }

    private static void add(List<ChangedContent> files, ChangedContent file, @Nullable String text) {
        if (text != null || file.base() != null) {
            files.add(new ChangedContent(file.path(), file.basePath(), file.base(), text));
        }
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
     * Closes the round.
     *
     * @param closing the verdicts and the findings
     * @param history the stored rounds of the plan; a line that cannot be read keeps its number, and its candidates are
     *                in no total
     * @return the line to store; its {@code mayClose} says whether the step is done
     */
    public SelfReviewRoundRecord close(RoundClosing closing, SelfReviewRoundLog.Lines history) {
        var earlier = history.rounds();
        Objects.requireNonNull(closing, "closing");
        var covered = coverage();
        var verdict = covered == Outcome.REVIEWED ? closing.verdict().orElse(null) : null;
        var outcome = covered == Outcome.REVIEWED && verdict == null ? Outcome.NOT_RUN : covered;
        return SelfReviewRoundRecord.builder()
                .round(Math.max(history.entries().size(),
                        earlier.stream().mapToInt(SelfReviewRoundRecord::round).max().orElse(0)) + 1)
                .at(closing.at()).base(closing.base()).headAtCompletion(closing.head())
                .scope(scope instanceof RoundScope.Delta ? Scope.DELTA : Scope.FULL)
                .anchor(scope instanceof RoundScope.Delta(var anchor, _) ? anchor : null)
                .outcome(outcome).reason(outcome == Outcome.REVIEWED ? null : reason(closing))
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

    /** Why the change was not reviewed: the detectors did not cover it, or a task closed without a verdict. */
    private String reason(RoundClosing closing) {
        var closed = closing.unsubmittedReason();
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
