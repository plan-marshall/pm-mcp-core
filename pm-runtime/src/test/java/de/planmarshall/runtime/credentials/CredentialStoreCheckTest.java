/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.credentials;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.runtime.credentials.CredentialStoreCheck.CheckLine;
import de.planmarshall.runtime.credentials.CredentialStoreCheck.Outcome;
import de.planmarshall.runtime.credentials.CredentialStoreCheck.Step;

/**
 * The check of the OS store before it is recorded (PM-CRED-2): write, read back and delete one test entry, each one
 * check line; a failed step ends the check and leaves no test entry behind.
 * <p>
 * The scripted read-back values are generated; the step names, the message keys, the reason code and the fixed check
 * account are the contracts.
 */
@EnableGeneratorController
@DisplayName("CredentialStoreCheck: the OS store before it is recorded")
class CredentialStoreCheckTest {

    private static final CredentialAccount TEST_ENTRY = CredentialAccount.global(CredentialStoreCheck.ACCOUNT);

    @TempDir
    Path base;

    private final CredentialStoreCheck check = new CredentialStoreCheck(new SecureRandom());
    private final ScriptedStore store = new ScriptedStore();

    private String otherValue;

    private String wrongValue;

    @BeforeEach
    void draw() {
        otherValue = Generators.letterStrings(1, 20).next();
        wrongValue = Generators.letterStrings(1, 20).next();
    }

    @Test
    @DisplayName("a passing check reports write, read back and delete as three ok lines and leaves no entry")
    void passes() {
        var result = check.check(store);

        assertAll(
                () -> assertTrue(result.passed(), "a passing store passes the check"),
                () -> assertEquals(List.of(Step.WRITE, Step.READ_BACK, Step.DELETE),
                        result.lines().stream().map(CheckLine::step).toList(),
                        "the check reports write, read back and delete"),
                () -> assertTrue(result.lines().stream().allMatch(line -> line.outcome() == Outcome.OK),
                        "every check line reports an ok outcome"),
                () -> assertEquals("credential_store_check.read_back.ok", result.lines().get(1).messageKey(),
                        "the read back line carries its ok key"),
                () -> assertEquals(List.of(SecretStore.SECRET_SERVICE, CredentialStoreCheck.ACCOUNT),
                        result.lines().getFirst().arguments(), "the first line names the service and account"),
                () -> assertEquals(List.of("get", "put", "get", "delete"), store.calls,
                        "the check calls get, put, get and delete"),
                () -> assertTrue(store.secrets.isEmpty(), "the passing check leaves no test entry"));
    }

    @Test
    @DisplayName("a failed write ends the check with the store's answer and deletes what was written")
    void writeFails() {
        store.failOn = "put";

        var result = check.check(store);

        var line = result.lines().getFirst();
        assertAll(
                () -> assertFalse(result.passed(), "a failed write fails the check"),
                () -> assertEquals(1, result.lines().size(), "the failed write ends the check at one line"),
                () -> assertEquals(Outcome.FAILED, line.outcome(), "the write line reports a failed outcome"),
                () -> assertEquals("failed", line.outcome().code(), "the failed outcome carries its code"),
                () -> assertEquals("credential_store_check.write.failed", line.messageKey(),
                        "the write line carries its failed key"),
                () -> assertEquals("credential_store_locked: put refused", line.answer(),
                        "the write line keeps the store's answer"),
                () -> assertEquals(List.of("get", "put", "get"), store.calls,
                        "the cleanup reads and finds no value of its own"),
                () -> assertTrue(store.secrets.isEmpty(), "the failed write leaves no test entry"));
    }

    @Test
    @DisplayName("a read-back of another value fails the second line and deletes the test entry")
    void readBackDiffers() {
        store.readBack(Optional.of(otherValue));

        var result = check.check(store);

        assertAll(
                () -> assertFalse(result.passed(), "a differing read back fails the check"),
                () -> assertEquals(List.of(Outcome.OK, Outcome.FAILED),
                        result.lines().stream().map(CheckLine::outcome).toList(),
                        "the first line passes and the second fails"),
                () -> assertEquals("credential_store_check.read_back.differs", result.lines().get(1).messageKey(),
                        "the read back line carries its differs key"),
                () -> assertNull(result.lines().get(1).answer(), "a differing read back carries no answer"),
                () -> assertEquals(List.of("get", "put", "get", "get", "delete"), store.calls,
                        "the differing read back deletes the test entry"),
                () -> assertTrue(store.secrets.isEmpty(), "the differing read back leaves no entry"));
    }

    @Test
    @DisplayName("a read-back that finds nothing fails as missing")
    void readBackMissing() {
        store.readBack(Optional.empty());

        var result = check.check(store);

        assertAll(
                () -> assertEquals("credential_store_check.read_back.missing", result.lines().get(1).messageKey(),
                        "a missing read back reports its key"),
                () -> assertTrue(store.secrets.isEmpty(), "a missing read back leaves no test entry"));
    }

