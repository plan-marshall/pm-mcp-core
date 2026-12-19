/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.spi.ArchivedFindingsReader;
import de.planmarshall.core.spi.ArchivedFindingsReader.Archive;
import de.planmarshall.core.spi.ArchivedFindingsReader.Plan;
import de.planmarshall.core.spi.ArchivedFindingsReader.RoundRecord;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The removed-guard rule of the security audit calibration (Phase Workflows § Security Audit Calibration, item 6;
 * Domain Extensions § Removed Guards): when the removed lines of a self-review surfacer's removed-guard candidate were
 * added by the fix commit of an earlier security finding, the server files a blocking {@code self_review} finding of
 * type {@link FindingType#SECURITY_GUARD_REMOVED} instead of leaving the candidate to {@code review-code}.
 * <p>
 * The candidate's removed lines are blamed at the plan's base commit through the {@link BlamePort} this class
 * declares. The blame port is the only route to git blame; its adapter over {@code PLAN-PV-01} D4's {@code git.blame}
 * is owed to {@code plan-marshall-mcp} (H1, F-21), because {@code pm-workflow} cannot call {@code GitOperations}.
 * The earlier security finding and its fix commit are read through {@link ArchivedFindingsReader} (deliverable 3's
 * port):
 * the reader hands every ledger version of a plan's findings, and the last record of a finding id is its current
 * record ({@code FindingLedger.current}); a per-round record names the findings its round carried and its fix commit,
 * and the current finding must be a {@code security_audit} finding resolved {@code fixed}. No edge exists to
 * {@code PLAN-CL-41}.
 * <p>
 * The filed finding is blocking, names the earlier finding, its plan and its fix commit in its summary, and carries the
 * earlier finding's severity. Detection of the removed guard itself stays the surfacer's; when no earlier security fix
 * added the removed lines the candidate is unchanged ({@link Unchanged}); an unreadable blame leaves the candidate
 * unchanged and reports the reason ({@link Unreadable}), and an unreadable archive does so only when no readable archive
 * matched an earlier fix (a match wins). The caller files the returned finding through its findings write seam; the
 * finding is server-filed, not model-filed, and carries the candidate's file path at its raised head, so the assembly's
 * filing route must accept it when the head deleted the whole file (model-filing grounding refuses an absent path).
 *
 * @since 0.1
 */
public final class SecurityGuardRemoved {

    private static final Pattern COMMIT_SHA = Pattern.compile("^[0-9a-f]{40}$");

    private final ArchivedFindingsReader archive;
    private final Supplier<String> findingIds;
    private final Clock clock;

    /**
     * @param archive    the port over the archived plans' findings and per-round records
     * @param findingIds allocates the finding id of a filed guard finding
     * @param clock      the clock of the finding's creation instant
     * @throws NullPointerException if an argument is {@code null}
     */
    public SecurityGuardRemoved(ArchivedFindingsReader archive, Supplier<String> findingIds, Clock clock) {
        this.archive = Objects.requireNonNull(archive, "archive");
        this.findingIds = Objects.requireNonNull(findingIds, "findingIds");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Judges one removed-guard candidate: files a security-guard-removed finding when a removed line was added by the
     * fix commit of an earlier security finding.
     *
     * @param candidate the surfacer's removed-guard candidate
     * @param blame     the blame port at the plan's base commit
     * @return the filed finding, the unchanged candidate, or the reported unreadability
     * @throws NullPointerException if an argument is {@code null}
     */
    public Outcome file(Candidate candidate, BlamePort blame) {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(blame, "blame");
        var blamed = Objects.requireNonNull(blame.blame(candidate.baseCommit(), candidate.blamePath()), "blamed");
        if (blamed instanceof BlameRead.Unreadable(var reason)) {
            return new Unreadable(reason);
        }
        var lines = ((BlameRead.Lines) blamed).lines();
        var coverage = coverageProblem(candidate, lines);
        if (coverage.isPresent()) {
            return new Unreadable(coverage.get());
        }
        var archiveRead = Objects.requireNonNull(archive.readArchive(), "archive");
        var earlierFixes = earlierFixes(archiveRead);
        var match = match(candidate, lines, earlierFixes);
        if (match.isPresent()) {
            return new Filed(finding(candidate, match.get()));
        }
        if (!archiveRead.unreadable().isEmpty()) {
            return new Unreadable("the archive could not be read: " + String.join(", ", archiveRead.unreadable()));
        }
        return new Unchanged();
    }

    private Finding finding(Candidate candidate, EarlierFix earlier) {
        var summary = ("security_guard_removed: the removed guard in '%s' was added by fix commit %s of security "
                + "finding %s in plan %s").formatted(candidate.filePath(), earlier.fixCommit(),
                earlier.finding().findingId(), earlier.planId());
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId(Objects.requireNonNull(findingIds.get(), "findingId"))
                .source(FindingSourceKind.SELF_REVIEW)
                .findingType(FindingType.SECURITY_GUARD_REMOVED)
                .severity(earlier.finding().severity())
                .blocking(true)
                .status(FindingStatus.OPEN)
                .resolution(Resolution.PENDING)
                .filePath(candidate.filePath())
                .raisedAtHead(candidate.headCommit())
                .summary(summary)
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(clock.instant())
                .build();
    }

    private static Optional<String> coverageProblem(Candidate candidate, List<BlamedLine> lines) {
        if (lines.isEmpty()) {
            return Optional.of("the blame returned no lines");
        }
        var blamedLines = new HashMap<Integer, String>();
        for (var line : lines) {
            blamedLines.putIfAbsent(line.line(), line.commit());
        }
        for (var removed : candidate.removedLines()) {
            if (!blamedLines.containsKey(removed.line())) {
                return Optional.of("the blame does not cover the removed line " + removed.line());
            }
        }
        return Optional.empty();
    }

    private static Optional<EarlierFix> match(Candidate candidate, List<BlamedLine> lines,
            List<EarlierFix> earlierFixes) {
        var commitByLine = new HashMap<Integer, String>();
        for (var line : lines) {
            commitByLine.putIfAbsent(line.line(), line.commit());
        }
        var matches = new ArrayList<EarlierFix>();
        for (var removed : candidate.removedLines()) {
            var commit = commitByLine.get(removed.line());
            earlierFixes.stream().filter(fix -> fix.fixCommit().equals(commit)).forEach(matches::add);
        }
        return matches.stream().min(Comparator.comparingInt((EarlierFix fix) -> fix.finding().severity().ordinal())
                .thenComparing(EarlierFix::planId).thenComparing(fix -> fix.finding().findingId()));
    }

    private static List<EarlierFix> earlierFixes(Archive archive) {
        var fixes = new ArrayList<EarlierFix>();
        for (var plan : archive.plans()) {
            addPlanFixes(plan, fixes);
        }
        fixes.sort(Comparator.comparing(EarlierFix::planId)
                .thenComparing(fix -> fix.finding().findingId()));
        return fixes;
    }

    private static void addPlanFixes(Plan plan, List<EarlierFix> fixes) {
        var findingsById = new HashMap<String, Finding>();
        for (var finding : plan.findings()) {
            findingsById.put(finding.findingId(), finding);
        }
        var fixingRounds = new HashMap<String, RoundRecord>();
        for (var round : plan.roundRecords()) {
            for (var findingId : round.findingIds()) {
                fixingRounds.merge(findingId, round,
                        (first, second) -> second.round() > first.round() ? second : first);
            }
        }
        for (var entry : fixingRounds.entrySet()) {
            var round = entry.getValue();
            if (round.fixCommit() == null) {
                continue;
            }
            var finding = findingsById.get(entry.getKey());
            if (isEarlierSecurityFix(finding)) {
                fixes.add(new EarlierFix(round.fixCommit(), plan.planId(),
                        Objects.requireNonNull(finding, "finding")));
            }
        }
    }

    private static boolean isEarlierSecurityFix(@Nullable Finding finding) {
        return finding != null && finding.source() == FindingSourceKind.SECURITY_AUDIT
                && finding.resolution() == Resolution.FIXED;
    }

    /**
     * One removed line of a candidate, at the plan's base commit.
     *
     * @param line the 1-based line number at the base commit; at least 1
     * @param text the removed line's text
     * @since 0.1
     */
    public record RemovedLine(int line, String text) {

        /**
         * @throws NullPointerException     if the text is {@code null}
         * @throws IllegalArgumentException if the line is below 1
         */
        public RemovedLine {
            Objects.requireNonNull(text, "text");
            if (line < 1) {
                throw new IllegalArgumentException("line must be at least 1");
            }
        }
    }

    /**
     * A self-review surfacer's removed-guard candidate: the file at the head, the base path (a rename's earlier path;
     * {@code null} when unchanged), the plan's base commit the removed lines are blamed at, the head the finding is
     * raised at, and the removed lines.
     *
     * @param filePath     the file the removed guard lies in at the head, where the finding is filed; non-blank
     * @param baseFilePath the file's path at the base commit; {@code null} when it is the same as {@code filePath}
     * @param baseCommit   the plan's base commit, the revision the blame is taken at; 40 lower-case hexadecimal digits
     * @param headCommit   the head the finding is raised at; 40 lower-case hexadecimal digits
     * @param removedLines the removed lines, at their line numbers at the base commit; non-empty
     * @since 0.1
     */
    @Builder
    public record Candidate(String filePath, @Nullable String baseFilePath, String baseCommit, String headCommit,
    List<RemovedLine> removedLines) {

        /**
         * @throws NullPointerException     if a required component or a removed line is {@code null}
         * @throws IllegalArgumentException if the file or base path is blank, a commit is not a 40-digit SHA, or no
         *                                  removed line is listed
         */
        public Candidate {
            Objects.requireNonNull(filePath, "filePath");
            Objects.requireNonNull(baseCommit, "baseCommit");
            Objects.requireNonNull(headCommit, "headCommit");
            removedLines = List.copyOf(Objects.requireNonNull(removedLines, "removedLines"));
            if (filePath.isBlank()) {
                throw new IllegalArgumentException("filePath must not be blank");
            }
            if (baseFilePath != null && baseFilePath.isBlank()) {
                throw new IllegalArgumentException("baseFilePath must not be blank");
            }
            if (!COMMIT_SHA.matcher(baseCommit).matches()) {
                throw new IllegalArgumentException("baseCommit must be a 40-digit lower-case SHA");
            }
            if (!COMMIT_SHA.matcher(headCommit).matches()) {
                throw new IllegalArgumentException("headCommit must be a 40-digit lower-case SHA");
            }
            if (removedLines.isEmpty()) {
                throw new IllegalArgumentException("removedLines must not be empty");
            }
        }

        /**
         * @return the path blamed at the base commit: {@code baseFilePath} when set, else {@code filePath}
         */
        public String blamePath() {
            return baseFilePath == null ? filePath : baseFilePath;
        }
    }

    /**
     * One blamed line: the commit that last changed the line at the blamed revision.
     *
     * @param line   the 1-based line number at the blamed revision; at least 1
     * @param commit the commit that last changed the line; 40 lower-case hexadecimal digits
     * @since 0.1
     */
    public record BlamedLine(int line, String commit) {

        /**
         * @throws NullPointerException     if the commit is {@code null}
         * @throws IllegalArgumentException if the line is below 1 or the commit is not a 40-digit SHA
         */
        public BlamedLine {
            Objects.requireNonNull(commit, "commit");
            if (line < 1) {
                throw new IllegalArgumentException("line must be at least 1");
            }
            if (!COMMIT_SHA.matcher(commit).matches()) {
                throw new IllegalArgumentException("commit must be a 40-digit lower-case SHA");
            }
        }
    }

    /** The outcome of one blame read: its lines or why they could not be read. */
    public sealed interface BlameRead permits BlameRead.Lines, BlameRead.Unreadable {

        /**
         * The blame lines of the file at the revision.
         *
         * @param lines the blamed lines, in line order
         * @since 0.1
         */
        record Lines(List<BlamedLine> lines) implements BlameRead {

            /**
             * @throws NullPointerException if the list or an element is {@code null}
             */
            public Lines {
                lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
            }
        }

        /**
         * The blame could not be read; the candidate stays unchanged and the reason is reported.
         *
         * @param reason why the blame could not be read
         * @since 0.1
         */
        record Unreadable(String reason) implements BlameRead {

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Unreadable {
                Objects.requireNonNull(reason, "reason");
                if (reason.isBlank()) {
                    throw new IllegalArgumentException("reason must not be blank");
                }
            }
        }
    }

    /** The port that blames a file at a revision. */
    @FunctionalInterface
    public interface BlamePort {

        /**
         * @param revision the revision to blame at, the plan's base commit
         * @param filePath the repository-relative file to blame
         * @return the blamed lines or why they could not be read
         */
        BlameRead blame(String revision, String filePath);
    }

    /** What filing the removed-guard candidate did. */
    public sealed interface Outcome permits Filed, Unchanged, Unreadable {
    }

    /**
     * A removed guard is filed as a blocking {@code self_review} finding of type {@code security_guard_removed}.
     *
     * @param finding the finding to file
     * @since 0.1
     */
    public record Filed(Finding finding) implements Outcome {

        /**
         * @throws NullPointerException if the finding is {@code null}
         */
        public Filed {
            Objects.requireNonNull(finding, "finding");
        }
    }

    /**
     * No earlier security fix added the removed lines; the candidate stays with {@code review-code}.
     *
     * @since 0.1
     */
    public record Unchanged() implements Outcome {
    }

    /**
     * The blame or the archive could not be read; the candidate stays unchanged and the reason is reported.
     *
     * @param reason why the candidate was not judged
     * @since 0.1
     */
    public record Unreadable(String reason) implements Outcome {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public Unreadable {
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
        }
    }

    /**
     * One earlier security finding with the fix commit that added a removed line.
     *
     * @param fixCommit the fix commit, 40 lower-case hexadecimal digits
     * @param planId    the plan the earlier finding was filed in
     * @param finding   the earlier security finding
     */
    private record EarlierFix(String fixCommit, String planId, Finding finding) {
    }
}
