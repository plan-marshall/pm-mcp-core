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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Hunk;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
import de.planmarshall.core.store.SelfReviewRoundRecord.Site;
import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.sanity.SurfacerSelection.Selection;
import de.planmarshall.workflow.selfreview.RoundCandidate.Origin;

/**
 * One round of the pre-submission self-review (PM-WF-28, PM-EXT-5): what the detectors and the plan's own runs put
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
 * @param reach         what their detectors reached
 * @param candidates    what the review tasks look at
 * @param unknownTarget the defect class the outline names when no detector knows it; {@code null} otherwise
 * @param consumers     who uses the changed symbols from outside the footprint
 * @since 0.1
 */
@Builder
public record SelfReviewRound(RoundScope.Reviewable scope, List<String> domains, Selection selection,
SurfacerReach reach, List<RoundCandidate> candidates, @Nullable String unknownTarget, ExternalConsumers consumers) {

    /** The name of the candidates that are a change since the last reviewed round. */
    public static final String FIX_PASSAGE = "fix_passage";

    /** The reason of a round in which a review task submitted no verdict. */
    public static final String NOT_SUBMITTED = "not_submitted";

    /**
     * Copies the candidates.
     *
     * @throws NullPointerException if a required component is {@code null}
     */
    public SelfReviewRound {
        Objects.requireNonNull(scope, "scope");
        domains = List.copyOf(Objects.requireNonNull(domains, "domains"));
        Objects.requireNonNull(selection, "selection");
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
        var surfacers = registered.stream().filter(surfacer -> applicable.contains(surfacer.domainId())).toList();
        var detected = new ArrayList<SurfaceCandidate>();
        var kept = new ArrayList<RoundCandidate>();
        var closure = closure(surfacers, input);
        var narrowed = narrowed(input, closure);
        for (var detector : detectors(surfacers)) {
            var found = detector.detect(input.surface());
            detected.addAll(found);
            found.stream().filter(candidate -> narrowed.isEmpty() || !footprint.contains(candidate.path())
                    || narrowed.get().contains(candidate.path()))
                    .map(candidate -> new RoundCandidate(candidate, Origin.DETECTED,
                            removedBy(detector, candidate, input).orElse(null)))
                    .forEach(kept::add);
        }
        var target = input.targetClass();
        var seeding = detectors(surfacers).stream().filter(detector -> detector.name().equals(target)).toList();
        var known = kept.stream().map(RoundCandidate::candidate).collect(Collectors.toCollection(HashSet::new));
        seeding.stream().flatMap(detector -> detector.seed(input.surface()).stream()).filter(known::add)
                .forEach(candidate -> kept.add(new RoundCandidate(candidate, Origin.SEEDED, null)));
        passages(surfacers, input).forEach(each -> kept.add(new RoundCandidate(each, Origin.PASSAGE, null)));
        closure.forEach(each -> kept.add(new RoundCandidate(each, Origin.REFERENCE, null)));
        RunDiagnostics.of(input.diagnostics(), input.worktree(), input.surface().footprint())
                .forEach(each -> kept.add(new RoundCandidate(each, Origin.DIAGNOSTIC, null)));
        return SelfReviewRound.builder().scope(input.scope())
                .domains(input.detectedDomains().stream().sorted().toList()).selection(selection)
                .reach(SurfacerReach.of(surfacers, footprint, detected)).candidates(kept)
                .unknownTarget(seeding.isEmpty() ? target : null)
                .consumers(ExternalConsumers.of(changedSymbols(surfacers, input.surface().footprint()),
                        Set.copyOf(footprint), lookup))
                .build();
    }

    private static List<Detector> detectors(List<? extends Surfacer> surfacers) {
        return surfacers.stream().flatMap(surfacer -> surfacer.detectors().stream()).toList();
    }

    private static List<DeclaredSymbol> changedSymbols(List<? extends Surfacer> surfacers,
            List<ChangedContent> files) {
        return files.stream().flatMap(file -> surfacers.stream()
                .filter(surfacer -> surfacer.contentClasses().contains(file.contentClass()))
                .flatMap(surfacer -> surfacer.changedSymbols(file).stream())).toList();
    }

    /** The files of the footprint that name what changed since the last reviewed round. */
    private static List<SurfaceCandidate> closure(List<? extends Surfacer> surfacers, RoundInput input) {
        return input.scope() instanceof RoundScope.Delta(var _, var changed)
                ? ReferenceClosure.of(input.surface().footprint(), changed.stream().map(ChangedFile::path).toList(),
                        changedSymbols(surfacers, input.sinceAnchor()))
                : List.of();
    }

    /** The files that bring candidates to a delta round; empty for a full round, which narrows nothing. */
    private static Optional<Set<String>> narrowed(RoundInput input, List<SurfaceCandidate> closure) {
        if (!(input.scope() instanceof RoundScope.Delta(var _, var changed))) {
            return Optional.empty();
        }
        var paths = new HashSet<String>();
        changed.forEach(file -> paths.add(file.path()));
        closure.forEach(candidate -> paths.add(candidate.path()));
        return Optional.of(paths);
    }

    /** Every hunk since the last reviewed round, widened to its passage; two hunks of one passage are one place. */
    private static List<SurfaceCandidate> passages(List<? extends Surfacer> surfacers, RoundInput input) {
        if (!(input.scope() instanceof RoundScope.Delta(var _, var changed))) {
            return List.of();
        }
        var passages = new ArrayList<SurfaceCandidate>();
        for (var file : changed) {
            input.surface().footprint().stream().filter(each -> each.path().equals(file.path())).findFirst()
                    .flatMap(ChangedContent::atHead).ifPresent(text -> file.hunks().stream()
                            .map(hunk -> passage(surfacers, file.path(), text, hunk)).distinct()
                            .map(lines -> SurfaceCandidate.atHead(FIX_PASSAGE, file.path(), lines, "changed lines",
                                    "changed since the last reviewed round"))
                            .forEach(passages::add));
        }
        return passages;
    }

    private static LineRange passage(List<? extends Surfacer> surfacers, String path, String text, Hunk hunk) {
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

    /** The step or task after whose change the guard was missing for good. */
    private static Optional<String> removedBy(Detector detector, SurfaceCandidate candidate, RoundInput input) {
        if (candidate.removed().isEmpty()) {
            return Optional.empty();
        }
        var file = input.surface().footprint().stream().filter(each -> each.path().equals(candidate.path()))
                .findFirst().orElseThrow();
        var writer = Optional.<String>empty();
        for (var version : input.versions().reversed()) {
            if (version.path().equals(candidate.path())) {
                var after = new ChangedContent(file.path(), file.basePath(), file.base(), version.text());
                if (detector.detect(ReviewSurface.of(List.of(after))).stream()
                        .noneMatch(each -> each.removed().equals(candidate.removed()))) {
                    return writer;
                }
                writer = Optional.of(version.writer());
            }
        }
        return writer;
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
     * @param earlier the rounds before this one
     * @return the coverage, the candidates, the consumers and what the earlier rounds published
     */
    public Map<String, Object> facts(List<SelfReviewRoundRecord> earlier) {
        var facts = new LinkedHashMap<String, Object>();
        switch (scope) {
            case RoundScope.Full(var reason) -> {
                facts.put("scope", Scope.FULL.wireName());
                facts.put("scope_reason", reason.wireName());
            }
            case RoundScope.Delta(var anchor, var _) -> {
                facts.put("scope", Scope.DELTA.wireName());
                facts.put("anchor", anchor);
            }
        }
        facts.put("coverage", coverage().wireName());
        uncoveredReason().ifPresent(reason -> facts.put("coverage_reason", reason));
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
        facts.put("symbols", consumers.asFacts());
        facts.put("consumers_not_derived", consumers.notDerived());
        facts.put("earlier_rounds", earlier.stream().map(round -> Map.of("round", round.round(), "cohort_size",
                round.cohortSize(), "findings_total", round.findingsTotal(), "findings_self_seeded",
                round.findingsSelfSeeded(), "repeat_sites", round.repeatSites())).toList());
        return facts;
    }

    /**
     * Closes the round.
     *
     * @param closing the verdicts and the findings
     * @param earlier the rounds before this one, in their order
     * @return the line to store; its {@code mayClose} says whether the step is done
     */
    public SelfReviewRoundRecord close(RoundClosing closing, List<SelfReviewRoundRecord> earlier) {
        Objects.requireNonNull(closing, "closing");
        Objects.requireNonNull(earlier, "earlier");
        var covered = coverage();
        var verdict = covered == Outcome.REVIEWED ? closing.verdict().orElse(null) : null;
        var outcome = covered == Outcome.REVIEWED && verdict == null ? Outcome.NOT_RUN : covered;
        return SelfReviewRoundRecord.builder()
                .round(earlier.stream().mapToInt(SelfReviewRoundRecord::round).max().orElse(0) + 1)
                .at(closing.at()).base(closing.base()).headAtCompletion(closing.head())
                .scope(scope instanceof RoundScope.Delta ? Scope.DELTA : Scope.FULL)
                .anchor(scope instanceof RoundScope.Delta(var anchor, var _) ? anchor : null)
                .outcome(outcome).reason(outcome == Outcome.REVIEWED ? null : uncoveredReason().orElse(NOT_SUBMITTED))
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

    private List<String> detectorNames() {
        return selection.applicable().stream().flatMap(surfacer -> surfacer.detectors().stream())
                .filter(name -> !reach.unapplicable().contains(name)).toList();
    }

    private static Site site(Finding finding, Set<String> fixCommits, List<SelfReviewRoundRecord> earlier) {
        var path = finding.filePath();
        var line = finding.line();
        var introduced = finding.introducedBy();
        var repeats = path == null ? 0 : (int) earlier.stream().filter(round -> round.findings().stream()
                .anyMatch(site -> path.equals(site.path()) && Objects.equals(site.line(), line))).count();
        return Site.builder().findingId(finding.findingId()).path(path).line(line)
                .selfSeeded(introduced != null && fixCommits.contains(introduced.commitSha())).repeatCount(repeats)
                .build();
    }
}