    @Test
    @DisplayName("a read-back the store refuses fails with its answer and deletes the test entry")
    void readBackFails() {
        store.failOn = "get";
        store.succeedFirst = 1;
        store.failures = 1;

        var result = check.check(store);

        assertAll(
                () -> assertEquals("credential_store_check.read_back.failed", result.lines().get(1).messageKey(),
                        "a refused read back reports its key"),
                () -> assertEquals("credential_store_locked: get refused", result.lines().get(1).answer(),
                        "the read back line keeps the store's answer"),
                () -> assertEquals(List.of("get", "put", "get", "get", "delete"), store.calls,
                        "a refused read back still deletes the entry"),
                () -> assertTrue(store.secrets.isEmpty(), "a refused read back leaves no test entry"));
    }

    @Test
    @DisplayName("a store that cannot read the account fails the write step and writes nothing")
    void readFails() {
        store.occupies(Optional.empty());
        store.failOn = "get";

        var result = check.check(store);

        var line = result.lines().getFirst();
        assertAll(
                () -> assertEquals(1, result.lines().size(), "a failed read ends the check"),
                () -> assertEquals(Step.WRITE, line.step(), "the write step cannot run without the read"),
                () -> assertEquals(Outcome.FAILED, line.outcome(), "the read's failure fails the write step"),
                () -> assertEquals("credential_store_check.write.failed", line.messageKey(),
                        "a failed read reports the write key"),
                () -> assertEquals(List.of("get"), store.calls, "nothing is written after a failed read"));
    }

    @Test
    @DisplayName("an account with a foreign entry fails the write step as occupied and nothing is written or deleted")
    void occupied() {
        var existing = Generators.letterStrings(20, 40).next();
        store.occupies(Optional.of(existing));

        var result = check.check(store);

        var line = result.lines().getFirst();
        assertAll(
                () -> assertFalse(result.passed(), "an occupied account fails the check"),
                () -> assertEquals(1, result.lines().size(), "the occupied account ends the check"),
                () -> assertEquals(Step.WRITE, line.step(), "the occupied account fails the write step"),
                () -> assertEquals(Outcome.FAILED, line.outcome(), "the write step fails"),
                () -> assertEquals("credential_store_check.write.occupied", line.messageKey(),
                        "an occupied account reports its write key"),
                () -> assertEquals(List.of("get"), store.calls,
                        "nothing is written or deleted on an occupied account"),
                () -> assertEquals(existing, store.secrets.get(CredentialStoreCheck.ACCOUNT),
                        "the original value is still there"));
    }

    @Test
    @DisplayName("a leftover entry with the check's marker is cleared and the check passes (ADR 014)")
    void leftoverCleared() {
        store.occupies(Optional.of(CredentialStoreCheck.MARKER + Generators.letterStrings(20, 40).next()));

        var result = check.check(store);

        assertAll(
                () -> assertTrue(result.passed(), "a leftover of an earlier check passes"),
                () -> assertEquals(List.of(Step.WRITE, Step.READ_BACK, Step.DELETE),
                        result.lines().stream().map(CheckLine::step).toList(),
                        "the check runs write, read back and delete"),
                () -> assertEquals(List.of("get", "delete", "put", "get", "delete"), store.calls,
                        "the leftover is deleted before the write"),
                () -> assertTrue(store.secrets.isEmpty(), "neither leftover nor test entry is left"));
    }

    @Test
    @DisplayName("the value the check writes carries its marker")
    void writtenValueCarriesMarker() {
        check.check(store);

        assertTrue(store.written.getFirst().startsWith(CredentialStoreCheck.MARKER),
                "the written value starts with the marker");
    }

    @Test
    @DisplayName("an entry that appears between the read and a failed write is not deleted")
    void entryAppearingBeforeWriteIsKept() {
        var foreign = Generators.letterStrings(20, 40).next();
        store.appearsBeforeWrite(foreign);
        store.failOn = "put";

        var result = check.check(store);

        assertAll(
                () -> assertFalse(result.passed(), "the failed write fails the check"),
                () -> assertEquals("credential_store_check.write.failed", result.lines().getFirst().messageKey(),
                        "the write line carries its failed key"),
                () -> assertEquals(List.of("get", "put", "get"), store.calls,
                        "the cleanup reads and does not delete"),
                () -> assertEquals(foreign, store.secrets.get(CredentialStoreCheck.ACCOUNT),
                        "the entry of the other writer is kept"));
    }

