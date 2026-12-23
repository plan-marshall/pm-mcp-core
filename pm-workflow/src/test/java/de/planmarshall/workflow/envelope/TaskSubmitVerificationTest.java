/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.easymock.Capture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.store.ChangeAttribution;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Snapshots;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.VerificationState;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskChangeSet;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.core.store.TaskSnapshot.Entry;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.OwnCallGenerator;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.EmptyDiff;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.FootprintViolation;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.Within;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Accept;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Acceptance;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.AlreadyHeld;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.BoundaryRefused;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Completed;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Decision;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Held;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Indeterminate;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Intended;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.NotAccepted;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.NotStarted;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.OwnCallsRefused;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Rejected;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Settlement;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Submission;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Submitted;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Unjudged;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Unverified;

/**
 * The server's verification of a task submit (PM-WF-11, PM-IMPL-7): the checks of the submit, the durable hold of the
 * task while the independent re-run runs, the decision over the job's end, and the accepting transaction that writes
 * the records of the own calls, the task status, the {@code task_diff} row and the unplanned changes as one. The
 * stores are the real stores of a plan scope below a temporary directory; the intent record and the outline are the
 * fixture's, and the job runtime is a mock of the engine port.
 */
@EnableGeneratorController
@DisplayName("Task submit verification")
class TaskSubmitVerificationTest {

    // The grammar of worktree_sha and of a content digest: a SHA-256 in hex.
    private static final String WORKTREE_SHA = "a".repeat(64);
    private static final String DIGEST = "b".repeat(64);
    // The grammar of a build job id.
    private static final String JOB_ID = "b-0123456789abcdef";
    private static final String OTHER_JOB = "b-fedcba9876543210";
    // A protected path of the matcher's golden table, and the grammar of a diff digest.
    private static final String PROTECTED = "lefthook.yml";
    private static final String DIFF = "d".repeat(64);
    private static final String FIRST = "TASK-001";
    private static final String SECOND = "TASK-002";
    // The reason codes are the contract of an indeterminate submit or settlement.
    private static final String RECORD_CHANGED = "task_record_changed";

    @TempDir
    Path base;

    private Instant at;
    private String planId;
    private String declared;
    private String unplanned;
    private String command;
    private SubmitFixture plan;
    private PlanTaskRecord first;
    private PlanTaskRecord second;

    @BeforeEach
    void seed() {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        var name = Generators.letterStrings(3, 10).next();
        declared = "declared/" + name + ".java";
        unplanned = "unplanned/" + name + ".java";
        command = Generators.letterStrings(5, 20).next();
        plan = new SubmitFixture(base, planId, at, List.of(declared));
        first = SubmitFixture.task(FIRST, "D1", Status.IN_PROGRESS)
                .verification(SubmitFixture.verification(command)).build();
        second = SubmitFixture.task(SECOND, "D2", Status.IN_PROGRESS)
                .verification(SubmitFixture.verification(command)).build();
        plan.seed(first, second);
    }

    private List<PlanTaskRecord> stored() {
        return List.of(plan.stored(FIRST), plan.stored(SECOND));
    }

    private TaskSnapshot snapshot(String... paths) {
        return TaskSnapshot.measured(List.of(paths).stream().sorted().map(path -> new Entry(path, DIGEST)).toList(),
                at);
    }

    private Submission.SubmissionBuilder submission(PlanTaskRecord task, TaskSnapshot end) {
        return Submission.builder().scopeId(planId).task(task).planTasks(stored()).endSnapshot(end)
                .site(TaskBoundaryCheck.Inputs.builder().profile(task.profile()).build())
                .worktreeSha(WORKTREE_SHA).ownCalls(List.of()).intent(SubmitFixture.intent())
                .outline(SubmitFixture.outline()).ownCallContext(SubmitFixture.context()).at(at);
    }

    private Submitted submit(Submission submission) {
        return plan.committed(transaction -> TaskSubmitVerification.submit(transaction, plan.stores, submission));
    }

    private static JobStarter starting(String jobId) {
        JobStarter starter = createMock(JobStarter.class);
        expect(starter.start(anyObject(StartRequest.class)))
                .andReturn(new StartResult.Started(jobId));
        replay(starter);
        return starter;
    }

    /** Submits the task, starts its re-run as the job and binds it; answers the durable, held task record. */
    private PlanTaskRecord hold(Submission submission, String jobId) {
        var intended = assertInstanceOf(Intended.class, submit(submission), "The submit stages its intent");
        var starter = starting(jobId);
        var held = assertInstanceOf(Held.class, TaskSubmitVerification.start(starter, intended),
                "The started job holds the task");
        plan.committed(transaction -> TaskSubmitVerification.bind(transaction, intended, held));
        verify(starter);
        return plan.stored(submission.task().taskId());
    }

    private Settlement settle(Decision decision, PlanTaskRecord task, Instant instant) {
        return plan.committed(transaction -> TaskSubmitVerification.settle(decision, transaction, plan.stores,
                Acceptance.builder().task(task).planTasks(stored()).ownCallContext(SubmitFixture.context())
                        .at(instant).build()));
    }

    private Disposition disposition() {
        return Disposition.builder().by(DispositionBy.WORKER).reason(Generators.letterStrings(12, 30).next())
                .evidence(Generators.letterStrings(12, 30).next()).recordedAt(at).build();
    }

