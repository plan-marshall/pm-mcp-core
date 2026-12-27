/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.RemediationFixes.FixCommit;

/**
 * What the remediation fixes of a plan did: per round with a fix commit the findings the fix cleared and
 * introduced and its size, and beside the rounds the size of the plan's change before its first fix and at the landing
 * (Store Schemas § Fix Attribution and § Fix Size, PM-WF-7).
 * <p>
 * The figures are derived on read from the records that hold them (the findings ledger, the change ledger, the round
 * records of the policy counters) and from git; no store keeps a second copy. They report what happened and decide
 * nothing: no gate, budget or re-planning trigger reads them. An attribution states a location, not a cause.
 * <p>
 * A figure that could not be read is {@code null}, which every writer states as {@value #UNKNOWN} and never as
 * {@code 0}.
 *
 * @param rounds        one row per remediation class and round with a fix commit, in ledger order; empty for a plan
 *                      without a fix
 * @param sizeBeforeFix the size of the plan's change between the merge base of its base with the parent of its first
 *                      fix commit and that parent; equal to the size at the landing for a plan without a fix;
 *                      {@code null} when it is unknown
 * @param sizeAtLanding the size of the plan's change between its merge base and its head; {@code null} when it is
 *                      unknown
 * @param binaryFiles   the binary files the measured changes name, sorted; they count no lines
 * @param complete      whether every line of the change ledger was read; a round may be missing from the rows otherwise
 * @since 0.1
 */
