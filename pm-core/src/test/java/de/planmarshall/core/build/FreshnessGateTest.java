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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.build.FreshnessVerdict.Basis;
import de.planmarshall.core.build.FreshnessVerdict.Reason;
import de.planmarshall.core.build.FreshnessVerdict.Status;
import de.planmarshall.core.discovery.BuildMap;
import de.planmarshall.core.discovery.BuildMapEntry;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline.ProofSource;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Verifies {@link FreshnessGate} and {@link BuildRowMembers} (Phase Workflows § Worktree Freshness Gate;
 * the closed `build-parsers-and-gate-honesty` package recorded in {@code doc/plans/README.adoc}).
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("Worktree freshness gate and build row members")
class FreshnessGateTest {

    private static final String QUALITY_GATE = "quality-gate";
    private static final String MODULE_TESTS_CORE = "module-tests";
    private static final Set<String> REGISTERED = Set.of(QUALITY_GATE, MODULE_TESTS_CORE, "verify");

    private static RoutePrecedence buildMap() {
        var map = new BuildMap(Map.of(
                "java", List.of(
                        new BuildMapEntry(new BuildMapRoute("*/src/main/*", BuildMapRole.PRODUCTION),
                                BuildClass.COMPILE),
                        new BuildMapEntry(new BuildMapRoute("*/src/test/*", BuildMapRole.TEST),
                                BuildClass.MODULE_TESTS),
                        new BuildMapEntry(new BuildMapRoute("*/pom.xml", BuildMapRole.CONFIG), BuildClass.VERIFY)),
                "docs", List.of(
                        new BuildMapEntry(new BuildMapRoute("doc/*", BuildMapRole.CONFIG), BuildClass.NONE),
                        new BuildMapEntry(new BuildMapRoute("README.md", BuildMapRole.CONFIG), BuildClass.NONE))));
        return new RoutePrecedence(map);
    }

    private static String sha1() {
        return hex(40);
    }

    private static String sha256() {
        return hex(64);
    }

    private static String hex(int length) {
        var alphabet = "0123456789abcdef";
        var builder = new StringBuilder(length);
        for (var index = 0; index < length; index++) {
            builder.append(alphabet.charAt(Generators.integers(0, 15).next()));
        }
        return builder.toString();
    }

    private static Instant randomInstant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static ChangeLedgerRecord buildRow(String notation, Outcome outcome, String worktreeSha, String head,
            List<String> dirtyPaths) {
        return ChangeLedgerRecord.builder()
                .kind(Kind.BUILD)
                .worktreeSha(worktreeSha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .gateKind(notation)
                .outcome(outcome)
                .head(head)
                .dirtyPaths(dirtyPaths)
                .recordedAt(randomInstant())
                .build();
    }

    private static FreshnessGate.Input.InputBuilder baseInput(List<ChangeLedgerRecord> rows, String liveWorktreeSha) {
        return FreshnessGate.Input.builder()
                .ledgerReadable(true)
                .ledgerRows(rows)
                .registeredNotations(REGISTERED)
                .requiredNotations(Set.of(QUALITY_GATE))
                .requiredModules(Map.of())
                .buildNotNecessary(false)
                .liveWorktreeSha(liveWorktreeSha)
                .routePrecedence(buildMap())
                .diffPathsSinceHead(_ -> List.of())
                .dirtyPathsNow(List.of());
    }

    @Nested
    @DisplayName("Fresh and exempt verdicts")
    class FreshAndExempt {

        @Test
        @DisplayName("exact worktree_sha match on latest succeeded build is fresh")
        void exactWorktreeShaMatchIsFresh() {
            var sha = sha256();
            var row = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha, sha1(), List.of());

            var verdict = FreshnessGate.evaluate(baseInput(List.of(row), sha).build());

            assertAll("exact worktree_sha match",
                    () -> assertEquals(Status.FRESH, verdict.status(), "status should be fresh"),
                    () -> assertEquals(Basis.WORKTREE_SHA_MATCH, verdict.basis(), "basis should be worktree_sha_match"),
                    () -> assertNull(verdict.reason(), "fresh verdict carries no stale reason"),
                    () -> assertTrue(verdict.modifyingPaths().isEmpty(), "no modifying path should be reported"));
        }

        @Test
        @DisplayName("build-neutral changes alone since build keep notation fresh")
        void buildNeutralChangesKeepNotationFresh() {
            var buildHead = sha1();
            var buildRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), buildHead, List.of("README.md"));
            var input = baseInput(List.of(buildRow), sha256())
                    .diffPathsSinceHead(head -> List.of(buildHead.equals(head)
                            ? "doc/architecture/overview.adoc"
                            : "pm-core/src/main/java/A.java"))
                    .dirtyPathsNow(List.of("doc/notes.md"))
                    .build();

