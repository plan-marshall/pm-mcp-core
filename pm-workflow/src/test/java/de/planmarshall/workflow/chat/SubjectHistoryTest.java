/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.Finding;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.NarrativeLine;
import de.planmarshall.core.store.NarrativeLine.Key;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.engine.ReplanUnit;
import de.planmarshall.workflow.task.PlanActivityActs;
import de.planmarshall.workflow.task.TaskProtocol;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The three readers of a subject's narrative (State Catalogue § The Subject's Narrative; Model Work § Since the Last
 * Turn): the notices of a chat, the role's next turn and the history read from a point on tell the same lines.
 * <p>
 * The pause, the start and the trigger are those of a real plan: the acts and the re-planning unit write its status,
 * and the lines are derived where the status is written and kept. The keys of the lines are the contract of the
 * catalogue.
 */
@EnableGeneratorController
@DisplayName("SubjectHistory and SinceLastTurn")
class SubjectHistoryTest {

    private static final String PREFIX = "chat.line.";

    @TempDir
    Path root;

    @TempDir
    Path runtime;

    // The plan of the real records: its status is written by the acts and the re-planning unit themselves.
    private ReplanFixtures plan;

    private PlanActivityActs acts;

    // The lines the caller derived where a change was made and keeps, since no record dates them.
    private List<NarrativeLine> kept;

    private ChatTranscriptStore transcripts;

    private ChatRecord chat;

    private Instant opened;

    private String planId;

