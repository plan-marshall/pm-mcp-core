/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.question.AnswerOutcome.Reason;

/**
 * The one answer endpoint (Model Work Specification, Answers &amp; Amendments): the first valid answer of either channel
 * wins, and each refusal names its error code without changing the record. The question ids, the decision id, the channel
 * names and the envelopes are the contract of the store and of the specification.
 */
@EnableGeneratorController
@DisplayName("Decision answer endpoint")
class DecisionAnswerEndpointTest {

    private static final String PLAN = "fix-relay";
    private static final String SET = "Q-001";
    private static final String SECOND = "Q-002";

    @TempDir
    Path temp;

    private Path base;
    private JournalScope plan;
    private FileLockManager locks;
    private DecisionAnswerEndpoint endpoint;

    @BeforeEach
    void createRuntime() throws IOException {
        base = temp.toRealPath();
        plan = JournalScope.plan(base, DecisionStore.PROJECT, PLAN);
        DecisionStore.create(plan);
        locks = new FileLockManager(event -> {
            // a lock acquisition of these tests records nothing
        });
        endpoint = new DecisionAnswerEndpoint(base, DecisionStore.PROJECT, DecisionStore.CLOCK);
    }

    private void askTwoParts(boolean serverRaised) {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, serverRaised),
                DecisionStore.asked(SECOND, SET, DecisionStore.DEPTH_PART, serverRaised),
                DecisionStore.delivered(SET, 1), DecisionStore.delivered(SECOND, 1));
    }

    private void askDependentPart() {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART),
                DecisionStore.asked(SECOND, SET, DecisionStore.DEPENDENT_PART),
                DecisionStore.delivered(SET, 1), DecisionStore.delivered(SECOND, 1));
    }

    private PartAnswer chosen(String... branchKeys) {
        return PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of(branchKeys)).build();
    }

    private AnswerRequest request(int revision, Map<String, PartAnswer> parts) {
        return AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(revision).parts(parts)
                .channel(QuestionChannel.CLI).decisionId("D-0001").build();
    }

    private AnswerOutcome answer(AnswerRequest request) {
        var scope = endpoint.resolve(request.scopeId()).orElseThrow();
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.scope().lockKey());
            var transaction = ScopeTransaction.open(lock, scope.scope(), event -> {
                // these tests record nothing
            }, DecisionStore.CLOCK);
            var outcome = endpoint.answer(scope, transaction, request);
            if (outcome.accepted()) {
                transaction.commit();
            }
            return outcome;
        }
    }

    private QuestionLog log() {
        return new QuestionLog(plan);
    }

    @Test
    @DisplayName("the first valid answer of a channel is recorded for every part")
    void firstValidAnswerWins() {
        askTwoParts(true);

        var outcome = answer(request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow"))));

        assertAll("The answer is recorded as one write",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(2, outcome.answeredLines().orElseThrow().size(),
                        "the answer should add two lines"),
                () -> assertEquals(QuestionChannel.CLI,
                        log().read().current(SET).orElseThrow().channel(),
                        "the answered line should carry the cli channel"),
                () -> assertEquals(QuestionEvent.ANSWERED, log().read().current(SECOND).orElseThrow().event(),
                        "the second part should be answered"));
    }

    @Test
    @DisplayName("an answer to an older revision is refused with the current revision")
    void conflictCarriesTheCurrentRevision() {
        askTwoParts(true);
        DecisionStore.append(locks, plan, DecisionStore.revised(SET, 2, DecisionStore.LANE_PART),
                DecisionStore.revised(SECOND, 2, DecisionStore.DEPTH_PART));
        var before = DecisionStore.size(log());

        var outcome = answer(request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow"))));

        assertAll("A stale answer is refused with the revision",
                () -> assertTrue(outcome.refusal().isPresent(), "the answer should be refused"),
                () -> assertEquals(Reason.CONFLICT, outcome.refusal().orElseThrow().reason(),
                        "the refusal should be a conflict"),
                () -> assertEquals(2, outcome.refusal().orElseThrow().currentRevision().orElseThrow(),
                        "the conflict should name revision two"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("a second answer is refused already_answered and changes nothing")
    void secondAnswerIsRefused() {
        askTwoParts(true);
        answer(request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow"))));
        var before = DecisionStore.size(log());

        var outcome = answer(request(1, Map.of(SET, chosen("deep"), SECOND, chosen("wide"))));

        assertAll("A second answer changes nothing",
                () -> assertEquals(Reason.ALREADY_ANSWERED, outcome.refusal().orElseThrow().reason(),
                        "the refusal should be already_answered"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("an unknown option is refused invalid_answer and changes nothing")
    void unknownOptionIsRefused() {
        askTwoParts(true);
        var before = DecisionStore.size(log());

        var outcome = answer(request(1, Map.of(SET, chosen("maybe"), SECOND, chosen("narrow"))));

        assertAll("An unknown option is invalid",
                () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                        "the refusal should be invalid_answer"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("a value outside the part's schema is refused invalid_answer")
    void valueOutsideTheSchema() {
        DecisionStore.append(locks, plan,
                QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(SET)
                        .questionClass(QuestionRecord.QuestionClass.CLARIFICATION)
                        .origin(QuestionRecord.Origin.SERVER).sourceEntity("decision-store-test")
                        .questionSet(SET).revision(1)
                        .decision(new QuestionRecord.Decision("The cap", "The retry cap", "The work is bounded",
                                List.of(), QuestionRecord.Reversibility.COSTLY))
                        .envelope(DecisionStore.CAP_PART).at(DecisionStore.AT).build(),
                DecisionStore.delivered(SET, 1));
        var value = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of())
                .value(new AnswerValue.Numeric(new java.math.BigDecimal(9))).build();

        var outcome = answer(request(1, Map.of(SET, value)));

        assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                "a value above the maximum should be refused");
    }

    @Test
    @DisplayName("own words where the part does not allow them are refused invalid_answer")
    void ownWordsWhereNotAllowed() {
        askTwoParts(true);
        var answer = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of("light"))
                .ownWords("I think light is better").build();

        var outcome = answer(request(1, Map.of(SET, answer, SECOND, chosen("narrow"))));

        assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                "own words where not allowed should be refused");
    }

    @Test
    @DisplayName("a part whose dependency is unanswered is refused dependency_unanswered")
    void dependencyUnanswered() {
        askDependentPart();

        var outcome = answer(request(1, Map.of(SECOND, chosen("narrow"))));

        assertEquals(Reason.DEPENDENCY_UNANSWERED, outcome.refusal().orElseThrow().reason(),
                "a part without its dependency should be refused");
    }

    @Test
    @DisplayName("a part whose dependency names another option is refused dependency_unanswered")
    void dependencyOptionNotNamed() {
        askDependentPart();

        var outcome = answer(request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow"))));

        assertEquals(Reason.DEPENDENCY_UNANSWERED, outcome.refusal().orElseThrow().reason(),
                "a dependency on deep should exclude the light option");
    }

    @Test
    @DisplayName("the dependency that names the option opens the part")
    void dependencySatisfied() {
        askDependentPart();

        var outcome = answer(request(1, Map.of(SET, chosen("deep"), SECOND, chosen("narrow"))));

        assertTrue(outcome.accepted(), "the answer that satisfies the dependency should be accepted");
    }

    @Test
    @DisplayName("a web answer records its paired device")
    void webAnswerRecordsItsDevice() {
        askTwoParts(true);
        var request = AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(1)
                .parts(Map.of(SET, chosen("light"), SECOND, chosen("narrow"))).channel(QuestionChannel.WEB)
                .deviceId("dev-0123456789ab").decisionId("D-0001").build();

        var outcome = answer(request);

        assertAll("A web answer names its device",
                () -> assertTrue(outcome.accepted(), "the web answer should be accepted"),
                () -> assertEquals("dev-0123456789ab", log().read().current(SET).orElseThrow().deviceId(),
                        "the answered line should carry the device"));
    }

    @Test
    @DisplayName("an answer that followed a chat records its transcript")
    void answerAfterChatRecordsItsTranscript() {
        askTwoParts(true);
        var transcript = new QuestionRecord.ChatTranscript("chat-7", "turn-3",
                List.of(new QuestionRecord.ChatTurn(QuestionRecord.Speaker.OPERATOR, "Why the light lane?")));
        var request = AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(1)
                .parts(Map.of(SET, chosen("light"), SECOND, chosen("narrow"))).channel(QuestionChannel.CLI)
                .decisionId("D-0001").afterChat(true).transcript(transcript).build();

        var outcome = answer(request);

        assertAll("The chat rides with the answer",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertTrue(log().read().current(SET).orElseThrow().answer().afterChat(),
                        "the answered line should say it followed a chat"),
                () -> assertEquals("chat-7", log().read().current(SET).orElseThrow().answer().transcript().chatId(),
                        "the transcript should be kept with the decision"));
    }

    @Test
    @DisplayName("one of two answers that arrive at once wins")
    void oneOfTwoConcurrentAnswersWins() throws Exception {
        askTwoParts(true);
        var first = request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow")));
        var second = request(1, Map.of(SET, chosen("deep"), SECOND, chosen("wide")));

        try (var executor = Executors.newFixedThreadPool(2)) {
            List<Callable<AnswerOutcome>> calls = List.of(() -> answer(first), () -> answer(second));
            var outcomes = executor.invokeAll(calls).stream().map(future -> {
                try {
                    return future.get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).toList();

            var accepted = outcomes.stream().filter(AnswerOutcome::accepted).count();
            var refused = outcomes.stream().filter(outcome -> outcome.refusal().isPresent()
                    && outcome.refusal().orElseThrow().reason() == Reason.ALREADY_ANSWERED).count();
            assertAll("Exactly one answer wins and one is already answered",
                    () -> assertEquals(1, accepted, "one answer should be accepted"),
                    () -> assertEquals(1, refused, "one answer should be refused"),
                    () -> assertEquals(QuestionEvent.ANSWERED, log().read().current(SET).orElseThrow().event(),
                            "the part should be answered once"));
        }
    }
}