    @Nested
    @DisplayName("the held submit")
    class HeldSubmit {

        @Test
        @DisplayName("is durable: after a restart the job and the facts are found, and settle with them")
        void heldSubmitSurvivesARestartWithItsFacts() {
            var atSubmit = snapshot(declared);
            var calls = List.of(CoreGenerators.ownCalls().next());

            var held = hold(submission(first, atSubmit).ownCalls(calls).build(), JOB_ID);
            var restarted = new SubmitFixture.Reopened(plan);
            var found = restarted.stored(FIRST);
            var entity = EnvelopeEntity.builder().envelopeId("envelope-1").state(EnvelopeEntity.State.TASK_ACTIVE)
                    .planTasks(List.of(found, restarted.stored(SECOND))).currentIndex(0).chainTailTaskIds(Set.of())
                    .build();
            var settlement = restarted.committed(transaction -> TaskSubmitVerification.settle(new Accept(JOB_ID),
                    transaction, restarted.stores(), Acceptance.builder().task(found)
                            .planTasks(List.of(found, restarted.stored(SECOND)))
                            .ownCallContext(SubmitFixture.context()).at(at.plusSeconds(600)).build()));

            var completed = assertInstanceOf(Completed.class, settlement, "The stored facts settle the submit");
            var submit = found.heldSubmit().orElseThrow();
            assertAll("The held submit after a restart",
                    () -> assertEquals(held, found, "The record read again is the held one"),
                    () -> assertEquals(Status.IN_PROGRESS, found.status(), "The held task stays in progress"),
                    () -> assertEquals(Optional.of(JOB_ID), submit.job(), "The record names the job"),
                    () -> assertEquals(atSubmit, submit.end(), "The snapshot of the submit is kept"),
                    () -> assertEquals(WORKTREE_SHA, submit.worktreeSha(), "The digest of the submit is kept"),
                    () -> assertEquals(calls, submit.ownCalls(), "The own calls of the submit are kept"),
                    // The state id is the contract of the binding.
                    () -> assertEquals(Optional.of(new WorkflowStatus.ActiveJob("envelope.task.active", JOB_ID)),
                            entity.heldJob(), "A new entity finds the running job"),
                    () -> assertEquals(Optional.of(atSubmit), plan.stored(FIRST).endSnapshot(),
                            "The end is the snapshot of the submit"),
                    () -> assertEquals(List.of(declared), completed.row().orElseThrow().changedPaths(),
                            "The row lists the paths of the submit"),
                    () -> assertEquals(WORKTREE_SHA, completed.row().orElseThrow().worktreeSha(),
                            "The row carries the digest of the submit"));
        }

        @Test
        @DisplayName("answers a second submit with the running job and starts none")
        void secondSubmitOfAHeldTaskStartsNoJob() {
            var held = hold(submission(first, snapshot(declared)).build(), JOB_ID);

            var again = submit(submission(held, snapshot(declared, unplanned)).build());

            assertAll("The second submit",
                    () -> assertEquals(new AlreadyHeld(new WorkflowStatus.ActiveJob("envelope.task.active", JOB_ID)),
                            again, "The answer is the running job"),
                    () -> assertEquals(held, plan.stored(FIRST), "The held record is unchanged"),
                    () -> assertEquals(snapshot(declared), plan.stored(FIRST).heldSubmit().orElseThrow().end(),
                            "The facts of the first submit stay"));
        }

        @Test
        @DisplayName("without a bound job binds none: a repeated submit replaces it, and no job's end settles it")
        void anIntentWithoutAJobIsReplaced() {
            var intended = assertInstanceOf(Intended.class, submit(submission(first, snapshot(declared)).build()),
                    "The first submit stages its intent");
            var unbound = plan.stored(FIRST);

            var orphan = settle(new Accept(OTHER_JOB), unbound, at);
            var repeated = submit(submission(unbound, snapshot(declared, unplanned)).build());

            assertAll("The intent without a job",
                    () -> assertEquals(intended.task(), unbound, "The intent is durable before the start"),
                    () -> assertTrue(unbound.heldSubmit().orElseThrow().job().isEmpty(), "The intent names no job"),
                    // The reason is the contract of a settlement over an intent that names no job yet.
                    () -> assertEquals(new NotAccepted(new Indeterminate(OTHER_JOB, "submit_unbound")), orphan,
                            "No job settles an unbound intent"),
                    () -> assertEquals(snapshot(declared, unplanned),
                            assertInstanceOf(Intended.class, repeated, "The repeated submit is a new intent")
                                    .task().heldSubmit().orElseThrow().end(),
                            "The repeated submit takes its own facts"),
                    () -> assertEquals(Status.IN_PROGRESS, plan.stored(FIRST).status(),
                            "The task is still in progress"));
        }

        @Test
        @DisplayName("whose job ends before its binding is committed is settled by the try after the binding")
        void aJobThatEndsBeforeItsBindingIsSettledAfterwards() {
            var intended = assertInstanceOf(Intended.class, submit(submission(first, snapshot(declared)).build()),
                    "The submit stages its intent");
            var starter = starting(JOB_ID);
            var started = assertInstanceOf(Held.class, TaskSubmitVerification.start(starter, intended),
                    "The started job holds the task");

            var early = settle(new Accept(JOB_ID), plan.stored(FIRST), at);
            plan.committed(transaction -> TaskSubmitVerification.bind(transaction, intended, started));
            var afterBinding = settle(new Accept(JOB_ID), plan.stored(FIRST), at);

            verify(starter);
            assertAll("The job that ended before its binding",
                    // The reason is the contract of a settlement over an intent that names no job yet.
                    () -> assertEquals(new NotAccepted(new Indeterminate(JOB_ID, "submit_unbound")), early,
                            "The early end settles nothing yet"),
                    () -> assertFalse(early.staged(), "The early try stages nothing"),
                    () -> assertInstanceOf(Completed.class, afterBinding, "The try after the binding accepts"),
                    () -> assertEquals(Status.COMPLETED, plan.stored(FIRST).status(), "The task has its end"));
        }

