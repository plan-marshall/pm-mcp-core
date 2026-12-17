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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.store.ChangeLedgerRecord.TestFile;

/**
 * Pure derivation of the build-specific members written to a {@code build} row of {@code change-ledger.jsonl}
 * (ADR {@code core-store/093}; Phase Workflows § Sanity Check, {@code fix-proof}): {@code head}, {@code dirty_paths},
 * {@code test_files}, and {@code failed_tests}; the record also carries the build-only member {@code modules}, the
 * module scope of the run, which the settlement supplies separately (empty for a whole-tree run).
 * <p>
 * All inputs (commit SHA, dirty paths, per-file diffs against {@code base_ref}, and {@link ParsedBuild}) arrive as
 * values; no {@code git} command runs here. Each test file identified by {@link BuildMapRole#TEST} carries the
 * lower-case SHA-256 hex digest of the plan's own diff of that file. Failed test identities are extracted from
 * {@link Category#TEST_FAILURE} diagnostics as {@code "<file>:<message>"} when a file is present or {@code "<message>"}
 * otherwise, preserving first-seen order without duplicates; a file name the diagnostic names only by its simple
 * class file name is resolved to its repository-relative test path when exactly one test file of the row matches it,
 * so the identity names the same test file the row's {@code test_files} records.
 *
 * @since 0.1
 */
@UtilityClass
public class BuildRowMembers {

    private static final Pattern SHA1 = Pattern.compile("[0-9a-f]{40}");

    /**
     * The derived build-row members and the module scope the settlement stamps beside them.
     *
     * @param head        the 40-hex commit SHA-1 the build ran at
     * @param dirtyPaths  the sorted, distinct worktree paths dirty at build time
     * @param testFiles   the test files the plan changed against {@code base_ref}, sorted by path, with their diff
     *                    digests
     * @param failedTests the distinct identities of the failed tests of the parsed build result
     * @param modules     the module scope of the run; empty for a whole-tree run
     * @since 0.1
     */
    @Builder
    public record Derived(
    String head,
    List<String> dirtyPaths,
    List<TestFile> testFiles,
    List<String> failedTests,
    @Nullable List<String> modules) {

        /**
         * Validates and freezes the derived build-row members.
         *
         * @throws NullPointerException     if any component is {@code null}
         * @throws IllegalArgumentException if {@code head} is not a 40-hex SHA-1 or a path or failed test is blank
         */
        public Derived {
            Objects.requireNonNull(head, "head");
            if (!SHA1.matcher(head).matches()) {
                throw new IllegalArgumentException("'head' must be a 40-hex SHA-1: " + head);
            }
            dirtyPaths = List.copyOf(Objects.requireNonNull(dirtyPaths, "dirtyPaths"));
            testFiles = List.copyOf(Objects.requireNonNull(testFiles, "testFiles"));
            failedTests = List.copyOf(Objects.requireNonNull(failedTests, "failedTests"));
            modules = modules == null ? List.of() : List.copyOf(modules);
            for (String path : dirtyPaths) {
                if (path == null || path.isEmpty()) {
                    throw new IllegalArgumentException("a dirty path must not be blank");
                }
            }
            for (String identity : failedTests) {
                if (identity == null || identity.isBlank()) {
                    throw new IllegalArgumentException("a failed test identity must not be blank");
                }
            }
            for (String module : modules) {
                if (module == null || module.isBlank()) {
                    throw new IllegalArgumentException("a module scope entry must not be blank");
                }
            }
        }
    }

    /**
     * Derives the build row's members from pure inputs.
     *
     * @param head                 the 40-hex commit SHA-1 at build time
     * @param dirtyPaths           the paths dirty when the build ran
     * @param changedDiffsByPath   map from repository-relative path changed against {@code base_ref} to the plan's diff
     *                             text of that path
     * @param routePrecedence      the build-map precedence classifier identifying {@link BuildMapRole#TEST} paths
     * @param parsedBuild          the parsed build output
     * @return the derived build-row members
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if {@code head} is not a 40-hex SHA-1
     */
    public static Derived derive(
            String head,
            Collection<String> dirtyPaths,
            Map<String, String> changedDiffsByPath,
            RoutePrecedence routePrecedence,
            ParsedBuild parsedBuild) {
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(dirtyPaths, "dirtyPaths");
        Objects.requireNonNull(changedDiffsByPath, "changedDiffsByPath");
        Objects.requireNonNull(routePrecedence, "routePrecedence");
        Objects.requireNonNull(parsedBuild, "parsedBuild");

        var normalizedDirty = new TreeSet<String>();
        for (String path : dirtyPaths) {
            if (path != null && !path.isEmpty()) {
                normalizedDirty.add(path);
            }
        }

        var testFiles = new ArrayList<TestFile>();
        for (String path : new TreeSet<>(changedDiffsByPath.keySet())) {
            if (path.isEmpty()) {
                continue;
            }
            boolean isTest = routePrecedence.classify(path)
                    .map(claim -> claim.entry().role() == BuildMapRole.TEST)
                    .orElse(false);
            if (isTest) {
                String diff = Objects.requireNonNull(changedDiffsByPath.get(path), "diff of " + path);
                testFiles.add(new TestFile(path, sha256Hex(diff)));
            }
        }

        var failed = new LinkedHashSet<String>();
        for (Diagnostic diagnostic : parsedBuild.diagnostics()) {
            if (diagnostic.category() == Category.TEST_FAILURE) {
                String identity = diagnostic.file() != null
                        ? resolveTestPath(diagnostic.file(), testFiles) + ":" + diagnostic.message()
                        : diagnostic.message();
                failed.add(identity);
            }
        }

        return new Derived(head, List.copyOf(normalizedDirty), testFiles, List.copyOf(failed), List.of());
    }

    private static String resolveTestPath(String file, List<TestFile> testFiles) {
        var matches = testFiles.stream().map(TestFile::path)
                .filter(path -> path.equals(file) || path.endsWith("/" + file)).toList();
        return matches.size() == 1 ? matches.getFirst() : file;
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("the runtime does not provide SHA-256", e);
        }
    }
}
