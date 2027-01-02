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
import java.util.function.Supplier;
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
 * <p>The literals are the contract: the gate notations, the routes of the build map and the path segments they claim
 * ({@code src/main}, {@code src/test}, {@code doc/}, {@code README.md}), the sentinel {@code unavailable}, the recorded
 * command of a failed digest and the probes of a refused value. A module, a file name, a message and a diff body are
 * drawn; a prefix keeps the order of two drawn paths where the gate sorts them.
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

    private static String name(String prefix) {
        return prefix + CoreGenerators.lowerCaseWords(4, 8).next();
    }

    private static String productionPath() {
        return name("m") + "/src/main/java/" + name("p") + "/" + name("c") + ".java";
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
        return buildRow(notation, "maven", outcome, worktreeSha, head, dirtyPaths, List.of());
    }

    private static ChangeLedgerRecord buildRow(String notation, String buildSystem, Outcome outcome,
            String worktreeSha, String head, List<String> dirtyPaths, List<String> modules) {
        return ChangeLedgerRecord.builder()
                .kind(Kind.BUILD)
                .worktreeSha(worktreeSha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .gateKind(notation)
                .buildSystem(buildSystem)
                .outcome(outcome)
                .head(head)
                .dirtyPaths(dirtyPaths)
                .modules(modules)
                .recordedAt(randomInstant())
                .build();
    }

    private static ChangeLedgerRecord.WorktreeShaFailure commandFailure() {
        return ChangeLedgerRecord.WorktreeShaFailure.builder().command(List.of("git", "status"))
                .failure(ChangeLedgerRecord.WorktreeShaFailure.FailureKind.EXIT_CODE).exitCode(128).build();
    }

    private static FreshnessGate.Input.InputBuilder baseInput(List<ChangeLedgerRecord> rows, String liveWorktreeSha) {
        return FreshnessGate.Input.builder()
                .ledgerReadable(true)
                .ledgerRows(rows)
                .registeredNotations(REGISTERED)
                .requiredNotations(Set.of(QUALITY_GATE))
                .requiredModules(Map.of())
                .buildSystems(Set.of("maven"))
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
            var neutralDiff = "doc/" + name("a") + "/" + name("o") + ".adoc";
            var productionDiff = productionPath();
            var buildRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), buildHead, List.of("README.md"));
            var input = baseInput(List.of(buildRow), sha256())
                    .diffPathsSinceHead(head -> List.of(buildHead.equals(head)
                            ? neutralDiff
                            : productionDiff))
                    .dirtyPathsNow(List.of("doc/" + name("n") + ".md"))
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
        var core = name("ma");
        var runtime = name("mb");
        var scopedRow = ChangeLedgerRecord.builder()
                .kind(Kind.BUILD).worktreeSha(sha).worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .gateKind("module-tests").buildSystem("maven").outcome(Outcome.SUCCEEDED).modules(List.of(core))
                .head(sha1()).dirtyPaths(List.of()).recordedAt(randomInstant()).build();
        var wholeTreeRow = scopedRow.toBuilder().modules(List.of()).build();
        var requiredBoth = baseInput(List.of(scopedRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of(new GateJobs.RequiredModule(core, "maven"),
                        new GateJobs.RequiredModule(runtime, "maven")))).build();
        var requiredCore = baseInput(List.of(scopedRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of(new GateJobs.RequiredModule(core, "maven"))))
                .build();
        var wholeTree = baseInput(List.of(wholeTreeRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of(new GateJobs.RequiredModule(core, "maven"),
                        new GateJobs.RequiredModule(runtime, "maven")))).build();
        var wholeTreeOnly = baseInput(List.of(scopedRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of())).build();
        var wholeTreeForWholeTree = baseInput(List.of(wholeTreeRow), sha)
                .requiredNotations(Set.of("module-tests"))
                .requiredModules(Map.of("module-tests", Set.of())).build();

        assertAll("module scope",
                () -> assertEquals(Status.STALE, FreshnessGate.evaluate(requiredBoth).status(),
                        "a one-module row misses a two-module footprint"),
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(requiredCore).status(),
                        "the same row satisfies its own module's footprint"),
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
                .gateKind(QUALITY_GATE).buildSystem("maven").outcome(Outcome.SUCCEEDED)
                .modules(List.of(name("ma")))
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
    @DisplayName("a newer row of another module changes nothing for a module the whole-tree row covers")
    void newerScopedRowOfAnotherModuleChangesNothing() {
        var sha = sha256();
        var core = name("ma");
        var other = name("mb");
        var wholeTreeRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha, sha1(), List.of());
        var scopedRow = ChangeLedgerRecord.builder()
                .kind(Kind.BUILD).worktreeSha(sha).worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .gateKind(QUALITY_GATE).buildSystem("maven").outcome(Outcome.SUCCEEDED).modules(List.of(core))
                .head(sha1()).dirtyPaths(List.of()).recordedAt(randomInstant()).build();
        var input = baseInput(List.of(wholeTreeRow, scopedRow), sha)
                .requiredModules(Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(core, "maven"),
                        new GateJobs.RequiredModule(other, "maven")))).build();

        var verdict = FreshnessGate.evaluate(input);

        assertAll("per-module latest covering row",
                () -> assertEquals(Status.FRESH, verdict.status(), "the earlier whole-tree row still covers"),
                () -> assertEquals(Basis.WORKTREE_SHA_MATCH, verdict.basis(), "basis is worktree_sha_match"));
    }

    @Test
    @DisplayName("two build systems need two rows: together fresh, each alone missing the other")
    void twoBuildSystemsMakeTheGateFreshTogether() {
        var sha = sha256();
        var mavenModule = name("ma");
        var npmModule = name("mb");
        var mavenRow = buildRow(QUALITY_GATE, "maven", Outcome.SUCCEEDED, sha, sha1(), List.of(),
                List.of(mavenModule));
        var npmRow = buildRow(QUALITY_GATE, "npm", Outcome.SUCCEEDED, sha, sha1(), List.of(),
                List.of(npmModule));
        var required = Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(mavenModule, "maven"),
                new GateJobs.RequiredModule(npmModule, "npm")));
        var both = baseInput(List.of(mavenRow, npmRow), sha).requiredModules(required)
                .buildSystems(Set.of("maven", "npm")).build();
        var mavenOnly = baseInput(List.of(mavenRow), sha).requiredModules(required)
                .buildSystems(Set.of("maven", "npm")).build();
        var npmOnly = baseInput(List.of(npmRow), sha).requiredModules(required)
                .buildSystems(Set.of("maven", "npm")).build();
        var reversed = baseInput(List.of(npmRow, mavenRow), sha).requiredModules(required)
                .buildSystems(Set.of("maven", "npm")).build();

        assertAll("a gate of two build systems",
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(both).status(),
                        "both rows make the gate fresh"),
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(reversed).status(),
                        "order of the rows does not matter"),
                () -> assertEquals(Status.STALE, FreshnessGate.evaluate(mavenOnly).status(),
                        "a maven row alone is stale"),
                () -> assertEquals(List.of(missing(QUALITY_GATE, "npm", npmModule)),
                        FreshnessGate.evaluate(mavenOnly).missingJobs(), "the missing job names npm and its module"),
                () -> assertEquals(List.of(missing(QUALITY_GATE, "maven", mavenModule)),
                        FreshnessGate.evaluate(npmOnly).missingJobs(), "the missing job names maven and its module"));
    }

    @Test
    @DisplayName("two module-scoped rows of one build system cover their two modules together")
    void twoModuleScopedRowsCoverTheirModules() {
        var sha = sha256();
        var first = name("ma");
        var second = name("mb");
        var firstRow = buildRow(QUALITY_GATE, "maven", Outcome.SUCCEEDED, sha, sha1(), List.of(), List.of(first));
        var secondRow = buildRow(QUALITY_GATE, "maven", Outcome.SUCCEEDED, sha, sha1(), List.of(), List.of(second));
        var required = Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(first, "maven"),
                new GateJobs.RequiredModule(second, "maven")));
        var both = baseInput(List.of(firstRow, secondRow), sha).requiredModules(required).build();
        var onlyFirst = baseInput(List.of(firstRow), sha).requiredModules(required).build();

        assertAll("per-module latest row",
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(both).status(),
                        "each module has its own covering row"),
                () -> assertEquals(Status.STALE, FreshnessGate.evaluate(onlyFirst).status(),
                        "the second module has no row"),
                () -> assertEquals(List.of(missing(QUALITY_GATE, "maven", second)),
                        FreshnessGate.evaluate(onlyFirst).missingJobs(),
                        "the missing job names only the uncovered module"));
    }

    @Test
    @DisplayName("a later red row of one module wins for it behind an earlier whole-tree success")
    void laterRedRowOfOneModuleWins() {
        var sha = sha256();
        var first = name("ma");
        var second = name("mb");
        var wholeTree = buildRow(QUALITY_GATE, "maven", Outcome.SUCCEEDED, sha, sha1(), List.of(), List.of());
        var redFirst = buildRow(QUALITY_GATE, "maven", Outcome.FAILED, sha, sha1(), List.of(), List.of(first));
        var required = Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(first, "maven"),
                new GateJobs.RequiredModule(second, "maven")));
        var input = baseInput(List.of(wholeTree, redFirst), sha).requiredModules(required).build();

        var verdict = FreshnessGate.evaluate(input);

        assertAll("the later red row of one module",
                () -> assertEquals(Status.STALE, verdict.status(), "the red row of the module wins"),
                () -> assertEquals(Reason.LAST_BUILD_FAILED, verdict.reason(), "the reason is last_build_failed"));
    }

    @Test
    @DisplayName("a baseline_red proof of one build system makes the other build system's missing job named")
    void baselineProofOfOneBuildSystemNamesTheOtherMissingJob() {
        var sha = sha256();
        var mavenModule = name("ma");
        var npmModule = name("mb");
        var proof = BaselineRedRow.row(BaselineRedRow.RowSpec.builder()
                        .gateKind(QUALITY_GATE).worktreeSha(sha).modules(List.of(mavenModule))
                        .buildSystem("maven").mergeBase(sha1()).baseCommit(sha1())
                        .proofSource(ProofSource.CI_BASE_RESULT).recordedAt(randomInstant()).build(),
                List.of(new Diagnostic(name("s") + "/" + name("c") + ".java", Generators.integers(1, 5000).next(),
                        null, CoreGenerators.lowerCaseWords(2, 6).next(), Category.COMPILATION_ERROR, Severity.ERROR,
                        null)), List.of());
        var required = Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(mavenModule, "maven"),
                new GateJobs.RequiredModule(npmModule, "npm")));
        var input = baseInput(List.of(proof), sha).requiredModules(required)
                .buildSystems(Set.of("maven", "npm")).build();

        var verdict = FreshnessGate.evaluate(input);

        assertAll("the missing job beside a proof",
                () -> assertEquals(Status.STALE, verdict.status(), "the npm module lacks its row"),
                () -> assertEquals(Reason.MISSING_MODULE_BUILD, verdict.reason(), "the reason names missing module"),
                () -> assertEquals(List.of(missing(QUALITY_GATE, "npm", npmModule)), verdict.missingJobs(),
                        "the missing job names npm and its module"));
    }

    private static FreshnessVerdict.MissingJob missing(String gate, String buildSystem, String... modules) {
        return new FreshnessVerdict.MissingJob(gate, new GateJobs.Job(buildSystem, Set.of(modules)));
    }

    @Test
    @DisplayName("a missing_module_build verdict names every missing job with its gate, build system and modules")
    void everyMissingJobIsNamedWithItsGate() {
        var sha = sha256();
        var covered = name("ma");
        var mavenFirst = name("mb");
        var mavenSecond = name("mc");
        var npmModule = name("md");
        var coveredRow = buildRow(QUALITY_GATE, "maven", Outcome.SUCCEEDED, sha, sha1(), List.of(),
                List.of(covered));
        var input = baseInput(List.of(coveredRow), sha).requiredNotations(Set.of(QUALITY_GATE, MODULE_TESTS_CORE))
                .requiredModules(Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(covered, "maven"),
                        new GateJobs.RequiredModule(mavenFirst, "maven"),
                        new GateJobs.RequiredModule(mavenSecond, "maven"),
                        new GateJobs.RequiredModule(npmModule, "npm"))))
                .buildSystems(Set.of("maven", "npm")).build();

        var verdict = FreshnessGate.evaluate(input);

        assertAll("two gates over two build systems",
                () -> assertEquals(Reason.MISSING_MODULE_BUILD, verdict.reason(),
                        "the reason is missing_module_build"),
                () -> assertEquals(List.of(missing(MODULE_TESTS_CORE, "maven"), missing(MODULE_TESTS_CORE, "npm"),
                                missing(QUALITY_GATE, "maven", mavenFirst, mavenSecond),
                                missing(QUALITY_GATE, "npm", npmModule)), verdict.missingJobs(),
                        "each missing job is named with its gate"));
    }

    @Test
    @DisplayName("a later red of the gate makes it stale, a red of a module the plan did not change does not")
    void laterRedOfTheGateAndRedOfAnotherModule() {
        var sha = sha256();
        var mavenModule = name("ma");
        var npmModule = name("mb");
        var changedOther = name("mc");
        var mavenRow = buildRow(QUALITY_GATE, "maven", Outcome.SUCCEEDED, sha, sha1(), List.of(),
                List.of(mavenModule));
        var npmRow = buildRow(QUALITY_GATE, "npm", Outcome.SUCCEEDED, sha, sha1(), List.of(),
                List.of(npmModule));
        var redNpm = buildRow(QUALITY_GATE, "npm", Outcome.FAILED, sha, sha1(), List.of(),
                List.of(npmModule));
        var redOther = buildRow(QUALITY_GATE, "npm", Outcome.FAILED, sha, sha1(), List.of(),
                List.of(changedOther));
        var required = Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(mavenModule, "maven"),
                new GateJobs.RequiredModule(npmModule, "npm")));
        var red = baseInput(List.of(mavenRow, npmRow, redNpm), sha).requiredModules(required)
                .buildSystems(Set.of("maven", "npm")).build();
        var unrelatedRed = baseInput(List.of(mavenRow, npmRow, redOther), sha).requiredModules(required)
                .buildSystems(Set.of("maven", "npm")).build();

        assertAll("later red rows",
                () -> assertEquals(Status.STALE, FreshnessGate.evaluate(red).status(),
                        "a red npm run makes the gate stale"),
                () -> assertEquals(Reason.LAST_BUILD_FAILED, FreshnessGate.evaluate(red).reason(),
                        "the reason is last_build_failed"),
                () -> assertEquals(Status.FRESH, FreshnessGate.evaluate(unrelatedRed).status(),
                        "a red run of an unchanged module changes nothing"));
    }

    @Test
    @DisplayName("a whole-tree requirement over no named build system is not fresh")
    void wholeTreeWithoutBuildSystemsIsNotFresh() {
        var sha = sha256();
        var row = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha, sha1(), List.of());
        var input = baseInput(List.of(row), sha).buildSystems(Set.of()).build();

        var verdict = FreshnessGate.evaluate(input);

        assertAll("no named build system",
                () -> assertEquals(Status.STALE, verdict.status(), "the gate is not fresh"),
                () -> assertEquals(Reason.MISSING_MODULE_BUILD, verdict.reason(),
                        "the reason is missing_module_build"),
                () -> assertEquals(List.of(), verdict.missingJobs(), "without a build system no job is named"));
    }

    @Test
    @DisplayName("pin test: a baseline_red row missing the required footprint reports missing_module_build")
    void baselineRedMissingScopeReportsMissingModuleBuild() {
        var sha = sha256();
        var row = BaselineRedRow.row(BaselineRedRow.RowSpec.builder()
                        .gateKind("verify").worktreeSha(sha).modules(List.of(name("ma")))
                        .buildSystem("maven").mergeBase(sha1())
                        .baseCommit(sha1()).proofSource(ProofSource.CI_BASE_RESULT).recordedAt(randomInstant()).build(),
                List.of(new Diagnostic(name("s") + "/" + name("c") + ".java", Generators.integers(1, 5000).next(), null,
                        CoreGenerators.lowerCaseWords(2, 6).next(), Category.COMPILATION_ERROR, Severity.ERROR,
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
    @DisplayName("A red run after the latest whole-tree row, with the whole tree required")
    class RedAfterTheWholeTreeRow {

        private final String sha = sha256();
        private final String first = name("ma");
        private final String second = name("mb");

        private ChangeLedgerRecord run(Outcome outcome, String tree, String... modules) {
            return buildRow(QUALITY_GATE, "maven", outcome, tree, sha1(), List.of(), List.of(modules));
        }

        private ChangeLedgerRecord proof(String tree, String... modules) {
            return BaselineRedRow.row(BaselineRedRow.RowSpec.builder()
                            .gateKind(QUALITY_GATE).worktreeSha(tree).modules(List.of(modules)).buildSystem("maven")
                            .mergeBase(sha1()).baseCommit(sha1()).proofSource(ProofSource.CI_BASE_RESULT)
                            .recordedAt(randomInstant()).build(),
                    List.of(new Diagnostic(name("s") + "/" + name("c") + ".java",
                            Generators.integers(1, 5000).next(), null, CoreGenerators.lowerCaseWords(2, 6).next(),
                            Category.COMPILATION_ERROR, Severity.ERROR, null)), List.of());
        }

        private FreshnessVerdict verdict(ChangeLedgerRecord... rows) {
            var changed = productionPath();
            return FreshnessGate.evaluate(baseInput(List.of(rows), sha).diffPathsSinceHead(_ -> List.of(changed))
                    .build());
        }

        private void assertLastBuildFailed(FreshnessVerdict verdict) {
            assertAll("the red run ends the older green",
                    () -> assertEquals(Status.STALE, verdict.status(), "the gate should be stale"),
                    () -> assertEquals(Reason.LAST_BUILD_FAILED, verdict.reason(),
                            "the reason should be last_build_failed"));
        }

        private void assertFresh(Basis basis, FreshnessVerdict verdict) {
            assertAll("the whole tree is covered",
                    () -> assertEquals(Status.FRESH, verdict.status(), "the gate should be fresh"),
                    () -> assertEquals(basis, verdict.basis(), "the basis names how it is covered"));
        }

        @Test
        @DisplayName("a red run of one module at the same tree makes the gate stale")
        void redRunOfOneModuleMakesTheGateStale() {
            assertLastBuildFailed(verdict(run(Outcome.SUCCEEDED, sha), run(Outcome.FAILED, sha, first)));
        }

        @Test
        @DisplayName("a red run of another or an unmeasured tree makes the gate stale too")
        void redRunOfAnyTreeMakesTheGateStale() {
            // unavailable is the recorded value of a tree git could not hash
            var unmeasured = run(Outcome.FAILED, sha, first).toBuilder().worktreeSha("unavailable")
                    .worktreeShaFailure(commandFailure()).build();

            assertLastBuildFailed(verdict(run(Outcome.SUCCEEDED, sha), run(Outcome.FAILED, sha256(), first)));
            assertLastBuildFailed(verdict(run(Outcome.SUCCEEDED, sha), unmeasured));
        }

        @Test
        @DisplayName("a later green run or proof that covers the red modules makes the gate fresh again")
        void laterCoveringRowMakesTheGateFreshAgain() {
            var green = run(Outcome.SUCCEEDED, sha);
            var red = run(Outcome.FAILED, sha, first);

            assertFresh(Basis.WORKTREE_SHA_MATCH, verdict(green, red, run(Outcome.SUCCEEDED, sha, first)));
            assertFresh(Basis.WORKTREE_SHA_MATCH, verdict(green, red, run(Outcome.SUCCEEDED, sha, first, second)));
            assertFresh(Basis.WORKTREE_SHA_MATCH, verdict(green, red, run(Outcome.SUCCEEDED, sha)));
            assertFresh(Basis.BASELINE_RED, verdict(green, red, proof(sha, first)));
        }

        @Test
        @DisplayName("a later green run that misses a red module leaves the gate stale")
        void laterRowOfOtherModulesLeavesTheGateStale() {
            var green = run(Outcome.SUCCEEDED, sha);

            assertLastBuildFailed(verdict(green, run(Outcome.FAILED, sha, first),
                    run(Outcome.SUCCEEDED, sha, second)));
            assertLastBuildFailed(verdict(green, run(Outcome.FAILED, sha, first, second),
                    run(Outcome.SUCCEEDED, sha, first)));
            assertLastBuildFailed(verdict(green, run(Outcome.FAILED, sha, first),
                    run(Outcome.SUCCEEDED, sha, first), run(Outcome.FAILED, sha, first)));
        }

        @Test
        @DisplayName("the later green run of the red module is compared with the live tree by itself")
        void laterGreenRunIsComparedWithTheLiveTree() {
            var verdict = verdict(run(Outcome.SUCCEEDED, sha), run(Outcome.FAILED, sha, first),
                    run(Outcome.SUCCEEDED, sha256(), first));

            assertEquals(Reason.TREE_MODIFIED_SINCE_BUILD, verdict.reason(),
                    "the green run of another tree covers nothing");
        }

        @Test
        @DisplayName("a later green run of one module, and a red run of another gate or build system, change nothing")
        void laterGreenRunAndForeignRedChangeNothing() {
            var green = run(Outcome.SUCCEEDED, sha);
            var otherGate = buildRow("verify", "maven", Outcome.FAILED, sha, sha1(), List.of(), List.of(first));
            var otherSystem = buildRow(QUALITY_GATE, "npm", Outcome.FAILED, sha, sha1(), List.of(), List.of(first));

            assertFresh(Basis.WORKTREE_SHA_MATCH, verdict(green, run(Outcome.SUCCEEDED, sha256(), first)));
            assertFresh(Basis.WORKTREE_SHA_MATCH, verdict(green, otherGate, otherSystem));
            assertFresh(Basis.WORKTREE_SHA_MATCH, verdict(run(Outcome.FAILED, sha, first), green));
        }

        @Test
        @DisplayName("a proof of the whole tree ends with a later red run of one module")
        void laterRedRunEndsTheProofOfTheWholeTree() {
            assertFresh(Basis.BASELINE_RED, verdict(proof(sha)));
            assertLastBuildFailed(verdict(proof(sha), run(Outcome.FAILED, sha, first)));
            assertFresh(Basis.BASELINE_RED, verdict(proof(sha), run(Outcome.FAILED, sha, first),
                    run(Outcome.SUCCEEDED, sha, first)));
        }

        @Test
        @DisplayName("a run that was to be red is no red run of the gate")
        void expectedRedRunIsNoRedRun() {
            var expected = run(Outcome.FAILED, sha, first).toBuilder().expect(ChangeLedgerRecord.Expect.RED).build();

            assertFresh(Basis.WORKTREE_SHA_MATCH, verdict(run(Outcome.SUCCEEDED, sha), expected));
        }
    }

    @Test
    @DisplayName("a green row of one module beside a proof of the other makes the gate fresh as baseline_red")
    void greenRowBesideAProofIsBaselineRed() {
        var sha = sha256();
        var green = name("ma");
        var proven = name("mb");
        var greenRow = buildRow(QUALITY_GATE, "maven", Outcome.SUCCEEDED, sha, sha1(), List.of(), List.of(green));
        var proof = BaselineRedRow.row(BaselineRedRow.RowSpec.builder()
                        .gateKind(QUALITY_GATE).worktreeSha(sha).modules(List.of(proven)).buildSystem("maven")
                        .mergeBase(sha1()).baseCommit(sha1()).proofSource(ProofSource.CI_BASE_RESULT)
                        .recordedAt(randomInstant()).build(),
                List.of(new Diagnostic(name("s") + "/" + name("c") + ".java", Generators.integers(1, 5000).next(),
                        null, CoreGenerators.lowerCaseWords(2, 6).next(), Category.COMPILATION_ERROR, Severity.ERROR,
                        null)), List.of());
        var required = Map.of(QUALITY_GATE, Set.of(new GateJobs.RequiredModule(green, "maven"),
                new GateJobs.RequiredModule(proven, "maven")));

        var verdict = FreshnessGate.evaluate(baseInput(List.of(greenRow, proof), sha).requiredModules(required)
                .build());

        assertAll("a green row beside a proof",
                () -> assertEquals(Status.FRESH, verdict.status(), "both modules are covered"),
                () -> assertEquals(Basis.BASELINE_RED, verdict.basis(), "one proof makes the basis baseline_red"),
                () -> assertEquals(FreshnessVerdict.AssuranceVerdict.DEGRADED, verdict.assuranceVerdict(),
                        "the gate passes as degraded"));
    }

    @Nested
    @DisplayName("Stale and undecidable verdicts")
    class StaleAndUndecidable {

        @Test
        @DisplayName("non-neutral committed diff since build makes gate stale naming paths")
        void nonNeutralDiffMakesGateStale() {
            var buildHead = sha1();
            var prodPath = productionPath();
            var neutralPath = "doc/" + name("g") + ".adoc";
            var buildRow = buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), buildHead, List.of());
            var input = baseInput(List.of(buildRow), sha256())
                    .diffPathsSinceHead(_ -> List.of(neutralPath, prodPath))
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
            var dirtyProd = productionPath();
            var unclaimedPath = name("u") + "/" + name("s") + ".sh";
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
            var changed = productionPath();
            var input = baseInput(List.of(olderSucceeded, latestFailed), sha256())
                    .diffPathsSinceHead(_ -> List.of(changed))
                    .build();

            var verdict = FreshnessGate.evaluate(input);

            assertAll("last_build_failed never masked as tree_modified_since_build",
                    () -> assertEquals(Status.STALE, verdict.status(), "status should be stale"),
                    () -> assertEquals(Reason.LAST_BUILD_FAILED, verdict.reason(),
                            "reason should be last_build_failed"),
                    () -> assertTrue(verdict.modifyingPaths().isEmpty(), "no modifying path for last_build_failed"));
        }

        private static ChangeLedgerRecord succeededQuality() {
            return buildRow(QUALITY_GATE, Outcome.SUCCEEDED, sha256(), sha1(), List.of());
        }

        private static ChangeLedgerRecord redExpectedRow() {
            return ChangeLedgerRecord.builder()
                    .kind(Kind.BUILD)
                    .worktreeSha(sha256())
                    .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                    .gateKind(QUALITY_GATE)
                    .buildSystem("maven")
                    .outcome(Outcome.SUCCEEDED)
                    .expect(ChangeLedgerRecord.Expect.RED)
                    .head(sha1())
                    .recordedAt(randomInstant())
                    .build();
        }

        private static ChangeLedgerRecord unavailableRow() {
            return ChangeLedgerRecord.builder()
                    .kind(Kind.BUILD)
                    .worktreeSha("unavailable")
                    .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                    .worktreeShaFailure(commandFailure())
                    .gateKind(QUALITY_GATE)
                    .buildSystem("maven")
                    .outcome(Outcome.SUCCEEDED)
                    .head(sha1())
                    .recordedAt(randomInstant())
                    .build();
        }

        private static Supplier<FreshnessGate.Input> input(Supplier<FreshnessGate.Input> supplier) {
            return supplier;
        }

        // Contract: the cause and the reason of each case, and e2e as a notation no gate registers. The test asks the
        // supplier for the input, so every digest and instant is drawn after the seed of the test is set.
        static Stream<Arguments> staleAndUndecidableReasonCases() {
            return Stream.of(
                    Arguments.of("ledger_unreadable",
                            input(() -> baseInput(List.of(), sha256()).ledgerReadable(false).build()),
                            Status.STALE, Reason.LEDGER_UNREADABLE),
                    Arguments.of("unrecognized_build_notation",
                            input(() -> baseInput(List.of(
                                    buildRow("e2e", Outcome.SUCCEEDED, sha256(), sha1(), List.of())), sha256())
                                    .build()),
                            Status.STALE, Reason.UNRECOGNIZED_BUILD_NOTATION),
                    Arguments.of("no_successful_build (red-expected row)",
                            input(() -> baseInput(List.of(redExpectedRow()), sha256()).build()),
                            Status.STALE, Reason.NO_SUCCESSFUL_BUILD),
                    Arguments.of("missing_module_build",
                            input(() -> baseInput(List.of(succeededQuality()), sha256())
                                    .requiredNotations(Set.of(QUALITY_GATE, MODULE_TESTS_CORE))
                                    .build()),
                            Status.STALE, Reason.MISSING_MODULE_BUILD),
                    Arguments.of("worktree_sha_unavailable (live)",
                            input(() -> baseInput(List.of(succeededQuality()), "unavailable").build()),
                            Status.UNDECIDABLE, Reason.WORKTREE_SHA_UNAVAILABLE),
                    Arguments.of("worktree_sha_unavailable (row)",
                            input(() -> baseInput(List.of(unavailableRow()), sha256()).build()),
                            Status.UNDECIDABLE, Reason.WORKTREE_SHA_UNAVAILABLE));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("staleAndUndecidableReasonCases")
        @DisplayName("every non-delta stale reason and undecidable reason has its own cause")
        void eachStaleAndUndecidableReasonKeepsItsOwnCause(String caseName, Supplier<FreshnessGate.Input> input,
                Status expectedStatus, Reason expectedReason) {
            var verdict = FreshnessGate.evaluate(input.get());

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
            var dirtyProd = productionPath();
            var dirtyDoc = "doc/" + name("n") + ".adoc";
            var testPath = name("m") + "/src/test/java/" + name("p") + "/" + name("c") + ".java";
            var prodPath = productionPath();
            var testDiff = "@@ -1,2 +1,3 @@\n+" + CoreGenerators.lowerCaseWords(4, 12).next() + ";\n";
            var prodDiff = "@@ -1 +1 @@\n+" + CoreGenerators.lowerCaseWords(4, 12).next() + "\n";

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