        @Test
        @DisplayName("is settled only by the job it names: an acceptance of another job is refused")
        void anAcceptanceOfAnotherJobIsRefused() {
            var held = hold(submission(first, snapshot(declared)).build(), JOB_ID);

            var other = settle(new Accept(OTHER_JOB), held, at);

            assertAll("The acceptance of another job",
                    () -> assertEquals(new NotAccepted(new Indeterminate(OTHER_JOB, "another_job")), other,
                            "Another job settles nothing"),
                    () -> assertEquals(held, plan.stored(FIRST), "The task stays held by its job"),
                    () -> assertTrue(plan.taskDiffs().isEmpty(), "No row is appended for another job"),
                    () -> assertInstanceOf(Completed.class, settle(new Accept(JOB_ID), held, at),
                            "The named job still settles the submit"));
        }

        @Test
        @DisplayName("is released when the runtime refuses the start: indeterminate, never a pass")
        void aRefusedStartIsReleased() {
            var reason = Generators.letterStrings(5, 20).next();
            var intended = assertInstanceOf(Intended.class, submit(submission(first, snapshot(declared)).build()),
                    "The submit stages its intent");
            Capture<StartRequest> request = newCapture();
            JobStarter starter = createMock(JobStarter.class);
            expect(starter.start(capture(request))).andReturn(new StartResult.Refused(reason));
            replay(starter);

            var start = TaskSubmitVerification.start(starter, intended);
            var released = plan.committed(
                    transaction -> TaskSubmitVerification.release(transaction, intended.task()));

            assertAll("The refused start",
                    () -> assertEquals(new Indeterminate(null, reason),
                            assertInstanceOf(NotStarted.class, start, "A refused start starts no job").decision(),
                            "A refused start is indeterminate"),
                    () -> assertEquals(Optional.of(first), released, "The release drops the hold"),
                    () -> assertEquals(first, plan.stored(FIRST), "The task is in progress without a hold"),
                    // The primitive id and the argument name are the contract of the re-run.
                    () -> assertEquals("build.verify-task", request.getValue().primitiveId(),
                            "The request names the build primitive"),
                    () -> assertEquals(planId, request.getValue().scopeId(), "The request names the plan"),
                    () -> assertEquals(Map.of("verb", command), request.getValue().arguments(),
                            "The argument is the declared command"));
            verify(starter);
        }

        @Test
        @DisplayName("names every declared command in its request, and a request needs a declared command")
        void requestNamesTheDeclaredCommands() {
            var other = Generators.letterStrings(5, 20).next();
            var two = SubmitFixture.task(FIRST, "D1", Status.IN_PROGRESS)
                    .verification(SubmitFixture.verification(command, other)).build();
            var undeclared = SubmitFixture.task(FIRST, "D1", Status.IN_PROGRESS).build();

            assertAll("The request of the re-run",
                    // The argument names are the contract of the re-run.
                    () -> assertEquals(Map.of("verb", command, "verb_2", other),
                            TaskSubmitVerification.startRequest(planId, two).orElseThrow().arguments(),
                            "The arguments are the declared commands"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> TaskSubmitVerification.startRequest(planId, undeclared),
                            "A request needs a declared command"));
        }

        @ParameterizedTest(name = "end {0}")
        @EnumSource(Outcome.class)
        @DisplayName("is decided over the job's end, naming the job: succeeded accepts, a failure rejects")
        void decisionOverTheJobEnd(Outcome end) {
            var decision = TaskSubmitVerification.judge(JOB_ID, end);

            Decision expected = switch (end) {
                case SUCCEEDED -> new Accept(JOB_ID);
                case FAILED, FAILED_UNPARSED -> new Rejected(JOB_ID, end);
                default -> new Indeterminate(JOB_ID, end.wireName());
            };
            assertAll("The decision over the end",
                    () -> assertEquals(expected, decision, "The end decides the verification"),
                    () -> assertEquals(Optional.of(JOB_ID), decision.job(), "The decision names its job"));
        }
    }

    @Nested
    @DisplayName("the checks of the submit")
    class Checks {

        @Test
        @DisplayName("refuse an empty diff of a writing task and a boundary breach, and leave nothing durable")
        void refusedSubmitsLeaveNothingDurable() {
            var breach = "../" + Generators.letterStrings(3, 10).next();
            var breaching = submission(first, snapshot(declared)).site(TaskBoundaryCheck.Inputs.builder()
                    .profile(Profile.IMPLEMENTATION).outsideWorktree(List.of(breach)).build()).build();

            var empty = submit(submission(first, snapshot()).build());
            var breached = submit(breaching);

            var within = new Within();
            assertAll("The refused submits",
                    () -> assertEquals(new BoundaryRefused(new EmptyDiff()), empty,
                            "An empty diff of a writing task is refused"),
                    () -> assertEquals(List.of(breach),
                            assertInstanceOf(FootprintViolation.class, assertInstanceOf(BoundaryRefused.class,
                                            breached, "The breach refuses the submit").verdict(),
                                    "The verdict is the footprint violation").breachingPaths(),
                            "The breaching path is named"),
                    () -> assertEquals(first, plan.stored(FIRST), "The task is unchanged, without a hold"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new BoundaryRefused(within),
                            "A submit within its boundary is not refused"));
        }

