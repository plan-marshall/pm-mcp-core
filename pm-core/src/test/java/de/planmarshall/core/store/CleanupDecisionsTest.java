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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.Decision;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.Item;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The operator's decisions on a cleanup job (PM-ARCH-10; Timeouts &amp; Budgets § One Cleanup): delete with its
 * unchecked items, remind and ignore each append their events once; the first decision of a job wins and a later one
 * returns it unchanged; a kept item is excluded from a later job's population input; a released item is due again and
 * appears in it; a decision on an unknown job is refused.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Cleanup decisions")
class CleanupDecisionsTest {

    @TempDir
    Path base;

    private SerializingLockManager locks;
    private Capture<AuditEvent> auditEvents;
    private AuditSink auditSink;
    private CleanupJournal journal;
    private CleanupDecisions decisions;
    private Instant now;
    private String title;
    private String outcome;
    private int durationDays;
    private CleanupEvent.DurationSource durationSource;
    private String deviceId;

    @BeforeEach
    void create() {
        locks = new SerializingLockManager();
        auditEvents = newCapture(CaptureType.ALL);
        auditSink = AuditSinkDoubles.capturing(auditEvents);
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        title = "title-" + CoreGenerators.lowerCaseWords(3, 8).next();
        outcome = "outcome-" + CoreGenerators.lowerCaseWords(3, 8).next();
        durationDays = Generators.integers(7, 365).next();
        durationSource = Generators.enumValues(CleanupEvent.DurationSource.class).next();
        deviceId = "dev-" + "%012x".formatted(Generators.longs(0L, 0xFFFF_FFFF_FFFFL).next());
        var clock = Clock.fixed(now, ZoneOffset.UTC);
        journal = new CleanupJournal(base, clock);
        decisions = new CleanupDecisions(journal, clock);
    }

    private static String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private ItemRef itemRef() {
        return new ItemRef(Kind.PLAN, planId(), "project-" + CoreGenerators.lowerCaseWords(3, 8).next());
    }

    private Item item(ItemRef ref) {
        return Item.builder().ref(ref).title(title).outcome(outcome)
                .endedAt(now.minusSeconds(3600)).sizeBytes(Generators.longs(0, 1_000_000).next())
                .durationDays(durationDays).durationSource(durationSource).build();
    }

