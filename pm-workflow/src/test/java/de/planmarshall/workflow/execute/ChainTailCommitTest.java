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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.ChainTailCommit.CommitCall;
import de.planmarshall.workflow.execute.ChainTailCommit.Decision;
import de.planmarshall.workflow.execute.ChainTailCommit.Exit;
import de.planmarshall.workflow.execute.ChainTailCommit.Input;
import de.planmarshall.workflow.execute.ChainTailCommit.MessageMode;

/**
 * The commit decision at the end of a task chain ({@link ChainTailCommit}) over handed-in results of
 * {@code git.commit_and_push}: no port and no repository, the result is a value.
 */
@EnableGeneratorController
@DisplayName("Chain-tail commit decision")
class ChainTailCommitTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private String deliverable;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        deliverable = "D" + Generators.integers(1, 9).next();
    }

    private Input.InputBuilder input(MessageMode mode, CommitCall call) {
        return Input.builder().deliverableId(deliverable).mode(mode).call(call)
                .changedPaths(List.of(ExecuteTestData.path())).ledger(List.of())
                .worktreeSha(ExecuteTestData.worktreeSha()).at(AT);
    }

    private List<ChangeLedgerRecord> recorded(Decision decision) {
        plan.committed(transaction -> {
            ChainTailCommit.writeRows(new ChangeLedger(plan.scope()), transaction, decision);
            return null;
        });
        return ExecuteTestData.rows(new ChangeLedger(plan.scope()));
    }

    @Test
    @DisplayName("a chain with a change commits once and writes one change and one commit row")
    void changeWritesItsTwoRows() {
        var commit = ExecuteTestData.commit();
        var given = input(MessageMode.AUTO_DELIVERABLE, new CommitCall.Done(commit, false, false, false)).build();

        var decision = ChainTailCommit.decide(given);
        var rows = recorded(decision);

        assertAll("The committed chain",
                () -> assertEquals(Exit.DONE, decision.exit(), "The state should end done"),
                () -> assertEquals(commit, decision.commit(), "The decision names the commit"),
                () -> assertFalse(decision.clean(), "A committed chain is not clean"),
                () -> assertEquals(List.of(Kind.CHANGE, Kind.COMMIT), rows.stream().map(ChangeLedgerRecord::kind)
                        .toList(), "One change row and one commit row are written"),
                () -> assertEquals(List.of(commit, commit), rows.stream().map(ChangeLedgerRecord::commitSha)
                        .toList(), "Both rows carry the commit"),
                () -> assertEquals(List.of(given.changedPaths(), given.changedPaths()), rows.stream()
                        .map(ChangeLedgerRecord::changedPaths).toList(), "Both rows carry the changed paths"),
                () -> assertEquals(List.of(ChangeOrigin.PLAN_CHANGE, ChangeOrigin.PLAN_CHANGE), rows.stream()
                        .map(ChangeLedgerRecord::changeOrigin).toList(), "Both rows are a plan change"),
                () -> assertEquals(List.of(given.worktreeSha(), given.worktreeSha()), rows.stream()
                        .map(ChangeLedgerRecord::worktreeSha).toList(), "Both rows carry the pre-commit hash"),
                () -> assertEquals(deliverable, rows.getLast().deliverableId(),
                        "The commit row names the deliverable"));
    }

    @Test
    @DisplayName("a chain that changed nothing leaves the tree clean, with no commit and no row")
    void noChangeWritesNoRow() {
        var given = input(MessageMode.AUTO_DELIVERABLE, new CommitCall.Done(null, false, true, false))
                .changedPaths(List.of()).build();

        var decision = ChainTailCommit.decide(given);
        var rows = recorded(decision);

        assertAll("The unchanged chain",
                () -> assertEquals(Exit.DONE, decision.exit(), "The state should end done"),
                () -> assertNull(decision.commit(), "No commit should be named"),
                () -> assertTrue(decision.clean(), "The tree should be clean"),
                () -> assertTrue(rows.isEmpty(), "No ledger row is written"));
    }

    @Test
    @DisplayName("the interactive mode of execute.remediation-commit takes the same decision with a handed-in message")
    void interactiveModeTakesTheSameDecision() {
        var commit = ExecuteTestData.commit();
        var message = "fix: " + ExecuteTestData.text();
        var call = new CommitCall.Done(commit, false, false, false);
        var interactive = input(MessageMode.INTERACTIVE, call).message(message).build();
        var automatic = interactive.toBuilder().mode(MessageMode.AUTO_DELIVERABLE).message(null).build();

        var decision = ChainTailCommit.decide(interactive);

        assertAll("The interactive commit",
                () -> assertEquals(ChainTailCommit.decide(automatic), decision,
                        "Both modes take the same decision"),
                () -> assertEquals(2, decision.rows().size(), "The commit writes its two rows"),
                // message_mode, push_mode and message are the link arguments of git.commit_and_push
                () -> assertEquals(Map.of("message_mode", "interactive", "push_mode", "never", "message", message),
                        ChainTailCommit.callArguments(MessageMode.INTERACTIVE, message),
                        "The call carries the handed-in message"),
                () -> assertEquals(Map.of("message_mode", "auto_deliverable", "push_mode", "never"),
                        ChainTailCommit.callArguments(MessageMode.AUTO_DELIVERABLE, null),
                        "The chain tail resolves its own message"));
    }

    @Test
    @DisplayName("a message is required in the interactive mode and refused in auto_deliverable")
    void messageFollowsTheMode() {
        var call = new CommitCall.Done(null, false, true, false);
        var message = ExecuteTestData.text();
        var interactive = input(MessageMode.INTERACTIVE, call);
        var automatic = input(MessageMode.AUTO_DELIVERABLE, call).message(message);

        assertAll("The message of a mode",
                () -> assertThrows(IllegalArgumentException.class, interactive::build,
                        "An interactive commit needs its message"),
                () -> assertThrows(IllegalArgumentException.class, automatic::build,
                        "The chain tail takes no message"));
    }

    @ParameterizedTest
    // the causes of a server step-out of git.commit_and_push: a refused push, a moved head, a credential-shaped value
    @ValueSource(strings = {"push_failed", "push_state_unknown", "credential_shaped"})
    @DisplayName("a push refused or a head moved is a returned cause and the exit stepped_out, never an exception")
    void steppedOutIsAReturnedCause(String cause) {
        var reason = ExecuteTestData.text();
        var given = input(MessageMode.AUTO_DELIVERABLE, new CommitCall.SteppedOut(cause, reason)).build();

        var decision = ChainTailCommit.decide(given);
        var rows = recorded(decision);

        assertAll("The stepped-out commit",
                () -> assertEquals(Exit.STEPPED_OUT, decision.exit(), "The exit is stepped_out"),
                () -> assertEquals(cause, decision.cause(), "The cause is the handed-in one"),
                () -> assertEquals(reason, decision.reason(), "The reason is the handed-in one"),
                () -> assertNull(decision.commit(), "No commit should be named"),
                () -> assertTrue(rows.isEmpty(), "No ledger row is written"));
    }

    @Test
    @DisplayName("a branch already in sync and a landed branch are reported as the result gives them")
    void pushedAndLandedAreKept() {
        var inSync = ChainTailCommit.decide(input(MessageMode.AUTO_DELIVERABLE,
                new CommitCall.Done(null, true, true, false)).changedPaths(List.of()).build());
        var landed = ChainTailCommit.decide(input(MessageMode.AUTO_DELIVERABLE,
                new CommitCall.Done(null, false, true, true)).changedPaths(List.of()).build());

        assertAll("The reported result",
                () -> assertTrue(inSync.pushed(), "A branch in sync is pushed"),
                () -> assertFalse(inSync.landed(), "A branch in sync has not landed"),
                () -> assertTrue(landed.landed(), "A landed branch is landed"),
                () -> assertFalse(landed.pushed(), "A landed branch is not pushed"));
    }

    @Test
    @DisplayName("a chain tail without its deliverable or with a fix round is refused, an interactive commit is not")
    void onlyTheChainTailNeedsItsDeliverable() {
        var call = new CommitCall.Done(ExecuteTestData.commit(), false, false, false);
        var unnamed = input(MessageMode.AUTO_DELIVERABLE, call).deliverableId(null);
        var fixing = input(MessageMode.AUTO_DELIVERABLE, call).fix(new ChainTailCommit.FixRound("build-failure", 1));
        var interactive = input(MessageMode.INTERACTIVE, call).message(ExecuteTestData.text()).deliverableId(null);

        assertAll("The deliverable of a commit",
                () -> assertThrows(IllegalArgumentException.class, unnamed::build,
                        "A chain tail names its deliverable"),
                () -> assertThrows(IllegalArgumentException.class, fixing::build, "A chain tail is no fix"),
                () -> assertTrue(ChainTailCommit.decide(interactive.build()).rows().stream()
                        .allMatch(row -> row.deliverableId() == null), "The interactive rows name none"));
    }

    /** The class and round of a fix as its commit row carries them. */
    private static RemediationRound remediationOf(ChainTailCommit.FixRound fix) {
        return new RemediationRound(RemediationClass.fromWireName(fix.remediationClass()).orElseThrow(), fix.round());
    }

    private static ChainTailCommit.FixRound fixRound() {
        return new ChainTailCommit.FixRound("build-failure", Generators.integers(1, 5).next());
    }

    @Test
    @DisplayName("the commit row of a fix carries remediation_fix with its class and round, the change row none")
    void fixNamesItsRoundOnTheCommitRow() {
        var fix = fixRound();
        var given = input(MessageMode.INTERACTIVE, new CommitCall.Done(ExecuteTestData.commit(), false, false, false))
                .message(ExecuteTestData.text());

        var fixing = recorded(ChainTailCommit.decide(given.fix(fix).build()));
        var changing = ChainTailCommit.decide(given.fix(null).build()).rows();

        assertAll("The rows of a fix and of a plan change",
                () -> assertEquals(List.of(ChangeOrigin.PLAN_CHANGE, ChangeOrigin.REMEDIATION_FIX), fixing.stream()
                        .map(ChangeLedgerRecord::changeOrigin).toList(), "The commit row alone is the fix"),
                () -> assertEquals(remediationOf(fix), fixing.getLast().remediation(),
                        "The commit row names class and round"),
                () -> assertNull(fixing.getFirst().remediation(), "The change row names no round"),
                () -> assertTrue(changing.stream().allMatch(row -> row.changeOrigin() == ChangeOrigin.PLAN_CHANGE
                        && row.remediation() == null), "A commit without a round is a plan change"));
    }

    @ParameterizedTest
    @EnumSource(RemediationClass.class)
    @DisplayName("a fix of every remediation class reaches its commit row, with and without a policy counter")
    void everyClassReachesTheRow(RemediationClass remediationClass) {
        var fix = new ChainTailCommit.FixRound(remediationClass.wireName(), Generators.integers(1, 5).next());
        var given = input(MessageMode.INTERACTIVE, new CommitCall.Done(ExecuteTestData.commit(), false, false, false))
                .message(ExecuteTestData.text()).fix(fix).build();

        var committed = ChainTailCommit.decide(given).rows().getLast();

        assertEquals(new RemediationRound(remediationClass, fix.round()), committed.remediation(),
                "The commit row names class and round");
    }

    @Test
    @DisplayName("a step-out that recovers the commit of an earlier fix gives its row the class and round")
    void steppedOutFixKeepsItsRound() {
        var fix = fixRound();
        var earlier = new ChainTailCommit.EarlierCommit(ExecuteTestData.commit(), List.of(ExecuteTestData.path()));
        // push_failed is a cause of a server step-out of git.commit_and_push
        var given = input(MessageMode.INTERACTIVE, new CommitCall.SteppedOut("push_failed", ExecuteTestData.text()))
                .message(ExecuteTestData.text()).changedPaths(List.of()).fix(fix);

        var recovered = ChainTailCommit.decide(given.earlier(earlier).build());
        var without = ChainTailCommit.decide(given.earlier(null).build());

        assertAll("The step-out of a fix",
                () -> assertEquals(fix, recovered.fix(), "The recovered fix round is returned"),
                () -> assertEquals(remediationOf(fix), recovered.rows().getLast().remediation(),
                        "The recovered commit row names its round"),
                () -> assertNull(without.fix(), "A step-out without a commit has no fix"),
                () -> assertTrue(without.rows().isEmpty(), "A step-out without a commit owes no row"));
    }

    @Test
    @DisplayName("a commit an earlier attempt made is told from a chain that changed nothing, and is recorded once")
    void earlierCommitIsRecordedOnce() {
        var earlier = new ChainTailCommit.EarlierCommit(ExecuteTestData.commit(), List.of(ExecuteTestData.path()));
        var repeated = input(MessageMode.AUTO_DELIVERABLE, new CommitCall.Done(null, false, true, false))
                .changedPaths(List.of()).earlier(earlier);

        var first = ChainTailCommit.decide(repeated.build());
        var second = ChainTailCommit.decide(repeated.ledger(recorded(first)).build());

        assertAll("The earlier commit",
                () -> assertEquals(earlier.commit(), first.commit(), "The earlier commit is named"),
                () -> assertFalse(first.clean(), "The chain did change the tree"),
                () -> assertEquals(List.of(earlier.changedPaths(), earlier.changedPaths()), first.rows().stream()
                        .map(ChangeLedgerRecord::changedPaths).toList(), "The rows carry its paths"),
                () -> assertTrue(second.rows().isEmpty(), "The recorded commit owes no second row"));
    }
}
