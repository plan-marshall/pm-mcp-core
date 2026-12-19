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
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic's machine-side identity record {@code epics/<epic_id>/identity.json} (Store Schemas § Epic &amp; Change
 * Ledger Records): the mark round-trips through the epic scope transaction and its digest sidecar, an older record
 * without the mark reads as absent, and an unreadable or partial mark is refused.
 */
@EnableGeneratorController
@DisplayName("Epic identity store")
class EpicIdentityStoreTest {

    private static final Instant BASE_TIME = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(BASE_TIME, ZoneOffset.UTC);

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private JournalScope scope;
    private RecordingLockManager locks;
    private AuditSink auditSink;
    private EpicIdentityStore store;

    @BeforeEach
    void createStore() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        scope = JournalScope.epic(base, project, epicId);
        Files.createDirectories(scope.pathBase());
        locks = new RecordingLockManager();
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        store = new EpicIdentityStore(scope, locks, auditSink, CLOCK);
    }

    /** The file derived from the machine store layout of the specification, never from the store under test. */
    private Path file() {
        return base.toAbsolutePath().normalize().resolve("projects").resolve(project).resolve("epics").resolve(epicId)
                .resolve("identity.json");
    }

    @Test
    @DisplayName("an absent record reads as empty")
    void absentReadsEmpty() {
        assertAll("an absent identity record",
                () -> assertEquals(Optional.empty(), store.read(), "An absent record should read as empty"),
                () -> assertEquals(file(), store.store(), "The store should name the identity file"));
    }

    @Test
    @DisplayName("a mark round-trips and resumes after a simulated restart")
    void roundTripsAndResumesAfterARestart() {
        var identity = new EpicIdentity(new EpicMark("IM", EpicColour.TONE_2));

        store.write(identity);

        var restarted = new EpicIdentityStore(scope, locks, auditSink, CLOCK);
        assertAll("the restarted epic identity store",
                () -> assertEquals(Optional.of(identity), restarted.read(),
                        "The restarted store should read the mark back"),
                () -> assertTrue(Files.exists(file()), "The identity file should exist after the write"),
                () -> assertTrue(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("identity.json"),
                        "The epic scope digest should cover the identity record"));
    }

    @Test
    @DisplayName("a rewrite replaces the previous mark")
    void rewriteReplaces() {
        store.write(new EpicIdentity(new EpicMark("IM", EpicColour.TONE_1)));
        var next = new EpicIdentity(new EpicMark("I2", EpicColour.INDIGO));

        store.write(next);

        assertEquals(Optional.of(next), store.read(), "The rewritten mark should be the one read");
    }

    @Test
    @DisplayName("an older record without the mark members reads with no mark")
    void olderRecordReadsWithoutMark() throws Exception {
        Files.writeString(file(), "{\"format_version\":1}", UTF_8);

        var identity = store.read().orElseThrow();

        assertAll("the older epic identity record",
                () -> assertNull(identity.mark(), "An older epic record should read with no mark"),
                () -> assertEquals("{\"format_version\":1}", Files.readString(file(), UTF_8),
                        "The older record should stay unchanged"),
                () -> assertEquals("{\"format_version\":1}", new String(EpicIdentityCodec.write(identity), UTF_8),
                        "The older record should write back byte for byte"));
    }

    @Test
    @DisplayName("a written record without a mark carries the format version only")
    void emptyRecordWritesFormatVersionOnly() throws Exception {
        store.write(new EpicIdentity(null));

        assertEquals("{\"format_version\":1}", Files.readString(file(), UTF_8),
                "A record without a mark should write no mark members");
    }

    @Test
    @DisplayName("an unreadable record is refused, never read as empty")
    void unreadableRecordIsRefused() throws Exception {
        Files.writeString(file(), "{}", UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.read(),
                "An unreadable identity record should be refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(),
                "The refusal should report an unreadable document");
    }

    @Test
    @DisplayName("a partial or invalid mark is refused as unreadable")
    void partialOrInvalidMarkRefused() throws Exception {
        Files.writeString(file(), "{\"format_version\":1,\"letters\":\"IM\"}", UTF_8);
        var partial = assertThrows(StoreRefusal.class, () -> store.read(),
                "Letters without a colour should be refused");
        Files.writeString(file(), "{\"format_version\":1,\"letters\":\"IM\",\"colour\":\"tone:7\"}", UTF_8);
        var badColour = assertThrows(StoreRefusal.class, () -> store.read(),
                "A tone above six should be refused");
        Files.writeString(file(), "{\"format_version\":1,\"letters\":\"im\",\"colour\":\"tone:1\"}", UTF_8);
        var badLetters = assertThrows(StoreRefusal.class, () -> store.read(),
                "Lower-case letters should be refused");

        assertAll("the invalid epic identity documents",
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, partial.outcome(),
                        "A partial mark should be unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, badColour.outcome(),
                        "An invalid colour should be unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, badLetters.outcome(),
                        "Invalid letters should be unreadable"));
    }

    @Test
    @DisplayName("the store refuses a scope that is not an epic scope")
    void refusesAnotherScope() {
        var workspace = JournalScope.workspace(base, project);

        assertThrows(IllegalArgumentException.class,
                () -> new EpicIdentityStore(workspace, locks, auditSink, CLOCK),
                "A non-epic scope should be refused by the store");
    }
}