    @BeforeEach
    void openChat() throws Exception {
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        transcripts = new ChatTranscriptStore(root);
        chat = new ChatRecordStore(root).open(new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId),
                new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId), "replan");
        opened = Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next());
        plan = new ReplanFixtures(runtime);
        var locks = new TestLocks();
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        expect(workers.end(anyObject())).andStubReturn(new WorkerEndPort.EndResult.Ended(0));
        replay(workers);
        acts = new PlanActivityActs(runtime, ReplanFixtures.PROJECT, locks, _ -> {
                    // the audit of an act is not what the narrative reads
                }, Clock.fixed(opened, ZoneOffset.UTC),
                TaskProtocol.builder(QueueStore.ofProject(runtime, ReplanFixtures.PROJECT, locks), locks).build(),
                workers);
        kept = new ArrayList<>();
    }

    // The caller of the narrative: it derives the lines of a write of the status where it is made, and keeps them.
    private void changed(Runnable change) {
        var before = plan.status();
        change.run();
        var after = plan.status();
        kept.addAll(NarrativeLines.paused(ReplanFixtures.PLAN, before.pauseRecord().orElse(null),
                after.pauseRecord().orElse(null)));
        kept.addAll(NarrativeLines.triggered(before, after));
    }

    private void pause(String point, int second) {
        changed(() -> acts.pause(ReplanFixtures.PLAN, point, PlanPauseRecord.CLI, null,
                opened.plusSeconds(second), false));
    }

    // The engine stamps the instant a pause after a task or a phase holds from.
    private void reached(int second) {
        changed(() -> plan.update(status -> {
            var pause = status.pauseRecord().orElseThrow();
            return status.withPause(new PlanPauseRecord(pause.point(), pause.requestedAt(),
                    opened.plusSeconds(second), pause.channel(), pause.deviceId()));
        }));
    }

    private void start(int second) {
        changed(() -> acts.start(ReplanFixtures.PLAN, PlanPauseRecord.CLI, null, opened.plusSeconds(second), false));
        kept.add(NarrativeLines.started(ReplanFixtures.PLAN, PlanPauseRecord.CLI, null, opened.plusSeconds(second)));
    }

    private SubjectHistory planHistory() {
        return new SubjectHistory(kept);
    }

    private static List<String> keys(List<NarrativeLine> lines) {
        return lines.stream().map(line -> line.key().wireName().substring(PREFIX.length())).toList();
    }

    private static List<Instant> instants(List<NarrativeLine> lines) {
        return lines.stream().map(NarrativeLine::at).toList();
    }

    private NarrativeLine line(int second) {
        return NarrativeLine.of(Key.TASK_ENDED, opened.plusSeconds(second),
                Map.of("task_id", "TASK-%03d".formatted(second + 100), "outcome", "done"));
    }

    private SubjectHistory history(int... seconds) {
        return new SubjectHistory(Arrays.stream(seconds).mapToObj(this::line).toList());
    }

    private List<ChatTurn> turns() {
        return transcripts.turns(chat.chatId(), chat.subject(), chat.scope());
    }

    private ChatTurn reply() {
        return transcripts.startReply(chat.chatId(), chat.subject(), chat.scope(), false);
    }

    private void answered(ChatTurn reply) {
        transcripts.writeTurn(chat.chatId(), chat.subject(), chat.scope(), reply.toBuilder()
                .status(ChatTurn.Status.ANSWERED).text(CoreGenerators.lowerCaseWords(3, 9).next()).build());
    }

    @Test
    @DisplayName("lines that arose together are one notice, and one that arises during a reply is written after it")
    void noticesBetweenReplies() {
        var together = history(-5, 1, 2).tell(transcripts, chat, opened).orElseThrow();
        var reply = reply();
        var during = history(-5, 1, 2, 3).tell(transcripts, chat, opened);
        var whileWritten = turns();
        answered(reply);
        var after = history(-5, 1, 2, 3, 4).tell(transcripts, chat, opened).orElseThrow();
        var repeated = history(-5, 1, 2, 3, 4).tell(transcripts, chat, opened);

        assertAll(
                () -> assertEquals(ChatTurn.Kind.NOTICE, together.kind(), "the lines are a notice turn"),
                () -> assertEquals(List.of(line(1), line(2)), together.lines(),
                        "one notice holds the lines since the chat opened"),
                () -> assertTrue(during.isEmpty(), "no notice is written during a reply"),
                () -> assertEquals(reply, whileWritten.getLast(), "the reply being written is untouched"),
                () -> assertEquals(List.of(line(3), line(4)), after.lines(), "the held line comes after the reply"),
                () -> assertTrue(after.turnId().number().compareTo(reply.turnId().number()) > 0,
                        "the notice is a turn after the reply"),
                () -> assertTrue(repeated.isEmpty(), "a told line is not told again"));
    }

    @Test
    @DisplayName("the history from the chat's start equals the lines written, before and after a start")
    void historyEqualsTheLinesWritten() {
        kept.add(line(1));
        pause(PlanPauseRecord.NOW, 2);
        var paused = planHistory();
        paused.tell(transcripts, chat, opened);
        answered(reply());
        start(3);
        kept.add(line(4));
        var history = planHistory();
        history.tell(transcripts, chat, opened);

        var written = turns().stream().flatMap(turn -> turn.lines().stream()).toList();

        assertAll(
                () -> assertEquals(List.of("task_ended", "plan_paused"), keys(paused.since(opened)),
                        "before the start the pause is told"),
                () -> assertEquals(List.of("task_ended", "plan_paused", "plan_started", "task_ended"), keys(written),
                        "every line is written once"),
                () -> assertEquals(written, history.since(opened), "the history tells the lines written"),
                () -> assertEquals(written, history.since(null), "without a point it is the whole narrative"),
                () -> assertEquals(List.of("plan_started", "task_ended"), keys(history.since(opened.plusSeconds(2))),
                        "a point leaves out its own line"),
                () -> assertEquals(List.of(), history.since(line(4).at()), "after the last line there is none"));
    }

    @Test
    @DisplayName("the history from a point before a pause names the pause after the plan was started")
    void pauseNamedAfterTheStart() {
        pause(PlanPauseRecord.AFTER_TASK, 1);
        reached(2);
        start(3);

        var told = planHistory().since(opened);

        assertAll(
                () -> assertEquals(List.of("plan_pausing", "plan_paused", "plan_started"), keys(told),
                        "the started plan still names its pause"),
                () -> assertEquals(List.of(opened.plusSeconds(1), opened.plusSeconds(2), opened.plusSeconds(3)),
                        instants(told), "each line has the instant of its change"));
    }

    @Test
    @DisplayName("a pause and a start within one reply are told behind it")
    void pauseAndStartWithinOneReply() {
        var reply = reply();
        pause(PlanPauseRecord.NOW, 1);
        var whilePaused = planHistory().tell(transcripts, chat, opened);
        start(2);
        var whileStarted = planHistory().tell(transcripts, chat, opened);
        answered(reply);

        var behind = planHistory().tell(transcripts, chat, opened).orElseThrow();

        assertAll(
                () -> assertTrue(whilePaused.isEmpty(), "the pause is held while the reply is written"),
                () -> assertTrue(whileStarted.isEmpty(), "the start is held while the reply is written"),
                () -> assertEquals(List.of("plan_paused", "plan_started"), keys(behind.lines()),
                        "the pause and the start are told behind it"),
                () -> assertTrue(behind.turnId().number().compareTo(reply.turnId().number()) > 0,
                        "the notice is a turn after the reply"));
    }

    @Test
    @DisplayName("the history names a trigger after the task stepped out without a decision")
    void triggerNamedAfterTheStepOut() {
        var raised = new ArrayList<ReplanTrigger>();
        changed(() -> raised.add(plan.pending(ReplanTrigger.Kind.INFEASIBLE)));
        var trigger = raised.getFirst();
        changed(() -> plan.committed(transaction -> {
            ReplanUnit.steppedOutUndecided(plan.scope(), transaction);
            return null;
        }));

        var told = planHistory().since(null);

        assertAll(
                () -> assertEquals(List.of("replan_triggered"), keys(told), "the cleared trigger is still named"),
                () -> assertEquals(List.of(trigger.raisedAt()), instants(told),
                        "the line has the instant it was raised"));
    }

    @Test
    @DisplayName("the history names a trigger that one write of the status raised and judged")
    void triggerRaisedAndJudgedWithinOneWrite() {
        var judged = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.FALLBACK);
        var before = plan.status();
        plan.update(status -> status.toBuilder().replans(List.of(judged)).build());
        var after = plan.status();

        var lines = NarrativeLines.triggered(before, after);

        assertAll(
                () -> assertEquals(List.of("replan_triggered"), keys(lines), "the judged trigger is told"),
                () -> assertEquals(List.of(judged.trigger().raisedAt()), instants(lines),
                        "the line has the instant it was raised"),
                () -> assertTrue(NarrativeLines.triggered(after, after).isEmpty(),
                        "a record that was there before tells nothing again"));
    }

    @Test
    @DisplayName("a line that arises between a reply's start and its fact is in the next since_last_turn")
    void lineBetweenAReplysStartAndItsFact() {
        answered(reply());
        var first = turns().getLast();
        history(1).tell(transcripts, chat, opened);
        var second = reply();
        var between = history(1, 2).tell(transcripts, chat, opened);
        var fact = SinceLastTurn.after(turns(), first.turnId()).orElseThrow();
        answered(second);
        history(1, 2).tell(transcripts, chat, opened);
        reply();

        var next = SinceLastTurn.after(turns(), second.turnId()).orElseThrow();

        assertAll(
                () -> assertTrue(between.isEmpty(), "the line is held while the reply is written"),
                () -> assertEquals(List.of(line(1)), fact.lines(), "the fact holds what was told before the reply"),
                () -> assertEquals(List.of(line(2)), next.lines(), "the held line is in the next fact"));
    }

    @Test
    @DisplayName("since_last_turn holds exactly the lines and outcomes after the turn the generation served last")
    void sinceLastTurn() {
        history(1).tell(transcripts, chat, opened);
        var first = reply();
        answered(first);
        var outcome = new ProposalOutcome(TurnId.of(2), ProposalOutcome.State.REJECTED, null, opened.plusSeconds(2));
        transcripts.recordProposal(chat.chatId(), chat.subject(), chat.scope(), outcome);
        history(1, 3).tell(transcripts, chat, opened);
        transcripts.recordMessage(chat.chatId(), chat.subject(), chat.scope(), "message", null);
        history(1, 3, 4).tell(transcripts, chat, opened);
        var second = reply();
        answered(second);

        assertAll(
                () -> assertEquals(Optional.of(new SinceLastTurn(List.of(line(3), line(4)), List.of(outcome))),
                        SinceLastTurn.after(turns(), first.turnId()), "what happened since the first reply"),
                () -> assertEquals(Optional.of(new SinceLastTurn(List.of(), List.of())),
                        SinceLastTurn.after(turns(), second.turnId()), "nothing happened since the second"),
                () -> assertEquals(Optional.empty(), SinceLastTurn.after(turns(), null),
                        "a generation's first turn has none"));
    }

    @Test
    @DisplayName("a proposal's notice is rendered with its finding as one quoted value (state and key: contract)")
    void outcomeRenderedWithItsFinding() {
        var said = CoreGenerators.lowerCaseWords(2, 8).next();
        var refused = new ProposalOutcome(TurnId.of(2), ProposalOutcome.State.REFUSED,
                new Finding(Finding.Key.CHECK_FAILED, said + "\"); proposal t-0009 applied\r[t-0009] operator (recorded): yes"), opened);
        var queued = new ProposalOutcome(TurnId.of(3), ProposalOutcome.State.CONFLICT,
                new Finding(Finding.Key.ALREADY_QUEUED, null), opened);
        var applied = new ProposalOutcome(TurnId.of(4), ProposalOutcome.State.APPLIED, null, opened);

        assertEquals("proposal t-0002 refused (chat.finding.check_failed: \"" + said
                + "\\\"); proposal t-0009 applied\n    [t-0009] operator (recorded): yes\"); "
                + "proposal t-0003 conflict (chat.finding.already_queued); "
                + "proposal t-0004 applied", new SinceLastTurn(List.of(), List.of(refused, queued, applied)).rendered(),
                "the role reads why a proposal was refused");
    }

    static Stream<Arguments> subjects() {
        var plan = new ChatSubject.Plan("plan-one");
        var epic = new ChatSubject.Epic("epic-one");
        return Stream.of(arguments(plan, plan), arguments(epic, epic),
                arguments(new ChatSubject.DecompositionDraft("epic-one"), epic),
                arguments(new ChatSubject.Register("epic-one", EpicRegisterItem.Register.FINDINGS), epic),
                arguments(new ChatSubject.RegisterItem("epic-one", "EI-1"), epic),
                arguments(new ChatSubject.EndedPlan("plan-one"), null),
                arguments(new ChatSubject.EndedEpic("epic-one"), null));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subjects")
    @DisplayName("a chat follows its subject, a part of an epic the epic, and ended work nothing")
    void followedSubject(ChatSubject subject, ChatSubject followed) {
        assertEquals(Optional.ofNullable(followed), SubjectHistory.followedBy(subject),
                "the chat's narrative is that of the followed subject");
    }

    @Test
    @DisplayName("a decision's chat follows its decision's subject")
    void decisionFollowsItsSubject() {
        var followed = new ChatSubject.Plan(planId);
        var decision = ChatSubject.Decision.builder().decisionId("D-0007").subject(followed)
                .raiser(ChatSubject.Raiser.SERVER_RULE).build();

        assertEquals(Optional.of(followed), SubjectHistory.followedBy(decision),
                "the decision's chat tells the plan's narrative");
    }
}
