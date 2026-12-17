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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link PlanArchiveRecovery} archives every ended plan left under {@code plans/} after a crash and reports a plan
 * present under both directories, and an ended plan whose transaction journal is still open, as a fault naming its id,
 * never arbitrating it (PM-WF-13; R14). Candidates come from positive evidence only: an identifier for a name and a
 * status present.
 */
@EnableGeneratorController
@DisplayName("Plan archive recovery")
class PlanArchiveRecoveryTest {

    @TempDir
    Path base;

    private ProjectStore store;
    private RecordingLockManager locks;

    @BeforeEach
    void createStore() {
        store = new ProjectStore(base, "project-" + CoreGenerators.lowerCaseWords(3, 12).next());
        locks = new RecordingLockManager();
    }

    private String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private Path plans() {
        return store.directory(ProjectStore.Directory.PLANS);
    }

    private Path archive(String planId) {
        return store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
    }

    @Test
    @DisplayName("an ended plan left under plans/ is archived by the pass")
    void endedPlanArchived() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeEndedPlan(store, planId);

        var outcome = PlanArchiveRecovery.recover(locks, store);

        assertAll("the pass",
                () -> assertEquals(new PlanArchiveRecovery.Done(List.of(planId)), outcome,
                        "the ended plan must be archived"),
                () -> assertTrue(Files.exists(archive(planId).resolve("mcp/status.json")),
                        "the archive must hold the status"),
                () -> assertFalse(Files.exists(plans().resolve(planId)), "the live directory must be gone"));
    }

    @Test
    @DisplayName("a running plan is left in place, the matched control of a plan that is not archived")
    void runningPlanStays() throws Exception {
        var running = planId();
        PlanArchiveFixtures.writeStatus(store, running, "phase-5-execute", null);

        var outcome = PlanArchiveRecovery.recover(locks, store);

        assertAll("the running plan",
                () -> assertEquals(new PlanArchiveRecovery.Done(List.of()), outcome,
                        "a running plan must not be archived"),
                () -> assertTrue(Files.exists(plans().resolve(running).resolve("mcp/status.json")),
                        "the running plan must stay under plans/"),
                () -> assertFalse(Files.exists(archive(running)), "nothing may reach the archive"));
    }

    @Test
    @DisplayName("an ended plan with an open journal is a fault naming it on every pass, and is not moved")
    void journalOpenStays() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeEndedPlan(store, planId);
        var journal = store.planScope(planId).journalFile();
        Files.writeString(journal, "{}", StandardCharsets.UTF_8);

        var first = PlanArchiveRecovery.recover(locks, store);
        var second = PlanArchiveRecovery.recover(locks, store);

        var faulted = assertInstanceOf(PlanArchiveRecovery.Faulted.class, first,
                "a retained journal must be a fault, never silence");
        assertAll("the retained journal",
                () -> assertEquals(List.of(), faulted.archived(), "nothing may be archived"),
                () -> assertTrue(faulted.faults().stream().allMatch(fault -> fault.contains(planId)),
                        "the fault must name the plan id"),
                () -> assertTrue(faulted.faults().stream().allMatch(fault -> fault.contains("journal")),
                        "the fault must name the retained journal"),
                () -> assertEquals(faulted, second, "the second pass must report the same fault"),
                () -> assertTrue(Files.exists(plans().resolve(planId)), "the plan must stay under plans/"),
                () -> assertFalse(Files.exists(archive(planId)), "nothing may reach the archive"));
    }

    @Test
    @DisplayName("a plan whose journal was healed is archived and named by no fault, the matched control")
    void journalHealedIsArchived() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeEndedPlan(store, planId);
        var journal = store.planScope(planId).journalFile();
        Files.writeString(journal, "{}", StandardCharsets.UTF_8);
        PlanArchiveRecovery.recover(locks, store);
        Files.delete(journal);

        var outcome = PlanArchiveRecovery.recover(locks, store);

        assertAll("the healed journal",
                () -> assertEquals(new PlanArchiveRecovery.Done(List.of(planId)), outcome,
                        "a healed journal must let the plan be archived"),
                () -> assertTrue(Files.exists(archive(planId).resolve("mcp/status.json")),
                        "the archive must hold the healed plan"),
                () -> assertFalse(Files.exists(plans().resolve(planId)), "the live directory must be gone"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a plans directory that cannot be listed is a fault with nothing archived")
    void unsearchablePlansDirectoryIsAFault() throws Exception {
        Files.createDirectories(plans());
        Files.setPosixFilePermissions(plans(), PosixFilePermissions.fromString("---------"));
        PlanArchiveRecovery.Outcome outcome;
        try {
            assumeFalse(Files.isReadable(plans()), "this user reads a directory without the read permission");
            outcome = PlanArchiveRecovery.recover(locks, store);
        } finally {
            Files.setPosixFilePermissions(plans(), PosixFilePermissions.fromString("rwx------"));
        }

        var faulted = assertInstanceOf(PlanArchiveRecovery.Faulted.class, outcome,
                "an unsearchable plans directory is a fault");
        assertAll("the unsearchable plans directory",
                () -> assertEquals(List.of(), faulted.archived(), "nothing may be archived"),
                () -> assertFalse(faulted.faults().isEmpty(), "the fault must be reported"),
                () -> assertTrue(faulted.faults().stream().allMatch(fault -> fault.contains("plans")),
                        "the fault must name the plans directory"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a plans directory without search permission is a fault with nothing archived")
    void plansWithoutSearchPermissionIsAFault() throws Exception {
        Files.createDirectories(plans().resolve(planId()));
        Files.setPosixFilePermissions(plans(), PosixFilePermissions.fromString("r--------"));
        PlanArchiveRecovery.Outcome outcome;
        try {
            assumeFalse(Files.isExecutable(plans()), "runs with directory search bypass");
            outcome = PlanArchiveRecovery.recover(locks, store);
        } finally {
            Files.setPosixFilePermissions(plans(), PosixFilePermissions.fromString("rwx------"));
        }

        var faulted = assertInstanceOf(PlanArchiveRecovery.Faulted.class, outcome,
                "an unsearchable plans directory is a fault");
        assertAll("the plans directory without search permission",
                () -> assertEquals(List.of(), faulted.archived(), "nothing may be archived"),
                () -> assertTrue(faulted.faults().stream().allMatch(fault -> fault.contains("plans")),
                        "the fault must name the plans directory"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a dangling plans symlink is a fault with nothing archived")
    void danglingPlansSymlinkIsAFault() throws Exception {
        Files.createDirectories(plans().getParent());
        Files.createSymbolicLink(plans(), base.resolve("missing-plans-target"));

        var outcome = PlanArchiveRecovery.recover(locks, store);

        var faulted = assertInstanceOf(PlanArchiveRecovery.Faulted.class, outcome,
                "a dangling plans link is a fault");
        assertAll("the dangling plans link",
                () -> assertEquals(List.of(), faulted.archived(), "nothing may be archived"),
                () -> assertTrue(faulted.faults().stream().allMatch(fault -> fault.contains("plans")),
                        "the fault must name the plans directory"));
    }

    @Test
    @DisplayName("matched control: an empty readable plans directory archives nothing and reports no fault")
    void emptyPlansDirectoryArchivesNothing() throws Exception {
        Files.createDirectories(plans());

        var outcome = PlanArchiveRecovery.recover(locks, store);

        assertEquals(new PlanArchiveRecovery.Done(List.of()), outcome,
                "an empty readable plans directory reports nothing to archive");
    }

    @Test
    @DisplayName("a plan that moved between the listing and the lock is archived already, not a fault")
    void movedBetweenListingAndLock() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeEndedPlan(store, planId);
        var delegate = new RecordingLockManager();
        var moving = movingOnLock(delegate, planId);

        var outcome = PlanArchiveRecovery.recover(moving, store);

        assertAll("the raced candidate",
                () -> assertEquals(new PlanArchiveRecovery.Done(List.of()), outcome,
                        "an archived-already plan must not be a fault"),
                () -> assertFalse(Files.exists(plans().resolve(planId)), "the live directory must be gone"),
                () -> assertTrue(Files.exists(archive(planId).resolve("mcp/status.json")),
                        "the archive must hold the plan"));
    }

    /** A lock manager that moves the plan's directory when the recovery opens its transaction. */
    private LockManager movingOnLock(RecordingLockManager delegate, String planId) {
        LockManager moving = EasyMock.createMock(LockManager.class);
        EasyMock.expect(moving.openTransaction()).andAnswer(() -> {
            try {
                Files.createDirectories(archive(planId).getParent());
                Files.move(plans().resolve(planId), archive(planId));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return delegate.openTransaction();
        });
        EasyMock.replay(moving);
        return moving;
    }

    @Nested
    @DisplayName("faults")
    class Faults {

        @Test
        @DisplayName("a plan present under both directories is a fault naming its id and is never arbitrated")
        void doublePresence() throws Exception {
            var planId = planId();
            PlanArchiveFixtures.writeEndedPlan(store, planId);
            var archived = archive(planId);
            Files.createDirectories(archived.resolve("mcp"));
            Files.writeString(archived.resolve("mcp/history.jsonl"), "archived", StandardCharsets.UTF_8);

            var outcome = PlanArchiveRecovery.recover(locks, store);

            var faulted = assertInstanceOf(PlanArchiveRecovery.Faulted.class, outcome, "a double presence is a fault");
            assertAll("the double presence",
                    () -> assertEquals(List.of(), faulted.archived(), "nothing may be archived"),
                    () -> assertTrue(faulted.faults().stream().allMatch(fault -> fault.contains(planId)),
                            "the fault must name the plan id"),
                    () -> assertTrue(Files.exists(plans().resolve(planId)), "the live directory must stay"),
                    () -> assertTrue(Files.isDirectory(archived), "the archive directory must stay"));
        }

        @Test
        @DisplayName("an unreadable status is a fault naming its id, and the plan is left in place")
        void unreadableStatus() throws Exception {
            var planId = planId();
            var status = plans().resolve(planId).resolve("mcp/status.json");
            Files.createDirectories(status.getParent());
            Files.writeString(status, "{\"format_version\":", StandardCharsets.UTF_8);

            var outcome = PlanArchiveRecovery.recover(locks, store);

            var faulted = assertInstanceOf(PlanArchiveRecovery.Faulted.class, outcome, "an unreadable status is a fault");
            assertAll("the refusal",
                    () -> assertTrue(faulted.faults().stream().allMatch(fault -> fault.contains(planId)),
                            "the fault must name the plan id"),
                    () -> assertTrue(Files.exists(status), "the unreadable status must stay"));
        }

        @Test
        @DisplayName("a name outside the grammar and the entry form are no candidates; a directory without a"
                + " status is left")
        void noPlanDirectory() throws Exception {
            var outsideGrammar = "Plan_With_Capitals";
            // Contract literal: the entry form ent- and hexadecimal digits, reserved for a pending entry
            var entryForm = "ent-" + hex();
            for (var name : List.of(outsideGrammar, entryForm)) {
                Files.createDirectories(plans().resolve(name).resolve("mcp"));
                Files.writeString(plans().resolve(name).resolve("mcp/status.json"), "{}", StandardCharsets.UTF_8);
            }
            var withoutStatus = planId();
            Files.createDirectories(plans().resolve(withoutStatus));

            var outcome = PlanArchiveRecovery.recover(locks, store);

            assertAll("the candidates",
                    () -> assertEquals(new PlanArchiveRecovery.Done(List.of()), outcome,
                            "no directory may be a candidate"),
                    () -> assertTrue(Files.isDirectory(plans().resolve(outsideGrammar)),
                            "a name outside the grammar must stay"),
                    () -> assertTrue(Files.isDirectory(plans().resolve(entryForm)),
                            "the entry form must stay"),
                    () -> assertTrue(Files.isDirectory(plans().resolve(withoutStatus)),
                            "a directory without a status must stay"));
        }

        private static String hex() {
            var digits = new StringBuilder();
            for (var i = 0; i < 16; i++) {
                digits.append(Integer.toHexString(Generators.integers(0, 15).next()));
            }
            return digits.toString();
        }
    }
}
