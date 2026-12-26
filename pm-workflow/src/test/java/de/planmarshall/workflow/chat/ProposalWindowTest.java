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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.reset;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatReadBack.Answer;
import de.planmarshall.workflow.chat.ProposalWindow.PausePort;
import de.planmarshall.workflow.chat.ProposalWindow.QueuedPort;

/**
 * The proposal window of a plan (PM-WF-24): the queued-revision conflict from a second chat and from the same chat,
 * the coexistence of the open proposals of two chats, the four events that close a window, and the pause the
 * operator chooses with a proposal. The read-backs and the transcript store are the real ones; the pause port is an
 * EasyMock mock. The reason {@code conflict} and its finding are the contract of the State Catalogue.
 */
@EnableGeneratorController
@DisplayName("ProposalWindow")
class ProposalWindowTest {

    private static final ProposalBase BASE = new ProposalBase(1, 1);

    private static final PlanChatApply.Refused FAILED_CHECK = PlanChatApply.Refused.builder().code("refused")
            .check("deliverable_unknown").detail("a check failed").finding(ChatReadBack.checkFailed("a check failed"))
            .build();

    @TempDir
    Path root;

    private String planId;

    private ChatTranscriptStore store;

    private ChatId firstChat;

    private ChatId secondChat;

    private ChatReadBack first;

    private ChatReadBack second;

    private final AtomicReference<QueuedRevision> queued = new AtomicReference<>();

    private PausePort pause;

    private ProposalWindow window;

    private ReplanRecord.Chat origin;

