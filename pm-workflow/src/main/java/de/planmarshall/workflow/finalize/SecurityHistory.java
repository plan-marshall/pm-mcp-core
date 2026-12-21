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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.spi.ArchivedFindingsReader;
import de.planmarshall.core.spi.ArchivedFindingsReader.Plan;
import de.planmarshall.core.spi.ArchivedFindingsReader.RoundRecord;

/**
 * The security history the security audit task receives (Phase Workflows § Security Audit Calibration, item 5): for
 * the files of the plan footprint, the {@code security_audit} findings of the project's archived plans resolved
 * {@code fixed}, newest first, at most {@value #MAX_ENTRIES} with the remainder counted, each with its summary, file,
 * line, plan and fix commit.
 * <p>
 * The history reads the archive through {@link ArchivedFindingsReader}: the archived plans with their findings and
 * {@code PLAN-CL-41}'s per-round records, plus the names of the archives that could not be read. The fix commit is not
 * a member of a resolved finding, so it is derived from the per-round record of the round that fixed the finding (the
 * highest-numbered round that carried it); a finding whose round record names no fix commit (or that has no round
 * record) is listed with the commit stated as {@link #UNKNOWN_COMMIT}. An archive that cannot be read is named in the facts and never rendered as no history; an
 * empty history states {@code security_history: empty}.
 * <p>
 * The order is newest first by the finding's creation instant ({@link Finding#createdAt()}), with the plan id and the
 * finding id as deterministic tie-breakers. The port hands every readable record of a plan's findings ledger; the last
 * record of a finding id is its current record ({@code FindingLedger.current}), and only the current record is
 * selected. Only a finding of source {@link FindingSourceKind#SECURITY_AUDIT} with resolution
 * {@link Resolution#FIXED} whose {@code file_path} is one of the footprint files enters the history; a finding
 * without a file path, of another source or of another resolution is left out.
 *
 * @since 0.1
 */
@UtilityClass
public class SecurityHistory {

    /** The most entries the history hands to the task. */
    public static final int MAX_ENTRIES = 20;

    /** The fact name carrying the history entries, or the empty/unreadable state. */
    public static final String FACT_NAME = "security_history";

    /** The fact name carrying the number of matching findings left beyond {@value #MAX_ENTRIES}. */
    public static final String REMAINDER_FACT = "security_history_remainder";

    /** The fact name carrying the archives that could not be read. */
    public static final String UNREADABLE_FACT = "security_history_unreadable";

    /** The fact value of an empty history. */
    public static final String EMPTY = "empty";

    /** The fact value of an archive read whose only known result is unreadable archives. */
    public static final String UNREADABLE = "unreadable";

    /** How a finding without a fix commit states its commit. */
    public static final String UNKNOWN_COMMIT = "unknown";

    private static final Pattern COMMIT_SHA = Pattern.compile("^[0-9a-f]{40}$");

    /**
     * One entry of the security history: the finding of an earlier plan whose fix is worth knowing for this footprint.
     *
     * @param summary   the summary of the finding
     * @param filePath  the file the finding names
     * @param line      the line the finding names; {@code null} when the finding carries none
     * @param planId    the plan the finding was filed in
     * @param fixCommit the fix commit of the round that fixed the finding, 40 lower-case hexadecimal digits;
     *                  {@code null} when the round record names none
     * @since 0.1
     */
    @Builder
    public record Entry(String summary, String filePath, @Nullable Integer line, String planId,
    @Nullable String fixCommit) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the summary is empty, the file or plan id is blank, the line is below 1,
         *                                  or the fix commit is set and is not a 40-digit lower-case SHA
         */
        public Entry {
            Objects.requireNonNull(summary, "summary");
            Objects.requireNonNull(filePath, "filePath");
            Objects.requireNonNull(planId, "planId");
            if (summary.isEmpty() || filePath.isBlank() || planId.isBlank()) {
                throw new IllegalArgumentException("the summary must not be empty and the file and plan id not blank");
            }
            if (line != null && line < 1) {
                throw new IllegalArgumentException("line must be at least 1");
            }
            if (fixCommit != null && !COMMIT_SHA.matcher(fixCommit).matches()) {
                throw new IllegalArgumentException("fixCommit must be a 40-digit lower-case SHA");
            }
        }

        /**
         * @return the fix commit, or {@value SecurityHistory#UNKNOWN_COMMIT} when no round record names one
         */
        public String fixCommitText() {
            return fixCommit == null ? UNKNOWN_COMMIT : fixCommit;
        }

