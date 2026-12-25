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
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.GrantRecordGenerator;

/**
 * The three access grant stores (PM-SEC-2, PM-SEC-6, PM-IMPL-2, PM-IMPL-7; Store Schemas § Access Grant Record): a
 * line appended to the store of a plan, of a pending entry or of the workspace is read back by that store alone and is
 * covered by the digest sidecar of its scope, a line written outside a transaction is a digest breach and grants
 * nothing, a torn tail is reported and repaired as the other JSONL stores do it, and the entry's lines move into the
 * plan's store as the record of the start. The store paths are the layout's contract and written as literals beside
 * the paths the stores derive; the project, the plan, the entry and the grants are generated.
 */
@EnableGeneratorController
@DisplayName("Access grant stores")
class GrantLogTest {

    // static: only directory names; every expected path is derived from these same values.
    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()),
            ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope plan;
    private JournalScope workspace;
    private EntryId entryId;
    private GrantLog ofPlan;
    private GrantLog ofEntry;
    private GrantLog ofWorkspace;
    private RecordingLockManager locks;
    private ProjectStore project;
    private Capture<AuditEvent> auditEvents;
    private AuditSink audit;

    @BeforeEach
    void createScopes() throws IOException {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        plan = JournalScope.plan(base, PROJECT, planId);
        workspace = JournalScope.workspace(base, PROJECT);
        Files.createDirectories(plan.journalFile().getParent());
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.directoryPath(entryId)));
        ofPlan = GrantLog.ofPlan(plan);
        ofEntry = GrantLog.ofEntry(workspace, entryId);
        ofWorkspace = GrantLog.ofWorkspace(workspace);
        locks = new RecordingLockManager();
        project = new ProjectStore(base, PROJECT);
        // the enrolment began before every generated grant
        try (var transaction = locks.openTransaction()) {
            project.create(transaction, ProjectStoreIdentity.builder().projectId(PROJECT).projectRoot("/" + PROJECT)
                    .displayName(PROJECT).createdAt(Instant.EPOCH).build());
        }
        auditEvents = newCapture(CaptureType.ALL);
        audit = AuditSinkDoubles.capturing(auditEvents);
    }

    /** An entry id that is not the one of the fixture. */
    private EntryId anotherEntry() {
        return new EntryId("ent-%016x".formatted(Long.parseUnsignedLong(entryId.value().substring(4), 16) ^ 1L));
    }

    private static GrantRecord grant() {
        return CoreGenerators.grantRecords().next();
    }

    private void append(GrantLog log, GrantRecord grant) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(log.scope().lockKey());
            var write = ScopeTransaction.open(transaction, log.scope(), audit, CLOCK);
            log.append(write, grant);
            write.commit();
        }
    }

    private static byte[] line(GrantRecord grant) {
        return (new String(GrantCodec.write(grant), UTF_8) + "\n").getBytes(UTF_8);
    }

    @Nested
    @DisplayName("the three stores")
    class Stores {

        @Test
        @DisplayName("lie where the layout says (layout contract), each in the scope whose sidecar covers it")
        void lieWhereTheLayoutSays() {
            var projectStore = plan.pathBase().getParent().getParent();

            assertAll(
                    () -> assertEquals(plan.pathBase().resolve("grants.jsonl"), ofPlan.store(),
                            "a plan's store is plans/<plan_id>/grants.jsonl"),
                    () -> assertEquals(projectStore.resolve("pending").resolve(entryId.directoryName())
                                    .resolve("grants.jsonl"), ofEntry.store(),
                            "an entry's store is pending/<entry_id>/grants.jsonl"),
                    () -> assertEquals(projectStore.resolve("workspace").resolve("grants.jsonl"),
                            ofWorkspace.store(), "the project's store is workspace/grants.jsonl"),
                    () -> assertEquals("plans", plan.pathBase().getParent().getFileName().toString(),
                            "a plan lies below plans/"),
                    () -> assertEquals(PendingEntryStore.entryPath(entryId, PendingEntryStore.GRANTS),
                            ofEntry.storePath(), "the entry's store is one of the entry's stores"),
                    () -> assertTrue(PendingEntryStore.storePaths(entryId).contains(ofEntry.storePath()),
                            "the removal of an entry deletes its grant store"));
        }

        @Test
        @DisplayName("refuse a scope of another type")
        void refuseAnotherScope() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> GrantLog.ofPlan(workspace),
                            "a workspace has no plan grant store"),
                    () -> assertThrows(IllegalArgumentException.class, () -> GrantLog.ofWorkspace(plan),
                            "a plan has no project grant store"),
                    () -> assertThrows(IllegalArgumentException.class, () -> GrantLog.ofEntry(plan, entryId),
                            "an entry belongs to the workspace scope"));
        }

        @Test
        @DisplayName("each read back the line appended to them, and no other store reads it")
        void eachReadsItsOwnLine() {
            var planGrant = grant();
            var entryGrant = grant();
            var workspaceGrant = grant();

            append(ofPlan, planGrant);
            append(ofEntry, entryGrant);
            append(ofWorkspace, workspaceGrant);

            assertAll(
                    () -> assertEquals(List.of(planGrant), ofPlan.read().records(), "the plan reads its line alone"),
                    () -> assertEquals(List.of(entryGrant), ofEntry.read().records(),
                            "the entry reads its line alone"),
                    () -> assertEquals(List.of(workspaceGrant), ofWorkspace.read().records(),
                            "the workspace reads its line alone"),
                    () -> assertEquals(List.of(entryGrant, workspaceGrant), GrantLog.forStart(project, entryId),
                            "a start reads the entry's and the workspace's"),
                    () -> assertEquals(List.of(workspaceGrant),
                            GrantLog.forStart(project, anotherEntry()),
                            "another start reads the workspace's alone"));
        }

        @Test
        @DisplayName("of the project gives a start nothing once its enrolment ended, while the entry's grant stays")
        void theProjectsGrantsEndWithItsEnrolment() {
            var entryGrant = grant();
            var workspaceGrant = grant();
            append(ofEntry, entryGrant);
            append(ofWorkspace, workspaceGrant);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(project.lockKey());
                project.startEnrolment(transaction, workspaceGrant.at());
            }

            assertAll(
                    () -> assertEquals(List.of(entryGrant), GrantLog.forStart(project, entryId),
                            "the start keeps the entry's grant alone"),
                    () -> assertEquals(List.of(workspaceGrant), ofWorkspace.read().records(),
                            "the project's line stays in its store"));
        }

        @Test
        @DisplayName("are covered by the digest sidecar of their scope")
        void areCoveredByTheSidecar() {
            var planGrant = grant();
            var entryGrant = grant();
            var workspaceGrant = grant();

            append(ofPlan, planGrant);
            append(ofEntry, entryGrant);
            append(ofWorkspace, workspaceGrant);

            var workspaceSidecar = DigestSidecar.load(workspace.sidecarFile());
            assertAll(
                    () -> assertEquals(Optional.of(StoreDigest.of(line(planGrant))),
                            DigestSidecar.load(plan.sidecarFile()).digest("grants.jsonl"),
                            "the plan's sidecar covers its store"),
                    () -> assertEquals(Optional.of(StoreDigest.of(line(entryGrant))),
                            workspaceSidecar.digest(ofEntry.storePath()), "the workspace's covers the entry's"),
                    () -> assertEquals(Optional.of(StoreDigest.of(line(workspaceGrant))),
                            workspaceSidecar.digest("workspace/grants.jsonl"),
                            "the workspace's covers the project's"));
        }

        @Test
        @DisplayName("write a line only when the caller commits, and refuse a transaction of another scope")
        void writeAtCommit() {
            var grant = grant();
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                transaction.acquire(workspace.lockKey());
                var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
                var other = ScopeTransaction.open(transaction, workspace, audit, CLOCK);
                ofPlan.append(write, grant);

                assertAll(
                        () -> assertFalse(Files.exists(ofPlan.store()), "nothing is written before the commit"),
                        () -> assertThrows(IllegalArgumentException.class, () -> ofPlan.append(other, grant),
                                "another scope's transaction is refused"));
                write.commit();
            }

            assertArrayEquals(line(grant), bytes(ofPlan), "the store holds exactly the one line");
        }
    }

    private static byte[] bytes(GrantLog log) {
        try {
            return Files.readAllBytes(log.store());
        } catch (IOException e) {
            throw new AssertionError("the store cannot be read", e);
        }
    }

    @Nested
    @DisplayName("a store that was written outside a transaction")
    class Tampering {

        static Stream<Arguments> kinds() {
            return Stream.of(Arguments.of("the plan's"), Arguments.of("the entry's"), Arguments.of("the workspace's"));
        }

        private GrantLog store(String kind) {
            return switch (kind) {
                case "the plan's" -> ofPlan;
                case "the entry's" -> ofEntry;
                default -> ofWorkspace;
            };
        }

        @ParameterizedTest(name = "{0} store")
        @MethodSource("kinds")
        @DisplayName("is a digest breach, and its lines grant nothing")
        void isADigestBreach(String kind) throws Exception {
            var log = store(kind);
            var granted = grant();
            var forged = grant();
            append(log, granted);
            var verifiedBefore = log.readVerified().records();

            Files.write(log.store(), line(forged), StandardOpenOption.APPEND);

            ScopeIntegrity.Verification verification;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(log.scope().lockKey());
                verification = ScopeIntegrity.verify(transaction, log.scope(), log.storePath(), audit);
            }
            assertAll(
                    () -> assertEquals(List.of(granted), verifiedBefore, "the appended line counts before the edit"),
                    () -> assertInstanceOf(ScopeIntegrity.Mismatch.class, verification,
                            "the edited store is a digest breach"),
                    () -> assertEquals(List.of(granted, forged), log.read().records(),
                            "the plain read still shows both lines"),
                    () -> assertEquals(List.of(), log.readVerified().records(),
                            "the breached store grants nothing"));
        }

        @Test
        @DisplayName("and that no transaction ever wrote grants nothing either")
        void anUntrackedStoreGrantsNothing() throws Exception {
            Files.write(ofPlan.store(), line(grant()));

            assertAll(
                    () -> assertEquals(1, ofPlan.read().records().size(), "the plain read shows the forged line"),
                    () -> assertEquals(List.of(), ofPlan.readVerified().records(),
                            "an untracked store grants nothing"));
        }

        @Test
        @DisplayName("and an absent store is not decided on while the journal of its scope is open")
        void anAbsentStoreBesideAnOpenJournalIsNotDecidable() throws Exception {
            var control = ofPlan.readIfVerified();

            Files.write(plan.journalFile(), new byte[0]);

            assertAll(
                    () -> assertTrue(control.isPresent(), "control: the absent store is verified empty"),
                    () -> assertTrue(ofPlan.readIfVerified().isEmpty(),
                            "an open journal leaves the store undecided"));
        }

        @Test
        @DisplayName("while a store that does not exist is the verified empty store")
        void anAbsentStoreIsEmpty() {
            assertAll(
                    () -> assertEquals(List.of(), ofPlan.readVerified().records(), "an absent store has no line"),
                    () -> assertEquals(List.of(), ofPlan.read().entries(), "an absent store reads as empty"),
                    () -> assertEquals(List.of(), GrantLog.forStart(project, entryId),
                            "a start without stores has no grant"));
        }
    }

    @Nested
    @DisplayName("a torn tail")
    class TornTail {

        @Test
        @DisplayName("is reported by a read and never read as a line, as the other JSONL stores do (wire contract)")
        void isReportedNotRead() throws Exception {
            var grant = grant();
            append(ofPlan, grant);
            Files.writeString(ofPlan.store(), "{\"format_version\":1,\"org\":", StandardOpenOption.APPEND);

            var lines = ofPlan.read();

            assertAll(
                    () -> assertEquals(List.of(grant), lines.records(), "the complete line stays readable"),
                    () -> assertEquals(Long.valueOf(line(grant).length), lines.tornTailOffset(),
                            "the torn tail begins after the last line"));
        }

        @Test
        @DisplayName("is cut off by the next append, which records the repair in the audit log")
        void isRepairedByTheNextAppend() throws Exception {
            var first = grant();
            var second = grant();
            append(ofPlan, first);
            Files.writeString(ofPlan.store(), "{\"format_version\":1,\"org\":", StandardOpenOption.APPEND);

            append(ofPlan, second);

            var lines = ofPlan.read();
            assertAll(
                    () -> assertEquals(List.of(first, second), lines.records(), "both lines follow each other"),
                    () -> assertNull(lines.tornTailOffset(), "the torn tail is gone"),
                    () -> assertTrue(auditEvents.getValues().stream()
                                    .anyMatch(event -> AuditEvent.JSONL_TAIL_REPAIRED.equals(event.event())),
                            "the repair is recorded in the audit log"),
                    () -> assertEquals(List.of(first, second), ofPlan.readVerified().records(),
                            "the repaired store is verified again"));
        }

        @Test
        @DisplayName("leaves a malformed complete line in place, refused with its number (wire contract)")
        void aMalformedLineIsRefusedInPlace() throws Exception {
            var grant = grant();
            Files.write(ofPlan.store(), ("{\"format_version\":1,\"org\":\"o\",\"repo\":\"o/r\"}\n"
                    + new String(line(grant), UTF_8)).getBytes(UTF_8));

            var lines = ofPlan.read();

            assertAll(
                    () -> assertEquals(List.of(grant), lines.records(), "the readable line stays readable"),
                    () -> assertEquals(1, lines.refused().size(), "the malformed line is refused"),
                    () -> assertEquals(1L, lines.refused().getFirst().line(), "the refusal names line 1"));
        }
    }

    @Nested
    @DisplayName("the lines a plan's store holds")
    class PlanLines {

        @Test
        @DisplayName("grant the plan only when they were given after the plan was created")
        void grantOnlySinceTheCreation() {
            var createdAt = Instant.ofEpochSecond(Generators.longs(1_000_000_000L, 2_000_000_000L).next());
            var ofTheStart = grant().toBuilder().at(createdAt.minusSeconds(1)).build();
            var atTheCreation = grant().toBuilder().at(createdAt).build();
            var ofThePlan = GrantRecordGenerator.grant(GrantRecordGenerator.project(), Access.READ).toBuilder()
                    .at(createdAt.plusMillis(1)).build();
            append(ofPlan, ofTheStart);
            append(ofPlan, atTheCreation);
            append(ofPlan, ofThePlan);

            var lines = ofPlan.read();

            assertAll(
                    () -> assertEquals(3, lines.records().size(), "the store records all three lines"),
                    () -> assertEquals(List.of(ofThePlan), lines.grantedSince(createdAt),
                            "only the line after the creation grants"));
        }
    }
}
