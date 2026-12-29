/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.store.DecisionPart.Recommendation;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatRouting;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.decision.DecisionChat.Ending;
import de.planmarshall.workflow.decision.DecisionChat.Routing;
import de.planmarshall.workflow.decision.DecisionScopes.RoutedRole;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.Result;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.ResultKind;

/**
 * The chat inside a decision (PM-WF-24): a proposed answer reaches the decision only through the interpretation and
 * the read-back, a waiver request and a decision of the machine scope offer no chat, and an answer in another channel
 * ends the chat.
 */
@EnableGeneratorController
@DisplayName("The chat inside a decision")
class DecisionChatTest {

    // The role name is the contract: the planning role a plan's decision routes to.
    private static final String REPLAN = "replan";

    @TempDir
    Path base;

    private String projectId;
    private String planId;
    private String option;
    private String rationale;
    private DecisionPart part;
    private ChatRecordStore chats;
    private ChatSubject.Decision decision;

    @BeforeEach
    void askADecision() throws IOException {
        projectId = "project-" + CoreGenerators.lowerCaseWords(4, 8).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 8).next();
        option = CoreGenerators.lowerCaseWords(3, 12).next();
        rationale = Generators.letterStrings(30, 40).next();
        // The part key is a fixture in the key's form.
        part = DecisionPart.builder().partKey("part")
                .questionText(Generators.letterStrings(12, 28).next()).decisionKind(DecisionKind.APPROACH)
                .answerType(AnswerType.ONE)
                .options(List.of(option(option), option(option + "x")))
                .recommendation(new Recommendation(option, Generators.integers(0, 100).next(), rationale))
                .ownWords(true).note(false).delegation(true).build();
        chats = new ChatRecordStore(base);
        // The path is the one of the filesystem layout: a plan's directory.
        Files.createDirectories(base.resolve("plans").resolve(planId));
        decision = ChatSubject.Decision.builder().decisionId("D-%04d".formatted(Generators.integers(1, 9999).next()))
                .subject(new ChatSubject.Plan(planId)).raiser(ChatSubject.Raiser.SERVER_RULE).build();
    }

    @Test
    @DisplayName("a proposed answer enters the interpretation as own words, without the recommendation")
    void proposedAnswerIsInterpretedAsOwnWords() {
        var proposed = Generators.letterStrings(20, 50).next();

        var carried = DecisionChat.carry(proposed);
        var facts = DecisionChat.facts(part, carried);

        assertAll(
                () -> assertEquals(OwnWordsInterpretation.INTERPRET_STATE, carried.stateId(),
                        "the carried answer should enter the interpretation"),
                () -> assertEquals(proposed, facts.words(), "the facts should hold the proposed words verbatim"),
                () -> assertEquals(OwnWordsInterpretation.taskFacts(part, proposed), facts,
                        "the facts should be those of any own words"),
                () -> assertFalse(facts.toString().contains(rationale),
                        "the facts should not hold the recommendation"),
                // The component names are the contract: what the interpreting task is given, and nothing else, so
                // neither the recommendation nor a vote has a member to travel in.
                () -> assertEquals(List.of("question", "options", "words"),
                        Arrays.stream(facts.getClass().getRecordComponents()).map(RecordComponent::getName).toList(),
                        "the facts should have no member for a vote"),
                () -> assertThrows(IllegalArgumentException.class, () -> DecisionChat.carry(" "),
                        "a blank proposed answer should be refused"));
    }

    @Test
    @DisplayName("an understood proposed answer is read back, and only the operator's confirm records it")
    void answerIsRecordedOnlyAtTheReadBack() {
        var proposed = Generators.letterStrings(20, 50).next();
        var carried = DecisionChat.carry(proposed);
        var result = Result.builder().kind(ResultKind.OPTION).branchKey(option)
                .passages(List.of(proposed.substring(0, 8))).reading(Generators.letterStrings(5, 25).next())
                .confidence(Generators.integers(0, 100).next()).build();

        var step = DecisionChat.interpreted(part, carried, result, 0);
        var understood = assertInstanceOf(OwnWordsInterpretation.ReadBack.class, step,
                "an understood answer should reach the read-back");
        var prompt = DecisionChat.readBack(carried, understood);
        var edited = ReadBack.act(part, prompt, understood.result(), ReadBack.Act.EDIT,
                Generators.letterStrings(10, 20).next(), null);
        var confirmed = ReadBack.act(part, prompt, understood.result(), ReadBack.Act.CONFIRM, null, null);

        assertAll(
                () -> assertEquals(ReadBack.STATE, step.stateId(), "the next state should be the read-back"),
                () -> assertEquals(proposed, prompt.words(), "the read-back should show the proposed words"),
                () -> assertFalse(edited.answerRecorded(), "an edit at the read-back should record no answer"),
                () -> assertTrue(confirmed.answerRecorded(), "the operator's confirm should record the answer"),
                () -> assertEquals(option, confirmed.value(), "the confirmed answer should be the read option"));
    }

    @Test
    @DisplayName("a proposed answer whose reading rests on no passage of it is not read back as an answer")
    void uncheckedReadingNeverAnswers() {
        var proposed = Generators.letterStrings(20, 50).next();
        var foreign = Generators.letterStrings(60, 70).next();
        var result = Result.builder().kind(ResultKind.OPTION).branchKey(option).passages(List.of(foreign))
                .reading(Generators.letterStrings(5, 25).next()).confidence(Generators.integers(0, 100).next())
                .build();

        var step = DecisionChat.interpreted(part, DecisionChat.carry(proposed), result, 0);

        assertInstanceOf(OwnWordsInterpretation.Clarify.class, step,
                "a reading without a passage should be clarified");
    }

    @Test
    @DisplayName("a waiver request offers no chat, and a question of the same scope offers one")
    void waiverRequestOffersNoChat() {
        var scope = DecisionScopes.plan(base, projectId, planId);
        var routing = new Routing(null, null, RoutedRole.qualifies());

        var waiver = DecisionChat.offer(scope, true, routing);
        var question = DecisionChat.offer(scope, false, routing);

        assertAll(
                () -> assertTrue(waiver.isEmpty(), "a waiver request should offer no chat"),
                () -> assertFalse(DecisionChat.offersChat(JournalScopeType.PLAN, true),
                        "a waiver request should not offer the act"),
                () -> assertTrue(question.orElseThrow().offered(), "a question should offer the chat"),
                () -> assertEquals(REPLAN, question.orElseThrow().role(),
                        "the chat should route to the planning role"));
    }

    @Test
    @DisplayName("a disabled chat of a decision is offered with the detail the routing found")
    void disabledOfferCarriesTheRoutingsDetail() {
        var detail = Generators.letterStrings(20, 40).next();
        var route = new ChatRouting.Route.Disabled(ChatRouting.DisabledReason.ROLE_UNQUALIFIED, detail);

        var offer = DecisionChat.offer(DecisionScopes.plan(base, projectId, planId), false,
                new Routing(null, null, RoutedRole.of(route))).orElseThrow();

        assertAll(
                () -> assertFalse(offer.offered(), "an unqualified role should offer no chat"),
                () -> assertEquals(DecisionScopes.ROLE_UNQUALIFIED, offer.disabledReason(),
                        "the offer should keep the closed reason"),
                () -> assertEquals(detail, offer.disabledDetail(), "the offer should carry the routing's detail"));
    }

    @ParameterizedTest
    @EnumSource(JournalScopeType.class)
    @DisplayName("only a decision of the machine scope or the lesson store offers no chat")
    void machineScopeDecisionOffersNoChat(JournalScopeType type) {
        var machine = type == JournalScopeType.MACHINE || type == JournalScopeType.LESSONS;

        assertEquals(!machine, DecisionChat.offersChat(type, false), "the offer should follow the scope's kind");
    }

    @Test
    @DisplayName("an answer in another channel ends the open chat of the decision")
    void answerInAnotherChannelEndsTheChat() {
        var open = chats.open(decision.recordSubject(), decision.recordScope(), REPLAN);
        var answer = answer(null);

        var ending = DecisionChat.answered(chats, decision, answer);

        var stored = chats.current(decision.recordSubject(), decision.recordScope()).orElseThrow();
        assertAll(
                () -> assertEquals(Ending.ENDED, ending, "the answer should end the chat"),
                () -> assertEquals(ChatRecord.State.ENDED, stored.state(), "the stored chat should be ended"),
                () -> assertEquals(open.chatId(), stored.chatId(), "the ended chat should be the open one"),
                () -> assertFalse(answer.afterChat(), "the answer should not say it followed a chat"));
    }

    @Test
    @DisplayName("an answer that followed the open chat closes it proposed, and one after another chat ends it")
    void answerAfterTheChatClosesItProposed() {
        var open = chats.open(decision.recordSubject(), decision.recordScope(), REPLAN);
        var turnId = CoreGenerators.chatOrigins().next().turnId().value();
        var followed = answer(new QuestionRecord.ChatReference(open.chatId().value(), turnId));

        var ending = DecisionChat.answered(chats, decision, followed);
        var again = DecisionChat.answered(chats, decision, followed);
        var reopened = chats.open(decision.recordSubject(), decision.recordScope(), REPLAN);
        var other = DecisionChat.answered(chats, decision, followed);

        assertAll(
                () -> assertEquals(Ending.CARRIED, ending, "the chat's own answer should close it proposed"),
                () -> assertEquals(Ending.NO_CHAT, again, "a closed chat should be left as it is"),
                () -> assertEquals(Ending.ENDED, other, "an answer after another chat should end the open one"),
                () -> assertEquals(ChatRecord.State.ENDED, chats.current(decision.recordSubject(),
                        decision.recordScope()).orElseThrow().state(), "the re-opened chat should be ended"),
                () -> assertTrue(followed.afterChat(), "the answer should say it followed a chat"),
                () -> assertNotEquals(reopened.chatId(), open.chatId(), "the re-opened chat should be new"));
    }

    private static QuestionRecord.Answer answer(QuestionRecord.@Nullable ChatReference chat) {
        return QuestionRecord.Answer.builder().kind(AnswerKind.CHOSEN)
                .branchKeys(List.of(CoreGenerators.lowerCaseWords(3, 12).next())).afterChat(chat != null).chat(chat)
                .build();
    }

    private static PartOption option(String branchKey) {
        return new PartOption(branchKey, CoreGenerators.lowerCaseWords(2, 10).next(),
                CoreGenerators.lowerCaseWords(5, 12).next(), CoreGenerators.lowerCaseWords(5, 12).next());
    }
}
