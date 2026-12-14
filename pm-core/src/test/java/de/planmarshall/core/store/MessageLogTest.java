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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageEvent.Sender;
import de.planmarshall.core.store.MessageLog.Direction;
import de.planmarshall.core.store.MessageLog.LogState;
import de.planmarshall.core.store.MessageLog.MessageState;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The message log appends through the shared JSONL path and folds the states of the specification: the empty states are
 * distinct, a message an unreadable line references folds to {@code unknown}, an id is never reused including one of an
 * unparseable line, a torn tail is repaired by the next append while a malformed complete line stays and is named, and a
 * transition for an unknown or terminal message is refused.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Message log")
class MessageLogTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    private static final Sender PLAN = new Sender(Scope.PLAN, "plan-one");

    @TempDir
    Path base;

    private LockKey epicLock;
    private RecordingLockManager locks;
    private Path file;
    private AuditSink audit;
    private MessageLog log;

    @BeforeEach
    void createLog() {
        var project = "project-" + CoreGenerators.lowerCaseWords(4, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 8).next();
        epicLock = LockKey.epic(base, project, epicId);
        locks = new RecordingLockManager();
        file = base.resolve("inbox.jsonl");
        audit = AuditSinkDoubles.capturing(newCapture());
        log = new MessageLog(new JsonlStoreFile(file, epicLock), Direction.INBOX);
    }

    private MessageEvent append(String summary) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(epicLock);
            return log.appendMessage(transaction, audit, AT, PLAN, Kind.BLOCKER_REPORT, summary, null, null);
        }
    }

    private void transition(MessageEvent event) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(epicLock);
            log.appendTransition(transaction, audit, event);
        }
    }

    private static MessageEvent processed(String messageId) {
        return MessageEvent.builder().formatVersion(1).event(Event.PROCESSED).messageId(messageId).at(AT)
                .by("epic-one").outcome("recorded").build();
    }

    private static MessageEvent annotation(String messageId) {
        return MessageEvent.builder().formatVersion(1).event(Event.ANNOTATION).messageId(messageId).at(AT)
                .by("epic-one").note("a correction").build();
    }

    @Test
    @DisplayName("a message folds to pending, the next event to claimed and to processed")
    void foldsTheInboxStates() {
        var created = append("A message");
        var claimed = MessageEvent.builder().formatVersion(1).event(Event.CLAIMED).messageId(created.messageId())
                .at(AT).by("epic-one").build();

        var pending = log.fold();
        transition(claimed);
        var claimedFold = log.fold();
        transition(processed(created.messageId()));
        var processedFold = log.fold();

        assertAll("the folded states",
                () -> assertEquals(LogState.MESSAGES, pending.state(), "a pending message keeps the log open"),
                () -> assertEquals(MessageState.PENDING,
                        pending.message(created.messageId()).orElseThrow().state(), "the message is pending"),
                () -> assertEquals(MessageState.CLAIMED,
                        claimedFold.message(created.messageId()).orElseThrow().state(), "the message is claimed"),
                () -> assertEquals(MessageState.PROCESSED,
                        processedFold.message(created.messageId()).orElseThrow().state(), "the message is processed"),
                () -> assertEquals(LogState.ALL_PROCESSED, processedFold.state(),
                        "an all-processed log answers its own state"));
    }

    @Test
    @DisplayName("a merged log keeps a processed message processed")
    void mergedLogKeepsProcessed() {
        var created = append("A message");
        transition(processed(created.messageId()));
        appendRaw("{\"format_version\":1,\"event\":\"claimed\",\"message_id\":\"" + created.messageId()
                + "\",\"at\":\"2026-12-11T09:00:00Z\",\"by\":\"epic-one\"}");

        var fold = log.fold();
        var claimed = MessageEvent.builder().formatVersion(1).event(Event.CLAIMED)
                .messageId(created.messageId()).at(AT).by("epic-one").build();

        assertAll("the merged fold",
                () -> assertEquals(MessageState.PROCESSED,
                        fold.message(created.messageId()).orElseThrow().state(),
                        "the terminal state is not replaced by a later event"),
                () -> assertEquals(LogState.ALL_PROCESSED, fold.state(), "the log stays all processed"),
                () -> assertThrows(IllegalStateException.class, () -> transition(claimed),
                        "a later claim of a processed message is refused"));
    }

    @Nested
    @DisplayName("Empty and unreadable states")
    class EmptyStates {

        @Test
        @DisplayName("no file, an empty file and an all-processed log are three different results")
        void distinctEmptyStates() {
            var absent = log.fold();
            var created = append("A message");
            transition(processed(created.messageId()));
            var allProcessed = log.fold();
            var emptyLog = new MessageLog(new JsonlStoreFile(base.resolve("empty.jsonl"), epicLock), Direction.INBOX);
            writeEmpty(base.resolve("empty.jsonl"));

            assertAll("the empty states",
                    () -> assertEquals(LogState.NO_FILE, absent.state(), "an absent file is its own state"),
                    () -> assertEquals(LogState.EMPTY_FILE, emptyLog.fold().state(),
                            "an empty file is its own state"),
                    () -> assertEquals(LogState.ALL_PROCESSED, allProcessed.state(),
                            "an all-processed log is its own state"),
                    () -> assertNotEquals(absent.state(), allProcessed.state(),
                            "no file and all processed are not the same answer"));
        }

        @Test
        @DisplayName("a malformed complete line stays and is named while the other messages stay readable")
        void malformedLineStays() {
            var created = append("A message");
            appendRaw("{\"format_version\":1,\"event\":\"claimed\"");

            var fold = log.fold();

            assertAll("the malformed line",
                    () -> assertEquals(LogState.UNREADABLE, fold.state(), "the log reports itself unreadable"),
                    () -> assertEquals(1, fold.refused().size(), "the one refused line is named"),
                    () -> assertEquals(2L, fold.failingLine(), "the failing line is the second"),
                    () -> assertEquals(MessageState.PENDING,
                            fold.message(created.messageId()).orElseThrow().state(),
                            "the readable message stays readable"),
                    () -> assertEquals(2, lineCount(), "the malformed line stays in place"));
        }

        @Test
        @DisplayName("a parsed refused line without a top-level id yields no messageIdOf identity")
        void parsedRefusedLineWithoutTopLevelIdYieldsNoMessageId() {
            var created = append(generatedSummary());
            appendRaw("{\"format_version\":1,\"event\":\"message\","
                    + "\"payload\":{\"message_id\":\"" + created.messageId() + "\"}}");

            var fold = log.fold();

            assertAll("the parsed refused line",
                    () -> assertEquals(LogState.UNREADABLE, fold.state(), "the refused line makes the log unreadable"),
                    () -> assertEquals(MessageState.PENDING,
                            fold.message(created.messageId()).orElseThrow().state(),
                            "the readable message keeps its pending state"));
        }

        @Test
        @DisplayName("a message an unreadable referencing line names folds to unknown")
        void unknownMessage() {
            var mailbox = new MessageLog(new JsonlStoreFile(base.resolve("mailbox.jsonl"), epicLock),
                    Direction.MAILBOX);
            writeMessage(mailbox.store());
            appendRaw(mailbox.store(), "{\"format_version\":1,\"event\":\"consumed\","
                    + "\"message_id\":\"msg-0001\",\"at\":\"2026-12-11T09:00:00Z\",\"by\":}");

            var fold = mailbox.fold();

            assertAll("the unknown message",
                    () -> assertEquals(LogState.UNREADABLE, fold.state(), "the log is unreadable"),
                    () -> assertEquals(MessageState.UNKNOWN,
                            fold.message("msg-0001").orElseThrow().state(), "the message folds to unknown"));
        }

        @Test
        @DisplayName("a transition of the other vocabulary makes the log unreadable")
        void foreignVocabulary() {
            var mailbox = new MessageLog(new JsonlStoreFile(base.resolve("foreign.jsonl"), epicLock),
                    Direction.MAILBOX);
            writeMessage(mailbox.store());
            appendRaw(mailbox.store(), "{\"format_version\":1,\"event\":\"claimed\","
                    + "\"message_id\":\"msg-0001\",\"at\":\"2026-12-11T09:00:00Z\",\"by\":\"epic-one\"}");

            var fold = mailbox.fold();

            assertAll("the foreign vocabulary",
                    () -> assertEquals(LogState.UNREADABLE, fold.state(), "a claimed line is no mailbox event"),
                    () -> assertEquals(2L, fold.failingLine(), "the foreign line is the second"),
                    () -> assertEquals(MessageState.UNKNOWN,
                            fold.message("msg-0001").orElseThrow().state(), "the message folds to unknown"));
        }

        @Test
        @DisplayName("a foreign message keeps its unknown state and refuses later events")
        void foreignVocabularyKeepsUnknown() {
            var created = append("A message");
            appendRaw("{\"format_version\":1,\"event\":\"consumed\",\"message_id\":\"" + created.messageId()
                    + "\",\"at\":\"2026-12-11T09:00:00Z\",\"by\":\"plan-one\"}");
            appendRaw("{\"format_version\":1,\"event\":\"claimed\",\"message_id\":\"" + created.messageId()
                    + "\",\"at\":\"2026-12-11T09:00:00Z\",\"by\":\"epic-one\"}");

            var fold = log.fold();
            var processed = MessageEvent.builder().formatVersion(1).event(Event.PROCESSED)
                    .messageId(created.messageId()).at(AT).by("epic-one").build();

            assertAll("the unknown state",
                    () -> assertEquals(MessageState.UNKNOWN,
                            fold.message(created.messageId()).orElseThrow().state(),
                            "a later event keeps the message unknown"),
                    () -> assertThrows(IllegalStateException.class, () -> transition(processed),
                            "a transition for the unknown message is refused"));
        }
    }

    @Nested
    @DisplayName("Repeated message ids")
    class RepeatedMessageIds {

        @Test
        @DisplayName("a second message event of a known id makes the log unreadable with the failing line")
        void duplicateMessageIdMakesLogUnreadable() {
            var first = append(generatedSummary());
            appendRawEvent(MessageEvent.builder().formatVersion(1).event(Event.MESSAGE).messageId(first.messageId())
                    .at(AT).sender(PLAN).kind(Kind.ADVISORY).summary(generatedSummary()).build());

            var fold = log.fold();

            assertAll("the duplicate message id",
                    () -> assertEquals(LogState.UNREADABLE, fold.state(), "the log reports itself unreadable"),
                    () -> assertEquals(2L, fold.failingLine(), "the failing line is the duplicate"),
                    () -> assertEquals(1, fold.messages().size(), "the two events fold to one message id"),
                    () -> assertEquals(MessageState.UNKNOWN,
                            fold.message(first.messageId()).orElseThrow().state(),
                            "the duplicated message folds to unknown"));
        }

        @Test
        @DisplayName("distinct message ids stay readable")
        void distinctMessageIdsStayReadable() {
            var first = append(generatedSummary());
            var second = append(generatedSummary());

            var fold = log.fold();

            assertAll("the distinct message ids",
                    () -> assertEquals(LogState.MESSAGES, fold.state(), "the log stays readable"),
                    () -> assertNull(fold.failingLine(), "no failing line is reported"),
                    () -> assertEquals(2, fold.messages().size(), "two messages are folded"),
                    () -> assertEquals(MessageState.PENDING,
                            fold.message(first.messageId()).orElseThrow().state(), "the first stays pending"),
                    () -> assertEquals(MessageState.PENDING,
                            fold.message(second.messageId()).orElseThrow().state(), "the second stays pending"));
        }

        @Test
        @DisplayName("a processed event after a duplicate closes neither message")
        void processedAfterDuplicateClosesNeither() {
            var first = append(generatedSummary());
            appendRawEvent(MessageEvent.builder().formatVersion(1).event(Event.MESSAGE).messageId(first.messageId())
                    .at(AT).sender(PLAN).kind(Kind.ADVISORY).summary(generatedSummary()).build());
            appendRawEvent(processed(first.messageId()));

            var fold = log.fold();

            assertAll("the processed event after the duplicate",
                    () -> assertEquals(LogState.UNREADABLE, fold.state(), "the log stays unreadable"),
                    () -> assertEquals(MessageState.UNKNOWN,
                            fold.message(first.messageId()).orElseThrow().state(),
                            "the processed event closes no duplicated message"),
                    () -> assertEquals(3, fold.message(first.messageId()).orElseThrow().events().size(),
                            "the processed event stays in the fold"));
        }

        @Test
        @DisplayName("the same message id in the inbox and a mailbox is not a duplicate")
        void sameIdAcrossLogsIsNotDuplicate() {
            append(generatedSummary());
            var mailbox = new MessageLog(new JsonlStoreFile(base.resolve("mailbox.jsonl"), epicLock),
                    Direction.MAILBOX);
            writeMessage(mailbox.store());

            var inboxFold = log.fold();
            var mailboxFold = mailbox.fold();

            assertAll("the two logs",
                    () -> assertEquals(LogState.MESSAGES, inboxFold.state(), "the inbox folds its own message"),
                    () -> assertEquals(LogState.MESSAGES, mailboxFold.state(), "the mailbox folds its own message"),
                    () -> assertEquals(MessageState.PENDING,
                            inboxFold.message("msg-0001").orElseThrow().state(), "the inbox message is pending"),
                    () -> assertEquals(MessageState.UNCONSUMED,
                            mailboxFold.message("msg-0001").orElseThrow().state(), "the mailbox message is unconsumed"));
        }
    }

    @Test
    @DisplayName("a second append never reuses an id, an unparseable line's id included")
    void idsAreNeverReused() {
        var first = append("The first message");
        var second = append("The second message");
        appendRaw("{\"format_version\":1,\"event\":\"claimed\",\"message_id\":\"msg-0007\",");
        var third = append("The third message");
        var restarted = new MessageLog(new JsonlStoreFile(file, epicLock), Direction.INBOX);
        var fourth = restart(restarted);

        assertAll("the identities",
                () -> assertEquals("msg-0001", first.messageId(), "the first message takes the first id"),
                () -> assertEquals("msg-0002", second.messageId(), "the second message takes the next id"),
                () -> assertEquals("msg-0008", third.messageId(), "the unparseable line's id counts"),
                () -> assertEquals("msg-0009", fourth.messageId(), "a restart continues above the highest id"));
    }

    private MessageEvent restart(MessageLog restarted) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(epicLock);
            return restarted.appendMessage(transaction, audit, AT, PLAN, Kind.ADVISORY, "The fourth", null, null);
        }
    }

    @Test
    @DisplayName("the next append repairs a torn tail and never reads it as a line")
    void repairsATornTail() {
        append("A message");
        appendRawWithoutNewline("{\"format_version\":1,\"event\":\"clai");
        var next = append("The next message");

        assertAll("the torn tail",
                () -> assertEquals("msg-0002", next.messageId(), "the torn tail holds no identity"),
                () -> assertEquals(LogState.MESSAGES, log.fold().state(), "the store is readable again"),
                () -> assertEquals(2, lineCount(), "the torn tail was cut off"));
    }

    @Nested
    @DisplayName("Refusals of a transition")
    class TransitionRefusals {

        @Test
        @DisplayName("a transition for an unknown message is refused and writes nothing")
        void unknown() {
            var event = processed("msg-0042");
            var before = lineCount();

            var refusal = assertThrows(IllegalArgumentException.class, () -> transition(event),
                    "an unknown message is refused");

            assertAll("the unknown message",
                    () -> assertTrue(refusal.getMessage().contains("msg-0042"), "the refusal names the message"),
                    () -> assertEquals(before, lineCount(), "nothing was written to the log"));
        }

        @Test
        @DisplayName("a transition for a terminal message is refused but its annotation is allowed")
        void terminal() {
            var created = append("A message");
            transition(processed(created.messageId()));
            var before = lineCount();

            var refusal = assertThrows(IllegalStateException.class, () -> transition(processed(created.messageId())),
                    "a second closing event is refused");

            assertAll("the terminal message",
                    () -> assertTrue(refusal.getMessage().contains("terminal"), "the refusal names the terminal fold"),
                    () -> assertEquals(before, lineCount(), "the refused event wrote no line"));
            transition(annotation(created.messageId()));
            assertEquals(MessageState.PROCESSED,
                    log.fold().message(created.messageId()).orElseThrow().state(),
                    "the annotation keeps the processed state");
        }

        @Test
        @DisplayName("a message event is refused as a transition")
        void messageIsNoTransition() {
            var created = append("A message");

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> transition(created), "a message event is no transition");

            assertTrue(refusal.getMessage().contains("allocates"), "the refusal names the allocation");
        }

        @Test
        @DisplayName("a consumed event is refused by the inbox vocabulary")
        void wrongVocabulary() {
            var created = append("A message");
            var consumed = MessageEvent.builder().formatVersion(1).event(Event.CONSUMED)
                    .messageId(created.messageId()).at(AT).by("plan-one").build();

            var refusal = assertThrows(IllegalArgumentException.class, () -> transition(consumed),
                    "the inbox refuses a consumed event");

            assertTrue(refusal.getMessage().contains("consumed"), "the refusal names the event");
        }
    }

    @Test
    @DisplayName("an append without the lock is refused and writes nothing")
    void appendRequiresTheLock() {
        try (LockTransaction transaction = locks.openTransaction()) {
            var before = lineCount();

            assertAll("the missing lock",
                    () -> assertThrows(InternalFaultException.class,
                            () -> log.appendMessage(transaction, audit, AT, PLAN, Kind.ADVISORY, "A message", null,
                                    null), "an append without the lock is refused"),
                    () -> assertEquals(before, lineCount(), "nothing was written to the log"));
        }
    }

    @Test
    @DisplayName("a pretty-printed payload is compacted to one JSONL line")
    void compactsThePayload() {
        MessageEvent event;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(epicLock);
            event = log.appendMessage(transaction, audit, AT, PLAN, Kind.ADVISORY, "A message",
                    null, "{\n  \"x\": 1\n}");
        }

        assertAll("the compacted payload",
                () -> assertEquals("{\"x\":1}", event.payload(), "the payload is written compactly"),
                () -> assertEquals(1, lineCount(), "the record stays one line"),
                () -> assertEquals(event, log.fold().message(event.messageId()).orElseThrow().events().getFirst(),
                        "the compact record reads back"));
    }

    @Test
    @DisplayName("a payload that is no single JSON object is refused")
    void refusesAForeignPayload() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(epicLock);
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> log.appendMessage(transaction, audit, AT, PLAN, Kind.ADVISORY, "A message", null,
                            "[\"not\",\"an\",\"object\"]"),
                    "the log refuses a payload that is no object");
            assertTrue(refusal.getMessage().contains("payload"), "the refusal names the payload");
        }
    }

    private void writeEmpty(Path target) {
        try {
            Files.createFile(target);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void writeMessage(Path target) {
        var message = MessageEvent.builder().formatVersion(1).event(Event.MESSAGE).messageId("msg-0001").at(AT)
                .sender(PLAN).kind(Kind.ADVISORY).summary("A mailbox message").build();
        try {
            Files.write(target, MessageEventCodec.write(message), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
            Files.write(target, "\n".getBytes(UTF_8), StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String generatedSummary() {
        return CoreGenerators.lowerCaseWords(4, 12).next();
    }

    private void appendRaw(String line) {
        appendRaw(file, line);
    }

    private void appendRawEvent(MessageEvent event) {
        appendRaw(new String(MessageEventCodec.write(event), UTF_8));
    }

    private static void appendRaw(Path target, String line) {
        try {
            Files.write(target, (line + "\n").getBytes(UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void appendRawWithoutNewline(String line) {
        try {
            Files.write(file, line.getBytes(UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private int lineCount() {
        try {
            if (Files.notExists(file)) {
                return 0;
            }
            return Files.readAllLines(file).size();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