        @Test
        @DisplayName("leave a submit whose own snapshot is unavailable indeterminate: nothing durable changes")
        void ownSnapshotUnavailableIsIndeterminate() {
            var unavailable = TaskSnapshot.unavailable(Generators.letterStrings(8, 30).next(), at);
            var breach = "../" + Generators.letterStrings(3, 10).next();

            var unjudged = submit(submission(first, unavailable).build());
            var breached = submit(submission(first, unavailable).site(TaskBoundaryCheck.Inputs.builder()
                    .profile(Profile.IMPLEMENTATION).outsideWorktree(List.of(breach)).build()).build());

            assertAll("The unseen submit",
                    // The reason is the contract of a submit whose own snapshot could not be taken.
                    () -> assertEquals(new Unjudged("snapshot_unavailable"), unjudged,
                            "The unseen submit is not judged"),
                    () -> assertEquals(new Indeterminate(null, "snapshot_unavailable"),
                            assertInstanceOf(Unjudged.class, unjudged, "The submit is unjudged").decision(),
                            "The unseen submit is indeterminate"),
                    () -> assertInstanceOf(BoundaryRefused.class, breached, "An observed breach still refuses"),
                    () -> assertEquals(first, plan.stored(FIRST), "The task stays in progress, unchanged"),
                    () -> assertTrue(plan.taskDiffs().isEmpty(), "No row is appended for it"),
                    () -> assertInstanceOf(Intended.class, submit(submission(first, snapshot(declared)).build()),
                            "A repeated submit takes a new snapshot"));
        }

        @Test
        @DisplayName("check the protected paths over the task's own snapshot when the predecessor's is unavailable")
        void predecessorUnavailableStillRefusesAProtectedPath() {
            var before = SubmitFixture.task(FIRST, "D1", Status.COMPLETED)
                    .snapshot(new Snapshots(null, TaskSnapshot.unavailable(Generators.letterStrings(8, 30).next(), at),
                            1))
                    .build();
            plan.seed(before);
            var site = TaskBoundaryCheck.Inputs.builder().profile(Profile.IMPLEMENTATION)
                    .changedPathDiffs(Map.of(PROTECTED, DIFF)).build();

            var refused = submit(submission(second, snapshot(declared, PROTECTED)).site(site).build());
            var held = hold(submission(second, snapshot(declared)).site(site).build(), JOB_ID);
            var completed = assertInstanceOf(Completed.class, settle(new Accept(JOB_ID), held, at),
                    "The task without a protected path is accepted");

            assertAll("The task after an unavailable predecessor",
                    () -> assertEquals(List.of(PROTECTED),
                            assertInstanceOf(FootprintViolation.class, assertInstanceOf(BoundaryRefused.class,
                                            refused, "The protected path refuses the submit").verdict(),
                                    "The verdict is the footprint violation").breachingPaths(),
                            "The unaccepted protected path is named"),
                    () -> assertTrue(completed.row().isEmpty(), "No row is appended for an unmeasured diff"),
                    () -> assertTrue(completed.unplanned().isEmpty(),
                            "The unplanned changes are unknown, not none"),
                    () -> assertEquals(Optional.of(List.of()), completed.unattributed(),
                            "Without a start nothing is unattributed"),
                    () -> assertEquals(ChangeAttribution.State.UNAVAILABLE,
                            ChangeAttribution.derive(plan.taskDiffs(), stored()).state(),
                            "The attribution stays unavailable"));
        }

        @Test
        @DisplayName("complete a task that needs no command and declares none as unverified, never as passed")
        void aTaskWithoutACommandIsCompletedUnverified() {
            var documenting = SubmitFixture.task(SECOND, "D2", Status.IN_PROGRESS).profile(Profile.DOCUMENTATION)
                    .build();
            var implementing = SubmitFixture.task(FIRST, "D1", Status.IN_PROGRESS).build();
            plan.seed(implementing, documenting);

            var refused = submit(submission(implementing, snapshot(declared)).build());
            var unverified = assertInstanceOf(Unverified.class,
                    submit(submission(documenting, snapshot(declared)).build()),
                    "A task with nothing to re-run is settled at once");

            var completed = assertInstanceOf(Completed.class, unverified.settlement(),
                    "The documentation task is completed");
            assertAll("The task without a command",
                    () -> assertTrue(completed.unverified(), "The settlement says unverified"),
                    () -> assertEquals(Optional.of(VerificationState.UNVERIFIED), plan.stored(SECOND).verified(),
                            "The record says unverified, never passed"),
                    () -> assertEquals(Status.COMPLETED, plan.stored(SECOND).status(), "The task has its end"),
                    () -> assertEquals(1, plan.taskDiffs().size(), "Its Task Diff Record is appended"),
                    // The reason is the contract of a submit without the command its profile requires.
                    () -> assertEquals(new Unjudged("verification_not_declared"), refused,
                            "An implementation task needs its command"),
                    () -> assertEquals(implementing, plan.stored(FIRST), "The implementation task is unchanged"));
        }

