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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.spi.PlanLocationPort;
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

    private String epicId() {
        return "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    /** The store layout as a contract literal: {@code projects/<project_id>/epics/<epic_id>/}. */
    private Path epicDirectory(String epicId) {
        return base.resolve("projects").resolve(store.projectId()).resolve("epics").resolve(epicId);
    }

    private void writeIdentity(Path projectRoot) throws Exception {
        var file = base.resolve("projects").resolve(store.projectId()).resolve("store.json");
        Files.createDirectories(file.getParent());
        Files.write(file, ProjectStoreIdentityCodec.write(ProjectStoreIdentity.builder()
                .projectId(store.projectId()).projectRoot(projectRoot.toString()).displayName("Shown")
                .createdAt(Instant.EPOCH).build()));
    }

    private static EpicHeader header(String epicId, EpicHeader.Lifecycle lifecycle,
            EpicHeader.@Nullable TerminalReason terminalReason) {
        return EpicHeader.builder().formatVersion(EpicHeader.FORMAT_VERSION).epicId(epicId)
                .title("Epic " + epicId).createdAt(Instant.EPOCH).sources(List.of()).intent(null)
                .workstreams(List.of()).parallelizationScope(4).autoStart(true).overlapMaxFiles(0)
                .lifecycle(lifecycle).terminalReason(terminalReason).archivedAt(null).completionReview(null).build();
    }

    private static WorkflowStatus epicStatus(String epicId, @Nullable String terminalReason) {
        return WorkflowStatus.builder().scopeType(JournalScopeType.EPIC).scopeId(epicId)
                .phase("epic").state(terminalReason == null ? "epic.running" : "epic.archived")
                .terminalReason(terminalReason).callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(Instant.EPOCH).phaseEnteredAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH).retained(Map.of()).build();
    }

    private void writeEpicLedgerHeader(Path directory, EpicHeader header) throws Exception {
        Files.createDirectories(directory);
        Files.write(directory.resolve("epic.json"), EpicHeaderCodec.write(header));
    }

    @Test
    @DisplayName("a live epic is answered live with its ledger directory when the active header names it")
    void liveEpic() throws Exception {
        var epicId = epicId();
        var projectRoot = base.resolve("checkout");
        writeIdentity(projectRoot);
        var active = projectRoot.resolve(".marshall/local/worktrees/_epics/.marshall/epics").resolve(epicId);
        writeEpicLedgerHeader(active, header(epicId, EpicHeader.Lifecycle.DECOMPOSING, null));

        assertEquals(new PlanLocation.EpicLive(active), location.locate(epicId),
                "a live epic must answer live with its ledger directory");
    }

    @Test
    @DisplayName("an epic whose ledger is archived in the dated root is answered archived")
    void archivedEpicLedger() throws Exception {
        var epicId = epicId();
        var projectRoot = base.resolve("checkout");
        writeIdentity(projectRoot);
        var archived = projectRoot.resolve(".marshall/local/worktrees/_epics/.marshall/archived-epics")
                .resolve(epicId + "-2027-01-01");
        writeEpicLedgerHeader(archived, header(epicId, EpicHeader.Lifecycle.TERMINAL,
                EpicHeader.TerminalReason.COMPLETED));

        assertEquals(new PlanLocation.EpicArchived(archived), location.locate(epicId),
                "an archived epic answers archived with its dated directory");
    }

    @Test
    @DisplayName("an epic with a readable header in both ledger roots is unreadable, never live")
    void contradictoryEpicLedgerRoots() throws Exception {
        var epicId = epicId();
        var projectRoot = base.resolve("checkout");
        writeIdentity(projectRoot);
        var shared = projectRoot.resolve(".marshall/local/worktrees/_epics/.marshall");
        writeEpicLedgerHeader(shared.resolve("epics").resolve(epicId),
                header(epicId, EpicHeader.Lifecycle.DECOMPOSING, null));
        writeEpicLedgerHeader(shared.resolve("archived-epics").resolve(epicId + "-2027-01-01"),
                header(epicId, EpicHeader.Lifecycle.TERMINAL, EpicHeader.TerminalReason.COMPLETED));

        assertInstanceOf(PlanLocation.EpicUnreadable.class, location.locate(epicId),
                "a header in both ledger roots must be unreadable");
    }

    @Test
    @DisplayName("an archived directory without its header is unreadable, never absent")
    void archivedDirectoryWithoutHeaderIsUnreadable() throws Exception {
        var epicId = epicId();
        var projectRoot = base.resolve("checkout");
        writeIdentity(projectRoot);
        var archivedRoot = projectRoot.resolve(".marshall/local/worktrees/_epics/.marshall/archived-epics");
        Files.createDirectories(archivedRoot.resolve(epicId + "-2027-01-01"));

        assertInstanceOf(PlanLocation.EpicUnreadable.class, location.locate(epicId),
                "an archived directory without its header must be unreadable");
    }

    @Test
    @DisplayName("a regular file at the archived epic root is unreadable, never absent")
    void archivedRootAsRegularFileIsUnreadable() throws Exception {
        var epicId = epicId();
        var projectRoot = base.resolve("checkout-file");
        writeIdentity(projectRoot);
        var archivedRoot = projectRoot.resolve(".marshall/local/worktrees/_epics/.marshall/archived-epics");
        Files.createDirectories(archivedRoot.getParent());
        Files.writeString(archivedRoot, "not a directory", StandardCharsets.UTF_8);

        assertInstanceOf(PlanLocation.EpicUnreadable.class, location.locate(epicId),
                "a regular file at the archived root must be unreadable");
    }

    @Test
    @DisplayName("an archived root that links outside the worktree is unreadable, never an exception")
    void archivedRootSymlinkOutsideIsUnreadable() throws Exception {
        var liveEpic = epicId();
        var bareEpic = epicId();
        var liveRoot = base.resolve("checkout-live");
        var bareRoot = base.resolve("checkout-bare");
        var outside = base.resolve("outside-archive");
        Files.createDirectories(outside);
        writeIdentity(liveRoot);
        var liveShared = liveRoot.resolve(".marshall/local/worktrees/_epics");
        writeEpicLedgerHeader(liveShared.resolve(".marshall/epics").resolve(liveEpic),
                header(liveEpic, EpicHeader.Lifecycle.DECOMPOSING, null));
        Files.createDirectories(liveShared.resolve(".marshall"));
        Files.createSymbolicLink(liveShared.resolve(".marshall/archived-epics"), outside);

        var liveAnswer = location.locate(liveEpic);

        writeIdentity(bareRoot);
        var bareShared = bareRoot.resolve(".marshall/local/worktrees/_epics");
        Files.createDirectories(bareShared.resolve(".marshall"));
        Files.createSymbolicLink(bareShared.resolve(".marshall/archived-epics"), outside);
        var bareAnswer = location.locate(bareEpic);

        assertAll("an archive root leaving the worktree",
                () -> assertInstanceOf(PlanLocation.EpicUnreadable.class, liveAnswer,
                        "a live epic with an escaping archive root is unreadable"),
                () -> assertInstanceOf(PlanLocation.EpicUnreadable.class, bareAnswer,
                        "an absent active epic with an escaping root is unreadable"));
    }

    @Test
    @DisplayName("an epic with a machine status and no ledger header is answered by its terminal reason")
    void machineStatusAnswersEpic() throws Exception {
        var epicId = epicId();
        var directory = epicDirectory(epicId);
        Files.createDirectories(directory);
        Files.write(directory.resolve("status.json"), WorkflowStatusCodec.write(epicStatus(epicId, null)));
        var archivedId = epicId();
        var archivedDirectory = epicDirectory(archivedId);
        Files.createDirectories(archivedDirectory);
        Files.write(archivedDirectory.resolve("status.json"),
                WorkflowStatusCodec.write(epicStatus(archivedId, "completed")));

        assertAll("the machine status",
                () -> assertEquals(new PlanLocation.EpicLive(directory), location.locate(epicId),
                        "a non-terminal status is a live epic"),
                () -> assertEquals(new PlanLocation.EpicArchived(archivedDirectory), location.locate(archivedId),
                        "a terminal status is an archived epic"));
    }

    @Test
    @DisplayName("an epic whose machine store holds only the tombstone is answered deleted with the tombstone")
    void deletedEpic() throws Exception {
        var epicId = epicId();
        var tombstone = epicDirectory(epicId).resolve("deleted.json");
        Files.createDirectories(tombstone.getParent());
        Files.writeString(tombstone, "{}", StandardCharsets.UTF_8);

        assertEquals(new PlanLocation.EpicDeleted(tombstone), location.locate(epicId),
                "an epic tombstone must answer deleted");
    }

    @Test
    @DisplayName("an unreadable epic place counts as taken, never absent")
    void unreadableEpicPlace() throws Exception {
        var epicId = epicId();
        var projectRoot = base.resolve("checkout");
        writeIdentity(projectRoot);
        var active = projectRoot.resolve(".marshall/local/worktrees/_epics/.marshall/epics").resolve(epicId);
        Files.createDirectories(active);
        var wrongHeader = epicId();
        var directory = epicDirectory(wrongHeader);
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("status.json"), "{\"format_version\":", StandardCharsets.UTF_8);

        assertAll("the unreadable epic places",
                () -> assertInstanceOf(PlanLocation.EpicUnreadable.class, location.locate(epicId),
                        "an active ledger directory without header is unreadable"),
                () -> assertInstanceOf(PlanLocation.EpicUnreadable.class, location.locate(wrongHeader),
                        "a torn epic status is unreadable"));
    }

    @Test
    @DisplayName("a plan and an epic sharing an identifier are answered for the plan first")
    void planWinsOverEpic() throws Exception {
        var id = "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
        PlanArchiveFixtures.writeStatus(store, id, "phase-5-execute", null);
        var directory = epicDirectory(id);
        Files.createDirectories(directory);
        Files.write(directory.resolve("status.json"), WorkflowStatusCodec.write(epicStatus(id, null)));

        assertEquals(new PlanLocation.Live(liveDirectory(id)), location.locate(id),
                "the plan answer comes before the epic answer");
    }

    @Test
    @DisplayName("ProjectLocation maps each plan and epic location to its port answer")
    void projectLocationMaps() throws Exception {
        var port = new ProjectLocation(store);
        var live = planId();
        PlanArchiveFixtures.writeStatus(store, live, "phase-5-execute", null);
        var archived = planId();
        PlanArchiveFixtures.writeArchivedStatus(store, archived);
        var deleted = planId();
        var deletedTombstone = archiveDirectory(deleted).resolve("deleted.json");
        Files.createDirectories(deletedTombstone.getParent());
        Files.writeString(deletedTombstone, "{}", StandardCharsets.UTF_8);
        var unreadable = planId();
        Files.createDirectories(liveDirectory(unreadable).resolve("sources"));
        var epicLive = epicId();
        var epicLiveDirectory = epicDirectory(epicLive);
        Files.createDirectories(epicLiveDirectory);
        Files.write(epicLiveDirectory.resolve("status.json"),
                WorkflowStatusCodec.write(epicStatus(epicLive, null)));
        var epicTombstoneId = epicId();
        var epicTombstone = epicDirectory(epicTombstoneId).resolve("deleted.json");
        Files.createDirectories(epicTombstone.getParent());
        Files.writeString(epicTombstone, "{}", StandardCharsets.UTF_8);

        assertAll("the port answers",
                () -> assertEquals(PlanLocationPort.Location.FREE, port.locate(planId()),
                        "nothing in the stores answers free"),
                () -> assertEquals(PlanLocationPort.Location.LIVE, port.locate(live),
                        "a live plan answers live"),
                () -> assertEquals(PlanLocationPort.Location.ARCHIVED, port.locate(archived),
                        "an archived plan answers archived"),
                () -> assertEquals(PlanLocationPort.Location.DELETED, port.locate(deleted),
                        "a deleted plan answers deleted"),
                () -> assertEquals(PlanLocationPort.Location.UNREADABLE,
                        port.locate(unreadable), "an unreadable plan answers unreadable"),
                () -> assertEquals(PlanLocationPort.Location.EPIC_LIVE,
                        port.locate(epicLive), "a live epic answers epic live"),
                () -> assertEquals(PlanLocationPort.Location.EPIC_DELETED,
                        port.locate(epicTombstoneId), "a deleted epic answers epic deleted"));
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
    @DisplayName("a live directory below a link with a missing target is unreadable, never absent")
    void danglingLiveLinkIsUnreadable() {
        var planId = planId();
        var plans = liveDirectory(planId).getParent();
        // Fixture: the link exists and its target does not, so the entry's existence cannot be judged
        SymbolicLinks.createOrSkip(plans, base.resolve("missing-plans"));

        var answer = location.locate(planId);

        assertInstanceOf(PlanLocation.Unreadable.class, answer, "a dangling plan link must be unreadable");
    }

    @Test
    @DisplayName("an archive entry below a link with a missing target is unreadable, never absent")
    void danglingArchiveLinkIsUnreadable() {
        var planId = planId();
        var archive = archiveDirectory(planId).getParent();
        // Fixture: the link exists and its target does not, so the entry's existence cannot be judged
        SymbolicLinks.createOrSkip(archive, base.resolve("missing-archive"));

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
