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
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.Serial;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.CaptureRefPort;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.store.CrossScopeReconciler.Reconciliation;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.EpicLedgerResolver;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MovedDocuments;
import de.planmarshall.core.store.OrderedWrite;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.primitive.StartGate;
import de.planmarshall.workflow.primitive.StartSources;
import de.planmarshall.workflow.screening.IngestionDoubles;
import de.planmarshall.workflow.setup.MachineOnboarding;
import de.planmarshall.workflow.start.CreateScopeSequence.Request;
import de.planmarshall.workflow.start.CreateScopeSequence.Stores;
import de.planmarshall.workflow.task.TestLocks;
import de.planmarshall.workflow.testing.StartPortDoubles;

/**
 * The stores of one project in a temporary directory, as the tests of {@code start.create-scope} need them: the
 * workspace with pending entries, the lesson store, the epic ledger of the shared epic worktree, and the requests of
 * the sequence. The ids, the instants and the texts are generated; the directory and file names are the layout
 * contract, and the paths the tests assert on are derived here from that layout and never from the stores under test.
 */
final class CreateScopeFixture {

    /** What a hook throws to stop the order, as a killed process stops it. */
    static final class Stopped extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        Stopped(int step) {
            super("stopped after step " + step);
        }
    }

    /** The names of the reconciliations in their audit records: the contract of the audit log. */
    static final String CAPTURE_REF = "start.create-scope.capture-ref";
    static final String EPIC_ROW = "start.create-scope.epic-row";
    static final String LESSON_CLAIM = "start.create-scope.lesson-claim";

    /** The file of a description source and the plan's composed request: names of the layout. */
    static final String DESCRIPTION_FILE = "description-1.md";

    /** A phase of a running plan and the phase of a completed one: values of the status schema. */
    static final String RUNNING_PHASE = "phase-1-init";
    static final String COMPLETED_PHASE = "completed";

    final Path base;
    final String projectId;
    /** The instant of the clock, which is never the creation instant of a plan. */
    final Instant now;
    final Clock clock;
    final TestLocks locks = new TestLocks();
    final Capture<AuditEvent> auditEvents = newCapture(CaptureType.ALL);
    final AuditSink audit;
    final JournalScope workspace;
    final JournalScope lessons;
    final PendingEntryStore entries;
    final LessonStore lessonStore;
    final EpicLedgerResolver ledgers;
    final String description;

    private final Path projectRoot;
    private final Path epicWorktree;
    private final String ordinal;
    private final String doneWhen;
    private final String specSection;

    /** A start with every optional write: local changes, an epic row and a lesson. */
    static final class FullStart {

        final EntryId entryId;
        final String planId;
        final Instant createdAt;
        final String epicId;
        final LessonId lessonId;
        final String snapshotSha;
        final WorkflowStatus status;
        final ReferencesRecord.CapturedChanges captured;
        final EpicQueueRow unstarted;
        final Request request;

        FullStart(CreateScopeFixture fixture) throws IOException {
            planId = fixture.planId();
            createdAt = fixture.createdAt();
            epicId = fixture.epicId();
            snapshotSha = sha();
            unstarted = fixture.queue(epicId).create(_ -> fixture.row(planId).build());
            entryId = fixture.newEntry(epicId);
            var lesson = fixture.createLesson();
            lessonId = lesson.frontMatter().lessonId();
            fixture.addLessonSource(entryId, lesson);
            status = fixture.status(planId, createdAt, RUNNING_PHASE, epicId);
            captured = fixture.captured(snapshotSha);
            request = fixture.request(entryId, status, captured).epicId(epicId).lessonId(lessonId).build();
        }
    }

    CreateScopeFixture(Path directory) throws IOException {
        base = directory.toAbsolutePath().normalize();
        projectId = "project-" + Generators.integers(1_000, 999_999).next();
        now = Instant.ofEpochSecond(Generators.longs(1_900_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        description = Generators.letterStrings(10, 40).next() + " " + Generators.letterStrings(5, 20).next();
        ordinal = "PLAN-" + Generators.integers(1, 9_999).next();
        doneWhen = Generators.letterStrings(20, 60).next();
        specSection = CoreGenerators.lowerCaseWords(3, 12).next();
        // Layout contract: the project's stores lie below projects/<project_id>/ of the runtime's base directory.
        projectRoot = base.resolve("projects").resolve(projectId);
        // Layout contract: the shared epic worktree of a checkout.
        epicWorktree = base.resolve("checkout").resolve(".marshall/local/worktrees/_epics");
        audit = createNiceMock(AuditSink.class);
        audit.append(capture(auditEvents));
        expectLastCall().anyTimes();
        replay(audit);
        workspace = JournalScope.workspace(base, projectId);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        entries = new PendingEntryStore(workspace);
        lessons = JournalScope.lessons(base, projectId);
        Files.createDirectories(lessons.pathBase());
        lessonStore = new LessonStore(lessons);
        Files.createDirectories(epicWorktree);
        ledgers = new EpicLedgerResolver(epicWorktree);
    }

    // ---------------------------------------------------------------- generated values

    String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 12).next() + "-" + Generators.integers(1, 9_999).next();
    }

    String epicId() {
        return "epic-" + CoreGenerators.lowerCaseWords(3, 12).next() + "-" + Generators.integers(1, 9_999).next();
    }

    /** @return a creation instant before the instant of the clock, so the two are told apart */
    Instant createdAt() {
        return Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    }

    /** @return a full commit name, 40 hex digits */
    static String sha() {
        return "%016x%016x%08x".formatted(Generators.longs(0, Long.MAX_VALUE).next(),
                Generators.longs(0, Long.MAX_VALUE).next(), Generators.integers(0, Integer.MAX_VALUE).next());
    }

    // ---------------------------------------------------------------- the layout, derived independently

    /** @return {@code plans/<plan_id>/} of the project */
    Path planDirectory(String planId) {
        return projectRoot.resolve("plans").resolve(planId);
    }

    /** @return {@code plans/} of the project */
    Path plansDirectory() {
        return projectRoot.resolve("plans");
    }

    /** @return {@code pending/<entry_id>/} of the project */
    Path entryDirectory(EntryId entryId) {
        return projectRoot.resolve("pending").resolve(entryId.value());
    }

    /** @return {@code lessons/} of the project */
    Path lessonsDirectory() {
        return projectRoot.resolve("lessons");
    }

    /** @return {@code .marshall/epics/} of the shared epic worktree */
    Path ledgerRoot() {
        return epicWorktree.resolve(".marshall").resolve("epics");
    }

    /** @return {@code .marshall/epics/<epic_id>/queue/<plan_id>.json} of the shared epic worktree */
    Path rowFile(String epicId, String planId) {
        return ledgerRoot().resolve(epicId).resolve("queue").resolve(planId + ".json");
    }

    /** @return every regular file below a directory, by its relative path, with its bytes in hex */
    static Map<String, String> snapshot(Path root) throws IOException {
        var files = new TreeMap<String, String>();
        if (!Files.exists(root)) {
            return files;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            for (var file : walk.filter(Files::isRegularFile).toList()) {
                files.put(root.relativize(file).toString(), HexFormat.of().formatHex(Files.readAllBytes(file)));
            }
        }
        return files;
    }

    // ---------------------------------------------------------------- entries and lessons

    private void inWorkspace(Consumer<ScopeTransaction> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(lock, workspace, audit, clock);
            work.accept(write);
            write.commit();
        }
    }

    /**
     * Creates a pending entry of a plan with one description source.
     *
     * @param fromEpic the epic of an entry that came from an epic row; {@code null} otherwise
     */
    EntryId newEntry(@Nullable String fromEpic) throws IOException {
        var entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var content = description.getBytes(UTF_8);
        var manifest = new SourceManifest(1, List.of(new SourceManifest.Source(
                "source_" + CoreGenerators.lowerCaseWords(3, 12).next(), SourceManifest.Kind.DESCRIPTION,
                Generators.letterStrings(5, 20).next(), "from-" + CoreGenerators.lowerCaseWords(3, 12).next(),
                SourceManifest.Trust.TRUSTED,
                List.of(new SourceManifest.SourceFile(DESCRIPTION_FILE, content.length,
                        StoreDigest.of(content).sha256())),
                now, null, null, null)));
        // The bootstrap state is a state id of the start process and its facts and options are empty JSON objects.
        var entry = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                .fromEpic(fromEpic).createdAt(now).updatedAt(now)
                .bootstrap(Bootstrap.builder().state("start.ready").callStack(List.of()).facts("{}").options("{}")
                        .build())
                .build();
        inWorkspace(write -> entries.create(write, entry, manifest));
        Files.write(entries.sourcesDirectory(entryId).resolve(DESCRIPTION_FILE), content);
        return entryId;
    }

    /** Creates an unclaimed lesson in the lesson store. */
    Lesson createLesson() {
        var remedy = new LessonFrontMatter.Remedy(LessonFrontMatter.Remedy.Kind.CHECK,
                Generators.letterStrings(10, 40).next(), null);
        var submitted = LessonSubmission.Submission.builder().title(Generators.letterStrings(5, 30).next())
                .component(CoreGenerators.lowerCaseWords(3, 12).next()).category(LessonFrontMatter.Category.BUG)
                .rule(null).remedy(remedy).provenance(LessonFrontMatter.Provenance.OPERATOR_ACTION)
                .body(Generators.letterStrings(10, 40).next()).build();
        var facts = LessonSubmission.CreatingTransition.builder().planId(planId())
                .references(List.of(new LessonFrontMatter.Source(LessonFrontMatter.Source.Kind.OPERATOR_ACTION,
                        Generators.letterStrings(5, 20).next(), null)))
                .writingTaskGivenUntrustedText(false).planReadThirdPartyContent(false).build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var write = ScopeTransaction.open(lock, lessons, audit, clock);
            // The version of the distribution is a value of the lesson's provenance, not of this test.
            var outcome = new LessonSubmission(lessonStore, Set.of(), "0.1").submit(write, submitted, facts, clock);
            write.commit();
            return assertInstanceOf(LessonSubmission.Created.class, outcome, "The lesson should be created")
                    .lesson();
        }
    }

    /** Stores a lesson as a source of an entry, as the start does. */
    void addLessonSource(EntryId entryId, Lesson lesson) {
        inWorkspace(write -> assertInstanceOf(StartSources.StoreOutcome.Stored.class,
                StartSources.storeLesson(write, entries, entryId, lesson, null, IngestionDoubles.validator(), now),
                "The lesson should be stored as a source"));
    }

    /**
     * Stores a document as a source of an entry by move, as the intake does: the original stays where it is.
     *
     * @param trackedPath the path of the original below the checkout where git tracks it; {@code null} otherwise
     */
    void addMovedDocument(EntryId entryId, Path original, @Nullable String trackedPath) throws IOException {
        var content = Files.readAllBytes(original);
        var digest = StoreDigest.of(content);
        inWorkspace(write -> {
            var manifest = entries.readSources(entryId).orElseThrow();
            var number = manifest.sources().size();
            var stored = "documents/%d/%s".formatted(number, original.getFileName());
            entries.replaceSources(write, entryId, manifest.withSource(SourceManifest.Source.builder()
                    .sourceId("documents_" + number).kind(SourceManifest.Kind.DOCUMENTS)
                    .reference("documents/" + number).origin("home").trust(SourceManifest.Trust.TRUSTED)
                    .files(List.of(new SourceManifest.SourceFile(stored, digest.size(), digest.sha256())))
                    .addedAt(now).build()));
            entries.createSourceParent(entryId, stored);
            write.create(PendingEntryStore.entryPath(entryId, "sources/" + stored), content);
            entries.recordMovedDocuments(write, entryId, List.of(MovedDocuments.Document.builder()
                    .original(original.toString()).storedPath(stored).sha256(digest.sha256())
                    .trackedPath(trackedPath).build()), List.of());
        });
    }

    /** @return the reconciliation of a plan's moved documents */
    static Reconciliation movedDocuments() {
        return new Reconciliation("start.create-scope.moved-documents", "moved-documents.json");
    }

    /** Claims a lesson for a plan, as another creation would have. */
    void claim(LessonId lessonId, String planId, Instant at) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var write = ScopeTransaction.open(lock, lessons, audit, clock);
            assertInstanceOf(LessonResolution.Claimed.class, lessonStore.claim(write, lessonId, planId, at),
                    "The lesson should be claimed for the test");
            write.commit();
        }
    }

    /** @return the claim the stored lesson carries */
    Optional<LessonFrontMatter.Claim> claimOf(LessonId lessonId) {
        var found = assertInstanceOf(LessonResolution.Found.class, lessonStore.get(lessonId),
                "The lesson should be found in its store");
        return Optional.ofNullable(found.lesson().frontMatter().claim());
    }

    // ---------------------------------------------------------------- the epic queue

    EpicQueueStore queue(String epicId) {
        return new EpicQueueStore(ledgers.ledgerDirectory(epicId), LockKey.epic(base, projectId, epicId), locks);
    }

    /** @return an unstarted row of a plan, {@code staged} and without {@code started_at}, at position 0 */
    EpicQueueRow.EpicQueueRowBuilder row(String planId) {
        return EpicQueueRow.builder().formatVersion(EpicQueueRow.FORMAT_VERSION).planId(planId).ordinal(ordinal)
                .position(0).status(EpicQueueRow.Status.STAGED).prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(), List.of()))
                .specSection(specSection).doneWhen(doneWhen).stagedAt(now).updatedAt(now);
    }

    /** @return the row of a plan as the start leaves it, built from the unstarted row's values alone */
    EpicQueueRow startedRow(EpicQueueRow unstarted, Instant createdAt) {
        return row(unstarted.planId()).position(unstarted.position()).status(EpicQueueRow.Status.RUNNING)
                .startedAt(createdAt).updatedAt(createdAt).build();
    }

    // ---------------------------------------------------------------- the plan's own stores and the request

    /**
     * @param epicId the epic of {@code origin.epic_id}; {@code null} for a plan of no epic
     * @return a status of a plan with the origin object of the status schema
     */
    WorkflowStatus status(String planId, Instant createdAt, String phase, @Nullable String epicId) {
        // The origin object of status.schema.json: sources, recipe_key, epic_id and stamped_at.
        var origin = "{\"sources\":[],\"recipe_key\":null,\"epic_id\":%s,\"stamped_at\":\"%s\"}".formatted(
                epicId == null ? "null" : "\"" + epicId + "\"", createdAt);
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId).phase(phase)
                .state(CoreGenerators.lowerCaseWords(3, 12).next()).callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(createdAt).phaseEnteredAt(createdAt).updatedAt(createdAt)
                .retained(Map.of("origin", origin)).build();
    }

    /** @return the captured changes of a plan from local changes, with one modified path */
    ReferencesRecord.CapturedChanges captured(String snapshotSha) {
        // " M" is the porcelain code of a path modified in the working tree.
        return ReferencesRecord.CapturedChanges.builder().capturedAt(now).snapshotSha(snapshotSha).baseRef(sha())
                .paths(List.of(new ReferencesRecord.CapturedPath(
                        CoreGenerators.lowerCaseWords(3, 12).next() + ".java", " M", sha())))
                .commitsAhead(List.of()).build();
    }

    /** @return the input of a re-check that admits the creation */
    StartGate.RecheckInput.RecheckInputBuilder recheck(String planId) {
        // The onboarding state and steps and the landing are identifiers of the setup process and the configuration.
        return StartGate.RecheckInput.builder().act(StartGate.Act.START_PLAN)
                .onboarding(MachineOnboarding.builder().firstRunCompleted(true).state("onboard.completed")
                        .pendingSteps(List.of()).completedSteps(Set.of("language", "harnesses")).build())
                .project(StartGate.ProjectFacts.builder().enrolled(true).setupComplete(true)
                        .integrations(List.of(new StartGate.Integration("git", true))).build())
                .config(StartGate.ConfigFacts.clean()).planId(planId).planLocation(StartPortDoubles.everyIdFree())
                .epicQueueRows(StartPortDoubles.noRows()).fromEpicRow(false)
                .mutability(StartGate.IdentifierMutability.CHANGEABLE).epicRowLaunchable(true)
                .lifecycle(StartGate.LifecycleState.ADMITTED).manifest(SourceManifest.empty())
                .missingSourceIds(Set.of()).localChangesEmpty(false).landing("landing.pull-request");
    }

    /**
     * The request of a creation whose scope writes are the assembly's part: the plan's status alone.
     *
     * @param captured the captured changes of a plan from local changes; {@code null} otherwise
     * @return the request without an epic, a lesson and a pull request, which the test adds
     */
    Request.RequestBuilder request(EntryId entryId, WorkflowStatus status,
            ReferencesRecord.@Nullable CapturedChanges captured) {
        var planId = Objects.requireNonNull(status.scopeId(), "scopeId");
        var plan = JournalScope.plan(base, projectId, planId);
        return Request.builder().entryId(entryId).planId(planId).createdAt(status.createdAt())
                .recheck(recheck(planId).build()).capturedChanges(captured).commitsAheadPaths(List.of())
                .scopeWrites(target -> new WorkflowStatusStore(plan).write(target, status));
    }

    Stores stores(CaptureRefPort captureRefs, ReportSink reports) {
        EntryChatEndPort noChat = createMock(EntryChatEndPort.class);
        expect(noChat.end(anyObject())).andReturn(new EntryChatEndPort.EndResult.Ended(0)).anyTimes();
        replay(noChat);
        return stores(captureRefs, reports, noChat);
    }

    Stores stores(CaptureRefPort captureRefs, ReportSink reports,
            EntryChatEndPort chatEnd) {
        return Stores.builder().base(base).projectId(projectId).lockManager(locks).auditSink(audit).clock(clock)
                .ledgers(ledgers).captureRefs(captureRefs).reports(reports).chatEnd(chatEnd)
                .build();
    }

    /** @return a sequence that is stopped after the step of the index, as a crash stops it */
    CreateScopeSequence stoppedAfter(Stores stores, int stopAfter) {
        return new CreateScopeSequence(stores, step -> {
            if (step == stopAfter) {
                throw new Stopped(step);
            }
        });
    }

    /**
     * Writes the new scope of a creation and stops there, before every later write: the state a crash after the
     * authoritative write leaves.
     */
    void createScopeOnly(Request request) {
        var sequence = stoppedAfter(stores(createNiceMock(CaptureRefPort.class),
                createNiceMock(ReportSink.class)), 0);
        assertThrows(Stopped.class, () -> sequence.run(request), "The creation should stop after the scope");
    }

    // ---------------------------------------------------------------- the capture refs and the restart

    /**
     * @param refs the refs of the repository by plan id, each with the commits it was written at, in their order
     * @return a capture-ref port that answers from the refs and adds every write to them
     */
    static CaptureRefPort refsIn(Map<String, List<String>> refs) {
        CaptureRefPort port = createMock(CaptureRefPort.class);
        Capture<String> asked = newCapture();
        Capture<String> written = newCapture();
        Capture<String> commit = newCapture();
        expect(port.exists(capture(asked))).andAnswer(() -> refs.containsKey(asked.getValue())).anyTimes();
        port.write(capture(written), capture(commit));
        expectLastCall().andAnswer(() -> {
            refs.computeIfAbsent(written.getValue(), _ -> new ArrayList<>()).add(commit.getValue());
            return null;
        }).anyTimes();
        replay(port);
        return port;
    }

    /** Runs what a start runs: the recovery of every scope, then the four reconcilers in their order. */
    List<Reconciliation> restart(CaptureRefPort captureRefs, String... planIds) {
        var scopes = new ArrayList<>(List.of(workspace, lessons));
        for (var planId : planIds) {
            scopes.add(JournalScope.plan(base, projectId, planId));
        }
        for (var scope : scopes) {
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                JournalRecovery.recover(lock, scope, audit);
            }
        }
        return OrderedWrite.reconcile(locks, List.of(new CaptureRefReconciler(base, projectId, captureRefs, clock),
                new EpicRowStartedReconciler(base, projectId, ledgers, clock),
                new LessonClaimReconciler(base, projectId, clock),
                new MovedDocumentsReconciler(base, projectId, clock)), audit);
    }

    /** @return the reconciliations the {@code cross_scope_reconciled} audit records name, in their order */
    List<Reconciliation> reconciledRecords() {
        return auditEvents.getValues().stream()
                .filter(event -> AuditEvent.CROSS_SCOPE_RECONCILED.equals(event.event()))
                .map(event -> new Reconciliation(
                        String.valueOf(event.details().get(AuditEvent.DETAIL_RECONCILIATION)),
                        String.valueOf(event.details().get(AuditEvent.DETAIL_STORE))))
                .toList();
    }

    static Reconciliation captureRef(String planId) {
        // The name of a capture ref is a contract of the git layout.
        return new Reconciliation(CAPTURE_REF, "refs/pm-mcp/captures/" + planId);
    }

    static Reconciliation epicRow(String epicId, String planId) {
        // The store of a queue row as its audit record names it.
        return new Reconciliation(EPIC_ROW, "epics/" + epicId + "/queue/" + planId + ".json");
    }

    static Reconciliation lessonClaim(LessonId lessonId) {
        // A lesson is the file <lesson_id>.md of the lesson store.
        return new Reconciliation(LESSON_CLAIM, lessonId.value() + ".md");
    }
}
