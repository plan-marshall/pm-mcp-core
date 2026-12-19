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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.LandingDelivery.Decision;
import de.planmarshall.core.store.LandingDelivery.Linkage;
import de.planmarshall.core.store.LandingDelivery.ReadBack;
import de.planmarshall.core.store.LandingDelivery.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The delivery rules: a read-back is verified only for a record the strict codec accepts, the decision keeps or retries
 * against the caller's budget and answers pending when it is spent, a plan whose linkage is not orchestrated keeps no
 * envelope, and the reconciliation delivers a kept envelope unchanged and skips one the store records.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Landing delivery")
class LandingDeliveryTest {

    @TempDir
    Path base;

    private String project;
    private String planId;
    private Path ledgerDirectory;
    private RecordingLockManager locks;
    private LandingStore store;
    private AuditSink auditSink;
    private KeptLandingEnvelope kept;

    @BeforeEach
    void createStores() throws Exception {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        ledgerDirectory = base.resolve("epics").resolve("epic-" + CoreGenerators.lowerCaseWords(4, 12).next());
        Files.createDirectories(ledgerDirectory);
        locks = new RecordingLockManager();
        store = new LandingStore(ledgerDirectory, LockKey.epic(base, project, "epic-delivery"), locks);
        auditSink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        var scope = JournalScope.plan(base, project, planId);
        Files.createDirectories(scope.pathBase());
        kept = new KeptLandingEnvelope(scope, locks, auditSink,
                Clock.fixed(Instant.parse("2026-12-13T08:00:00Z"), ZoneOffset.UTC));
    }

    private Path storeFile() {
        return ledgerDirectory.resolve("landings.jsonl");
    }

    private LandingRecord landing() {
        return new LandingRecord(LandingRecord.FORMAT_VERSION, planId,
                CoreGenerators.landingEnvelopes(planId).next());
    }

    @Test
    @DisplayName("an appended record reads back verified")
    void verified() {
        var appended = store.append(auditSink, landing());

        var readBack = LandingDelivery.readBack(store, planId);

        assertAll("the verified read-back",
                () -> assertEquals(State.VERIFIED, readBack.state(), "the appended record verifies"),
                () -> assertEquals(appended, readBack.landing(), "the read-back carries the record"));
    }

