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

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.Finding;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatReadBack.Answer;
import de.planmarshall.workflow.chat.ChatReadBack.Proposal;
import de.planmarshall.workflow.chat.ChatReadBack.State;
import de.planmarshall.workflow.chat.ProposalWindow.PausePort;
import de.planmarshall.workflow.engine.ReplanApply;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.primitive.ChatApplyPrimitive.ApplyPort;
import de.planmarshall.workflow.primitive.ChatApplyPrimitive.ApplyResult;

/**
 * The states a proposal takes and the notice that tells each (State Catalogue § A Proposal's States): accepted,
 * applied, refused, rejected, lapsed and conflict, a replaced proposal that is never in conflict, and another subject's
 * refusal. The transcript store is the real one; the ports are EasyMock mocks. The state names and the finding keys are
 * the contract of the catalogue.
 */
@EnableGeneratorController
@DisplayName("The states of a proposal")
class ProposalStatesTest {

    private static final ProposalBase BASE = new ProposalBase(2, 1);

    @TempDir
    Path root;

    private final Instant now = Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next());

    private final AtomicReference<QueuedRevision> queued = new AtomicReference<>();

    private String planId;

    private ChatTranscriptStore store;

    private ChatId chatId;

    private ChatReadBack chat;

    private PausePort pause;

    private ProposalWindow window;

    @BeforeEach
    void openPlan() throws Exception {
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        store = new ChatTranscriptStore(root);
        chatId = CoreGenerators.chatIds().next();
        chat = readBack(chatId);
        pause = createStrictMock(PausePort.class);
        window = new ProposalWindow(planId, _ -> Optional.ofNullable(queued.get()), pause);
    }

    private ChatRecord.Subject subject() {
        return new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId);
    }

    private ChatRecord.Scope scope() {
        return new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId);
    }

    private ChatReadBack readBack(ChatId id) {
        return new ChatReadBack(store, id, subject(), scope(), Clock.fixed(now, ZoneOffset.UTC));
    }

    private static String change() {
        return Generators.letterStrings(8, 40).next();
    }

    private Proposal proposed(int turn) {
        return window.propose(chatId, chat, TurnId.of(turn), change(), BASE, null);
    }

    private Proposal accepted(int turn) {
        var proposal = proposed(turn);
        assertInstanceOf(Answer.Accepted.class, window.accept(chatId, chat, proposal.proposalId()),
                "the accept of the proposal is taken");
        return proposal;
    }

    private QueuedRevision revision(int turn) {
        return QueuedRevision.builder().chatId(chatId.value()).turnId(TurnId.of(turn).value())
                .subject(new QueuedRevision.Subject(QueuedRevision.SubjectKind.PLAN, planId))
                .applies(QueuedRevision.Applies.afterTask("TASK-001")).build();
    }

    private static PlanChatApply.Refused refusal(Finding finding) {
        return refusal("check", finding);
    }

    private static PlanChatApply.Refused refusal(String check, Finding finding) {
        return PlanChatApply.Refused.builder().code("code").check(check).detail("a detail").finding(finding).build();
    }

    private State state(Proposal proposal) {
        return chat.proposal(proposal.proposalId()).orElseThrow().state();
    }

    private List<ProposalOutcome> told(ChatId id) {
        return store.turns(id, subject(), scope()).stream().filter(turn -> turn.kind() == ChatTurn.Kind.NOTICE)
                .map(ChatTurn::proposal).filter(Objects::nonNull).toList();
    }

    private ProposalOutcome outcome(int turn, ProposalOutcome.State state, Finding finding) {
        return new ProposalOutcome(TurnId.of(turn), state, finding, now);
    }

    private static Finding checkFailed(String text) {
        return new Finding(Finding.Key.CHECK_FAILED, text);
    }

    private static Finding lapsed() {
        return new Finding(Finding.Key.LAPSED, null);
    }

    /** What the plan's status tells after the daemon stopped between its write and the notice of the chat. */
    @Nested
    @DisplayName("after a restart")
    class Reconciled {

        private WorkflowStatus status(String phase, String state) {
            return ReplanFixtures.status(phase, state);
        }

        private WorkflowStatus applied(int turn) {
            var replan = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR);
            var origin = ReplanRecord.Chat.builder().queueTaskId(replan.chat().queueTaskId())
                    .channel(ReplanRecord.Chat.Channel.CLI).chatId(chatId).turnId(TurnId.of(turn)).build();
            return status("phase-5-execute", "execute.second").toBuilder()
                    .replans(List.of(replan.toBuilder().chat(origin).build())).build();
        }

        private void queuedAndStopped() {
            chat.queued(accepted(1).proposalId());
        }

        private List<ProposalOutcome> reconciled(WorkflowStatus status) {
            var restarted = readBack(chatId);
            restarted.reconciled(status);
            restarted.reconciled(status);
            return told(chatId);
        }

        @Test
        @DisplayName("a revision whose plan left the window is told as lapsed, once")
        void lapsedWhileStopped() {
            queuedAndStopped();

            assertEquals(List.of(outcome(1, ProposalOutcome.State.ACCEPTED, null),
                            outcome(1, ProposalOutcome.State.LAPSED, lapsed())),
                    reconciled(status("phase-6-finalize", "finalize.hand-back")), "the lapse is told after the start");
        }

        // The states are those of the post-run band in the State Catalogue.
        @ParameterizedTest(name = "at {0}")
        @ValueSource(strings = {"finalize.next-step", "finalize.record-metrics"})
        @DisplayName("a revision that lapsed at the hand-back is told as lapsed after a restart, never as refused")
        void lapsedBehindTheHandBack(String state) {
            queuedAndStopped();

            assertEquals(List.of(outcome(1, ProposalOutcome.State.ACCEPTED, null),
                            outcome(1, ProposalOutcome.State.LAPSED, lapsed())),
                    reconciled(status("phase-6-finalize", state).toBuilder().postRunOnly(true).build()),
                    "the lapse is told in the post-run band");
        }

        @Test
        @DisplayName("a revision the re-planning records name is told as applied")
        void appliedWhileStopped() {
            queuedAndStopped();

            assertEquals(outcome(1, ProposalOutcome.State.APPLIED, null), reconciled(applied(1)).getLast(),
                    "the apply is told after the start");
        }

        @Test
        @DisplayName("a revision applied while a reply held both notices is told as applied")
        void appliedWithNothingTold() {
            assertEquals(List.of(outcome(1, ProposalOutcome.State.APPLIED, null)), reconciled(applied(1)),
                    "the re-planning record tells the apply");
        }

        @Test
        @DisplayName("a revision taken from the queue within the window, and not applied, is told as refused")
        void refusedWhileStopped() {
            queuedAndStopped();

            var told = reconciled(applied(2)).getLast();

            assertAll(
                    () -> assertEquals(ProposalOutcome.State.REFUSED, told.state(), "the refusal is told once"),
                    () -> assertEquals(Finding.Key.CHECK_FAILED, told.finding().key(), "the finding names a check"));
        }

        @Test
        @DisplayName("a revision still queued stays accepted, and is told so where its notice was lost")
        void stillQueued() {
            var waiting = status("phase-5-execute", "execute.first").toBuilder().queuedRevision(revision(1)).build();

            assertEquals(List.of(outcome(1, ProposalOutcome.State.ACCEPTED, null)), reconciled(waiting),
                    "the accepted revision is told once");
        }

        @Test
        @DisplayName("the revision of another chat and an outcome told already owe this chat nothing")
        void nothingOwed() {
            chat.queued(accepted(1).proposalId());
            chat.settled(revision(1), new PlanChatApply.Lapsed(revision(1)));
            var before = told(chatId);
            var other = ReplanFixtures.queued();

            assertEquals(before, reconciled(status("phase-5-execute", "execute.first").toBuilder()
                    .queuedRevision(other).build()), "nothing more is told");
        }
    }

    @Nested
    @DisplayName("lapsed")
    class Lapsed {

        @Test
        @DisplayName("an open proposal lapses when the plan leaves its window, and the notice says so")
        void openProposalLapses() {
            var proposal = proposed(1);

            var left = window.windowLeft();

            assertAll(
                    () -> assertEquals(State.LAPSED, state(proposal), "the open proposal lapsed"),
                    () -> assertEquals(List.of(outcome(1, ProposalOutcome.State.LAPSED, lapsed())), told(chatId),
                            "one notice tells the lapse"),
                    () -> assertEquals(List.of(chatId), left, "the window of the chat was open"),
                    () -> assertFalse(window.isOpen(chatId), "the window is closed"),
                    () -> assertInstanceOf(Answer.Refused.class, chat.accept(proposal.proposalId()),
                            "a lapsed proposal is not accepted"));
        }

        @Test
        @DisplayName("an accepted revision lapses when the plan leaves the window before its boundary")
        void acceptedRevisionLapses() {
            var proposal = accepted(1);
            window.queuedAfterAccept(chatId, chat, proposal.proposalId());

            chat.settled(revision(1), new PlanChatApply.Lapsed(revision(1)));

            assertAll(
                    () -> assertEquals(State.LAPSED, state(proposal), "the accepted revision lapsed"),
                    () -> assertEquals(List.of(outcome(1, ProposalOutcome.State.ACCEPTED, null),
                                    outcome(1, ProposalOutcome.State.LAPSED, lapsed())), told(chatId),
                            "the accept and the lapse are told"));
        }

        @Test
        @DisplayName("an accept the plan's apply path refuses as lapsed leaves the proposal lapsed, not refused")
        void refusedAsLapsed() {
            var proposal = accepted(1);

            window.refusedAfterAccept(chatId, chat, proposal.proposalId(), refusal(lapsed()));

            assertAll(
                    () -> assertEquals(State.LAPSED, state(proposal), "the open proposal has lapsed"),
                    () -> assertFalse(window.isOpen(chatId), "the window is closed"));
        }

        @Test
        @DisplayName("the plan's end lapses the open proposals of every chat")
        void planEndLapses() {
            var otherChat = CoreGenerators.chatIds().next();
            var other = readBack(otherChat);
            proposed(1);
            window.propose(otherChat, other, TurnId.of(4), change(), BASE, null);

            window.planEnded();

            assertAll(
                    () -> assertEquals(List.of(outcome(1, ProposalOutcome.State.LAPSED, lapsed())), told(chatId),
                            "the first chat is told"),
                    () -> assertEquals(List.of(outcome(4, ProposalOutcome.State.LAPSED, lapsed())), told(otherChat),
                            "the second chat is told"));
        }

        @Test
        @DisplayName("a pause chosen with the proposal is released, and the plan back in its window takes a proposal")
        void pauseIsReleased() {
            var origin = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR).chat();
            expect(pause.pause(planId, origin)).andReturn(true);
            pause.start(planId, origin);
            replay(pause);
            window.propose(chatId, chat, TurnId.of(1), change(), BASE, origin);

            window.windowLeft();
            proposed(2);

            verify(pause);
            assertTrue(window.isOpen(chatId), "the later proposal opened a window");
        }

        @Test
        @DisplayName("a revision queued before a restart is told once by its turn, though no proposal is held")
        void toldAfterARestart() {
            var afterRestart = readBack(chatId);
            var again = readBack(chatId);

            afterRestart.settled(revision(3), new PlanChatApply.Lapsed(revision(3)));
            again.settled(revision(3), new PlanChatApply.Lapsed(revision(3)));

            assertEquals(List.of(outcome(3, ProposalOutcome.State.LAPSED, lapsed())), told(chatId),
                    "the lapse is told exactly once");
        }
    }

    @Nested
    @DisplayName("refused, applied and rejected")
    class Settled {

        @Test
        @DisplayName("an accepted revision that fails its guards at the boundary is refused with the finding")
        void refusedAtTheBoundary() {
            var text = change();
            var proposal = accepted(1);
            window.queuedAfterAccept(chatId, chat, proposal.proposalId());

            chat.settled(revision(1), refusal(checkFailed(text)));
            chat.settled(revision(1), refusal(checkFailed(text)));

            assertAll(
                    () -> assertEquals(State.REFUSED, state(proposal), "the proposal is refused"),
                    () -> assertEquals(outcome(1, ProposalOutcome.State.REFUSED, checkFailed(text)),
                            told(chatId).getLast(), "the notice carries the finding"),
                    () -> assertEquals(2, told(chatId).size(), "the accept and one refusal are told"));
        }

        @Test
        @DisplayName("a boundary that finds no queued revision tells nothing and refuses no proposal")
        void nothingQueuedAtTheBoundary() {
            var proposal = accepted(1);
            window.queuedAfterAccept(chatId, chat, proposal.proposalId());
            var before = told(chatId);
            var nothing = refusal(ReplanApply.REVISION_NOT_QUEUED, checkFailed(change()));

            chat.settled(revision(1), nothing);
            readBack(chatId).settled(revision(3), nothing);

            assertAll(
                    () -> assertEquals(State.ACCEPTED, state(proposal), "the proposal stays accepted"),
                    () -> assertEquals(before, told(chatId), "no notice tells a refusal"));
        }

        @Test
        @DisplayName("a revision that lapsed is not refused afterwards: lapsed stays")
        void lapsedStays() {
            var proposal = accepted(1);
            chat.settled(revision(1), new PlanChatApply.Lapsed(revision(1)));

            chat.settled(revision(1), refusal(checkFailed("a check failed")));
            window.refusedAfterAccept(chatId, chat, proposal.proposalId(), refusal(checkFailed("a check failed")));

            assertAll(
                    () -> assertEquals(State.LAPSED, state(proposal), "the lapse wins over the refusal"),
                    () -> assertEquals(List.of(outcome(1, ProposalOutcome.State.LAPSED, lapsed())), told(chatId),
                            "no notice contradicts the lapse"));
        }

        @Test
        @DisplayName("what a boundary told stays after a restart: the lapse of the same advance tells nothing more")
        void toldOutcomeStaysAfterARestart() {
            accepted(1);
            chat.settled(revision(1), refusal(checkFailed("a check failed")));
            var before = told(chatId);

            chat.settled(revision(1), new PlanChatApply.Lapsed(revision(1)));
            readBack(chatId).settled(revision(1), new PlanChatApply.Lapsed(revision(1)));

            assertAll(
                    () -> assertEquals(ProposalOutcome.State.REFUSED, before.getLast().state(), "the refusal is told once"),
                    () -> assertEquals(before, told(chatId), "no second outcome is told"));
        }

        @Test
        @DisplayName("an applied revision is told as applied")
        void applied() {
            var proposal = accepted(1);
            chat.queued(proposal.proposalId());

            chat.applied(proposal.proposalId());

            assertAll(
                    () -> assertEquals(State.APPLIED, state(proposal), "the proposal is applied"),
                    () -> assertEquals(outcome(1, ProposalOutcome.State.APPLIED, null), told(chatId).getLast(),
                            "the notice tells the apply"));
        }

        @Test
        @DisplayName("a rejected proposal is told as rejected")
        void rejected() {
            var proposal = proposed(1);

            window.reject(chatId, chat, proposal.proposalId());

            assertEquals(List.of(outcome(1, ProposalOutcome.State.REJECTED, null)), told(chatId),
                    "the notice tells the reject");
        }

        @Test
        @DisplayName("an apply path that failed with an exception leaves the proposal refused and the window closed")
        void failedApplyPath() {
            var proposal = accepted(1);

            window.failedAfterAccept(chatId, chat, proposal.proposalId());

            assertAll(
                    () -> assertEquals(State.REFUSED, state(proposal), "the proposal is refused"),
                    () -> assertFalse(window.isOpen(chatId), "the window is closed"));
        }

        @Test
        @DisplayName("the notice of a state taken during a reply is written after the reply")
        void heldDuringAReply() {
            var proposal = proposed(1);
            var reply = store.startReply(chatId, subject(), scope(), false);
            window.reject(chatId, chat, proposal.proposalId());
            var during = told(chatId);
            store.writeTurn(chatId, subject(), scope(),
                    reply.toBuilder().status(ChatTurn.Status.ANSWERED).text(change()).build());

            var complete = chat.tellHeld();

            assertAll(
                    () -> assertEquals(List.of(), during, "nothing is told during the reply"),
                    () -> assertTrue(complete, "every held outcome is told"),
                    () -> assertEquals(1, told(chatId).size(), "the reject is told after the reply"));
        }

        @Test
        @DisplayName("a finding longer than a turn keeps is cut at its bound, a blank one is replaced")
        void findingIsBounded() {
            assertAll(
                    () -> assertEquals(Finding.DETAIL_BOUND, Objects.requireNonNull(ChatReadBack
                                    .checkFailed("x".repeat(Finding.DETAIL_BOUND + 5)).detail()).length(),
                            "the detail is cut at its bound"),
                    () -> assertEquals("the task token=[redacted] is used twice", ChatReadBack
                                    .checkFailed("the task token=hunter2hunter2 is used twice").detail(),
                            "a credential in the detail is masked"),
                    () -> assertFalse(Objects.requireNonNull(ChatReadBack.checkFailed(" ").detail()).isBlank(),
                            "a blank detail is replaced"),
                    () -> assertFalse(Objects.requireNonNull(ChatReadBack.checkFailed("\u200B\u001b[0m").detail())
                            .isBlank(), "a detail of unseen characters is replaced"));
        }
    }

    @Nested
    @DisplayName("conflict")
    class Conflict {

        @Test
        @DisplayName("an accept made against an older plan leaves the proposal in conflict, visible and rejectable")
        void olderPlan() {
            var proposal = accepted(1);
            var changed = new Finding(Finding.Key.CHANGED_SINCE, "3");

            window.refusedAfterAccept(chatId, chat, proposal.proposalId(), refusal(changed));
            var state = state(proposal);
            var visible = chat.openProposal().orElseThrow().proposalId();
            var windowOpen = window.isOpen(chatId);

            assertAll(
                    () -> assertEquals(State.CONFLICT, state, "the proposal is in conflict"),
                    () -> assertEquals(proposal.proposalId(), visible, "the proposal stays visible"),
                    () -> assertTrue(windowOpen, "the window of the chat stays open"),
                    () -> assertEquals(outcome(1, ProposalOutcome.State.CONFLICT, changed), told(chatId).getLast(),
                            "the notice names the version in force"),
                    () -> assertInstanceOf(Answer.Rejected.class,
                            window.reject(chatId, chat, proposal.proposalId()), "the reject after it is taken"));
        }

        @Test
        @DisplayName("an accept while a revision is queued is told as conflict once, and accepted once none is queued")
        void queuedRevision() {
            var proposal = proposed(5);
            queued.set(revision(1));

            window.accept(chatId, chat, proposal.proposalId());
            window.accept(chatId, chat, proposal.proposalId());
            var state = state(proposal);
            queued.set(null);
            var later = window.accept(chatId, chat, proposal.proposalId());

            assertAll(
                    () -> assertEquals(State.CONFLICT, state, "the proposal is in conflict"),
                    () -> assertEquals(List.of(outcome(5, ProposalOutcome.State.CONFLICT,
                                    new Finding(Finding.Key.ALREADY_QUEUED, null))), told(chatId),
                            "one notice tells the queued revision"),
                    () -> assertInstanceOf(Answer.Accepted.class, later, "a later accept is taken"));
        }

        @Test
        @DisplayName("a replaced proposal stays replaced: its accept is refused conflict, and nothing is told")
        void replacedIsNeverConflict() {
            var replaced = proposed(1);
            proposed(2);

            var refused = assertInstanceOf(Answer.Refused.class,
                    window.accept(chatId, chat, replaced.proposalId()), "the accept is refused");
            queued.set(revision(9));
            window.accept(chatId, chat, replaced.proposalId());

            assertAll(
                    () -> assertEquals("conflict", refused.reason(), "the refusal is a conflict"),
                    () -> assertEquals(State.REPLACED, state(replaced), "the state stays replaced"),
                    () -> assertEquals(List.of(), told(chatId), "no notice tells a conflict"));
        }

        @Test
        @DisplayName("an accepted proposal that a later one followed becomes replaced when its accept meets a conflict")
        void conflictAfterALaterProposal() {
            var earlier = accepted(1);
            var later = proposed(2);

            window.refusedAfterAccept(chatId, chat, earlier.proposalId(),
                    refusal(new Finding(Finding.Key.CHANGED_SINCE, "3")));

            assertAll(
                    () -> assertEquals(State.REPLACED, state(earlier), "the earlier proposal is replaced"),
                    () -> assertEquals(later.proposalId(), chat.openProposal().orElseThrow().proposalId(),
                            "the later proposal stays the open one"),
                    () -> assertEquals(List.of(), told(chatId), "no notice tells a conflict"));
        }
    }

    @Test
    @DisplayName("another subject's refusal is refused with the finding of its path, never conflict")
    void otherSubjectIsRefused() throws Exception {
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("epics").resolve(epicId));
        var epic = new ChatRecord.Subject(ChatRecord.SubjectKind.EPIC, epicId);
        var epicScope = new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, epicId);
        var epicChat = new ChatReadBack(store, chatId, epic, epicScope, Clock.fixed(now, ZoneOffset.UTC));
        var proposal = epicChat.propose(TurnId.of(1), change());
        var finding = "the epic changed: " + change();
        var origin = new ChatOrigin(chatId, proposal.turnId());
        ApplyPort path = createNiceMock(ApplyPort.class);
        expect(path.apply(new ChatSubject.Epic(epicId), proposal.proposalId(), proposal.change(), origin))
                .andReturn(ApplyResult.refused(finding));
        replay(path);
        epicChat.accept(proposal.proposalId());

        var result = path.apply(new ChatSubject.Epic(epicId), proposal.proposalId(), proposal.change(), origin);
        epicChat.refused(proposal.proposalId(), Objects.requireNonNull(result.finding()));

        assertAll(
                () -> assertEquals(State.REFUSED, epicChat.proposal(proposal.proposalId()).orElseThrow().state(),
                        "the proposal is refused"),
                () -> assertEquals(outcome(1, ProposalOutcome.State.REFUSED, checkFailed(finding)),
                        store.turns(chatId, epic, epicScope).getLast().proposal(), "the notice carries the finding"));
    }
}
