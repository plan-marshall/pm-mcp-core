/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.workspace;

import static java.nio.charset.StandardCharsets.UTF_8;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.GrantAct;
import de.planmarshall.core.store.GrantCodec;
import de.planmarshall.core.store.GrantLog;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.OrgTarget;
import de.planmarshall.core.store.GrantRecord.ProjectTarget;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.GrantRecord.Target;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PendingEntryCreation;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryRecord.Kind;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.GrantRecordGenerator;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.workspace.AccessGrantCheck.Granted;
import de.planmarshall.runtime.workspace.AccessGrantCheck.Held;
import de.planmarshall.runtime.workspace.AccessGrantCheck.Question;

/**
 * The access check and its hold (PM-SEC-2, PM-SEC-6, PM-WF-10; Credentials and Enrolment § Access to another project
 * or repository needs a grant): an access outside the project is held with {@code precondition_unmet} and the reason
 * {@code grant_missing} until the operator granted it, a read grant admits no write, the grant of another plan or of
 * another project admits nothing, a start is admitted by a grant in its own entry's store or in the project's and by
 * none in another entry's, and the lines a start moved into a plan's store grant that plan nothing. The grants are
 * given through the operator's act on the file lock manager of the runtime. The condition, the reason and the wire
 * forms of the port are contracts and written as literals; the projects, plans, entries and targets are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Access grant check")
class AccessGrantCheckTest {

    @TempDir
    Path base;

    private String projectId;
    private String otherProject;
    private String planId;
    private String otherPlan;
    private String providerHost;
    private EntryId entryId;
    private EntryId otherEntry;
    private Instant createdAt;
    private Clock clock;
    private JournalScope workspace;
    private final AuditSink audit = AuditSinkDoubles.capturing();
    private FileLockManager locks;
    private ProjectStore project;
    private GrantAct act;
    private AccessGrantCheck check;

    @BeforeEach
    void createProject() throws IOException {
        projectId = RuntimeGenerators.projectIds().next();
        otherProject = "other-" + CoreGenerators.lowerCaseWords(3, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        otherPlan = "second-" + CoreGenerators.lowerCaseWords(3, 12).next();
        providerHost = CoreGenerators.lowerCaseWords(3, 12).next() + ".example";
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE / 2).next()));
        otherEntry = new EntryId("ent-%016x".formatted(Generators.longs(Long.MAX_VALUE / 2 + 1, Long.MAX_VALUE)
                .next()));
        createdAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        clock = Clock.fixed(createdAt.plusSeconds(Generators.integers(1, 100_000).next()), ZoneOffset.UTC);
        workspace = JournalScope.workspace(base, projectId);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        var enrolments = new EnrolmentStore(base);
        Files.createDirectories(enrolments.directory());
        Files.writeString(enrolments.file(projectId), "{}");
        Files.writeString(enrolments.file(otherProject), "{}");
        locks = new FileLockManager(audit);
        project = new ProjectStore(base, projectId);
        try (var transaction = locks.openTransaction()) {
            project.create(transaction, ProjectStoreIdentity.builder().projectId(projectId)
                    .projectRoot("/" + projectId).displayName(projectId).createdAt(createdAt).build());
        }
        writePlan(planId);
        writePlan(otherPlan);
        createEntry(entryId);
        createEntry(otherEntry);
        act = new GrantAct(base, projectId, enrolments, clock);
        check = new AccessGrantCheck(base, projectId, providerHost);
    }

    private void writePlan(String plan) throws IOException {
        var status = WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(plan)
                .phase("phase-5-execute").state("execute.run").callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(createdAt).phaseEnteredAt(createdAt).updatedAt(createdAt)
                .retained(Map.of()).build();
        var scope = JournalScope.plan(base, projectId, plan);
        Files.createDirectories(scope.journalFile().getParent());
        writeStatus(scope, status);
    }

    /** Writes the status as the engine does, through a transaction, so that the digest sidecar covers it. */
    private void writeStatus(JournalScope scope, WorkflowStatus status) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, clock);
            new WorkflowStatusStore(scope).write(write, status);
            write.commit();
        }
    }

    private void createEntry(EntryId entry) {
        var at = createdAt.minusSeconds(60);
        var entryRecord = PendingEntryRecord.builder().entryId(entry).kind(Kind.PLAN).createdAt(at).updatedAt(at)
                .bootstrap(Bootstrap.builder().state("start.ready").callStack(List.of()).facts("{}").options("{}")
                        .build())
                .build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, audit, clock);
            new PendingEntryStore(workspace).create(write, entryRecord);
            write.commit();
        }
    }

    private static GrantAct.Request request(Target target, Access access) {
        return GrantAct.Request.builder().target(target).access(access)
                .reason(CoreGenerators.punctuatedTexts(1, 60).next())
                .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 12).next())).build();
    }

    private void grantToPlan(String plan, Target target, Access access) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(JournalScope.plan(base, projectId, plan).lockKey());
            assertInstanceOf(GrantAct.Granted.class, act.grantToPlan(transaction, audit, plan,
                    request(target, access)), "the operator's grant should be accepted");
        }
    }

    private void grantToStart(EntryId entry, Target target) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            assertInstanceOf(GrantAct.Granted.class, act.grantToStart(transaction, audit, entry,
                    request(target, Access.READ)), "the operator's grant should be accepted");
        }
    }

    private void grantToProject(Target target) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            assertInstanceOf(GrantAct.Granted.class, act.grantToProject(transaction, audit,
                    request(target, Access.READ)), "the operator's grant should be accepted");
        }
    }

    private Question ofPlan(Target target, Access access) {
        return Question.builder().target(target).access(access).planId(planId).build();
    }

    private Question ofStart(EntryId entry, Target target) {
        return Question.builder().target(target).access(Access.READ).entryId(entry).build();
    }

    /** The five access paths of the specification, each with the target its grant names. */
    enum AccessPath {
        ANOTHER_PROJECT("another project", ProjectTarget::new),
        ARCHIVED_PLAN("an archived plan of another project", ProjectTarget::new),
        SOURCE_ISSUE("a source issue of another repository", _ -> GrantRecordGenerator.repo()),
        ORG_SEARCH("an organisation search (--org)", _ -> GrantRecordGenerator.org()),
        REPO_SEARCH("a repository search (--repo)", _ -> GrantRecordGenerator.repoOnAnotherForge());

        private final String label;
        private final Function<String, Target> target;

        AccessPath(String label, Function<String, Target> target) {
            this.label = label;
            this.target = target;
        }

        Target target(String otherProject) {
            return target.apply(otherProject);
        }

        @Override
        public String toString() {
            return label;
        }
    }

    @Nested
    @DisplayName("an access of a plan")
    class OfAPlan {

        @ParameterizedTest(name = "to {0}")
        @EnumSource(AccessPath.class)
        @DisplayName("is held with precondition_unmet / grant_missing without a grant (condition contract)")
        void isHeldWithoutAGrant(AccessPath path) {
            var target = path.target(otherProject);

            var decision = check.check(ofPlan(target, Access.READ));

            var held = assertInstanceOf(Held.class, decision, "the access should be held");
            assertAll(
                    () -> assertEquals("precondition_unmet", held.condition(), "the hold is a precondition"),
                    () -> assertEquals("grant_missing", held.reason(), "the reason names the missing grant"),
                    () -> assertEquals(Map.of("reason", "grant_missing", "target", target.name(), "access", "read"),
                            held.facts(), "the facts name the target and the access"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.ACCESS_WITHOUT_GRANT_HELD.resolveIdentifierString());
        }

        @ParameterizedTest(name = "to {0}")
        @EnumSource(AccessPath.class)
        @DisplayName("proceeds with the grant, and the retry after the grant clears the hold")
        void proceedsWithTheGrant(AccessPath path) {
            var target = path.target(otherProject);
            var before = check.check(ofPlan(target, Access.READ));

            grantToPlan(planId, target, Access.READ);
            var retried = check.check(ofPlan(target, Access.READ));

            assertAll(
                    () -> assertInstanceOf(Held.class, before, "the access is held before the grant"),
                    () -> assertEquals(target, assertInstanceOf(Granted.class, retried,
                            "the retry should proceed").grant().target(), "the answer names the grant"));
        }

        @Test
        @DisplayName("to write is refused by a read grant and admitted by a read-write grant")
        void aReadGrantAdmitsNoWrite() {
            var target = new ProjectTarget(otherProject);
            grantToPlan(planId, target, Access.READ);
            var read = check.check(ofPlan(target, Access.READ));
            var write = check.check(ofPlan(target, Access.READ_WRITE));

            grantToPlan(planId, target, Access.READ_WRITE);
            var afterTheWriteGrant = check.check(ofPlan(target, Access.READ_WRITE));

            assertAll(
                    () -> assertInstanceOf(Granted.class, read, "the read grant admits the read"),
                    () -> assertInstanceOf(Held.class, write, "the read grant admits no write"),
                    () -> assertEquals(Access.READ_WRITE, assertInstanceOf(Granted.class, afterTheWriteGrant,
                            "the write grant admits the write").grant().access(), "the write grant answers"));
        }

        @Test
        @DisplayName("is not satisfied by the grant another plan holds for the same target (matched control)")
        void isNotSatisfiedByAnotherPlansGrant() {
            var target = new ProjectTarget(otherProject);

            grantToPlan(otherPlan, target, Access.READ_WRITE);

            assertAll(
                    () -> assertInstanceOf(Held.class, check.check(ofPlan(target, Access.READ)),
                            "another plan's grant admits nothing"),
                    () -> assertInstanceOf(Granted.class, check.check(Question.builder().target(target)
                            .access(Access.READ).planId(otherPlan).build()), "the granted plan itself proceeds"));
        }

        @Test
        @DisplayName("is not satisfied by the plan's own grant for another project (matched control)")
        void isNotSatisfiedByAGrantForAnotherProject() throws Exception {
            var target = new ProjectTarget(otherProject);
            var third = new ProjectTarget("third-" + CoreGenerators.lowerCaseWords(3, 12).next());
            Files.writeString(new EnrolmentStore(base).file(third.projectId()), "{}");

            grantToPlan(planId, third, Access.READ_WRITE);

            assertAll(
                    () -> assertInstanceOf(Held.class, check.check(ofPlan(target, Access.READ)),
                            "a grant for another project admits nothing"),
                    () -> assertInstanceOf(Granted.class, check.check(ofPlan(third, Access.READ)),
                            "the granted project itself is admitted"));
        }

        @Test
        @DisplayName("of a start is held and logged where the project's store cannot tell its enrolment")
        void aStoreThatCannotTellGrantsNothing() throws Exception {
            var repository = GrantRecordGenerator.repo();
            grantToProject(repository);
            Files.delete(project.identityFile());

            var decision = check.check(ofStart(entryId, repository));

            assertInstanceOf(Held.class, decision, "a store that cannot tell grants nothing");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.GRANT_STORE_NOT_DECIDABLE.resolveIdentifierString());
        }

        @Test
        @DisplayName("keeps its own grant when the project's enrolment begins anew (control)")
        void keepsItsGrantUnderANewEnrolment() {
            var repository = GrantRecordGenerator.repo();
            grantToPlan(planId, repository, Access.READ);
            grantToProject(repository);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(project.lockKey());
                project.startEnrolment(transaction, clock.instant());
            }

            assertAll(
                    () -> assertInstanceOf(Granted.class, check.check(ofPlan(repository, Access.READ)),
                            "a plan's grant holds until the plan ends"),
                    () -> assertInstanceOf(Held.class, check.check(ofStart(entryId, repository)),
                            "the project's grant ended"));
        }

        @Test
        @DisplayName("is not satisfied by a grant of the project's store, which starts read and plans do not")
        void isNotSatisfiedByTheProjectsStore() {
            var repository = GrantRecordGenerator.repo();

            grantToProject(repository);

            assertAll(
                    () -> assertInstanceOf(Held.class, check.check(ofPlan(repository, Access.READ)),
                            "a plan reads its own store alone"),
                    () -> assertInstanceOf(Granted.class, check.check(ofStart(entryId, repository)),
                            "a start of the project is admitted"));
        }

        @Test
        @DisplayName("to a repository is admitted by its repository grant alone, not by the organisation's")
        void anOrganisationGrantOpensNoRepository() {
            var org = GrantRecordGenerator.org();
            var repository = new RepoTarget(org.org() + "/" + CoreGenerators.lowerCaseWords(3, 12).next(), null);
            grantToPlan(planId, org, Access.READ);

            var decision = check.check(ofPlan(repository, Access.READ));

            assertAll(
                    () -> assertInstanceOf(Held.class, decision, "the organisation grant opens no repository"),
                    () -> assertInstanceOf(Granted.class, check.check(ofPlan(new OrgTarget(org.org()), Access.READ)),
                            "the organisation search itself proceeds"));
        }

        @Test
        @DisplayName("of a plan that does not exist is held")
        void anUnknownPlanIsHeld() {
            var unknown = Question.builder().target(new ProjectTarget(otherProject)).access(Access.READ)
                    .planId("plan-" + CoreGenerators.lowerCaseWords(13, 20).next()).build();

            assertInstanceOf(Held.class, check.check(unknown), "an unknown plan holds no grant");
        }
    }

    @Nested
    @DisplayName("an access of a start")
    class OfAStart {

        @Test
        @DisplayName("keeps its entry's grant where the project's identity cannot be read, and the project's do not count")
        void keepsTheEntrysGrantWithoutAnIdentity() throws Exception {
            var ofTheEntry = GrantRecordGenerator.repo();
            var ofTheProject = GrantRecordGenerator.repo();
            grantToStart(entryId, ofTheEntry);
            grantToProject(ofTheProject);
            var identity = new ProjectStore(base, projectId).identityFile();
            Files.delete(identity);
            Files.createDirectory(identity);

            assertAll("a start beside an identity that cannot be read",
                    () -> assertInstanceOf(Granted.class, check.check(ofStart(entryId, ofTheEntry)),
                            "the entry's grant admits the source"),
                    () -> assertInstanceOf(Held.class, check.check(ofStart(entryId, ofTheProject)),
                            "the project's grant admits nothing"));
        }

        @Test
        @DisplayName("to a source issue of another repository is admitted by the grant of its entry, by its id")
        void isAdmittedByItsEntrysGrant() {
            var repository = GrantRecordGenerator.repo();
            var before = check.check(ofStart(entryId, repository));

            grantToStart(entryId, repository);

            assertAll(
                    () -> assertInstanceOf(Held.class, before, "the source is held before the grant"),
                    () -> assertInstanceOf(Granted.class, check.check(ofStart(entryId, repository)),
                            "the entry's grant admits the source"));
        }

        @Test
        @DisplayName("is not admitted by the same grant in another entry's store (matched control)")
        void isNotAdmittedByAnotherEntrysGrant() {
            var repository = GrantRecordGenerator.repo();

            grantToStart(otherEntry, repository);

            assertAll(
                    () -> assertInstanceOf(Held.class, check.check(ofStart(entryId, repository)),
                            "another entry's grant admits nothing"),
                    () -> assertInstanceOf(Granted.class, check.check(ofStart(otherEntry, repository)),
                            "the granted entry itself proceeds"));
        }

        @Test
        @DisplayName("is admitted by a grant of the project's store, which every start of the project reads")
        void isAdmittedByTheProjectsGrant() {
            var repository = GrantRecordGenerator.repoOnAnotherForge();

            grantToProject(repository);

            assertAll(
                    () -> assertInstanceOf(Granted.class, check.check(ofStart(entryId, repository)),
                            "the project's grant admits the start"),
                    () -> assertInstanceOf(Granted.class, check.check(ofStart(otherEntry, repository)),
                            "the project's grant admits every start"));
        }

        @Test
        @DisplayName("is not admitted by a grant of a plan")
        void isNotAdmittedByAPlansGrant() {
            var repository = GrantRecordGenerator.repo();

            grantToPlan(planId, repository, Access.READ);

            assertInstanceOf(Held.class, check.check(ofStart(entryId, repository)),
                    "a plan's grant admits no start");
        }
    }

    @Nested
    @DisplayName("the lines a start moved into the plan's store")
    class MovedLines {

        private void moveEntryIntoPlan() throws IOException {
            var plan = JournalScope.plan(base, projectId, planId);
            Files.createDirectories(plan.pathBase().resolve("sources"));
            Files.createDirectories(plan.pathBase().resolve("chat"));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                transaction.acquire(plan.lockKey());
                var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
                var target = ScopeTransaction.open(transaction, plan, audit, clock);
                var moved = new PendingEntryCreation(workspace).move(workspaceWrite, target, entryId, createdAt);
                target.commit();
                workspaceWrite.commit();
                assertEquals(1, moved.grantLines(), "the move should carry the one grant line");
            }
        }

        @Test
        @DisplayName("grant the plan nothing, while the same grant given to the plan directly is found (control)")
        void grantThePlanNothing() throws Exception {
            var repository = GrantRecordGenerator.repo();
            var earlyAct = new GrantAct(base, projectId, new EnrolmentStore(base),
                    Clock.fixed(createdAt.minusSeconds(30), ZoneOffset.UTC));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                earlyAct.grantToStart(transaction, audit, entryId, request(repository, Access.READ));
            }
            var duringTheStart = check.check(ofStart(entryId, repository));

            moveEntryIntoPlan();
            var afterTheMove = check.check(ofPlan(repository, Access.READ));
            var recorded = GrantLog.ofPlan(JournalScope.plan(base, projectId, planId)).readVerified().records();
            grantToPlan(planId, repository, Access.READ);
            var afterTheDirectGrant = check.check(ofPlan(repository, Access.READ));

            assertAll(
                    () -> assertInstanceOf(Granted.class, duringTheStart, "the start itself was admitted"),
                    () -> assertEquals(1, recorded.size(), "the plan's store records the start's line"),
                    () -> assertInstanceOf(Held.class, afterTheMove, "the moved line grants the plan nothing"),
                    () -> assertInstanceOf(Granted.class, afterTheDirectGrant,
                            "the plan's own grant is found"));
        }

        @Test
        @DisplayName("are not moved when one is not older than the plan: the creation is refused, nothing granted")
        void aLineNotOlderThanThePlanIsNotMoved() {
            var repository = GrantRecordGenerator.repo();
            grantToStart(entryId, repository);

            assertThrows(IllegalStateException.class, this::moveEntryIntoPlan,
                    "a grant not older than the plan is refused");

            assertAll(
                    () -> assertInstanceOf(Held.class, check.check(ofPlan(repository, Access.READ)),
                            "the plan is granted nothing"),
                    () -> assertInstanceOf(Granted.class, check.check(ofStart(entryId, repository)),
                            "the start keeps its grant"));
        }
    }

    @Nested
    @DisplayName("a store that cannot be trusted")
    class Untrusted {

        static Stream<String> terminalPhases() {
            return WorkflowStatus.TERMINAL_PHASES.stream();
        }

        private WorkflowStatus statusOfThePlan() {
            var store = new WorkflowStatusStore(JournalScope.plan(base, projectId, planId));
            return store.read().orElseThrow();
        }

        @Test
        @DisplayName("holds a moved line although the status was edited to a creation before it, past the sidecar")
        void anEditedCreationInstantAdmitsNoMovedLine() throws Exception {
            var target = GrantRecordGenerator.repo();
            var plan = JournalScope.plan(base, projectId, planId);
            grantToPlan(planId, target, Access.READ);
            var control = check.check(ofPlan(target, Access.READ));
            var edited = statusOfThePlan().toBuilder().createdAt(createdAt.plusSeconds(200_000)).build();
            writeStatus(plan, edited);
            var afterTheWrittenChange = check.check(ofPlan(target, Access.READ));

            Files.write(new WorkflowStatusStore(plan).store(), WorkflowStatusCodec.write(
                    edited.toBuilder().createdAt(createdAt).build()));
            var afterTheEdit = check.check(ofPlan(target, Access.READ));

            assertAll(
                    () -> assertInstanceOf(Granted.class, control, "control: the grant admits the access"),
                    () -> assertInstanceOf(Held.class, afterTheWrittenChange,
                            "a line before the creation grants nothing"),
                    () -> assertInstanceOf(Held.class, afterTheEdit, "an edited status decides nothing"));
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.GRANT_STORE_NOT_DECIDABLE.resolveIdentifierString());
        }

        @ParameterizedTest(name = "in the phase {0}")
        @MethodSource("terminalPhases")
        @DisplayName("ends with the plan: a grant of a plan that has ended admits nothing (terminal phases)")
        void aGrantEndsWithItsPlan(String phase) {
            var target = new ProjectTarget(otherProject);
            grantToPlan(planId, target, Access.READ);
            var control = check.check(ofPlan(target, Access.READ));

            writeStatus(JournalScope.plan(base, projectId, planId), statusOfThePlan().toBuilder().phase(phase)
                    .build());

            assertAll(
                    () -> assertInstanceOf(Granted.class, control, "control: the live plan is granted"),
                    () -> assertInstanceOf(Held.class, check.check(ofPlan(target, Access.READ)),
                            "the ended plan is granted nothing"));
        }

        @Test
        @DisplayName("grants nothing and is logged: a line written past the digest sidecar does not admit the access")
        void aForgedLineGrantsNothing() throws Exception {
            var target = new ProjectTarget(otherProject);
            var other = GrantRecordGenerator.repo();
            grantToPlan(planId, other, Access.READ);
            var forged = GrantRecordGenerator.grant(target, Access.READ).toBuilder()
                    .at(clock.instant().plusSeconds(1)).build();
            var store = GrantLog.ofPlan(JournalScope.plan(base, projectId, planId)).store();

            Files.write(store, (new String(GrantCodec.write(forged), UTF_8)
                    + "\n").getBytes(UTF_8), StandardOpenOption.APPEND);

            assertAll(
                    () -> assertInstanceOf(Held.class, check.check(ofPlan(target, Access.READ)),
                            "the forged line admits nothing"),
                    () -> assertInstanceOf(Held.class, check.check(ofPlan(other, Access.READ)),
                            "a breached store grants nothing at all"));
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.GRANT_STORE_NOT_DECIDABLE.resolveIdentifierString());
        }

        @Test
        @DisplayName("is logged as not decidable and holds the access when the plan's status cannot be read")
        void anUnreadableStatusHolds() throws Exception {
            var target = new ProjectTarget(otherProject);
            grantToPlan(planId, target, Access.READ);
            Files.writeString(new WorkflowStatusStore(JournalScope.plan(base, projectId, planId)).store(),
                    "{\"format_version\":");

            var decision = check.check(ofPlan(target, Access.READ));

            assertInstanceOf(Held.class, decision, "an undecidable store holds the access");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.GRANT_STORE_NOT_DECIDABLE.resolveIdentifierString());
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.ACCESS_WITHOUT_GRANT_HELD.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("as the grant check port of the start sources")
    class AsThePort {

        private GrantCheckPort.Request ofEntry(String url) {
            return GrantCheckPort.Request.builder().target(url).access("read").entryId(entryId.value()).build();
        }

        @Test
        @DisplayName("implements the port and answers a repository URL from the entry's grant (wire contract)")
        void answersARepositoryUrl() {
            GrantCheckPort port = check;
            var repository = GrantRecordGenerator.repo().repo();
            var forge = GrantRecordGenerator.repoOnAnotherForge();
            var onProvider = "https://" + providerHost + "/" + repository;
            var onForge = "https://" + forge.host() + "/" + forge.repo();
            var before = port.isGranted(ofEntry(onProvider));

            grantToStart(entryId, new RepoTarget(repository, null));
            grantToStart(entryId, forge);

            assertAll(
                    () -> assertFalse(before, "the port refuses before the grant"),
                    () -> assertTrue(port.isGranted(ofEntry(onProvider)), "a hostless grant is the provider's"),
                    () -> assertTrue(port.isGranted(ofEntry(onProvider.replace(providerHost,
                            providerHost.toUpperCase(Locale.ROOT)))), "the host is compared in lower case"),
                    () -> assertTrue(port.isGranted(ofEntry(onForge)), "a forge grant admits its forge"),
                    () -> assertFalse(port.isGranted(ofEntry("https://" + forge.host() + "/" + repository)),
                            "the provider's grant opens no other forge"),
                    () -> assertFalse(port.isGranted(GrantCheckPort.Request.builder().target(onProvider)
                                    .access("read").entryId(otherEntry.value()).build()),
                            "another entry is not admitted"),
                    () -> assertFalse(port.isGranted(GrantCheckPort.Request.builder().target(onProvider)
                            .access("read").planId(planId).build()), "a plan is not admitted by the entry"));
        }

        @Test
        @DisplayName("answers a plan's question from the plan's grant")
        void answersAPlansQuestion() {
            var repository = GrantRecordGenerator.repo();
            var url = "https://" + providerHost + "/" + repository.repo();
            grantToPlan(planId, repository, Access.READ);

            assertAll(
                    () -> assertTrue(check.isGranted(GrantCheckPort.Request.builder().target(url).access("read")
                            .planId(planId).build()), "the plan's grant admits the plan"),
                    () -> assertFalse(check.isGranted(GrantCheckPort.Request.builder().target(url)
                            .access("read-write").planId(planId).build()), "a read grant admits no write"));
        }

        static Stream<Arguments> questionsWithoutAnAnswer() {
            return Stream.of(
                    Arguments.of("another scheme", "http://forge.example/owner/name", "read"),
                    Arguments.of("no repository path", "https://forge.example/", "read"),
                    Arguments.of("a path that is no repository", "https://forge.example/owner", "read"),
                    Arguments.of("a query", "https://forge.example/owner/name?x=1", "read"),
                    Arguments.of("user information", "https://user@forge.example/owner/name", "read"),
                    Arguments.of("no URL at all", "owner name", "read"),
                    Arguments.of("an undeclared access", "https://forge.example/owner/name", "admin"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("questionsWithoutAnAnswer")
        @DisplayName("refuses a question it cannot read as a repository and an access (wire contract)")
        void refusesAnUnreadableQuestion(String defect, String url, String access) {
            grantToStart(entryId, new RepoTarget("owner/name", "forge.example"));

            var granted = check.isGranted(GrantCheckPort.Request.builder().target(url).access(access)
                    .entryId(entryId.value()).build());

            assertFalse(granted, "an unreadable question is not granted");
        }

        @Test
        @DisplayName("reads the same grant when the question is well formed (matched control)")
        void theWellFormedQuestionIsGranted() {
            grantToStart(entryId, new RepoTarget("owner/name", "forge.example"));

            assertTrue(check.isGranted(ofEntry("https://forge.example/owner/name")),
                    "the well-formed question is granted");
        }

        @Test
        @DisplayName("refuses a question whose entry id is no entry id")
        void refusesAnUnreadableEntry() {
            var request = GrantCheckPort.Request.builder().target("https://forge.example/owner/name").access("read")
                    .entryId(CoreGenerators.lowerCaseWords(3, 12).next()).build();

            assertFalse(check.isGranted(request), "a malformed entry id is not granted");
        }
    }

    @Test
    @DisplayName("a question names either the plan or the entry that asks, never both and never neither")
    void aQuestionNamesOneAsker() {
        var target = new ProjectTarget(otherProject);
        var both = Question.builder().target(target).access(Access.READ).planId(planId).entryId(entryId);
        var neither = Question.builder().target(target).access(Access.READ);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, both::build, "a question with both askers is refused"),
                () -> assertThrows(IllegalArgumentException.class, neither::build, "a question without an asker is refused"));
    }
}