    @Test
    @DisplayName("a read-back of another writer's value fails and leaves that value in place")
    void foreignValueAfterWriteIsKept() {
        store.replacedAfterWrite(otherValue);

        var result = check.check(store);

        assertAll(
                () -> assertEquals("credential_store_check.read_back.differs", result.lines().get(1).messageKey(),
                        "the read back line carries its differs key"),
                () -> assertEquals(List.of("get", "put", "get", "get"), store.calls,
                        "the cleanup reads and does not delete"),
                () -> assertEquals(otherValue, store.secrets.get(CredentialStoreCheck.ACCOUNT),
                        "the value of the other writer is kept"));
    }

    @Test
    @DisplayName("a failed delete fails the third line with the store's answer")
    void deleteFails() {
        store.failOn = "delete";
        store.failures = 1;

        var result = check.check(store);

        var line = result.lines().get(2);
        assertAll(
                () -> assertFalse(result.passed(), "a failed delete fails the check"),
                () -> assertEquals(Step.DELETE, line.step(), "the failing line is the delete step"),
                () -> assertEquals(Outcome.FAILED, line.outcome(), "the delete line reports a failed outcome"),
                () -> assertEquals("credential_store_check.delete.failed", line.messageKey(),
                        "the delete line carries its failed key"),
                () -> assertEquals("credential_store_locked: delete refused", line.answer(),
                        "the delete line keeps the store's answer"),
                () -> assertEquals(List.of("get", "put", "get", "delete", "get", "delete"), store.calls,
                        "the failed delete reads and tries the delete twice"),
                () -> assertTrue(store.secrets.isEmpty(), "the failed delete leaves no test entry"));
    }

    @Test
    @DisplayName("a delete that finds no entry fails as missing")
    void deleteMissing() {
        store.deleteFinds = false;

        var result = check.check(store);

        assertEquals("credential_store_check.delete.missing", result.lines().get(2).messageKey(),
                "a delete that finds nothing reports missing");
    }

    @Test
    @DisplayName("the test value never appears in a check line")
    void noValueInLines() {
        store.readBack(Optional.of(wrongValue));
        var result = check.check(store);

        var written = store.written.getFirst();
        assertTrue(result.lines().stream().noneMatch(line -> line.toString().contains(written)),
                "no check line contains the test value");
    }

    @Test
    @DisplayName("an unavailable OS store fails the write line with credential_store_unavailable")
    void unavailable() {
        var choice = new CredentialStoreChoice(base, "de.planmarshall.mcp", MachinePaths.Os.LINUX, Map.of(),
                new CredentialStoreChoice.Keyrings() {

                    @Override
                    public SecretStore keychain(String service) {
                        return store;
                    }

                    @Override
                    public Optional<SecretStore> secretService(Path socket, String service) {
                        return Optional.of(store);
                    }
                });

        var result = check.check(choice);

        var line = result.lines().getFirst();
        assertAll(
                () -> assertFalse(result.passed(), "an unavailable store fails the check"),
                () -> assertEquals(1, result.lines().size(), "an unavailable store ends the check at one line"),
                () -> assertEquals("credential_store_check.write.unavailable", line.messageKey(),
                        "an unavailable store reports the write key"),
                () -> assertTrue(line.answer().startsWith("credential_store_unavailable: "),
                        "the answer names the unavailable store code"),
                () -> assertTrue(store.calls.isEmpty(), "no store call happens on an unavailable store"));
    }

    @Test
    @DisplayName("an available OS store of the choice is checked")
    void availableChoice() {
        var choice = new CredentialStoreChoice(base, "de.planmarshall.mcp", MachinePaths.Os.MACOS, Map.of(),
                new CredentialStoreChoice.Keyrings() {

                    @Override
                    public SecretStore keychain(String service) {
                        return store;
                    }

                    @Override
                    public Optional<SecretStore> secretService(Path socket, String service) {
                        return Optional.empty();
                    }
                });

        assertTrue(check.check(choice).passed(), "an available choice passes the check");
    }

    /** A store whose answers are scripted per test. */
    private static final class ScriptedStore implements SecretStore {

        private final Map<String, String> secrets = new TreeMap<>();
        private final List<String> calls = new ArrayList<>();
        private final List<String> written = new ArrayList<>();
        private final AtomicInteger runsInside = new AtomicInteger();
        private final AtomicInteger maxRunsInside = new AtomicInteger();
        private final AtomicInteger storeCalls = new AtomicInteger();
        private final CountDownLatch overlapping = new CountDownLatch(1);
        private final List<String> order = new CopyOnWriteArrayList<>();
        private String failOn = "";
        private int failures = Integer.MAX_VALUE;
        private int succeedFirst;
        private Optional<String> occupied = Optional.empty();
        private Optional<String> readBack = Optional.empty();
        private boolean readBackScripted;
        private boolean putCalled;
        private boolean deleteFinds = true;
        private @Nullable String appearsBeforeWrite;
        private @Nullable String replacedAfterWrite;

