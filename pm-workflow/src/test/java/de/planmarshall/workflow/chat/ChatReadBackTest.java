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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Writing on while a proposal is open: a message keeps the proposal open, end drops it, a new proposal of the same
 * chat replaces the open one, an accept naming the replaced proposal is refused {@code conflict} while its reject is
 * taken, for a plan's chat and for an epic's.
 */
@EnableGeneratorController
@DisplayName("Chat read-back")
class ChatReadBackTest {

    @TempDir
    Path root;

    private ChatTranscriptStore store;
    private ChatId chatId;
    private ChatRecord.Subject planSubject;
    private ChatRecord.Scope planScope;

    @BeforeEach
    void setUp() throws Exception {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        Files.createDirectories(root.resolve("epics").resolve(epicId));
        store = new ChatTranscriptStore(root);
        chatId = CoreGenerators.chatIds().next();
        planSubject = new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId);
        planScope = new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId);
    }

    @Test
    @DisplayName("a message keeps the proposal open and is recorded as its own turn")
    void messageKeepsTheProposalOpen() {
        var readBack = new ChatReadBack(store, chatId, planSubject, planScope, Clock.systemUTC());
        var proposal = readBack.propose(TurnId.of(1), "revise the outline");

        var turn = readBack.message("please keep it open", "client-1");
        var repeat = readBack.message("ignored repeat", "client-1");

        assertAll(
                () -> assertEquals(proposal, readBack.openProposal().orElseThrow(),
                        "the proposal should stay open after a message"),
                () -> assertEquals(ChatReadBack.State.OPEN, readBack.openProposal().orElseThrow().state(),
                        "the open proposal should stay in its open state"),
                () -> assertEquals(ChatTurn.Kind.MESSAGE, turn.kind(), "the message should be its own turn"),
                () -> assertEquals(turn, repeat, "the repeated message should answer the same turn"),
                () -> assertEquals(1, store.turns(chatId, planSubject, planScope).size(),
                        "the repeated message should record no second turn"));
    }

    @Test
    @DisplayName("end drops the open proposal and applies nothing")
    void endDropsTheOpenProposal() {
        var readBack = new ChatReadBack(store, chatId, planSubject, planScope, Clock.systemUTC());
        var proposal = readBack.propose(TurnId.of(1), "revise the outline");

        var dropped = readBack.end();

        assertAll(
                () -> assertEquals(proposal.proposalId(), dropped.orElseThrow().proposalId(),
                        "end should answer the dropped proposal"),
                () -> assertEquals(ChatReadBack.State.DROPPED, dropped.orElseThrow().state(),
                        "the dropped proposal should be recorded dropped"),
                () -> assertTrue(readBack.openProposal().isEmpty(), "end should leave no open proposal"));
    }

    @Test
    @DisplayName("a new proposal of the same chat replaces the open one")
    void newProposalReplacesTheOpenOne() {
        var readBack = new ChatReadBack(store, chatId, planSubject, planScope, Clock.systemUTC());
        var first = readBack.propose(TurnId.of(1), "first change");
        var second = readBack.propose(TurnId.of(2), "second change");

        assertAll(
                () -> assertEquals(ChatReadBack.State.REPLACED,
                        readBack.proposal(first.proposalId()).orElseThrow().state(),
                        "the first proposal should be recorded replaced"),
                () -> assertEquals(ChatReadBack.State.OPEN,
                        readBack.proposal(second.proposalId()).orElseThrow().state(),
                        "the second proposal should be open"),
                () -> assertEquals(second, readBack.openProposal().orElseThrow(),
                        "the second proposal should be the open proposal"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subjects")
    @DisplayName("an accept naming a replaced proposal is refused conflict while its reject is taken")
    void acceptOfReplacedProposalIsRefusedConflict(String description, ChatRecord.Subject subject,
            ChatRecord.Scope scope) throws Exception {
        Files.createDirectories(root.resolve(scope.type() == ChatRecord.ScopeType.PLAN ? "plans" : "epics")
                .resolve(scope.id()));
        var readBack = new ChatReadBack(store, chatId, subject, scope, Clock.systemUTC());
        var replaced = readBack.propose(TurnId.of(1), "first change");
        var open = readBack.propose(TurnId.of(2), "second change");

        var refused = assertInstanceOf(ChatReadBack.Answer.Refused.class,
                readBack.accept(replaced.proposalId()), "the accept should be refused");
        var rejected = assertInstanceOf(ChatReadBack.Answer.Rejected.class,
                readBack.reject(replaced.proposalId()), "the reject of the replaced proposal should be taken");
        var accepted = assertInstanceOf(ChatReadBack.Answer.Accepted.class,
                readBack.accept(open.proposalId()), "the accept of the open proposal should be taken");

        assertAll(
                () -> assertEquals("conflict", refused.reason(),
                        "the refused accept should carry the conflict reason"),
                () -> assertEquals(ChatReadBack.State.REJECTED, rejected.proposal().state(),
                        "the replaced proposal should be recorded rejected"),
                () -> assertEquals(ChatReadBack.State.ACCEPTED, accepted.proposal().state(),
                        "the open proposal should be recorded accepted"),
                () -> assertTrue(readBack.openProposal().isEmpty(),
                        "no proposal should stay open after the accept"));
    }

    @Test
    @DisplayName("an accept or reject of an unknown proposal is refused")
    void unknownProposalIsRefused() {
        var readBack = new ChatReadBack(store, chatId, planSubject, planScope, Clock.systemUTC());

        var accept = assertInstanceOf(ChatReadBack.Answer.Refused.class,
                readBack.accept("p-9999"), "an unknown accept should be refused");
        var reject = assertInstanceOf(ChatReadBack.Answer.Refused.class,
                readBack.reject("p-9999"), "an unknown reject should be refused");

        assertAll(
                () -> assertEquals("unknown_proposal", accept.reason(),
                        "the unknown accept should say unknown_proposal"),
                () -> assertEquals("unknown_proposal", reject.reason(),
                        "the unknown reject should say unknown_proposal"));
    }

    static Stream<Arguments> subjects() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        return Stream.of(
                Arguments.of("a plan's chat", new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId),
                        new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId)),
                Arguments.of("an epic's chat", new ChatRecord.Subject(ChatRecord.SubjectKind.EPIC, epicId),
                        new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, epicId)));
    }
}
