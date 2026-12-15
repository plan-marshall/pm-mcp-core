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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Per-file covered and uncovered executable line numbers extracted from line-capable coverage reports (JaCoCo,
 * Cobertura, LCOV).
 * <p>
 * Distinguishes a file reported without any line records ({@link FileLines#hasLineData()} == {@code false}, yielding
 * {@link UncoveredChanges.NotDerivedReason#NO_LINE_DATA}) from a file completely absent from the coverage report
 * ({@link UncoveredChanges.NotDerivedReason#FILE_NOT_REPORTED}).
 *
 * @param files          normalized forward-slash file paths mapped to their covered and uncovered executable lines
 * @param ambiguousFiles normalized forward-slash file paths excluded due to cross-group ambiguity (fail closed)
 * @since 0.1
 */
public record CoverageLineRecords(Map<String, FileLines> files, Set<String> ambiguousFiles) {

    /**
     * Covered and uncovered executable line numbers reported for a single source file.
     *
     * @param coveredLines   1-based sorted line numbers with at least one hit/covered instruction or branch
     * @param uncoveredLines 1-based sorted line numbers reported as executable with zero coverage
     * @since 0.1
     */
    public record FileLines(NavigableSet<Integer> coveredLines, NavigableSet<Integer> uncoveredLines) {

        /** Validates 1-based line numbers and keeps covered lines disjoint from uncovered lines. */
        public FileLines {
            Objects.requireNonNull(coveredLines, "coveredLines");
            Objects.requireNonNull(uncoveredLines, "uncoveredLines");
            var coveredCopy = validatedLines(coveredLines);
            var uncoveredCopy = validatedLines(uncoveredLines);
            uncoveredCopy.removeAll(coveredCopy);
            coveredLines = Collections.unmodifiableNavigableSet(coveredCopy);
            uncoveredLines = Collections.unmodifiableNavigableSet(uncoveredCopy);
        }

        /** @return an empty line record for a file reported without per-line hit data */
        public static FileLines empty() {
            return new FileLines(Collections.emptyNavigableSet(), Collections.emptyNavigableSet());
        }

        private static TreeSet<Integer> validatedLines(NavigableSet<Integer> lines) {
            var copy = new TreeSet<Integer>();
            for (Integer line : lines) {
                Objects.requireNonNull(line, "line");
                if (line < 1) {
                    throw new IllegalArgumentException("Line number must be >= 1: " + line);
                }
                copy.add(line);
            }
            return copy;
        }

        /** @return {@code true} if the report carried at least one line record for this file */
        public boolean hasLineData() {
            return !coveredLines.isEmpty() || !uncoveredLines.isEmpty();
        }
    }

    /** Mutable accumulator used by report parsers to collect reported files and line hit records. */
    public static final class Collector {

        private final Map<String, MutableFileLines> entries = new LinkedHashMap<>();
        private final Set<String> ambiguousFiles = new TreeSet<>();

        /**
         * Registers a file as present in the coverage report even when it carries no individual line elements.
         *
         * @param path file path from the report
         */
        public void recordReportedFile(String path) {
            entries.computeIfAbsent(normalizePath(path), _ -> new MutableFileLines());
        }

        /**
         * Records one executable line hit or miss for {@code path}.
         *
         * @param path    file path from the report
         * @param line    1-based line number
         * @param covered {@code true} if covered at least once
         */
        public void recordLine(String path, int line, boolean covered) {
            if (line < 1) {
                throw new IllegalArgumentException("Line number must be >= 1: " + line);
            }
            var entry = entries.computeIfAbsent(normalizePath(path), _ -> new MutableFileLines());
            if (covered) {
                entry.covered.add(line);
                entry.uncovered.remove(line);
            } else if (!entry.covered.contains(line)) {
                entry.uncovered.add(line);
            }
        }

        /** Removes ambiguous file paths (for example across distinct JaCoCo report groups) and retains tombstones. */
        void removeFiles(Set<String> paths) {
            for (String path : paths) {
                String normalized = normalizePath(path);
                entries.remove(normalized);
                ambiguousFiles.add(normalized);
            }
        }

        /** @return immutable {@link CoverageLineRecords} snapshot */
        public CoverageLineRecords build() {
            if (entries.isEmpty() && ambiguousFiles.isEmpty()) {
                return CoverageLineRecords.empty();
            }
            var built = new TreeMap<String, FileLines>();
            entries.forEach((path, lines) -> built.put(path, new FileLines(lines.covered, lines.uncovered)));
            return new CoverageLineRecords(built, ambiguousFiles);
        }

        private static final class MutableFileLines {
            private final TreeSet<Integer> covered = new TreeSet<>();
            private final TreeSet<Integer> uncovered = new TreeSet<>();
        }
    }

    /** Creates records with no cross-group ambiguous paths. */
    public CoverageLineRecords(Map<String, FileLines> files) {
        this(files, Set.of());
    }

    /** Normalizes file paths on construction and freezes both collections. */
    public CoverageLineRecords {
        Objects.requireNonNull(files, "files");
        Objects.requireNonNull(ambiguousFiles, "ambiguousFiles");
        var normalized = new TreeMap<String, FileLines>();
        files.forEach((key, value) -> normalized.merge(normalizePath(key), Objects.requireNonNull(value, "fileLines"),
                CoverageLineRecords::mergeFileLines));
        files = Collections.unmodifiableMap(normalized);
        var normalizedAmbiguous = new TreeSet<String>();
        ambiguousFiles.forEach(path -> normalizedAmbiguous.add(normalizePath(path)));
        ambiguousFiles = Collections.unmodifiableSet(normalizedAmbiguous);
    }

    /** @return empty line records */
    public static CoverageLineRecords empty() {
        return new CoverageLineRecords(Map.of(), Set.of());
    }

    /**
     * Converts absolute report paths rooted under {@code repoRoot} into repository-relative paths, preserving relative
     * keys and paths outside {@code repoRoot}.
     *
     * @param repoRoot repository root path against which absolute report keys are relativized
     * @return records with keys relativized against {@code repoRoot}
     */
    public CoverageLineRecords relativizeTo(Path repoRoot) {
        Objects.requireNonNull(repoRoot, "repoRoot");
        if (files.isEmpty() && ambiguousFiles.isEmpty()) {
            return this;
        }
        String normalizedRoot = normalizePath(repoRoot.toAbsolutePath().normalize().toString());
        String prefix = normalizedRoot.endsWith("/") ? normalizedRoot : normalizedRoot + "/";
        var relativizedFiles = new TreeMap<String, FileLines>();
        files.forEach((key, value) -> {
            String mapped = relativizeKey(key, prefix);
            relativizedFiles.merge(mapped, value, CoverageLineRecords::mergeFileLines);
        });
        var relativizedAmbiguous = new TreeSet<String>();
        ambiguousFiles.forEach(key -> relativizedAmbiguous.add(relativizeKey(key, prefix)));
        return new CoverageLineRecords(relativizedFiles, relativizedAmbiguous);
    }

    private static String relativizeKey(String normalizedKey, String rootPrefix) {
        if (normalizedKey.startsWith(rootPrefix)) {
            String stripped = normalizedKey.substring(rootPrefix.length());
            if (!stripped.isEmpty()) {
                return normalizePath(stripped);
            }
        }
        return normalizedKey;
    }

    private static FileLines mergeFileLines(FileLines left, FileLines right) {
        var covered = new TreeSet<>(left.coveredLines());
        covered.addAll(right.coveredLines());
        var uncovered = new TreeSet<>(left.uncoveredLines());
        uncovered.addAll(right.uncoveredLines());
        return new FileLines(covered, uncovered);
    }

    /** @return a new mutable {@link Collector} */
    public static Collector collector() {
        return new Collector();
    }

    static String normalizePath(String path) {
        Objects.requireNonNull(path, "path");
        String result = path.replace('\\', '/');
        while (result.startsWith("./")) {
            result = result.substring(2);
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("Coverage line-record path must not be blank");
        }
        return result;
    }
}
