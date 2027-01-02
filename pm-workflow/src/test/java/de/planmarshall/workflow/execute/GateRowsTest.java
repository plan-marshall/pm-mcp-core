/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.FreshnessGate;
import de.planmarshall.core.build.FreshnessVerdict.Basis;
import de.planmarshall.core.build.FreshnessVerdict.Status;
import de.planmarshall.core.build.GateJobs.RequiredModule;
import de.planmarshall.core.discovery.BuildMap;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline;
import de.planmarshall.core.store.ChangeLedgerRecord.Expect;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;

/**
 * The rule by which the workflow reads the rows of a gate: for each required module the latest row of that gate and
 * build system that covers it, so two rows of one gate at one tree cover the two parts of the footprint together and
 * each alone does not.
 */
@EnableGeneratorController
@DisplayName("Gate rows")
class GateRowsTest {

    private static final String GATE = "quality-gate";
    private static final Instant AT = Instant.parse("2027-01-01T10:00:00Z");

    private static ChangeLedgerRecord row(String buildSystem, Outcome outcome, List<String> modules, String sha) {
        return ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(sha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(GATE)
                .buildSystem(buildSystem).outcome(outcome).modules(modules).recordedAt(AT).build();
    }

    private static ChangeLedgerRecord proof(String buildSystem, List<String> modules, String sha) {
        return ChangeLedgerRecord.builder().kind(Kind.BASELINE_RED).worktreeSha(sha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(GATE)
                .buildSystem(buildSystem).outcome(Outcome.FAILED).modules(modules)
                .baseline(Baseline.builder().gateKind(GATE).mergeBase(ExecuteTestData.commit())
                        .baseCommit(ExecuteTestData.commit())
                        .proofSource(Baseline.ProofSource.CI_BASE_RESULT).diagnosticsDigest(sha)
                        .fingerprints(List.of(sha)).build())
                .recordedAt(AT).build();
    }

    private static List<ChangeLedgerRecord> deciding(Optional<List<FreshnessGate.CoveringRows>> found) {
        return found.stream().flatMap(List::stream).flatMap(part -> part.all().stream()).distinct().toList();
    }

    @Test
    @DisplayName("two rows of one gate cover a footprint of two build systems together and each alone does not")
    void twoRowsCoverTheTwoBuildSystemsTogether() {
        var sha = ExecuteTestData.worktreeSha();
        var mavenModule = ExecuteTestData.text();
        var npmModule = ExecuteTestData.text();
        var required = List.of(new RequiredModule(mavenModule, "maven"), new RequiredModule(npmModule, "npm"));
        var mavenRow = row("maven", Outcome.SUCCEEDED, List.of(mavenModule), sha);
        var npmRow = row("npm", Outcome.SUCCEEDED, List.of(npmModule), sha);
        var systems = Set.of("maven", "npm");

        assertAll("the two parts of the gate",
                () -> assertEquals(Set.of(mavenRow, npmRow),
                        Set.copyOf(deciding(GateRows.latestRows(List.of(mavenRow, npmRow), GATE, sha, required,
                                systems))), "both rows together are returned"),
                () -> assertFalse(GateRows.latestRows(List.of(mavenRow), GATE, sha, required, systems)
                        .isPresent(), "the maven row alone does not cover the npm module"),
                () -> assertFalse(GateRows.latestRows(List.of(npmRow), GATE, sha, required, systems)
                        .isPresent(), "the npm row alone does not cover the maven module"));
    }

    @Test
    @DisplayName("a later row of another module or build system changes nothing for a required module")
    void latestCoveringRowIgnoresOtherModulesAndBuildSystems() {
        var sha = ExecuteTestData.worktreeSha();
        var mavenModule = ExecuteTestData.text();
        var otherModule = ExecuteTestData.text();
        var mavenRow = row("maven", Outcome.SUCCEEDED, List.of(mavenModule), sha);
        var newerOther = row("maven", Outcome.FAILED, List.of(otherModule), sha);
        var npmRow = row("npm", Outcome.FAILED, List.of(mavenModule), sha);

        var found = deciding(GateRows.latestRows(List.of(mavenRow, newerOther, npmRow), GATE, sha,
                List.of(new RequiredModule(mavenModule, "maven")), Set.of("maven")));

        assertAll("the latest covering row",
                () -> assertEquals(1, found.size(), "one covering row is found"),
                () -> assertEquals(Outcome.SUCCEEDED, found.getFirst().outcome(),
                        "the red row of another module changes nothing"),
                () -> assertEquals("maven", found.getFirst().buildSystem(),
                        "the row of another build system changes nothing"));
    }

    @Test
    @DisplayName("the baseline-red fallback needs every required module's latest row to be a proof")
    void baselineRedProofNeedsBothRows() {
        var sha = ExecuteTestData.worktreeSha();
        var mavenModule = ExecuteTestData.text();
        var otherModule = ExecuteTestData.text();
        var mavenProof = proof("maven", List.of(mavenModule), sha);
        var mavenBuild = row("maven", Outcome.FAILED, List.of(mavenModule), sha);

        assertAll("the recorded proof",
                () -> assertTrue(GateRows.allBaselineRed(List.of(mavenProof), GATE, sha,
                                List.of(mavenModule), "maven"),
                        "the proof of the build system passes"),
                () -> assertFalse(GateRows.allBaselineRed(List.of(mavenProof, mavenBuild), GATE, sha,
                                List.of(mavenModule), "maven"),
                        "a later build row of the same module ends the proof"),
                () -> assertFalse(GateRows.allBaselineRed(List.of(mavenProof), GATE, sha,
                                List.of(mavenModule, otherModule), "maven"),
                        "a module without a covering row is not proven"));
    }

    private static final String TREE = ExecuteTestData.worktreeSha();
    private static final String FIRST = "a" + ExecuteTestData.text();
    private static final String SECOND = "b" + ExecuteTestData.text();

    /** What both readers say of a table of rows: covered by green runs, covered with a proof among them, or not. */
    private enum Answer {
        GREEN, PROVEN, NOT_COVERED
    }

    private static ChangeLedgerRecord green(String tree, String... modules) {
        return row("maven", Outcome.SUCCEEDED, List.of(modules), tree);
    }

    private static ChangeLedgerRecord red(String tree, String... modules) {
        return row("maven", Outcome.FAILED, List.of(modules), tree);
    }

    private static ChangeLedgerRecord proven(String tree, String... modules) {
        return proof("maven", List.of(modules), tree);
    }

    /** The tables whose every part has a proof; where a green row stands beside a proof, a step is not excused. */
    private static final Set<String> EVERY_PART_PROVEN = Set.of("a proven whole tree",
            "a proven whole tree, then a run that was to be red", "two proven modules");

    static Stream<Arguments> tablesOfRows() {
        var other = ExecuteTestData.worktreeSha();
        var whole = List.<String>of();
        var both = List.of(FIRST, SECOND);
        return Stream.of(
                Arguments.of("no row", whole, List.of(), Answer.NOT_COVERED),
                Arguments.of("a green whole tree", whole, List.of(green(TREE)), Answer.GREEN),
                Arguments.of("a green whole tree, then a red module", whole,
                        List.of(green(TREE), red(TREE, FIRST)), Answer.NOT_COVERED),
                Arguments.of("a green whole tree, then a red module of another tree", whole,
                        List.of(green(TREE), red(other, FIRST)), Answer.NOT_COVERED),
                Arguments.of("a green whole tree, a red module, then the module green", whole,
                        List.of(green(TREE), red(TREE, FIRST), green(TREE, FIRST)), Answer.GREEN),
                Arguments.of("a green whole tree, a red module, then the module proven", whole,
                        List.of(green(TREE), red(TREE, FIRST), proven(TREE, FIRST)), Answer.PROVEN),
                Arguments.of("a green whole tree, a red module, then another module green", whole,
                        List.of(green(TREE), red(TREE, FIRST), green(TREE, SECOND)), Answer.NOT_COVERED),
                Arguments.of("a green whole tree, two red modules, then one of them green", whole,
                        List.of(green(TREE), red(TREE, FIRST, SECOND), green(TREE, FIRST)), Answer.NOT_COVERED),
                Arguments.of("a green whole tree, a red module, then the module green at another tree", whole,
                        List.of(green(TREE), red(TREE, FIRST), green(other, FIRST)), Answer.NOT_COVERED),
                Arguments.of("a green whole tree, then a green module of another tree", whole,
                        List.of(green(TREE), green(other, FIRST)), Answer.GREEN),
                Arguments.of("a green module alone", whole, List.of(green(TREE, FIRST)), Answer.NOT_COVERED),
                Arguments.of("a proven whole tree", whole, List.of(proven(TREE)), Answer.PROVEN),
                Arguments.of("a proven whole tree, then a red module", whole,
                        List.of(proven(TREE), red(TREE, FIRST)), Answer.NOT_COVERED),
                Arguments.of("a proven whole tree, then a red one of another tree", whole,
                        List.of(proven(TREE), red(other)), Answer.NOT_COVERED),
                Arguments.of("a proven whole tree, then a red one of an unmeasured tree", whole,
                        List.of(proven(TREE), ExecuteTestData.unmeasured(red(TREE))), Answer.NOT_COVERED),
                Arguments.of("a proven whole tree, then a run that was to be red", whole,
                        List.of(proven(TREE), red(TREE).toBuilder().expect(Expect.RED).build()), Answer.PROVEN),
                Arguments.of("two green modules", both, List.of(green(TREE, FIRST), green(TREE, SECOND)),
                        Answer.GREEN),
                Arguments.of("two proven modules", both, List.of(proven(TREE, FIRST), proven(TREE, SECOND)),
                        Answer.PROVEN),
                Arguments.of("a green module beside a proven one", both,
                        List.of(green(TREE, FIRST), proven(TREE, SECOND)), Answer.PROVEN),
                Arguments.of("a green whole tree, then one required module red", both,
                        List.of(green(TREE), red(TREE, SECOND)), Answer.NOT_COVERED),
                Arguments.of("a proven module, then a red run of it at another tree", List.of(FIRST),
                        List.of(proven(TREE, FIRST), red(other, FIRST)), Answer.NOT_COVERED),
                Arguments.of("a green module, then a red run of one that is not required", List.of(FIRST),
                        List.of(green(TREE, FIRST), red(TREE, SECOND)), Answer.GREEN));
    }

    @ParameterizedTest(name = "{0} is {3}")
    @MethodSource("tablesOfRows")
    @DisplayName("the gate and the workflow give one answer to one table of rows")
    void bothReadersAgree(String name, List<String> modules, List<ChangeLedgerRecord> rows, Answer expected) {
        var required = modules.stream().map(module -> new RequiredModule(module, "maven")).toList();

        assertAll(name,
                () -> assertEquals(expected, answerOfTheGate(rows, required), "the gate gives the named answer"),
                () -> assertEquals(expected, answerOfTheWorkflow(rows, required),
                        "the workflow gives the named answer"),
                () -> assertEquals(EVERY_PART_PROVEN.contains(name),
                        GateRows.allBaselineRed(rows, GATE, TREE, modules, "maven"),
                        "a step is excused where every part has a proof"));
    }

    private static Answer answerOfTheGate(List<ChangeLedgerRecord> rows, List<RequiredModule> required) {
        // no route of the empty build map claims the changed path, so a row of another tree covers nothing
        var verdict = FreshnessGate.evaluate(FreshnessGate.Input.builder().ledgerReadable(true).ledgerRows(rows)
                .registeredNotations(Set.of(GATE)).requiredNotations(Set.of(GATE))
                .requiredModules(Map.of(GATE, Set.copyOf(required))).buildSystems(Set.of("maven"))
                .buildNotNecessary(false).liveWorktreeSha(TREE)
                .routePrecedence(new RoutePrecedence(new BuildMap(Map.of())))
                .diffPathsSinceHead(_ -> List.of(ExecuteTestData.path())).dirtyPathsNow(List.of()).build());
        if (verdict.status() != Status.FRESH) {
            return Answer.NOT_COVERED;
        }
        return verdict.basis() == Basis.BASELINE_RED ? Answer.PROVEN : Answer.GREEN;
    }

    private static Answer answerOfTheWorkflow(List<ChangeLedgerRecord> rows, List<RequiredModule> required) {
        var found = deciding(GateRows.latestRows(rows, GATE, TREE, required, Set.of("maven")));
        if (found.isEmpty() || found.stream()
                .anyMatch(row -> row.kind() == Kind.BUILD && row.outcome() != Outcome.SUCCEEDED)) {
            return Answer.NOT_COVERED;
        }
        return found.stream().anyMatch(row -> row.kind() == Kind.BASELINE_RED) ? Answer.PROVEN : Answer.GREEN;
    }

    @Test
    @DisplayName("a proof of the whole tree holds until a later red run and again once its modules are green")
    void proofOfTheWholeTreeHoldsUntilARedRun() {
        var proof = proven(TREE);
        var redModule = red(TREE, FIRST);

        assertAll("the proof of the whole tree",
                () -> assertTrue(wholeTreeIsProven(proof), "the proof alone covers the whole tree"),
                () -> assertFalse(wholeTreeIsProven(proof, redModule), "a later red module ends the proof"),
                () -> assertTrue(wholeTreeIsProven(proof, redModule, green(TREE, FIRST)),
                        "the module green again leaves the proof"),
                () -> assertFalse(wholeTreeIsProven(green(TREE), redModule, proven(TREE, FIRST)),
                        "a proof of one module is none of the whole tree"));
    }

    private static boolean wholeTreeIsProven(ChangeLedgerRecord... rows) {
        return GateRows.allBaselineRed(List.of(rows), GATE, TREE, List.of(), "maven");
    }
}
