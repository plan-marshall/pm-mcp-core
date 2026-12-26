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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.ScopeEnd.Channel;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The record of a project's open release (PM-MIG-5): what the operator gave the act, kept in the project store from the
 * write of {@code released_at} until its last end. The member names are the contract of the file; the values are
 * generated.
 */
@EnableGeneratorController
@DisplayName("The record of an open release")
class ReleaseRecordTest {

    // the contract: a device id of the web channel follows the grammar of the paired devices
    private static final String DEVICE = "dev-0123456789ab";

    // the contract: the ids are kept as they are, whatever their kind
    private static final List<ReleaseRecord.Ending> ENDING = List.of(
            new ReleaseRecord.Ending(ReleaseRecord.Kind.PLAN, "plan-a"),
            new ReleaseRecord.Ending(ReleaseRecord.Kind.EPIC, "epic-a"),
            new ReleaseRecord.Ending(ReleaseRecord.Kind.ENTRY, "ent-0000000000000001"));

    @TempDir
    Path base;

    private RecordingLockManager locks;
    private ProjectStore store;
    private ReleaseRecord release;

    @BeforeEach
    void createStore() throws Exception {
        locks = new RecordingLockManager();
        store = new ProjectStore(base, "project-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(store.root());
        release = new ReleaseRecord(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()),
                CoreGenerators.punctuatedTexts(3, 60).next(), Channel.CLI, null, List.of());
    }

    private <T> T locked(Function<LockTransaction, T> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey());
            return work.apply(transaction);
        }
    }

    @Test
    @DisplayName("is read back as it was opened, on both channels, and is gone once the release is closed")
    void roundTrip() {
        var fromTheWeb = new ReleaseRecord(release.releasedAt(), release.reason(), Channel.WEB, DEVICE, ENDING);
        var before = store.openRelease();

        var opened = locked(transaction -> store.openRelease(transaction, release));
        var read = store.openRelease();
        locked(transaction -> store.openRelease(transaction, fromTheWeb));
        var readFromTheWeb = store.openRelease();
        var closed = locked(store::closeRelease);
        var closedAgain = locked(store::closeRelease);

        assertAll(
                () -> assertEquals(Optional.empty(), before, "no release is open at the start"),
                () -> assertTrue(opened, "the record is written into the store"),
                () -> assertEquals(Optional.of(release), read, "the act is read back whole"),
                () -> assertEquals(Optional.of(fromTheWeb), readFromTheWeb, "the device and the items are read back"),
                () -> assertTrue(closed, "closing removes the record"),
                () -> assertFalse(closedAgain, "a closed release has nothing to remove"),
                () -> assertEquals(Optional.empty(), store.openRelease(), "no release is open at the end"));
    }

    @Test
    @DisplayName("creates no store for a project that has none")
    void createsNoStore() {
        var absent = new ProjectStore(base, "absent-" + CoreGenerators.lowerCaseWords(3, 12).next());

        final boolean opened;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(absent.lockKey());
            opened = absent.openRelease(transaction, release);
        }

        assertAll(
                () -> assertFalse(opened, "nothing is written without a store"),
                () -> assertFalse(Files.exists(absent.root()), "the store directory stays absent"));
    }

    @Test
    @DisplayName("is written and removed under the workspace lock only")
    void needsTheWorkspaceLock() {
        try (var transaction = locks.openTransaction()) {
            assertAll(
                    () -> assertThrows(InternalFaultException.class, () -> store.openRelease(transaction, release),
                            "opening needs the workspace lock"),
                    () -> assertThrows(InternalFaultException.class, () -> store.closeRelease(transaction),
                            "closing needs the workspace lock"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{",
            "{\"format_version\":2}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\"over\",\"channel\":\"cli\"}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\"over\",\"channel\":\"fax\","
                    + "\"device_id\":null,\"ending\":[]}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\" \",\"channel\":\"cli\","
                    + "\"device_id\":null,\"ending\":[]}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\"over\",\"channel\":\"cli\","
                    + "\"device_id\":null,\"ending\":[],\"more\":1}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\"over\",\"channel\":\"cli\","
                    + "\"device_id\":null}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\"over\",\"channel\":\"cli\","
                    + "\"device_id\":null,\"ending\":[{\"kind\":\"job\",\"id\":\"b-1\"}]}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\"over\",\"channel\":\"cli\","
                    + "\"device_id\":null,\"ending\":[{\"kind\":\"plan\",\"id\":\"a\",\"more\":\"b\"}]}",
            "{\"format_version\":1,\"released_at\":\"2026-12-26T10:00:00Z\",\"reason\":\"over\",\"channel\":\"cli\","
                    + "\"device_id\":null,\"ending\":[{\"kind\":\"plan\"}]}"})
    @DisplayName("is refused when it is no whole record of this version")
    void refusesAnotherDocument(String document) throws Exception {
        Files.write(store.root().resolve(ReleaseRecord.FILE_NAME), document.getBytes(StandardCharsets.UTF_8));

        assertThrows(StoreRefusal.class, () -> store.openRelease(), "the document is refused by the store");
    }

    @Test
    @DisplayName("needs a reason, and names a device on the web channel only")
    void validatesTheAct() {
        var at = release.releasedAt();
        var reason = release.reason();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ReleaseRecord(at, " ", Channel.CLI, null, ENDING),
                        "a blank reason is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ReleaseRecord(at, reason, Channel.CLI, DEVICE, ENDING),
                        "a device on the terminal client is refused"));
    }
}
