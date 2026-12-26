/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static de.planmarshall.core.store.QuestionRecordCodecTest.adjudicated;
import static de.planmarshall.core.store.QuestionRecordCodecTest.answered;
import static de.planmarshall.core.store.QuestionRecordCodecTest.asked;
import static de.planmarshall.core.store.QuestionRecordCodecTest.cancelled;
import static de.planmarshall.core.store.QuestionRecordCodecTest.delivered;
import static de.planmarshall.core.store.QuestionRecordCodecTest.id;
import static de.planmarshall.core.store.QuestionRecordCodecTest.revised;
import static de.planmarshall.core.store.QuestionRecordCodecTest.text;
import static de.planmarshall.core.store.QuestionRecordCodecTest.withdrawn;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.QuestionRecord.Answer;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.Decision;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.core.store.QuestionRefusal.AlreadyAnswered;
import de.planmarshall.core.store.QuestionRefusal.Conflict;
import de.planmarshall.core.store.QuestionRefusal.Unreadable;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The question log of a scope (PM-WF-12, PM-IMPL-2): one line per event, appended through the transaction of the scope
 * and never changed, the last readable line of a question its current line, and the two invariants the store holds
 * under the lock of the scope. The cases are grouped as {@link Nested} classes of this one test class — the location,
 * a closing line, the revision of an answer, a revision of the set, the current line, a log with a refused line and a
 * line malformed for the log — as ADR 025 F5 and ADR 034 require; the fixture they share is the state of this class.
 * The store paths are the layout contract; the entry and the epic are generated.
 */
@EnableGeneratorController
@DisplayName("Question log")
class QuestionLogStoreTest {

