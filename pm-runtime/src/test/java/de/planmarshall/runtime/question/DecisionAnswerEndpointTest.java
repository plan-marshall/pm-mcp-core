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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

    private void askOwnWordsPart() {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.OWN_WORDS_PART),
                DecisionStore.asked(SECOND, SET, DecisionStore.DEPTH_PART),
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
            } else {
                assertThrows(IllegalStateException.class, transaction::commit,
                        "a refusal stages no transaction target");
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
        var before = DecisionStore.size(log());
        var value = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of())
                .value(new AnswerValue.Numeric(new BigDecimal(9))).build();

        var outcome = answer(request(1, Map.of(SET, value)));

        assertAll("A value above the maximum is refused",
                () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                        "the value should be refused invalid_answer"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("own words where the part does not allow them are refused invalid_answer")
    void ownWordsWhereNotAllowed() {
        askTwoParts(true);
        var before = DecisionStore.size(log());
        var answer = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of("light"))
                .ownWords("I think light is better").build();

        var outcome = answer(request(1, Map.of(SET, answer, SECOND, chosen("narrow"))));

        assertAll("Own words where not allowed are refused",
                () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                        "the own words should be refused invalid_answer"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("an interpretation that names an option the part does not offer is refused")
    void interpretedOptionNotOffered() {
        askOwnWordsPart();
        var before = DecisionStore.size(log());
        var interpretation = new QuestionRecord.Interpretation(QuestionRecord.InterpretationResult.OPTION,
                null, List.of("I prefer the deep lane"), "qt-0123456789abcdef");
        var answer = PartAnswer.builder().kind(AnswerKind.INTERPRETED).branchKeys(List.of("maybe"))
                .ownWords("I prefer the deep lane").interpretation(interpretation).build();

        var outcome = answer(request(1, Map.of(SET, answer, SECOND, chosen("narrow"))));

        assertAll("An interpretation of an unoffered option is refused",
                () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                        "the interpretation should be refused invalid_answer"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("an interpretation of an offered option is recorded")
    void interpretedOptionOffered() {
        askOwnWordsPart();
        var interpretation = new QuestionRecord.Interpretation(QuestionRecord.InterpretationResult.OPTION,
                null, List.of("the light lane fits"), "qt-0123456789abcdef");
        var answer = PartAnswer.builder().kind(AnswerKind.INTERPRETED).branchKeys(List.of("light"))
                .ownWords("the light lane fits").interpretation(interpretation).build();

        var outcome = answer(request(1, Map.of(SET, answer, SECOND, chosen("narrow"))));

        assertTrue(outcome.accepted(), "an interpretation of an offered option is accepted");
    }

    @Test
    @DisplayName("a note where the part allows none is refused invalid_answer")
    void noteWhereNotAllowed() {
        askTwoParts(true);
        var before = DecisionStore.size(log());
        var answer = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of("light"))
                .note("we should think twice").build();

        var outcome = answer(request(1, Map.of(SET, answer, SECOND, chosen("narrow"))));

        assertAll("A note where not allowed is refused",
                () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                        "the note should be refused invalid_answer"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("a delegation where the part allows none is refused invalid_answer")
    void delegationWhereNotAllowed() {
        askTwoParts(true);
        var before = DecisionStore.size(log());
        var interpretation = new QuestionRecord.Interpretation(QuestionRecord.InterpretationResult.DELEGATION,
                null, List.of("choose for me"), "qt-0123456789abcdef");
        var answer = PartAnswer.builder().kind(AnswerKind.DELEGATED).branchKeys(List.of())
                .interpretation(interpretation).build();

        var outcome = answer(request(1, Map.of(SET, answer, SECOND, chosen("narrow"))));

        assertAll("A delegation where not allowed is refused",
                () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                        "the delegation should be refused invalid_answer"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("a decision whose asking role waits offers none fits")
    void noneFitsWhereTheAskingRoleWaits() {
        askTwoParts(false);
        var noneFits = PartAnswer.builder().kind(AnswerKind.NONE_FITS).branchKeys(List.of()).build();

        var outcome = answer(request(1, Map.of(SET, noneFits, SECOND, noneFits)));

        assertTrue(outcome.accepted(), "none fits should be accepted where it is offered");
    }

    @Test
    @DisplayName("a server-raised decision offers none fits only on the runtime's word")
    void noneFitsOnTheRuntimesWord() {
        askTwoParts(true);
        var noneFits = PartAnswer.builder().kind(AnswerKind.NONE_FITS).branchKeys(List.of()).build();
        var refused = answer(request(1, Map.of(SET, noneFits, SECOND, noneFits)));
        var allowed = answer(AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(1)
                .parts(Map.of(SET, noneFits, SECOND, noneFits)).channel(QuestionChannel.CLI)
                .decisionId("D-0001").noneFitsOffered(true).build());

        assertAll("The runtime raises whether none fits is offered",
                () -> assertEquals(Reason.INVALID_ANSWER, refused.refusal().orElseThrow().reason(),
                        "none fits should be refused without the declaration"),
                () -> assertTrue(allowed.accepted(), "none fits should be accepted with the declaration"));
    }

    @Test
    @DisplayName("a request that mixes none fits with an ordinary answer is refused")
    void noneFitsIsTheWholeDecision() {
        askTwoParts(false);
        var noneFits = PartAnswer.builder().kind(AnswerKind.NONE_FITS).branchKeys(List.of()).build();

        var outcome = answer(request(1, Map.of(SET, noneFits, SECOND, chosen("narrow"))));

        assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                "a mixed none fits should be refused invalid_answer");
    }

    @Test
    @DisplayName("a quorum answers through the same endpoint")
    void quorumAnswersThroughTheEndpoint() {
        askTwoParts(true);
        var request = AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(1)
                .parts(Map.of(SET, chosen("light"), SECOND, chosen("narrow"))).channel(QuestionChannel.QUORUM)
                .decisionId("D-0001").build();

        var outcome = answer(request);

        assertAll("A quorum answer is recorded with its channel",
                () -> assertTrue(outcome.accepted(), "the quorum answer should be accepted"),
                () -> assertEquals(QuestionChannel.QUORUM, log().read().current(SET).orElseThrow().channel(),
                        "the answered line should carry the quorum channel"));
    }

    @Test
    @DisplayName("a part whose dependency is unanswered is refused dependency_unanswered")
    void dependencyUnanswered() {
        askDependentPart();
        var before = DecisionStore.size(log());

        var outcome = answer(request(1, Map.of(SECOND, chosen("narrow"))));

        assertAll("A part without its dependency is refused",
                () -> assertEquals(Reason.DEPENDENCY_UNANSWERED, outcome.refusal().orElseThrow().reason(),
                        "the part should be refused dependency_unanswered"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("a part whose dependency names another option is refused dependency_unanswered")
    void dependencyOptionNotNamed() {
        askDependentPart();
        var before = DecisionStore.size(log());

        var outcome = answer(request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow"))));

        assertAll("A dependency on deep excludes the light option",
                () -> assertEquals(Reason.DEPENDENCY_UNANSWERED, outcome.refusal().orElseThrow().reason(),
                        "the part should be refused dependency_unanswered"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
    }

    @Test
    @DisplayName("a part the answer does not open is closed withdrawn in the same transaction")
    void unopenedPartIsClosedWithdrawn() {
        askDependentPart();

        var outcome = answer(request(1, Map.of(SET, chosen("light"))));

        assertAll("The inapplicable part is closed withdrawn (contract reason dependency_not_taken)",
                () -> assertTrue(outcome.accepted(), "the opened part should be answered"),
                () -> assertEquals(QuestionEvent.ANSWERED, log().read().current(SET).orElseThrow().event(),
                        "the opened part should be closed"),
                () -> assertEquals(QuestionEvent.WITHDRAWN, log().read().current(SECOND).orElseThrow().event(),
                        "the unopened part should be withdrawn"),
                () -> assertEquals("dependency_not_taken", log().read().current(SECOND).orElseThrow().reason(),
                        "the withdrawn part names dependency_not_taken"),
                () -> assertTrue(log().read().isClosed(SECOND),
                        "no part stays open and unanswerable"),
                () -> assertEquals(2, outcome.answeredLines().orElseThrow().size(),
                        "the outcome carries answered and withdrawn lines"),
                () -> assertEquals(QuestionEvent.WITHDRAWN,
                        outcome.answeredLines().orElseThrow().get(1).event(),
                        "the outcome carries the withdrawn closing line"));
    }

    @Test
    @DisplayName("an already withdrawn dependent part is left alone when the answer is recorded")
    void alreadyWithdrawnDependentPartIsSkipped() {
        askDependentPart();
        DecisionStore.append(locks, plan, QuestionRecord.builder().event(QuestionEvent.WITHDRAWN)
                .questionId(SECOND).reason("dependency_not_taken").at(DecisionStore.AT).build());

        var outcome = answer(request(1, Map.of(SET, chosen("light"))));

        assertAll("An already closed dependent part stays withdrawn",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(1, outcome.answeredLines().orElseThrow().size(),
                        "only the answered line is added"),
                () -> assertEquals(QuestionEvent.WITHDRAWN, log().read().current(SECOND).orElseThrow().event(),
                        "the dependent part stays withdrawn"));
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
    @DisplayName("an answer that followed a chat records the chat it took")
    void answerAfterChatRecordsItsChat() {
        askTwoParts(true);
        var chat = new QuestionRecord.ChatReference("chat-0123456789abcdef", "t-0001");
        var request = AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(1)
                .parts(Map.of(SET, chosen("light"), SECOND, chosen("narrow"))).channel(QuestionChannel.CLI)
                .decisionId("D-0001").afterChat(true).chat(chat).build();

        var outcome = answer(request);

        assertAll("The chat rides with the answer",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertTrue(log().read().current(SET).orElseThrow().answer().afterChat(),
                        "the answered line should say it followed a chat"),
                () -> assertEquals("chat-0123456789abcdef",
                        log().read().current(SET).orElseThrow().answer().chat().chatId(),
                        "the answered line should name its chat"));
    }

    @Test
    @DisplayName("a part the decision does not have is refused invalid_answer")
    void unknownPartIsRefused() {
        askTwoParts(true);

        var outcome = answer(request(1, Map.of(SET, chosen("light"), "Q-009", chosen("narrow"))));

        assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                "an unknown part should be refused invalid_answer");
    }

    @Test
    @DisplayName("a log that holds a refused line is unreadable")
    void unreadableLogIsRefused() throws Exception {
        askTwoParts(true);
        Files.writeString(log().store(), "{not json\n");

        var outcome = answer(request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow"))));

        assertEquals(Reason.UNREADABLE, outcome.refusal().orElseThrow().reason(),
                "a log with a refused line should be unreadable");
    }

    @Test
    @DisplayName("a part whose envelope is no part is unreadable")
    void unreadableEnvelopeIsRefused() {
        DecisionStore.append(locks, plan, DecisionStore.asked(SET, SET, "{}"), DecisionStore.delivered(SET, 1));

        var outcome = answer(request(1, Map.of(SET, chosen("light"))));

        assertEquals(Reason.UNREADABLE, outcome.refusal().orElseThrow().reason(),
                "an envelope that is no part should be unreadable");
    }

    @Test
    @DisplayName("a part the answer leaves unanswered is refused invalid_answer")
    void offeredPartLeftUnanswered() {
        askTwoParts(true);
        var before = DecisionStore.size(log());

        var outcome = answer(request(1, Map.of(SET, chosen("light"))));

        assertAll("A missing offered part is refused",
                () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                        "the missing part should be refused invalid_answer"),
                () -> assertEquals(before, DecisionStore.size(log()), "the record should not change"));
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