        /**
         * @return the entry rendered as one history line, with the commit stated as unknown when absent
         */
        public String value() {
            var location = line == null ? filePath : filePath + ":" + line;
            return "%s (%s, plan %s, fix %s)".formatted(summary, location, planId, fixCommitText());
        }
    }

    /**
     * The security-history facts handed to the task.
     *
     * @param entries    the newest matching entries, at most {@value SecurityHistory#MAX_ENTRIES}
     * @param total      the number of matching findings in the archive; {@code entries.size()} or more
     * @param unreadable the names of the archives that could not be read; empty when every archive was read
     * @since 0.1
     */
    public record History(List<Entry> entries, int total, List<String> unreadable) {

        /**
         * @throws NullPointerException     if a list or an element is {@code null}
         * @throws IllegalArgumentException if the total is below the number of entries, or an unreadable name is blank
         */
        public History {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
            unreadable = List.copyOf(Objects.requireNonNull(unreadable, "unreadable archives"));
            if (total < entries.size()) {
                throw new IllegalArgumentException(
                        "total %d lies below the %d handed entries".formatted(total, entries.size()));
            }
            for (var name : unreadable) {
                if (name.isBlank()) {
                    throw new IllegalArgumentException("an unreadable archive name must not be blank");
                }
            }
        }

        /**
         * @return the number of matching findings left beyond the handed entries
         */
        public int remainder() {
            return total - entries.size();
        }

        /**
         * @return whether the history is empty and every archive was read
         */
        public boolean empty() {
            return total == 0 && unreadable.isEmpty();
        }

        /**
         * @return the facts handed to the task: the entry lines under {@value SecurityHistory#FACT_NAME},
         *         {@value SecurityHistory#EMPTY} for an empty history and {@value SecurityHistory#UNREADABLE} when the
         *         only result is an unreadable archive; the remainder under {@value SecurityHistory#REMAINDER_FACT}
         *         when it is not zero, and the unreadable archive names under
         *         {@value SecurityHistory#UNREADABLE_FACT} when present
         */
        public Map<String, Object> asFacts() {
            var facts = new LinkedHashMap<String, Object>();
            if (empty()) {
                facts.put(FACT_NAME, EMPTY);
            } else if (entries.isEmpty()) {
                facts.put(FACT_NAME, UNREADABLE);
            } else {
                facts.put(FACT_NAME, entries.stream().map(Entry::value).toList());
                if (remainder() > 0) {
                    facts.put(REMAINDER_FACT, remainder());
                }
            }
            if (!unreadable.isEmpty()) {
                facts.put(UNREADABLE_FACT, unreadable);
            }
            return Collections.unmodifiableMap(facts);
        }
    }

    /**
     * Reads the security history of one plan from the project's archive.
     *
     * @param footprintFiles the files of the plan's realized footprint
     * @param archiveReader  the port over the archived plans' findings and per-round records
     * @return the history facts
     * @throws NullPointerException if an argument, an element of the footprint or a value the port returns is
     *                              {@code null}
     */
    public static History read(Collection<String> footprintFiles, ArchivedFindingsReader archiveReader) {
        Objects.requireNonNull(footprintFiles, "footprintFiles");
        Objects.requireNonNull(archiveReader, "archiveReader");
        var footprint = Set.copyOf(footprintFiles);
        var archive = Objects.requireNonNull(archiveReader.readArchive(), "archive");
        var candidates = new ArrayList<Candidate>();
        for (var plan : archive.plans()) {
            var fixes = fixCommits(plan);
            for (var finding : currentFindings(plan)) {
                if (qualifies(finding, footprint)) {
                    var fixCommit = fixes.getOrDefault(finding.findingId(), Optional.empty()).orElse(null);
                    candidates.add(new Candidate(finding.createdAt(), finding.findingId(),
                            new Entry(finding.summary(), Objects.requireNonNull(finding.filePath(), "filePath"),
                                    finding.line(), plan.planId(), fixCommit)));
                }
            }
        }
        candidates.sort(Comparator.comparing(Candidate::createdAt).reversed()
                .thenComparing(candidate -> candidate.entry().planId()).thenComparing(Candidate::findingId));
        var entries = candidates.stream().map(Candidate::entry).limit(MAX_ENTRIES).toList();
        return new History(entries, candidates.size(), archive.unreadable());
    }

    private static boolean qualifies(Finding finding, Set<String> footprint) {
        return finding.source() == FindingSourceKind.SECURITY_AUDIT
                && finding.resolution() == Resolution.FIXED
                && finding.filePath() != null
                && footprint.contains(finding.filePath());
    }

    private static Collection<Finding> currentFindings(Plan plan) {
        var current = new LinkedHashMap<String, Finding>();
        for (var finding : plan.findings()) {
            current.put(finding.findingId(), finding);
        }
        return current.values();
    }

    private static Map<String, Optional<String>> fixCommits(Plan plan) {
        var latestRounds = new HashMap<String, RoundRecord>();
        for (var round : plan.roundRecords()) {
            for (var findingId : round.findingIds()) {
                latestRounds.merge(findingId, round,
                        (first, second) -> second.round() > first.round() ? second : first);
            }
        }
        var fixes = new HashMap<String, Optional<String>>();
        latestRounds.forEach((findingId, round) -> fixes.put(findingId, Optional.ofNullable(round.fixCommit())));
        return fixes;
    }

    /**
     * One matching finding with the ordering keys the {@link Entry} does not carry.
     *
     * @param createdAt the finding's creation instant
     * @param findingId the finding id, the tie-breaker after the entry's plan id
     * @param entry     the entry the finding yields
     */
    private record Candidate(Instant createdAt, String findingId, Entry entry) {
    }
}