    /** The id of the project, generated within the project-id grammar. */
    // static: only the directory name; every expected path is derived from this same value.
    static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 20).next();

    /** The fixed clock of the transactions, at a generated instant. */
    // static: only passed to the transactions; no assertion reads the clock's instant back.
    static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()),
            ZoneOffset.UTC);

    @TempDir
    Path base;

    JournalScope scope;
    QuestionLog log;
    RecordingLockManager locks;
    AuditSink audit;

    @BeforeEach
    void createScope() throws IOException {
        QuestionRecordCodecTest.reseed();
        scope = JournalScope.plan(base, PROJECT,
                "plan-" + CoreGenerators.lowerCaseWords(3, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        log = new QuestionLog(scope);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    /**
     * Runs one write of the log in a transaction of its own, and commits it unless the log refused it; a refused
     * write must have added no target.
     */
    Optional<QuestionRefusal> write(Function<ScopeTransaction, Optional<QuestionRefusal>> action) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var refusal = action.apply(write);
            if (refusal.isEmpty()) {
                write.commit();
            } else {
                assertFalse(write.isTarget(log.store()), "a refused write adds nothing to the transaction");
            }
            return refusal;
        }
    }

    /**
     * Asks the set Q-001 of three questions: the decision on Q-001, the parts Q-002 and Q-003. The question ids are
     * the contract the log tests name the set by.
     */
    void askSet() {
        assertEquals(Optional.empty(), write(t -> log.ask(t, List.of(asked("Q-001", "Q-001"),
                asked("Q-002", "Q-001"), asked("Q-003", "Q-001")))), "the log should accept the set Q-001");
    }

    byte[] content() throws IOException {
        return Files.readAllBytes(log.store());
    }

    @Nested
    @DisplayName("location")
    class Location {

        @Test
        @DisplayName("lies at the path base of a plan or an epic, below workspace/ and below pending/<entry_id>/")
        void location() {
            var entryId = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            var entry = new EntryId(entryId);
            var workspace = JournalScope.workspace(base, PROJECT);
            var epic = JournalScope.epic(base, PROJECT, CoreGenerators.lowerCaseWords(3, 20).next());
            var lessons = JournalScope.lessons(base, PROJECT);

            assertAll(
                    () -> assertEquals(scope.pathBase().resolve("questions.jsonl"), log.store(),
                            "the plan log should lie at its path base"),
                    () -> assertEquals("questions.jsonl", new QuestionLog(epic).storePath(),
                            "the epic log should be named questions.jsonl"),
                    () -> assertEquals(epic.pathBase().resolve("questions.jsonl"), new QuestionLog(epic).store(),
                            "the epic log should lie at its path base"),
                    () -> assertEquals("workspace/questions.jsonl", new QuestionLog(workspace).storePath(),
                            "the workspace log should lie below workspace"),
                    () -> assertEquals("pending/" + entryId + "/questions.jsonl",
                            QuestionLog.ofEntry(workspace, entry).storePath(),
                            "the entry log should lie below its entry"),
                    () -> assertThrows(IllegalArgumentException.class, () -> QuestionLog.ofEntry(scope, entry),
                            "an entry log of a plan should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new QuestionLog(lessons),
                            "the lessons scope should have no question log"));
        }
    }

    @Nested
    @DisplayName("a closing line")
    class Closing {

        @Test
        @DisplayName("a second one is refused already_answered, and nothing is appended")
        void secondClosingLine() throws Exception {
            askSet();
            write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            var before = content();

            var again = write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            var reason = CoreGenerators.lowerCaseWords(3, 20).next();
            var withdrawal = write(t -> log.withdraw(t, List.of(withdrawn("Q-001").toBuilder().reason(reason).build())));

            assertAll(
                    () -> assertEquals(Optional.of(new AlreadyAnswered("Q-001")), again,
                            "a second answer should be refused"),
                    () -> assertEquals(AlreadyAnswered.ERROR_CODE, again.orElseThrow().code(),
                            "the refusal should carry its error code"),
                    () -> assertEquals("already_answered", AlreadyAnswered.ERROR_CODE,
                            "the error code should be already_answered"),
                    () -> assertEquals(Optional.of(new AlreadyAnswered("Q-001")), withdrawal,
                            "a withdrawal after the answer should be refused"),
                    () -> assertArrayEquals(before, content(), "the refused lines should append nothing"));
        }

        @Test
        @DisplayName("two of them in one append are refused, and neither is appended")
        void twoInOneAppend() throws Exception {
            askSet();
            var before = content();

            var refusal = write(t -> log.append(t, List.of(answered("Q-002", 1), withdrawn("Q-002"))));

            assertAll(
                    () -> assertEquals(Optional.of(new AlreadyAnswered("Q-002")), refusal,
                            "two closing lines should be refused"),
                    () -> assertArrayEquals(before, content(), "the refused append should add nothing"));
        }

        @Test
        @DisplayName("an answer after cancelled is refused, and nothing is appended")
        void answerAfterCancelled() throws Exception {
            askSet();
            write(t -> log.cancel(t, List.of(cancelled("Q-001"), cancelled("Q-002"), cancelled("Q-003"))));
            var before = content();

            var refusal = write(t -> log.answer(t, List.of(answered("Q-001", 1))));

            assertAll(
                    () -> assertEquals(Optional.of(new AlreadyAnswered("Q-001")), refusal,
                            "an answer after cancel should be refused"),
                    () -> assertArrayEquals(before, content(), "the refused answer should append nothing"),
                    () -> assertTrue(log.read().isClosed("Q-001"), "the cancelled question should be closed"));
        }
    }

    @Nested
    @DisplayName("the revision of an answer")
    class AnswerRevision {

        @Test
        @DisplayName("of an older revision is refused conflict, carrying the current revision")
        void olderRevision() throws Exception {
            askSet();
            write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 2), revised("Q-003", 2))));
            var before = content();

            var refusal = write(t -> log.answer(t, List.of(answered("Q-001", 1))));

            assertAll(
                    () -> assertEquals(Optional.of(new Conflict("Q-001", 2)), refusal,
                            "the answer should conflict with revision 2"),
                    () -> assertEquals("conflict", refusal.orElseThrow().code(),
                            "the refusal should carry the code conflict"),
                    () -> assertArrayEquals(before, content(), "a refused answer should append nothing"),
                    () -> assertFalse(log.read().isClosed("Q-001"), "the question should stay open"));
        }

        @Test
        @DisplayName("of a revision not yet made, an adjudication or a delivery of an old one are refused conflict")
        void otherRevisions() {
            askSet();
            write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 2), revised("Q-003", 2))));
            // 3 is the first revision above the current one (2), the boundary of the contract, so it stays a literal
            var future = 3;

            assertAll(
                    () -> assertEquals(Optional.of(new Conflict("Q-001", 2)),
                            write(t -> log.answer(t, List.of(answered("Q-001", future)))),
                            "an answer to a future revision should conflict"),
                    () -> assertEquals(Optional.of(new Conflict("Q-002", 2)),
                            write(t -> log.adjudicate(t, List.of(adjudicated("Q-002", 1)))),
                            "an old adjudication should conflict"),
                    () -> assertEquals(Optional.of(new Conflict("Q-003", 2)),
                            write(t -> log.deliver(t, List.of(delivered("Q-003", 1)))),
                            "an old delivery should conflict"));
        }

        @Test
        @DisplayName("of the current revision is appended with its adjudication in one append")
        void adjudicatedAndAnswered() {
            askSet();
            var answer = answered("Q-001", 1).toBuilder().answer(new Answer(AnswerKind.CHOSEN,
                    List.of(QuestionRecordCodecTest.BRANCH_KEY), null, null, text(Generators.integers(1, 6).next()), null,
                    false, null)).build();

            var refusal = write(t -> log.append(t, List.of(adjudicated("Q-001", 1), answer)));

            assertAll(
                    () -> assertEquals(Optional.empty(), refusal, "the log should accept the append"),
                    () -> assertEquals(Optional.of(answer), log.read().current("Q-001"),
                            "the answer with its note should be current"));
        }

        @Test
        @DisplayName("a conflict names a revision from 1")
        void conflictRevision() {
            // 0 is the highest refused revision, so it is the boundary of the contract and stays a literal
            var revision = Generators.integers(Integer.MIN_VALUE, -1).next();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new Conflict("Q-001", 0),
                            "the boundary revision 0 should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Conflict("Q-001", revision),
                            "a revision below 0 should be refused"));
        }
    }

    @Nested
    @DisplayName("a revision")
    class Revision {

        /** @return a decision of the revision, its title and header generated */
        private static Decision revisedDecision() {
            return new Decision(QuestionRecordCodecTest.text(Generators.integers(1, 4).next()),
                    QuestionRecordCodecTest.text(Generators.integers(1, 8).next()), "", List.of(),
                    Reversibility.COSTLY);
        }

        @Test
        @DisplayName("appends a revised line for every question of its set, all with the new revision")
        void revisesWholeSet() throws Exception {
            askSet();
            var before = content();

            var refusal = write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 2),
                    revised("Q-003", 2))));

            var lines = log.read();
            assertAll(
                    () -> assertEquals(Optional.empty(), refusal, "the log should accept the revision"),
                    () -> assertArrayEquals(before, Arrays.copyOf(content(), before.length),
                            "the asked lines should stay as they were"),
                    () -> assertEquals(6, lines.records().size(), "the log should hold six lines"),
                    () -> assertEquals(List.of(OptionalInt.of(2), OptionalInt.of(2), OptionalInt.of(2)),
                            List.of(lines.currentRevision("Q-001"), lines.currentRevision("Q-002"),
                                    lines.currentRevision("Q-003")), "every question should be at revision 2"),
                    () -> assertEquals(Optional.of(revised("Q-003", 2)), lines.current("Q-003"),
                            "the revised line of Q-003 should be current"));
        }

        @Test
        @DisplayName("of a set with a closed question revises the open ones only")
        void revisesOpenQuestions() {
            askSet();
            write(t -> log.answer(t, List.of(answered("Q-002", 1))));

            var refusal = write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-003", 2))));

            assertAll(
                    () -> assertEquals(Optional.empty(), refusal, "the log should accept the revision"),
                    () -> assertEquals(OptionalInt.of(1), log.read().currentRevision("Q-002"),
                            "the closed question should stay at 1"),
                    () -> assertEquals(OptionalInt.of(2), log.read().currentRevision("Q-003"),
                            "the open question should be at revision 2"));
        }

        @Test
        @DisplayName("of a closed question is refused already_answered, and nothing is appended")
        void closedQuestion() throws Exception {
            askSet();
            write(t -> log.answer(t, List.of(answered("Q-002", 1))));
            var before = content();

            var refusal = write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 2),
                    revised("Q-003", 2))));

            assertAll(
                    () -> assertEquals(Optional.of(new AlreadyAnswered("Q-002")), refusal,
                            "the closed question should be refused"),
                    () -> assertArrayEquals(before, content(), "the refused revision should append nothing"));
        }

        @Test
        @DisplayName("carries the decision on the first question of the set, and only there")
        void decisionOnlyOnTheFirstQuestion() throws Exception {
            askSet();
            var decision = revisedDecision();
            var onTheFirst = revised("Q-001", 2).toBuilder().decision(decision).build();
            var onAPart = revised("Q-002", 2).toBuilder().decision(decision).build();

            var fault = assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.revise(t, List.of(onTheFirst, onAPart, revised("Q-003", 2)))),
                    "a decision on a part should be a fault");
            var refusedNothing = log.read().records().size();
            var before = content();
            var accepted = write(t -> log.revise(t, List.of(onTheFirst, revised("Q-002", 2), revised("Q-003", 2))));

            assertAll(
                    () -> assertTrue(fault.getMessage().contains("first question of the set"),
                            "the fault should name the first question"),
                    () -> assertEquals(3, refusedNothing, "a refused revision adds nothing"),
                    () -> assertArrayEquals(before, Arrays.copyOf(content(), before.length),
                            "the accepted revision follows the asked lines"),
                    () -> assertEquals(Optional.empty(), accepted, "the log should accept the revision"),
                    () -> assertEquals(Optional.of(onTheFirst), log.read().current("Q-001"),
                            "the first question carries the new decision"));
        }

        @Test
        @DisplayName("of a set whose first question is closed carries no decision: a changed decision needs a new one")
        void decisionAfterTheFirstQuestionClosed() throws Exception {
            askSet();
            write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            var onAPart = revised("Q-002", 2).toBuilder().decision(revisedDecision()).build();

            var fault = assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.revise(t, List.of(onAPart, revised("Q-003", 2)))),
                    "a decision on a part should be a fault");
            var before = content();
            var accepted = write(t -> log.revise(t, List.of(revised("Q-002", 2), revised("Q-003", 2))));

            assertAll(
                    () -> assertTrue(fault.getMessage().contains("first question of the set"),
                            "the fault should name the first question"),
                    () -> assertArrayEquals(before, Arrays.copyOf(content(), before.length),
                            "the refused revision adds nothing"),
                    () -> assertEquals(Optional.empty(), accepted, "the log should accept the revision"),
                    () -> assertEquals(OptionalInt.of(2), log.read().currentRevision("Q-002"),
                            "the open part should be at revision 2"));
        }

        @Test
        @DisplayName("of a part of the set, with two revisions, or not above the current one is a fault of the caller")
        void malformedRevision() throws Exception {
            askSet();
            var before = content();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 2)))),
                            "a revision of a part of the set is a fault"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 3),
                                    revised("Q-003", 2)))), "a revision with two numbers should be a fault"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.revise(t, List.of(revised("Q-001", 1), revised("Q-002", 1),
                                    revised("Q-003", 1)))), "a revision not above the current is a fault"),
                    () -> assertArrayEquals(before, content(), "the faulty revisions should append nothing"));
        }

        @Test
        @DisplayName("that skips a revision is a fault of the caller naming the next revision, and appends nothing")
        void skippedRevision() throws Exception {
            askSet();
            var before = content();
            // 3 is the first skipped revision, so it is the boundary of the contract and stays a literal
            var firstSkipped = reviseSkipping(3);
            var skipped = reviseSkipping(Generators.integers(4, 100).next());

            assertAll(
                    () -> assertTrue(firstSkipped.getMessage().contains("next revision 2"),
                            "the first skipped revision should name revision 2"),
                    () -> assertTrue(skipped.getMessage().contains("next revision 2"),
                            "the fault should name the next revision 2"),
                    () -> assertArrayEquals(before, content(), "the skipped revision should append nothing"));
        }

        /** @return the fault of revising every question of the set to the given revision, which is not the next one */
        private IllegalArgumentException reviseSkipping(int revision) {
            return assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.revise(t, List.of(revised("Q-001", revision), revised("Q-002", revision),
                            revised("Q-003", revision)))), "a skipped revision should be a fault");
        }

        @Test
        @DisplayName("that revises every open question and then answers one of them is appended whole")
        void revisesWholeSetThenAnswers() {
            askSet();

            var refusal = write(t -> log.append(t, List.of(revised("Q-001", 2), revised("Q-002", 2),
                    revised("Q-003", 2), answered("Q-002", 2))));

            var lines = log.read();
            assertAll(
                    () -> assertEquals(Optional.empty(), refusal, "the log should accept the append"),
                    () -> assertEquals(7, lines.records().size(), "the log should hold seven lines"),
                    () -> assertTrue(lines.isClosed("Q-002"), "the answered question should be closed"),
                    () -> assertFalse(lines.isClosed("Q-003"), "the revised question should stay open"),
                    () -> assertEquals(OptionalInt.of(2), lines.currentRevision("Q-003"),
                            "the open question should be at revision 2"));
        }

        @Test
        @DisplayName("that revises every open question and then withdraws one of them is appended whole")
        void revisesWholeSetThenWithdraws() {
            askSet();

            var refusal = write(t -> log.append(t, List.of(revised("Q-001", 2), revised("Q-002", 2),
                    revised("Q-003", 2), withdrawn("Q-003"))));

            var lines = log.read();
            assertAll(
                    () -> assertEquals(Optional.empty(), refusal, "the log should accept the append"),
                    () -> assertEquals(7, lines.records().size(), "the log should hold seven lines"),
                    () -> assertEquals(Optional.of(withdrawn("Q-003")), lines.current("Q-003"),
                            "the withdrawal of Q-003 should be current"),
                    () -> assertFalse(lines.isClosed("Q-001"), "the first question should stay open"));
        }

        @Test
        @DisplayName("that revises part of the open set and then answers the rest is a fault, and appends nothing")
        void revisesPartThenAnswers() throws Exception {
            askSet();
            var before = content();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.append(t, List.of(revised("Q-001", 2), revised("Q-002", 2),
                                    answered("Q-003", 1)))), "answering the unrevised rest is a fault"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.append(t, List.of(revised("Q-001", 2), revised("Q-002", 2),
                                    answered("Q-002", 2)))), "a partial revision then answer is a fault"),
                    () -> assertArrayEquals(before, content(), "the faulty appends should append nothing"));
        }
    }

    @Nested
    @DisplayName("the current line")
    class CurrentLine {

        @Test
        @DisplayName("is the last readable line, each change a new line that leaves the lines before it as they were")
        void lastLineIsCurrent() throws Exception {
            askSet();
            var asked = content();
            write(t -> log.deliver(t, List.of(delivered("Q-001", 1))));
            write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            var notAsked = id("Q-%03d", Generators.integers(4, 999).next());

            var lines = log.read();

            assertAll(
                    () -> assertArrayEquals(asked, Arrays.copyOf(content(), asked.length),
                            "the asked lines should stay as they were"),
                    () -> assertEquals(List.of(asked("Q-001", "Q-001"), delivered("Q-001", 1), answered("Q-001", 1)),
                            lines.of("Q-001"), "the question should have its three lines"),
                    () -> assertEquals(Optional.of(answered("Q-001", 1)), lines.current("Q-001"),
                            "the answer should be the current line"),
                    () -> assertEquals(Optional.of(asked("Q-002", "Q-001")), lines.current("Q-002"),
                            "the asked line of Q-002 should be current"),
                    () -> assertEquals(Optional.empty(), lines.current(notAsked),
                            "a question not asked should have no line"),
                    () -> assertTrue(lines.isClosed("Q-001"), "the answered question should be closed"),
                    () -> assertFalse(lines.isClosed("Q-002"), "the unanswered question should be open"),
                    () -> assertEquals(OptionalInt.empty(), lines.currentRevision(notAsked),
                            "a question not asked should have no revision"));
        }

        @Test
        @DisplayName("is read past a refused line, which keeps its line number, and before a torn tail (wire lines)")
        void refusedLineAndTornTail() throws Exception {
            askSet();
            Files.write(log.store(), "{\"format_version\":1,\"event\":\"expired\"}\n".getBytes(UTF_8),
                    StandardOpenOption.APPEND);
            var size = Files.size(log.store());
            Files.write(log.store(), "{\"format_version\":1,".getBytes(UTF_8), StandardOpenOption.APPEND);

            var lines = log.read();

            assertAll(
                    () -> assertEquals(3, lines.records().size(), "the three asked lines should be read"),
                    () -> assertEquals(List.of(4L), lines.refused().stream().map(JsonlStoreFile.Refused::line)
                            .toList(), "the refused line should keep its number 4"),
                    () -> assertEquals(size, lines.tornTailOffset(),
                            "the torn tail should start after line 4"),
                    () -> assertEquals(Optional.of(asked("Q-003", "Q-001")), lines.current("Q-003"),
                            "the asked line of Q-003 should be current"));
        }

        @Test
        @DisplayName("of a log that does not exist is none")
        void absent() {
            var lines = log.read();

            assertAll(
                    () -> assertEquals(List.of(), lines.entries(), "an absent log should have no entries"),
                    () -> assertNull(lines.tornTailOffset(), "an absent log should have no torn tail"));
        }
    }

    @Nested
    @EnableTestLogger
    @DisplayName("the end of the scope")
    class ScopeEnds {

        /** The instant of the end, apart from that of every other line. */
        private final Instant end = Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next());

        private void end() {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
                log.cancelOpen(write, end);
                if (write.isTarget(log.store())) {
                    write.commit();
                }
            }
        }

        @Test
        @DisplayName("cancels each open question scope_ended, and leaves a closed one as it is")
        void cancelsEachOpenQuestion() {
            askSet();
            write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 2), revised("Q-003", 2))));
            write(t -> log.answer(t, List.of(answered("Q-001", 2))));

            end();

            var lines = log.read().records();
            assertAll("the ended log",
                    () -> assertEquals(List.of("Q-002", "Q-003"), lines.stream()
                            .filter(line -> line.event() == QuestionEvent.CANCELLED).map(QuestionRecord::questionId)
                            .toList(), "the two open questions are cancelled"),
                    () -> assertTrue(lines.stream().filter(line -> line.event() == QuestionEvent.CANCELLED)
                                    .allMatch(line -> "scope_ended".equals(line.reason()) && end.equals(line.at())),
                            "each line has the reason and the instant"),
                    () -> assertEquals(QuestionEvent.ANSWERED, log.read().current("Q-001").orElseThrow().event(),
                            "the answered question keeps its answer"));
        }

        @Test
        @DisplayName("writes nothing where no question is open or no log exists")
        void nothingOpen() throws Exception {
            end();
            var without = Files.exists(log.store());
            askSet();
            end();
            var closed = content();

            end();

            assertAll("the untouched log",
                    () -> assertFalse(without, "no log is created by the end"),
                    () -> assertArrayEquals(closed, content(), "a closed log takes no further line"));
        }

        /** Lines no transaction writes: one of a question never asked, and one behind the answer of its question. */
        @Test
        @DisplayName("cancels the open questions beside a line whose question was edited away or is answered")
        void cancelsBesideAnEditedLine() throws Exception {
            askSet();
            write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            appendRaw(delivered("Q-009", 1));
            appendRaw(delivered("Q-001", 1));

            end();

            assertEquals(List.of("Q-002", "Q-003"), log.read().records().stream()
                            .filter(line -> line.event() == QuestionEvent.CANCELLED).map(QuestionRecord::questionId).toList(),
                    "the two open questions are cancelled");
        }

        @Test
        @DisplayName("leaves a log that is a symbolic link, or no file, as it is and logs it")
        void leavesWhatIsNoLog() throws Exception {
            askSet();
            var elsewhere = Files.move(log.store(), log.store().resolveSibling("elsewhere.jsonl"));
            var before = Files.readAllBytes(elsewhere);
            Files.createSymbolicLink(log.store(), elsewhere);

            end();
            Files.delete(log.store());
            Files.createDirectory(log.store());
            end();

            assertArrayEquals(before, Files.readAllBytes(elsewhere), "nothing is written through the link");
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "passes through the symbolic link");
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.OPEN_QUESTIONS_KEPT.resolveIdentifierString());
        }

        private void appendRaw(QuestionRecord line) throws IOException {
            Files.write(log.store(), WaiverLog.line(QuestionRecordCodec.write(line)), StandardOpenOption.APPEND);
        }
    }

    @Nested
    @EnableTestLogger
    @DisplayName("a log with a refused line")
    class RefusedLine {

        @Test
        @DisplayName("stays as it is at the end of its scope, which goes on and is logged")
        void endOfTheScope() throws Exception {
            askSet();
            appendRefusedAnswer();
            var before = content();

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
                log.cancelOpen(write, CLOCK.instant());
                assertFalse(write.isTarget(log.store()), "the ending transaction gets no line");
            }

            assertArrayEquals(before, content(), "no question of the log is cancelled");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.OPEN_QUESTIONS_KEPT.format(log.store(), "line 4 cannot be read"));
        }

        /** The closing line of Q-001 in a newer format version: refused when read, so its question looks open. */
        private static final String NEWER_ANSWER =
                "{\"format_version\":2,\"event\":\"answered\",\"question_id\":\"Q-001\",\"revision\":1}\n";

        private void appendRefusedAnswer() throws IOException {
            Files.write(log.store(), NEWER_ANSWER.getBytes(UTF_8), StandardOpenOption.APPEND);
            assertEquals(List.of(4L), log.read().refused().stream().map(JsonlStoreFile.Refused::line).toList(),
                    "the newer answer should be refused as line 4");
        }

        @Test
        @DisplayName("refuses a second closing line unreadable, and nothing is appended")
        void secondClosingLine() throws Exception {
            askSet();
            appendRefusedAnswer();
            var before = content();

            var answer = write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            var withdrawal = write(t -> log.withdraw(t, List.of(withdrawn("Q-001"))));

            assertAll(
                    () -> assertEquals(Optional.of(new Unreadable("Q-001", 4)), answer,
                            "the answer should be refused unreadable"),
                    () -> assertEquals("unreadable", answer.orElseThrow().code(),
                            "the refusal should carry the code unreadable"),
                    () -> assertEquals(Optional.of(new Unreadable("Q-001", 4)), withdrawal,
                            "the withdrawal should be refused unreadable"),
                    () -> assertArrayEquals(before, content(), "the refused lines should append nothing"));
        }

        @Test
        @DisplayName("refuses a revision unreadable, and nothing is appended")
        void revision() throws Exception {
            askSet();
            appendRefusedAnswer();
            var before = content();

            var refusal = write(t -> log.revise(t, List.of(revised("Q-001", 2), revised("Q-002", 2),
                    revised("Q-003", 2))));

            assertAll(
                    () -> assertEquals(Optional.of(new Unreadable("Q-001", 4)), refusal,
                            "the revision should be refused unreadable"),
                    () -> assertArrayEquals(before, content(), "the refused revision should append nothing"));
        }

        @Test
        @DisplayName("refuses an asked line too, as no refused line can be told apart from one about its question")
        void askedLine() throws Exception {
            askSet();
            appendRefusedAnswer();
            var before = content();
            var question = id("Q-%03d", Generators.integers(4, 999).next());

            var refusal = write(t -> log.ask(t, List.of(asked(question, question))));

            assertAll(
                    () -> assertEquals(Optional.of(new Unreadable(question, 4)), refusal,
                            "the new question should be refused unreadable"),
                    () -> assertArrayEquals(before, content(), "the refused question should append nothing"));
        }

        @Test
        @DisplayName("without it, a second closing line and an old revision are refused as before")
        void control() throws Exception {
            askSet();
            write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            write(t -> log.revise(t, List.of(revised("Q-002", 2), revised("Q-003", 2))));
            var before = content();

            var again = write(t -> log.answer(t, List.of(answered("Q-001", 1))));
            var old = write(t -> log.answer(t, List.of(answered("Q-002", 1))));

            assertAll(
                    () -> assertEquals(List.of(), log.read().refused(), "the log should hold no refused line"),
                    () -> assertEquals(Optional.of(new AlreadyAnswered("Q-001")), again,
                            "a second answer should be already answered"),
                    () -> assertEquals(Optional.of(new Conflict("Q-002", 2)), old,
                            "an old revision should be a conflict"),
                    () -> assertArrayEquals(before, content(), "the refused answers should append nothing"));
        }

        @Test
        @DisplayName("is named by its line number from 1")
        void refusedLineNumber() {
            // 0 is the highest refused line number, so it is the boundary of the contract and stays a literal
            var line = Generators.longs(Long.MIN_VALUE, -1).next();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new Unreadable("Q-001", 0),
                            "the boundary line number 0 should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Unreadable("Q-001", line),
                            "a line number below 0 should be refused"));
        }
    }

    @Nested
    @DisplayName("a line malformed for the log")
    class Malformed {

        /** @return a question id outside the set Q-001, between the given numbers */
        private static String outsideTheSet(int from, int to) {
            return id("Q-%03d", Generators.integers(from, to).next());
        }

        @Test
        @DisplayName("a question asked twice, or a line about a question the log has not asked, is refused")
        void unknownOrRepeatedQuestion() {
            askSet();
            var notAsked = outsideTheSet(4, 999);
            var part = outsideTheSet(4, 500);
            var set = outsideTheSet(501, 999);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.ask(t, List.of(asked("Q-002", "Q-002")))),
                            "a question asked twice should be a fault"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.answer(t, List.of(answered(notAsked, 1)))),
                            "an answer to an unknown question is a fault"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.ask(t, List.of(asked(part, set)))),
                            "a part of an unknown set should be a fault"));
        }

        @Test
        @DisplayName("asking a further part into a set the log already holds is a fault, and appends nothing")
        void partIntoExistingSet() throws Exception {
            askSet();
            var before = content();
            var part = outsideTheSet(4, 999);

            var fault = assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.append(t, List.of(asked(part, "Q-001")))),
                    "a part into a held set should be a fault");

            assertAll(
                    () -> assertTrue(fault.getMessage().contains("asked already"),
                            "the fault should say the set is asked already"),
                    () -> assertArrayEquals(before, content(), "the faulty append should add nothing"),
                    () -> assertEquals(OptionalInt.of(1), log.read().currentRevision("Q-001"),
                            "the set stays revisable as it was asked"));
        }

        @Test
        @DisplayName("a part that names a set the log does not hold is refused")
        void partNamesASetTheLogDoesNotHold() throws Exception {
            askSet();
            var before = content();
            var part = outsideTheSet(4, 500);
            var set = outsideTheSet(501, 999);

            var fault = assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.append(t, List.of(asked(part, set)))),
                    "a part of an unknown set should be a fault");

            assertAll(
                    () -> assertTrue(fault.getMessage().contains("which is not asked"),
                            "the fault should say the set is not asked"),
                    () -> assertArrayEquals(before, content(), "the faulty append should add nothing"));
        }

        @Test
        @DisplayName("a part that names a question which is no first question of a set is refused")
        void partNamesNoFirstQuestion() throws Exception {
            askSet();
            var before = content();
            var part = outsideTheSet(4, 999);

            var fault = assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.append(t, List.of(asked(part, "Q-002")))),
                    "a part of a part should be a fault");

            assertAll(
                    () -> assertTrue(fault.getMessage().contains("no first question of a set"),
                            "the fault should name no first question"),
                    () -> assertTrue(fault.getMessage().contains(part), "the fault should name the asked part"),
                    () -> assertTrue(fault.getMessage().contains("Q-002"), "the fault should name the named question"),
                    () -> assertArrayEquals(before, content(), "the faulty append should add nothing"));
        }

        @Test
        @DisplayName("asking a part after a revision of its set began in the same append is refused, and nothing is"
                + " appended")
        void partAfterRevisionInOneAppend() {
            var fault = assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.append(t, List.of(asked("Q-001", "Q-001"), revised("Q-001", 2),
                            asked("Q-002", "Q-001")))), "a part after a revision should be a fault");
            write(t -> log.append(t, List.of(asked("Q-003", "Q-003"), asked("Q-004", "Q-003"))));

            assertAll(
                    () -> assertTrue(fault.getMessage().contains("revised already"),
                            "the fault should say the set is revised"),
                    () -> assertEquals(2, log.read().records().size(),
                            "only the accepted append should hold lines"),
                    () -> assertEquals(OptionalInt.of(1), log.read().currentRevision("Q-003"),
                            "the accepted set should be at revision 1"));
        }

        @Test
        @DisplayName("asking a part after the first question of its set was closed in the same append is refused")
        void partAfterFirstQuestionClosedInOneAppend() {
            var fault = assertThrows(IllegalArgumentException.class,
                    () -> write(t -> log.append(t, List.of(asked("Q-001", "Q-001"), answered("Q-001", 1),
                            asked("Q-002", "Q-001")))), "a part after the close should be a fault");

            assertAll(
                    () -> assertTrue(fault.getMessage().contains("closed already"),
                            "the fault should say the set is closed"),
                    () -> assertFalse(Files.exists(log.store()), "the refused append adds nothing"));
        }

        @Test
        @DisplayName("a set not named by its first question, a line of another event, or no line is refused")
        void wrongShape() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.ask(t, List.of(asked("Q-002", "Q-001"), asked("Q-001", "Q-001")))),
                            "a set not led by its first question is a fault"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> write(t -> log.answer(t, List.of(delivered("Q-001", 1)))),
                            "a delivered line as an answer is a fault"),
                    () -> assertThrows(IllegalArgumentException.class, () -> write(t -> log.append(t, List.of())),
                            "an append without a line should be a fault"),
                    () -> assertFalse(Files.exists(log.store()), "the faulty appends should create no log"));
        }

        @Test
        @DisplayName("an append through a transaction of another scope is refused")
        void otherScope() throws Exception {
            var other = JournalScope.plan(base, PROJECT,
                    "other-" + CoreGenerators.lowerCaseWords(3, 20).next());
            Files.createDirectories(other.journalFile().getParent());
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(other.lockKey());
                var write = ScopeTransaction.open(transaction, other, audit, CLOCK);
                var questions = List.of(asked("Q-001", "Q-001"));

                assertThrows(IllegalArgumentException.class, () -> log.ask(write, questions),
                        "a transaction of another scope is a fault");
            }
        }
    }
}
