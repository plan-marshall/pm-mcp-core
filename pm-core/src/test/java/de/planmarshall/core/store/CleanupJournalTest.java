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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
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
 * The cleanup journal (PM-ARCH-10, Store Schemas § Cleanup Journal): the fold of its events, its state and summary
 * counts, the id allocated above the highest id of the journal, one append path that repairs a torn tail, the ids two
 * concurrent appends allocate, and the leaf lock.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Cleanup journal")
class CleanupJournalTest {

    @TempDir
    Path base;

    private SerializingLockManager locks;
    private Capture<AuditEvent> auditEvents;
    private AuditSink auditSink;
    private CleanupJournal journal;
    private Instant now;
    private String title;
    private String outcome;
    private int durationDays;

    @BeforeEach
    void createJournal() {
        locks = new SerializingLockManager();
        auditEvents = newCapture(CaptureType.ALL);
        auditSink = AuditSinkDoubles.capturing(auditEvents);
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        title = "title-" + CoreGenerators.lowerCaseWords(3, 8).next();
        outcome = "outcome-" + CoreGenerators.lowerCaseWords(3, 8).next();
        durationDays = Generators.integers(7, 365).next();
        journal = new CleanupJournal(base, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private ItemRef ref(String id) {
        return new ItemRef(Kind.PLAN, id, "project-" + CoreGenerators.lowerCaseWords(3, 8).next());
    }

    private Item item(String id) {
        return Item.builder().ref(ref(id)).title(title).outcome(outcome)
                .endedAt(now.minusSeconds(3600)).sizeBytes(Generators.longs(0, 1_000_000).next())
                .durationDays(durationDays).durationSource(CleanupEvent.DurationSource.MACHINE).build();
    }

    private CleanupEvent openJob(Item... items) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.openJob(transaction, auditSink, List.of(items));
        }
    }

