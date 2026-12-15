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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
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
import de.planmarshall.core.store.LockKey;
import de.planmarshall.workflow.epic.DecompositionCommit.CommitCrash;
import de.planmarshall.workflow.epic.DecompositionCommit.Step;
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

    private static final Instant AT = Instant.parse("2026-12-15T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String FILE_C = "pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java";
    private static final String PARSED = "### Claim Labels\n\n- OBSERVED: the claim is stated";

    @TempDir
    Path base;

    private String suffix;
    private String projectId;
    private String epicId;
    private Path ledgerDirectory;
    private Path machineDirectory;
    private LockKey epicLock;
    private LockManager locks;
    private EpicHeaderStore headers;
    private EpicQueueStore queue;
    private DecompositionDraftStore drafts;

    @BeforeEach
    void setUp() throws Exception {
        suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        ledgerDirectory = base.resolve("ledger").resolve(epicId);
        machineDirectory = base.resolve("machine").resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        Files.createDirectories(machineDirectory);
        epicLock = LockKey.epic(base, projectId, epicId);
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        headers = new EpicHeaderStore(ledgerDirectory, epicLock, locks);
        queue = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        drafts = new DecompositionDraftStore(machineDirectory, epicLock, locks);
        headers.create(header(Lifecycle.DECOMPOSING, null));
    }

    private EpicHeader header(Lifecycle lifecycle, EpicIntent intent) {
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
        return new EpicIntent("The epic states where it ends clearly",
                List.of("The first check passes", "The second check passes", "The third check passes"),
                List.of("No chat integration"), List.of(),
                List.of(new SourceClaim("The source claim text", "No chat integration", null)));
    }

    private String planId(String marker) {
        return marker + "-" + suffix;
    }

    private Row row(String planId, String replaces, String path) {
        return Row.builder().planId(planId).replaces(replaces).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(planId).doneWhen("The row agreement round-trips to the ledger").editedByOperator(false)
                .build();
    }

    private DecompositionDraft draft(EpicIntent intent, List<Row> rows, Map<String, String> sections,
            List<Workstream> workstreams, List<String> dropped) {
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(Run.FIRST)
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
                List.of(new Workstream("ws-one", "The first workstream", 1)), List.of());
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
                .doneWhen("The committed row round-trips through the ledger")
                .stagedAt(AT)
                .updatedAt(AT)
                .build();
    }

    private DecompositionCommit commit(Step crashAt) {
        return crashAt == null
                ? new DecompositionCommit(ledgerDirectory, machineDirectory, epicLock, locks, CLOCK)
                : new DecompositionCommit(ledgerDirectory, machineDirectory, epicLock, locks, CLOCK,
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
        drafts.write(draft);

        commit(null).commit(draft);

        var header = headers.read().orElseThrow();
        var rows = queue.list().rows();
        var sections = EpicSpec.read(ledgerDirectory.resolve("spec.md"));
        assertAll("the committed ledger",
                () -> assertEquals(intent(), header.intent(), "the intent is written to the header"),
                () -> assertEquals(draft.workstreams(), header.workstreams(), "the workstreams are written"),
                () -> assertEquals(Lifecycle.ACTIVE, header.lifecycle(), "the lifecycle becomes active"),
                () -> assertEquals(2, rows.size(), "both rows are staged"),
                () -> assertEquals(Set.of(planA, planB), rows.stream().map(EpicQueueRow::planId)
                        .collect(java.util.stream.Collectors.toSet()), "the new rows are in the ledger"),
                () -> assertTrue(rows.stream().allMatch(row -> row.status() == Status.STAGED),
                        "the new rows are staged"),
                () -> assertEquals(2, sections.size(), "both sections are written"),
                () -> assertTrue(sections.containsKey(planA) && sections.containsKey(planB),
                        "both sections are in spec.md"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is gone after the ledger write"));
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
        queue.create(position -> committedRow(staged, position, Status.STAGED, FILE_A));
        queue.create(position -> committedRow(dropped, position, Status.STAGED, FILE_B));
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(staged, PARSED, dropped, PARSED));
        var beforeShipped = Files.readAllBytes(ledgerDirectory.resolve("queue").resolve(shipped + ".json"));
        var beforeRunning = Files.readAllBytes(ledgerDirectory.resolve("queue").resolve(running + ".json"));
        var beforePaused = Files.readAllBytes(ledgerDirectory.resolve("queue").resolve(paused + ".json"));
        var headerBefore = headers.update(current -> current.withDecomposition(intent(), List.of(
                new Workstream("ws-one", "The first workstream", 1)), Lifecycle.ACTIVE));
        var newPlan = planId("plan-new");
        var sections = new LinkedHashMap<String, String>();
        sections.put(staged, PARSED);
        sections.put(dropped, PARSED);
        sections.put(newPlan, PARSED);
        var amended = Row.builder().planId(staged).replaces(staged).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(FILE_C), List.of()))
                .specSection(staged).doneWhen("The amended row round-trips to the ledger")
                .editedByOperator(false).build();
        var added = row(newPlan, null, FILE_A);
        var draft = draft(null, List.of(amended, added), sections,
                headerBefore.workstreams(), List.of(dropped));
        drafts.write(draft);

        commit(null).commit(draft);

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
                () -> assertEquals(List.of(FILE_C), byId.get(staged).declaredSurface().paths(),
                        "the staged row is amended"),
                () -> assertEquals(Status.RETIRED, byId.get(dropped).status(), "the dropped row is retired"),
                () -> assertTrue(byId.containsKey(newPlan), "the new row is staged"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is deleted after the commit"));
    }

    @Test
    @DisplayName("a change to a non-staged row is refused and leaves the ledger unchanged")
    void nonStagedRowChangeRefused() throws Exception {
        var running = planId("plan-running");
        queue.create(position -> committedRow(running, position, Status.RUNNING, FILE_A));
        var before = ledgerSnapshot();
        var draft = draft(intent(), List.of(row(running, running, FILE_B)),
                Map.of(running, PARSED), List.of(new Workstream("ws-one", "The first workstream", 1)), List.of());

        assertThrows(RuntimeException.class, () -> commit(null).commit(draft),
                "a change to a running row is refused");

        assertEquals(before.keySet(), ledgerSnapshot().keySet(), "the ledger files are unchanged");
        for (var path : before.keySet()) {
            assertArrayEquals(before.get(path), ledgerSnapshot().get(path),
                    "the ledger bytes are unchanged: " + path);
        }
    }

    @Test
    @DisplayName("a crash between each pair of writes resumes to the same ledger")
    void crashResumesToSameLedger() throws Exception {
        var planA = planId("plan-a");
        var planB = planId("plan-b");
        var staged = planId("plan-staged");
        var dropped = planId("plan-dropped");
        for (var crashAt : List.of(Step.HEADER, Step.QUEUE_ROWS, Step.DROPPED_ROWS, Step.SECTIONS)) {
            var caseBase = base.resolve("case-" + crashAt.name());
            var cleanLedger = caseBase.resolve("clean-ledger");
            var crashLedger = caseBase.resolve("crash-ledger");
            var cleanMachine = caseBase.resolve("clean-machine");
            var crashMachine = caseBase.resolve("crash-machine");
            for (var directory : List.of(cleanLedger, crashLedger, cleanMachine, crashMachine)) {
                Files.createDirectories(directory);
            }
            LockManager cleanLocks = createMock(LockManager.class);
            expect(cleanLocks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
            replay(cleanLocks);
            LockManager crashLocks = createMock(LockManager.class);
            expect(crashLocks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
            replay(crashLocks);
            var baseHeader = header(Lifecycle.DECOMPOSING, null);
            new EpicHeaderStore(cleanLedger, epicLock, cleanLocks).create(baseHeader);
            new EpicHeaderStore(crashLedger, epicLock, crashLocks).create(baseHeader);
            new EpicQueueStore(cleanLedger, epicLock, cleanLocks).create(position ->
                    committedRow(staged, position, Status.STAGED, FILE_A));
            new EpicQueueStore(crashLedger, epicLock, crashLocks).create(position ->
                    committedRow(staged, position, Status.STAGED, FILE_A));
            new EpicQueueStore(cleanLedger, epicLock, cleanLocks).create(position ->
                    committedRow(dropped, position, Status.STAGED, FILE_B));
            new EpicQueueStore(crashLedger, epicLock, crashLocks).create(position ->
                    committedRow(dropped, position, Status.STAGED, FILE_B));
            EpicSpec.write(cleanLedger.resolve("spec.md"), Map.of(staged, PARSED, dropped, PARSED));
            EpicSpec.write(crashLedger.resolve("spec.md"), Map.of(staged, PARSED, dropped, PARSED));
            var sections = new LinkedHashMap<String, String>();
            sections.put(planA, PARSED);
            sections.put(planB, PARSED);
            sections.put(staged, PARSED);
            sections.put(dropped, PARSED);
            var draft = draft(intent(), List.of(row(planA, null, FILE_A), row(planB, null, FILE_B)),
                    sections, List.of(new Workstream("ws-one", "The first workstream", 1)), List.of(dropped));
            new DecompositionDraftStore(cleanMachine, epicLock, cleanLocks).write(draft);
            new DecompositionDraftStore(crashMachine, epicLock, crashLocks).write(draft);
            new DecompositionCommit(cleanLedger, cleanMachine, epicLock, cleanLocks, CLOCK).commit(draft);
            var crashed = new DecompositionCommit(crashLedger, crashMachine, epicLock, crashLocks, CLOCK,
                    step -> {
                        if (step == crashAt) {
                            throw new CommitCrash(step);
                        }
                    });
            assertThrows(CommitCrash.class, () -> crashed.commit(draft), "the crash stops the commit");
            new DecompositionCommit(crashLedger, crashMachine, epicLock, crashLocks, CLOCK).commit(draft);

            assertAll("the resumed ledger at " + crashAt,
                    () -> assertSameLedger(cleanLedger, crashLedger),
                    () -> assertTrue(new DecompositionDraftStore(crashMachine, epicLock, crashLocks).read()
                            .isEmpty(), "the draft is gone after the resume"));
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
                    Files.readAllBytes(crashed.resolve(relative)), "same ledger bytes: " + relative);
        }
    }

    @Test
    @DisplayName("decompose again is refused on a terminal or released epic and offered on an active one")
    void decomposeAgainGuard() {
        var active = header(Lifecycle.ACTIVE, intent());
        var terminal = active.terminated(TerminalReason.COMPLETED, AT);

        assertAll("the decompose-again guard",
                () -> assertTrue(DecompositionCommit.decomposeAgainRefusal(terminal, null).isPresent(),
                        "a terminal epic refuses decompose again"),
                () -> assertTrue(DecompositionCommit.decomposeAgainRefusal(active, "released").isPresent(),
                        "a released epic refuses decompose again"),
                () -> assertTrue(DecompositionCommit.decomposeAgainRefusal(active, null).isEmpty(),
                        "an active epic offers decompose again"));
    }
}
