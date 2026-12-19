/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.CoverageLineRecords.FileLines;

/**
 * Result of joining changed lines ({@link ChangedLineSet}) against line-level coverage data
 * ({@link CoverageLineRecords}): either contiguous uncovered line ranges per file ({@link Status#DERIVED}), or an
 * explicit {@link Status#NOT_DERIVED} verdict with one of the closed {@link NotDerivedReason} values
 * ({@code file_not_reported}, {@code no_line_data}, {@code stale_report}).
 *
 * @param status          whether uncovered ranges could be derived cleanly across every changed file
 * @param reason          cause when {@code status == Status.NOT_DERIVED}; {@code null} when derived
 * @param unresolvedFiles sorted changed file paths that prevented derivation, empty when derived
 * @param files           sorted per-file uncovered line ranges when derived, empty when {@code not_derived} or clean
 * @since 0.1
 */
@Builder(toBuilder = true)
public record UncoveredChanges(
Status status,
@Nullable NotDerivedReason reason,
List<String> unresolvedFiles,
List<FileRanges> files) {

    private static final String LINE_RECORDS = "lineRecords";

    /**
     * Derivation outcome of {@link UncoveredChanges}.
     *
     * @since 0.1
     */
    public enum Status {
        /** Every changed file with executable lines was present with line data and joined. */
        DERIVED("derived"),
        /** At least one changed file or the coverage report could not support line-level join. */
        NOT_DERIVED("not_derived");

        private final String wireName;

        Status(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name written to {@code gate_facts.uncovered_changes.status} */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a wire name from JSON
         * @return matching status, or empty
         */
        public static Optional<Status> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * Closed reason vocabulary explaining why uncovered changed lines are {@link Status#NOT_DERIVED}.
     *
     * @since 0.1
     */
    public enum NotDerivedReason {
        /** A changed file was absent from the coverage report (or ambiguous across module suffixes). */
        FILE_NOT_REPORTED("file_not_reported"),
        /** A changed file appeared in the report without per-line hit/miss records (e.g. LCOV without DA, Istanbul). */
        NO_LINE_DATA("no_line_data"),
        /** The coverage report was stale relative to the inspected head or working tree. */
        STALE_REPORT("stale_report"),
        /** No join was computed; the settlement alone replaces this default with its join result. */
        NOT_COMPUTED("not_computed");

        private final String wireName;

        NotDerivedReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name written to {@code gate_facts.uncovered_changes.reason} */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a wire name from JSON
         * @return matching reason, or empty
         */
        public static Optional<NotDerivedReason> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * Closed inclusive 1-based line range {@code [start, end]}.
     *
     * @param start first uncovered changed line (>= 1)
     * @param end   last uncovered changed line (>= {@code start})
     * @since 0.1
     */
    public record LineRange(int start, int end) {

        /** Validates 1-based inclusive bounds. */
        public LineRange {
            if (start < 1) {
                throw new IllegalArgumentException("Line range start must be >= 1: " + start);
            }
            if (end < start) {
                throw new IllegalArgumentException("Line range end must be >= start: " + end + " < " + start);
            }
        }
    }

    /**
     * Uncovered changed line ranges for one file.
     *
     * @param file   repository-relative file path
     * @param ranges non-empty contiguous uncovered line ranges
     * @since 0.1
     */
    public record FileRanges(String file, List<LineRange> ranges) {

        /** Validates file path and copies non-empty ranges. */
        public FileRanges {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(ranges, "ranges");
            if (file.isEmpty()) {
                throw new IllegalArgumentException("file must not be blank");
            }
            if (ranges.isEmpty()) {
                throw new IllegalArgumentException("ranges must not be empty");
            }
            ranges = List.copyOf(ranges);
        }
    }

    /** Validates status/reason invariants and freezes lists. */
    public UncoveredChanges {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(unresolvedFiles, "unresolvedFiles");
        Objects.requireNonNull(files, "files");
        unresolvedFiles = List.copyOf(unresolvedFiles);
        files = List.copyOf(files);
        if (status == Status.DERIVED) {
            if (reason != null) {
                throw new IllegalArgumentException("derived uncovered_changes must carry null reason");
            }
            if (!unresolvedFiles.isEmpty()) {
                throw new IllegalArgumentException("derived uncovered_changes must carry no unresolvedFiles");
            }
        } else {
            if (reason == null) {
                throw new IllegalArgumentException("not_derived uncovered_changes requires a reason");
            }
            if (!files.isEmpty()) {
                throw new IllegalArgumentException("not_derived uncovered_changes must carry empty files");
            }
        }
    }

    /** @return a derived result with zero uncovered changed lines */
    public static UncoveredChanges emptyDerived() {
        return new UncoveredChanges(Status.DERIVED, null, List.of(), List.of());
    }

    /**
     * @return the default result of a gate whose uncovered-changes join was not computed yet, {@code not_derived} with
     *         the reason {@code not_computed}; a derived empty result is never assumed before the join runs
     */
    public static UncoveredChanges notComputed() {
        return new UncoveredChanges(Status.NOT_DERIVED, NotDerivedReason.NOT_COMPUTED, List.of(), List.of());
    }

    /**
     * Joins {@link CoverageLineRecords} with {@link ChangedLineSet}, relativizing absolute report keys against
     * {@code repoRoot} and honoring {@code staleReport}.
     *
     * @param lineRecords  line-level coverage records
     * @param changedLines changed lines by file
     * @param repoRoot     repository root used to relativize absolute report keys
     * @param staleReport  whether the report is known stale relative to the inspected tree
     * @return derived uncovered ranges or {@code not_derived}
     */
    public static UncoveredChanges join(CoverageLineRecords lineRecords, ChangedLineSet changedLines, Path repoRoot,
            boolean staleReport) {
        Objects.requireNonNull(lineRecords, LINE_RECORDS);
        Objects.requireNonNull(repoRoot, "repoRoot");
        return join(lineRecords.relativizeTo(repoRoot), changedLines, staleReport, _ -> true);
    }

    /**
     * Joins {@link CoverageLineRecords} with {@link ChangedLineSet}, honoring {@code staleReport}.
     *
     * @param lineRecords  line-level coverage records
     * @param changedLines changed lines by file
     * @param staleReport  whether the report is known stale relative to the inspected tree
     * @return derived uncovered ranges or {@code not_derived}
     */
    public static UncoveredChanges join(CoverageLineRecords lineRecords, ChangedLineSet changedLines,
            boolean staleReport) {
        return join(lineRecords, changedLines, staleReport, _ -> true);
    }

    /**
     * Joins {@link CoverageLineRecords} with {@link ChangedLineSet}, relativizing absolute report keys against
     * {@code repoRoot}, honoring {@code staleReport} and requiring a report entry only for the changed files
     * {@code requiresCoverage} classifies as production or test source.
     *
     * @param lineRecords      line-level coverage records
     * @param changedLines     changed lines by file
     * @param repoRoot         repository root used to relativize absolute report keys
     * @param staleReport      whether the report is known stale relative to the inspected tree
     * @param requiresCoverage whether a changed path requires a report entry (production or test source)
     * @return derived uncovered ranges or {@code not_derived}
     */
    public static UncoveredChanges join(CoverageLineRecords lineRecords, ChangedLineSet changedLines, Path repoRoot,
            boolean staleReport, Predicate<String> requiresCoverage) {
        Objects.requireNonNull(lineRecords, LINE_RECORDS);
        Objects.requireNonNull(repoRoot, "repoRoot");
        return join(lineRecords.relativizeTo(repoRoot), changedLines, staleReport, requiresCoverage);
    }

    /**
     * Joins {@link CoverageLineRecords} with {@link ChangedLineSet}, honoring {@code staleReport} and requiring a
     * report entry only for changed files {@code requiresCoverage} classifies as production or test source.
     *
     * @param lineRecords      line-level coverage records
     * @param changedLines     changed lines by file
     * @param staleReport      whether the report is known stale relative to the inspected tree
     * @param requiresCoverage whether a changed path requires a report entry (production or test source)
     * @return derived uncovered ranges or {@code not_derived}
     */
    public static UncoveredChanges join(CoverageLineRecords lineRecords, ChangedLineSet changedLines,
            boolean staleReport, Predicate<String> requiresCoverage) {
        Objects.requireNonNull(lineRecords, LINE_RECORDS);
        Objects.requireNonNull(changedLines, "changedLines");
        Objects.requireNonNull(requiresCoverage, "requiresCoverage");
        var normalizedChanged = normalizeChanged(changedLines);
        if (staleReport) {
            return new UncoveredChanges(Status.NOT_DERIVED, NotDerivedReason.STALE_REPORT,
                    List.copyOf(normalizedChanged.keySet()), List.of());
        }
        var required = requiredPaths(normalizedChanged, requiresCoverage);
        if (required.isEmpty()) {
            return emptyDerived();
        }
        var joined = joinRequired(lineRecords, required, normalizedChanged.keySet());
        if (!joined.fileNotReported().isEmpty()) {
            return new UncoveredChanges(Status.NOT_DERIVED, NotDerivedReason.FILE_NOT_REPORTED,
                    List.copyOf(joined.fileNotReported()), List.of());
        }
        if (!joined.noLineData().isEmpty()) {
            return new UncoveredChanges(Status.NOT_DERIVED, NotDerivedReason.NO_LINE_DATA,
                    List.copyOf(joined.noLineData()), List.of());
        }
        return new UncoveredChanges(Status.DERIVED, null, List.of(), List.copyOf(joined.derivedFiles()));
    }

    private static TreeMap<String, NavigableSet<Integer>> normalizeChanged(ChangedLineSet changedLines) {
        var normalizedChanged = new TreeMap<String, NavigableSet<Integer>>();
        changedLines.changedLinesByFile().forEach((path, lines) -> {
            if (lines != null && !lines.isEmpty()) {
                normalizedChanged.merge(CoverageLineRecords.normalizePath(path), new TreeSet<>(lines),
                        (left, right) -> {
                            left.addAll(right);
                            return left;
                        });
            }
        });
        return normalizedChanged;
    }

    private static TreeMap<String, NavigableSet<Integer>> requiredPaths(
            TreeMap<String, NavigableSet<Integer>> normalizedChanged, Predicate<String> requiresCoverage) {
        var required = new TreeMap<String, NavigableSet<Integer>>();
        normalizedChanged.forEach((path, lines) -> {
            if (requiresCoverage.test(path)) {
                required.put(path, lines);
            }
        });
        return required;
    }

    private record Joined(List<String> fileNotReported, List<String> noLineData, List<FileRanges> derivedFiles) {
    }

    @Builder
    private record JoinIndex(Map<String, FileLines> reported, Set<String> ambiguous,
    Map<String, Long> changedSuffixCounts, Map<String, Long> unreportedSuffixCounts) {
    }

    private static Joined joinRequired(CoverageLineRecords lineRecords,
            TreeMap<String, NavigableSet<Integer>> required, Set<String> allChangedPaths) {
        var index = joinIndex(lineRecords.files(), lineRecords.ambiguousFiles(), allChangedPaths);
        var fileNotReported = new ArrayList<String>();
        var noLineData = new ArrayList<String>();
        var derivedFiles = new ArrayList<FileRanges>();
        for (var entry : required.entrySet()) {
            String path = entry.getKey();
            Optional<FileLines> reportedOpt = resolveFileLines(index, path);
            if (reportedOpt.isEmpty()) {
                fileNotReported.add(path);
            } else if (!reportedOpt.get().hasLineData()) {
                noLineData.add(path);
            } else {
                List<LineRange> ranges = toRanges(entry.getValue(), reportedOpt.get().uncoveredLines());
                if (!ranges.isEmpty()) {
                    derivedFiles.add(new FileRanges(path, ranges));
                }
            }
        }
        return new Joined(fileNotReported, noLineData, derivedFiles);
    }

    private static JoinIndex joinIndex(Map<String, FileLines> reported, Set<String> ambiguous,
            Set<String> allChangedPaths) {
        var unreported = new ArrayList<String>();
        for (String path : allChangedPaths) {
            if (!reported.containsKey(path)) {
                unreported.add(path);
            }
        }
        return new JoinIndex(reported, ambiguous, suffixCounts(allChangedPaths), suffixCounts(unreported));
    }

    /**
     * Counts every path itself and each of its suffixes beginning after a slash, so a suffix competition lookup is a
     * single map read rather than a scan over the changed paths per required file.
     */
    private static Map<String, Long> suffixCounts(Collection<String> paths) {
        var counts = new HashMap<String, Long>();
        for (String path : paths) {
            counts.merge(path, 1L, Long::sum);
            for (int index = 0; index < path.length(); index++) {
                if (path.charAt(index) == '/' && index + 1 < path.length()) {
                    counts.merge(path.substring(index + 1), 1L, Long::sum);
                }
            }
        }
        return counts;
    }

    private static Optional<FileLines> resolveFileLines(JoinIndex index, String changedPath) {
        if (isAmbiguous(index.ambiguous(), changedPath)) {
            return Optional.empty();
        }
        var reported = index.reported();
        FileLines exact = reported.get(changedPath);
        if (exact != null) {
            long competingWithoutExactKey = index.unreportedSuffixCounts().getOrDefault(changedPath, 0L);
            return competingWithoutExactKey == 0 ? Optional.of(exact) : Optional.empty();
        }
        List<Map.Entry<String, FileLines>> suffixMatches = new ArrayList<>();
        for (int position = 0; position < changedPath.length(); position++) {
            if (changedPath.charAt(position) == '/' && position + 1 < changedPath.length()) {
                String key = changedPath.substring(position + 1);
                FileLines lines = reported.get(key);
                if (lines != null) {
                    suffixMatches.add(Map.entry(key, lines));
                }
            }
        }
        if (suffixMatches.size() != 1) {
            return Optional.empty();
        }
        String reportKey = suffixMatches.getFirst().getKey();
        long matchingChangedCount = index.changedSuffixCounts().getOrDefault(reportKey, 0L);
        return matchingChangedCount == 1 ? Optional.of(suffixMatches.getFirst().getValue()) : Optional.empty();
    }

    private static boolean isAmbiguous(Set<String> ambiguous, String changedPath) {
        if (ambiguous.contains(changedPath)) {
            return true;
        }
        for (int position = 0; position < changedPath.length(); position++) {
            if (changedPath.charAt(position) == '/' && position + 1 < changedPath.length()
                    && ambiguous.contains(changedPath.substring(position + 1))) {
                return true;
            }
        }
        return false;
    }

    private static List<LineRange> toRanges(Collection<Integer> changedLines, NavigableSet<Integer> uncoveredLines) {
        var ranges = new ArrayList<LineRange>();
        int start = -1;
        int prev = -1;
        for (int line : changedLines) {
            if (!uncoveredLines.contains(line)) {
                continue;
            }
            if (start < 0) {
                start = line;
                prev = line;
            } else if (line == prev + 1) {
                prev = line;
            } else {
                ranges.add(new LineRange(start, prev));
                start = line;
                prev = line;
            }
        }
        if (start >= 0) {
            ranges.add(new LineRange(start, prev));
        }
        return List.copyOf(ranges);
    }
}