@Builder
public record FixBalance(List<Round> rounds, @Nullable Size sizeBeforeFix, @Nullable Size sizeAtLanding,
List<String> binaryFiles, boolean complete) {

    /** The word a figure that could not be read is stated with. */
    public static final String UNKNOWN = "unknown";

    /** The sentence every reader of the counts is given with them. */
    public static final String ATTRIBUTION_NOTE = "Attribution states a location, not a cause: a finding on a line a fix"
            + " touched is attributed to that fix even when the defect predates it. The counts hold the recorded attributions:"
            + " a finding whose fix could not be read at filing has none.";

    /** @throws NullPointerException if a list or an element is {@code null} */
    public FixBalance {
        rounds = List.copyOf(Objects.requireNonNull(rounds, "rounds"));
        binaryFiles = List.copyOf(Objects.requireNonNull(binaryFiles, "binaryFiles"));
    }

    /** @return the rounds whose fix introduced more findings than it cleared */
    public List<Round> netWorseRounds() {
        return rounds.stream().filter(round -> round.netWorse().orElse(false)).toList();
    }

    /**
     * @param figure a figure of a balance, or {@code null} when it could not be read
     * @return the figure as text, {@value #UNKNOWN} for one that could not be read
     */
    public static String text(@Nullable Object figure) {
        return figure == null ? UNKNOWN : figure.toString();
    }

    /**
     * The balance of one remediation round.
     *
     * @param remediation        the class and round
     * @param commitSha          the fix commit of the round
     * @param findingsCleared    the findings the round's fix resolved {@code fixed}; {@code null} when it is unknown
     * @param findingsIntroduced the findings whose {@code introduced_by} names the round; {@code null} when it is
     *                           unknown
     * @param size               the size of the fix commit against its first parent; {@code null} when it is unknown
     * @since 0.1
     */
    @Builder
    public record Round(RemediationRound remediation, String commitSha, @Nullable Integer findingsCleared,
    @Nullable Integer findingsIntroduced, @Nullable Size size) {

        /**
         * @throws NullPointerException     if the round or the commit is {@code null}
         * @throws IllegalArgumentException if a count is negative
         */
        public Round {
            Objects.requireNonNull(remediation, "remediation");
            Objects.requireNonNull(commitSha, "commitSha");
            requireNotNegative(findingsCleared, "findings_cleared");
            requireNotNegative(findingsIntroduced, "findings_introduced");
        }

        /** @return whether the fix introduced more findings than it cleared; empty when one of the counts is unknown */
        public Optional<Boolean> netWorse() {
            return findingsCleared == null || findingsIntroduced == null ? Optional.empty()
                    : Optional.of(findingsIntroduced > findingsCleared);
        }

        private static void requireNotNegative(@Nullable Integer count, String member) {
            if (count != null && count < 0) {
                throw new IllegalArgumentException("'%s' must not be negative: %d".formatted(member, count));
            }
        }
    }

    /**
     * The lines a change adds and removes. A binary file counts none.
     *
     * @param linesAdded   the lines added
     * @param linesRemoved the lines removed
     * @since 0.1
     */
    public record Size(int linesAdded, int linesRemoved) {

        /** @throws IllegalArgumentException if a count is negative */
        public Size {
            if (linesAdded < 0 || linesRemoved < 0) {
                throw new IllegalArgumentException("The lines of a change are not negative: %d, %d"
                        .formatted(linesAdded, linesRemoved));
            }
        }

        /** @return the two counts as text, {@code +12 -3} */
        @Override
        public String toString() {
            return "+%d -%d".formatted(linesAdded, linesRemoved);
        }
    }

    /**
     * What a balance is derived from. The reader over the plan's stores is {@code core.store.PlanFixBalance}.
     *
     * @param fixes          the fix commits of the plan
     * @param findings       the current record of every finding of the plan; {@code null} when a part of the findings
     *                       ledger could not be read, because a count over the rest would be too small
     * @param carried        the ids of the findings each round carried, from the round records of the plan's policy
     *                       counters; a round without a readable record is left out
     * @param base           the base revision of the plan as it stood before the merge, or the merge base a capture
     *                       recorded; {@code null} when it is not known
     * @param uncommitted    whether the plan is known to have made no commit. Then a base that holds the head is a plan
     *                       that changed nothing; for every other plan such a base was read after the merge, and a size
     *                       against it is unknown
     * @param foreignCommits whether the head of the plan can hold commits the plan did not make and its change ledger
     *                       does not name, as in a plan of the lane {@code adopt} or {@code land}. Then a ledger
     *                       without a commit says nothing, and a base that holds the head leaves both sizes unknown
     * @param head           the plan's landed head, or its present one before the landing; {@code null} when it is not
     *                       known
     * @since 0.1
     */
    @Builder
    public record Records(RemediationFixes fixes, @Nullable List<Finding> findings,
    Map<RemediationRound, List<String>> carried, @Nullable String base, boolean uncommitted, boolean foreignCommits,
    @Nullable String head) {

        /** @throws NullPointerException if the fixes or the carried findings are {@code null} */
        public Records {
            Objects.requireNonNull(fixes, "fixes");
            findings = findings == null ? null : List.copyOf(findings);
            carried = Map.copyOf(Objects.requireNonNull(carried, "carried"));
        }
    }

    /**
     * Derives the balance of a plan.
     *
     * @param records the records of the plan
     * @param git     the port the sizes are read through
     * @return the balance
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FixBalance derive(Records records, FixDiffReader git) {
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(git, "git");
        var measure = new Measure(git, records.head(), new TreeSet<>());
        var fixes = records.fixes();
        var rounds = fixes.commits().stream().map(fix -> Round.builder().remediation(fix.remediation())
                .commitSha(fix.commitSha())
                .findingsCleared(cleared(fix.remediation(), records).orElse(null))
                .findingsIntroduced(introduced(fix.remediation(), records.findings()).orElse(null))
                .size(measure.ofFix(fix).orElse(null)).build()).toList();
        var ownsNothing = records.uncommitted() && !records.foreignCommits();
        var mergeBase = measure.mergeBase(records.base(), ownsNothing).orElse(null);
        var atLanding = measure.between(mergeBase, records.head()).orElse(null);
        var measuredBase = mergeBase == null ? null : records.base();
        return FixBalance.builder().rounds(rounds).sizeAtLanding(atLanding)
                .sizeBeforeFix(beforeFix(fixes, measure, measuredBase, atLanding).orElse(null))
                .binaryFiles(List.copyOf(measure.binaryFiles())).complete(fixes.complete()).build();
    }

    /**
     * The size of the plan's change before its first fix. The first fix commit is the earliest row of the first round
     * whose commit the head holds: a round with two commits puts none of its lines into the size, and a commit a
     * rebase replaced is passed over. The size is measured from the merge base of the base with the parent of that
     * commit, not from the one of the head: the lines a later merge of the base brought in lie behind it and are not
     * the plan's.
     *
     * @param base the base of the plan; {@code null} when it is not known or holds the plan already
     */
    private static Optional<Size> beforeFix(RemediationFixes fixes, Measure measure, @Nullable String base,
            @Nullable Size atLanding) {
        if (!fixes.complete()) {
            return Optional.empty();
        }
        if (fixes.commits().isEmpty()) {
            return Optional.ofNullable(atLanding);
        }
        var firstRound = fixes.rows().stream().findFirst().map(FixCommit::remediation);
        var rows = fixes.rows().stream().filter(row -> firstRound.filter(row.remediation()::equals).isPresent())
                .map(FixCommit::commitSha).toList();
        return firstLanded(rows, measure).map(first -> first + "^")
                .flatMap(revision -> measure.mergeBaseWith(base, revision)
                        .flatMap(mergeBase -> measure.between(mergeBase, revision)));
    }

    /**
     * @return the earliest of the commits that the head holds; empty when it holds none, and when it is not known of
     *         an earlier one whether the head holds it, because a later commit would then count its lines
     */
    private static Optional<String> firstLanded(List<String> commits, Measure measure) {
        for (var commit : commits) {
            var landed = measure.landed(commit);
            if (landed.isEmpty() || Boolean.TRUE.equals(landed.get())) {
                return landed.map(_ -> commit);
            }
        }
        return Optional.empty();
    }

    private static Optional<Integer> introduced(RemediationRound round, @Nullable List<Finding> findings) {
        if (findings == null) {
            return Optional.empty();
        }
        return Optional.of(Math.toIntExact(findings.stream().map(Finding::introducedBy)
                .filter(fix -> fix != null && fix.remediationClass() == round.remediationClass()
                        && Integer.valueOf(round.round()).equals(fix.round())).count()));
    }

    /**
     * The findings the round's fix resolved: those its record names and the ledger holds as {@code fixed}. A finding
     * that several rounds carried is the last one's, because the fixes before it did not resolve it. Where a later fix
     * has no readable record, or a line of the change ledger may name one, the last round is not known.
     */
    private static Optional<Integer> cleared(RemediationRound round, Records records) {
        var carried = records.carried().get(round);
        var findings = records.findings();
        if (carried == null || findings == null) {
            return Optional.empty();
        }
        var ids = Set.copyOf(carried);
        var held = findings.stream().filter(finding -> ids.contains(finding.findingId())).toList();
        if (held.size() != ids.size()) {
            // a carried finding the ledger does not hold cannot be judged
            return Optional.empty();
        }
        var rounds = records.fixes().commits().stream().map(FixCommit::remediation).toList();
        var later = rounds.subList(rounds.indexOf(round) + 1, rounds.size());
        var own = held.stream().filter(finding -> finding.resolution() == Resolution.FIXED).filter(finding -> later
                .stream().noneMatch(next -> records.carried().getOrDefault(next, List.of())
                .contains(finding.findingId()))).toList();
        var lastKnown = records.fixes().complete() && later.stream()
                .filter(next -> !records.carried().containsKey(next))
                .noneMatch(next -> own.stream().anyMatch(finding -> mayCarry(next, finding)));
        return own.isEmpty() || lastKnown ? Optional.of(own.size()) : Optional.empty();
    }

    /** Whether a round without a record may have carried the finding: a self-review fixes only its own findings. */
    private static boolean mayCarry(RemediationRound round, Finding finding) {
        return round.remediationClass() != RemediationClass.SELF_REVIEW
                || finding.source() == FindingSourceKind.SELF_REVIEW;
    }

    /**
     * The sizes of one plan, read through the port.
     *
     * @param git         the port
     * @param head        the plan's head, or {@code null}
     * @param binaryFiles the binary files met so far
     */
    private record Measure(FixDiffReader git, @Nullable String head, Set<String> binaryFiles) {

        /**
         * @param ownsNothing whether the plan made no commit and its head holds no commit of another's
         * @return the merge base of the plan; empty when it could not be read, and when it is the head of a plan that
         *         made a commit or took one over, because then the base holds the plan already and a size against it
         *         would read as an empty change
         */
        Optional<String> mergeBase(@Nullable String base, boolean ownsNothing) {
            return base != null && head != null && git.mergeBase(base, head) instanceof Read<String>(var found)
                    && (ownsNothing || !found.equals(head)) ? Optional.of(found) : Optional.empty();
        }

        /** @return the merge base of the base with a revision of the plan; empty when it could not be read */
        Optional<String> mergeBaseWith(@Nullable String base, String revision) {
            return base != null && git.mergeBase(base, revision) instanceof Read<String>(var found)
                    ? Optional.of(found) : Optional.empty();
        }

        /** @return whether the plan's head holds the commit; {@code false} for one a rebase replaced */
        boolean isLanded(String commit) {
            return head != null && git.mergeBase(commit, head) instanceof Read<String>(var base)
                    && base.equals(commit);
        }

        /**
         * @return whether the plan's head holds the commit: {@code false} for one a rebase replaced, which is no
         *         ancestor of the head or resolves no more; empty when the repository did not say
         */
        Optional<Boolean> landed(String commit) {
            if (head == null) {
                return Optional.empty();
            }
            return switch (git.mergeBase(commit, head)) {
                case Read<String>(var base) -> Optional.of(base.equals(commit));
                case FixDiffReader.Unresolved<String>(var revision)
                when revision.equals(commit) && !revision.equals(head) -> Optional.of(false);
                case FixDiffReader.Unresolved<String> _ -> Optional.empty();
                case FixDiffReader.Failed<String> _ -> Optional.empty();
            };
        }

        Optional<Size> ofFix(FixCommit fix) {
            var commit = fix.commitSha();
            return isLanded(commit) ? between(commit + "^", commit) : Optional.empty();
        }

        Optional<Size> between(@Nullable String older, @Nullable String newer) {
            if (older == null || newer == null
                    || !(git.diff(older, newer, List.of()) instanceof Read<List<ChangedFile>>(var files))) {
                return Optional.empty();
            }
            files.stream().filter(ChangedFile::binary).map(ChangedFile::path).forEach(binaryFiles::add);
            var lines = files.stream().filter(file -> !file.binary()).toList();
            return Optional.of(new Size(lines.stream().mapToInt(ChangedFile::linesAdded).sum(),
                    lines.stream().mapToInt(ChangedFile::linesRemoved).sum()));
        }
    }
}
