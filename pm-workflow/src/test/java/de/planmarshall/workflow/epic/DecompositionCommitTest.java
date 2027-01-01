/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicIntent.SourceClaim;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.DecompositionCommit.CommitCrash;
import de.planmarshall.workflow.epic.DecompositionCommit.Step;
import de.planmarshall.workflow.task.PlanActRefusal;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link DecompositionCommit} writes the agreed intent and decomposition to the ledger in one header write, then the
 * rows, the sections and the draft deletion last, in an order a crash resumes to the same ledger; a later run changes
 * staged rows only and never changes the intent; the decompose-again guard answers over an ended epic.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Decomposition commit")
class DecompositionCommitTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String FILE_C = "pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java";
    private static final String FILE_D = "pm-core/src/main/java/de/planmarshall/core/store/EpicSpec.java";
    private static final String FILE_E = "pm-core/src/main/java/de/planmarshall/core/store/ProjectStore.java";
    private static final String FILE_F = "pm-core/src/main/java/de/planmarshall/core/store/StrictJson.java";
    private static final String PARSED = "### Claim Labels\n\n- OBSERVED: the claim is stated";
    private static final String RESCOPED = "### Claim Labels\n\n- OBSERVED: the claim is rescoped";
    private static final String DESTINATION = Generators.letterStrings(20, 60).next();
    private static final String NON_GOAL = Generators.letterStrings(5, 30).next();
    private static final List<String> DONE_WHEN = List.of(Generators.letterStrings(10, 40).next(),
            Generators.letterStrings(10, 40).next(), Generators.letterStrings(10, 40).next());
    private static final String SOURCE_CLAIM_TEXT = Generators.letterStrings(10, 50).next();
    private static final String ROW_DONE_WHEN = Generators.letterStrings(10, 50).next();
    private static final String WORKSTREAM_TITLE = Generators.letterStrings(5, 30).next();

    @TempDir
    Path base;

    private String suffix;
    private String projectId;
    private String epicId;
    private Path ledgerDirectory;
    private JournalScope scope;
    private LockKey epicLock;
    private LockManager locks;
    private AuditSink auditSink;
    private EpicHeaderStore headers;
    private EpicQueueStore queue;
    private DecompositionDraftStore drafts;
    private WorkspaceView view;

    @BeforeEach
    void setUp() throws Exception {
        suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, projectId, epicId);
        scope = JournalScope.epic(base, projectId, epicId);
        Files.createDirectories(scope.pathBase());
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        headers = new EpicHeaderStore(ledgerDirectory, epicLock, locks);
        queue = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        drafts = new DecompositionDraftStore(scope, locks, auditSink, CLOCK);
        view = new WorkspaceView(Set.of(FILE_A, FILE_B, FILE_C, FILE_D, FILE_E, FILE_F),
                Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"), Set.of(".marshall/local"));
        headers.create(header(Lifecycle.DECOMPOSING, null));
    }

    private EpicHeader header(Lifecycle lifecycle, @Nullable EpicIntent intent) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(AT)
                .sources(List.of())
                .intent(intent)
                .workstreams(List.of())
                .parallelizationScope(4)
                .autoStart(true)
                .overlapMaxFiles(0)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL ? TerminalReason.COMPLETED : null)
                .archivedAt(null)
                .completionReview(null)
                .build();
    }

    private static EpicIntent intent() {
        return new EpicIntent(DESTINATION, DONE_WHEN, List.of(NON_GOAL), List.of(),
                List.of(new SourceClaim(SOURCE_CLAIM_TEXT, NON_GOAL, null)));
    }

    private String planId(String marker) {
        return marker + "-" + suffix;
    }

    private Row row(String planId, @Nullable String replaces, String path) {
        return Row.builder().planId(planId).replaces(replaces).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(planId).doneWhen(ROW_DONE_WHEN).editedByOperator(false)
                .build();
    }

    private DecompositionDraft draft(@Nullable EpicIntent intent, List<Row> rows, Map<String, String> sections,
            List<Workstream> workstreams, List<String> dropped) {
        return draft(Run.FIRST, intent, rows, sections, workstreams, dropped);
    }

    private DecompositionDraft draft(Run run, @Nullable EpicIntent intent, List<Row> rows,
            Map<String, String> sections, List<Workstream> workstreams, List<String> dropped) {
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(run)
                .instruction(null)
                .intent(intent)
                .rows(rows)
                .sections(sections)
                .workstreams(workstreams)
                .dropped(dropped)
                .operatorDropped(List.of())
                .updatedAt(AT)
                .build();
    }

    private DecompositionDraft firstDraft(String planA, String planB) {
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, PARSED);
        sections.put(planB, PARSED);
        return draft(intent(), List.of(row(planA, null, FILE_A), row(planB, null, FILE_B)), sections,
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
    }

    private EpicQueueRow committedRow(String planId, int position, Status status, String path) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(position)
                .workstreamId("ws-one")
                .status(status)
                .prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(planId)
                .doneWhen(ROW_DONE_WHEN)
                .stagedAt(AT)
                .updatedAt(AT)
                .build();
    }

    private DecompositionCommit commit(@Nullable Step crashAt) {
        return crashAt == null
                ? new DecompositionCommit(ledgerDirectory, scope, locks, auditSink, CLOCK, null, false)
                : new DecompositionCommit(ledgerDirectory, scope, locks, auditSink, CLOCK, null, false,
                step -> {
                    if (step == crashAt) {
                        throw new CommitCrash(step);
                    }
                });
    }

    private Map<Path, byte[]> ledgerSnapshot() throws Exception {
        var snapshot = new LinkedHashMap<Path, byte[]>();
        try (Stream<Path> files = Files.walk(ledgerDirectory)) {
            for (var path : files.filter(Files::isRegularFile).sorted().toList()) {
                if (!path.getFileName().toString().startsWith("spec.md.")) {
                    snapshot.put(path, Files.readAllBytes(path));
                }
            }
        }
        return snapshot;
    }

    @Test
    @DisplayName("the first decomposition reaches the ledger and deletes the draft last")
    void firstDecompositionReachesLedger() {
        var planA = planId("plan-a");
        var planB = planId("plan-b");
        var draft = firstDraft(planA, planB);
        var written = drafts.write(draft, 0L);

        commit(null).commit(written, view);

        var header = headers.read().orElseThrow();
        var rows = queue.list().rows();
        var sections = EpicSpec.read(ledgerDirectory.resolve("spec.md"));
        assertAll("the committed ledger",
                () -> assertEquals(intent(), header.intent(), "the intent is written to the header"),
                () -> assertEquals(draft.workstreams(), header.workstreams(), "the workstreams are written"),
                () -> assertEquals(Lifecycle.ACTIVE, header.lifecycle(), "the lifecycle becomes active"),
                () -> assertEquals(2, rows.size(), "both rows are staged"),
                () -> assertEquals(Set.of(planA, planB), rows.stream().map(EpicQueueRow::planId)
                        .collect(Collectors.toSet()), "the new rows are in the ledger"),
                () -> assertTrue(rows.stream().allMatch(row -> row.status() == Status.STAGED),
                        "the new rows are staged"),
                () -> assertEquals(2, sections.size(), "both sections are written"),
                () -> assertTrue(sections.containsKey(planA) && sections.containsKey(planB),
                        "both sections are in spec.md"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is gone after the ledger write"));
    }

    @Test
    @DisplayName("a repeated commit of the deleted draft reads the ledger as done")
    void repeatedCommitOfDeletedDraftIsDone() {
        var planA = planId("plan-a");
        var dropped = planId("plan-dropped");
        queue.create(position -> committedRow(dropped, position, Status.STAGED, FILE_B));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(dropped, PARSED));
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, PARSED + "\n\n");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), sections,
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of(dropped));
        var written = drafts.write(draft, 0L);
        var first = commit(null).commit(written, view);
        var second = commit(null).commit(written, view);

        assertAll("the repeated commit",
                () -> assertEquals(first, second, "the repeated commit returns the same header"),
                () -> assertTrue(drafts.read().isEmpty(), "no draft is stored after the repeated commit"),
                () -> assertEquals(Status.RETIRED, queue.read(dropped).orElseThrow().status(),
                        "the dropped row stays retired on the repeated commit"),
                () -> assertEquals(PARSED, EpicSpec.read(ledgerDirectory.resolve("spec.md")).get(planA),
                        "the section is stored in canonical form"));
    }

    @Test
    @DisplayName("a missing draft whose committed marker names another draft is refused")
    void mismatchedCommittedMarkerIsRefused() throws Exception {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        Files.writeString(scope.pathBase().resolve(DecompositionDraftStore.COMMITTED_FILE_NAME), "0".repeat(64));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a marker of another draft refuses the repeated commit");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the refusal names the missing saved draft");
    }

    @Test
    @DisplayName("an empty draft whose marker matches is not read as applied")
    void emptyDraftIsNotApplied() {
        var draft = draft(intent(), List.of(), Map.of(),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        assertTrue(drafts.delete(), "the empty draft is deleted without a commit");

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "an empty deleted draft is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the empty draft is refused as uncommitted");
    }

    @Test
    @DisplayName("a changed or missing committed intent is not read as applied")
    void changedIntentIsNotApplied() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        headers.update(current -> current.withDecomposition(null, current.workstreams(), current.lifecycle()));
        var missing = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a missing intent is not applied");
        var other = new EpicIntent(DESTINATION + " changed", DONE_WHEN, List.of(NON_GOAL), List.of(),
                List.of(new SourceClaim(SOURCE_CLAIM_TEXT, NON_GOAL, null)));
        headers.update(current -> current.withDecomposition(other, current.workstreams(), current.lifecycle()));
        var changed = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed intent is not applied");

        assertAll("the intent mismatches",
                () -> assertEquals("No saved decomposition draft exists for the commit", missing.getMessage(),
                        "the missing intent is refused as uncommitted"),
                () -> assertEquals("No saved decomposition draft exists for the commit", changed.getMessage(),
                        "the changed intent is refused as uncommitted"));
    }

    @Test
    @DisplayName("changed committed workstreams are not read as applied")
    void changedWorkstreamsAreNotApplied() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        headers.update(current -> current.withDecomposition(current.intent(),
                List.of(new Workstream("ws-other", WORKSTREAM_TITLE, 2)), current.lifecycle()));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "changed workstreams are not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed workstreams are refused as uncommitted");
    }

    @Test
    @DisplayName("a changed committed lifecycle is not read as applied")
    void changedLifecycleIsNotApplied() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        headers.update(current -> current.terminated(TerminalReason.COMPLETED, AT));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed lifecycle is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed lifecycle is refused as uncommitted");
    }

    @Test
    @DisplayName("a changed intent kept by a draft without intent is not read as applied")
    void changedPreservedIntentIsNotApplied() {
        var planA = planId("plan-a");
        headers.update(current -> current.withDecomposition(intent(), current.workstreams(), Lifecycle.ACTIVE));
        var draft = draft(Run.AGAIN, null, List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        var other = new EpicIntent(DESTINATION + " changed", DONE_WHEN, List.of(NON_GOAL), List.of(),
                List.of(new SourceClaim(SOURCE_CLAIM_TEXT, NON_GOAL, null)));
        headers.update(current -> current.withDecomposition(other, current.workstreams(), current.lifecycle()));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed preserved intent is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed preserved intent is refused as uncommitted");
    }

    @Test
    @DisplayName("a missing committed row is not read as applied")
    void missingRowIsNotApplied() throws Exception {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        Files.delete(ledgerDirectory.resolve("queue").resolve(planA + ".json"));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a missing row is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the missing row is refused as uncommitted");
    }

    @Test
    @DisplayName("a committed row that is no longer staged is not read as applied")
    void changedRowStatusIsNotApplied() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        queue.replace(queue.read(planA).orElseThrow().withStatus(Status.RUNNING, AT.plusSeconds(1)));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a row that is no longer staged is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed row status is refused as uncommitted");
    }

    @Test
    @DisplayName("a committed row whose fields changed is not read as applied")
    void changedRowFieldsAreNotApplied() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        var committed = queue.read(planA).orElseThrow();
        queue.replace(committed.withStaging(List.of(), new DeclaredSurface(List.of(FILE_B), List.of()),
                AT.plusSeconds(1)));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "changed row fields are not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed row fields are refused as uncommitted");
    }

    @Test
    @DisplayName("a committed new row whose origin changed is not read as applied")
    void changedNewRowOriginIsNotApplied() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        queue.replace(withOrigin(queue.read(planA).orElseThrow(), CoreGenerators.chatOrigins().next()));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed new row origin is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed new row origin is refused as uncommitted");
    }

    @Test
    @DisplayName("a committed amended row whose origin changed is not read as applied")
    void changedAmendedRowOriginIsNotApplied() {
        var plan = planId("plan-amend");
        var staged = CoreGenerators.chatOrigins().next();
        queue.create(position -> withOrigin(committedRow(plan, position, Status.STAGED, FILE_A), staged));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(plan, PARSED));
        var header = headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)), Lifecycle.ACTIVE));
        var accepted = CoreGenerators.chatOrigins().next();
        var draft = draft(Run.AGAIN, null, List.of(row(plan, plan, FILE_A, accepted)), Map.of(plan, PARSED),
                header.workstreams(), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        queue.replace(withOrigin(queue.read(plan).orElseThrow(), CoreGenerators.chatOrigins().next()));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed amended row origin is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed amended row origin is refused as uncommitted");
    }

    @Test
    @DisplayName("a changed origin kept by an amendment without origin is not read as applied")
    void changedPreservedOriginIsNotApplied() {
        var plan = planId("plan-amend");
        var staged = CoreGenerators.chatOrigins().next();
        queue.create(position -> withOrigin(committedRow(plan, position, Status.STAGED, FILE_A), staged));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(plan, PARSED));
        var header = headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)), Lifecycle.ACTIVE));
        var draft = draft(Run.AGAIN, null, List.of(row(plan, plan, FILE_A, null)), Map.of(plan, PARSED),
                header.workstreams(), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        queue.replace(withOrigin(queue.read(plan).orElseThrow(), CoreGenerators.chatOrigins().next()));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed preserved origin is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed preserved origin is refused as uncommitted");
    }

    @Test
    @DisplayName("a dropped row that is not retired or is missing is not read as applied")
    void droppedRowNotRetiredOrMissingIsNotApplied() throws Exception {
        var planA = planId("plan-a");
        var dropped = planId("plan-dropped");
        queue.create(position -> committedRow(dropped, position, Status.STAGED, FILE_B));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(dropped, PARSED));
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of(dropped));
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        queue.replace(queue.read(dropped).orElseThrow().withStatus(Status.STAGED, AT.plusSeconds(1)));
        var notRetired = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a dropped row that is staged again is not applied");
        Files.delete(ledgerDirectory.resolve("queue").resolve(dropped + ".json"));
        var missing = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a missing dropped row is not applied");

        assertAll("the dropped row mismatches",
                () -> assertEquals("No saved decomposition draft exists for the commit", notRetired.getMessage(),
                        "the non-retired dropped row is refused as uncommitted"),
                () -> assertEquals("No saved decomposition draft exists for the commit", missing.getMessage(),
                        "the missing dropped row is refused as uncommitted"));
    }

    @Test
    @DisplayName("a committed section whose content changed is not read as applied")
    void changedSectionIsNotApplied() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(planA, RESCOPED));

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed section is not applied");

        assertEquals("No saved decomposition draft exists for the commit", refusal.getMessage(),
                "the changed section is refused as uncommitted");
    }

    @Test
    @DisplayName("a plan id of the longest valid length, 64 characters, is staged, checked and committed")
    void longestValidPlanIdIsStagedCheckedAndCommitted() {
        // 64 characters: the longest plan id. Its ordinal PLAN-<id> holds 69, the bound of the queue row schema.
        var longPlan = "p" + Generators.letterStrings(62, 62).next().toLowerCase(Locale.ROOT) + "z";
        var empty = draft(intent(), List.of(), Map.of(longPlan, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var context = new DecompositionSubmits.Context(epicId, null, List.of(), view);

        var staged = DecompositionSubmits.stage(empty, DecompositionSubmits.Stage.builder().planId(longPlan)
                .specSection(longPlan).surfacePaths(List.of(FILE_A)).surfaceModules(List.of())
                .prerequisites(List.of()).workstreamId("ws-one").doneWhen(ROW_DONE_WHEN).build(), context, AT);
        var draft = assertInstanceOf(DecompositionSubmits.Accepted.class, staged, "the long plan id is staged")
                .draft();
        var written = drafts.write(draft, 0L);
        commit(null).commit(written, view);

        var row = queue.list().rows().getFirst();
        assertAll("the longest plan id",
                () -> assertEquals(64, longPlan.length(), "the plan id holds the longest valid length"),
                () -> assertEquals(longPlan, row.planId(), "the committed row is the long plan's"),
                () -> assertEquals("PLAN-" + longPlan, row.ordinal(), "the row carries the full ordinal"),
                () -> assertEquals(EpicQueueRow.ORDINAL_MAX_LENGTH, row.ordinal().length(),
                        "the ordinal sits at the row's bound"),
                () -> assertEquals(Status.STAGED, row.status(), "the long plan's row is staged"));
    }

    private Row row(String planId, @Nullable String replaces, String path, @Nullable ChatOrigin origin) {
        return Row.builder().planId(planId).replaces(replaces).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(planId).doneWhen(ROW_DONE_WHEN).editedByOperator(false).origin(origin)
                .build();
    }

    @Test
    @DisplayName("a row accepted from a chat is committed with its origin, and another row with none")
    void chatOriginReachesTheCommittedRow() {
        var planA = planId("plan-a");
        var planB = planId("plan-b");
        var origin = CoreGenerators.chatOrigins().next();
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, PARSED);
        sections.put(planB, PARSED);
        var draft = draft(intent(), List.of(row(planA, null, FILE_A, origin), row(planB, null, FILE_B, null)),
                sections, List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);

        commit(null).commit(written, view);

        assertAll("the committed rows' origins",
                () -> assertEquals(origin, queue.read(planA).orElseThrow().origin(),
                        "the chat's row carries the chat origin"),
                () -> assertNull(queue.read(planB).orElseThrow().origin(), "a row without a chat has no origin"));
    }

    @Test
    @DisplayName("an amendment from a chat takes the draft row's origin, and one without keeps the row's own")
    void amendmentTakesTheDraftRowsOrigin() {
        var fromChat = planId("plan-chat");
        var plain = planId("plan-plain");
        var staged = CoreGenerators.chatOrigins().next();
        var accepted = CoreGenerators.chatOrigins().next();
        queue.create(position -> withOrigin(committedRow(fromChat, position, Status.STAGED, FILE_A), staged));
        queue.create(position -> withOrigin(committedRow(plain, position, Status.STAGED, FILE_B), staged));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(fromChat, PARSED, plain, PARSED));
        var header = headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)), Lifecycle.ACTIVE));
        var sections = new LinkedHashMap<String, String>();
        sections.put(fromChat, PARSED);
        sections.put(plain, PARSED);
        var draft = draft(Run.AGAIN, null, List.of(row(fromChat, fromChat, FILE_C, accepted),
                row(plain, plain, FILE_D, null)), sections, header.workstreams(), List.of());
        var written = drafts.write(draft, 0L);

        commit(null).commit(written, view);

        assertAll("the amended rows' origins",
                () -> assertEquals(accepted, queue.read(fromChat).orElseThrow().origin(),
                        "the amendment names the chat it came from"),
                () -> assertEquals(staged, queue.read(plain).orElseThrow().origin(),
                        "an amendment without a chat keeps the origin"));
    }

    @Test
    @DisplayName("an amendment that changes only the section text still records the chat it came from")
    void amendmentOfTheSectionAloneRecordsTheChat() {
        var plan = planId("plan-chat");
        var staged = CoreGenerators.chatOrigins().next();
        var accepted = CoreGenerators.chatOrigins().next();
        queue.create(position -> withOrigin(committedRow(plan, position, Status.STAGED, FILE_A), staged));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(plan, PARSED));
        var header = headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)), Lifecycle.ACTIVE));
        var sections = new LinkedHashMap<String, String>();
        sections.put(plan, PARSED);
        var draft = draft(Run.AGAIN, null, List.of(row(plan, plan, FILE_A, accepted)), sections,
                header.workstreams(), List.of());
        var written = drafts.write(draft, 0L);

        commit(null).commit(written, view);

        assertEquals(accepted, queue.read(plan).orElseThrow().origin(),
                "the row with unchanged fields names the chat");
    }

    @Test
    @DisplayName("a staged row of another origin refuses the commit before the header and any row is written")
    void rowOfAnotherOriginIsRefusedBeforeAnyWrite() {
        var added = planId("plan-a");
        var conflicting = planId("plan-b");
        queue.create(position -> withOrigin(committedRow(conflicting, position, Status.STAGED, FILE_B),
                CoreGenerators.chatOrigins().next()));
        var sections = new LinkedHashMap<String, String>();
        sections.put(added, PARSED);
        sections.put(conflicting, PARSED);
        var draft = draft(intent(), List.of(row(added, null, FILE_A, null),
                        row(conflicting, null, FILE_B, CoreGenerators.chatOrigins().next())), sections,
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        var commit = commit(null);

        assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "a staged row of another origin is refused");

        assertAll("nothing is written before the refusal",
                () -> assertTrue(queue.read(added).isEmpty(), "the earlier row of the draft is not staged"),
                () -> assertNull(headers.read().orElseThrow().intent(), "the header keeps no intent"));
    }

    @Test
    @DisplayName("an amendment that takes the edge to an ended plan away lifts the hold prerequisite_ended")
    void amendmentLiftsTheHold() {
        var ended = planId("plan-ended");
        var dependant = planId("plan-dependant");
        queue.create(position -> committedRow(ended, position, Status.CANCELLED, FILE_A));
        queue.create(position -> committedRow(dependant, position, Status.STAGED, FILE_B));
        var stored = queue.read(dependant).orElseThrow();
        queue.replace(stored.withStaging(List.of(ended), stored.declaredSurface(), AT)
                .withHeld(new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT), AT));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(dependant, PARSED));
        var header = headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)), Lifecycle.ACTIVE));
        var draft = draft(Run.AGAIN, null, List.of(row(dependant, dependant, FILE_B)), Map.of(dependant, PARSED),
                header.workstreams(), List.of());
        var written = drafts.write(draft, 0L);

        commit(null).commit(written, view);

        assertNull(queue.read(dependant).orElseThrow().held(), "the hold ends with its edge");
    }

    private static EpicQueueRow withOrigin(EpicQueueRow row, ChatOrigin origin) {
        return EpicQueueRow.builder().formatVersion(row.formatVersion()).planId(row.planId()).ordinal(row.ordinal())
                .position(row.position()).workstreamId(row.workstreamId()).status(row.status())
                .prerequisites(row.prerequisites()).declaredSurface(row.declaredSurface())
                .specSection(row.specSection()).doneWhen(row.doneWhen()).origin(origin).stagedAt(row.stagedAt())
                .updatedAt(row.updatedAt()).build();
    }

    @Test
    @DisplayName("a later run changes staged rows only and leaves shipped, running and paused rows")
    void laterRunChangesStagedRowsOnly() throws Exception {
        var shipped = planId("plan-shipped");
        var running = planId("plan-running");
        var paused = planId("plan-paused");
        var staged = planId("plan-staged");
        var dropped = planId("plan-dropped");
        queue.create(position -> committedRow(shipped, position, Status.MERGED, FILE_A));
        queue.create(position -> committedRow(running, position, Status.RUNNING, FILE_B));
        queue.create(position -> committedRow(paused, position, Status.PAUSED, FILE_C));
        queue.create(position -> committedRow(staged, position, Status.STAGED, FILE_D));
        queue.create(position -> committedRow(dropped, position, Status.STAGED, FILE_E));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(staged, PARSED, dropped, PARSED));
        var beforeShipped = Files.readAllBytes(ledgerDirectory.resolve("queue").resolve(shipped + ".json"));
        var beforeRunning = Files.readAllBytes(ledgerDirectory.resolve("queue").resolve(running + ".json"));
        var beforePaused = Files.readAllBytes(ledgerDirectory.resolve("queue").resolve(paused + ".json"));
        var headerBefore = headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)), Lifecycle.ACTIVE));
        var newPlan = planId("plan-new");
        var sections = new LinkedHashMap<String, String>();
        sections.put(staged, PARSED);
        sections.put(dropped, PARSED);
        sections.put(newPlan, PARSED);
        var amended = Row.builder().planId(staged).replaces(staged).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(FILE_F), List.of()))
                .specSection(staged).doneWhen(ROW_DONE_WHEN)
                .editedByOperator(false).build();
        var added = row(newPlan, null, FILE_E);
        var draft = draft(Run.AGAIN, null, List.of(amended, added), sections,
                headerBefore.workstreams(), List.of(dropped));
        var written = drafts.write(draft, 0L);

        commit(null).commit(written, view);

        var rows = queue.list().rows();
        var byId = new LinkedHashMap<String, EpicQueueRow>();
        rows.forEach(row -> byId.put(row.planId(), row));
        assertAll("the later run",
                () -> assertEquals(headerBefore.intent(), headers.read().orElseThrow().intent(),
                        "the plan revision never changes the intent"),
                () -> assertArrayEquals(beforeShipped, Files.readAllBytes(ledgerDirectory.resolve("queue")
                        .resolve(shipped + ".json")), "the shipped row is unchanged"),
                () -> assertArrayEquals(beforeRunning, Files.readAllBytes(ledgerDirectory.resolve("queue")
                        .resolve(running + ".json")), "the running row is unchanged"),
                () -> assertArrayEquals(beforePaused, Files.readAllBytes(ledgerDirectory.resolve("queue")
                        .resolve(paused + ".json")), "the paused row is unchanged"),
                () -> assertEquals(List.of(FILE_F), byId.get(staged).declaredSurface().paths(),
                        "the staged row surface is amended"),
                () -> assertEquals(Status.RETIRED, byId.get(dropped).status(), "the dropped row is retired"),
                () -> assertTrue(byId.containsKey(newPlan), "the new row is staged"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is deleted after the commit"));
    }

    @Test
    @DisplayName("workstreams accepted by validation are preserved alongside new ones")
    void workstreamsArePreservedOnCommit() {
        headers.update(current -> current.withDecomposition(intent(),
                List.of(new Workstream("ws-old", Generators.letterStrings(5, 30).next(), 1)), Lifecycle.ACTIVE));
        var planA = planId("plan-a");
        var oldRow = Row.builder().planId(planA).replaces(null).workstreamId("ws-old")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(FILE_A), List.of()))
                .specSection(planA).doneWhen(ROW_DONE_WHEN).editedByOperator(false)
                .build();
        var draft = draft(null, List.of(oldRow), Map.of(planA, PARSED),
                List.of(new Workstream("ws-new", Generators.letterStrings(5, 30).next(), 2)), List.of());
        var written = drafts.write(draft, 0L);

        commit(null).commit(written, view);

        var header = headers.read().orElseThrow();
        assertAll("the merged workstreams",
                () -> assertEquals(List.of("ws-old", "ws-new"), header.workstreams().stream()
                        .map(Workstream::workstreamId).toList(), "the old workstream is preserved"),
                () -> assertEquals("ws-old", queue.read(planA).orElseThrow().workstreamId(),
                        "the row keeps its workstream"));
    }

    @Test
    @DisplayName("a changed section of a non-staged row is refused before any write")
    void changedSectionOfNonStagedRowRefused() throws Exception {
        var running = planId("plan-running");
        var staged = planId("plan-staged");
        queue.create(position -> committedRow(running, position, Status.RUNNING, FILE_A));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(running, PARSED));
        headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)), Lifecycle.ACTIVE));
        var beforeSpec = Files.readAllBytes(ledgerDirectory.resolve("spec.md"));
        var sections = new LinkedHashMap<String, String>();
        sections.put(staged, PARSED);
        sections.put(running, RESCOPED);
        var draft = draft(intent(), List.of(row(staged, null, FILE_B)), sections,
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);

        assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "a changed running section is refused");

        assertArrayEquals(beforeSpec, Files.readAllBytes(ledgerDirectory.resolve("spec.md")),
                "the running section is left untouched");
    }

    @Test
    @DisplayName("a change to a non-staged row is refused and leaves the ledger unchanged")
    void nonStagedRowChangeRefused() throws Exception {
        var running = planId("plan-running");
        queue.create(position -> committedRow(running, position, Status.RUNNING, FILE_A));
        var before = ledgerSnapshot();
        var draft = draft(intent(), List.of(row(running, running, FILE_B)),
                Map.of(running, PARSED), List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);

        assertThrows(RuntimeException.class, () -> commit(null).commit(written, view),
                "a change to a running row is refused");

        assertEquals(before.keySet(), ledgerSnapshot().keySet(), "the ledger files are unchanged");
        for (var path : before.keySet()) {
            assertArrayEquals(before.get(path), ledgerSnapshot().get(path), "the ledger bytes are unchanged");
        }
    }

    @ParameterizedTest
    @EnumSource(Step.class)
    @DisplayName("a crash between each pair of writes, and after the last, resumes to the same ledger")
    void crashResumesToSameLedger(Step crashAt) throws Exception {
        var planA = planId("plan-a");
        var planB = planId("plan-b");
        var staged = planId("plan-staged");
        var dropped = planId("plan-dropped");
        var caseBase = base.resolve("case-" + crashAt.name());
        var cleanLedger = caseBase.resolve("clean-ledger");
        var crashLedger = caseBase.resolve("crash-ledger");
        var cleanScope = JournalScope.epic(caseBase.resolve("clean-store"), projectId, epicId);
        var crashScope = JournalScope.epic(caseBase.resolve("crash-store"), projectId, epicId);
        for (var directory : List.of(cleanLedger, crashLedger, cleanScope.pathBase(), crashScope.pathBase())) {
            Files.createDirectories(directory);
        }
        LockManager cleanLocks = createMock(LockManager.class);
        expect(cleanLocks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(cleanLocks);
        LockManager crashLocks = createMock(LockManager.class);
        expect(crashLocks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(crashLocks);
        AuditSink cleanSink = createNiceMock(AuditSink.class);
        replay(cleanSink);
        AuditSink crashSink = createNiceMock(AuditSink.class);
        replay(crashSink);
        var cleanLock = cleanScope.lockKey();
        var crashLock = crashScope.lockKey();
        var baseHeader = header(Lifecycle.DECOMPOSING, null);
        new EpicHeaderStore(cleanLedger, cleanLock, cleanLocks).create(baseHeader);
        new EpicHeaderStore(crashLedger, crashLock, crashLocks).create(baseHeader);
        new EpicQueueStore(cleanLedger, cleanLock, cleanLocks).create(position ->
                committedRow(staged, position, Status.STAGED, FILE_A));
        new EpicQueueStore(crashLedger, crashLock, crashLocks).create(position ->
                committedRow(staged, position, Status.STAGED, FILE_A));
        new EpicQueueStore(cleanLedger, cleanLock, cleanLocks).create(position ->
                committedRow(dropped, position, Status.STAGED, FILE_B));
        new EpicQueueStore(crashLedger, crashLock, crashLocks).create(position ->
                committedRow(dropped, position, Status.STAGED, FILE_B));
        EpicSpec.write(cleanLedger.resolve("spec.md"), Map.of(staged, PARSED, dropped, PARSED));
        EpicSpec.write(crashLedger.resolve("spec.md"), Map.of(staged, PARSED, dropped, PARSED));
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, PARSED + "\n");
        sections.put(planB, PARSED + "\n");
        sections.put(staged, PARSED);
        sections.put(dropped, PARSED);
        var draft = draft(intent(), List.of(row(planA, null, FILE_D), row(planB, null, FILE_E)),
                sections, List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of(dropped));
        var cleanDraft = new DecompositionDraftStore(cleanScope, cleanLocks, cleanSink, CLOCK).write(draft, 0L);
        var crashDraft = new DecompositionDraftStore(crashScope, crashLocks, crashSink, CLOCK).write(draft, 0L);
        new DecompositionCommit(cleanLedger, cleanScope, cleanLocks, cleanSink, CLOCK, null, false)
                .commit(cleanDraft, view);
        var crashed = new DecompositionCommit(crashLedger, crashScope, crashLocks, crashSink, CLOCK, null, false,
                step -> {
                    if (step == crashAt) {
                        throw new CommitCrash(step);
                    }
                });
        assertThrows(CommitCrash.class, () -> crashed.commit(crashDraft, view), "the crash stops the commit");
        new DecompositionCommit(crashLedger, crashScope, crashLocks, crashSink, CLOCK, null, false)
                .commit(crashDraft, view);

        assertAll("the resumed ledger at " + crashAt,
                () -> assertSameLedger(cleanLedger, crashLedger),
                () -> assertTrue(new DecompositionDraftStore(crashScope, crashLocks, crashSink, CLOCK)
                        .read().isEmpty(), "the draft is gone after the resume"));
    }

    @Test
    @DisplayName("a draft failing a check is refused before any ledger write")
    void failingCheckRefusesCommit() throws Exception {
        var planA = planId("plan-a");
        var planB = planId("plan-b");
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, PARSED);
        sections.put(planB, PARSED);
        var draft = draft(intent(), List.of(row(planA, null, FILE_A), row(planB, null, FILE_A)), sections,
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        var before = ledgerSnapshot();

        var refusal = assertThrows(IllegalStateException.class, () -> commit(null).commit(written, view),
                "the failing surface check refuses the commit");

        assertAll("the refused commit",
                () -> assertTrue(refusal.getMessage().contains(DecompositionChecks.SURFACE_OVERLAP),
                        "the refusal names the failing check"),
                () -> assertEquals(before.keySet(), ledgerSnapshot().keySet(), "no ledger file is created"));
        for (var path : before.keySet()) {
            assertArrayEquals(before.get(path), ledgerSnapshot().get(path), "the ledger bytes are unchanged");
        }
    }

    private void assertSameLedger(Path clean, Path crashed) throws Exception {
        var cleanFiles = new TreeSet<String>();
        var crashedFiles = new TreeSet<String>();
        try (var files = Files.walk(clean)) {
            files.filter(Files::isRegularFile).map(path -> clean.relativize(path).toString())
                    .forEach(cleanFiles::add);
        }
        try (var files = Files.walk(crashed)) {
            files.filter(Files::isRegularFile).map(path -> crashed.relativize(path).toString())
                    .forEach(crashedFiles::add);
        }
        assertEquals(cleanFiles, crashedFiles, "the same ledger files exist");
        for (var relative : cleanFiles) {
            assertArrayEquals(Files.readAllBytes(clean.resolve(relative)),
                    Files.readAllBytes(crashed.resolve(relative)), "the ledgers hold the same bytes");
        }
    }

    @Test
    @DisplayName("a released project refuses the commit with project_released")
    void releasedProjectRefusesCommit() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        var commit = new DecompositionCommit(ledgerDirectory, scope, locks, auditSink, CLOCK, null, true);

        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "a released project refuses the commit");

        assertAll("the released project refusal",
                () -> assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), refusal.getMessage(),
                        "the refusal is project_released"),
                () -> assertEquals(Lifecycle.DECOMPOSING, headers.read().orElseThrow().lifecycle(),
                        "the header stays decomposing"));
    }

    @Test
    @DisplayName("a commit on an epic ended in the machine scope refuses epic_ended")
    void machineEndedEpicRefusesCommit() {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var written = drafts.write(draft, 0L);
        var commit = new DecompositionCommit(ledgerDirectory, scope, locks, auditSink, CLOCK, "released", false);

        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "an epic ended in the machine scope refuses the commit");

        assertEquals("epic_ended", refusal.getMessage(), "the refusal is epic_ended");
    }

    @Test
    @DisplayName("an edit made between the review and the agreement makes the agreement a conflict")
    void anEditBeforeTheAgreementMakesItAConflict() throws Exception {
        var planA = planId("plan-a");
        var draft = draft(intent(), List.of(row(planA, null, FILE_A)), Map.of(planA, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)), List.of());
        var agreed = drafts.write(draft, 0L);
        var edited = drafts.write(draft(Run.AGAIN, intent(), draft.rows(), draft.sections(), draft.workstreams(),
                List.of()), agreed.revision());
        var ledgerBefore = ledgerSnapshot();

        var conflict = assertThrows(SettingsConflict.class, () -> commit(null).commit(agreed, view),
                "the older agreement is refused conflict");

        assertAll("the conflict",
                () -> assertEquals(agreed.revision(), conflict.expectedRevision(), "the agreement revision is named"),
                () -> assertEquals(edited.revision(), conflict.currentRevision(), "the current revision is named"),
                () -> assertEquals(edited, conflict.currentValue().orElseThrow(), "the current draft is carried"),
                () -> assertEquals(ledgerBefore.keySet(), ledgerSnapshot().keySet(), "no ledger file is created"),
                () -> assertEquals(Optional.of(edited), drafts.read(), "the current draft stays stored"));
        for (var path : ledgerBefore.keySet()) {
            assertArrayEquals(ledgerBefore.get(path), ledgerSnapshot().get(path), "the ledger bytes are unchanged");
        }
    }

    @Test
    @DisplayName("decompose again is refused epic_ended on an ended epic and project_released first")
    void decomposeAgainGuard() {
        var active = header(Lifecycle.ACTIVE, intent());
        var terminal = active.terminated(TerminalReason.COMPLETED, AT);

        assertAll("the decompose-again guard",
                () -> assertEquals(Optional.of(PlanActRefusal.EPIC_ENDED.wireName()),
                        DecompositionCommit.decomposeAgainRefusal(terminal, null, false),
                        "a terminal epic refuses decompose again with epic_ended"),
                () -> assertEquals(Optional.of(PlanActRefusal.EPIC_ENDED.wireName()),
                        DecompositionCommit.decomposeAgainRefusal(active, "released", false),
                        "a released epic refuses decompose again with epic_ended"),
                () -> assertEquals(Optional.of(PlanActRefusal.PROJECT_RELEASED.wireName()),
                        DecompositionCommit.decomposeAgainRefusal(terminal, null, true),
                        "a released project refuses with project_released"),
                () -> assertTrue(DecompositionCommit.decomposeAgainRefusal(active, null, false).isEmpty(),
                        "an active epic offers decompose again"),
                () -> assertFalse(DecompositionCommit.firstDecompositionCommitted(
                                header(Lifecycle.DECOMPOSING, null)),
                        "no first decomposition is committed while decomposing"),
                () -> assertTrue(DecompositionCommit.firstDecompositionCommitted(active),
                        "the active epic's first decomposition is committed"));
    }
}
