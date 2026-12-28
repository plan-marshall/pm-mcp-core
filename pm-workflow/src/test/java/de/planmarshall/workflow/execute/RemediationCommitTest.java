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
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.LoopBackBudget;
import de.planmarshall.workflow.engine.LoopBackBudget.Charge;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.ChainTailCommit.CommitCall;
import de.planmarshall.workflow.execute.ChainTailCommit.EarlierCommit;
import de.planmarshall.workflow.execute.ChainTailCommit.Exit;
import de.planmarshall.workflow.execute.ChainTailCommit.FixRound;
import de.planmarshall.workflow.execute.RemediationCommit.Input;
import de.planmarshall.workflow.execute.RemediationCommit.Settled;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.plan.BuildMapRouting;
import de.planmarshall.workflow.plan.DeliverableBuildScope;

/**
 * The state {@code execute.remediation-commit} ({@link RemediationCommit}) over a real plan scope and handed-in
 * results of {@code git.commit_and_push}.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Remediation commit")
class RemediationCommitTest {

    @TempDir
    Path base;

    /** The failing test that reproduced the finding the round carries. */
    private static final Map<String, String> TESTS = Map.of("F-1", "src/AppTest.java:rejects");

    private ReplanFixtures plan;

    private String commit;

    private String path;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        commit = ExecuteTestData.commit();
        path = ExecuteTestData.path();
    }

    private void entered(RemediationCause cause) {
        plan.committed(transaction -> {
            RemediationEntry.write(plan.scope(), transaction, cause);
            return null;
        });
    }

    private Input.InputBuilder committing() {
        return Input.builder().deliverableId("D1").message("fix: " + ExecuteTestData.text())
                .call(new CommitCall.Done(commit, false, false, false)).changedPaths(List.of(path))
                .worktreeSha(ExecuteTestData.worktreeSha()).at(AT);
    }

    /** The repeated call after a stop: the commit is there, so the call finds nothing to commit. */
    private Input.InputBuilder repeating() {
        return committing().call(new CommitCall.Done(null, false, true, false)).changedPaths(List.of())
                .earlier(new EarlierCommit(commit, List.of(path)));
    }

    /** A tree that holds the kept leftovers alone, as the state finds it after the artifact review. */
    private RemediationCommit.KeptLeftovers leftovers(List<String> kept) {
        return RemediationCommit.KeptLeftovers.builder().changes(kept).kept(kept).deliverableId("D1")
                .message("fix: " + ExecuteTestData.text()).worktreeSha(ExecuteTestData.worktreeSha()).at(AT).build();
    }

    private Settled settleLeftovers(RemediationCommit.KeptLeftovers tree) {
        return plan.committed(transaction -> RemediationCommit.settleLeftovers(plan.scope(), transaction, tree));
    }

    private Settled settle(Input input) {
        return plan.committed(transaction -> RemediationCommit.settle(plan.scope(), transaction, input));
    }

    private List<ChangeLedgerRecord> rows() {
        return ExecuteTestData.rows(new ChangeLedger(plan.scope()));
    }

    /** Charges the first round of the class {@code build-failure}, as the transition that takes the fix does. */
    private void chargedRound() {
        plan.committed(transaction -> new WorkflowStatusStore(plan.scope()).update(transaction,
                status -> assertInstanceOf(Charge.Granted.class, LoopBackBudget.policyFix(status, "build-failure", 3,
                        LoopBackBudget.FixAttempt.FIXED, List.of("F-1"), TESTS), "the fix charge is granted")
                        .status()));
    }

    private List<WorkflowStatus.RoundRecord> rounds() {
        return new WorkflowStatusStore(plan.scope()).read().orElseThrow().policyCounters().get("build-failure")
                .rounds();
    }

    @Test
    @DisplayName("the commit of a fix is written into the record of its round, also when the state is repeated")
    void fixCommitEntersTheRoundRecord() {
        entered(RemediationCause.SWEEP);
        chargedRound();
        var round = new FixRound("build-failure", 1);
        var named = List.of(new WorkflowStatus.RoundRecord(1, List.of("F-1"), TESTS, commit));

        settle(committing().fix(round).build());
        var once = rounds();
        settle(repeating().fix(round).build());

        assertAll("the record of the round",
                () -> assertEquals(named, once, "the round names the commit of its fix"),
                () -> assertEquals(named, rounds(), "a repeated state leaves the record as it is"));
    }

    @Test
    @DisplayName("of an earlier commit of the round and a new one the new one is written into the round's record")
    void laterCommitIsTheRounds() {
        entered(RemediationCause.SWEEP);
        chargedRound();
        var commits = ExecuteTestData.commits(2);
        commit = commits.getFirst();

        settle(repeating().call(new CommitCall.Done(commits.getLast(), false, false, false))
                .changedPaths(List.of(path)).fix(new FixRound("build-failure", 1)).build());

        assertEquals(commits.getLast(), rounds().getFirst().fixCommit(), "the round names the later of two commits");
    }

    @ParameterizedTest(name = "a commit for the cause {0}")
    @EnumSource(value = RemediationCause.class, names = {"SWEEP", "FINALIZE", "EXIT_BARRIER"})
    @DisplayName("a commit that belongs to no deliverable gives its two rows without one, and no build scope takes them")
    void commitWithoutADeliverable(RemediationCause cause) {
        entered(cause);

        var settled = settle(committing().build());

        var rows = rows();
        BuildMapRouting routing = createStrictMock(BuildMapRouting.class);
        replay(routing);
        var scope = DeliverableBuildScope.of("D1", rows, List.of(), List.of(path), routing);
        assertAll("The commit of no deliverable",
                () -> assertEquals(RouteCommitCause.STATE_ID, settled.target(), "A done commit goes to the router"),
                () -> assertEquals(List.of(Kind.CHANGE, Kind.COMMIT), rows.stream().map(ChangeLedgerRecord::kind)
                        .toList(), "One change row and one commit row are written"),
                () -> assertTrue(rows.stream().allMatch(row -> row.deliverableId() == null),
                        "No row names a deliverable"),
                () -> assertEquals(List.of(), scope.changedPaths(), "No deliverable's build takes the paths"),
                () -> assertEquals(cause, plan.status().remediationCause(), "The cause stays for the router"));
    }

    @Test
    @DisplayName("the fix of a deliverable's build names the deliverable, and its build scope takes the paths")
    void fixOfADeliverable() {
        entered(RemediationCause.DELIVERABLE);
        var fix = new FixRound("build-failure", Generators.integers(1, 5).next());

        var settled = settle(committing().fix(fix).build());

        var rows = rows();
        BuildMapRouting routing = createStrictMock(BuildMapRouting.class);
        expect(routing.route(path)).andStubReturn(new BuildMapRouting.Module("pm-core"));
        replay(routing);
        var scope = DeliverableBuildScope.of("D1", rows, List.of(), List.of(path), routing);
        assertAll("The fix of a deliverable",
                () -> assertEquals(List.of("D1", "D1"), rows.stream().map(ChangeLedgerRecord::deliverableId).toList(),
                        "Both rows name the deliverable"),
                () -> assertEquals(List.of(path), scope.changedPaths(), "The deliverable's build takes the paths"),
                () -> assertEquals(fix, settled.decision().fix(), "The fix round reaches the decision"));
    }

    private ReferencesRecord references(String declared) {
        return ReferencesRecord.builder().declaredFiles(List.of(declared))
                .derivedFiles(ReferencesRecord.Derived.empty()).unplannedChanges(List.of()).realizedFiles(List.of())
                .realizedRenames(List.of()).realizedState(ReferencesRecord.RealizedState.notCaptured()).build();
    }

    @Test
    @DisplayName("the commit of a fix records its undeclared paths in references.json with its class and round")
    void fixRecordsItsUnplannedChanges() {
        var declared = "declared/" + path;
        var store = new ReferencesStore(plan.scope());
        plan.committed(transaction -> store.write(transaction, references(declared)));
        entered(RemediationCause.SWEEP);
        var fix = new FixRound("build-failure", Generators.integers(1, 5).next());

        settle(committing().fix(fix).changedPaths(List.of(path, declared)).build());

        var changes = store.snapshot().orElseThrow().unplannedChanges();
        assertAll("The unplanned changes of the fix",
                () -> assertEquals(List.of(path), changes.stream().map(UnplannedChange::path).toList(),
                        "The undeclared path alone is recorded"),
                () -> assertEquals(new RemediationRound(RemediationClass.BUILD_FAILURE, fix.round()),
                        changes.getFirst().remediation(), "The change names the class and round"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a references record that cannot be read is logged and does not hold up the rows of the commit")
    void unreadableReferencesHoldNothingUp(boolean malformed) throws Exception {
        var references = plan.scope().resolve(ReferencesStore.STORE_PATH);
        if (malformed) {
            Files.writeString(references, "{");
        } else {
            Files.createDirectory(references);
        }
        entered(RemediationCause.SWEEP);

        settle(committing().fix(new FixRound("build-failure", 1)).changedPaths(List.of(path)).build());

        assertEquals(ChangeOrigin.REMEDIATION_FIX, rows().getLast().changeOrigin(), "The fix has its commit row");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.UNPLANNED_CHANGES_UNRECORDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("the fix of a deliverable's build without the deliverable is refused")
    void fixOfADeliverableNamesIt() {
        entered(RemediationCause.DELIVERABLE);
        var given = committing().deliverableId(null).build();
        var scope = plan.scope();
        var transaction = plan.open(AT);

        assertThrows(IllegalArgumentException.class,
                () -> RemediationCommit.settle(scope, transaction, given),
                "The commit must name its deliverable");
    }

    @Test
    @DisplayName("the dirty exit barrier writes exit_barrier, commits the real changes and carries no fix round")
    void dirtyExitBarrier() {
        var leftover = "target/" + ExecuteTestData.text();
        var message = "chore: " + ExecuteTestData.text();
        plan.committed(transaction -> {
            ExitBarrier.settle(plan.scope(), transaction, ExitBarrier.Result.builder()
                    .route(ExitBarrier.Route.DIRTY).dirtyPaths(List.of(path, leftover)).staleReasons(List.of())
                    .tasks(List.of()).counts(Map.of()).unfinished(List.of()).build());
            return null;
        });
        var cause = plan.status().remediationCause();

        var call = RemediationCommit.call(message, List.of(path, leftover), List.of(leftover)).orElseThrow();
        var settled = settle(committing().message(message).changedPaths(call.paths()).build());

        var fixed = committing().fix(new FixRound("build-failure", 1)).build();
        assertAll("The commit of the dirty tree",
                () -> assertEquals(RemediationCause.EXIT_BARRIER, cause, "The dirty entry writes its cause"),
                // message_mode, push_mode and message are the link arguments of git.commit_and_push
                () -> assertEquals(Map.of("message_mode", "interactive", "push_mode", "never", "message", message),
                        call.arguments(), "The call carries the handed-in message"),
                () -> assertEquals(List.of(path), call.paths(), "The leftover is kept out of the commit"),
                () -> assertEquals(List.of(List.of(path), List.of(path)), rows().stream()
                        .map(ChangeLedgerRecord::changedPaths).toList(), "The rows carry the real changes"),
                () -> assertNull(settled.decision().fix(), "A dirty tree belongs to no fix round"),
                () -> assertThrows(IllegalArgumentException.class, () -> settle(fixed),
                        "A fix round beside a dirty tree is refused"));
    }

    @Test
    @DisplayName("a tree that holds build leftovers alone gives no call")
    void leftoversAloneAreNotCommitted() {
        assertEquals(Optional.empty(), RemediationCommit.call(ExecuteTestData.text(), List.of(path), List.of(path)),
                "Leftovers alone are not committed");
    }

    @Test
    @DisplayName("a dirty tree of kept leftovers alone ends in hand_back with the paths named and writes no row")
    void keptLeftoversAloneHandBack() {
        var kept = List.of("target/" + ExecuteTestData.text(), "build/" + ExecuteTestData.text());
        plan.committed(transaction -> {
            ExitBarrier.settle(plan.scope(), transaction, ExitBarrier.Result.builder()
                    .route(ExitBarrier.Route.DIRTY).dirtyPaths(kept).staleReasons(List.of())
                    .tasks(List.of()).counts(Map.of()).unfinished(List.of()).build());
            return null;
        });
        var call = RemediationCommit.call("chore: " + ExecuteTestData.text(), kept, kept);

        var settled = settleLeftovers(leftovers(kept));

        assertAll("The tree of kept leftovers",
                () -> assertEquals(Optional.empty(), call, "Leftovers alone give no call"),
                () -> assertEquals(RemediateBuildExit.HAND_BACK, settled.target(), "The phase ends at hand_back"),
                () -> assertEquals(Exit.STEPPED_OUT, settled.decision().exit(), "The state ends by a step-out"),
                // leftovers_kept is the cause the state names for a tree of kept leftovers alone
                () -> assertEquals("leftovers_kept", settled.decision().cause(), "The cause names the leftovers"),
                () -> assertEquals(kept, settled.leftovers(), "The kept paths are named"),
                () -> assertTrue(kept.stream().allMatch(settled.decision().reason()::contains),
                        "The reason names every kept path"),
                () -> assertEquals(List.of(), rows(), "No ledger row is written"),
                () -> assertEquals(RemediationCause.EXIT_BARRIER, plan.status().remediationCause(),
                        "The cause of the entry stays set"));
    }

    @Test
    @DisplayName("the end for kept leftovers needs a cause of the state and at least one path")
    void keptLeftoversNeedACauseAndAPath() {
        var kept = List.of("target/" + ExecuteTestData.text());
        var scope = plan.scope();
        var uncaused = plan.open(AT);
        var tree = leftovers(kept);
        assertThrows(IllegalStateException.class, () -> RemediationCommit.settleLeftovers(scope, uncaused, tree),
                "An entry without a cause is refused");
        entered(RemediationCause.EXIT_BARRIER);
        var caused = plan.open(AT);
        var none = leftovers(List.of());
        var clean = leftovers(kept).toBuilder().changes(List.of()).build();
        var withAChange = leftovers(kept).toBuilder().changes(List.of(kept.getFirst(), "src/" + ExecuteTestData.text())).build();

        assertThrows(IllegalArgumentException.class, () -> RemediationCommit.settleLeftovers(scope, caused, none),
                "An end without a kept path is refused");
        assertThrows(IllegalArgumentException.class, () -> RemediationCommit.settleLeftovers(scope, caused, clean),
                "A clean tree is not handed back");
        assertThrows(IllegalArgumentException.class,
                () -> RemediationCommit.settleLeftovers(scope, caused, withAChange),
                "A tree with a real change is not handed back");
    }

    @Test
    @DisplayName("an attempt that committed and stopped is recorded once when a kept leftover alone remains")
    void keptLeftoversRecordTheEarlierCommit() {
        var store = new ReferencesStore(plan.scope());
        plan.committed(transaction -> store.write(transaction, references("declared/" + path)));
        entered(RemediationCause.DELIVERABLE);
        chargedRound();
        var fix = new FixRound("build-failure", 1);
        var kept = List.of("target/" + ExecuteTestData.text());
        var resumed = leftovers(kept).toBuilder().earlier(new EarlierCommit(commit, List.of(path))).fix(fix).build();

        var settled = settleLeftovers(resumed);
        var written = rows();
        var changes = store.snapshot().orElseThrow().unplannedChanges();
        var again = settleLeftovers(resumed);

        assertAll("The resumed attempt that finds a kept leftover alone",
                () -> assertEquals(RemediateBuildExit.HAND_BACK, settled.target(), "The phase ends at hand_back"),
                () -> assertEquals("leftovers_kept", settled.decision().cause(), "The cause names the leftovers"),
                () -> assertEquals(kept, settled.leftovers(), "The kept paths are named"),
                () -> assertEquals(commit, settled.decision().recovered(), "The earlier commit is recovered"),
                () -> assertFalse(settled.decision().clean(), "An attempt that committed was not clean"),
                () -> assertEquals(List.of(Kind.CHANGE, Kind.COMMIT), written.stream()
                        .map(ChangeLedgerRecord::kind).toList(), "Both rows are written with the hand-back"),
                () -> assertTrue(written.stream().allMatch(row -> commit.equals(row.commitSha())
                        && "D1".equals(row.deliverableId())), "The rows name the commit and the deliverable"),
                () -> assertEquals(List.of(path), changes.stream().map(UnplannedChange::path).toList(),
                        "The undeclared path of the fix is recorded"),
                () -> assertEquals(commit, rounds().getFirst().fixCommit(), "The round names the commit of its fix"),
                () -> assertEquals(List.of(), again.decision().rows(), "A second repeat owes no row"),
                () -> assertEquals(written, rows(), "The ledger holds the two rows once"),
                () -> assertEquals(1, store.snapshot().orElseThrow().unplannedChanges().size(),
                        "The unplanned change is recorded once"));
    }

    @Test
    @DisplayName("the resumed commit of a dirty tree is recorded beside a kept leftover without a fix round")
    void keptLeftoversRecordTheCommitOfADirtyTree() {
        entered(RemediationCause.EXIT_BARRIER);
        var kept = List.of("target/" + ExecuteTestData.text());
        var resumed = leftovers(kept).toBuilder().earlier(new EarlierCommit(commit, List.of(path))).build();

        settleLeftovers(resumed);

        var written = rows();
        var fixed = resumed.toBuilder().fix(new FixRound("build-failure", 1)).build();
        assertAll("The commit of a dirty tree beside a kept leftover",
                () -> assertEquals(List.of(commit, commit), written.stream().map(ChangeLedgerRecord::commitSha)
                        .toList(), "The ledger holds its two rows"),
                () -> assertTrue(written.stream().allMatch(row -> row.deliverableId() == null),
                        "No row names a deliverable"),
                () -> assertThrows(IllegalArgumentException.class, () -> settleLeftovers(fixed),
                        "A fix round beside a dirty tree is refused"));
    }

    @Test
    @DisplayName("a commit without a cause of the state is refused before a row is staged")
    void commitWithoutACauseIsRefused() {
        var given = committing().build();
        var scope = plan.scope();
        var uncaused = plan.open(AT);
        assertThrows(IllegalStateException.class, () -> RemediationCommit.settle(scope, uncaused, given),
                "An absent cause is refused");
        entered(RemediationCause.LAND_EXIT);
        var foreign = plan.open(AT);

        assertThrows(IllegalStateException.class, () -> RemediationCommit.settle(scope, foreign, given),
                "A cause of another state is refused");
    }

    @Test
    @DisplayName("a repeated state that commits again owes the rows of both commits, the earlier one first")
    void rowsOfBothCommits() {
        entered(RemediationCause.DELIVERABLE);
        var commits = ExecuteTestData.commits(2);
        commit = commits.getFirst();
        var later = commits.getLast();
        var added = path + ".added";

        var settled = settle(repeating().call(new CommitCall.Done(later, false, false, false))
                .changedPaths(List.of(added)).build());

        assertAll("The two commits",
                () -> assertEquals(later, settled.decision().commit(), "The decision names the new commit"),
                () -> assertEquals(commit, settled.decision().recovered(), "The earlier commit is recovered"),
                () -> assertEquals(List.of(commit, commit, later, later), rows().stream()
                        .map(ChangeLedgerRecord::commitSha).toList(), "Each commit has its two rows"),
                () -> assertEquals(List.of(path), rows().getFirst().changedPaths(), "The earlier rows keep their paths"));
    }

    @Test
    @DisplayName("a refused commit is a returned cause and leaves the phase at hand_back")
    void refusedCommitHandsBack() {
        entered(RemediationCause.SWEEP);
        // commit_failed is a cause of a server step-out of git.commit_and_push
        var settled = settle(committing().call(new CommitCall.SteppedOut("commit_failed", ExecuteTestData.text()))
                .build());

        assertAll("The refused commit",
                () -> assertEquals(RemediateBuildExit.HAND_BACK, settled.target(), "The phase ends at hand_back"),
                () -> assertEquals("commit_failed", settled.decision().cause(), "The cause is returned"),
                () -> assertEquals(List.of(), rows(), "No ledger row is written"));
    }

    @Test
    @DisplayName("a repeated state that steps out still writes the rows of the earlier commit")
    void stepOutKeepsTheEarlierCommit() {
        entered(RemediationCause.SWEEP);
        // push_failed is a cause of a server step-out of git.commit_and_push
        var settled = settle(repeating().call(new CommitCall.SteppedOut("push_failed", ExecuteTestData.text()))
                .build());

        assertAll("The step-out after an earlier commit",
                () -> assertEquals(RemediateBuildExit.HAND_BACK, settled.target(), "The phase ends at hand_back"),
                () -> assertEquals("push_failed", settled.decision().cause(), "The cause is returned"),
                () -> assertEquals(commit, settled.decision().recovered(), "The earlier commit is recovered"),
                () -> assertEquals(List.of(commit, commit), rows().stream().map(ChangeLedgerRecord::commitSha)
                        .toList(), "The ledger holds its two rows"));
    }

    @Test
    @DisplayName("after a stop between the commit and its transition the rows are written exactly once")
    void rowsOfAnEarlierCommitAreWrittenOnce() {
        entered(RemediationCause.SWEEP);

        var recovered = settle(repeating().build());
        var again = settle(repeating().build());

        assertAll("The repeated state",
                () -> assertEquals(commit, recovered.decision().commit(), "The earlier commit is named"),
                () -> assertEquals(commit, recovered.decision().recovered(), "The rows are those of an earlier attempt"),
                () -> assertEquals(List.of(), again.decision().rows(), "A second repeat owes no row"),
                () -> assertEquals(List.of(commit, commit), rows().stream().map(ChangeLedgerRecord::commitSha)
                        .toList(), "The ledger holds the two rows once"),
                () -> assertTrue(Stream.of(rows().getFirst(), rows().getLast()).allMatch(row -> row.changedPaths()
                        .equals(List.of(path))), "Both rows carry the paths of the commit"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.COMMIT_ROWS_RECOVERED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a round below 1 and a class that is no remediation class are refused")
    void fixRoundIsChecked() {
        var unknown = ExecuteTestData.text();

        assertAll("The fix round",
                () -> assertThrows(IllegalArgumentException.class, () -> new FixRound("build-failure", 0),
                        "A round counts from one"),
                () -> assertThrows(IllegalArgumentException.class, () -> new FixRound(unknown, 1),
                        "An unknown class is refused"));
    }
}