            var verdict = FreshnessGate.evaluate(input);

            assertAll("build-neutral since build",
                    () -> assertEquals(Status.FRESH, verdict.status(), "status should be fresh"),
                    () -> assertEquals(Basis.BUILD_NEUTRAL_SINCE_BUILD, verdict.basis(),
                            "basis should be build_neutral_since_build"),
                    () -> assertNull(verdict.reason(), "fresh verdict carries no stale reason"),
                    () -> assertTrue(verdict.modifyingPaths().isEmpty(), "no modifying path should be reported"));
        }

        @Test
        @DisplayName("build_not_necessary verdict from build map is exempt")
        void buildNotNecessaryIsExempt() {
            var input = baseInput(List.of(), sha256())
                    .requiredNotations(Set.of())
                    .buildNotNecessary(true)
                    .build();

            var verdict = FreshnessGate.evaluate(input);

            assertAll("exempt verdict",
                    () -> assertEquals(Status.EXEMPT, verdict.status(), "status should be exempt"),
                    () -> assertNull(verdict.basis(), "exempt verdict carries no fresh basis"),
                    () -> assertNull(verdict.reason(), "exempt verdict carries no stale reason"));
        }
    }

    @Test
    @DisplayName("pin test: a module-scoped row does not satisfy a footprint with another module")
    void moduleScopeIsAFactOfTheRow() {
        var sha = sha256();
        var scopedRow = ChangeLedgerRecord.builder()
                .kind(Kind.BUILD).worktreeSha(sha).worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .gateKind("module-tests").outcome(Outcome.SUCCEEDED).modules(List.of("pm-core"))
                .head(sha1()).dirtyPaths(List.of()).recordedAt(randomInstant()).build();
        var wholeTreeRow = scopedRow.toBuilder().modules(List.of()).build();
        var requiredBoth = baseInput(List.of(scopedRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of("pm-core", "pm-runtime"))).build();
        var requiredCore = baseInput(List.of(scopedRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of("pm-core"))).build();
        var wholeTree = baseInput(List.of(wholeTreeRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of("pm-core", "pm-runtime"))).build();
        var wholeTreeOnly = baseInput(List.of(scopedRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of())).build();
        var wholeTreeForWholeTree = baseInput(List.of(wholeTreeRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of())).build();

        assertAll("module scope",
                () -> assertEquals(Status.STALE, FreshnessGate.evaluate(requiredBoth).status(),
                        "a pm-core row misses a pm-core and pm-runtime footprint"),
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(requiredCore).status(),
                        "the same row satisfies a pm-core footprint"),
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(wholeTree).status(),
                        "a whole-tree row covers every footprint"),
                () -> assertEquals(Status.STALE, FreshnessGate.evaluate(wholeTreeOnly).status(),
                        "an explicit whole-tree requirement refuses a scoped row"),
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(wholeTreeForWholeTree).status(),
                        "whole-tree row satisfies a whole-tree requirement"));
    }

    @Test
    @DisplayName("pin test: a notation with no footprint entry requires a whole-tree row")
    void missingFootprintEntryRequiresWholeTree() {
        var sha = sha256();
        var scopedRow = ChangeLedgerRecord.builder()
                .kind(Kind.BUILD).worktreeSha(sha).worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .gateKind(QUALITY_GATE).outcome(Outcome.SUCCEEDED).modules(List.of("pm-core"))
                .head(sha1()).dirtyPaths(List.of()).recordedAt(randomInstant()).build();
        var wholeTreeRow = scopedRow.toBuilder().modules(List.of()).build();
        var scopedInput = baseInput(List.of(scopedRow), sha).build();
        var wholeTreeInput = baseInput(List.of(wholeTreeRow), sha).build();

        var scopedVerdict = FreshnessGate.evaluate(scopedInput);
        var wholeTreeVerdict = FreshnessGate.evaluate(wholeTreeInput);

        assertAll("unknown footprint scope",
                () -> assertEquals(Status.STALE, scopedVerdict.status(),
                        "a scoped row fails when the footprint is unknown"),
                () -> assertEquals(Reason.MISSING_MODULE_BUILD, scopedVerdict.reason(),
                        "the reason names the missing footprint scope"),
                () -> assertEquals(Status.FRESH, wholeTreeVerdict.status(),
                        "a whole-tree row satisfies an unknown footprint"));
    }

    @Test
    @DisplayName("pin test: a newer module-scoped success hides an older whole-tree success for a wider footprint")
    void newerModuleScopedSuccessDoesNotFallBackToOlderWholeTree() {
        var sha = sha256();
        var wholeTreeRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha, sha1(), List.of());
        var scopedRow = ChangeLedgerRecord.builder()
                .kind(Kind.BUILD).worktreeSha(sha).worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .gateKind(QUALITY_GATE).outcome(Outcome.SUCCEEDED).modules(List.of("pm-core"))
                .head(sha1()).dirtyPaths(List.of()).recordedAt(randomInstant()).build();
        var input = baseInput(List.of(wholeTreeRow, scopedRow), sha)
                .requiredModules(Map.of(QUALITY_GATE, Set.of("pm-core", "pm-runtime"))).build();

        var verdict = FreshnessGate.evaluate(input);

        assertAll("newer scoped success hides older whole-tree success",
                () -> assertEquals(Status.STALE, verdict.status(), "the older whole-tree row is not used"),
                () -> assertEquals(Reason.MISSING_MODULE_BUILD, verdict.reason(),
                        "the reason is missing_module_build"));
    }

    @Test
    @DisplayName("pin test: a baseline_red row missing the required footprint reports missing_module_build")
    void baselineRedMissingScopeReportsMissingModuleBuild() {
        var sha = sha256();
        var row = BaselineRedRow.row(BaselineRedRow.RowSpec.builder()
                        .gateKind("verify").worktreeSha(sha).modules(List.of("pm-core")).mergeBase(sha1()).baseCommit(sha1())
                        .proofSource(ProofSource.CI_BASE_RESULT).recordedAt(randomInstant()).build(),
                List.of(new Diagnostic("src/App.java", 1, null, "boom", Category.COMPILATION_ERROR, Severity.ERROR,
                        null)), List.of());
        var input = baseInput(List.of(row), sha).requiredNotations(Set.of("verify")).requiredModules(Map.of())
                .build();

        var verdict = FreshnessGate.evaluate(input);

        assertAll("baseline_red footprint scope",
                () -> assertEquals(Status.STALE, verdict.status(), "a scoped baseline_red row fails closed"),
                () -> assertEquals(Reason.MISSING_MODULE_BUILD, verdict.reason(),
                        "the reason is missing_module_build"));
    }

    @Nested
    @DisplayName("Stale and undecidable verdicts")
    class StaleAndUndecidable {

        @Test
        @DisplayName("non-neutral committed diff since build makes gate stale naming paths")
        void nonNeutralDiffMakesGateStale() {
            var buildHead = sha1();
            var prodPath = "pm-core/src/main/java/de/planmarshall/core/build/Example.java";
            var buildRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), buildHead, List.of());
            var input = baseInput(List.of(buildRow), sha256())
                    .diffPathsSinceHead(_ -> List.of("doc/guide.adoc", prodPath))
                    .build();

            var verdict = FreshnessGate.evaluate(input);

            assertAll("non-neutral committed diff",
                    () -> assertEquals(Status.STALE, verdict.status(), "status should be stale"),
                    () -> assertEquals(Reason.TREE_MODIFIED_SINCE_BUILD, verdict.reason(),
                            "reason should be tree_modified_since_build"),
                    () -> assertEquals(List.of(prodPath), verdict.modifyingPaths(),
                            "only non-neutral modifying paths should be named"));
        }

        @Test
        @DisplayName("dirty build's own dirty production paths make gate stale naming them")
        void dirtyBuildPathsMakeGateStale() {
            var dirtyProd = "pm-core/src/main/java/de/planmarshall/core/build/Dirty.java";
            var unclaimedPath = "scripts/unclaimed.sh";
            var buildRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), sha1(), List.of(dirtyProd));
            var input = baseInput(List.of(buildRow), sha256())
                    .dirtyPathsNow(List.of(unclaimedPath))
                    .build();

            var verdict = FreshnessGate.evaluate(input);

            assertAll("dirty build paths and unclaimed path",
                    () -> assertEquals(Status.STALE, verdict.status(), "status should be stale"),
                    () -> assertEquals(Reason.TREE_MODIFIED_SINCE_BUILD, verdict.reason(),
                            "reason should be tree_modified_since_build"),
                    () -> assertEquals(List.of(dirtyProd, unclaimedPath), verdict.modifyingPaths(),
                            "dirty build and unclaimed current paths named"));
        }

        @Test
        @DisplayName("preserves whitespace-only nonempty filename as non-neutral modifying path")
        void whitespaceOnlyFilenameStaysStale() {
            var buildRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), sha1(), List.of());
            var input = baseInput(List.of(buildRow), sha256())
                    .diffPathsSinceHead(_ -> List.of(" "))
                    .build();

            var verdict = FreshnessGate.evaluate(input);

            assertAll("whitespace-only filename",
                    () -> assertEquals(Status.STALE, verdict.status(), "nonempty filename invalidates freshness"),
                    () -> assertEquals(Reason.TREE_MODIFIED_SINCE_BUILD, verdict.reason(),
                            "reason stays tree_modified_since_build"),
                    () -> assertEquals(List.of(" "), verdict.modifyingPaths(),
                            "whitespace filename is preserved in modifyingPaths"));
        }

        @Test
        @DisplayName("last_build_failed row is never reported as tree_modified_since_build")
        void lastBuildFailedNeverReportsTreeModified() {
            var olderSucceeded = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), sha1(), List.of());
            var latestFailed = buildRow(QUALITY_GATE, Outcome.FAILED, sha256(), sha1(), List.of());
            var input = baseInput(List.of(olderSucceeded, latestFailed), sha256())
                    .diffPathsSinceHead(_ -> List.of("pm-core/src/main/java/Changed.java"))
                    .build();

            var verdict = FreshnessGate.evaluate(input);

            assertAll("last_build_failed never masked as tree_modified_since_build",
                    () -> assertEquals(Status.STALE, verdict.status(), "status should be stale"),
                    () -> assertEquals(Reason.LAST_BUILD_FAILED, verdict.reason(),
                            "reason should be last_build_failed"),
                    () -> assertTrue(verdict.modifyingPaths().isEmpty(), "no modifying path for last_build_failed"));
        }

        static Stream<Arguments> staleAndUndecidableReasonCases() {
            var succeededQuality = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), sha1(), List.of());
            var unrecognizedRow = buildRow("e2e", Outcome.SUCCEEDED, sha256(), sha1(), List.of());
            var redExpectedRow = ChangeLedgerRecord.builder()
                    .kind(Kind.BUILD)
                    .worktreeSha(sha256())
                    .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                    .gateKind(QUALITY_GATE)
                    .outcome(Outcome.SUCCEEDED)
                    .expect(ChangeLedgerRecord.Expect.RED)
                    .head(sha1())
                    .recordedAt(randomInstant())
                    .build();
            var unavailableRowRecord = ChangeLedgerRecord.builder()
                    .kind(Kind.BUILD)
                    .worktreeSha("unavailable")
                    .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                    .worktreeShaFailure(ChangeLedgerRecord.WorktreeShaFailure.builder()
                            .command(List.of("git", "status"))
                            .failure(ChangeLedgerRecord.WorktreeShaFailure.FailureKind.EXIT_CODE)
                            .exitCode(128)
                            .build())
                    .gateKind(QUALITY_GATE)
                    .outcome(Outcome.SUCCEEDED)
                    .head(sha1())
                    .recordedAt(randomInstant())
                    .build();

            return Stream.of(
                    Arguments.of("ledger_unreadable",
                            baseInput(List.of(), sha256()).ledgerReadable(false).build(),
                            Status.STALE, Reason.LEDGER_UNREADABLE),
                    Arguments.of("unrecognized_build_notation",
                            baseInput(List.of(unrecognizedRow), sha256()).build(),
                            Status.STALE, Reason.UNRECOGNIZED_BUILD_NOTATION),
                    Arguments.of("no_successful_build (red-expected row)",
                            baseInput(List.of(redExpectedRow), sha256()).build(),
                            Status.STALE, Reason.NO_SUCCESSFUL_BUILD),
                    Arguments.of("missing_module_build",
                            baseInput(List.of(succeededQuality), sha256())
                                    .requiredNotations(Set.of(QUALITY_GATE, MODULE_TESTS_CORE))
                                    .build(),
                            Status.STALE, Reason.MISSING_MODULE_BUILD),
                    Arguments.of("worktree_sha_unavailable (live)",
                            baseInput(List.of(succeededQuality), "unavailable").build(),
                            Status.UNDECIDABLE, Reason.WORKTREE_SHA_UNAVAILABLE),
                    Arguments.of("worktree_sha_unavailable (row)",
                            baseInput(List.of(unavailableRowRecord), sha256()).build(),
                            Status.UNDECIDABLE, Reason.WORKTREE_SHA_UNAVAILABLE));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("staleAndUndecidableReasonCases")
        @DisplayName("every non-delta stale reason and undecidable reason has its own cause")
        void eachStaleAndUndecidableReasonKeepsItsOwnCause(String caseName, FreshnessGate.Input input,
                Status expectedStatus, Reason expectedReason) {
            var verdict = FreshnessGate.evaluate(input);

            assertAll(caseName,
                    () -> assertEquals(expectedStatus, verdict.status(), "verdict status matches expected outcome"),
                    () -> assertEquals(expectedReason, verdict.reason(), "verdict reason matches expected outcome"));
        }
    }

    @Nested
    @DisplayName("Build row member derivation")
    class RowMembers {

        @Test
        @DisplayName("derives head, dirty paths, test-file diff digests and failed test identities")
        void derivesExpectedBuildRowMembers() {
            var head = sha1();
            var dirtyProd = "pm-core/src/main/java/A.java";
            var dirtyDoc = "doc/notes.adoc";
            var testPath = "pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java";
            var prodPath = "pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java";
            var testDiff = "@@ -1,2 +1,3 @@\n+assertTrue(true);\n";
            var prodDiff = "@@ -1 +1 @@\n+class FreshnessGate {}\n";

            var testFailureMessage = CoreGenerators.lowerCaseWords(2, 6).next();
            var warningMessage = CoreGenerators.lowerCaseWords(2, 6).next();

            var parsedBuild = ParsedBuild.builder()
                    .diagnostics(List.of(
                            Diagnostic.builder()
                                    .file(testPath)
                                    .line(Generators.integers(1, 5000).next())
                                    .message(testFailureMessage)
                                    .category(Category.TEST_FAILURE)
                                    .severity(Severity.ERROR)
                                    .build(),
                            Diagnostic.builder()
                                    .file(prodPath)
                                    .line(Generators.integers(1, 5000).next())
                                    .message(warningMessage)
                                    .category(Category.DEPRECATION_WARNING)
                                    .severity(Severity.WARNING)
                                    .build()))
                    .status(BuildStatus.FAILURE)
                    .successMarker(false)
                    .noTestsRan(false)
                    .skippedTests(List.of())
                    .examinedPopulation(ExaminedPopulation.unknown())
                    .build();

            var derived = BuildRowMembers.derive(
                    head,
                    List.of(dirtyProd, dirtyDoc, dirtyProd),
                    Map.of(testPath, testDiff, prodPath, prodDiff),
                    buildMap(),
                    parsedBuild);

            assertAll("derived build row members",
                    () -> assertEquals(head, derived.head(), "derived head should match input"),
                    () -> assertEquals(List.of(dirtyDoc, dirtyProd), derived.dirtyPaths(),
                            "dirty paths should be sorted and deduplicated"),
                    () -> assertEquals(
                            List.of(new ChangeLedgerRecord.TestFile(testPath, sha256Hex(testDiff))),
                            derived.testFiles(),
                            "only test files against base get diff digests"),
                    () -> assertEquals(
                            List.of(testPath + ":" + testFailureMessage),
                            derived.failedTests(),
                            "only TEST_FAILURE diagnostics yield failed tests"));
        }

        @Test
        @DisplayName("rejects non-SHA-1 head")
        void rejectsInvalidHead() {
            var parsedBuild = ParsedBuild.builder()
                    .diagnostics(List.of())
                    .status(BuildStatus.SUCCESS)
                    .successMarker(true)
                    .noTestsRan(false)
                    .skippedTests(List.of())
                    .examinedPopulation(ExaminedPopulation.unknown())
                    .build();

            List<String> emptyDirty = List.of();
            Map<String, String> emptyTestFiles = Map.of();
            var map = buildMap();
            assertThrows(IllegalArgumentException.class,
                    () -> BuildRowMembers.derive("not-a-sha", emptyDirty, emptyTestFiles, map, parsedBuild),
                    "head must be a 40-hex SHA-1");
        }

        private static String sha256Hex(String value) {
            try {
                return HexFormat.of()
                        .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
