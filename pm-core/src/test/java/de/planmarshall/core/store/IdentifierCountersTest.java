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

import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.FileSystems;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Map;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The typed status member {@code counters} and its allocator (Store Schemas § Workflow State Store): every counted
 * kind round-trips strictly, an unknown kind or a negative value is refused naming it, and an allocation is a target
 * of the caller's transaction, so a rollback leaves the counter unchanged and a committed identifier is never reused.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the builder chains inside the assertions are the values under test
@DisplayName("Identifier counters")
class IdentifierCountersTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 20).next();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope scope;
    private WorkflowStatusStore store;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        store = new WorkflowStatusStore(scope);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private WorkflowStatus statusWithCounters(IdentifierCounters counters) {
        return WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(scope.scopeId()).counters(counters).build();
    }

    private void writeStatus(WorkflowStatus status) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            store.write(write, status);
            write.commit();
        }
    }

    @Test
    @DisplayName("counters round-trip through the codec typed, in schema order")
    void countersRoundTrip() {
        var counters = IdentifierCounters.empty().with(IdentifierCounters.Kind.FINDING_ID, 7)
                .with(IdentifierCounters.Kind.AMENDMENT_ID, 2)
                .with(IdentifierCounters.Kind.DECISION_ID, 12)
                .with(IdentifierCounters.Kind.TASK_ID, 3);
        var status = statusWithCounters(counters);

        var written = new String(WorkflowStatusCodec.write(status), UTF_8);
        var read = WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, written.getBytes(UTF_8));

        assertAll(
                () -> assertEquals(counters, read.counters(), "the counters should round-trip typed"),
                () -> assertTrue(written.contains("\"counters\":{\"finding_id\":7,\"amendment_id\":2,"
                                + "\"decision_id\":12,\"task_id\":3}"),
                        "the counters should be written in schema order"),
                () -> assertEquals(0, read.counters().counter(IdentifierCounters.Kind.REQUEST_ID),
                        "an absent kind counts zero"));
    }

    @Test
    @DisplayName("an unknown counted kind is refused naming it")
    void unknownKindIsRefused() {
        var document = WorkflowStatusCodecTest.WORKSPACE.replace("\"retry_counters\":{}",
                "\"counters\":{\"unknown_kind\":1},\"retry_counters\":{}");

        var refusal = assertThrows(StoreRefusal.class,
                () -> WorkflowStatusCodecTest.read(document), "an unknown counted kind should be refused");

        assertTrue(refusal.getMessage().contains("unknown_kind"),
                "the refusal should name the unknown kind");
    }

    @Test
    @DisplayName("a negative counter is refused naming its kind")
    void negativeCounterIsRefused() {
        var document = WorkflowStatusCodecTest.WORKSPACE.replace("\"retry_counters\":{}",
                "\"counters\":{\"finding_id\":-1},\"retry_counters\":{}");

        var refusal = assertThrows(StoreRefusal.class,
                () -> WorkflowStatusCodecTest.read(document), "a negative counter should be refused");
        var direct = assertThrows(IllegalArgumentException.class,
                () -> IdentifierCounters.empty().with(IdentifierCounters.Kind.FINDING_ID, -1),
                "the counter record should refuse a negative value");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("finding_id"),
                        "the codec refusal should name the kind"),
                () -> assertTrue(direct.getMessage().contains("finding_id"),
                        "the record refusal should name the kind"));
    }

    @Test
    @DisplayName("an allocation in a rolled-back transaction leaves the counter unchanged and the next takes counter + 1")
    void rollbackLeavesCounterUnchanged() {
        writeStatus(statusWithCounters(IdentifierCounters.empty().with(IdentifierCounters.Kind.DECISION_ID, 4)));

        long allocated;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            allocated = IdentifierCounters.allocate(IdentifierCounters.Kind.DECISION_ID, write);
            // the transaction is closed without commit: a rollback, nothing is written
        }
        var afterRollback = store.read().orElseThrow();
        long committed;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            committed = IdentifierCounters.allocate(IdentifierCounters.Kind.DECISION_ID, write);
            write.commit();
        }
        var afterCommit = store.read().orElseThrow();
        long next;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            next = IdentifierCounters.allocate(IdentifierCounters.Kind.DECISION_ID, write);
            write.commit();
        }

        long finalAllocated = allocated;
        long finalCommitted = committed;
        long finalNext = next;
        assertAll(
                () -> assertEquals(5, finalAllocated, "the rolled-back allocation takes counter + 1"),
                () -> assertEquals(4, afterRollback.counters().counter(IdentifierCounters.Kind.DECISION_ID),
                        "the rollback leaves the counter unchanged"),
                () -> assertEquals(5, finalCommitted, "the next committed allocation takes counter + 1 again"),
                () -> assertEquals(5, afterCommit.counters().counter(IdentifierCounters.Kind.DECISION_ID),
                        "the committed allocation counts in the status"),
                () -> assertEquals(6, finalNext, "a committed identifier is never reused"));
    }

    @Test
    @DisplayName("the allocated identifier is a target of the caller's transaction")
    void allocationIsATransactionTarget() {
        writeStatus(statusWithCounters(IdentifierCounters.empty()));

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            IdentifierCounters.allocate(IdentifierCounters.Kind.DECISION_ID, write);

            assertTrue(write.isTarget(store.store()),
                    "the allocation should add the status as a replace target");
        }
    }

    @Test
    @DisplayName("a counter cannot decrease through the with method")
    void counterCannotDecrease() {
        var counters = IdentifierCounters.empty().with(IdentifierCounters.Kind.DECISION_ID, 5);

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> counters.with(IdentifierCounters.Kind.DECISION_ID, 1),
                "a decrease of a counter should be refused");

        assertTrue(refusal.getMessage().contains("decision_id"),
                "the decrease refusal should name the counter kind");
    }

    /**
     * The never-decreases rule where a counter value built without {@link IdentifierCounters#with} meets the value it
     * replaces: the canonical constructor has no previous value, so the rule holds in
     * {@link WorkflowStatus#withCounters}, {@link WorkflowStatusStore#update} and {@link WorkflowStatusStore#write}.
     */
    @Nested
    @DisplayName("the never-decreases rule on the construction paths")
    class ConstructionPaths {

        private final IdentifierCounters.Kind kind = Generators.enumValues(IdentifierCounters.Kind.class).next();
        private final long stored = Generators.integers(10, 1_000).next();
        private final long lower = stored - Generators.integers(1, 10).next();

        private IdentifierCounters constructed(long value) {
            return new IdentifierCounters(Map.of(kind, value));
        }

        @Test
        @DisplayName("withCounters refuses constructed counters below the current ones, naming the kind")
        void withCountersRefusesADecrease() {
            var status = statusWithCounters(constructed(stored));

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> status.withCounters(constructed(lower)), "withCounters should refuse a lower counter");
            var omitted = assertThrows(IllegalArgumentException.class,
                    () -> status.withCounters(IdentifierCounters.empty()),
                    "withCounters should refuse a dropped counter");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(kind.wireName()),
                            "the refusal should name the counter kind"),
                    () -> assertTrue(omitted.getMessage().contains(kind.wireName()),
                            "the dropped counter should be named"));
        }

        @Test
        @DisplayName("matched control: withCounters accepts the same and a higher counter")
        void withCountersAcceptsEqualAndHigher() {
            var status = statusWithCounters(constructed(stored));

            assertAll(
                    () -> assertEquals(stored, status.withCounters(constructed(stored)).counters().counter(kind),
                            "the same counter should be accepted"),
                    () -> assertEquals(stored + 1,
                            status.withCounters(constructed(stored + 1)).counters().counter(kind),
                            "a higher counter should be accepted"));
        }

        @Test
        @DisplayName("update refuses a status whose counters lie below the stored ones and stages nothing")
        void updateRefusesADecrease() {
            writeStatus(statusWithCounters(constructed(stored)));

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);

                var refusal = assertThrows(IllegalArgumentException.class,
                        () -> store.update(write, current -> current.toBuilder().counters(constructed(lower)).build()),
                        "update should refuse a lower counter");

                assertAll(
                        () -> assertTrue(refusal.getMessage().contains(kind.wireName()),
                                "the refusal should name the counter kind"),
                        () -> assertFalse(write.isTarget(store.store()),
                                "the refused update should stage nothing"));
            }
            assertEquals(stored, store.read().orElseThrow().counters().counter(kind),
                    "the stored counter should be unchanged");
        }

        @Test
        @DisplayName("update refuses counters below the ones an allocation staged in the same transaction")
        void updateRefusesADecreaseBelowTheStagedCounter() {
            writeStatus(statusWithCounters(constructed(stored)));

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
                var allocated = IdentifierCounters.allocate(kind, write);

                assertThrows(IllegalArgumentException.class,
                        () -> store.update(write, current -> current.toBuilder().counters(constructed(stored)).build()),
                        "update should refuse the pre-allocation counter");
                assertEquals(allocated, store.read(write).orElseThrow().counters().counter(kind),
                        "the staged counter should be the allocated one");
            }
        }

        @Test
        @DisplayName("write refuses a status whose counters lie below the stored ones")
        void writeRefusesADecrease() {
            writeStatus(statusWithCounters(constructed(stored)));
            var lowered = statusWithCounters(constructed(lower));

            var refusal = assertThrows(IllegalArgumentException.class, () -> writeStatus(lowered),
                    "write should refuse a lower counter");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(kind.wireName()),
                            "the refusal should name the counter kind"),
                    () -> assertEquals(stored, store.read().orElseThrow().counters().counter(kind),
                            "the stored counter should be unchanged"));
        }

        @Test
        @DisplayName("write replaces a status file that cannot be read, which holds no counter to compare with")
        void writeReplacesAnUnreadableFile() throws IOException {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                    "POSIX file attributes are required");
            writeStatus(statusWithCounters(constructed(stored)));
            var file = store.store();
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
            assumeFalse(Files.isReadable(file), "the file system denies reading the file");

            assertDoesNotThrow(() -> writeStatus(statusWithCounters(constructed(lower))),
                    "an unreadable status is replaced without a comparison");

            assertEquals(lower, store.read().orElseThrow().counters().counter(kind),
                    "the replacing status should be stored");
        }

        @Test
        @DisplayName("matched control: update and write accept the same and a higher counter, write a first status")
        void storeAcceptsEqualAndHigher() {
            assertDoesNotThrow(() -> writeStatus(statusWithCounters(constructed(lower))),
                    "the first status has no stored counter");
            writeStatus(statusWithCounters(constructed(stored)));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
                store.update(write, current -> current.toBuilder().counters(constructed(stored + 1)).build());
                write.commit();
            }

            assertEquals(stored + 1, store.read().orElseThrow().counters().counter(kind),
                    "the higher counter should be stored");
        }
    }

    @Test
    @DisplayName("a stored empty counters or amendments member is read as empty and written without the member")
    void emptyMembersAreNotWritten() {
        // wire contract: the member names and the empty JSON values of the status document
        var document = WorkflowStatusCodecTest.WORKSPACE.replace("\"retry_counters\":{}",
                "\"counters\":{},\"amendments\":[],\"retry_counters\":{}");

        var read = WorkflowStatusCodecTest.read(document);
        var written = new String(WorkflowStatusCodec.write(read), UTF_8);

        assertAll(
                () -> assertTrue(read.counters().isEmpty(), "the empty counters should read as no kind"),
                () -> assertTrue(read.amendments().isEmpty(), "the empty amendments should read as none"),
                () -> assertFalse(written.contains("\"counters\""), "empty counters should not be written"),
                () -> assertFalse(written.contains("\"amendments\""), "empty amendments should not be written"));
    }

    @Test
    @DisplayName("a status built with null counters and amendments holds the empty values, it is not refused")
    void nullMembersDefaultToEmpty() {
        var status = statusWithCounters(IdentifierCounters.empty()).toBuilder().counters(null).amendments(null)
                .build();

        assertAll(
                () -> assertTrue(status.counters().isEmpty(), "null counters should read as no kind"),
                () -> assertTrue(status.amendments().isEmpty(), "null amendments should read as none"));
    }

    @Test
    @DisplayName("every counted kind of the schema is a kind of the counters record")
    void schemaKindsAreTheKinds() {
        var schemaKinds = SchemaParity.properties(SchemaParity.object(
                SchemaParity.member(SchemaParity.load("de/planmarshall/core/store/status.schema.json"), "counters")));
        var kinds = Arrays.stream(IdentifierCounters.Kind.values())
                .map(IdentifierCounters.Kind::wireName).toList();

        assertAll(
                () -> assertEquals(schemaKinds, kinds, "the kinds should equal the schema properties in order"),
                () -> assertTrue(kinds.contains("amendment_id"), "amendment_id should be a counted kind"),
                () -> assertTrue(kinds.contains("decision_id"), "decision_id should be a counted kind"));
    }
}
