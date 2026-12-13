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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link PlanLocation} answers {@code live}, {@code archived}, {@code deleted} or {@code absent} in that order, reports
 * a presence under both directories as a fault and distinguishes an absent path from an unreadable one (Filesystem
 * Layout § Plan &amp; Worktree Resolution; the Missing Is Not Empty rule). An existence that cannot be determined and a
 * status the filesystem refuses to deliver are unreadable too, never absent and never an exception. The project and
 * plan ids are generated; the tombstone's name and the traversal id are contract literals.
 */
@EnableGeneratorController
@DisplayName("Plan location")
class PlanLocationTest {

    @TempDir
    Path base;

    private ProjectStore store;
    private PlanLocation location;

    @BeforeEach
    void createStore() {
        store = new ProjectStore(base, "project-" + CoreGenerators.lowerCaseWords(3, 12).next());
        location = new PlanLocation(store);
    }

    private String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    /** The store layout as a contract literal: {@code projects/<project_id>/plans/<plan_id>/}. */
    private Path liveDirectory(String planId) {
        return base.resolve("projects").resolve(store.projectId()).resolve("plans").resolve(planId);
    }

    /** The store layout as a contract literal: {@code projects/<project_id>/archive/<plan_id>/}. */
    private Path archiveDirectory(String planId) {
        return base.resolve("projects").resolve(store.projectId()).resolve("archive").resolve(planId);
    }

    @Test
    @DisplayName("a live plan is answered live with its directory under plans/")
    void livePlan() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeStatus(store, planId, "phase-5-execute", null);

