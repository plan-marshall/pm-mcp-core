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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.EpicQueueRow.Held;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The resume anchor renders the sections the specification states — the rows by partition and status, the held rows, the
 * prerequisites and the last landing — from the queue rows and the header, is byte-stable on a second regeneration of an
 * unchanged ledger, and refuses with the row file named when a queue row is unreadable, writing nothing then.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Resume anchor")
class ResumeAnchorTest {

    private static final Instant STAGED = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-13T00:00:00Z");

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private Path ledgerDirectory;
    private LockKey epicLock;
    private RecordingLockManager locks;
    private ResumeAnchor anchor;

    @BeforeEach
    void createAnchor() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        ledgerDirectory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, project, epicId);
        locks = new RecordingLockManager();
        anchor = new ResumeAnchor(ledgerDirectory, epicLock, locks);
        writeHeader();
    }

    private void writeHeader() throws IOException {
        var header = EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("the epic of the anchor")
                .createdAt(STAGED)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(1)
                .autoStart(false)
                .overlapMaxFiles(0)
                .lifecycle(EpicHeader.Lifecycle.ACTIVE)
                .build();
        Files.write(ledgerDirectory.resolve("epic.json"), EpicHeaderCodec.write(header));
    }

    private EpicQueueRow stage(String planId, Status status) {
        var template = CoreGenerators.epicQueueRows().next();
        var store = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        return store.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal(template.ordinal())
                .position(position)
                .workstreamId(template.workstreamId())
                .status(status)
                .held(template.held())
                .prerequisites(template.prerequisites())
                .declaredSurface(template.declaredSurface())
                .specSection(template.specSection())
                .doneWhen(template.doneWhen())
                .intake(template.intake())
                .followUp(template.followUp())
                .disposition(template.disposition())
                .stagedAt(STAGED)
                .startedAt(status == Status.STAGED ? null : STAGED)
                .updatedAt(STAGED)
                .build());
    }

    @Test
    @DisplayName("the anchor renders every partition and status of the rows")
    void rendersEveryPartition() throws Exception {
        stage("plan-live", Status.RUNNING);
        stage("plan-parked", Status.PARKED);
        stage("plan-merged", Status.MERGED);
        stage("plan-cancelled", Status.CANCELLED);

        var anchorText = new String(anchor.render(), UTF_8);

        assertAll("the partitions",
                () -> assertTrue(anchorText.contains("# Resume anchor: the epic of the anchor"),
                        "the anchor names the epic's title"),
                () -> assertTrue(anchorText.contains("### live"), "the live partition is rendered"),
                () -> assertTrue(anchorText.contains("### terminal.shipped"), "the shipped partition is rendered"),
                () -> assertTrue(anchorText.contains("### terminal.closed_unshipped"),
                        "the closed partition is rendered"),
                () -> assertTrue(anchorText.contains("plan-live"), "the live row is rendered"),
                () -> assertTrue(anchorText.contains("plan-merged"), "the shipped row is rendered"),
                () -> assertTrue(anchorText.contains("plan-cancelled"), "the closed row is rendered"));
    }

    @Test
    @DisplayName("the held rows are rendered with their reason")
    void rendersHeldRows() {
        var row = stage("plan-held", Status.PARKED);
        new EpicQueueStore(ledgerDirectory, epicLock, locks)
                .replace(row.withHeld(new Held("operator_parked", LATER), LATER));

        var anchorText = new String(anchor.render(), UTF_8);

        assertAll("the held rows",
                () -> assertTrue(anchorText.contains("## The held rows"), "the section is rendered"),
                () -> assertTrue(anchorText.contains("operator_parked"), "the reason is rendered"),
                () -> assertTrue(anchorText.contains(LATER.toString()), "the instant is rendered"));
    }

    @Test
    @DisplayName("the prerequisites and the last landing are rendered")
    void rendersPrerequisitesAndLastLanding() {
        var blocked = stage("plan-blocked", Status.STAGED);
        new EpicQueueStore(ledgerDirectory, epicLock, locks)
                .replace(blocked.withStaging(List.of("plan-first"), blocked.declaredSurface(), STAGED));
        stage("plan-first", Status.MERGED);
        stage("plan-later", Status.COMPLETED);

        var anchorText = new String(anchor.render(), UTF_8);
        var lastLanding = anchorText.substring(anchorText.indexOf("## The last landing"));

        assertAll("the prerequisites",
                () -> assertTrue(anchorText.contains("## The prerequisites"), "the section is rendered"),
                () -> assertTrue(anchorText.contains("plan-blocked waits on plan-first"),
                        "the prerequisite is rendered"),
                () -> assertTrue(anchorText.contains("## The last landing"), "the last landing is rendered"),
                () -> assertTrue(lastLanding.contains("plan-later"), "the latest landing is the one rendered"),
                () -> assertFalse(lastLanding.contains("plan-first"), "an older landing is not the last one"));
    }

    @Test
    @DisplayName("a second regeneration of an unchanged ledger writes the same bytes")
    void regenerationIsByteStable() throws Exception {
        stage("plan-live", Status.RUNNING);
        stage("plan-merged", Status.MERGED);

        anchor.regenerate();
        var first = Files.readAllBytes(anchor.file());
        anchor.regenerate();

        assertArrayEquals(first, Files.readAllBytes(anchor.file()),
                "the second regeneration writes the same bytes");
    }

    @Test
    @DisplayName("an unreadable queue row refuses the anchor with the row file named")
    void unreadableRowRefuses() throws Exception {
        stage("plan-ok", Status.RUNNING);
        anchor.regenerate();
        var before = Files.readAllBytes(anchor.file());
        var torn = ledgerDirectory.resolve("queue").resolve("plan-torn.json");
        Files.writeString(torn, "not a row", UTF_8);

        var refusal = assertThrows(StoreRefusal.class, anchor::regenerate,
                "an unreadable row refuses the regeneration");

        assertAll("the refusal",
                () -> assertTrue(refusal.getMessage().contains("plan-torn.json"),
                        "the refusal names the unreadable row file"),
                () -> assertArrayEquals(before, Files.readAllBytes(anchor.file()),
                        "the anchor file is untouched"));
    }

    @Test
    @DisplayName("the anchor is written under the epic lock")
    void writesUnderTheEpicLock() {
        locks.reset();

        anchor.regenerate();

        assertEquals(List.of(epicLock), locks.acquisitions(), "the write takes the epic lock");
    }
}
