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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingCodec;
import de.planmarshall.core.spi.ArchivedFindingsReader.Plan;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link ArchivedFindingsStoreReader} over {@code PLAN-CL-15}'s archive layout: the findings ledger of each
 * {@code archive/<plan_id>/} directory is read through the strict findings codec, an unreadable or refused ledger names
 * the plan instead of handing a partial history, and a missing archive is empty.
 */
// The plan-id fixture pattern and the archive directory name are contract literals of these tests.
@EnableGeneratorController
@DisplayName("Archived findings store reader")
class ArchivedFindingsStoreReaderTest {

    @TempDir
    Path base;

    private ProjectStore store;

    @BeforeEach
    void createStore() {
        store = new ProjectStore(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next());
    }

    private String planId(int index) {
        return "plan-" + index + "-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private Path archiveDirectory() {
        return store.directory(ProjectStore.Directory.ARCHIVE);
    }

    private Path planDirectory(String planId) throws IOException {
        var directory = archiveDirectory().resolve(planId);
        Files.createDirectories(directory);
        return directory;
    }

    private void writeFindings(String planId, Finding... findings) throws IOException {
        var ledger = planDirectory(planId).resolve(FindingLedger.FILE_NAME);
        var lines = new StringBuilder();
        for (var finding : findings) {
            lines.append(new String(FindingCodec.write(finding), StandardCharsets.UTF_8)).append('\n');
        }
        Files.writeString(ledger, lines.toString(), StandardCharsets.UTF_8);
    }

    @Nested
    @DisplayName("Reading the archived plans")
    class Reading {

        @Test
        @DisplayName("a directory outside the plan-id grammar is skipped, never loaded as a plan")
        void nonPlanDirectoryIsSkipped() throws Exception {
            var goodPlan = planId(1);
            var goodFinding = CoreGenerators.findings().next();
            writeFindings(goodPlan, goodFinding);
            var notPlan = Files.createDirectories(archiveDirectory().resolve("backup.copy"));
            Files.writeString(notPlan.resolve(FindingLedger.FILE_NAME), "{}\n", StandardCharsets.UTF_8);

            var archive = new ArchivedFindingsStoreReader(store).readArchive();

            assertAll(
                    () -> assertEquals(List.of(goodPlan),
                            archive.plans().stream().map(Plan::planId).toList(),
                            "the readable plan is still returned beside the skipped entry"),
                    () -> assertEquals(List.of(goodFinding), archive.plans().getFirst().findings(),
                            "the readable plan keeps its findings"),
                    () -> assertTrue(archive.unreadable().isEmpty(),
                            "a non-plan directory name is skipped, not named unreadable"));
        }

        @Test
        @DisplayName("every archived plan's findings are read in plan id order")
        void archivedPlansAreReadInPlanIdOrder() throws Exception {
            var firstPlan = planId(1);
            var secondPlan = planId(2);
            var emptyPlan = planId(3);
            var firstFindings = new Finding[]{CoreGenerators.findings().next(), CoreGenerators.findings().next()};
            var secondFindings = new Finding[]{CoreGenerators.findings().next()};
            writeFindings(secondPlan, secondFindings);
            writeFindings(firstPlan, firstFindings);
            planDirectory(emptyPlan);
            Files.writeString(archiveDirectory().resolve("stray-file"), "no plan",
                    StandardCharsets.UTF_8);

            var archive = new ArchivedFindingsStoreReader(store).readArchive();

            assertAll(
                    () -> assertEquals(List.of(firstPlan, secondPlan, emptyPlan),
                            archive.plans().stream().map(Plan::planId).toList(),
                            "the plans are listed in archive order"),
                    () -> assertEquals(List.of(firstFindings), archive.plans().getFirst().findings(),
                            "a plan's findings are read through the codec"),
                    () -> assertEquals(List.of(secondFindings), archive.plans().get(1).findings(),
                            "the second plan's findings are read"),
                    () -> assertTrue(archive.plans().get(2).findings().isEmpty(),
                            "a plan without a ledger holds no findings"),
                    () -> assertTrue(archive.plans().stream().allMatch(plan -> plan.roundRecords().isEmpty()),
                            "the reader answers no round record yet"),
                    () -> assertTrue(archive.unreadable().isEmpty(), "a readable archive names none unreadable"));
        }
    }

    @Nested
    @DisplayName("Unreadable archives")
    class Unreadable {

        @Test
        @DisplayName("a refused ledger line, an unreadable ledger or a torn tail names the plan and drops its findings")
        void unreadableLedgersNameTheirPlans() throws Exception {
            var goodPlan = planId(1);
            var refusedPlan = planId(2);
            var blockedPlan = planId(3);
            var tornPlan = planId(4);
            var goodFinding = CoreGenerators.findings().next();
            writeFindings(goodPlan, goodFinding);
            Files.writeString(planDirectory(refusedPlan).resolve(FindingLedger.FILE_NAME),
                    "{not-json}\n", StandardCharsets.UTF_8);
            var blocked = planDirectory(blockedPlan);
            Files.createDirectories(blocked.resolve(FindingLedger.FILE_NAME));
            Files.write(planDirectory(tornPlan).resolve(FindingLedger.FILE_NAME),
                    FindingCodec.write(CoreGenerators.findings().next()));

            var archive = new ArchivedFindingsStoreReader(store).readArchive();

            assertAll(
                    () -> assertEquals(List.of(goodPlan),
                            archive.plans().stream().map(Plan::planId).toList(),
                            "only the readable plan contributes findings"),
                    () -> assertEquals(List.of(goodFinding), archive.plans().getFirst().findings(),
                            "the readable plan keeps its findings"),
                    () -> assertEquals(List.of(refusedPlan, blockedPlan, tornPlan), archive.unreadable(),
                            "each unreadable or torn plan is named by its id"));
        }