        @Test
        @DisplayName("leave a submit whose declared command the port refuses, or whose record changed, unjudged")
        void illegalCommandAndChangedRecordAreUnjudged() {
            // A line break is no printable ASCII, which the argument grammar of the port refuses.
            var illegal = SubmitFixture.task(FIRST, "D1", Status.IN_PROGRESS)
                    .verification(SubmitFixture.verification("a\nb")).build();
            var stale = second.withStartSnapshot(snapshot());
            plan.seed(illegal);
            var pending = SubmitFixture.task(SECOND, "D2", Status.PENDING).build();
            var builder = submission(second, snapshot(declared));

            var ofPending = submission(second, snapshot(declared)).task(pending);
            assertAll("The unjudged submits",
                    // The reasons are the contract of the indeterminate submit.
                    () -> assertEquals(new Unjudged("verification_command_invalid"),
                            submit(submission(illegal, snapshot(declared)).build()),
                            "An illegal command value starts nothing"),
                    () -> assertEquals(new Unjudged(RECORD_CHANGED),
                            submit(submission(stale, snapshot(declared)).build()),
                            "A stale record is not submitted"),
                    () -> assertThrows(IllegalArgumentException.class, ofPending::build,
                            "Only a task in progress is submitted"),
                    () -> assertEquals(illegal, plan.stored(FIRST), "The task keeps no hold"));
        }

        @Test
        @DisplayName("refuse an own call that fails a server check before any job starts, naming the item")
        void aFailingOwnCallRefusesTheSubmit() {
            var unknown = OwnCallGenerator.design().touches(List.of("AC-9")).build();
            var offSite = OwnCallGenerator.shortcut(unplanned).build();
            var good = OwnCallGenerator.shortcut(declared).touches(List.of("AC-1", "D2")).build();

            var refused = submit(submission(first, snapshot(declared)).ownCalls(List.of(good, unknown)).build());
            var outside = submit(submission(first, snapshot(declared)).ownCalls(List.of(offSite)).build());
            var accepted = submit(submission(first, snapshot(declared)).ownCalls(List.of(good)).build());

            assertAll("The own calls at the submit",
                    () -> assertEquals(1, assertInstanceOf(OwnCallsRefused.class, refused,
                                    "The unknown identifier refuses the submit").violation().index(),
                            "The second item is at fault"),
                    // The item name is the contract of the refusal's detail.
                    () -> assertTrue(assertInstanceOf(OwnCallsRefused.class, outside,
                            "A site off the changed paths refuses").violation().detail()
                            .startsWith("own_calls[0]: 'site'"), "The refusal names the item and its site"),
                    () -> assertEquals(List.of(good), assertInstanceOf(Intended.class, accepted,
                                    "The passing call is held").task().heldSubmit().orElseThrow().ownCalls(),
                            "The held submit keeps the own call"),
                    () -> assertTrue(plan.decisions().isEmpty(), "No record is written at the submit"));
        }
    }

    @Nested
    @DisplayName("the accepting transaction")
    class AcceptingTransaction {

        @Test
        @DisplayName("of an accepted submit completes the task, appends its row and records the unplanned path")
        void acceptedSubmitWritesStatusRowAndUnplannedChanges() {
            var end = snapshot(declared, unplanned);
            var held = hold(submission(first, end).build(), JOB_ID);

            var settlement = settle(new Accept(JOB_ID), held, at);

            var completed = assertInstanceOf(Completed.class, settlement, "The accepted submit is completed");
            var row = plan.taskDiffs().getFirst();
            var recorded = plan.stores.references().snapshot().orElseThrow();
            assertAll("The accepting transaction",
                    () -> assertEquals(Status.COMPLETED, plan.stored(FIRST).status(), "The task is completed"),
                    () -> assertEquals(Optional.of(end), plan.stored(FIRST).endSnapshot(),
                            "The end snapshot is persisted"),
                    () -> assertEquals(Optional.of(VerificationState.PASSED), plan.stored(FIRST).verified(),
                            "A passed re-run is recorded as passed"),
                    () -> assertFalse(completed.unverified(), "A passed re-run is not unverified"),
                    () -> assertTrue(plan.stored(FIRST).heldSubmit().isEmpty(), "The hold ends with the task"),
                    () -> assertEquals(Optional.of(row), completed.row(), "The settlement names the appended row"),
                    () -> assertEquals(FIRST, row.taskId(), "The row names the task"),
                    () -> assertEquals("D1", row.deliverableId(), "The row names the deliverable"),
                    () -> assertEquals(List.of(declared, unplanned), row.changedPaths(),
                            "The row lists the changed paths"),
                    () -> assertEquals(List.of(unplanned),
                            recorded.unplannedChanges().stream().map(ReferencesRecord.UnplannedChange::path)
                                    .toList(),
                            "Only the undeclared path is an unplanned change"),
                    () -> assertEquals(Provenance.TASK, recorded.unplannedChanges().getFirst().provenance(),
                            "The provenance is the task"),
                    () -> assertEquals(Optional.of(recorded.unplannedChanges()), completed.unplanned(),
                            "The settlement names the recorded changes"),
                    () -> assertEquals(Optional.of(List.of()), completed.unattributed(),
                            "Nothing changed before the first task"));
        }