    private CleanupEvent append(CleanupEvent event) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.append(transaction, auditSink, event);
        }
    }

    @Nested
    @DisplayName("Fold")
    class Fold {

        @Test
        @DisplayName("an opened job is open with its items, counts per kind and its total size")
        void jobCountsAndSize() {
            var first = item(planId());
            var second = item(planId());
            var reportSize = Generators.longs(0, 1_000_000).next();
            var report = Item.builder()
                    .ref(new ItemRef(Kind.REPORT, "rep-" + CoreGenerators.lowerCaseWords(3, 8).next(), null))
                    .title(null).outcome(null).endedAt(now.minusSeconds(60)).sizeBytes(reportSize)
                    .durationDays(Generators.integers(7, 365).next())
                    .durationSource(CleanupEvent.DurationSource.PROJECT).build();
            var jobEvent = openJob(first, second, report);

            var job = journal.fold().job(jobEvent.jobId()).orElseThrow();

            assertAll("the folded job",
                    () -> assertEquals(CleanupJournal.JobState.OPEN, job.state(), "an opened job is open"),
                    () -> assertEquals(2, job.count(Kind.PLAN), "two plan items are counted"),
                    () -> assertEquals(1, job.count(Kind.REPORT), "one report item is counted"),
                    () -> assertEquals(List.of(Kind.PLAN, Kind.REPORT), List.copyOf(job.counts().keySet()),
                            "the counts follow the kind declaration order"),
                    () -> assertEquals(first.sizeBytes() + second.sizeBytes() + reportSize, job.sizeBytes(),
                            "the job frees the sum of its item sizes"));
        }

        @Test
        @DisplayName("the fold after a reload equals the fold before")
        void foldSurvivesAReload() {
            var jobEvent = openJob(item(planId()));
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(jobEvent.jobId()).at(now).decision(Decision.DELETE).unchecked(List.of()).channel(Channel.CLI)
                    .deviceId(null).build());
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DELETED)
                    .jobId(jobEvent.jobId()).at(now).ref(jobEvent.items().getFirst().ref()).build());
            var before = journal.fold();

            var after = new CleanupJournal(base, Clock.fixed(now, ZoneOffset.UTC)).fold();

            assertEquals(before, after, "the fold after a reload equals the fold before");
        }

        @Test
        @DisplayName("a delete decision moves a job to deleting and its last item outcome to done")
        void deleteDecisionMovesTheState() {
            var jobEvent = openJob(item(planId()));
            var ref = jobEvent.items().getFirst().ref();
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(jobEvent.jobId()).at(now).decision(Decision.DELETE).unchecked(List.of()).channel(Channel.CLI)
                    .deviceId(null).build());
            var deleting = journal.fold().job(jobEvent.jobId()).orElseThrow();
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DELETED)
                    .jobId(jobEvent.jobId()).at(now).ref(ref).build());
            var done = journal.fold().job(jobEvent.jobId()).orElseThrow();

            assertAll("the delete state",
                    () -> assertEquals(CleanupJournal.JobState.DELETING, deleting.state(),
                            "a delete decision starts deleting"),
                    () -> assertEquals(CleanupJournal.JobState.DONE, done.state(),
                            "the job is done once every item has an outcome"));
        }

        @Test
        @DisplayName("a remind decision postpones the job and an ignore decision finishes it")
        void remindAndIgnoreStates() {
            var reminded = openJob(item(planId()));
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(reminded.jobId()).at(now).decision(Decision.REMIND)
                    .remindAt(now.plusSeconds(Generators.longs(1, 86_400).next()))
                    .channel(Channel.CLI).deviceId(null).build());
            var ignored = openJob(item(planId()));
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                    .jobId(ignored.jobId()).at(now).decision(Decision.IGNORE).channel(Channel.CLI).deviceId(null)
                    .build());

            assertAll("the remind and ignore states",
                    () -> assertEquals(CleanupJournal.JobState.POSTPONED,
                            journal.fold().job(reminded.jobId()).orElseThrow().state(),
                            "a remind decision postpones the job"),
                    () -> assertEquals(CleanupJournal.JobState.DONE,
                            journal.fold().job(ignored.jobId()).orElseThrow().state(),
                            "an ignore decision finishes the job"));
        }

        @Test
        @DisplayName("events of a job without a job event expose no job and no kept item")
        void orphanEventsDoNotExposeJob() {
            var ref = ref(planId());
            var jobId = CleanupJobId.of(Generators.longs(1, 9_999).next());
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DELETED)
                    .jobId(jobId).at(now).ref(ref).build());
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.KEPT)
                    .jobId(jobId).at(now).ref(ref).channel(Channel.CLI).build());

            var fold = journal.fold();

            assertAll("the unopened job",
                    () -> assertTrue(fold.job(jobId).isEmpty(), "an unopened job is not exposed"),
                    () -> assertTrue(fold.kept().isEmpty(), "its kept event is ignored"));
        }

        @Test
        @DisplayName("kept items are in the kept list and a released item is gone from it")
        void keptAndReleased() {
            var jobEvent = openJob(item(planId()), item(planId()));
            var first = jobEvent.items().get(0).ref();
            var second = jobEvent.items().get(1).ref();
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.KEPT)
                    .jobId(jobEvent.jobId()).at(now).ref(first).channel(Channel.CLI).build());
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.KEPT)
                    .jobId(jobEvent.jobId()).at(now).ref(second).channel(Channel.CLI).build());
            var kept = journal.fold().kept();
            append(CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.RELEASED)
                    .jobId(jobEvent.jobId()).at(now).ref(first).channel(Channel.CLI).build());
            var released = journal.fold();

            assertAll("the kept list",
                    () -> assertEquals(List.of(first, second), kept, "both kept items are listed"),
                    () -> assertEquals(List.of(second), released.kept(), "a released item leaves the kept list"),
                    () -> assertTrue(released.isKept(second), "the remaining item stays kept"),
                    () -> assertTrue(released.wasReleased(first), "the released item records its release"),
                    () -> assertEquals(List.of(first), released.populationInput(List.of(first, second)),
                            "a kept item is excluded from the population input"));
        }
    }

    @Nested
    @DisplayName("Append")
    class Append {

        @Test
        @DisplayName("two concurrent appends allocate two distinct job ids")
        void concurrentAppendsAllocateTwoIds() throws Exception {
            var ready = new CountDownLatch(1);
            var executor = Executors.newFixedThreadPool(2);
            try {
                var firstItem = item(planId());
                var secondItem = item(planId());
                var futures = List.of(
                        executor.submit(() -> {
                            ready.await();
                            return openJob(firstItem).jobId();
                        }),
                        executor.submit(() -> {
                            ready.await();
                            return openJob(secondItem).jobId();
                        }));
                ready.countDown();
                var first = futures.get(0).get();
                var second = futures.get(1).get();

                assertNotEquals(first, second, "two concurrent appends allocate two ids");
                assertAll("the two ids",
                        () -> assertEquals(2, journal.fold().jobs().stream()
                                        .filter(job -> job.jobId().equals(first) || job.jobId().equals(second)).count(),
                                "both jobs are in the fold"));
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        @DisplayName("the next job id follows the highest id the journal holds")
        void nextIdFollowsTheHighest() {
            var first = openJob(item(planId()));
            var second = openJob(item(planId()));

            assertAll("the allocated ids",
                    () -> assertEquals(CleanupJobId.of(1), first.jobId(), "the first job gets the first id"),
                    () -> assertEquals(CleanupJobId.of(2), second.jobId(),
                            "the next job id follows the highest id"));
        }

        @Test
        @DisplayName("a torn tail is repaired by the next append and recorded in the audit sink")
        void tornTailRepairedByNextAppend() throws Exception {
            var first = openJob(item(planId()));
            Files.writeString(journal.file(), "{\"format_version\":1,\"event\":\"jo", UTF_8,
                    StandardOpenOption.APPEND);
            var second = openJob(item(planId()));

            var content = Files.readString(journal.file(), UTF_8);
            assertAll("the torn tail",
                    () -> assertEquals(2, journal.fold().jobs().size(), "both jobs are readable after the repair"),
                    () -> assertTrue(content.endsWith("\n"), "the repaired journal ends with a newline"),
                    () -> assertTrue(auditEvents.getValues().stream().anyMatch(event -> AuditEvent.JSONL_TAIL_REPAIRED
                            .equals(event.event())), "the repair is recorded in the audit sink"),
                    () -> assertNotEquals(first.jobId(), second.jobId(), "the next append allocates the next id"));
        }
    }
}