        @Test
        @DisplayName("a symbolic link or an oversized findings ledger names the plan and reads nothing")
        void linkedOrOversizedLedgerIsRefused() throws Exception {
            var outside = Files.createTempFile(base, "outside-findings", ".jsonl");
            var line = new String(FindingCodec.write(CoreGenerators.findings().next()), StandardCharsets.UTF_8)
                    + "\n";
            Files.writeString(outside, line, StandardCharsets.UTF_8);
            var linkedPlan = planId(1);
            var linkedDirectory = planDirectory(linkedPlan);
            Files.createSymbolicLink(linkedDirectory.resolve(FindingLedger.FILE_NAME), outside);
            var oversizedPlan = planId(2);
            var ledger = planDirectory(oversizedPlan).resolve(FindingLedger.FILE_NAME);
            try (var file = new RandomAccessFile(ledger.toFile(), "rw")) {
                file.setLength(ArchivedFindingsStoreReader.MAX_LEDGER_BYTES + 1);
            }

            var archive = new ArchivedFindingsStoreReader(store).readArchive();

            assertAll(
                    () -> assertTrue(archive.plans().isEmpty(), "neither ledger is read"),
                    () -> assertEquals(List.of(linkedPlan, oversizedPlan), archive.unreadable(),
                            "both plans are named unreadable"));
        }

        @Test
        @DisplayName("attribute-read and directory-iteration faults name the archive or the plan unreadable")
        void attributeAndIterationFaultsAreUnreadable() throws Exception {
            var archiveDirectory = Files.createDirectories(archiveDirectory());
            var plan = planDirectory(planId(1));
            var archiveUnreadable = new ArrayList<String>();
            var planUnreadable = new ArrayList<String>();

            var failedAttributes = ArchivedFindingsStoreReader.entries(archiveDirectory, archiveUnreadable,
                    path -> {
                        throw new IOException("attribute read failed");
                    }, path -> List.of());
            var failedIteration = ArchivedFindingsStoreReader.entries(archiveDirectory, archiveUnreadable,
                    path -> Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS),
                    path -> {
                        throw new DirectoryIteratorException(new IOException("iteration failed"));
                    });
            var failedPlanAttributes = new ArchivedFindingsStoreReader(store).readPlan(plan, planUnreadable,
                    path -> {
                        throw new IOException("plan attribute read failed");
                    });

            assertAll(
                    () -> assertTrue(failedAttributes.isEmpty(), "a failed attribute read lists no entry"),
                    () -> assertTrue(failedIteration.isEmpty(), "a failed directory iteration lists no entry"),
                    () -> assertTrue(failedPlanAttributes.isEmpty(), "a failed plan attribute read reads no plan"),
                    () -> assertEquals(
                            List.of(ArchivedFindingsStoreReader.ARCHIVE_NAME,
                                    ArchivedFindingsStoreReader.ARCHIVE_NAME),
                            archiveUnreadable, "each archive fault names the archive unreadable"),
                    () -> assertEquals(List.of(plan.getFileName().toString()), planUnreadable,
                            "a failed plan attribute read names the plan"));
        }
    }

    @Nested
    @DisplayName("The archive root")
    class ArchiveRoot {

        @Test
        @DisplayName("a missing archive directory is an empty archive, not an unreadable one")
        void missingArchiveIsEmpty() {
            var archive = new ArchivedFindingsStoreReader(store).readArchive();

            assertAll(
                    () -> assertTrue(archive.plans().isEmpty(), "a missing archive holds no plans"),
                    () -> assertTrue(archive.unreadable().isEmpty(), "a missing archive names nothing unreadable"));
        }

        @Test
        @DisplayName("an archive root that is no directory or cannot be listed is named unreadable")
        void unreadableArchiveRootIsNamed() throws Exception {
            Files.createDirectories(archiveDirectory().getParent());
            Files.writeString(archiveDirectory(), "not a directory", StandardCharsets.UTF_8);

            var archive = new ArchivedFindingsStoreReader(store).readArchive();

            assertAll(
                    () -> assertTrue(archive.plans().isEmpty(), "a file archive root holds no plans"),
                    () -> assertEquals(List.of(ArchivedFindingsStoreReader.ARCHIVE_NAME), archive.unreadable(),
                            "the archive root is named unreadable"));
        }

        @Test
        @DisplayName("a symbolic link at the archive root or a plan entry is named unreadable")
        void symbolicLinksAreNotFollowed() throws Exception {
            var outside = Files.createDirectories(base.resolve("outside"));
            var plansDirectory = Files.createDirectories(store.directory(ProjectStore.Directory.PLANS));
            assertTrue(Files.exists(plansDirectory), "the project store directory exists");
            Files.createSymbolicLink(archiveDirectory(), outside);

            var linkedRoot = new ArchivedFindingsStoreReader(store).readArchive();

            Files.delete(archiveDirectory());
            Files.createDirectories(archiveDirectory());
            var linkedPlanId = planId(1);
            Files.createSymbolicLink(archiveDirectory().resolve(linkedPlanId), outside);

            var linkedPlan = new ArchivedFindingsStoreReader(store).readArchive();

            assertAll(
                    () -> assertEquals(List.of(ArchivedFindingsStoreReader.ARCHIVE_NAME), linkedRoot.unreadable(),
                            "a linked archive root is named unreadable"),
                    () -> assertTrue(linkedRoot.plans().isEmpty(), "a linked archive root is not followed"),
                    () -> assertEquals(List.of(linkedPlanId), linkedPlan.unreadable(),
                            "a linked plan entry is named unreadable"),
                    () -> assertTrue(linkedPlan.plans().isEmpty(), "a linked plan entry is not read"));
        }
    }
}