        @Test
        @DisplayName("writes each own call as a record at execute.own-call, with the acceptance and not before")
        void ownCallsBecomeDecisionRecordsAtTheAcceptance() {
            var longCall = Generators.letterStrings(200, 200).next();
            var shortcut = OwnCallGenerator.shortcut(declared).call(longCall).touches(List.of("AC-1")).build();
            var design = CoreGenerators.ownCalls().next();
            var held = hold(submission(first, snapshot(declared)).ownCalls(List.of(shortcut, design)).build(),
                    JOB_ID);
            var before = plan.decisions();

            settle(new Accept(JOB_ID), held, at);

            var records = plan.decisions();
            var kept = plan.stored(FIRST).recordedOwnCalls().orElseThrow();
            assertAll("The records of the own calls",
                    () -> assertTrue(before.isEmpty(), "No record is written while the re-run runs"),
                    () -> assertEquals(2, records.size(), "Each own call has its record"),
                    () -> assertEquals(records.stream().map(DecisionRecord::decisionId).toList(),
                            kept.stream().map(OwnCall.Recorded::decisionId).toList(),
                            "The task record names the same ids"),
                    () -> assertEquals(List.of(shortcut, design), kept.stream().map(OwnCall.Recorded::call).toList(),
                            "The task record keeps the whole calls"),
                    () -> assertTrue(kept.stream().allMatch(
                                    call -> plan.stores.decisions().read().holdsDecision(call.decisionId())),
                            "Each id resolves to its record in the log"),
                    // The decision point, the state, the kinds and the role are the contract of the record.
                    () -> assertEquals("execute.own-call", records.getFirst().decisionPoint(),
                            "The record is at execute.own-call"),
                    () -> assertEquals("envelope.task.active", records.getFirst().stateId(),
                            "The record names the task's state"),
                    () -> assertEquals(new DecisionRecord.Subject(DecisionRecord.SubjectKind.PLAN_TASK, FIRST),
                            records.getFirst().subject(), "The subject is the plan task"),
                    () -> assertEquals(SubmitFixture.ROLE, records.getFirst().decider().role(),
                            "The decider is the submitting role"),
                    () -> assertEquals(shortcut.options(), records.getFirst().options(),
                            "The options are the call's"),
                    () -> assertEquals(shortcut.reason(), records.getFirst().rationale(),
                            "The rationale is the call's reason"),
                    () -> assertEquals(longCall.substring(0, 63) + "…", records.getFirst().choice(),
                            "A long call is cut to the choice's bound"),
                    () -> assertEquals(OwnCallRecords.choice(design.call()), records.getLast().choice(),
                            "The second record is the second call's"));
        }

        @Test
        @DisplayName("of two tasks in turn attributes each path once: the second row lists only the second's")
        void twoTasksInTurnAreAttributedDisjointly() {
            settle(new Accept(JOB_ID), hold(submission(first, snapshot(declared)).build(), JOB_ID), at);

            settle(new Accept(OTHER_JOB), hold(submission(second, snapshot(declared, unplanned)).build(), OTHER_JOB),
                    at.plusSeconds(60));

            var rows = plan.taskDiffs();
            var attribution = ChangeAttribution.derive(rows, stored());
            assertAll("The two rows",
                    () -> assertEquals(List.of(declared), rows.getFirst().changedPaths(),
                            "The first row lists the first task's path"),
                    () -> assertEquals(List.of(unplanned), rows.getLast().changedPaths(),
                            "The second row lists only the second's path"),
                    () -> assertEquals(ChangeAttribution.State.MEASURED, attribution.state(),
                            "Both completed tasks are measured"));
        }

        @Test
        @DisplayName("charges a path changed between two tasks to neither and reports it as unattributed")
        void aPathChangedBetweenTwoTasksIsUnattributed() {
            var between = "between/" + Generators.letterStrings(3, 10).next();
            settle(new Accept(JOB_ID), hold(submission(first, snapshot(declared)).build(), JOB_ID), at);
            var started = second.withStartSnapshot(snapshot(declared, between));
            plan.seed(started);

            var settlement = settle(new Accept(OTHER_JOB),
                    hold(submission(started, snapshot(declared, between, unplanned)).build(), OTHER_JOB),
                    at.plusSeconds(60));

            var completed = assertInstanceOf(Completed.class, settlement, "The second task is completed");
            assertAll("The path between the tasks",
                    () -> assertEquals(List.of(declared), plan.taskDiffs().getFirst().changedPaths(),
                            "The first task's row does not hold it"),
                    () -> assertEquals(List.of(unplanned), completed.row().orElseThrow().changedPaths(),
                            "The second task's row does not hold it"),
                    () -> assertEquals(Optional.of(List.of(between)), completed.unattributed(),
                            "It is reported as unattributed"),
                    () -> assertEquals(List.of(unplanned),
                            completed.unplanned().orElseThrow().stream()
                                    .map(ReferencesRecord.UnplannedChange::path).toList(),
                            "It is no unplanned change of the task"));
        }