    private CleanupEvent openJob(Item... items) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.openJob(transaction, auditSink, List.of(items));
        }
    }

    private int lineCount() throws Exception {
        return Files.readAllLines(journal.file(), UTF_8).size();
    }

    private void appendRaw(CleanupEvent event) throws Exception {
        Files.writeString(journal.file(), new String(CleanupEventCodec.write(event), UTF_8) + "\n", UTF_8,
                StandardOpenOption.APPEND);
    }

    @Nested
    @DisplayName("The three acts")
    class Acts {

        @Test
        @DisplayName("delete appends one decided event and one kept event per unchecked item")
        void deleteAppendsOnce() throws Exception {
            var first = itemRef();
            var second = itemRef();
            var third = itemRef();
            var jobEvent = openJob(item(first), item(second), item(third));
            var before = lineCount();

            CleanupDecisions.Decided result;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                result = decisions.delete(transaction, auditSink, jobEvent.jobId(),
                        List.of(third), Channel.WEB, deviceId);
            }

            var fold = journal.fold();
            var job = fold.job(jobEvent.jobId()).orElseThrow();
            assertAll("the delete decision",
                    () -> assertEquals(Decision.DELETE, result.decision(), "the decision is delete"),
                    () -> assertEquals(2, lineCount() - before, "one decided event and one kept event"),
                    () -> assertEquals(Decision.DELETE, job.decision(), "the job carries the delete decision"),
                    () -> assertEquals(List.of(third), job.unchecked(), "the unchecked item is kept for good"),
                    () -> assertTrue(fold.isKept(third), "the unchecked item is in the kept list"));
        }

        @Test
        @DisplayName("remind appends one decided event with the reminder and no kept event")
        void remindAppendsOnce() throws Exception {
            var jobEvent = openJob(item(itemRef()));
            var remindAt = now.plusSeconds(Generators.longs(1, 86_400).next());
            var before = lineCount();

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.remind(transaction, auditSink, jobEvent.jobId(), remindAt, Channel.CLI, null);
            }

            var job = journal.fold().job(jobEvent.jobId()).orElseThrow();
            assertAll("the remind decision",
                    () -> assertEquals(1, lineCount() - before, "a remind appends one event"),
                    () -> assertEquals(Decision.REMIND, job.decision(), "the job carries the remind decision"),
                    () -> assertEquals(remindAt, job.remindAt(), "the reminder instant is recorded"),
                    () -> assertTrue(journal.fold().kept().isEmpty(), "a remind keeps no item"));
        }

        @Test
        @DisplayName("ignore appends one decided event and one kept event per item of the job")
        void ignoreAppendsOnce() throws Exception {
            var first = itemRef();
            var second = itemRef();
            var jobEvent = openJob(item(first), item(second));
            var before = lineCount();

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, jobEvent.jobId(), Channel.CLI, null);
            }

            var fold = journal.fold();
            var job = fold.job(jobEvent.jobId()).orElseThrow();
            assertAll("the ignore decision",
                    () -> assertEquals(3, lineCount() - before, "an ignore appends a decided and two kept events"),
                    () -> assertEquals(Decision.IGNORE, job.decision(), "the job carries the ignore decision"),
                    () -> assertEquals(List.of(first, second), fold.kept(), "every item is in the kept list"));
        }
    }

    @Nested
    @DisplayName("The first decision")
    class FirstDecision {

        @Test
        @DisplayName("a second decision returns the first and appends nothing")
        void secondDecisionReturnsFirst() throws Exception {
            var firstRef = itemRef();
            var jobEvent = openJob(item(firstRef));
            CleanupDecisions.Decided first;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                first = decisions.ignore(transaction, auditSink, jobEvent.jobId(), Channel.CLI, null);
            }
            var afterFirst = lineCount();
            var foldAfterFirst = journal.fold();

            CleanupDecisions.Decided second;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                second = decisions.delete(transaction, auditSink, jobEvent.jobId(), List.of(), Channel.CLI, null);
            }

            assertAll("the second decision",
                    () -> assertEquals(first, second, "the second decision returns the first unchanged"),
                    () -> assertEquals(Decision.IGNORE, second.decision(), "the first decision is the one taken"),
                    () -> assertEquals(afterFirst, lineCount(), "the second decision appends nothing"),
                    () -> assertEquals(foldAfterFirst, journal.fold(), "the journal fold is unchanged"));
        }

        @Test
        @DisplayName("a retry restores the kept events a stopped decision write left missing")
        void retryRestoresMissingKeptEvents() throws Exception {
            var firstRef = itemRef();
            var jobEvent = openJob(item(firstRef));
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(jobEvent.jobId()).at(now).decision(Decision.IGNORE).channel(Channel.CLI).deviceId(null)
                    .build());
            var before = lineCount();

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, jobEvent.jobId(), Channel.CLI, null);
            }

            var fold = journal.fold();
            assertAll("the restored kept event",
                    () -> assertEquals(Decision.IGNORE, fold.job(jobEvent.jobId()).orElseThrow().decision(),
                            "the first decision is still the one taken"),
                    () -> assertEquals(before + 1, lineCount(), "the retry appends the missing kept event"),
                    () -> assertTrue(fold.isKept(firstRef), "the item kept by the first decision is restored"));
        }

        @Test
        @DisplayName("a whole-list write releases a decision-kept item whose kept event is still missing")
        void wholeListWriteReleasesPendingKeptItem() throws Exception {
            var ref = itemRef();
            var jobEvent = openJob(item(ref));
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(jobEvent.jobId()).at(now).decision(Decision.IGNORE).channel(Channel.CLI).deviceId(null)
                    .build());

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                var released = decisions.writeKept(transaction, auditSink, List.of(), Channel.CLI, null);
                assertEquals(1, released.size(), "the whole-list write releases the pending item");
            }
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, jobEvent.jobId(), Channel.CLI, null);
            }

            var fold = journal.fold();
            assertAll("the released pending item",
                    () -> assertFalse(fold.isKept(ref), "the released item stays out of the kept list"),
                    () -> assertTrue(fold.wasReleasedAfterDecision(jobEvent.jobId(), ref),
                            "the release follows the first decision"));
        }

        @Test
        @DisplayName("a release before a later decision does not prevent restoring that decision's kept item")
        void releaseBeforeLaterDecisionDoesNotPreventRestore() throws Exception {
            var ref = itemRef();
            var firstJob = openJob(item(ref));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, firstJob.jobId(), Channel.CLI, null);
            }
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.writeKept(transaction, auditSink, List.of(), Channel.CLI, null);
            }
            var secondJob = openJob(item(ref));
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(secondJob.jobId()).at(now).decision(Decision.IGNORE).channel(Channel.CLI).deviceId(null)
                    .build());

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, secondJob.jobId(), Channel.CLI, null);
            }

            assertTrue(journal.fold().isKept(ref), "the later decision keeps the released item");
        }

        @Test
        @DisplayName("population input excludes pending decision-kept items until a release follows the decision")
        void pendingDecisionKeepsExcludedFromPopulation() throws Exception {
            var ignoredRef = itemRef();
            var ignoreJob = openJob(item(ignoredRef));
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(ignoreJob.jobId()).at(now).decision(Decision.IGNORE).channel(Channel.CLI).deviceId(null)
                    .build());
            var deleteRef = itemRef();
            var deleteJob = openJob(item(deleteRef));
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(deleteJob.jobId()).at(now).decision(Decision.DELETE).unchecked(List.of(deleteRef))
                    .channel(Channel.CLI).deviceId(null).build());

            assertTrue(journal.fold().populationInput(List.of(ignoredRef, deleteRef)).isEmpty(),
                    "pending decision keeps are excluded from population input");
        }

        @Test
        @DisplayName("a retry restores a missing kept event of a delete and keeps a release in effect")
        void retryRestoresDeleteKeptAndHonoursRelease() throws Exception {
            var deleteKept = itemRef();
            var deleteJob = openJob(item(deleteKept));
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(deleteJob.jobId()).at(now).decision(Decision.DELETE).unchecked(List.of(deleteKept))
                    .channel(Channel.CLI).deviceId(null).build());
            var releasedRef = itemRef();
            var releasedJob = openJob(item(releasedRef));
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(releasedJob.jobId()).at(now).decision(Decision.IGNORE).channel(Channel.CLI).deviceId(null)
                    .build());
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.KEPT)
                    .jobId(releasedJob.jobId()).at(now).ref(releasedRef).channel(Channel.CLI).build());
            appendRaw(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.RELEASED)
                    .jobId(releasedJob.jobId()).at(now).ref(releasedRef).channel(Channel.CLI).build());
            var before = lineCount();

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.delete(transaction, auditSink, deleteJob.jobId(), List.of(deleteKept), Channel.CLI, null);
            }
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, releasedJob.jobId(), Channel.CLI, null);
            }

            var fold = journal.fold();
            assertAll("the delete recovery and the release",
                    () -> assertEquals(before + 1, lineCount(), "only the delete kept event is restored"),
                    () -> assertTrue(fold.isKept(deleteKept), "the delete's unchecked item is restored as kept"),
                    () -> assertFalse(fold.isKept(releasedRef), "the explicitly released item stays released"),
                    () -> assertTrue(fold.wasReleased(releasedRef), "the release event remains in the fold"));
        }
    }

    @Nested
    @DisplayName("The kept list")
    class KeptList {

        @Test
        @DisplayName("a kept item is excluded from a later job's population input")
        void keptItemExcludedFromPopulation() {
            var keptRef = itemRef();
            var dueRef = itemRef();
            var jobEvent = openJob(item(keptRef));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, jobEvent.jobId(), Channel.CLI, null);
            }

            var fold = journal.fold();

            assertAll("the population input",
                    () -> assertEquals(List.of(dueRef), fold.populationInput(List.of(keptRef, dueRef)),
                            "only the unkept due item is in the population input"),
                    () -> assertFalse(fold.populationInput(List.of(keptRef)).contains(keptRef),
                            "the kept item is excluded"));
        }

        @Test
        @DisplayName("a released item leaves the kept list and appears in the population input again")
        void releasedItemAppearsAgain() throws Exception {
            var keptRef = itemRef();
            var jobEvent = openJob(item(keptRef));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                decisions.ignore(transaction, auditSink, jobEvent.jobId(), Channel.CLI, null);
            }
            var before = lineCount();

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                var released = decisions.writeKept(transaction, auditSink, List.of(), Channel.CLI, null);
                assertEquals(1, released.size(), "one released event is appended");
            }

            var fold = journal.fold();
            assertAll("the released item",
                    () -> assertEquals(before + 1, lineCount(), "the write appends one event"),
                    () -> assertTrue(fold.kept().isEmpty(), "the kept list is now empty"),
                    () -> assertEquals(List.of(keptRef), fold.populationInput(List.of(keptRef)),
                            "the released item is due again at the next check"));
        }

        @Test
        @DisplayName("writing the kept list whole adds an item left out before")
        void writeKeptAddsAnItem() {
            var keptRef = itemRef();
            openJob(item(keptRef));

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                var events = decisions.writeKept(transaction, auditSink, List.of(keptRef), Channel.CLI, null);
                assertEquals(1, events.size(), "one kept event is appended");
            }

            assertTrue(journal.fold().isKept(keptRef), "the written item is kept");
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("a decision on an unknown job is refused")
        void unknownJobIsRefused() {
            var unknown = CleanupJobId.of(99);

            assertAll("the unknown job",
                    () -> assertThrows(IllegalArgumentException.class, () -> {
                        try (var transaction = locks.openTransaction()) {
                            transaction.acquire(journal.lockKey());
                            decisions.delete(transaction, auditSink, unknown, List.of(), Channel.CLI, null);
                        }
                    }, "a delete on an unknown job is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> {
                        try (var transaction = locks.openTransaction()) {
                            transaction.acquire(journal.lockKey());
                            decisions.remind(transaction, auditSink, unknown, now, Channel.CLI, null);
                        }
                    }, "a remind on an unknown job is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> {
                        try (var transaction = locks.openTransaction()) {
                            transaction.acquire(journal.lockKey());
                            decisions.ignore(transaction, auditSink, unknown, Channel.CLI, null);
                        }
                    }, "an ignore on an unknown job is refused"));
        }

        @Test
        @DisplayName("a delete refuses an unchecked item of another job and appends nothing")
        void foreignUncheckedItemIsRefused() throws Exception {
            var jobEvent = openJob(item(itemRef()));
            var foreign = itemRef();
            var before = lineCount();

            assertThrows(IllegalArgumentException.class, () -> {
                try (var transaction = locks.openTransaction()) {
                    transaction.acquire(journal.lockKey());
                    decisions.delete(transaction, auditSink, jobEvent.jobId(), List.of(foreign), Channel.CLI, null);
                }
            }, "the foreign unchecked item is refused");
            assertAll("the refused delete",
                    () -> assertEquals(before, lineCount(), "the refused delete appends no event"),
                    () -> assertTrue(journal.fold().kept().isEmpty(), "the refused delete keeps nothing"));
        }
    }
}