    @Test
    @DisplayName("a store that ends in a torn tail reads back incomplete")
    void incomplete() throws Exception {
        Files.writeString(storeFile(), "{\"format_version\":1,\"plan_id\":\"" + planId + "\"", UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        var readBack = LandingDelivery.readBack(store, planId);

        assertAll("the incomplete read-back",
                () -> assertEquals(State.INCOMPLETE, readBack.state(), "the truncated record is incomplete"),
                () -> assertTrue(readBack.reason().contains("torn tail"), "the reason names the torn tail"));
    }

    @Test
    @DisplayName("a line the codec refuses reads back failed, and so does a store with no record")
    void failed() throws Exception {
        Files.writeString(storeFile(), "not a record\n", UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        var refused = LandingDelivery.readBack(store, planId);
        var emptyLedger = base.resolve("epics").resolve("epic-empty");
        Files.createDirectories(emptyLedger);
        var absent = LandingDelivery.readBack(
                new LandingStore(emptyLedger, LockKey.epic(base, project, "epic-empty"), locks), "plan-none");

        assertAll("the failed read-back",
                () -> assertEquals(State.FAILED, refused.state(), "the refused line is failed"),
                () -> assertEquals(1L, refused.line(), "the refusal names the line"),
                () -> assertEquals(State.FAILED, absent.state(), "a store without the record is failed"),
                () -> assertTrue(absent.reason().contains("plan-none"), "the reason names the plan"));
    }

    @Nested
    @DisplayName("the keep-or-retry decision")
    class Decide {

        private ReadBack verified() {
            return new ReadBack(State.VERIFIED, landing(), null, null);
        }

        private ReadBack failed() {
            return new ReadBack(State.FAILED, null, 1L, "refused");
        }

        @Test
        @DisplayName("a verified read-back is kept")
        void verifiedIsKept() {
            assertEquals(Decision.KEEP, LandingDelivery.decide(verified(), 0, 0), "a verified record is kept");
        }

        @Test
        @DisplayName("an unverified read-back is retried while the budget allows")
        void retriesWhileBudget() {
            assertEquals(Decision.RETRY, LandingDelivery.decide(failed(), 0, 3), "the first attempt may retry");
        }

        @Test
        @DisplayName("an unverified read-back is pending when the budget is spent")
        void pendingWhenSpent() {
            assertAll("the spent budget",
                    () -> assertEquals(Decision.PENDING, LandingDelivery.decide(failed(), 3, 3),
                            "the spent budget answers pending"),
                    () -> assertEquals(Decision.PENDING, LandingDelivery.decide(failed(), 0, 0),
                            "a zero budget answers pending at once"));
        }
    }

    @Nested
    @DisplayName("the keep rule of the epic linkage")
    class Keep {

        private final LandingEnvelope envelope = CoreGenerators.landingEnvelopes("plan-a").next();

        @Test
        @DisplayName("a not-orchestrated or detached plan keeps no envelope")
        void keepsNone() {
            assertAll("the links that keep none",
                    () -> assertTrue(LandingDelivery.keepable("plan-a", envelope, Linkage.NOT_ORCHESTRATED).isEmpty(),
                            "a not-orchestrated plan keeps none"),
                    () -> assertTrue(LandingDelivery.keepable("plan-a", envelope, Linkage.DETACHED).isEmpty(),
                            "a detached plan keeps none"));
        }

        @Test
        @DisplayName("an orchestrated or indeterminate plan keeps its envelope")
        void keepsEnvelope() {
            assertAll("the links that keep",
                    () -> assertTrue(LandingDelivery.keepable("plan-a", envelope, Linkage.ORCHESTRATED).isPresent(),
                            "an orchestrated plan keeps its envelope"),
                    () -> assertTrue(LandingDelivery.keepable("plan-a", envelope, Linkage.INDETERMINATE).isPresent(),
                            "an indeterminate plan keeps its envelope"));
        }
    }

    @Nested
    @DisplayName("the reconciliation of a kept envelope")
    class Reconcile {

        @Test
        @DisplayName("a kept envelope is delivered unchanged")
        void deliversUnchanged() {
            var envelope = CoreGenerators.landingEnvelopes(planId).next();
            kept.write(envelope);

            var delivered = LandingDelivery.reconcile(kept, store, auditSink);

            assertAll("the delivery",
                    () -> assertEquals(envelope, delivered.orElseThrow().envelope(),
                            "the delivered envelope is the kept one"),
                    () -> assertEquals(planId, delivered.orElseThrow().planId(), "the record names the plan"),
                    () -> assertTrue(store.contains(planId), "the store records the plan"));
        }

        @Test
        @DisplayName("a plan the store already records is skipped")
        void skipsRecorded() {
            kept.write(CoreGenerators.landingEnvelopes(planId).next());
            store.append(auditSink, landing());

            var delivered = LandingDelivery.reconcile(kept, store, auditSink);

            assertAll("the skip",
                    () -> assertTrue(delivered.isEmpty(), "the recorded plan is skipped"),
                    () -> assertEquals(1, store.list().records().size(), "the store still holds one record"));
        }

        @Test
        @DisplayName("a plan that keeps no envelope delivers nothing")
        void nothingKept() {
            assertFalse(LandingDelivery.reconcile(kept, store, auditSink).isPresent(),
                    "nothing is delivered without a kept envelope");
        }

        @Test
        @DisplayName("a plan whose landing line is corrupt is refused, writes nothing and names the plan")
        void corruptStoreRefusesAndNamesThePlan() throws Exception {
            Files.writeString(storeFile(), "not a record\n", UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
            kept.write(CoreGenerators.landingEnvelopes(planId).next());

            var refusal = assertThrows(IllegalStateException.class,
                    () -> LandingDelivery.reconcile(kept, store, auditSink),
                    "the reconciliation refuses an indeterminate store");

            assertAll("the refused plan",
                    () -> assertTrue(refusal.getMessage().contains(planId), "the refusal names the plan"),
                    () -> assertEquals(1, Files.readAllLines(storeFile()).size(), "nothing is written to the store"),
                    () -> assertTrue(store.list().records().isEmpty(), "no landing record is present"));
        }

        @Test
        @DisplayName("a corrupt line of another plan does not keep a recorded plan from being skipped")
        void corruptOtherLineKeepsRecordedSkip() throws Exception {
            kept.write(CoreGenerators.landingEnvelopes(planId).next());
            store.append(auditSink, landing());
            Files.writeString(storeFile(), "not a record\n", UTF_8, StandardOpenOption.APPEND);

            var delivered = LandingDelivery.reconcile(kept, store, auditSink);

            assertAll("the recorded plan",
                    () -> assertTrue(delivered.isEmpty(), "the recorded plan is skipped"),
                    () -> assertEquals(1, store.list().records().size(), "one readable record stays"),
                    () -> assertEquals(2, Files.readAllLines(storeFile()).size(),
                            "nothing is appended to the store"));
        }
    }
}
