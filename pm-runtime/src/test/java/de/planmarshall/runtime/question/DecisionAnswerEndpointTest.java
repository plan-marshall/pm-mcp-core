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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.IdentifierCounters;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.QuestionRecord.QuestionClass;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.question.AnswerBodyReader.AnswerBody;
import de.planmarshall.runtime.question.AnswerOutcome.Reason;

/**
 * The one answer endpoint (Model Work Specification, Answers &amp; Amendments): the first valid answer of either channel
 * wins, and each refusal names its error code without changing the record. The question ids, the decision id, the channel
 * names and the envelopes are the contract of the store and of the specification.
 */
@EnableGeneratorController
@EnableTestLogger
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
                .channel(QuestionChannel.CLI).build();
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

    static Stream<Arguments> questionTypes() {
        return Stream.of(AnswerType.values()).map(type -> switch (type) {
            case ONE -> Arguments.of(type.wireName(), DecisionStore.LANE_PART,
                    "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"]}]}",
                    List.of("light"), null);
            case SEVERAL -> Arguments.of(type.wireName(), DecisionStore.SEVERAL_PART,
                    "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\","
                            + "\"branch_keys\":[\"core\",\"runtime\"]}]}",
                    List.of("core", "runtime"), null);
            case VALUE -> Arguments.of(type.wireName(), DecisionStore.CAP_PART,
                    "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"value\":3}]}",
                    List.of(), new AnswerValue.Numeric(new BigDecimal(3)));
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("questionTypes")
    @DisplayName("a whole body of every question type is stored through the endpoint and read back")
    void everyQuestionTypeIsStoredThroughItsBody(String type, String envelope, String body,
            List<String> branchKeys, AnswerValue value) {
        DecisionStore.append(locks, plan, DecisionStore.asked(SET, SET, envelope), DecisionStore.delivered(SET, 1));
        var parsed = (AnswerBody.Parts) AnswerBodyReader.read(body.getBytes(StandardCharsets.UTF_8));
        var answers = new LinkedHashMap<String, PartAnswer>();
        parsed.parts().forEach((questionId, part) -> answers.put(questionId, PartAnswer.builder()
                .kind(part.kind()).branchKeys(part.branchKeys()).value(part.value())
                .ownWords(part.ownWords()).note(part.note()).interpretation(part.interpretation()).build()));

        var outcome = answer(AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(parsed.revision())
                .parts(answers).channel(QuestionChannel.CLI).build());
        var stored = log().read().current(SET).orElseThrow();

        assertAll("the answer stored for a " + type + " question",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(QuestionEvent.ANSWERED, stored.event(),
                        "the record should be the answered line"),
                () -> assertEquals(parsed.revision(), stored.revision(),
                        "the record should carry the body's revision"),
                () -> assertEquals(QuestionChannel.CLI, stored.channel(), "the record should carry the channel"),
                () -> assertEquals(AnswerKind.CHOSEN, stored.answer().kind(),
                        "the record should carry the derived answer kind"),
                () -> assertEquals(branchKeys, stored.answer().branchKeys(),
                        "the record should carry the chosen branch keys"),
                () -> assertEquals(value, stored.answer().value(),
                        "the record should carry the value of a value question"),
                () -> assertNotNull(stored.decisionId(), "the record should name its decision"));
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
                .noneFitsOffered(true).build());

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
        DecisionStore.append(locks, plan, DecisionStore.adjudicated(SET, 1, "D-0007"),
                DecisionStore.adjudicated(SECOND, 1, "D-0008"));
        var request = AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(1)
                .parts(Map.of(SET, chosen("light"), SECOND, chosen("narrow"))).channel(QuestionChannel.QUORUM)
                .build();

        var outcome = answer(request);

        assertAll("Each quorum answered line names its part's adjudication record",
                () -> assertTrue(outcome.accepted(), "the quorum answer should be accepted"),
                () -> assertEquals(QuestionChannel.QUORUM, log().read().current(SET).orElseThrow().channel(),
                        "the answered line should carry the quorum channel"),
                () -> assertEquals("D-0007", log().read().current(SET).orElseThrow().decisionId(),
                        "the first part names its adjudication record"),
                () -> assertEquals("D-0008", log().read().current(SECOND).orElseThrow().decisionId(),
                        "the second part names its own adjudication record"));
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
                .deviceId("dev-0123456789ab").build();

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
                .afterChat(true).chat(chat).build();

        var outcome = answer(request);

        assertAll("The chat rides with the answer",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertTrue(log().read().current(SET).orElseThrow().answer().afterChat(),
                        "the answered line should say it followed a chat"),
                () -> assertEquals("chat-0123456789abcdef",
                        log().read().current(SET).orElseThrow().answer().chat().chatId(),
                        "the answered line should name its chat"),
                () -> assertEquals(chat, decisionLog().read().records().getFirst().decider().afterChat(),
                        "the decision line names the chat and the turn"));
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

    private DecisionLog decisionLog() {
        return new DecisionLog(plan);
    }

    private static final String OWN_WORDS = Generators.letterStrings(10, 30).next();
    private static final String PASSAGE = Generators.letterStrings(5, 20).next();

    private static PartAnswer partAnswer(AnswerKind kind) {
        return switch (kind) {
            case CHOSEN -> PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of("light")).build();
            case INTERPRETED -> PartAnswer.builder().kind(AnswerKind.INTERPRETED).branchKeys(List.of("light"))
                    .ownWords(OWN_WORDS).interpretation(new QuestionRecord.Interpretation(
                    QuestionRecord.InterpretationResult.OPTION, null, List.of(PASSAGE),
                    "qt-0123456789abcdef")).build();
            case OWN_OPTION -> PartAnswer.builder().kind(AnswerKind.OWN_OPTION).branchKeys(List.of())
                    .ownWords(OWN_WORDS).interpretation(new QuestionRecord.Interpretation(
                    QuestionRecord.InterpretationResult.OWN_OPTION, null, List.of(PASSAGE),
                    "qt-0123456789abcdef")).build();
            case DELEGATED -> PartAnswer.builder().kind(AnswerKind.DELEGATED).branchKeys(List.of())
                    .interpretation(new QuestionRecord.Interpretation(
                            QuestionRecord.InterpretationResult.DELEGATION, null, List.of(PASSAGE),
                            "qt-0123456789abcdef")).build();
            case NONE_FITS -> PartAnswer.builder().kind(AnswerKind.NONE_FITS).branchKeys(List.of()).build();
        };
    }

    private static String envelopeFor(AnswerKind kind) {
        return switch (kind) {
            case CHOSEN, NONE_FITS -> DecisionStore.LANE_PART;
            case INTERPRETED, OWN_OPTION -> DecisionStore.OWN_WORDS_PART;
            case DELEGATED -> DecisionStore.DELEGATE_PART;
        };
    }

    private static String expectedChoice(AnswerKind kind) {
        return switch (kind) {
            case CHOSEN, INTERPRETED, DELEGATED -> "light";
            case OWN_OPTION -> OWN_WORDS;
            case NONE_FITS -> "none_fits";
        };
    }

    static Stream<Arguments> kindsAndChannels() {
        return Stream.of(AnswerKind.values()).flatMap(kind -> Stream.of(QuestionChannel.CLI, QuestionChannel.WEB)
                .map(channel -> Arguments.of(kind, channel)));
    }

    @ParameterizedTest
    @MethodSource("kindsAndChannels")
    @DisplayName("one decided question.answer line names every answer kind and operator channel")
    void oneDecidedLinePerKindAndChannel(AnswerKind kind, QuestionChannel channel) {
        var serverRaised = kind != AnswerKind.NONE_FITS;
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, envelopeFor(kind), QuestionClass.CLARIFICATION, null, null,
                        serverRaised),
                DecisionStore.delivered(SET, 1));
        var builder = AnswerRequest.builder().scopeId(PLAN).questionId(SET).revision(1)
                .parts(Map.of(SET, partAnswer(kind))).channel(channel);
        if (channel == QuestionChannel.WEB) {
            builder.deviceId("dev-0123456789ab");
        }

        var outcome = answer(builder.build());

        var records = decisionLog().read().records();
        assertAll("The answer writes one decided line of question.answer",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(1, records.size(), "the decision log should hold one line"),
                () -> assertEquals(DecisionRecord.Event.DECIDED, records.getFirst().event(),
                        "the record line records a decision"),
                () -> assertEquals("D-0001", records.getFirst().decisionId(), "the log allocates the id"),
                () -> assertEquals("question.answer", records.getFirst().decisionPoint(),
                        "the decision point is question.answer"),
                () -> assertEquals("decision.record", records.getFirst().stateId(),
                        "the state is decision.record"),
                () -> assertEquals(SubjectKind.QUESTION, records.getFirst().subject().kind(),
                        "the subject is the question"),
                () -> assertEquals(SET, records.getFirst().subject().ref(), "the subject names the question id"),
                () -> assertEquals(kind == AnswerKind.INTERPRETED || kind == AnswerKind.OWN_OPTION
                                ? DecisionKind.INTERPRETATION : DecisionKind.APPROACH, records.getFirst().decisionKind(),
                        "the decision kind is the question kind"),
                () -> assertEquals(DeciderKind.OPERATOR, records.getFirst().decider().kind(),
                        "the decider is the operator"),
                () -> assertEquals(channel == QuestionChannel.WEB ? DecisionRecord.Channel.WEB
                                : DecisionRecord.Channel.CLI, records.getFirst().decider().channel(),
                        "the decider names the channel"),
                () -> assertEquals(channel == QuestionChannel.WEB ? "dev-0123456789ab" : null,
                        records.getFirst().decider().deviceId(), "a web answer names its device"),
                () -> assertEquals(DecisionRecord.AnswerKind.valueOf(kind.name()),
                        records.getFirst().decider().answer(), "the decider names how it was answered"),
                () -> assertEquals(expectedChoice(kind), records.getFirst().choice(),
                        "the choice repeats the answered choice"),
                () -> assertNull(records.getFirst().decider().afterChat(),
                        "an answer no chat led to names no chat"),
                () -> assertNull(records.getFirst().follows(),
                        "no adjudication is followed"),
                () -> assertEquals("D-0001", log().read().current(SET).orElseThrow().decisionId(),
                        "the answered line names the allocated id"));
    }

    private String seedAdjudicationDecision() {
        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var id = decisionLog().allocateDecisionId(transaction);
            var decision = DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(id)
                    .decisionPoint("question.adjudicate").stateId("decision.open")
                    .subject(new Subject(SubjectKind.QUESTION, SET)).decisionKind(DecisionKind.APPROACH)
                    .decider(Decider.builder().kind(DeciderKind.SERVER_RULE).rule("adjudicate.check").build())
                    .evidence(new Evidence(null, List.of())).options(null).confidence(null).measurements(List.of())
                    .choice("light").reason(null).rationale(null).headSha(null).follows(null).at(DecisionStore.AT)
                    .build();
            assertEquals(Optional.empty(), decisionLog().append(transaction, decision),
                    "the adjudication record should append");
            transaction.commit();
            return id;
        }
    }

    @Test
    @DisplayName("an answer follows the question's adjudication record where one exists")
    void answerFollowsItsAdjudicationRecord() {
        var adjudicationId = seedAdjudicationDecision();
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.CLARIFICATION, null, null, true),
                DecisionStore.adjudicated(SET, 1, adjudicationId), DecisionStore.delivered(SET, 1));

        var outcome = answer(request(1, Map.of(SET, chosen("light"))));

        var records = decisionLog().read().records();
        assertAll("The decided answer line follows the adjudication record",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(adjudicationId, records.getLast().follows(),
                        "the answer names the adjudication record it follows"));
    }

    private String seedStandingDecision(String choice) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var id = decisionLog().allocateDecisionId(transaction);
            var decision = DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(id)
                    .decisionPoint("question.answer").stateId("decision.record")
                    .subject(new Subject(SubjectKind.QUESTION, "Q-009")).decisionKind(DecisionKind.APPROACH)
                    .decider(Decider.builder().kind(DeciderKind.OPERATOR).channel(DecisionRecord.Channel.CLI)
                            .answer(DecisionRecord.AnswerKind.CHOSEN).build())
                    .evidence(new Evidence(null, List.of())).options(null).confidence(null).measurements(List.of())
                    .choice(choice).reason(null).rationale(null).headSha(null).follows(null).at(DecisionStore.AT)
                    .build();
            assertEquals(Optional.empty(), decisionLog().append(transaction, decision),
                    "the standing decision should append");
            transaction.commit();
            return id;
        }
    }

    private void askRevisiting(String revisitedId) {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.CLARIFICATION, null, revisitedId,
                        true),
                DecisionStore.delivered(SET, 1));
    }

    @Test
    @DisplayName("an answer that revisits a decision and picks another option appends the correction")
    void revisitingAnswerPicksAnotherOption() {
        var revisitedId = seedStandingDecision("light");
        askRevisiting(revisitedId);

        var outcome = answer(request(1, Map.of(SET, chosen("deep"))));

        var records = decisionLog().read().records();
        var correction = records.getLast();
        assertAll("The correction names the revisited decision and the new decision as its reference",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(3, records.size(), "the log holds the standing, the answer and its correction"),
                () -> assertEquals("D-0002", records.get(1).decisionId(), "the answer takes the next id"),
                () -> assertEquals(DecisionRecord.Event.CORRECTED, correction.event(),
                        "the second line is the correction"),
                () -> assertEquals(revisitedId, correction.decisionId(),
                        "the correction names the revisited decision"),
                () -> assertEquals(Cause.ANSWERED_DIFFERENTLY, correction.cause(),
                        "the cause is answered_differently"),
                () -> assertEquals("deep", correction.choice(), "the correction carries the new choice"),
                () -> assertEquals("D-0002", correction.ref(), "the reference is this answer's decision"),
                () -> assertEquals(DeciderKind.OPERATOR, correction.decider().kind(),
                        "the operator answered differently"));
    }

    @Test
    @DisplayName("an answer that revisits a decision and picks the same option appends no correction")
    void revisitingAnswerPicksTheSameOption() {
        var revisitedId = seedStandingDecision("light");
        askRevisiting(revisitedId);

        var outcome = answer(request(1, Map.of(SET, chosen("light"))));

        var records = decisionLog().read().records();
        assertAll("No correction is appended when the answer keeps the choice",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(2, records.size(), "the log holds the standing and the answer decision"),
                () -> assertFalse(records.stream().anyMatch(line -> line.event() == DecisionRecord.Event.CORRECTED),
                        "no correction line is written"));
    }

    @Test
    @DisplayName("a rolled-back answer leaves no decision line, no counter, no amendment and no answered line")
    void rolledBackAnswerLeavesNothing() {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.CLARIFICATION,
                        "phase-5-execute", null, true),
                DecisionStore.delivered(SET, 1));
        var questionBefore = DecisionStore.size(log());

        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var outcome = endpoint.answer(endpoint.resolve(PLAN).orElseThrow(), transaction,
                    request(1, Map.of(SET, chosen("light"))));
            assertTrue(outcome.accepted(), "the answer should be accepted before the rollback");
        }

        var status = new WorkflowStatusStore(plan).read().orElseThrow();
        assertAll("The rollback leaves no decision line and no counter",
                () -> assertEquals(0, decisionLog().read().records().size(),
                        "the decision log should hold no line"),
                () -> assertEquals(0, status.counters().counter(IdentifierCounters.Kind.DECISION_ID),
                        "the decision counter should stay zero"),
                () -> assertEquals(0, status.counters().counter(IdentifierCounters.Kind.AMENDMENT_ID),
                        "the amendment counter should stay zero"),
                () -> assertTrue(status.amendments().isEmpty(), "the status should hold no amendment"),
                () -> assertEquals(questionBefore, DecisionStore.size(log()),
                        "the question log should not change"));
        assertTrue(answer(request(1, Map.of(SET, chosen("light")))).accepted(),
                "the next answer is accepted");
        assertEquals("D-0001", decisionLog().read().records().getFirst().decisionId(),
                "the next answer takes the rolled-back id again");
    }

    @Test
    @DisplayName("an absent follow or revisited decision is refused before anything is staged")
    void decisionLogRefusalsStageNothing() {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.CLARIFICATION, null, null, true),
                DecisionStore.adjudicated(SET, 1, "D-0009"), DecisionStore.delivered(SET, 1));
        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var outcome = endpoint.answer(endpoint.resolve(PLAN).orElseThrow(), transaction,
                    request(1, Map.of(SET, chosen("light"))));
            assertAll("An absent follow target is refused without staging",
                    () -> assertEquals(Reason.UNREADABLE, outcome.refusal().orElseThrow().reason(),
                            "the missing follow target is unreadable"),
                    () -> assertThrows(IllegalStateException.class, transaction::commit,
                            "a refused answer stages no target"));
        }
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SECOND, SECOND, DecisionStore.LANE_PART, QuestionClass.CLARIFICATION, null,
                        "D-0009", true),
                DecisionStore.delivered(SECOND, 1));
        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var outcome = endpoint.answer(endpoint.resolve(PLAN).orElseThrow(), transaction, AnswerRequest.builder()
                    .scopeId(PLAN).questionId(SECOND).revision(1).parts(Map.of(SECOND, chosen("light")))
                    .channel(QuestionChannel.CLI).build());
            assertAll("An absent revisited decision is refused without staging",
                    () -> assertEquals(Reason.INVALID_ANSWER, outcome.refusal().orElseThrow().reason(),
                            "the missing revisited decision is invalid"),
                    () -> assertThrows(IllegalStateException.class, transaction::commit,
                            "a refused revisiting answer stages no target"));
        }
    }

    @Test
    @DisplayName("a decision log holding a refused line refuses the answer and stages nothing")
    void refusedDecisionLogStagesNothing() throws Exception {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART), DecisionStore.delivered(SET, 1));
        var store = decisionLog().store();
        Files.createDirectories(store.getParent());
        Files.writeString(store, "{not a decision record}\n");

        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var outcome = endpoint.answer(endpoint.resolve(PLAN).orElseThrow(), transaction,
                    request(1, Map.of(SET, chosen("light"))));
            assertAll("A refused decision log refuses the answer without staging",
                    () -> assertEquals(Reason.UNREADABLE, outcome.refusal().orElseThrow().reason(),
                            "the decision log refusal is unreadable"),
                    () -> assertThrows(IllegalStateException.class, transaction::commit,
                            "a refused answer stages no target"));
        }
    }

    @Test
    @DisplayName("an answer that changes the plan's intent appends an operator amendment in the transaction")
    void answerChangesPlanIntentAppendsAmendment() {
        DecisionStore.append(locks, plan,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.CLARIFICATION,
                        "phase-5-execute", null, true),
                DecisionStore.delivered(SET, 1));

        var outcome = answer(request(1, Map.of(SET, chosen("light"))));

        var status = new WorkflowStatusStore(plan).read().orElseThrow();
        assertAll("The answer records an operator amendment",
                () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                () -> assertEquals(1, status.amendments().size(), "the status holds one amendment"),
                () -> assertEquals(DeciderKind.OPERATOR, status.amendments().getFirst().source(),
                        "the amendment source is operator"),
                () -> assertEquals(SET, status.amendments().getFirst().questionId(),
                        "the amendment names the question"),
                () -> assertEquals("phase-5-execute", status.amendments().getFirst().phase(),
                        "the amendment carries the phase"),
                () -> assertFalse(status.amendments().getFirst().text().isEmpty(),
                        "the amendment carries a text"),
                () -> assertEquals("A-1", status.amendments().getFirst().amendmentId(),
                        "the appender allocates the amendment id"),
                () -> assertEquals("A-1", log().read().current(SET).orElseThrow().amendmentId(),
                        "the answered line names the amendment"));
    }

    @Test
    @DisplayName("a workspace setup answer records to the workspace's question and decision logs")
    void setupAnswerRecordsToTheWorkspaceStores() {
        var workspace = JournalScope.workspace(base, DecisionStore.PROJECT);
        DecisionStore.create(workspace);
        DecisionStore.append(locks, workspace,
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.SETUP, null, null, true),
                DecisionStore.delivered(SET, 1));
        var request = AnswerRequest.builder().scopeId("workspace").questionId(SET).revision(1)
                .parts(Map.of(SET, chosen("light"))).channel(QuestionChannel.CLI).build();
        var open = new OpenDecisions(base, DecisionStore.PROJECT).list(DecisionStore.quiet());

        var outcome = answer(request);

        var workspaceLog = new QuestionLog(workspace);
        var workspaceDecisions = new DecisionLog(workspace);
        assertAll("The setup answer writes the workspace's stores and blocks the setup",
                () -> assertTrue(outcome.accepted(), "the setup answer should be accepted"),
                () -> assertEquals(QuestionEvent.ANSWERED, workspaceLog.read().current(SET).orElseThrow().event(),
                        "the workspace question log holds the answered line"),
                () -> assertEquals("D-0001", workspaceLog.read().current(SET).orElseThrow().decisionId(),
                        "the answered line names the allocated id"),
                () -> assertEquals("question.answer", workspaceDecisions.read().records().getFirst().decisionPoint(),
                        "the workspace decision log holds the answer line"),
                () -> assertEquals(0, decisionLog().read().records().size(),
                        "the plan's decision log holds nothing"),
                () -> assertTrue(new WorkflowStatusStore(workspace).read().orElseThrow().amendments().isEmpty(),
                        "a setup answer records no plan amendment"),
                () -> assertEquals(DecisionBlocks.SETUP, open.stream().filter(decision -> decision.scopeType()
                        == JournalScopeType.WORKSPACE).findFirst().orElseThrow()
                        .structure().blocks(), "the workspace decision blocks the setup"));
    }

    @Test
    @DisplayName("an entry answer records to both entry stores and blocks the entry, never a plan")
    void entryAnswerRecordsToBothEntryStores() {
        var entry = new EntryId("ent-01234567");
        DecisionStore.createEntry(base, entry.value());
        var workspace = JournalScope.workspace(base, DecisionStore.PROJECT);
        DecisionStore.appendToEntry(locks, workspace, entry.value(),
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.ASK, null, null, false),
                DecisionStore.delivered(SET, 1));
        var request = AnswerRequest.builder().scopeId(entry.value()).questionId(SET).revision(1)
                .parts(Map.of(SET, chosen("light"))).channel(QuestionChannel.CLI).build();
        var decisions = new OpenDecisions(base, DecisionStore.PROJECT).list(DecisionStore.quiet());

        var outcome = answer(request);

        var entryQuestions = QuestionLog.ofEntry(workspace, entry);
        var entryDecisions = DecisionLog.ofEntry(workspace, entry);
        assertAll("The entry answer writes both entry stores and blocks only the entry",
                () -> assertTrue(outcome.accepted(), "the entry answer should be accepted"),
                () -> assertEquals(QuestionEvent.ANSWERED, entryQuestions.read().current(SET).orElseThrow().event(),
                        "the entry question log holds the answered line"),
                () -> assertEquals("D-0001", entryQuestions.read().current(SET).orElseThrow().decisionId(),
                        "the entry answered line names the allocated id"),
                () -> assertEquals("D-0001", entryDecisions.read().records().getFirst().decisionId(),
                        "the entry decision log holds the answer line"),
                () -> assertFalse(Files.exists(new DecisionLog(workspace).store()),
                        "the workspace decision log stays untouched"),
                () -> assertEquals(DecisionBlocks.ENTRY,
                        decisions.stream().filter(decision -> decision.structure().blocks() == DecisionBlocks.ENTRY)
                                .findFirst().orElseThrow().structure().blocks(),
                        "the entry decision blocks the entry"),
                () -> assertFalse(decisions.stream().anyMatch(decision -> decision.structure().blocks()
                        == DecisionBlocks.PLAN), "no entry decision holds a plan"));
    }

    @Test
    @DisplayName("an accepted answer reports decision.closed_elsewhere once per closing after the commit")
    void acceptedAnswerReportsClosedElsewhereAfterCommit() {
        DecisionStore.append(locks, plan, DecisionStore.asked(SET, SET, DecisionStore.LANE_PART),
                DecisionStore.delivered(SET, 1));
        ReportSink reports = createMock(ReportSink.class);
        var reported = new AtomicBoolean();
        expect(reports.report(ReportKind.DECISION_CLOSED_ELSEWHERE, ReportFrom.plan(DecisionStore.PROJECT, PLAN),
                Map.of("question_id", SET, "scope_id", PLAN),
                Map.of("question_id", SET, "channel", "cli", "scope_type", "plan"), null))
                .andAnswer(() -> {
                    reported.set(true);
                    return null;
                });
        replay(reports);
        var reporting = new DecisionAnswerEndpoint(base, DecisionStore.PROJECT, DecisionStore.CLOCK, reports);
        var scope = reporting.resolve(PLAN).orElseThrow();

        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var outcome = reporting.answer(scope, transaction, request(1, Map.of(SET, chosen("light"))));
            assertAll("The report waits for the closing transaction",
                    () -> assertTrue(outcome.accepted(), "the answer should be accepted"),
                    () -> assertFalse(reported.get(), "no report is written before the commit"));
            transaction.commit();
        }

        assertTrue(reported.get(), "the report is written once the transaction committed");
        verify(reports);
    }

    @Test
    @DisplayName("a failing report is logged and the reports of the remaining answered questions still run")
    void failingReportIsContainedPerQuestion() {
        askTwoParts(true);
        ReportSink reports = createMock(ReportSink.class);
        expect(reports.report(ReportKind.DECISION_CLOSED_ELSEWHERE, ReportFrom.plan(DecisionStore.PROJECT, PLAN),
                Map.of("question_id", SET, "scope_id", PLAN),
                Map.of("question_id", SET, "channel", "cli", "scope_type", "plan"), null))
                .andThrow(new UncheckedIOException(new IOException("the first report could not be written")));
        expect(reports.report(ReportKind.DECISION_CLOSED_ELSEWHERE, ReportFrom.plan(DecisionStore.PROJECT, PLAN),
                Map.of("question_id", SECOND, "scope_id", PLAN),
                Map.of("question_id", SECOND, "channel", "cli", "scope_type", "plan"), null)).andReturn(null);
        replay(reports);
        var reporting = new DecisionAnswerEndpoint(base, DecisionStore.PROJECT, DecisionStore.CLOCK, reports);
        var scope = reporting.resolve(PLAN).orElseThrow();

        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var outcome = reporting.answer(scope, transaction,
                    request(1, Map.of(SET, chosen("light"), SECOND, chosen("narrow"))));
            assertTrue(outcome.accepted(), "the answer should be accepted");
            transaction.commit();
        }

        assertAll("A failing report is contained",
                () -> assertEquals(QuestionEvent.ANSWERED, log().read().current(SET).orElseThrow().event(),
                        "the answer stays closed after the report failure"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.DECISION_CLOSING_REPORT_FAILED.resolveIdentifierString()));
        verify(reports);
    }

    @Test
    @DisplayName("a refused answer writes no decision.closed_elsewhere report")
    void refusedAnswerWritesNoClosingReport() {
        DecisionStore.append(locks, plan, DecisionStore.asked(SET, SET, DecisionStore.LANE_PART),
                DecisionStore.delivered(SET, 1));
        ReportSink reports = createMock(ReportSink.class);
        replay(reports);
        var reporting = new DecisionAnswerEndpoint(base, DecisionStore.PROJECT, DecisionStore.CLOCK, reports);
        var scope = reporting.resolve(PLAN).orElseThrow();

        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            var outcome = reporting.answer(scope, transaction, request(1, Map.of(SET, chosen("maybe"))));
            assertFalse(outcome.accepted(), "an unknown option should be refused");
            assertThrows(IllegalStateException.class, transaction::commit,
                    "a refused answer stages no transaction target");
        }

        verify(reports);
    }
}
