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
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.GateJobs.RequiredModule;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;

/**
 * The rule by which the workflow reads the rows of a gate: for each required module the latest row of that gate and
 * build system that covers it, so two rows of one gate at one tree cover the two parts of the footprint together and
 * each alone does not.
 */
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
                        Set.copyOf(GateRows.latestRows(List.of(mavenRow, npmRow), GATE, sha, required, systems)
                                .orElseThrow()), "both rows together are returned"),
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

        var found = GateRows.latestRows(List.of(mavenRow, newerOther, npmRow), GATE, sha,
                List.of(new RequiredModule(mavenModule, "maven")), Set.of("maven"));

        assertAll("the latest covering row",
                () -> assertTrue(found.isPresent(), "the maven row covers its module"),
                () -> assertEquals(1, found.orElseThrow().size(), "one covering row is found"),
                () -> assertEquals(Outcome.SUCCEEDED, found.orElseThrow().getFirst().outcome(),
                        "the red row of another module changes nothing"),
                () -> assertEquals("maven", found.orElseThrow().getFirst().buildSystem(),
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
}
