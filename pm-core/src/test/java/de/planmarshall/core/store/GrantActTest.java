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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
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

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.GrantAct.Granted;
import de.planmarshall.core.store.GrantAct.Refusal;
import de.planmarshall.core.store.GrantAct.Refused;
import de.planmarshall.core.store.GrantAct.Request;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.OrgTarget;
import de.planmarshall.core.store.GrantRecord.ProjectTarget;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.GrantRecord.Target;
import de.planmarshall.core.store.ScopeTransaction.Step;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.GrantRecordGenerator;

/**
 * The operator's act {@code grant-access} (PM-SEC-2, PM-SEC-6; Store Schemas § Access Grant Record, § Audit Log): an
 * accepted grant appends one line to the store it belongs to and owes the {@code operator} record
 * {@code access_granted} in the same transaction; a grant for the project itself, for a project that is not enrolled,
 * for an ended plan and for a provider target with another access than read is refused with its code and writes
 * nothing; a repeated act appends nothing. The refusal codes, the event name and the detail keys are contracts and
 * written as literals; the projects, the plan, the entry, the targets and the reasons are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Operator act grant-access")
class GrantActTest {

    @TempDir
    Path base;

    private String projectId;
    private String otherProject;
    private String planId;
    private EntryId entryId;
    private Instant createdAt;
    private Clock clock;
    private JournalScope plan;
    private JournalScope workspace;
    private EnrolmentStore enrolments;
    private GrantAct act;
    private RecordingLockManager locks;
    private Capture<AuditEvent> auditEvents;
    private AuditSink audit;
    private ProjectStore projectStore;

    @BeforeEach
    void createProject() throws IOException {
        projectId = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
        otherProject = "other-" + CoreGenerators.lowerCaseWords(3, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        createdAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        clock = Clock.fixed(createdAt.plusSeconds(Generators.integers(1, 100_000).next()), ZoneOffset.UTC);
        plan = JournalScope.plan(base, projectId, planId);
        workspace = JournalScope.workspace(base, projectId);
        Files.createDirectories(plan.journalFile().getParent());
        Files.createDirectories(workspace.journalFile().getParent());
        enrolments = new EnrolmentStore(base);
        enrol(projectId);
        enrol(otherProject);
        locks = new RecordingLockManager();
        auditEvents = newCapture(CaptureType.ALL);
        audit = AuditSinkDoubles.capturing(auditEvents);
        writeStatus("phase-5-execute");
        var entries = new PendingEntryStore(workspace);
        Files.createDirectories(entries.entryDirectory(entryId));
        Files.writeString(entries.store(entryId), "{}");
        act = new GrantAct(base, projectId, enrolments, clock);
        projectStore = new ProjectStore(base, projectId);
        try (var transaction = locks.openTransaction()) {
            projectStore.create(transaction, ProjectStoreIdentity.builder().projectId(projectId)
                    .projectRoot("/" + projectId).displayName(projectId).createdAt(createdAt).build());
        }
    }

    /** The enrolment listing reads the file names alone, so an enrolled project is a file of its id. */
    private void enrol(String project) throws IOException {
        Files.createDirectories(enrolments.directory());
        Files.writeString(enrolments.file(project), "{}");
    }

    private void writeStatus(String phase) {
        var status = PlanArchiveFixtures.statusOf(planId, phase, "completed".equals(phase) ? "merged" : null)
                .toBuilder().createdAt(createdAt).phaseEnteredAt(createdAt).updatedAt(createdAt).build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, clock);
            new WorkflowStatusStore(plan).write(write, status);
            write.commit();
        }
    }

    private static Request request(Target target, Access access) {
        return Request.builder().target(target).access(access).reason(CoreGenerators.punctuatedTexts(1, 60).next())
                .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 12).next())).build();
    }

    private GrantAct.Outcome toPlan(GrantAct grantAct, AuditSink sink, Request request) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            return grantAct.grantToPlan(transaction, sink, planId, request);
        }
    }

    private GrantAct.Outcome toPlan(Request request) {
        return toPlan(act, audit, request);
    }

    private GrantAct.Outcome toStart(Request request) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            return act.grantToStart(transaction, audit, entryId, request);
        }
    }

    private GrantAct.Outcome toProject(Request request) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            return act.grantToProject(transaction, audit, request);
        }
    }

    private List<AuditEvent> granted() {
        return auditEvents.getValues().stream().filter(event -> AuditEvent.ACCESS_GRANTED.equals(event.event()))
                .toList();
    }

    /** The bytes of every file below the base, by its path: what "both stores byte-equal" compares. */
    private Map<String, String> everything() throws IOException {
        try (var walk = Files.walk(base)) {
            return walk.filter(Files::isRegularFile).collect(Collectors.toMap(
                    file -> base.relativize(file).toString(), GrantActTest::content));
        }
    }

    private static String content(Path file) {
        try {
            return Arrays.toString(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Nested
    @DisplayName("an accepted grant")
    class Accepted {

        @Test
        @DisplayName("to a plan appends the line and owes the operator record access_granted (audit contract)")
        void toAPlan() {
            var request = request(new ProjectTarget(otherProject), Access.READ_WRITE);

            var outcome = toPlan(request);

            var grant = assertInstanceOf(Granted.class, outcome, "the grant should be accepted").grant();
            var event = granted().getFirst();
            assertAll(
                    () -> assertTrue(((Granted) outcome).appended(), "the act should append the line"),
                    () -> assertTrue(((Granted) outcome).effective(), "the line should grant at once"),
                    () -> assertEquals(List.of(grant), GrantLog.ofPlan(plan).readVerified().records(),
                            "the plan's store should hold the one line"),
                    () -> assertEquals(clock.instant(), grant.at(), "the line is stamped by the clock"),
                    () -> assertEquals(1, granted().size(), "one audit record mirrors the line"),
                    () -> assertEquals("operator", event.category(), "the record is an operator record"),
                    () -> assertEquals("succeeded", event.outcome(), "the record reports the success"),
                    () -> assertEquals(planId, event.details().get("plan_id"), "the record names the plan"),
                    () -> assertFalse(event.details().containsKey("entry_id"), "a plan's grant names no entry"),
                    () -> assertEquals(projectId, event.details().get("project_id"),
                            "the record names the project"),
                    () -> assertEquals(otherProject, event.details().get("target"), "the record names the target"),
                    () -> assertEquals("read-write", event.details().get("access"), "the record names the access"),
                    () -> assertEquals(request.reason(), event.details().get("reason"),
                            "the record carries the reason"),
                    () -> assertEquals("cli", event.details().get("channel"), "the record names the channel"),
                    () -> assertFalse(event.details().containsKey("device_id"), "a cli act names no device"),
                    () -> assertEquals(request.operator().osPrincipal(), event.details().get("os_principal"),
                            "the record names the principal"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    CoreLogMessages.INFO.ACCESS_GRANTED.resolveIdentifierString());
        }

        @Test
        @DisplayName("given once for a start goes to the entry's store and names the entry (audit contract)")
        void toAStart() {
            var target = GrantRecordGenerator.repoOnAnotherForge();

            var outcome = toStart(request(target, Access.READ));

            var grant = assertInstanceOf(Granted.class, outcome, "the grant should be accepted").grant();
            var event = granted().getFirst();
            assertAll(
                    () -> assertEquals(List.of(grant), GrantLog.ofEntry(workspace, entryId).readVerified().records(),
                            "the entry's store should hold the line"),
                    () -> assertEquals(List.of(), GrantLog.ofWorkspace(workspace).read().records(),
                            "the project's store should hold none"),
                    () -> assertEquals(entryId.value(), event.details().get("entry_id"),
                            "the record names the entry"),
                    () -> assertFalse(event.details().containsKey("plan_id"), "a start's grant names no plan"),
                    () -> assertEquals(target.repo(), event.details().get("target"),
                            "the record names the repository"));
        }

        @Test
        @DisplayName("given for the project goes to the workspace's store and names the project alone")
        void toTheProject() {
            var target = GrantRecordGenerator.repo();

            var outcome = toProject(request(target, Access.READ));

            var grant = assertInstanceOf(Granted.class, outcome, "the grant should be accepted").grant();
            var event = granted().getFirst();
            assertAll(
                    () -> assertEquals(List.of(grant), GrantLog.ofWorkspace(workspace).readVerified().records(),
                            "the project's store should hold the line"),
                    () -> assertEquals(List.of(grant), GrantLog.forStart(projectStore, entryId),
                            "every start of the project reads it"),
                    () -> assertFalse(event.details().containsKey("plan_id"), "a project grant names no plan"),
                    () -> assertFalse(event.details().containsKey("entry_id"), "a project grant names no entry"),
                    () -> assertEquals(projectId, event.details().get("project_id"),
                            "the record names the project"));
        }

        @Test
        @DisplayName("given for the project again under a new enrolment appends its line, stamped after it began")
        void toTheProjectUnderANewEnrolment() {
            var request = request(GrantRecordGenerator.repo(), Access.READ);
            var first = assertInstanceOf(Granted.class, toProject(request), "the grant should be accepted").grant();
            var repeated = toProject(request);
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(projectStore.lockKey());
                projectStore.startEnrolment(transaction, clock.instant());
            }

            var second = assertInstanceOf(Granted.class, toProject(request), "the grant should be accepted");

            assertAll(
                    () -> assertEquals(new Granted(first, false, true), repeated,
                            "the same act under one enrolment writes nothing"),
                    () -> assertTrue(second.appended(), "the ended line should be no earlier act"),
                    () -> assertTrue(second.grant().at().isAfter(clock.instant()),
                            "the grant should lie after the enrolment"),
                    () -> assertEquals(List.of(second.grant()), GrantLog.forStart(projectStore, entryId),
                            "a start should read the new grant alone"));
        }

        @Test
        @DisplayName("for the project is refused enrolment_not_in_force while it is unenrolled, and writes nothing")
        void toAnUnenrolledProject() throws Exception {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(projectStore.lockKey());
                projectStore.writeUnenrolledAt(transaction, clock.instant());
            }
            var before = everything();

            var outcome = toProject(request(GrantRecordGenerator.repo(), Access.READ));

            assertAll(
                    () -> assertEquals(new Refused(Refusal.ENROLMENT_NOT_IN_FORCE), outcome,
                            "a grant without an enrolment is refused"),
                    () -> assertEquals("enrolment_not_in_force", Refusal.ENROLMENT_NOT_IN_FORCE.code(),
                            "the code of the refusal is the contract"),
                    () -> assertEquals(before, everything(), "nothing should be written"));
        }

        @Test
        @DisplayName("is idempotent: a second identical act appends nothing and owes no second record")
        void isIdempotent() throws Exception {
            var request = request(new OrgTarget("org-" + CoreGenerators.lowerCaseWords(3, 12).next()), Access.READ);
            var first = toPlan(request);
            var afterFirst = everything();

            var second = toPlan(new GrantAct(base, projectId, enrolments,
                    Clock.offset(clock, Duration.ofSeconds(5))), audit, request);

            assertAll(
                    () -> assertFalse(assertInstanceOf(Granted.class, second, "the grant should hold as granted").appended(),
                            "the second act should append nothing"),
                    () -> assertEquals(((Granted) first).grant(), ((Granted) second).grant(),
                            "the second act answers the first line"),
                    () -> assertEquals(afterFirst, everything(), "no byte should change"),
                    () -> assertEquals(1, granted().size(), "no second audit record should be owed"));
        }

        @Test
        @DisplayName("on the web channel names the paired device in its record (audit contract: device_id)")
        void aWebActNamesItsDevice() {
            // The form of a device id is the contract: dev- and 12 hex digits.
            var device = "dev-%012x".formatted(Generators.longs(0, 0xFFFF_FFFF_FFFFL).next());
            var request = request(new ProjectTarget(otherProject), Access.READ).toBuilder()
                    .operator(new Operator(Channel.WEB, device, CoreGenerators.lowerCaseWords(3, 12).next())).build();

            toPlan(request);

            var details = granted().getFirst().details();
            assertAll(
                    () -> assertEquals("web", details.get("channel"), "the record names the web channel"),
                    () -> assertEquals(device, details.get("device_id"), "the record names the device"));
        }

        @Test
        @DisplayName("is refused on a store edited past the digest sidecar: no line is taken over or answered")
        void anEditedStoreIsNotBuiltOn() throws Exception {
            var first = request(new ProjectTarget(otherProject), Access.READ);
            toPlan(first);
            var forged = request(GrantRecordGenerator.org(), Access.READ);
            var forgedLine = GrantRecord.builder().target(forged.target()).access(forged.access())
                    .reason(forged.reason()).operator(forged.operator()).at(clock.instant().plusSeconds(1)).build();
            Files.write(GrantLog.ofPlan(plan).store(), (new String(GrantCodec.write(forgedLine), UTF_8) + "\n")
                    .getBytes(UTF_8), StandardOpenOption.APPEND);
            var before = everything();
            var another = request(GrantRecordGenerator.repo(), Access.READ);

            assertAll(
                    () -> assertThrows(IllegalStateException.class, () -> toPlan(forged),
                            "the forged line is no earlier act"),
                    () -> assertThrows(IllegalStateException.class, () -> toPlan(another),
                            "no grant is appended to the edit"),
                    () -> assertEquals(before, everything(), "the refused acts write nothing"),
                    () -> assertEquals(1, granted().size(), "no audit record is owed for them"));
        }

        @Test
        @DisplayName("is refused on a status edited past the digest sidecar: neither phase nor cutoff is taken from it")
        void anEditedStatusIsNotBuiltOn() throws Exception {
            var control = toPlan(request(GrantRecordGenerator.org(), Access.READ));
            var status = new WorkflowStatusStore(plan).read().orElseThrow();
            Files.write(new WorkflowStatusStore(plan).store(), WorkflowStatusCodec.write(
                    status.toBuilder().createdAt(createdAt.minusSeconds(2)).build()));
            var before = everything();
            var request = request(new ProjectTarget(otherProject), Access.READ);

            assertAll(
                    () -> assertInstanceOf(Granted.class, control, "control: the written status is built on"),
                    () -> assertThrows(IllegalStateException.class, () -> toPlan(request),
                            "an edited status decides no act"),
                    () -> assertEquals(before, everything(), "the refused act writes nothing"));
        }

        @Test
        @DisplayName("with another reason is another act and appends its own line")
        void anotherReasonIsAnotherAct() {
            var target = new ProjectTarget(otherProject);
            toPlan(request(target, Access.READ));

            toPlan(request(target, Access.READ).toBuilder()
                    .reason(CoreGenerators.lowerCaseWords(20, 30).next()).build());

            assertEquals(2, GrantLog.ofPlan(plan).read().records().size(), "each act has its own line");
        }

        @Test
        @DisplayName("to a plan is stamped after the plan's creation where the clock does not lie after it")
        void isStampedAfterTheCreation() {
            var early = new GrantAct(base, projectId, enrolments, Clock.fixed(createdAt.minusSeconds(60),
                    ZoneOffset.UTC));

            var outcome = toPlan(early, audit, request(new ProjectTarget(otherProject), Access.READ));

            var grant = assertInstanceOf(Granted.class, outcome, "the grant should be accepted").grant();
            assertAll(
                    () -> assertTrue(grant.at().isAfter(createdAt), "the line lies after the creation"),
                    () -> assertEquals(List.of(grant), GrantLog.ofPlan(plan).read().grantedSince(createdAt),
                            "the line counts as the plan's grant"));
        }

        @Test
        @DisplayName("is appended beside the lines of the start: an identical moved line is no earlier act")
        void aMovedLineIsNoEarlierAct() {
            var request = request(GrantRecordGenerator.repo(), Access.READ);
            var ofTheStart = GrantRecord.builder().target(request.target()).access(request.access())
                    .reason(request.reason()).operator(request.operator()).at(createdAt.minusSeconds(1)).build();
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                var write = ScopeTransaction.open(transaction, plan, audit, clock);
                GrantLog.ofPlan(plan).append(write, ofTheStart);
                write.commit();
            }

            var outcome = toPlan(request);

            assertAll(
                    () -> assertTrue(assertInstanceOf(Granted.class, outcome, "the grant should hold as granted").appended(),
                            "the plan's grant should be appended"),
                    () -> assertEquals(2, GrantLog.ofPlan(plan).read().records().size(),
                            "the store holds the start's and the plan's"));
        }
    }

    @Nested
    @DisplayName("a refused grant")
    class Refusals {

        static Stream<Arguments> providerTargets() {
            return Stream.of(Arguments.of("an organisation", GrantRecordGenerator.org()),
                    Arguments.of("a repository", GrantRecordGenerator.repo()),
                    Arguments.of("a repository of another forge", GrantRecordGenerator.repoOnAnotherForge()));
        }

        private void assertRefused(Refusal refusal, String code, GrantAct.Outcome outcome,
                Map<String, String> before) throws IOException {
            var after = everything();
            assertAll(
                    () -> assertEquals(new Refused(refusal), outcome, "the act should be refused with its code"),
                    () -> assertEquals(code, refusal.code(), "the code is the contract of the answer"),
                    () -> assertEquals(before, after, "the grant store and the audit stay byte-equal"),
                    () -> assertEquals(List.of(), granted(), "no audit record should be owed"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.ACCESS_GRANT_REFUSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("for the plan's own project answers own_project and writes nothing (code contract)")
        void ownProject() throws Exception {
            toPlan(request(new ProjectTarget(otherProject), Access.READ));
            auditEvents.reset();
            var before = everything();

            var outcome = toPlan(request(new ProjectTarget(projectId), Access.READ));

            assertRefused(Refusal.OWN_PROJECT, "own_project", outcome, before);
        }

        @Test
        @DisplayName("for a project that is not enrolled answers project_not_enrolled (code contract)")
        void unenrolledProject() throws Exception {
            var before = everything();

            var outcome = toPlan(request(GrantRecordGenerator.project(), Access.READ));

            assertRefused(Refusal.PROJECT_NOT_ENROLLED, "project_not_enrolled", outcome, before);
        }

        @ParameterizedTest(name = "a plan that ended {0}")
        @MethodSource("endedPhases")
        @DisplayName("for an ended plan answers plan_ended and writes nothing (code contract)")
        void endedPlan(String phase) throws Exception {
            writeStatus(phase);
            var before = everything();

            var outcome = toPlan(request(new ProjectTarget(otherProject), Access.READ));

            assertRefused(Refusal.PLAN_ENDED, "plan_ended", outcome, before);
        }

        static Stream<String> endedPhases() {
            return WorkflowStatus.TERMINAL_PHASES.stream();
        }

        @Test
        @DisplayName("for an ended plan that lies in the archive answers plan_ended and writes nothing (code contract)")
        void archivedPlan() throws Exception {
            writeStatus("completed");
            PlanArchive.Outcome archived;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                archived = PlanArchive.archive(transaction, new ProjectStore(base, projectId), planId);
            }
            var before = everything();

            var outcome = toPlan(request(new ProjectTarget(otherProject), Access.READ));

            assertInstanceOf(PlanArchive.Archived.class, archived, "the ended plan should be archived first");
            assertFalse(Files.exists(plan.pathBase()), "the plan should no longer lie below plans");
            assertRefused(Refusal.PLAN_ENDED, "plan_ended", outcome, before);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("providerTargets")
        @DisplayName("of another access than read for a provider target answers access_not_read (code contract)")
        void providerWrite(String kind, Target target) throws Exception {
            var before = everything();

            var outcome = toPlan(request(target, Access.READ_WRITE));

            assertRefused(Refusal.ACCESS_NOT_READ, "access_not_read", outcome, before);
        }

        @Test
        @DisplayName("is refused the same way for a start and for the project")
        void forAStartAndTheProject() throws Exception {
            var before = everything();

            var start = toStart(request(new ProjectTarget(projectId), Access.READ));
            var project = toProject(request(new RepoTarget(GrantRecordGenerator.repo().repo(), null),
                    Access.READ_WRITE));

            assertAll(
                    () -> assertEquals(new Refused(Refusal.OWN_PROJECT), start, "a start refuses its own project"),
                    () -> assertEquals(new Refused(Refusal.ACCESS_NOT_READ), project,
                            "the project refuses a provider write"),
                    () -> assertEquals(before, everything(), "nothing should be written"));
        }

        @Test
        @DisplayName("and the same grant with read for an enrolled other project is accepted (matched control)")
        void theControlIsAccepted() {
            var outcome = toPlan(request(new ProjectTarget(otherProject), Access.READ));

            assertInstanceOf(Granted.class, outcome, "the control grant should be accepted");
        }

        @Test
        @DisplayName("for a plan or an entry that does not exist is an argument error, and nothing is written")
        void unknownScope() throws Exception {
            var before = everything();
            var unknownPlan = "plan-" + CoreGenerators.lowerCaseWords(13, 20).next();
            var unknownEntry = new EntryId("ent-%016x".formatted(
                    Long.parseUnsignedLong(entryId.value().substring(4), 16) ^ 1L));
            var request = request(new ProjectTarget(otherProject), Access.READ);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> act.grantToPlan(transaction, audit, unknownPlan, request),
                                "an unknown plan is an argument error"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> act.grantToStart(transaction, audit, unknownEntry, request),
                                "an unknown entry is an argument error"));
            }
            assertEquals(before, everything(), "nothing should be written");
        }
    }

    @Nested
    @DisplayName("the line and its audit record are one transaction")
    class OneTransaction {

        private GrantAct stoppingAfter(Step stop) {
            return new GrantAct(base, projectId, enrolments, clock, (step, _) -> {
                if (step == stop) {
                    throw new AuditSinkDoubles.ProcessStopped();
                }
            });
        }

        @Test
        @DisplayName("a write that fails before the audit record is durable in the journal leaves no grant line")
        void aFailedAuditWriteLeavesNoLine() {
            var request = request(new ProjectTarget(otherProject), Access.READ);
            var failing = stoppingAfter(Step.STAGE);

            assertThrows(AuditSinkDoubles.ProcessStopped.class, () -> toPlan(failing, audit, request),
                    "the write should stop before the journal");

            assertAll(
                    () -> assertFalse(Files.exists(plan.journalFile()), "the record was never journaled"),
                    () -> assertEquals(List.of(), GrantLog.ofPlan(plan).read().records(),
                            "no grant line should exist"),
                    () -> assertEquals(List.of(), granted(), "no audit record should exist"));
        }

        @Test
        @DisplayName("a stop after the journal is completed by the recovery with both the line and the record")
        void aStopAfterTheJournalIsCompleted() {
            var request = request(new ProjectTarget(otherProject), Access.READ);
            var stopping = stoppingAfter(Step.JOURNAL);

            assertThrows(AuditSinkDoubles.ProcessStopped.class, () -> toPlan(stopping, audit, request),
                    "the write should stop after the journal");
            var before = GrantLog.ofPlan(plan).read().records();
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                JournalRecovery.recover(transaction, plan, audit);
            }

            assertAll(
                    () -> assertEquals(List.of(), before, "the stop left no line yet"),
                    () -> assertEquals(1, GrantLog.ofPlan(plan).readVerified().records().size(),
                            "the recovery should append the line"),
                    () -> assertEquals(1, granted().size(), "the recovery should hand the record over"),
                    () -> assertEquals(otherProject, granted().getFirst().details().get("target"),
                            "the recovered record names the target"));
        }

        @Test
        @DisplayName("a record the audit sink refuses stays owed, and its line grants nothing until it is handed over")
        void aRefusedRecordStaysOwed() {
            Capture<AuditEvent> later = newCapture(CaptureType.ALL);
            var refusing = AuditSinkDoubles.refusing(later);
            var request = request(new ProjectTarget(otherProject), Access.READ);

            var outcome = toPlan(act, refusing, request);
            var owed = Files.exists(plan.journalFile());
            var grantingWhileOwed = GrantLog.ofPlan(plan).readIfVerified();
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                JournalRecovery.recover(transaction, plan, refusing);
            }

            assertAll(
                    () -> assertTrue(owed, "the journal should keep the refused record owed"),
                    () -> assertFalse(assertInstanceOf(Granted.class, outcome, "the line should be appended")
                            .effective(), "the act should say that the line grants nothing yet"),
                    () -> assertEquals(Optional.empty(), grantingWhileOwed,
                            "the line should grant nothing while its record is owed"),
                    () -> assertEquals(1, GrantLog.ofPlan(plan).readVerified().records().size(),
                            "the line should grant once the record is handed over"),
                    () -> assertEquals(1, GrantLog.ofPlan(plan).read().records().size(),
                            "the line is written once"),
                    () -> assertTrue(later.getValues().stream()
                                    .anyMatch(event -> AuditEvent.ACCESS_GRANTED.equals(event.event())),
                            "the recovery should hand the record over"),
                    () -> assertFalse(Files.exists(plan.journalFile()), "the journal should be closed then"));
        }
    }
}
