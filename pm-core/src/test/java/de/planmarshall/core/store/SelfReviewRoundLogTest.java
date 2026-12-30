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
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The log of a plan's self-review rounds (PM-WF-29, PM-IMPL-2, PM-IMPL-7): one line per round, appended through the
 * transaction of the plan and never changed, and the outcome the landing facts take from it. The file name and the
 * torn and refused JSONL lines are wire contracts.
 */
@EnableGeneratorController
@DisplayName("The log of the self-review rounds")
class SelfReviewRoundLogTest {

    // static: only the directory name; every expected path is derived from this same value.
    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
    // static: only passed to the transactions; no assertion reads the clock's instant back.
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()),
            ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope scope;
    private SelfReviewRoundLog log;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(scope.journalFile().getParent());
        log = new SelfReviewRoundLog(scope);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private void append(SelfReviewRoundRecord round) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            log.append(write, round);
            write.commit();
        }
    }

    private static byte[] line(SelfReviewRoundRecord round) {
        return (new String(SelfReviewRoundCodec.write(round), UTF_8) + "\n").getBytes(UTF_8);
    }

    private static SelfReviewRoundRecord notRun(SelfReviewRoundRecord round) {
        return round.toBuilder().outcome(Outcome.NOT_RUN).reason("not_submitted").verdict(null).findings(List.of())
                .build();
    }

    @Test
    @DisplayName("a second round is a second line, and the first stays byte for byte")
    void appendOnly() throws Exception {
        var first = CoreGenerators.selfReviewRounds().next();
        var second = CoreGenerators.selfReviewRounds().next();
        append(first);
        var before = Files.readAllBytes(log.store());

        append(second);

        var after = Files.readAllBytes(log.store());
        assertAll(
                () -> assertArrayEquals(before, Arrays.copyOf(after, before.length),
                        "the first line stays byte for byte"),
                () -> assertArrayEquals(line(second), Arrays.copyOfRange(after, before.length, after.length),
                        "the second line stands after it"),
                () -> assertEquals(List.of(first, second), log.read().rounds(), "both rounds are read in order"));
    }

    @Test
    @DisplayName("a round is written only when the caller commits its transaction")
    void writtenAtCommit() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            log.append(write, CoreGenerators.selfReviewRounds().next());

            assertFalse(Files.exists(log.store()), "no log exists before the commit");

            write.commit();
        }

        assertEquals(1, log.read().rounds().size(), "the commit writes one line");
    }

    @Test
    @DisplayName("the landing facts take the outcome of the last round, and none says not_run")
    void selfReview() {
        assertEquals(Outcome.NOT_RUN, log.read().selfReview(), "a plan without a round was not reviewed");

        var reviewed = CoreGenerators.selfReviewRounds().next();
        append(reviewed);
        assertEquals(Outcome.REVIEWED, log.read().selfReview(), "the last round reviewed the change");

        append(notRun(reviewed));
        assertEquals(Outcome.NOT_RUN, log.read().selfReview(), "the last round did not run");
    }

    @Test
    @DisplayName("a torn tail and a refused line stay apart from the rounds and never read as reviewed")
    void tornTailAndRefusedLine() throws Exception {
        var first = CoreGenerators.selfReviewRounds().next();
        Files.write(log.store(), line(first));
        Files.write(log.store(), "{\"format_version\":1,\"round\":2}\n".getBytes(UTF_8), StandardOpenOption.APPEND);
        assertEquals(Outcome.NOT_RUN, log.read().selfReview(), "a refused last line is no reviewed round");
        var size = Files.size(log.store());
        Files.write(log.store(), "{\"format_version\":1,".getBytes(UTF_8), StandardOpenOption.APPEND);

        var lines = log.read();

        assertAll(
                () -> assertEquals(List.of(first), lines.rounds(), "only the readable round is read"),
                () -> assertEquals(List.of(2L), lines.refused().stream().map(JsonlStoreFile.Refused::line).toList(),
                        "the second line is reported as refused"),
                () -> assertEquals(size, lines.tornTailOffset(), "the torn tail starts after line two"),
                () -> assertEquals(Outcome.NOT_RUN, lines.selfReview(), "a torn tail is no reviewed round"));
    }

    @Test
    @DisplayName("a transaction of another scope is refused")
    void otherScope() throws Exception {
        var other = JournalScope.plan(base, PROJECT, "other-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(other.journalFile().getParent());
        var round = CoreGenerators.selfReviewRounds().next();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(other.lockKey());
            var write = ScopeTransaction.open(transaction, other, audit, CLOCK);

            assertThrows(IllegalArgumentException.class, () -> log.append(write, round),
                    "a write of another scope is refused");
        }
        assertFalse(Files.exists(log.store()), "the refused write leaves no log");
    }

    @Test
    @DisplayName("only a plan has rounds, beside its other stores (the file name is the layout contract)")
    void location() {
        var workspace = JournalScope.workspace(base, PROJECT);

        assertAll(
                () -> assertEquals(scope.pathBase().resolve("self-review-rounds.jsonl"), log.store(),
                        "the log lies at the path base"),
                () -> assertEquals("self-review-rounds.jsonl", log.storePath(), "the store path is the file name"),
                () -> assertThrows(IllegalArgumentException.class, () -> new SelfReviewRoundLog(workspace),
                        "the workspace has no rounds"));
    }
}
