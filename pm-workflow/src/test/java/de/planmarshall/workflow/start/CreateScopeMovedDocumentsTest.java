/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.MovedDocuments;
import de.planmarshall.core.store.MovedDocumentsCompletion.Completed;
import de.planmarshall.core.store.MovedDocumentsCompletion.Held;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.workflow.start.CreateScopeFixture.FullStart;
import de.planmarshall.workflow.start.CreateScopeFixture.Stopped;
import de.planmarshall.workflow.start.CreateScopeSequence.Created;

/**
 * The end of a start's document moves in the creation of its plan: the originals go last, after the entry, a stop
 * before that leaves them, and the reconciler of the next start completes the move from the plan's own record.
 * <p>
 * The checkout path of the tracked document and the reconciliation's name are the contract.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The moved documents of a creation")
class CreateScopeMovedDocumentsTest {

    private static final String TRACKED = "docs/tracked.md";

    @TempDir
    Path directory;

    private CreateScopeFixture fixture;
    private FullStart start;
    private Path untracked;
    private Path tracked;
    private RemovalRequest removal;

    @BeforeEach
    void createStart() throws IOException {
        fixture = new CreateScopeFixture(Files.createDirectory(directory.resolve("runtime")));
        start = new FullStart(fixture);
        untracked = original("untracked.md");
        tracked = original("tracked.md");
        fixture.addMovedDocument(start.entryId, untracked, null);
        fixture.addMovedDocument(start.entryId, tracked, TRACKED);
        removal = new RemovalRequest(List.of(new RemovalRequest.Document(TRACKED,
                StoreDigest.of(Files.readAllBytes(tracked)).sha256())));
    }

    private Path original(String name) throws IOException {
        return Files.write(directory.resolve(name), Generators.letterStrings(5, 60).next().getBytes(UTF_8));
    }

    private CreateScopeSequence.Stores stores() {
        ReportSink reports = createNiceMock(ReportSink.class);
        replay(reports);
        return fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()), reports);
    }

    private Optional<MovedDocuments> recorded() {
        return MovedDocuments.of(JournalScope.plan(fixture.base, fixture.projectId, start.planId));
    }

    @Test
    @DisplayName("deletes the untracked original, answers the removal of the tracked one, and the plan holds both")
    void completes() throws Exception {
        var content = Files.readAllBytes(untracked);

        var created = assertInstanceOf(Created.class, new CreateScopeSequence(stores()).run(start.request),
                "The plan should be created");

        assertAll(
                () -> assertEquals(new Completed(removal, List.of(untracked.toString()), List.of()), created.documents(),
                        "The outcome should carry the removal"),
                () -> assertFalse(Files.exists(untracked), "The untracked original should be deleted"),
                () -> assertTrue(Files.exists(tracked), "The tracked original is the landing's"),
                () -> assertArrayEquals(content, Files.readAllBytes(fixture.planDirectory(start.planId)
                        .resolve("sources/documents/2/untracked.md")), "The plan should hold the document"),
                () -> assertEquals(removal, recorded().orElseThrow().removal(),
                        "The tracked one stays recorded for the landing"));
    }

    @Test
    @DisplayName("a stop before the last step leaves both originals, and the next start completes the move once")
    void stoppedAndReconciled() {
        // Steps: new scope, capture ref, epic row, lesson claim, entry; the originals come after step 4
        var stopped = fixture.stoppedAfter(stores(), 4);

        assertThrows(Stopped.class, () -> stopped.run(start.request), "The order should stop before the originals");
        var leftAfterTheStop = Files.exists(untracked) && Files.exists(tracked);
        var applied = fixture.restart(CreateScopeFixture.refsIn(new HashMap<>()), start.planId);
        var again = fixture.restart(CreateScopeFixture.refsIn(new HashMap<>()), start.planId);

        assertAll(
                () -> assertTrue(leftAfterTheStop, "A stop should leave every original"),
                () -> assertTrue(applied.contains(CreateScopeFixture.movedDocuments()),
                        "The next start should complete the move"),
                () -> assertFalse(again.contains(CreateScopeFixture.movedDocuments()),
                        "A further start should have nothing to complete"),
                () -> assertFalse(Files.exists(untracked), "The untracked original should be deleted then"),
                () -> assertTrue(Files.exists(tracked), "The tracked original should still exist"),
                () -> assertEquals(removal, recorded().orElseThrow().removal(),
                        "The removal should be readable from the plan"));
    }

    @Test
    @DisplayName("a broken record is logged, keeps the originals, and the reconciliation goes on")
    void brokenRecord() throws Exception {
        var stopped = fixture.stoppedAfter(stores(), 4);
        assertThrows(Stopped.class, () -> stopped.run(start.request), "The order should stop before the originals");
        Files.writeString(fixture.planDirectory(start.planId).resolve(MovedDocuments.FILE_NAME), "{");

        var applied = fixture.restart(CreateScopeFixture.refsIn(new HashMap<>()), start.planId);

        assertAll(
                () -> assertFalse(applied.contains(CreateScopeFixture.movedDocuments()), "No move should be completed"),
                () -> assertTrue(Files.exists(untracked), "The original should stay where it was"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
    }

    @Test
    @DisplayName("an entry kept because it gained a source keeps every original, also at the next start")
    void entryKept() throws Exception {
        var gained = fixture.createLesson();
        var sequence = new CreateScopeSequence(stores(), step -> {
            if (step == 0) {
                fixture.addLessonSource(start.entryId, gained);
            }
        });

        var created = assertInstanceOf(Created.class, sequence.run(start.request), "The plan should be created");
        var applied = fixture.restart(CreateScopeFixture.refsIn(new HashMap<>()), start.planId);

        assertAll(
                () -> assertEquals(new Held(Held.Cause.ENTRY_EXISTS), created.documents(), "The move should wait"),
                () -> assertFalse(applied.contains(CreateScopeFixture.movedDocuments()),
                        "The next start should wait as well"),
                () -> assertTrue(Files.exists(untracked), "No original goes while the entry exists"));
    }
}
