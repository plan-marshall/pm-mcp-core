/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * Each off-track signal holds at its threshold and not below it, a lowered threshold of a role artifact applies and a
 * raised one is refused (Model Work § A Worker Off Track).
 * <p>
 * The tool name, the file target and the submitted task id are generated; the thresholds, the signal and action names,
 * the fixed instant and the role artifact's own fields are the contracts.
 */
@EnableGeneratorController
@DisplayName("Off-track detector")
class OffTrackDetectorTest {

    private static final Instant AT = Instant.parse("2026-10-26T10:00:00Z");

    private final OffTrackDetector detector = new OffTrackDetector();

    private String tool;

    private String target;

    private String submittedTask;

    @BeforeEach
    void draw() {
        tool = RuntimeGenerators.words().next();
        target = Generators.letterStrings(1, 12).next() + ".java";
        submittedTask = "TASK-" + Generators.integers(1, 999).next();
    }

    static RoleArtifact role(Map<RoleArtifact.OffTrackSignal, RoleArtifact.OffTrackSetting> offTrack) {
        return new RoleArtifact(1, "implementer", "the implementer", RoleClass.WRITER,
                List.of("read_file", "pm_state"), "opencode", "model", new EffortValue("high"), RoleForm.FRESH, 1,
                List.of("skill://pm/implementation/SKILL.md"), null, 60, null, null, offTrack);
    }

