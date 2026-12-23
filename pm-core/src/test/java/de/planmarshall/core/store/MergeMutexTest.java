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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.spi.WaitSlicePort;
import de.planmarshall.core.store.MergeMutex.AdmissionOutcome;
import de.planmarshall.core.store.MergeMutex.Fate;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The cross-plan merge mutex: FIFO admission, the idempotent waiter, the position kept on release, the dead holder
 * reclaimed, the interruption outcomes, the {@code merge_mutex} wait slice through the port and the strict codec.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("Merge mutex")
class MergeMutexTest {

    private static final Instant NOW = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final Duration LEASE = Duration.ofMinutes(Generators.integers(5, 60).next());
    private static final String REPO = "repo-" + identifier(3, 6) + "/" + identifier(2, 4);

    private static String identifier(int min, int max) {
        return Generators.letterStrings(min, max).next().toLowerCase(Locale.ROOT);
    }

    private static LeaseOwner owner(String planId) {
        return new LeaseOwner("project-" + identifier(3, 6), ScopeType.PLAN, planId,
                new HolderInstance(Generators.longs(1, 100_000).next(), NOW), null);
    }

    @TempDir
    Path base;

    private RecordingLockManager locks;

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(base.resolve("state"));
        locks = new RecordingLockManager();
    }

    private MergeMutex store(WaitSlicePort port) {
        return new MergeMutex(base, locks, port);
    }

    private static String sliceId(String repositoryKey, LeaseOwner owner, Instant enqueuedAt) {
        return "merge_mutex:" + repositoryKey + ":" + owner.projectId() + "/plan/" + owner.scopeId() + "@"
                + enqueuedAt.toEpochMilli();
    }

    @Test
    @DisplayName("two plans are admitted in FIFO order and the waiter keeps its position")
    void twoPlansAdmittedInFifoOrder() {
        var store = store(WaitSlicePort.noop());
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));

        var firstAdmission = store.request(REPO, first, NOW, LEASE);
        var waiting = store.request(REPO, second, NOW.plusSeconds(1), LEASE);
        var again = store.request(REPO, second, NOW.plusSeconds(2), LEASE);

        assertAll("FIFO admission order",
                () -> assertEquals(AdmissionOutcome.GRANTED, firstAdmission.outcome(), "the first plan is admitted"),
                () -> assertEquals(AdmissionOutcome.WAITING, waiting.outcome(), "the second plan waits behind it"),
                () -> assertEquals(2, waiting.queuePosition(), "the waiter stands second in the queue"),
                () -> assertEquals(2, again.queuePosition(), "a repeated request keeps its position"),
                () -> assertEquals(2, store.snapshot(REPO).waiting().size(),
                        "the repeated request is not queued twice"));

        store.releaseAndPop(REPO, first, NOW.plusSeconds(3));
        var secondAdmission = store.request(REPO, second, NOW.plusSeconds(4), LEASE);

        assertAll("the head waiter is admitted after the release",
                () -> assertEquals(AdmissionOutcome.GRANTED, secondAdmission.outcome(),
                        "the second plan takes the holder slot"),
                () -> assertEquals(second.projectId(), secondAdmission.holder().owner().projectId(),
                        "the holder is the second plan"));
    }

    @Test
    @DisplayName("releasing while an asynchronous wait is open keeps the FIFO position")
    void releaseKeepsPosition() {
        var store = store(WaitSlicePort.noop());
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));
        store.request(REPO, first, NOW, LEASE);
        store.request(REPO, second, NOW.plusSeconds(1), LEASE);

        var released = store.releaseKeepingPosition(REPO, first, NOW.plusSeconds(2));
        var requeued = store.request(REPO, first, NOW.plusSeconds(3), LEASE);

        assertAll("the released holder keeps its position",
                () -> assertTrue(released, "the holder slot is released"),
                () -> assertEquals(AdmissionOutcome.GRANTED, requeued.outcome(),
                        "the plan at the head is admitted again"),
                () -> assertEquals(1, requeued.queuePosition(), "the plan kept the first position"));
    }

    @Test
    @DisplayName("a released holder keeps its position while a ready sibling is admitted")
    void releasedHolderKeepsPositionWhileSiblingRuns() {
        var store = store(WaitSlicePort.noop());
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));
        store.request(REPO, first, NOW, LEASE);
        store.request(REPO, second, NOW.plusSeconds(1), LEASE);

        store.releaseKeepingPosition(REPO, first, NOW.plusSeconds(2));
        var sibling = store.request(REPO, second, NOW.plusSeconds(3), LEASE);

        assertAll("released holder",
                () -> assertEquals(AdmissionOutcome.GRANTED, sibling.outcome(),
                        "the ready sibling is admitted while the first plan waits"),
                () -> assertEquals(second.projectId(), sibling.holder().owner().projectId(),
                        "the sibling holds the slot"));
        store.releaseAndPop(REPO, second, NOW.plusSeconds(4));
        var returning = store.request(REPO, first, NOW.plusSeconds(5), LEASE);
        assertAll("returning holder",
                () -> assertEquals(AdmissionOutcome.GRANTED, returning.outcome(),
                        "the returning plan is admitted at its kept position"),
                () -> assertEquals(1, returning.queuePosition(),
                        "the position was preserved across the wait"));
    }

    @Test
    @DisplayName("a returning plan opens a fresh admission slice identity after its release")
    void returningPlanGetsFreshSliceIdentity() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));
        var firstId = sliceId(REPO, first, NOW);
        var secondId = sliceId(REPO, second, NOW.plusSeconds(1));
        var returnedId = sliceId(REPO, first, NOW.plusSeconds(5));
        port.open(eq(firstId), eq(WaitReason.MERGE_MUTEX), eq(NOW));
        expectLastCall();
        port.close(eq(firstId), eq(NOW));
        expectLastCall();
        port.open(eq(secondId), eq(WaitReason.MERGE_MUTEX), eq(NOW.plusSeconds(1)));
        expectLastCall();
        port.open(eq(secondId), eq(WaitReason.MERGE_MUTEX), eq(NOW.plusSeconds(1)));
        expectLastCall();
        port.close(eq(secondId), eq(NOW.plusSeconds(3)));
        expectLastCall();
        port.open(eq(returnedId), eq(WaitReason.MERGE_MUTEX), eq(NOW.plusSeconds(5)));
        expectLastCall();
        port.close(eq(returnedId), eq(NOW.plusSeconds(5)));
        expectLastCall();
        replay(port);
        var store = store(port);

        store.request(REPO, first, NOW, LEASE);
        store.request(REPO, second, NOW.plusSeconds(1), LEASE);
        store.releaseKeepingPosition(REPO, first, NOW.plusSeconds(2));
        store.request(REPO, second, NOW.plusSeconds(3), LEASE);
        store.releaseAndPop(REPO, second, NOW.plusSeconds(4));
        var returning = store.request(REPO, first, NOW.plusSeconds(5), LEASE);

        assertAll("fresh slice identity",
                () -> assertEquals(AdmissionOutcome.GRANTED, returning.outcome(),
                        "the returning plan is admitted at its kept position"),
                () -> assertEquals(1, returning.queuePosition(), "the FIFO position stays"));
        verify(port);
    }

    @Test
    @DisplayName("a non-cancelled interruption closes the active waiter slice and the retry opens a new one")
    void interruptionOfWaiterClosesSlice() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));
        var firstId = sliceId(REPO, first, NOW);
        var secondId = sliceId(REPO, second, NOW.plusSeconds(1));
        var retryId = sliceId(REPO, second, NOW.plusSeconds(3));
        port.open(eq(firstId), eq(WaitReason.MERGE_MUTEX), eq(NOW));
        expectLastCall();
        port.close(eq(firstId), eq(NOW));
        expectLastCall();
        port.open(eq(secondId), eq(WaitReason.MERGE_MUTEX), eq(NOW.plusSeconds(1)));
        expectLastCall();
        port.close(eq(secondId), eq(NOW.plusSeconds(2)));
        expectLastCall();
        port.open(eq(retryId), eq(WaitReason.MERGE_MUTEX), eq(NOW.plusSeconds(3)));
        expectLastCall();
        replay(port);
        var store = store(port);

        store.request(REPO, first, NOW, LEASE);
        store.request(REPO, second, NOW.plusSeconds(1), LEASE);
        var interrupted = store.interrupt(REPO, second, Fate.TIMED_OUT, NOW.plusSeconds(2));
        var retried = store.request(REPO, second, NOW.plusSeconds(3), LEASE);

        assertAll("interrupted waiter slice",
                () -> assertEquals(2, interrupted.fifoPosition(), "the interrupted waiter keeps its position"),
                () -> assertEquals(AdmissionOutcome.WAITING, retried.outcome(), "the retry waits again"),
                () -> assertEquals(2, retried.queuePosition(), "the FIFO position is preserved"));
        verify(port);
    }

    @Test
    @DisplayName("a heartbeat after lease expiry is refused and the expired holder is reclaimed")
    void expiredHolderHeartbeatRefused() {
        var store = store(WaitSlicePort.noop());
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));
        store.request(REPO, first, NOW, LEASE);
        store.request(REPO, second, NOW.plusSeconds(1), LEASE);

        var alive = store.heartbeat(REPO, first, NOW.plusSeconds(1), LEASE);
        var expired = store.heartbeat(REPO, first, NOW.plus(LEASE).plusSeconds(1), LEASE);
        var admission = store.request(REPO, second, NOW.plus(LEASE).plusSeconds(2), LEASE);

        assertAll("expired heartbeat",
                () -> assertTrue(alive.isPresent(), "a live holder heartbeat succeeds"),
                () -> assertTrue(expired.isEmpty(), "a heartbeat after expiry is refused"),
                () -> assertEquals(AdmissionOutcome.GRANTED, admission.outcome(),
                        "the expired holder is reclaimed for the next waiter"),
                () -> assertEquals(second.projectId(), admission.holder().owner().projectId(),
                        "the next waiter holds the slot"));
    }

    @Test
    @DisplayName("a dead waiter at the head is reclaimed so the next live waiter is admitted")
    void deadWaiterReclaimed() {
        var store = store(WaitSlicePort.noop());
        var holder = owner("plan-a-" + identifier(2, 5));
        var dead = owner("plan-b-" + identifier(2, 5));
        var live = owner("plan-c-" + identifier(2, 5));
        store.request(REPO, holder, NOW, LEASE);
        store.request(REPO, dead, NOW.plusSeconds(1), LEASE);
        store.request(REPO, live, NOW.plusSeconds(2), LEASE);
        store.releaseAndPop(REPO, holder, NOW.plusSeconds(3));

        var admission = store.request(REPO, live, NOW.plusSeconds(4), LEASE,
                candidate -> !candidate.scopeId().equals(dead.scopeId()));

        assertAll("dead waiter",
                () -> assertEquals(AdmissionOutcome.GRANTED, admission.outcome(),
                        "the live waiter is admitted past the dead head"),
                () -> assertEquals(live.projectId(), admission.holder().owner().projectId(),
                        "the live waiter holds the slot"),
                () -> assertEquals(1, store.snapshot(REPO).waiting().size(),
                        "the dead waiter's entry is removed"));
    }

    @Test
    @DisplayName("a dead holder is reclaimed by the next admission transaction")
    void deadHolderReclaimed() {
        var store = store(WaitSlicePort.noop());
        var dead = owner("plan-a-" + identifier(2, 5));
        var live = owner("plan-b-" + identifier(2, 5));
        store.request(REPO, dead, NOW, LEASE);
        store.request(REPO, live, NOW.plusSeconds(1), LEASE);

        var admission = store.request(REPO, live, NOW.plusSeconds(2), LEASE,
                candidate -> !candidate.scopeId().equals(dead.scopeId()));

        assertAll("the dead holder is reclaimed",
                () -> assertEquals(AdmissionOutcome.GRANTED, admission.outcome(), "the live plan takes the slot"),
                () -> assertEquals(live.projectId(), admission.holder().owner().projectId(),
                        "the holder is the live plan"),
                () -> assertEquals(1, store.snapshot(REPO).waiting().size(),
                        "the dead holder's entry is dropped"));
    }

    @Test
    @DisplayName("a holder whose lease expired is reclaimed")
    void expiredHolderReclaimed() {
        var store = store(WaitSlicePort.noop());
        var stale = owner("plan-a-" + identifier(2, 5));
        var next = owner("plan-b-" + identifier(2, 5));
        store.request(REPO, stale, NOW, LEASE);
        store.request(REPO, next, NOW.plusSeconds(1), LEASE);

        var admission = store.request(REPO, next, NOW.plus(LEASE).plusSeconds(1), LEASE);

        assertAll("the expired holder is reclaimed",
                () -> assertEquals(AdmissionOutcome.GRANTED, admission.outcome(), "the next wait is admitted"),
                () -> assertEquals(next.projectId(), admission.holder().owner().projectId(),
                        "the holder is the next waiter"));
    }

    @Test
    @DisplayName("two threads that request the mutex at once both keep their queue position")
    void concurrentUpdatesAreNotLost() throws Exception {
        var store = new MergeMutex(base, new SerializingLockManager(), WaitSlicePort.noop());
        var holder = owner("plan-a-" + identifier(2, 5));
        store.request(REPO, holder, NOW, LEASE);
        var rounds = 25;
        var positions = new ArrayList<Integer>();
        var owners = new ArrayList<LeaseOwner>();
        try (var executor = Executors.newFixedThreadPool(2)) {
            for (var round = 0; round < rounds; round++) {
                var start = new CountDownLatch(1);
                var at = NOW.plusSeconds(round + 1L);
                var pair = List.of(owner("plan-b-" + round + "-" + identifier(2, 5)),
                        owner("plan-c-" + round + "-" + identifier(2, 5)));
                var futures = new ArrayList<Future<MergeMutex.Admission>>();
                for (var requester : pair) {
                    Callable<MergeMutex.Admission> request = () -> {
                        start.await();
                        return store.request(REPO, requester, at, LEASE);
                    };
                    futures.add(executor.submit(request));
                }
                start.countDown();
                for (var future : futures) {
                    positions.add(future.get().queuePosition());
                }
                owners.addAll(pair);
            }
        }
        var waiting = store.snapshot(REPO).waiting();
        var queued = waiting.stream().map(entry -> entry.owner().scopeId()).toList();
        var expectedPositions = IntStream.rangeClosed(2, 2 * rounds + 1).boxed().toList();

        assertAll("two threads enqueue at once in every round",
                () -> assertEquals(2 * rounds + 1, waiting.size(), "the holder and every requester are queued"),
                () -> assertEquals(holder.scopeId(), queued.getFirst(), "the holder keeps the head of the queue"),
                () -> assertEquals(owners.stream().map(LeaseOwner::scopeId).sorted().toList(),
                        queued.stream().skip(1).sorted().toList(), "no update of either thread is lost"),
                () -> assertEquals(expectedPositions, positions.stream().sorted().toList(),
                        "every requester was answered its own queue position"),
                () -> assertEquals(positions, owners.stream()
                                .map(requester -> queued.indexOf(requester.scopeId()) + 1).toList(),
                        "each answered position is the stored queue position"));
    }

    @Test
    @DisplayName("a generated holder and a released entry behind it round-trip through the codec")
    void generatedHolderRoundTrips() {
        var holder = CoreGenerators.mergeMutexHolders().next();
        var released = owner("plan-b-" + identifier(2, 5));
        var waiter = owner("plan-c-" + identifier(2, 5));
        var queue = new MergeMutex.RepositoryQueue(holder, List.of(
                new MergeMutex.Waiting(holder.owner(), holder.acquiredAt()),
                new MergeMutex.Waiting(released, holder.acquiredAt().plusSeconds(1), true),
                new MergeMutex.Waiting(waiter, holder.acquiredAt().plusSeconds(2))));
        var document = new MergeMutex.Document(Map.of(REPO, queue));

        var written = MergeQueueCodec.write(document);
        var read = MergeQueueCodec.read(base.resolve("state").resolve("merge-queue.json"), written);
        var text = new String(written, StandardCharsets.UTF_8);

        // "released":true is the wire form of Store Schemas, Machine Lease Stores: written only when true.
        assertAll("the round trip of a generated holder",
                () -> assertEquals(document, read, "the document reads back as it was written"),
                () -> assertEquals(holder, read.repositories().get(REPO).holder(), "the generated holder is kept"),
                () -> assertEquals(List.of(false, true, false), read.repositories().get(REPO).waiting().stream()
                        .map(MergeMutex.Waiting::released).toList(), "only the released entry reads released"),
                () -> assertEquals(1, text.split("\"released\":true", -1).length - 1,
                        "released is written once, for the released entry"),
                () -> assertFalse(text.contains("\"released\":false"), "released is never written as false"));
    }

    @Test
    @DisplayName("the merge_mutex slice opens on the FIFO entry and closes on the holder slot")
    void mergeMutexSliceOpensAndClosesThroughPort() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));
        var firstId = sliceId(REPO, first, NOW);
        var secondId = sliceId(REPO, second, NOW.plusSeconds(1));
        port.open(eq(firstId), eq(WaitReason.MERGE_MUTEX), eq(NOW));
        expectLastCall();
        port.close(eq(firstId), eq(NOW));
        expectLastCall();
        port.open(eq(secondId), eq(WaitReason.MERGE_MUTEX), eq(NOW.plusSeconds(1)));
        expectLastCall();
        port.open(eq(secondId), eq(WaitReason.MERGE_MUTEX), eq(NOW.plusSeconds(1)));
        expectLastCall();
        port.close(eq(secondId), eq(NOW.plusSeconds(5)));
        expectLastCall();
        replay(port);
        var store = store(port);

        store.request(REPO, first, NOW, LEASE);
        store.request(REPO, second, NOW.plusSeconds(1), LEASE);
        store.releaseAndPop(REPO, first, NOW.plusSeconds(2));
        store.request(REPO, second, NOW.plusSeconds(5), LEASE);

        verify(port);
    }

    @Test
    @DisplayName("an open failure after the grant write replays open and close on the retry")
    void grantOpenFailureReplayedOnRetry() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        var first = owner("plan-a-" + identifier(2, 5));
        var firstId = sliceId(REPO, first, NOW);
        port.open(eq(firstId), eq(WaitReason.MERGE_MUTEX), eq(NOW));
        expectLastCall().andThrow(new IllegalStateException("slice store unavailable"));
        port.open(eq(firstId), eq(WaitReason.MERGE_MUTEX), eq(NOW));
        expectLastCall();
        port.close(eq(firstId), eq(NOW));
        expectLastCall();
        replay(port);
        var store = store(port);

        assertThrows(IllegalStateException.class, () -> store.request(REPO, first, NOW, LEASE),
                "the failed open ends the first request");
        var retried = store.request(REPO, first, NOW.plusSeconds(1), LEASE);

        assertAll("replayed grant slice",
                () -> assertEquals(AdmissionOutcome.GRANTED, retried.outcome(), "the retry takes the slot"),
                () -> assertEquals(first.projectId(), retried.holder().owner().projectId(),
                        "the holder is the same plan"));
        verify(port);
    }

    @Test
    @DisplayName("interruption records the job outcome and keeps or drops the FIFO position")
    void interruptionRecordsOutcomeAndPosition() {
        var store = store(WaitSlicePort.noop());
        var first = owner("plan-a-" + identifier(2, 5));
        var second = owner("plan-b-" + identifier(2, 5));
        var third = owner("plan-c-" + identifier(2, 5));
        store.request(REPO, first, NOW, LEASE);
        store.request(REPO, second, NOW.plusSeconds(1), LEASE);
        store.request(REPO, third, NOW.plusSeconds(2), LEASE);

        var timedOut = store.interrupt(REPO, first, Fate.TIMED_OUT, NOW.plusSeconds(3));
        var cancelled = store.interrupt(REPO, second, Fate.CANCELLED, NOW.plusSeconds(4));

        assertAll("interruption outcomes",
                () -> assertEquals("no_verdict", timedOut.recordedOutcome(),
                        "a timed-out lease job records no_verdict"),
                () -> assertTrue(timedOut.holderReleased(), "the interrupted holder releases the slot"),
                () -> assertEquals(1, timedOut.fifoPosition(), "a timed-out plan keeps its FIFO position"),
                () -> assertEquals("cancelled", cancelled.recordedOutcome(),
                        "a cancelled lease job records cancelled"),
                () -> assertEquals(0, cancelled.fifoPosition(), "a cancelled plan leaves the queue at once"),
                () -> assertEquals(2, store.snapshot(REPO).waiting().size(),
                        "the cancelled entry is removed from the queue"),
                () -> assertTrue(store.snapshot(REPO).waiting().get(0).released(),
                        "a timed-out interruption releases its retained entry"));
        var rejoined = store.request(REPO, second, NOW.plusSeconds(6), LEASE);
        assertEquals(3, rejoined.queuePosition(), "a cancelled plan rejoins at the tail");
    }

    @Test
    @DisplayName("a written document carries the schema's members in order")
    void writtenDocumentCarriesSchemaMembers() {
        var store = store(WaitSlicePort.noop());
        store.request(REPO, owner("plan-a-" + identifier(2, 5)), NOW, LEASE);
        var document = SchemaResource.object(SchemaResource.parse(
                new String(store.snapshot().repositories().isEmpty() ? new byte[0]
                        : readStoreBytes(), StandardCharsets.UTF_8)));
        var schema = SchemaResource.load("de/planmarshall/core/store/merge-queue.schema.json");
        var schemaMembers = SchemaResource.object(schema.get("properties")).keySet().stream()
                .map(String::valueOf).toList();

        assertAll("the write is the schema's shape",
                () -> assertEquals(schemaMembers, new ArrayList<>(document.keySet()).stream()
                        .map(String::valueOf).toList(), "the document members are the schema's in order"),
                () -> assertTrue(document.containsKey("repositories"), "the document lists its repositories"));
    }

    private byte[] readStoreBytes() {
        try {
            return Files.readAllBytes(storePath());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path storePath() {
        return base.resolve("state").resolve(MergeMutex.FILE_NAME);
    }

    @Test
    @DisplayName("the codec refuses a document with an undeclared member")
    void codecRefusesUndeclaredMember() {
        var store = store(WaitSlicePort.noop());
        store.request(REPO, owner("plan-a-" + identifier(2, 5)), NOW, LEASE);
        var document = new String(readStoreBytes(), StandardCharsets.UTF_8)
                .replace("\"format_version\":1", "\"format_version\":1,\"extra\":true");

        var refusal = assertThrows(StoreRefusal.class,
                () -> MergeQueueCodec.read(storePath(), document.getBytes(StandardCharsets.UTF_8)),
                "the undeclared member is refused");
        assertTrue(refusal.getMessage().contains("extra"), "the refusal names the undeclared member");
    }

    @Test
    @DisplayName("a snapshot of an empty store has no repositories")
    void emptySnapshot() {
        var store = store(WaitSlicePort.noop());
        assertAll("empty snapshot",
                () -> assertTrue(store.snapshot().repositories().isEmpty(), "no repository is queued yet"),
                () -> assertNull(store.snapshot(REPO).holder(), "no holder is active yet"));
        assertFalse(Files.exists(storePath()), "a read writes nothing to the store");
    }
}
