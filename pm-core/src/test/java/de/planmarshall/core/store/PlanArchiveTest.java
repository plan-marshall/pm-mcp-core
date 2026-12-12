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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link PlanArchive} moves an ended plan's directory into the archive with everything it holds, one rename inside the
 * store, and refuses a plan it must not archive (Filesystem Layout § Plan &amp; Epic Archives; PM-WF-13).
 * <p>
 * The parts of a plan directory, the phases of the status and the outcome values are the specified layout and the
 * closed schema values; the project and plan ids are generated. A crash is the state on disk each window leaves: the
 * test constructs it and runs the production call from it.
 */
@EnableGeneratorController
@DisplayName("Plan archive")
class PlanArchiveTest {

    /** Contract literal: the name of the tombstone the cleanup leaves in an archive entry. */
    private static final String TOMBSTONE = "deleted.json";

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

    private PlanArchive.Outcome archive(String planId) {
        var scope = store.planScope(planId);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            return PlanArchive.archive(transaction, store, planId);
        }
    }

    private Path planDirectory(String planId) {
        return store.planScope(planId).pathBase();
    }

    private Path archiveDirectory(String planId) {
        return store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
    }

    @Test
    @DisplayName("an ended plan is moved with every part and its id names the archive entry, undated")
    void endedPlanIsMoved() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeEndedPlan(store, planId);

        var outcome = archive(planId);

        var archived = assertInstanceOf(PlanArchive.Archived.class, outcome, "the ended plan must be archived");
        assertAll("the move",
                () -> assertEquals(archiveDirectory(planId), archived.directory(), "the archive entry must be the id"),
                () -> assertEquals(planId, archived.directory().getFileName().toString(),
                        "the archived path must carry no date"),
                () -> assertFalse(Files.exists(planDirectory(planId)), "the live directory must be gone"),
                () -> assertTrue(PlanArchiveFixtures.PARTS.stream()
                                .allMatch(part -> Files.exists(archived.directory().resolve(part))),
                        "every part must be in the archive"));
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("a plan that does not exist is not live")
        void notLive() {
            var planId = planId();

            assertAll("a missing plan",
                    () -> assertEquals(new PlanArchive.Refused(PlanArchive.Refusal.NOT_LIVE), archive(planId),
                            "a missing plan must be no live plan"),
                    () -> assertFalse(Files.exists(planDirectory(planId)), "no directory must be created"));
        }

        @Test
        @DisplayName("a plan whose status is not terminal is not ended")
        void notEndedPhase() throws Exception {
            var planId = planId();
            PlanArchiveFixtures.writeStatus(store, planId, "phase-5-execute", "merged");

            assertAll("a running plan",
                    () -> assertEquals(new PlanArchive.Refused(PlanArchive.Refusal.NOT_ENDED), archive(planId),
                            "a running plan must not be archived"),
                    () -> assertTrue(Files.exists(planDirectory(planId)), "the running plan must stay"));
        }

        @Test
        @DisplayName("a terminal phase without an outcome is not ended; the same plan with its outcome is")
        void notEndedOutcome() throws Exception {
            var withoutOutcome = planId();
            var withOutcome = planId();
            PlanArchiveFixtures.writeStatus(store, withoutOutcome, "completed", null);
            PlanArchiveFixtures.writeStatus(store, withOutcome, "completed", "no_change");

            assertAll("the outcome decides",
                    () -> assertEquals(new PlanArchive.Refused(PlanArchive.Refusal.NOT_ENDED), archive(withoutOutcome),
                            "a plan without an outcome must not be archived"),
                    () -> assertTrue(Files.exists(planDirectory(withoutOutcome)),
                            "the plan without an outcome must stay"),
                    () -> assertInstanceOf(PlanArchive.Archived.class, archive(withOutcome),
                            "the matched control with an outcome must be archived"));
        }

        @Test
        @DisplayName("a second archive of the same id is refused and the archive entry is untouched")
        void alreadyArchived() throws Exception {
            var planId = planId();
            var archived = archiveDirectory(planId);
            var content = archived.resolve("mcp/history.jsonl");
            Files.createDirectories(content.getParent());
            Files.writeString(content, Generators.letterStrings(3, 30).next(), StandardCharsets.UTF_8);

            assertAll("the second archive",
                    () -> assertEquals(new PlanArchive.Refused(PlanArchive.Refusal.ALREADY_ARCHIVED), archive(planId),
                            "a second archive must be refused"),
                    () -> assertTrue(Files.exists(content), "the archive entry must be untouched"));
        }

        @Test
        @DisplayName("an archive target that exists while the plan is live is a refusal, not a decision")
        void targetExists() throws Exception {
            var planId = planId();
            PlanArchiveFixtures.writeEndedPlan(store, planId);
            var tombstone = archiveDirectory(planId).resolve(TOMBSTONE);
            Files.createDirectories(tombstone.getParent());
            Files.writeString(tombstone, "{}", StandardCharsets.UTF_8);

            assertAll("the target",
                    () -> assertEquals(new PlanArchive.Refused(PlanArchive.Refusal.TARGET_EXISTS), archive(planId),
                            "an existing target must be refused"),
                    () -> assertTrue(Files.exists(planDirectory(planId)), "the live plan must stay"),
                    () -> assertTrue(Files.exists(tombstone), "the tombstone must stay"));
        }

        @Test
        @DisplayName("a plan whose transaction journal is still open is refused and stays")
        void journalOpen() throws Exception {
            var planId = planId();
            PlanArchiveFixtures.writeEndedPlan(store, planId);
            var journal = store.planScope(planId).journalFile();
            Files.writeString(journal, "{}", StandardCharsets.UTF_8);

            assertAll("the open journal",
                    () -> assertEquals(new PlanArchive.Refused(PlanArchive.Refusal.JOURNAL_OPEN), archive(planId),
                            "an open journal must be refused"),
                    () -> assertTrue(Files.exists(planDirectory(planId)), "the plan must stay under plans/"),
                    () -> assertTrue(Files.exists(journal), "the journal must stay"));
        }

        @Test
        @DisplayName("a terminal phase whose outcome is not a JSON string with content is not ended")
        void outcomeShape() {
            var planId = planId();

            assertAll("the outcome's shape",
                    () -> assertTrue(PlanArchive.isEnded(PlanArchiveFixtures.statusOf(planId, "completed", "merged")),
                            "a string outcome must permit the archive"),
                    () -> assertFalse(PlanArchive.isEnded(PlanArchiveFixtures.statusOf(planId, "completed", null)),
                            "an absent outcome must not"),
                    () -> assertFalse(PlanArchive.isEnded(PlanArchiveFixtures.statusOf(planId, "phase-5-execute",
                            "merged")), "a running phase must not"),
                    () -> assertFalse(PlanArchive.isEnded(PlanArchiveFixtures.statusWithRawOutcome(planId, "0")),
                            "a number outcome must not"),
                    () -> assertFalse(PlanArchive.isEnded(PlanArchiveFixtures.statusWithRawOutcome(planId, "\"\"")),
                            "an empty string outcome must not"),
                    () -> assertFalse(PlanArchive.isEnded(PlanArchiveFixtures.statusWithRawOutcome(planId, "null")),
                            "the literal null must not"));
        }

        @Test
        @DisplayName("a plan id outside the identifier grammar is refused before any path is read")
        void traversalIdRefused() {
            var traversal = "../../" + planId();

            var refusal = assertThrows(IllegalArgumentException.class, () -> archive(traversal),
                    "a traversal id must be refused");

            assertTrue(refusal.getMessage().contains("planId"), "the refusal must name the plan id");
        }
    }

    @Nested
    @DisplayName("the crash window of the rename")
    class CrashWindow {

        @Test
        @DisplayName("a crash before the rename leaves the plan live; the next pass moves it and one directory remains")
        void beforeTheRename() throws Exception {
            var planId = planId();
            PlanArchiveFixtures.writeEndedPlan(store, planId);

            var outcome = PlanArchiveRecovery.recover(locks, store);

            assertAll("the completed move",
                    () -> assertEquals(new PlanArchiveRecovery.Done(List.of(planId)), outcome,
                            "the left plan must be archived"),
                    () -> assertFalse(Files.exists(planDirectory(planId)), "the live directory must be gone"),
                    () -> assertTrue(Files.isDirectory(archiveDirectory(planId)), "the archive must hold the plan"),
                    () -> assertTrue(Files.exists(archiveDirectory(planId).resolve("mcp/status.json")),
                            "the status must have moved with the plan"));
        }

        @Test
        @DisplayName("a crash after the rename leaves one complete archive entry; a second archive is refused")
        void afterTheRename() throws Exception {
            var planId = planId();
            PlanArchiveFixtures.writeEndedPlan(store, planId);
            archive(planId);

            assertAll("the finished move",
                    () -> assertTrue(Files.isDirectory(archiveDirectory(planId)), "the archive must hold the plan"),
                    () -> assertFalse(Files.exists(planDirectory(planId)), "only one directory may remain"),
                    () -> assertEquals(new PlanArchive.Refused(PlanArchive.Refusal.ALREADY_ARCHIVED), archive(planId),
                            "the repeated archive must be refused"),
                    () -> assertEquals(new PlanArchiveRecovery.Done(List.of()),
                            PlanArchiveRecovery.recover(locks, store), "the recovery must find nothing to do"));
        }
    }
}