        /** @return the most runs that were inside a store call at the same time */
        int maxConcurrentRuns() {
            return maxRunsInside.get();
        }

        /** @return the thread of every store call, in the order the calls were made */
        List<String> callOrder() {
            return List.copyOf(order);
        }

        /** Marks the entry into a store call; the first call waits briefly, so a second run could overlap it. */
        private void enter() {
            order.add(Thread.currentThread().getName());
            maxRunsInside.accumulateAndGet(runsInside.incrementAndGet(), Math::max);
            if (runsInside.get() > 1) {
                overlapping.countDown();
                return;
            }
            if (storeCalls.getAndIncrement() == 0) {
                try {
                    overlapping.await(200, TimeUnit.MILLISECONDS);
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        private void leave() {
            runsInside.decrementAndGet();
        }

        void readBack(Optional<String> answer) {
            readBack = answer;
            readBackScripted = true;
        }

        /** Puts an entry under the check's account, so the check finds it occupied. */
        void occupies(Optional<String> value) {
            value.ifPresent(secret -> secrets.put(CredentialStoreCheck.ACCOUNT, secret));
            occupied = value;
        }

        private void failIfAsked(String operation) {
            calls.add(operation);
            if (!failOn.equals(operation)) {
                return;
            }
            if (succeedFirst > 0) {
                succeedFirst--;
                return;
            }
            if (failures > 0) {
                failures--;
                throw new SecretStoreException(SecretStoreException.Reason.LOCKED, operation + " refused");
            }
        }

        @Override
        public String name() {
            return SECRET_SERVICE;
        }

        /** Lets another writer put that value under the account between the check's read and its write. */
        void appearsBeforeWrite(String value) {
            appearsBeforeWrite = value;
        }

        /** Lets another writer replace the check's entry with that value right after the check wrote it. */
        void replacedAfterWrite(String value) {
            replacedAfterWrite = value;
        }

        @Override
        public void put(CredentialAccount account, String secret) {
            enter();
            try {
                var foreign = appearsBeforeWrite;
                if (foreign != null) {
                    secrets.put(account.account(), foreign);
                    occupied = Optional.of(foreign);
                }
                failIfAsked("put");
                written.add(secret);
                secrets.put(account.account(), secret);
                putCalled = true;
                var replacement = replacedAfterWrite;
                if (replacement != null) {
                    secrets.put(account.account(), replacement);
                }
            } finally {
                leave();
            }
        }

        @Override
        public Optional<String> get(CredentialAccount account) {
            enter();
            try {
                failIfAsked("get");
                if (!putCalled) {
                    return occupied;
                }
                if (readBackScripted) {
                    // the scripted answer is the read-back alone; a later read sees what the store holds
                    readBackScripted = false;
                    return readBack;
                }
                return Optional.ofNullable(secrets.get(account.account()));
            } finally {
                leave();
            }
        }

        @Override
        public boolean delete(CredentialAccount account) {
            enter();
            try {
                failIfAsked("delete");
                var removed = secrets.remove(account.account()) != null;
                return deleteFinds && removed;
            } finally {
                leave();
            }
        }

        @Override
        public List<CredentialAccount> entries() {
            return secrets.keySet().stream().map(CredentialAccount::global).toList();
        }
    }

    @Test
    @DisplayName("two runs of the check are serialised, so their store calls never interleave")
    void twoRunsAreSerialised() throws Exception {
        var results = new CopyOnWriteArrayList<Boolean>();
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(2);
        var runs = List.of(
                new Thread(() -> runOnce(start, results, done)),
                new Thread(() -> runOnce(start, results, done)));
        runs.forEach(Thread::start);
        start.countDown();

        try {
            assertTrue(done.await(5, TimeUnit.SECONDS), "both runs of the check finish");
            var owners = store.callOrder();
            var transitions = IntStream.range(1, owners.size())
                    .filter(index -> !owners.get(index).equals(owners.get(index - 1))).count();
            assertAll(
                    () -> assertEquals(1, store.maxConcurrentRuns(), "two runs never overlap in the store"),
                    () -> assertEquals(2, results.size(), "both runs report their own result"),
                    () -> assertTrue(results.stream().allMatch(Boolean::booleanValue),
                            "both checks report a passing store"),
                    () -> assertEquals(1, transitions,
                            "each run's store calls form one contiguous sequence"));
        } finally {
            for (var run : runs) {
                run.join(TimeUnit.SECONDS.toMillis(5));
            }
        }
    }

    private void runOnce(CountDownLatch start, List<Boolean> results, CountDownLatch done) {
        try {
            start.await();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
        results.add(check.check(store).passed());
        done.countDown();
    }

    @Test
    @DisplayName("the test entry is the fixed global account of PM-MCP")
    void account() {
        assertEquals("credential-store-check", TEST_ENTRY.account(),
                "the test entry is the fixed check account");
    }
}
