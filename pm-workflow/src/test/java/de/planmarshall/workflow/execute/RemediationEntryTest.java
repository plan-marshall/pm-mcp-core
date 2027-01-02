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

import static de.planmarshall.workflow.engine.ReplanFixtures.AT;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.LocaliseSweep.Culprit;
import de.planmarshall.workflow.execute.LocaliseSweep.Fact;
import de.planmarshall.workflow.execute.VerifySweepVerdict.Exit;
import de.planmarshall.workflow.execute.VerifySweepVerdict.Verdict;
import de.planmarshall.workflow.verify.RemediationOutcome;

/**
 * The entries of {@code execute.remediate-build} from the sweep ({@link RemediationEntry}) over a real status store,
 * and the routes of its outcomes ({@link RemediateBuildExit}).
 */
@EnableGeneratorController
@DisplayName("Entry of a build remediation")
class RemediationEntryTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
    }

    private static Verdict verdict(Exit exit) {
        return Verdict.builder().exit(exit).assuranceVerdict(VerifySweepVerdict.FULL).charged(List.of())
                .baselineRed(List.of()).build();
    }

    @ParameterizedTest(name = "a sweep that ends {0}")
    @EnumSource(Exit.class)
    @DisplayName("a sweep that ends red or cancelled writes the cause sweep, every other exit writes none")
    void sweepWritesItsCause(Exit exit) {
        plan.committed(transaction -> {
            RemediationEntry.sweepEnded(plan.scope(), transaction, verdict(exit));
            return null;
        });

        var entered = exit == Exit.RED || exit == Exit.CANCELLED;
        assertEquals(entered ? RemediationCause.SWEEP : null, plan.status().remediationCause(),
                "Only red and cancelled enter with sweep");
    }

    @ParameterizedTest(name = "a localisation that ends {0}")
    @EnumSource(Fact.class)
    @DisplayName("every fate of the localisation writes the cause sweep and keeps its fact")
    void localisationWritesItsCause(Fact fact) {
        var culprit = Culprit.builder().fact(fact).commit(fact == Fact.FOUND ? ExecuteTestData.commit() : null)
                .fingerprints(List.of()).skipped(List.of())
                .reason(fact == Fact.INDETERMINATE ? LocaliseSweep.CAP_SPENT : null).build();

        var recorded = plan.committed(
                transaction -> RemediationEntry.localised(plan.scope(), transaction, culprit));

        assertAll("The localised sweep",
                () -> assertEquals(fact, recorded, "The fact of the localisation is kept"),
                () -> assertEquals(RemediationCause.SWEEP, plan.status().remediationCause(),
                        "Every fate enters with the cause sweep"));
    }

    @Test
    @DisplayName("a localisation without a verdict is recorded indeterminate and enters with the cause sweep")
    void localisationWithoutAVerdict() {
        var recorded = plan.committed(
                transaction -> RemediationEntry.localised(plan.scope(), transaction, null));

        assertAll("The localisation without a verdict",
                () -> assertEquals(Fact.INDETERMINATE, recorded, "The missing verdict is indeterminate"),
                () -> assertEquals(RemediationCause.SWEEP, plan.status().remediationCause(),
                        "The cause sweep is written"));
    }

    @Test
    @DisplayName("an entry whose transaction is not committed leaves the status without a cause")
    void uncommittedEntryWritesNothing() {
        RemediationEntry.localised(plan.scope(), plan.open(AT), null);

        assertNull(plan.status().remediationCause(), "The stopped entry leaves no cause");
    }

    @ParameterizedTest(name = "{0} continues at {1}")
    // the outcomes, targets and the trigger are the row execute.remediate-build of the state catalogue
    @CsvSource({"resolved, execute.route-build-cause,", "fix_requested, execute.allocate-remediation,",
            "exhausted, execute.replan, ceiling", "stepped_out, hand_back,"})
    @DisplayName("each outcome of execute.remediate-build continues where its row says")
    void outcomeContinuesAtItsTarget(String outcome, String target, String trigger) {
        var exit = RemediateBuildExit.of(outcome).orElseThrow();

        assertAll("The routed outcome",
                () -> assertEquals(target, exit.target(), "The target is the one of the row"),
                () -> assertEquals(Optional.ofNullable(trigger), exit.trigger(),
                        "Only a spent budget hands on a trigger"));
    }

    @Test
    @DisplayName("the outcome waived, which the build class does not admit, has no route")
    void waivedHasNoRoute() {
        assertEquals(Optional.empty(), RemediateBuildExit.of(RemediationOutcome.WAIVED.wireName()),
                "An outcome outside the row has no route");
    }

    @Test
    @DisplayName("a re-run that fails through the failures of the base alone resolves the remediation")
    void provenRedResolves() {
        var tree = ExecuteTestData.worktreeSha();
        // module-tests is a gate kind of the build notation
        var rerun = DeliverableBuildFate.Input.builder().deliverableId("D1").jobOutcome(Outcome.FAILED)
                .jobId(ExecuteTestData.buildJobId()).gateKind("module-tests").buildSystem("maven")
                .worktreeSha(tree).at(AT).build();
        var proof = ExecuteTestData.baselineRow("module-tests", tree, AT);
        plan.committed(transaction -> {
            new ChangeLedger(plan.scope()).append(transaction, proof);
            return null;
        });

        var fate = plan.committed(transaction -> DeliverableBuildFate.settle(plan.scope(), transaction, rerun));

        assertTrue(DeliverableBuildFate.resolves(fate), "A red the base has already is resolved");
    }

    @ParameterizedTest(name = "a passed re-run whose scope ended {0} resolves: {1}")
    // indeterminate is the end of a build scope that leaves a changed path unclaimed
    @CsvSource({"indeterminate, false", "refused, false", ", true"})
    @DisplayName("a passed re-run resolves the remediation only when its scope leaves no path unclaimed")
    void passedRerunBesideAnUnclaimedPath(String scopeEndState, boolean resolves) {
        var rerun = DeliverableBuildFate.Input.builder().deliverableId("D1").jobOutcome(Outcome.SUCCEEDED)
                .jobId(ExecuteTestData.buildJobId()).scopeEndState(scopeEndState)
                .worktreeSha(ExecuteTestData.worktreeSha()).at(AT).build();

        var fate = plan.committed(transaction -> DeliverableBuildFate.settle(plan.scope(), transaction, rerun));

        assertEquals(resolves, DeliverableBuildFate.resolves(fate), "The scope of the re-run decides with it");
    }
}
