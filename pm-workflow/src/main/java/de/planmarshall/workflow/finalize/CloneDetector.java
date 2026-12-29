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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.selfreview.java.JavaTokens;
import de.planmarshall.workflow.selfreview.java.JavaTokens.Token;

/**
 * The token-based clone detection the server runs before the {@code finalize.simplify} task, in-process and without a
 * model (Phase Workflows § Finalize Step Ordering Bands): the lines the plan added, tokenized with identifiers and
 * literals normalized, against the rest of the tree. A run of at least {@value CloneCandidate#MIN_TOKENS} tokens that
 * repeats an existing run is a candidate; at most {@value CloneCandidate#MAX_CANDIDATES} candidates are named, the
 * longest first.
 * <p>
 * Normalizing an identifier to {@code i} and a numeric or string literal to {@code l} and {@code s} makes a copy
 * detectable across renamed variables and changed constants, which is exactly the duplication the restraint ladder
 * asks about. Comments and white space are not tokens.
 *
 * @since 0.1
 */
@UtilityClass
public final class CloneDetector {

    /**
     * One source file with the line ranges the plan added.
     *
     * @param path        the repository-relative path
     * @param text        the content of the file
     * @param addedRanges the lines the plan added; empty for a whole file the plan created
     * @since 0.1
     */
    public record SourceFile(String path, String text, List<LineRange> addedRanges) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public SourceFile {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(text, "text");
            addedRanges = List.copyOf(Objects.requireNonNull(addedRanges, "addedRanges"));
        }
    }

    /**
     * Finds the runs of the added lines that repeat the tree.
     *
     * @param changed the files the plan changed, each with its added ranges
     * @param tree    the rest of the tree; it must not hold a changed file
     * @return the candidates, longest first, at most {@value CloneCandidate#MAX_CANDIDATES}
     */
    public static List<CloneCandidate> detect(List<SourceFile> changed, List<SourceFile> tree) {
        Objects.requireNonNull(changed, "changed");
        Objects.requireNonNull(tree, "tree");
        var index = new HashMap<String, Occurrence>();
        for (var file : tree) {
            var tokens = JavaTokens.of(file.text()).code();
            for (var start = 0; start + CloneCandidate.MIN_TOKENS <= tokens.size(); start++) {
                index.putIfAbsent(key(tokens, start, CloneCandidate.MIN_TOKENS),
                        new Occurrence(file.path(), tokens, start));
            }
        }
        var candidates = new ArrayList<CloneCandidate>();
        for (var file : changed) {
            candidates.addAll(detectIn(file, index));
        }
        return candidates.stream()
                .sorted(Comparator.comparingInt(CloneCandidate::tokens).reversed()
                        .thenComparing(CloneCandidate::addedPath)
                        .thenComparingInt(candidate -> candidate.addedRange().first()))
                .limit(CloneCandidate.MAX_CANDIDATES)
                .toList();
    }

    private static List<CloneCandidate> detectIn(SourceFile file, Map<String, Occurrence> index) {
        var candidates = new ArrayList<CloneCandidate>();
        for (var added : addedRuns(file)) {
            candidates.addAll(detectRuns(file, added, index));
        }
        return candidates;
    }

    private static List<CloneCandidate> detectRuns(SourceFile file, List<Token> added,
            Map<String, Occurrence> index) {
        var candidates = new ArrayList<CloneCandidate>();
        var start = 0;
        while (start + CloneCandidate.MIN_TOKENS <= added.size()) {
            var occurrence = index.get(key(added, start, CloneCandidate.MIN_TOKENS));
            if (occurrence == null) {
                start++;
                continue;
            }
            var length = CloneCandidate.MIN_TOKENS;
            while (start + length < added.size() && occurrence.start() + length < occurrence.tokens().size()
                    && added.get(start + length).normalized().equals(occurrence.tokens().get(occurrence.start() + length)
                    .normalized())) {
                length++;
            }
            candidates.add(CloneCandidate.builder()
                    .addedPath(file.path())
                    .addedRange(range(added, start, length))
                    .existingPath(occurrence.path())
                    .existingRange(range(occurrence.tokens(), occurrence.start(), length))
                    .tokens(length)
                    .build());
            start += length;
        }
        return candidates;
    }

    /**
     * The added tokens, one run per added range: two hunks separated by unchanged code are never joined into one run,
     * so a candidate's range and its token run never span a gap of unchanged code.
     */
    private static List<List<Token>> addedRuns(SourceFile file) {
        var tokens = JavaTokens.of(file.text()).code();
        if (file.addedRanges().isEmpty()) {
            return List.of(tokens);
        }
        return file.addedRanges().stream()
                .map(range -> tokens.stream()
                        .filter(token -> token.line() >= range.first() && token.line() <= range.last()).toList())
                .toList();
    }

    private static LineRange range(List<Token> tokens, int start, int length) {
        return new LineRange(tokens.get(start).line(), tokens.get(start + length - 1).line());
    }

    private static String key(List<Token> tokens, int start, int length) {
        var key = new StringBuilder();
        for (var index = start; index < start + length; index++) {
            key.append(tokens.get(index).normalized()).append('\u0000');
        }
        return key.toString();
    }

    /** Where a normalized run repeats in the tree. */
    private record Occurrence(String path, List<Token> tokens, int start) {
    }
}