    static ActivityEntry toolCall(int seq, String tool, String target) {
        return ActivityEntry.builder().seq(seq).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_CALL).tool(new ActivityEntry.Tool(tool, target)).at(AT).build();
    }

    static ActivityEntry turn(int seq, long totalTokens) {
        return ActivityEntry.builder().seq(seq).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TURN)
                .usage("{\"total_tokens\":" + totalTokens + "}")
                .at(AT).build();
    }

    ActivityEntry link(int seq) {
        return ActivityEntry.builder().seq(seq).attempt(1).source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.LINK)
                .link(new ActivityEntry.Link(ActivityEntry.LinkRelation.SUBMIT, submittedTask))
                .at(AT).build();
    }

    static ActivityEntry fileChanged(int seq, ActivityEntry.Source source, String path) {
        return ActivityEntry.builder().seq(seq).attempt(1).source(source)
                .kind(ActivityEntry.Kind.FILE_CHANGED).path(path).at(AT).build();
    }

    static ActivityEntry yieldLink(int seq, String submittedTask) {
        return ActivityEntry.builder().seq(seq).attempt(1).source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.LINK)
                .link(new ActivityEntry.Link(ActivityEntry.LinkRelation.YIELD, submittedTask))
                .at(AT).build();
    }

    private List<ActivitySignal> detect(List<ActivityEntry> entries, RoleArtifact role) {
        return detector.detect(1, entries, role, Set.of(), List.of());
    }

    private static ChangeLedgerRecord build(String worktreeSha, ChangeLedgerRecord.Outcome outcome,
            ChangeLedgerRecord.Expect expect, String... failedTests) {
        return ChangeLedgerRecord.builder()
                .kind(ChangeLedgerRecord.Kind.BUILD)
                .worktreeSha(worktreeSha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .outcome(outcome)
                .expect(expect)
                .failedTests(List.of(failedTests))
                .recordedAt(AT)
                .build();
    }

    /** A row whose digest is the ledger's wire value {@code unavailable}: no git measured it. */
    private static ChangeLedgerRecord unavailableBuild(String... failedTests) {
        return ChangeLedgerRecord.builder()
                .kind(ChangeLedgerRecord.Kind.BUILD)
                .worktreeSha("unavailable")
                .worktreeShaFailure(ChangeLedgerRecord.WorktreeShaFailure.builder()
                        .command(List.of("git", "rev-parse", "HEAD"))
                        .failure(ChangeLedgerRecord.WorktreeShaFailure.FailureKind.EXIT_CODE)
                        .exitCode(1)
                        .build())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                .outcome(ChangeLedgerRecord.Outcome.FAILED)
                .failedTests(List.of(failedTests))
                .recordedAt(AT)
                .build();
    }

    @Test
    @DisplayName("repeating holds at its lowered threshold and not below it")
    void repeating() {
        var role = role(Map.of(RoleArtifact.OffTrackSignal.REPEATING,
                new RoleArtifact.OffTrackSetting(3.0, RoleArtifact.OffTrackAction.NUDGE)));
        var three = List.of(toolCall(1, tool, target), toolCall(2, tool, target),
                toolCall(3, tool, target));
        var two = three.subList(0, 2);

        assertAll(
                () -> assertEquals(1, detect(three, role).size(), "the three repeats raise one signal"),
                () -> assertEquals(RoleArtifact.OffTrackSignal.REPEATING, detect(three, role).getFirst().signal(),
                        "the raised signal is repeating"),
                () -> assertEquals(RoleArtifact.OffTrackAction.NUDGE, detect(three, role).getFirst().action(),
                        "the action of the artifact is nudge"),
                () -> assertEquals(3.0, detect(three, role).getFirst().measurement(),
                        "the measurement is the third repeat"),
                () -> assertTrue(detect(two, role).isEmpty(), "two repeats stay below the threshold"));
    }

    @Test
    @DisplayName("a model_differs entry raises no signal and changes none of the others")
    void modelDiffersRaisesNoSignal() {
        var role = role(Map.of(
                RoleArtifact.OffTrackSignal.REPEATING,
                new RoleArtifact.OffTrackSetting(3.0, RoleArtifact.OffTrackAction.SHOW)));
        var plain = List.of(toolCall(1, tool, target), toolCall(2, tool, target), toolCall(3, tool, target));
        var launch = "launch-" + RuntimeGenerators.words().next();
        var served = "served-" + RuntimeGenerators.words().next();
        var withModel = new ArrayList<>(plain);
        withModel.add(ActivityEntry.builder().seq(4).attempt(1).source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                .launchModel(launch)
                .servedModel(served)
                .at(AT).build());

        assertEquals(detect(plain, role), detect(withModel, role),
                "a model_differs entry raises no signal");
    }

    @Test
    @DisplayName("a write of the target or a failed result breaks a repeating run")
    void repeatingBreaks() {
        var role = role(Map.of(RoleArtifact.OffTrackSignal.REPEATING,
                new RoleArtifact.OffTrackSetting(2.0, RoleArtifact.OffTrackAction.SHOW)));
        var written = new ArrayList<>(List.of(toolCall(1, tool, target)));
        written.add(ActivityEntry.builder().seq(2).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.FILE_CHANGED).path(target).at(AT).build());
        written.add(toolCall(3, tool, target));

        var failed = new ArrayList<>(List.of(toolCall(1, tool, target)));
        failed.add(ActivityEntry.builder().seq(2).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_RESULT).result(new ActivityEntry.Result(10, true)).at(AT).build());
        failed.add(toolCall(3, tool, target));

        assertAll(
                () -> assertTrue(detect(written, role).isEmpty(), "a write of the target breaks the run"),
                () -> assertTrue(detect(failed, role).isEmpty(), "a failed result breaks the run"));
    }

    @Test
    @DisplayName("no_progress counts the turns since the last link of the task")
    void noProgress() {
        var role = role(Map.of(RoleArtifact.OffTrackSignal.NO_PROGRESS,
                new RoleArtifact.OffTrackSetting(5.0, RoleArtifact.OffTrackAction.SHOW)));
        var five = List.of(turn(1, 10), turn(2, 10), turn(3, 10), turn(4, 10), turn(5, 10));
        var reset = List.of(turn(1, 10), turn(2, 10), link(3), turn(4, 10), turn(5, 10), turn(6, 10),
                turn(7, 10));

        assertAll(
                () -> assertEquals(5.0, detect(five, role).getFirst().measurement(), "five turns measure five"),
                () -> assertTrue(detect(reset, role).isEmpty(), "the link resets the turn count"));
    }

    @Test
    @DisplayName("failing_again counts failed builds of one signature at different digests")
    void failingAgain() {
        var sha1 = "1".repeat(64);
        var sha2 = "2".repeat(64);
        var sha3 = "3".repeat(64);
        var one = "src/A.java#testA";
        var two = "src/B.java#testB";
        var fired = List.of(build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one, two),
                build(sha2, ChangeLedgerRecord.Outcome.FAILED, null, one, two),
                build(sha3, ChangeLedgerRecord.Outcome.FAILED, null, one, two));
        var role = role(Map.of(RoleArtifact.OffTrackSignal.FAILING_AGAIN,
                new RoleArtifact.OffTrackSetting(3.0, RoleArtifact.OffTrackAction.SHOW)));
        var signals = detector.detect(1, List.of(), role, Set.of(), fired);

        assertAll(
                () -> assertEquals(3.0, OffTrackDetector.failingAgain(fired),
                        "three failed builds of one signature measure three"),
                () -> assertEquals(RoleArtifact.OffTrackSignal.FAILING_AGAIN, signals.getFirst().signal(),
                        "the firing fixture raises failing_again"),
                () -> assertEquals(3.0, signals.getFirst().measurement(), "the measurement is three"));
    }

    @Test
    @DisplayName("the same failed tests at digests A, B, A count three failed builds")
    void failingAgainCountsAReturningDigest() {
        var identity = RuntimeGenerators.words().next() + "." + RuntimeGenerators.words().next()
                + "#" + RuntimeGenerators.words().next();
        var a = "a".repeat(64);
        var b = "b".repeat(64);
        var builds = List.of(build(a, ChangeLedgerRecord.Outcome.FAILED, null, identity),
                build(b, ChangeLedgerRecord.Outcome.FAILED, null, identity),
                build(a, ChangeLedgerRecord.Outcome.FAILED, null, identity));

        assertEquals(3.0, OffTrackDetector.failingAgain(builds),
                "a digest that returns after another is another failed build");
    }

    @Test
    @DisplayName("two unavailable digests never count as one digest")
    void failingAgainTreatsUnavailableDigestsAsDistinct() {
        var one = "src/A.java#testA";
        var unavailable = List.of(unavailableBuild(one), unavailableBuild(one), unavailableBuild(one));
        var mixed = List.of(build("1".repeat(64), ChangeLedgerRecord.Outcome.FAILED, null, one),
                unavailableBuild(one),
                build("2".repeat(64), ChangeLedgerRecord.Outcome.FAILED, null, one));
        var other = "src/B.java#testB";
        // A, B, A: the latest build's signature is A, the build before it is B, so only the latest continues the run.
        var alternating = List.of(build("1".repeat(64), ChangeLedgerRecord.Outcome.FAILED, null, one),
                build("2".repeat(64), ChangeLedgerRecord.Outcome.FAILED, null, other),
                build("3".repeat(64), ChangeLedgerRecord.Outcome.FAILED, null, one));

        assertAll(
                () -> assertEquals(3.0, OffTrackDetector.failingAgain(unavailable),
                        "three unavailable digests are three digests"),
                () -> assertEquals(3.0, OffTrackDetector.failingAgain(mixed),
                        "an unavailable digest differs from a real one"),
                () -> assertEquals(1.0, OffTrackDetector.failingAgain(alternating),
                        "the other signature between two A rows stops the count"),
                () -> assertFalse(OffTrackDetector.sameDigest("unavailable", "unavailable"),
                        "an unavailable digest never equals another"),
                () -> assertFalse(OffTrackDetector.sameDigest("unavailable", "1".repeat(64)),
                        "an unavailable digest is no real digest"));
    }

    @Test
    @DisplayName("failing_again stops at another failure signature or a succeeded build")
    void failingAgainStopsAtSignatureAndSuccess() {
        var sha1 = "1".repeat(64);
        var sha2 = "2".repeat(64);
        var sha3 = "3".repeat(64);
        var one = "src/A.java#testA";
        var two = "src/B.java#testB";
        var other = "src/C.java#testC";
        var otherSignature = List.of(build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one, two),
                build(sha2, ChangeLedgerRecord.Outcome.FAILED, null, one, two),
                build(sha3, ChangeLedgerRecord.Outcome.FAILED, null, other));
        var succeeded = List.of(build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one),
                build(sha2, ChangeLedgerRecord.Outcome.SUCCEEDED, null, one),
                build(sha3, ChangeLedgerRecord.Outcome.FAILED, null, one));

        assertAll(
                () -> assertTrue(OffTrackDetector.failingAgain(otherSignature) < 3,
                        "another signature stops the count"),
                () -> assertTrue(OffTrackDetector.failingAgain(succeeded) < 3,
                        "a succeeded build stops the count"));
    }

    @Test
    @DisplayName("failing_again stops at expect-red, the same digest and an unparsed failure")
    void failingAgainStopsAtRedDigestAndUnparsed() {
        var sha1 = "1".repeat(64);
        var sha2 = "2".repeat(64);
        var sha3 = "3".repeat(64);
        var one = "src/A.java#testA";
        var expectedRed = List.of(build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one),
                build(sha2, ChangeLedgerRecord.Outcome.FAILED, ChangeLedgerRecord.Expect.RED, one),
                build(sha3, ChangeLedgerRecord.Outcome.FAILED, null, one));
        var sameDigest = List.of(build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one),
                build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one),
                build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one));
        var unparsed = List.of(build(sha1, ChangeLedgerRecord.Outcome.FAILED, null, one),
                build(sha2, ChangeLedgerRecord.Outcome.FAILED_UNPARSED, null),
                build(sha3, ChangeLedgerRecord.Outcome.FAILED, null, one));

        assertAll(
                () -> assertTrue(OffTrackDetector.failingAgain(expectedRed) < 3,
                        "an expect-red run starts the counting again"),
                () -> assertTrue(OffTrackDetector.failingAgain(sameDigest) < 3,
                        "a build at the previous digest is not counted"),
                () -> assertTrue(OffTrackDetector.failingAgain(unparsed) < 3,
                        "a build without located failures stops the count"));
    }

    @Test
    @DisplayName("a runtime-observed write of the target breaks a repeating run too")
    void runtimeWriteBreaksRepeating() {
        var role = role(Map.of(RoleArtifact.OffTrackSignal.REPEATING,
                new RoleArtifact.OffTrackSetting(2.0, RoleArtifact.OffTrackAction.SHOW)));
        var written = new ArrayList<>(List.of(toolCall(1, tool, target)));
        written.add(fileChanged(2, ActivityEntry.Source.RUNTIME, target));
        written.add(toolCall(3, tool, target));

        assertTrue(detect(written, role).isEmpty(), "a runtime-observed write breaks the run");
    }

    @Test
    @DisplayName("edit_churn counts one path's changes without a build between them")
    void editChurn() {
        var role = role(Map.of(RoleArtifact.OffTrackSignal.EDIT_CHURN,
                new RoleArtifact.OffTrackSetting(4.0, RoleArtifact.OffTrackAction.SHOW)));
        // another path by construction: a second generated name can equal the first
        var other = Generators.letterStrings(1, 12).next() + "-" + target;
        var four = List.of(fileChanged(1, ActivityEntry.Source.RUNTIME, target),
                fileChanged(2, ActivityEntry.Source.RUNTIME, target),
                fileChanged(3, ActivityEntry.Source.HARNESS, target),
                fileChanged(4, ActivityEntry.Source.RUNTIME, target));
        var three = four.subList(0, 3);
        var built = new ArrayList<>(three);
        built.add(toolCall(4, "pm_build", null));
        built.addAll(List.of(fileChanged(5, ActivityEntry.Source.RUNTIME, target),
                fileChanged(6, ActivityEntry.Source.RUNTIME, target),
                fileChanged(7, ActivityEntry.Source.RUNTIME, target)));
        var spread = new ArrayList<>(three);
        spread.addAll(List.of(fileChanged(4, ActivityEntry.Source.RUNTIME, other),
                fileChanged(5, ActivityEntry.Source.RUNTIME, other),
                fileChanged(6, ActivityEntry.Source.RUNTIME, other)));
        // Four changes before the yield reach the threshold: the reset must clear the maximum, not only the counts.
        var yielded = new ArrayList<>(four);
        yielded.add(yieldLink(5, submittedTask));
        yielded.addAll(List.of(fileChanged(6, ActivityEntry.Source.RUNTIME, target),
                fileChanged(7, ActivityEntry.Source.RUNTIME, target),
                fileChanged(8, ActivityEntry.Source.RUNTIME, target)));

        var holding = detect(four, role);
        assertAll(
                () -> assertEquals(4.0, holding.getFirst().measurement(), "four changes of one path measure four"),
                () -> assertEquals(RoleArtifact.OffTrackSignal.EDIT_CHURN, holding.getFirst().signal(),
                        "the raised signal is edit_churn"),
                () -> assertTrue(detect(three, role).isEmpty(), "three changes stay below the threshold"),
                () -> assertTrue(detect(built, role).isEmpty(), "a pm_build call starts the counting again"),
                () -> assertTrue(detect(spread, role).isEmpty(), "a different file is counted on its own"),
                () -> assertTrue(detect(yielded, role).isEmpty(), "another plan task starts the counting again"));
    }

    @Test
    @DisplayName("an edit_churn of an earlier attempt of the same plan task is not raised again")
    void editChurnSpansAttempts() {
        var signal = ActivityEntry.builder().seq(1).attempt(1).source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.SIGNAL)
                .signal(new ActivityEntry.Signal(QueueTaskRecord.SignalName.EDIT_CHURN,
                        QueueTaskRecord.SignalAction.RESTART))
                .at(AT).build();
        var later = ActivityEntry.builder().seq(2).attempt(2).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_CALL).tool(new ActivityEntry.Tool(tool, target)).at(AT).build();
        var yieldEntry = yieldLink(3, submittedTask);
        var ruled = later.toBuilder().seq(4).build();

        assertAll(
                () -> assertTrue(OffTrackDetector.raisedOf(List.of(signal, later), 2)
                                .contains(RoleArtifact.OffTrackSignal.EDIT_CHURN),
                        "the earlier attempt's edit_churn still holds"),
                () -> assertFalse(OffTrackDetector.raisedOf(List.of(signal, yieldEntry, ruled), 2)
                                .contains(RoleArtifact.OffTrackSignal.EDIT_CHURN),
                        "a yield starts a new plan task's counting"));
    }

    @Test
    @DisplayName("failing_again spans attempts and agent_started is no role signal")
    void failingAgainSpansAttemptsAndAgentStartedHasNoRoleSignal() {
        var failing = ActivityEntry.builder().seq(1).attempt(1).source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.SIGNAL)
                .signal(new ActivityEntry.Signal(QueueTaskRecord.SignalName.FAILING_AGAIN,
                        QueueTaskRecord.SignalAction.RESTART))
                .at(AT).build();
        var agent = ActivityEntry.builder().seq(2).attempt(1).source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.SIGNAL)
                .signal(new ActivityEntry.Signal(QueueTaskRecord.SignalName.AGENT_STARTED,
                        QueueTaskRecord.SignalAction.RESTART))
                .at(AT).build();

        assertAll(
                () -> assertTrue(OffTrackDetector.raisedOf(List.of(failing), 2)
                                .contains(RoleArtifact.OffTrackSignal.FAILING_AGAIN),
                        "the earlier attempt's failing_again still holds"),
                () -> assertTrue(OffTrackDetector.raisedOf(List.of(agent), 1).isEmpty(),
                        "agent_started has no role-artifact signal"));
    }

    @Test
    @DisplayName("failing_again has no entry-derived measurement and the task facts need their builds")
    void failingAgainMeasurementAndTaskFacts() {
        var artifact = role(Map.of());
        var raised = Set.<RoleArtifact.OffTrackSignal>of();

        assertAll(
                () -> assertEquals(-1.0,
                        OffTrackDetector.measurement(RoleArtifact.OffTrackSignal.FAILING_AGAIN, List.of()),
                        "failing_again has no entry-derived measurement"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WorkerTaskActivity.TaskActivity(1, artifact, raised, null),
                        "the task facts need their build list"));
    }

    @Test
    @DisplayName("a signal already raised on the attempt is not raised again")
    void oncePerAttempt() {
        var role = role(Map.of(RoleArtifact.OffTrackSignal.NO_PROGRESS,
                new RoleArtifact.OffTrackSetting(5.0, RoleArtifact.OffTrackAction.SHOW)));
        var entries = List.of(turn(1, 10), turn(2, 10), turn(3, 10), turn(4, 10), turn(5, 10));

        assertTrue(detector.detect(1, entries, role, Set.of(RoleArtifact.OffTrackSignal.NO_PROGRESS), List.of()).isEmpty(),
                "a raised signal is not raised on the same attempt");
        assertTrue(detector.detect(2, entries, role, Set.of(), List.of()).isEmpty(),
                "a fresh attempt has not raised the signal");
    }

    @Test
    @DisplayName("the default action is show and the compiled threshold applies without a setting")
    void defaults() {
        var role = role(Map.of());
        var entries = new ArrayList<ActivityEntry>();
        for (var index = 1; index <= RoleArtifact.OffTrackSignal.NO_PROGRESS.compiledThreshold(); index++) {
            entries.add(turn(index, 1));
        }

        var signals = detector.detect(1, entries, role, Set.of(), List.of());

        assertAll(
                () -> assertEquals(RoleArtifact.OffTrackAction.SHOW, signals.getFirst().action(),
                        "the default action is show"),
                () -> assertEquals(RoleArtifact.OffTrackSignal.NO_PROGRESS.compiledThreshold(),
                        signals.getFirst().threshold(), "the compiled threshold is the signal threshold"));
    }

    @Test
    @DisplayName("a raised threshold of a role artifact is refused")
    void raisedThresholdRefused() {
        var raised = new RoleArtifact.OffTrackSetting(
                RoleArtifact.OffTrackSignal.NO_PROGRESS.compiledThreshold() + 1,
                RoleArtifact.OffTrackAction.SHOW);

        assertThrows(IllegalArgumentException.class,
                () -> raised.effectiveThreshold(RoleArtifact.OffTrackSignal.NO_PROGRESS),
                "a raised threshold is refused");
    }
}
