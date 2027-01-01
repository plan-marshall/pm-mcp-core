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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.findings.ReviewParticipationCodec;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ReviewParticipationLog.Lines;
import de.planmarshall.core.store.ReviewParticipationLog.ReadState;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The review participation of a plan (PM-WF-13, PM-IMPL-2): a versioned log whose current record of a key is the last
 * readable line. The file name, the read states and the torn and refused JSONL lines are wire contracts.
 */
@EnableGeneratorController
@DisplayName("The log of the review participation")
class ReviewParticipationLogTest {

    // static: only the directory name; every expected path is derived from this same value.
    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
    // static: only passed to the transactions; no assertion reads the clock's instant back.
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()),
            ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope scope;
    private ReviewParticipationLog log;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(scope.journalFile().getParent());
        log = new ReviewParticipationLog(scope);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private void append(ReviewParticipationRecord participation) {
        write(write -> log.append(write, participation));
    }

    private void write(Consumer<ScopeTransaction> lines) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            lines.accept(write);
            write.commit();
        }
    }

    private static ReviewParticipationRecord of(int prNumber, int round, String bot, State state) {
        return CoreGenerators.reviewParticipationRecords().next().toBuilder().prNumber(prNumber).round(round)
                .botKind(bot).state(state).build();
    }

    @Test
    @DisplayName("the current record of a key is its last line, and a changed key is another record")
    void currentRecords() {
        var number = Generators.integers(1, 999).next();
        var round = Generators.integers(1, 9).next();
        var bot = "a" + CoreGenerators.lowerCaseWords(3, 12).next();
        var asked = of(number, round, bot, State.IN_PROGRESS);
        var done = of(number, round, bot, State.PARTICIPATED);
        var others = List.of(of(number, round, "b" + bot, State.ABSENT), of(number, round + 1, bot, State.REFUSED),
                of(number + 1, round, bot, State.PARTICIPATED_BUT_EMPTY));
        append(asked);
        others.forEach(this::append);
        append(done);

        var lines = log.read();

        assertAll(() -> assertEquals(5, lines.entries().size(), "every change is a line of its own"),
                () -> assertEquals(List.of(done, others.get(0), others.get(1), others.get(2)), lines.current(),
                        "the pull request, the round and the bot are the key"),
                () -> assertEquals(ReadState.PRESENT_COMPLETE, lines.state(), "every line of it was read"),
                () -> assertTrue(lines.complete(), "a complete log is complete"));
    }

    @Test
    @DisplayName("one transaction adds what one observation says of several reviewers, in their order")
    void severalReviewers() {
        var number = Generators.integers(1, 999).next();
        var round = Generators.integers(1, 9).next();
        var bot = "a" + CoreGenerators.lowerCaseWords(3, 12).next();
        var observed = List.of(of(number, round, bot, State.PARTICIPATED),
                of(number, round, "b" + bot, State.ABSENT));

        write(write -> log.appendAll(write, observed));

        assertEquals(observed, log.read().current(), "each reviewer has its line");
        List<ReviewParticipationRecord> none = List.of();
        assertThrows(IllegalArgumentException.class, () -> write(write -> log.appendAll(write, none)),
                "an append without a line is refused");
    }

    @Test
    @DisplayName("a second line leaves the first byte for byte")
    void appendOnly() throws Exception {
        append(CoreGenerators.reviewParticipationRecords().next());
        var before = Files.readAllBytes(log.store());
        var second = CoreGenerators.reviewParticipationRecords().next();

        append(second);

        var after = Files.readAllBytes(log.store());
        assertAll(() -> assertArrayEquals(before, Arrays.copyOf(after, before.length), "the first line stays the same"),
                () -> assertEquals(new String(ReviewParticipationCodec.write(second), UTF_8) + "\n",
                        new String(after, before.length, after.length - before.length, UTF_8),
                        "the second line stands after it"));
    }

    @Test
    @DisplayName("a refused line and a torn tail leave the readable record current and the log read in part")
    void unreadableLines() throws Exception {
        var first = CoreGenerators.reviewParticipationRecords().next();
        append(first);
        Files.write(log.store(), "{\"format_version\":1,\"pr_number\":0}\n".getBytes(UTF_8),
                StandardOpenOption.APPEND);
        var refused = log.read();
        Files.write(log.store(), "{\"format_version\":1,".getBytes(UTF_8), StandardOpenOption.APPEND);
        var torn = log.read();

        assertAll(() -> assertEquals(List.of(first), refused.current(), "the readable line stays the current one"),
                () -> assertEquals(ReadState.PRESENT_PARTIAL, refused.state(), "a refused line is a part read"),
                () -> assertFalse(refused.complete(), "a refused line can be a later record"),
                () -> assertEquals(List.of(first), torn.current(), "a torn tail is no record"),
                () -> assertEquals(ReadState.PRESENT_PARTIAL, torn.state(), "a torn tail is a part read"),
                () -> assertFalse(torn.complete(), "a torn tail can be a later record"),
                () -> assertFalse(new Lines(List.of(), 0L, ReadState.PRESENT_PARTIAL).complete(),
                        "a torn tail alone is unread as well"));
    }

    @Test
    @DisplayName("a torn tail alone makes the log incomplete, and the log says where it begins")
    void tornTail() throws Exception {
        var first = CoreGenerators.reviewParticipationRecords().next();
        append(first);
        var end = Files.size(log.store());
        Files.write(log.store(), "{\"format_version\":1,".getBytes(UTF_8), StandardOpenOption.APPEND);

        var torn = log.read();

        assertAll(() -> assertEquals(List.of(first), torn.current(), "the line before it is read"),
                () -> assertEquals(end, torn.tornTailOffset(), "the tail begins behind the last line"),
                () -> assertEquals(ReadState.PRESENT_PARTIAL, torn.state(), "the log is read in part"),
                () -> assertFalse(torn.complete(), "the tail can be a later record"));
    }

    @Test
    @DisplayName("a plan without a log has no participation, which is not the same as an empty log")
    void withoutLog() throws Exception {
        var absent = log.read();
        Files.write(log.store(), new byte[0]);

        var empty = log.read();

        assertAll(() -> assertEquals(new Lines(List.of(), null, ReadState.ABSENT), absent,
                        "there is no file to read"),
                () -> assertEquals(ReadState.ABSENT, absent.state(), "an absent log says so"),
                () -> assertFalse(absent.complete(), "nothing read is not a complete answer"),
                () -> assertEquals(new Lines(List.of(), null, ReadState.EMPTY), empty,
                        "an empty file is a log with no line"),
                () -> assertEquals(ReadState.EMPTY, empty.state(), "an empty log is told apart"),
                () -> assertTrue(empty.complete(), "an empty log was read whole"),
                () -> assertEquals(List.of(), empty.current(), "and it holds no record"));
    }

    @Test
    @DisplayName("a transaction of another scope is refused, and only a plan has the log beside its other stores")
    void scopes() throws Exception {
        var other = JournalScope.plan(base, PROJECT, "other-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(other.journalFile().getParent());
        var participation = CoreGenerators.reviewParticipationRecords().next();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(other.lockKey());
            var write = ScopeTransaction.open(transaction, other, audit, CLOCK);

            assertThrows(IllegalArgumentException.class, () -> log.append(write, participation),
                    "a write of another scope is refused");
        }
        var workspace = JournalScope.workspace(base, PROJECT);
        assertAll(() -> assertFalse(Files.exists(log.store()), "the refused write leaves no log"),
                () -> assertEquals(scope.pathBase().resolve("review-participation.jsonl"), log.store(),
                        "the log lies at the path base"),
                () -> assertThrows(IllegalArgumentException.class, () -> new ReviewParticipationLog(workspace),
                        "the workspace has no participation"));
    }
}