        @Test
        @DisplayName("after a task that edited a path and ended infeasible, refuses the next task's empty diff")
        void theEditsOfAnInfeasibleTaskAreNotTheNextTasks() {
            var edited = snapshot(unplanned);
            plan.committed(transaction -> PlanTaskWriter.end(transaction, first,
                    first.infeasible(disposition(), edited), stored()));

            var nothingOfItsOwn = submit(submission(second, edited).build());
            var ownChange = submit(submission(second, snapshot(declared, unplanned)).build());

            assertAll("The task after an infeasible one",
                    () -> assertEquals(Optional.of(edited), plan.stored(FIRST).endSnapshot(),
                            "The infeasible task recorded its end"),
                    () -> assertEquals(new BoundaryRefused(new EmptyDiff()), nothingOfItsOwn,
                            "A task without a change of its own is refused"),
                    () -> assertInstanceOf(Intended.class, ownChange, "A change of its own is submitted"),
                    () -> assertTrue(plan.decisions().isEmpty(), "A task ended without submit records none"),
                    () -> assertEquals(Optional.of(List.of(declared)),
                            TaskChangeSet.of(stored(), second,
                                    snapshot(declared, unplanned)).changed(),
                            "Its change set does not hold that path"));
        }

        @ParameterizedTest(name = "end {0}")
        @EnumSource(value = Outcome.class, mode = EnumSource.Mode.EXCLUDE, names = "SUCCEEDED")
        @DisplayName("of a failed or indeterminate re-run releases the hold: no row, no record, still in progress")
        void failedOrIndeterminateReRunWritesNothing(Outcome end) {
            var held = hold(submission(first, snapshot(unplanned))
                    .ownCalls(List.of(CoreGenerators.ownCalls().next())).build(), JOB_ID);
            var decision = TaskSubmitVerification.judge(JOB_ID, end);

            var settlement = settle(decision, held, at);

            assertAll("The submit that did not pass",
                    () -> assertEquals(new NotAccepted(decision, true), settlement,
                            "The decision holds the submit back"),
                    () -> assertTrue(plan.taskDiffs().isEmpty(), "No row is appended for it"),
                    () -> assertTrue(plan.decisions().isEmpty(), "No own call is recorded"),
                    () -> assertEquals(first, plan.stored(FIRST), "The task is in progress without a hold"),
                    () -> assertTrue(plan.stores.references().snapshot().orElseThrow().unplannedChanges().isEmpty(),
                            "No unplanned change is recorded"),
                    () -> assertInstanceOf(Intended.class, submit(submission(first, snapshot(declared)).build()),
                            "The next submit takes its own facts"));
        }

        @Test
        @DisplayName("of a submit after a rejected one records the own calls of that submit alone, once")
        void aRepeatedSubmitRecordsItsOwnCalls() {
            var rejectedCall = CoreGenerators.ownCalls().next();
            var acceptedCall = OwnCallGenerator.shortcut(unplanned).build();
            var rejected = hold(submission(first, snapshot(unplanned)).ownCalls(List.of(rejectedCall)).build(),
                    JOB_ID);
            settle(new Rejected(JOB_ID, Outcome.FAILED), rejected, at);

            var again = hold(submission(plan.stored(FIRST), snapshot(unplanned)).ownCalls(List.of(acceptedCall))
                    .build(), OTHER_JOB);
            settle(new Accept(OTHER_JOB), again, at.plusSeconds(60));

            assertAll("The own calls of the accepted submit",
                    () -> assertEquals(1, plan.decisions().size(), "One record is written, for one call"),
                    () -> assertEquals(OwnCallRecords.choice(acceptedCall.call()),
                            plan.decisions().getFirst().choice(), "The record is the accepted submit's"),
                    () -> assertEquals(List.of(acceptedCall),
                            plan.stored(FIRST).recordedOwnCalls().orElseThrow().stream()
                                    .map(OwnCall.Recorded::call).toList(),
                            "The task record keeps that call alone"));
        }

        @Test
        @DisplayName("is written once: a second settlement of the same submit stages nothing, also no record")
        void secondSettlementWritesNothing() {
            var held = hold(submission(first, snapshot(unplanned))
                    .ownCalls(List.of(CoreGenerators.ownCalls().next())).build(), JOB_ID);
            settle(new Accept(JOB_ID), held, at);

            var again = settle(new Accept(JOB_ID), held, at.plusSeconds(60));

            assertAll("The repeated settlement",
                    () -> assertEquals(new NotAccepted(new Indeterminate(JOB_ID, RECORD_CHANGED)), again,
                            "The changed record holds the settlement back"),
                    () -> assertEquals(1, plan.taskDiffs().size(), "The ledger holds one row for the task"),
                    () -> assertEquals(1, plan.decisions().size(), "The own call is recorded once"));
        }

        @Test
        @DisplayName("of a decision log holding a refused line completes nothing and releases the hold")
        void aRefusingDecisionLogStagesNothing() throws Exception {
            var held = hold(submission(first, snapshot(unplanned))
                    .ownCalls(List.of(CoreGenerators.ownCalls().next())).build(), JOB_ID);
            Files.writeString(plan.stores.decisions().store(), "no decision record\n");

            var settlement = settle(new Accept(JOB_ID), held, at);

            assertAll("The settlement over a refusing log",
                    // The reason is the contract of a settlement the decision log refused.
                    () -> assertEquals(new NotAccepted(new Indeterminate(JOB_ID, "decision_log_refused"), true),
                            settlement, "The refusing log holds the settlement back"),
                    () -> assertEquals(held.withSubmit(null), plan.stored(FIRST),
                            "The hold is released for the next submit"),
                    () -> assertTrue(plan.stored(FIRST).verified().isEmpty(), "The task is not completed"),
                    () -> assertTrue(plan.taskDiffs().isEmpty(), "No row is appended for it"));
        }