    @BeforeEach
    void openPlan() throws Exception {
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        store = new ChatTranscriptStore(root);
        firstChat = CoreGenerators.chatIds().next();
        secondChat = CoreGenerators.chatIds().next();
        first = readBack(firstChat);
        second = readBack(secondChat);
        PausePort port = createStrictMock(PausePort.class);
        pause = port;
        QueuedPort queuedPort = createMock(QueuedPort.class);
        expect(queuedPort.queued(planId)).andAnswer(() -> Optional.ofNullable(queued.get())).anyTimes();
        replay(queuedPort);
        window = new ProposalWindow(planId, queuedPort, pause);
        origin = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR).chat();
    }

    private ChatReadBack readBack(ChatId chatId) {
        return new ChatReadBack(store, chatId, new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId),
                new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId), Clock.systemUTC());
    }

    private static String change() {
        return Generators.letterStrings(8, 40).next();
    }

    private void queue(ChatId chatId) {
        queued.set(QueuedRevision.builder().chatId(chatId.value()).turnId("turn-1")
                .subject(new QueuedRevision.Subject(QueuedRevision.SubjectKind.PLAN, planId))
                .applies(QueuedRevision.Applies.afterTask("TASK-001")).build());
    }

    @Nested
    @DisplayName("one queued revision")
    class OneQueuedRevision {

        @Test
        @DisplayName("while a revision is queued, the accept of a second chat's revision is refused conflict")
        void secondChatRefused() {
            replay(pause);
            var proposal = window.propose(secondChat, second, TurnId.of(1), change(), BASE, null);
            queue(firstChat);

            var refused = assertInstanceOf(Answer.Refused.class,
                    window.accept(secondChat, second, proposal.proposalId()), "the accept is refused");

            assertAll(
                    () -> assertEquals("conflict", refused.reason(), "the refusal is a conflict"),
                    () -> assertEquals("a revision is already queued", refused.finding(),
                            "the finding names the queued revision"),
                    () -> assertEquals(ChatReadBack.State.CONFLICT, second.openProposal().orElseThrow().state(),
                            "the open proposal has the state conflict"),
                    () -> assertTrue(window.isOpen(secondChat), "the window of the chat stays open"));
            verify(pause);
        }

        @Test
        @DisplayName("while a revision is queued, the accept of another revision of the same chat is refused conflict")
        void sameChatRefused() {
            replay(pause);
            var earlier = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);
            assertInstanceOf(Answer.Accepted.class, window.accept(firstChat, first, earlier.proposalId()),
                    "the first accept is taken");
            window.queuedAfterAccept(firstChat, first, earlier.proposalId());
            queue(firstChat);
            var later = window.propose(firstChat, first, TurnId.of(2), change(), BASE, null);

            var refused = assertInstanceOf(Answer.Refused.class,
                    window.accept(firstChat, first, later.proposalId()), "the accept is refused");

            assertAll(
                    () -> assertEquals(ProposalWindow.CONFLICT, refused.reason(), "the refusal is a conflict"),
                    () -> assertEquals(ProposalWindow.ALREADY_QUEUED, refused.finding(),
                            "the finding names the queued revision"),
                    () -> assertInstanceOf(Answer.Rejected.class,
                            window.reject(firstChat, first, later.proposalId()), "its reject is still taken"));
            verify(pause);
        }

        @Test
        @DisplayName("the revision of a decision's chat goes through the same window and meets the same conflict")
        void decisionChatGoesThroughTheWindow() {
            replay(pause);
            var decisionChat = CoreGenerators.chatIds().next();
            // The decision id has the grammar of the identifier registry.
            var decision = new ChatReadBack(store, decisionChat,
                    new ChatRecord.Subject(ChatRecord.SubjectKind.DECISION, "D-0007"),
                    new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId), Clock.systemUTC());
            var proposal = window.propose(decisionChat, decision, TurnId.of(1), change(), BASE, null);
            var openWithThePlansChat = window.isOpen(decisionChat);
            queue(firstChat);

            var refused = assertInstanceOf(Answer.Refused.class,
                    window.accept(decisionChat, decision, proposal.proposalId()), "the accept is refused");

            assertAll(
                    () -> assertTrue(openWithThePlansChat, "the decision's chat opened a window"),
                    () -> assertEquals(ProposalWindow.CONFLICT, refused.reason(), "the refusal is a conflict"),
                    () -> assertEquals(ChatReadBack.State.CONFLICT, decision.openProposal().orElseThrow().state(),
                            "the open proposal has the state conflict"));
            verify(pause);
        }

        @Test
        @DisplayName("matched control: with none queued, the proposals of two chats coexist and either is accepted")
        void proposalsOfTwoChatsCoexist() {
            replay(pause);
            var one = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);
            var other = window.propose(secondChat, second, TurnId.of(1), change(), BASE, null);
            var coexisting = List.copyOf(window.openChats());
            var stillOpen = first.openProposal().orElseThrow().state();

            var acceptedOther = window.accept(secondChat, second, other.proposalId());
            var acceptedOne = window.accept(firstChat, first, one.proposalId());

            assertAll(
                    () -> assertEquals(List.of(firstChat, secondChat), coexisting, "both windows are open"),
                    () -> assertEquals(ChatReadBack.State.OPEN, stillOpen,
                            "another chat's proposal replaces nothing"),
                    () -> assertInstanceOf(Answer.Accepted.class, acceptedOther, "the second chat is accepted"),
                    () -> assertInstanceOf(Answer.Accepted.class, acceptedOne, "the first chat is accepted"));
            verify(pause);
        }

        @Test
        @DisplayName("the within-chat replacement is still the read-back's: a replaced proposal is refused conflict")
        void withinChatReplacementStillReplaces() {
            replay(pause);
            var replaced = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);
            var current = window.propose(firstChat, first, TurnId.of(2), change(), BASE, null);

            var refused = assertInstanceOf(Answer.Refused.class,
                    window.accept(firstChat, first, replaced.proposalId()), "the replaced one is refused");

            assertAll(
                    () -> assertEquals("conflict", refused.reason(), "the read-back refuses the replaced one"),
                    () -> assertFalse(refused.finding().contains("queued"), "no revision is queued here"),
                    () -> assertInstanceOf(Answer.Accepted.class,
                            window.accept(firstChat, first, current.proposalId()), "the later one is accepted"));
            verify(pause);
        }
    }

    @Nested
    @DisplayName("the window closes")
    class Closes {

        @Test
        @DisplayName("on the accept of its proposal, once the revision is queued")
        void onAccept() {
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);
            var openBefore = window.isOpen(firstChat);

            window.accept(firstChat, first, proposal.proposalId());
            window.queuedAfterAccept(firstChat, first, proposal.proposalId());

            assertAll(
                    () -> assertTrue(openBefore, "the proposal opened the window"),
                    () -> assertFalse(window.isOpen(firstChat), "the accept closes the window"));
            verify(pause);
        }

        @Test
        @DisplayName("on its refusal: the operator's reject, and a check that failed at the accept")
        void onRefusal() {
            replay(pause);
            var rejected = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);
            var failing = window.propose(secondChat, second, TurnId.of(1), change(), BASE, null);

            window.reject(firstChat, first, rejected.proposalId());
            var closedByReject = !window.isOpen(firstChat);
            window.accept(secondChat, second, failing.proposalId());
            window.refusedAfterAccept(secondChat, second, failing.proposalId(), FAILED_CHECK);

            assertAll(
                    () -> assertTrue(closedByReject, "the reject closes the window"),
                    () -> assertFalse(window.isOpen(secondChat), "the refused accept closes the window"));
            verify(pause);
        }

        @Test
        @DisplayName("the reject of a replaced proposal leaves the window of the later one open")
        void rejectOfReplacedKeepsTheWindow() {
            replay(pause);
            var replaced = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);
            window.propose(firstChat, first, TurnId.of(2), change(), BASE, null);

            var answer = window.reject(firstChat, first, replaced.proposalId());

            assertAll(
                    () -> assertInstanceOf(Answer.Rejected.class, answer, "the replaced one is rejected"),
                    () -> assertTrue(window.isOpen(firstChat), "the later proposal keeps the window open"));
            verify(pause);
        }

        @Test
        @DisplayName("on the chat's end, which drops the open proposal")
        void onChatEnd() {
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);

            var dropped = window.chatEnded(firstChat, first);

            assertAll(
                    () -> assertEquals(proposal.proposalId(), dropped.orElseThrow().proposalId(),
                            "the chat's end drops the proposal"),
                    () -> assertFalse(window.isOpen(firstChat), "the chat's end closes the window"));
            verify(pause);
        }

        @Test
        @DisplayName("on the plan's end, for every chat, and the ended plan takes no further proposal")
        void onPlanEnd() {
            replay(pause);
            window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);
            window.propose(secondChat, second, TurnId.of(1), change(), BASE, null);
            var turn = TurnId.of(2);
            var text = change();

            var closed = window.planEnded();

            assertAll(
                    () -> assertEquals(List.of(firstChat, secondChat), closed, "both windows are closed"),
                    () -> assertTrue(window.openChats().isEmpty(), "no window is open after the plan's end"),
                    () -> assertThrows(IllegalStateException.class,
                            () -> window.propose(firstChat, first, turn, text, BASE, null),
                            "an ended plan takes no proposal"));
            verify(pause);
        }
    }

    @Nested
    @DisplayName("the pause chosen with a proposal")
    class ChosenPause {

        @Test
        @DisplayName("holds the plan at its next boundary and releases it when the proposal is rejected")
        void heldAndReleasedOnReject() {
            expect(pause.pause(planId, origin)).andReturn(true);
            pause.start(planId, origin);
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);

            window.reject(firstChat, first, proposal.proposalId());

            verify(pause);
            assertFalse(window.isOpen(firstChat), "the window is closed after the release");
        }

        @Test
        @DisplayName("is released on the chat's end and on a refusal at the accept")
        void releasedOnEndAndRefusal() {
            expect(pause.pause(planId, origin)).andReturn(true);
            pause.start(planId, origin);
            expect(pause.pause(planId, origin)).andReturn(true);
            pause.start(planId, origin);
            replay(pause);
            window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            window.chatEnded(firstChat, first);
            var proposal = window.propose(secondChat, second, TurnId.of(1), change(), BASE, origin);
            window.accept(secondChat, second, proposal.proposalId());

            window.refusedAfterAccept(secondChat, second, proposal.proposalId(), FAILED_CHECK);

            verify(pause);
            assertTrue(window.openChats().isEmpty(), "both windows are closed after the releases");
        }

        @Test
        @DisplayName("stays with the plan when the revision is accepted and queued: the operator's start applies it")
        void keptOnAcceptedApply() {
            expect(pause.pause(planId, origin)).andReturn(true);
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            window.accept(firstChat, first, proposal.proposalId());

            window.queuedAfterAccept(firstChat, first, proposal.proposalId());

            verify(pause);
            assertFalse(window.isOpen(firstChat), "the window is closed with its accepted apply");
        }

        @Test
        @DisplayName("is asked for once per window, also when the chat proposes again")
        void askedOncePerWindow() {
            expect(pause.pause(planId, origin)).andReturn(true);
            pause.start(planId, origin);
            replay(pause);
            window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            var later = window.propose(firstChat, first, TurnId.of(2), change(), BASE, origin);

            window.reject(firstChat, first, later.proposalId());

            verify(pause);
            assertFalse(window.isOpen(firstChat), "the window is closed after the one release");
        }

        @Test
        @DisplayName("chosen in two chats holds the plan until the last of them closes, and is released once")
        void heldUntilTheLastHoldingChatCloses() {
            expect(pause.pause(planId, origin)).andReturn(true);
            replay(pause);
            var one = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            var other = window.propose(secondChat, second, TurnId.of(1), change(), BASE, origin);
            window.reject(firstChat, first, one.proposalId());
            verify(pause);
            reset(pause);
            pause.start(planId, origin);
            replay(pause);

            window.reject(secondChat, second, other.proposalId());

            verify(pause);
            assertTrue(window.openChats().isEmpty(), "both windows are closed after the release");
        }

        @Test
        @DisplayName("stays with a queued revision also when another holding chat closes afterwards")
        void keptForTheQueuedRevisionOfAnotherChat() {
            expect(pause.pause(planId, origin)).andReturn(true);
            replay(pause);
            var one = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            var other = window.propose(secondChat, second, TurnId.of(1), change(), BASE, origin);
            window.accept(firstChat, first, one.proposalId());
            window.queuedAfterAccept(firstChat, first, one.proposalId());

            window.reject(secondChat, second, other.proposalId());

            verify(pause);
            assertTrue(window.openChats().isEmpty(), "both windows are closed, the pause is kept");
        }

        @Test
        @DisplayName("is still released when the port's start failed once: the release stays owed and is retried")
        void releaseIsRetriedAfterAFailedStart() {
            expect(pause.pause(planId, origin)).andReturn(true);
            pause.start(planId, origin);
            expectLastCall().andThrow(new IllegalStateException("the plan's start failed"));
            pause.start(planId, origin);
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            var proposalId = proposal.proposalId();
            assertThrows(IllegalStateException.class, () -> window.reject(firstChat, first, proposalId),
                    "the failed start is shown to the caller");

            window.retryRelease();
            window.retryRelease();

            verify(pause);
            assertFalse(window.isOpen(firstChat), "the window is closed and the pause released");
        }

        @Test
        @DisplayName("a proposal whose pause fails has its window all the same, so it lapses with the plan's window")
        void failedPauseKeepsTheWindow() {
            expect(pause.pause(planId, origin)).andThrow(new IllegalStateException("the plan's pause failed"));
            replay(pause);
            var turn = TurnId.of(1);
            var change = change();
            assertThrows(IllegalStateException.class,
                    () -> window.propose(firstChat, first, turn, change, BASE, origin),
                    "the failed pause is shown to the caller");
            var proposal = first.openProposal().orElseThrow();

            var left = window.windowLeft();

            verify(pause);
            assertAll("the proposal whose pause failed",
                    () -> assertEquals(List.of(firstChat), left, "its window was still open"),
                    () -> assertEquals(ChatReadBack.State.LAPSED,
                            first.proposal(proposal.proposalId()).orElseThrow().state(), "the proposal has lapsed"));
        }

        @Test
        @DisplayName("an owed release is retried by a repeated closing call, without retryRelease")
        void repeatedClosingCallRetriesTheRelease() {
            expect(pause.pause(planId, origin)).andReturn(true);
            pause.start(planId, origin);
            expectLastCall().andThrow(new IllegalStateException("the plan's start failed"));
            pause.start(planId, origin);
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            var proposalId = proposal.proposalId();
            window.accept(firstChat, first, proposalId);
            assertThrows(IllegalStateException.class, () -> window.refusedAfterAccept(firstChat, first, proposalId, FAILED_CHECK),
                    "the failed start is shown to the caller");

            window.refusedAfterAccept(firstChat, first, proposalId, FAILED_CHECK);

            verify(pause);
            assertFalse(window.isOpen(firstChat), "the window is closed and the pause released");
        }

        @Test
        @DisplayName("the callback of an accepted proposal leaves the window of the chat's later proposal as it is")
        void callbackOfAnEarlierProposalKeepsTheLaterWindow() {
            expect(pause.pause(planId, origin)).andReturn(true);
            replay(pause);
            var earlier = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);
            window.accept(firstChat, first, earlier.proposalId());
            var later = window.propose(firstChat, first, TurnId.of(2), change(), BASE, origin);

            window.queuedAfterAccept(firstChat, first, earlier.proposalId());
            window.refusedAfterAccept(firstChat, first, earlier.proposalId(), FAILED_CHECK);

            verify(pause);
            assertAll(
                    () -> assertTrue(window.isOpen(firstChat), "the later proposal keeps its window"),
                    () -> assertEquals(later.proposalId(), first.openProposal().orElseThrow().proposalId(),
                            "the later proposal is the open one"));
        }

        @Test
        @DisplayName("matched control: a pause the plan already had is the operator's own and is never released")
        void operatorsOwnPauseIsKept() {
            expect(pause.pause(planId, origin)).andReturn(false);
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, origin);

            window.reject(firstChat, first, proposal.proposalId());

            verify(pause);
            assertFalse(window.isOpen(firstChat), "the window is closed without a start");
        }

        @Test
        @DisplayName("matched control: without the operator's choice the window never asks for a pause")
        void neverAddedByTheServer() {
            replay(pause);
            var proposal = window.propose(firstChat, first, TurnId.of(1), change(), BASE, null);

            window.reject(firstChat, first, proposal.proposalId());

            verify(pause);
            assertFalse(window.isOpen(firstChat), "the window is closed and no port was called");
        }
    }
}