        assertEquals(new PlanLocation.Live(liveDirectory(planId)), location.locate(planId),
                "a live plan must answer live with its directory");
    }

    @Test
    @DisplayName("an archived plan is answered archived with its directory under archive/")
    void archivedPlan() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeArchivedStatus(store, planId);

        assertEquals(new PlanLocation.Archived(archiveDirectory(planId)), location.locate(planId),
                "an archived plan must answer archived");
    }

    @Test
    @DisplayName("a plan whose archive entry holds only the tombstone is answered deleted, with the tombstone")
    void deletedPlan() throws Exception {
        var planId = planId();
        var tombstone = archiveDirectory(planId).resolve("deleted.json");
        Files.createDirectories(tombstone.getParent());
        Files.writeString(tombstone, "{}", StandardCharsets.UTF_8);

        assertEquals(new PlanLocation.Deleted(tombstone), location.locate(planId),
                "a tombstone-only entry must answer deleted");
    }

    @Test
    @DisplayName("a plan under neither directory is absent, the error code scope_not_found")
    void absentPlan() {
        var answer = location.locate(planId());

        assertAll("an absent plan",
                () -> assertEquals(new PlanLocation.Absent(), answer, "a missing plan must be absent"),
                () -> assertEquals("scope_not_found", PlanLocation.SCOPE_NOT_FOUND,
                        "the absent plan's code must be the specified one"));
    }

    @Test
    @DisplayName("a plan under both directories is a fault naming both, not one of the four answers")
    void bothDirectories() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeStatus(store, planId, "completed", "merged");
        PlanArchiveFixtures.writeArchivedStatus(store, planId);

        var answer = location.locate(planId);

        assertAll("the double presence",
                () -> assertEquals(new PlanLocation.Fault(liveDirectory(planId), archiveDirectory(planId)), answer,
                        "both directories must be a fault naming both"),
                () -> assertTrue(Files.exists(liveDirectory(planId).resolve("mcp/status.json")),
                        "the live status must stay untouched"),
                () -> assertTrue(Files.exists(archiveDirectory(planId).resolve("mcp/status.json")),
                        "the archived status must stay untouched"));
    }

    @Test
    @DisplayName("a live directory without a status beside an archive entry is a fault too")
    void bothDirectoriesWithoutStatus() throws Exception {
        var planId = planId();
        Files.createDirectories(liveDirectory(planId).resolve("sources"));
        PlanArchiveFixtures.writeArchivedStatus(store, planId);

        assertEquals(new PlanLocation.Fault(liveDirectory(planId), archiveDirectory(planId)), location.locate(planId),
                "the fault is the two directories, the status or none");
    }

    @Test
    @DisplayName("an unreadable status is unreadable, never absent")
    void unreadableStatus() throws Exception {
        var planId = planId();
        var status = liveDirectory(planId).resolve("mcp/status.json");
        Files.createDirectories(status.getParent());
        // Contract literal: a torn status document, cut inside its first field
        Files.writeString(status, "{\"format_version\":", StandardCharsets.UTF_8);

        var answer = location.locate(planId);

        var unreadable = assertInstanceOf(PlanLocation.Unreadable.class, answer, "a torn status must be unreadable");
        assertEquals(StoreRefusal.Outcome.UNREADABLE, unreadable.refusal().outcome(),
                "the refusal must be the unreadable outcome");
    }

    @Test
    @DisplayName("an unreadable archived status is unreadable too, never archived")
    void unreadableArchivedStatus() throws Exception {
        var planId = planId();
        var status = archiveDirectory(planId).resolve("mcp/status.json");
        Files.createDirectories(status.getParent());
        // Contract literal: a torn status document, cut inside its first field
        Files.writeString(status, "{\"format_version\":", StandardCharsets.UTF_8);

        var answer = location.locate(planId);

        var unreadable = assertInstanceOf(PlanLocation.Unreadable.class, answer,
                "a torn archived status must be unreadable");
        assertEquals(StoreRefusal.Outcome.UNREADABLE, unreadable.refusal().outcome(),
                "the refusal must be the unreadable outcome");
    }

    @Test
    @DisplayName("a live directory without a status and with no archive is unreadable, never absent")
    void liveDirectoryWithoutStatus() throws Exception {
        var planId = planId();
        Files.createDirectories(liveDirectory(planId).resolve("sources"));

        var answer = location.locate(planId);

        assertInstanceOf(PlanLocation.Unreadable.class, answer,
                "a live directory without a status must be unreadable");
    }

    @Test
    @DisplayName("an archive entry holding neither a status nor a tombstone is unreadable, never archived")
    void emptyArchive() throws Exception {
        var planId = planId();
        Files.createDirectories(archiveDirectory(planId));

        var answer = location.locate(planId);

        assertInstanceOf(PlanLocation.Unreadable.class, answer, "an empty archive entry must be unreadable");
    }

    @Test
    @DisplayName("a live directory whose existence cannot be determined is unreadable, never absent")
    void undeterminedLiveDirectoryIsUnreadable() throws Exception {
        var planId = planId();
        var plans = liveDirectory(planId).getParent();
        Files.createDirectories(plans.getParent());
        // Fixture: a component of the plan's path is a regular file, so the path is no determined absence
        Files.writeString(plans, "", StandardCharsets.UTF_8);

        var answer = location.locate(planId);

        assertInstanceOf(PlanLocation.Unreadable.class, answer,
                "an undeterminable plan directory must be unreadable");
    }

    @Test
    @DisplayName("an archive entry whose existence cannot be determined is unreadable, never absent")
    void undeterminedArchiveEntryIsUnreadable() throws Exception {
        var planId = planId();
        var archive = archiveDirectory(planId).getParent();
        Files.createDirectories(archive.getParent());
        // Fixture: a component of the entry's path is a regular file, so the path is no determined absence
        Files.writeString(archive, "", StandardCharsets.UTF_8);

        var answer = location.locate(planId);

        assertInstanceOf(PlanLocation.Unreadable.class, answer,
                "an undeterminable archive entry must be unreadable");
    }

    @Test
    @DisplayName("a live directory that is a link with a missing target is unreadable, never absent")
    void danglingLiveLinkIsUnreadable() throws Exception {
        var planId = planId();
        var plans = liveDirectory(planId).getParent();
        Files.createDirectories(plans.getParent());
        // Fixture: the link exists and its target does not, so the entry's existence cannot be judged
        Files.createSymbolicLink(plans, base.resolve("missing-plans"));

        var answer = location.locate(planId);

        assertInstanceOf(PlanLocation.Unreadable.class, answer, "a dangling plan link must be unreadable");
    }

    @Test
    @DisplayName("an archive entry that is a link with a missing target is unreadable, never absent")
    void danglingArchiveLinkIsUnreadable() throws Exception {
        var planId = planId();
        var archive = archiveDirectory(planId).getParent();
        Files.createDirectories(archive.getParent());
        // Fixture: the link exists and its target does not, so the entry's existence cannot be judged
        Files.createSymbolicLink(archive, base.resolve("missing-archive"));

        var answer = location.locate(planId);

        assertInstanceOf(PlanLocation.Unreadable.class, answer, "a dangling archive link must be unreadable");
    }

    @Test
    @DisplayName("an existing live status that cannot be read from the filesystem is unreadable, without a throw")
    void unreadableLiveStatusFromTheFilesystem() throws Exception {
        var planId = planId();
        var status = liveDirectory(planId).resolve("mcp/status.json");
        // Fixture: a status that exists and cannot be read as a document, a directory standing at its path
        Files.createDirectories(status);

        var answer = location.locate(planId);

        var unreadable = assertInstanceOf(PlanLocation.Unreadable.class, answer,
                "an unreadable live status must answer unreadable");
        assertEquals(StoreRefusal.Outcome.UNREADABLE, unreadable.refusal().outcome(),
                "the refusal must be the unreadable outcome");
    }

    @Test
    @DisplayName("an existing archived status that cannot be read from the filesystem is unreadable, without a throw")
    void unreadableArchivedStatusFromTheFilesystem() throws Exception {
        var planId = planId();
        var status = archiveDirectory(planId).resolve("mcp/status.json");
        // Fixture: a status that exists and cannot be read as a document, a directory standing at its path
        Files.createDirectories(status);

        var answer = location.locate(planId);

        var unreadable = assertInstanceOf(PlanLocation.Unreadable.class, answer,
                "an unreadable archived status must answer unreadable");
        assertEquals(StoreRefusal.Outcome.UNREADABLE, unreadable.refusal().outcome(),
                "the refusal must be the unreadable outcome");
    }

    @Test
    @DisplayName("an archive entry holding both its status and a tombstone is archived, the earlier answer")
    void archivedBeforeDeleted() throws Exception {
        var planId = planId();
        PlanArchiveFixtures.writeArchivedStatus(store, planId);
        Files.writeString(archiveDirectory(planId).resolve("deleted.json"), "{}", StandardCharsets.UTF_8);

        assertEquals(new PlanLocation.Archived(archiveDirectory(planId)), location.locate(planId),
                "the archived answer must come before the deleted one");
    }

    @Test
    @DisplayName("an id outside the identifier grammar is refused before any path is read")
    void traversalIdRefused() {
        var traversal = "../../" + planId();

        var refusal = assertThrows(IllegalArgumentException.class, () -> location.locate(traversal),
                "a traversal id must be refused");

        assertTrue(refusal.getMessage().contains("planId"), "the refusal must name the plan id");
    }
}