        @Test
        @DisplayName("of a plan without a references record says that the unplanned changes were not recorded")
        void missingReferencesAreNotReadAsNoUnplannedChange() throws Exception {
            Files.delete(plan.scope.pathBase().resolve(ReferencesStore.STORE_PATH));
            var held = hold(submission(first, snapshot(unplanned)).build(), JOB_ID);

            var completed = assertInstanceOf(Completed.class, settle(new Accept(JOB_ID), held, at),
                    "The submit is accepted without references");

            assertAll("The settlement without a references record",
                    () -> assertTrue(completed.row().isPresent(), "The Task Diff Record is appended"),
                    () -> assertTrue(completed.unplanned().isEmpty(),
                            "The unplanned changes are not recorded"));
        }

        @Test
        @DisplayName("of a change set holding a blank file name completes the task without a row or a measure")
        void blankFileNameIsMeasuredAndLeavesNoRow() {
            // A single space is a legal file name the ledger's changed_paths grammar refuses.
            var end = snapshot(" ", unplanned);
            var held = hold(submission(first, end).build(), JOB_ID);

            var completed = assertInstanceOf(Completed.class, settle(new Accept(JOB_ID), held, at),
                    "The submit is accepted");

            assertAll("The blank file name",
                    () -> assertEquals(Optional.of(List.of(" ", unplanned)), end.changedPathsSince(null),
                            "The snapshot measures the blank name"),
                    () -> assertTrue(completed.row().isEmpty(), "No row is appended for the change set"),
                    () -> assertTrue(completed.unplanned().isEmpty(),
                            "An unmeasured set answers no unplanned list"),
                    () -> assertEquals(ChangeAttribution.State.UNAVAILABLE,
                            ChangeAttribution.derive(plan.taskDiffs(), stored()).state(),
                            "The attribution is unavailable"));
        }

        @Test
        @DisplayName("is one transaction: a crash after the journal is rolled forward to all of its writes")
        void crashAfterTheJournalLeavesAllWrites() {
            var held = hold(submission(first, snapshot(unplanned))
                    .ownCalls(List.of(CoreGenerators.ownCalls().next())).build(), JOB_ID);
            ScopeTransaction.StepHook hook = createMock(ScopeTransaction.StepHook.class);
            hook.after(eq(ScopeTransaction.Step.STAGE), anyInt());
            expectLastCall().anyTimes();
            hook.after(ScopeTransaction.Step.JOURNAL, 0);
            expectLastCall().andThrow(new IllegalStateException("crash after journal"));
            replay(hook);
            var acceptance = Acceptance.builder().task(held).planTasks(stored())
                    .ownCallContext(SubmitFixture.context()).at(at).build();
            var accept = new Accept(JOB_ID);

            assertThrows(IllegalStateException.class, () -> plan.committed(
                    transaction -> TaskSubmitVerification.settle(accept, transaction, plan.stores, acceptance),
                    hook), "The crash stops the commit after the journal");
            plan.recover();

            assertAll("After the recovery",
                    () -> assertEquals(Status.COMPLETED, plan.stored(FIRST).status(),
                            "The task status was rolled forward"),
                    () -> assertEquals(1, plan.taskDiffs().size(), "The task_diff row was rolled forward"),
                    () -> assertEquals(1, plan.decisions().size(), "The own call's record was rolled forward"),
                    () -> assertEquals(plan.decisions().getFirst().decisionId(),
                            plan.stored(FIRST).recordedOwnCalls().orElseThrow().getFirst().decisionId(),
                            "The task record names the record's id"),
                    () -> assertEquals(1, plan.stores.references().snapshot().orElseThrow().unplannedChanges()
                            .size(), "The unplanned change was rolled forward"));
            verify(hook);
        }

        @Test
        @DisplayName("is one transaction: a crash while staging leaves none of its writes")
        void crashWhileStagingLeavesNoWrite() {
            var held = hold(submission(first, snapshot(unplanned))
                    .ownCalls(List.of(CoreGenerators.ownCalls().next())).build(), JOB_ID);
            ScopeTransaction.StepHook hook = createMock(ScopeTransaction.StepHook.class);
            hook.after(ScopeTransaction.Step.STAGE, 0);
            expectLastCall().andThrow(new IllegalStateException("crash while staging"));
            replay(hook);
            var acceptance = Acceptance.builder().task(held).planTasks(stored())
                    .ownCallContext(SubmitFixture.context()).at(at).build();
            var accept = new Accept(JOB_ID);

            assertThrows(IllegalStateException.class, () -> plan.committed(
                    transaction -> TaskSubmitVerification.settle(accept, transaction, plan.stores, acceptance),
                    hook), "The crash stops the commit while staging");
            plan.recover();

            assertAll("After the recovery",
                    () -> assertEquals(held, plan.stored(FIRST), "The task is still held in progress"),
                    () -> assertTrue(plan.taskDiffs().isEmpty(), "No task_diff row was appended"),
                    () -> assertTrue(plan.decisions().isEmpty(), "No own call was recorded"),
                    () -> assertTrue(plan.stores.references().snapshot().orElseThrow().unplannedChanges().isEmpty(),
                            "No unplanned change was recorded"));
            verify(hook);
        }
    }
}
