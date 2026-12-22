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

import static de.planmarshall.core.store.OutlineFixtures.revision;
import static de.planmarshall.core.store.OutlineFixtures.valid;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

@EnableGeneratorController
@DisplayName("Outline store file")
class OutlineStoreFileTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope scope;

    private OutlineStoreFile file;

    private RecordingLockManager locks;

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(3, 20).next(),
                "plan-" + CoreGenerators.lowerCaseWords(3, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        file = new OutlineStoreFile(scope);
        locks = new RecordingLockManager();
    }

    @Test
    @DisplayName("the first revision of an outline moves no deliverable; with none moved it is accepted")
    void firstRevisionMovesNothing() {
        var first = revision(1, valid());
        var moved = Map.of(2, OutlineStore.DeliveryStatus.DEFERRED);

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope,
                    AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)), CLOCK);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> file.accept(write, first, moved),
                            "a moved deliverable on the first write is refused"),
                    () -> assertFalse(Files.exists(scope.resolve(OutlineStoreFile.STORE_PATH)),
                            "the refused write stages no outline"),
                    () -> assertTrue(file.accept(write, first, Map.of()).active(2),
                            "the first revision keeps every deliverable active"));
        }
    }
}
