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
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.ChatReplyStopPort;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.ChatTurn.Ref;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatActReference.OfferedActs;
import de.planmarshall.workflow.chat.ChatActReference.Verdict;

/**
 * The reference of the kind {@code act} a reply may carry (State Catalogue, The Role Names an Act; PM-WF-24): it is
 * checked at submit against the acts the clients offer on the subject, an act the subject does not offer refuses the
 * submit {@code invalid_arguments}, and nothing in the chat carries the act out. The act names, the reference kinds and
 * the refusal code are contract data.
 */
@EnableGeneratorController
@DisplayName("Chat act reference")
class ChatActReferenceTest {

    private static final String PAUSE = "pause";
    private static final String CANCEL = "cancel";

    @TempDir
    Path root;

    private String planId;
    private ChatRecord chat;
    private ChatTranscriptStore store;

    @BeforeEach
    void setUp() throws Exception {
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        chat = ChatRecord.builder().chatId(CoreGenerators.chatIds().next())
                .subject(new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId)).role("replan")
                .scope(new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId)).state(ChatRecord.State.OPEN).build();
        store = new ChatTranscriptStore(root);
    }

    private Ref act(String act) {
        return new Ref(Ref.Kind.ACT, act, planId, null);
    }

    private ChatTurn stored() {
        return store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
    }

    @Test
    @DisplayName("an act the subject offers is accepted as a reference and stored on the answered turn")
    void offeredActIsAccepted() {
        var reply = new ChatReply(store, chat, events(), noStop(), false, _ -> Set.of(PAUSE, CANCEL));
        reply.begin();

        var verdict = reply.submit("the plan can be paused", null, List.of(act(PAUSE)));

        assertAll("the offered act",
                () -> assertInstanceOf(Verdict.Accepted.class, verdict, "the submit with an offered act is accepted"),
                () -> assertEquals(List.of(act(PAUSE)), stored().refs(), "the turn carries the act reference"),
                () -> assertEquals(ChatTurn.Status.ANSWERED, stored().status(), "the turn is answered"));
    }

    @Test
    @DisplayName("an act the subject does not offer refuses the submit invalid_arguments and writes nothing")
    void unofferedActRefusesTheSubmit() {
        var reply = new ChatReply(store, chat, events(), noStop(), false, _ -> Set.of(PAUSE));
        reply.begin();

        var verdict = reply.submit("the plan can be cancelled", null, List.of(act(PAUSE), act(CANCEL)));

        var refused = assertInstanceOf(Verdict.Refused.class, verdict, "the submit with an unoffered act is refused");
        assertAll("the refused submit",
                () -> assertEquals("invalid_arguments", refused.code(), "the refusal is invalid_arguments"),
                () -> assertTrue(refused.detail().contains(CANCEL), "the refusal names the unoffered act"),
                () -> assertEquals(List.of(), stored().refs(), "no reference of the refused submit is stored"),
                () -> assertEquals(ChatTurn.Status.STREAMING, stored().status(), "the turn stays open for a submit"));
    }

    @Test
    @DisplayName("a refused first submit starts no turn: the transcript stays empty")
    void refusedFirstSubmitWritesNothing() {
        var reply = new ChatReply(store, chat, events(), noStop(), false, _ -> Set.of(PAUSE));

        var verdict = reply.submit("the plan can be cancelled", null, List.of(act(CANCEL)));

        assertAll("the refused first submit",
                () -> assertInstanceOf(Verdict.Refused.class, verdict, "the unoffered act refuses the submit"),
                () -> assertEquals(List.of(), store.turns(chat.chatId(), chat.subject(), chat.scope()),
                        "no turn is written for the refusal"));
    }

    @Test
    @DisplayName("a reply over the reply bound is not answered too_long, and a later submit finds the turn ended")
    void overLongReplyIsNotAnswered() {
        ChatReplyStopPort stops = createMock(ChatReplyStopPort.class);
        expect(stops.stop(anyObject(ChatReplyStopPort.StopRequest.class)))
                .andReturn(new ChatReplyStopPort.StopResult.Stopped());
        replay(stops);
        var reply = new ChatReply(store, chat, events(), stops, false, _ -> Set.of(PAUSE));
        reply.begin();

        var tooLong = reply.submit("x".repeat(ChatReply.REPLY_BOUND_BYTES + 1), null, List.of(act(PAUSE)));
        var after = reply.submit("short", null, List.of(act(PAUSE)));

        assertAll("the reply that is not the answer",
                () -> assertEquals(new Verdict.NotAnswered(Verdict.NotAnswered.TOO_LONG), tooLong,
                        "the over-long reply is not answered"),
                () -> assertEquals(ChatTurn.Status.FAILED, stored().status(), "the turn failed too_long"),
                () -> assertEquals(new Verdict.NotAnswered(Verdict.NotAnswered.TURN_ENDED), after,
                        "a submit on an ended turn is not answered"));
    }

    @Test
    @DisplayName("a refused submit can be submitted again without the unoffered act")
    void refusedSubmitCanBeSubmittedAgain() {
        var reply = new ChatReply(store, chat, events(), noStop(), false, _ -> Set.of(PAUSE));
        reply.begin();
        reply.submit("first", null, List.of(act(CANCEL)));

        var verdict = reply.submit("second", null, List.of(act(PAUSE)));

        assertAll("the second submit",
                () -> assertInstanceOf(Verdict.Accepted.class, verdict, "the corrected submit is accepted"),
                () -> assertEquals("second", stored().text(), "the turn holds the accepted reply"),
                () -> assertEquals(List.of(act(PAUSE)), stored().refs(), "the turn carries the offered act only"));
    }

    @Test
    @DisplayName("a reference the sink collected is checked at the submit as well, never stored unchecked")
    void sinkReferenceIsCheckedAtTheSubmit() {
        var reply = new ChatReply(store, chat, events(), noStop(), false, _ -> Set.of(PAUSE));
        reply.begin();

        reply.referenced(act(CANCEL));
        var before = stored().refs();
        reply.submitted("the plan can be cancelled", null);

        assertAll("the collected reference",
                () -> assertEquals(List.of(), before, "a named reference is not stored before the submit"),
                () -> assertEquals(List.of(), stored().refs(), "the unoffered act is never stored"),
                () -> assertEquals(ChatTurn.Status.STREAMING, stored().status(), "the refused reply is not answered"));
    }

    @Test
    @DisplayName("a hold reference needs no offered act, and an act of another subject is asked of that subject")
    void holdAndOtherSubject() {
        var other = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        OfferedActs offered = createStrictMock(OfferedActs.class);
        expect(offered.of(other)).andReturn(Set.of("next"));
        replay(offered);
        var hold = new Ref(Ref.Kind.HOLD, null, null, "H-1");

        var verdict = ChatActReference.check(List.of(hold, new Ref(Ref.Kind.ACT, "next", other, null)), offered);

        assertInstanceOf(Verdict.Accepted.class, verdict, "a hold and an act offered by its subject pass");
        verify(offered);
    }

    @Test
    @DisplayName("naming an act performs nothing: the reply only asks what is offered and stops no job")
    void namingAnActPerformsNothing() {
        OfferedActs offered = createStrictMock(OfferedActs.class);
        expect(offered.of(planId)).andReturn(Set.of(PAUSE));
        ChatReplyStopPort stop = createStrictMock(ChatReplyStopPort.class);
        replay(offered, stop);
        var reply = new ChatReply(store, chat, events(), stop, false, offered);
        reply.begin();

        reply.submit("the plan can be paused", null, List.of(act(PAUSE)));

        verify(offered, stop);
        assertEquals(1, store.turns(chat.chatId(), chat.subject(), chat.scope()).size(),
                "the reply wrote its own turn and nothing else");
    }

    private static ChatReply.Events events() {
        return createNiceMock(ChatReply.Events.class);
    }

    private static ChatReplyStopPort noStop() {
        return createNiceMock(ChatReplyStopPort.class);
    }
}
