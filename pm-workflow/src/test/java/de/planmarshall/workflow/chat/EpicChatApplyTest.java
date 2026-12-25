/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.EpicChatApply.Applied;
import de.planmarshall.workflow.chat.EpicChatApply.Refused;
import de.planmarshall.workflow.chat.EpicChatApply.RowChange;
import de.planmarshall.workflow.epic.DecompositionChecks;
import de.planmarshall.workflow.epic.WorkspaceView;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The apply path of a chat about an epic (PM-WF-24): an accepted change is a staged row that passed the epic's checks
 * and carries the chat's origin; a change that breaks the surface disjointness or makes a dependency cycle is refused
 * with its finding and writes nothing; the row of a plan that runs is never changed.
 */
@EnableGeneratorController
@DisplayName("The apply path of an epic's chat")
class EpicChatApplyTest {

    private static final Instant STAGED_AT = Instant.ofEpochSecond(Generators.longs(0, 1_000_000_000L).next());
    private static final Instant AT = STAGED_AT.plusSeconds(Generators.longs(1, 100_000L).next());
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    // The paths are fixture paths of the workspace view the surfaces resolve against.
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String FILE_C = "pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java";
    private static final String FILE_D = "pm-core/src/main/java/de/planmarshall/core/store/EpicSpec.java";
    private static final String DONE_WHEN = Generators.letterStrings(10, 50).next();

    @TempDir
    Path base;

    private EpicQueueStore queue;
    private EpicChatApply apply;
    private WorkspaceView view;
    private ChatOrigin origin;
    private String planA;
    private String planB;
    private String planC;

    @BeforeEach
    void stageThreeRows() throws IOException {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        var projectId = "project-" + suffix;
        var epicId = "epic-" + suffix;
        var ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        var epicLock = LockKey.epic(base, projectId, epicId);
        var scope = JournalScope.epic(base, projectId, epicId);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        queue = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        view = new WorkspaceView(Set.of(FILE_A, FILE_B, FILE_C, FILE_D),
                Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"), Set.of(".marshall/local"));
        planA = "plan-a-" + suffix;
        planB = "plan-b-" + suffix;
        planC = "plan-c-" + suffix;
        queue.create(position -> row(planA, position, Status.STAGED, List.of(), FILE_A));
        queue.create(position -> row(planB, position, Status.STAGED, List.of(planA), FILE_B));
        queue.create(position -> row(planC, position, Status.STAGED, List.of(), FILE_C));
        origin = CoreGenerators.chatOrigins().next();
        apply = new EpicChatApply(ledgerDirectory, scope, locks, CLOCK);
    }

    @Test
    @DisplayName("an accepted change is a staged row that passed its checks and names the chat it came from")
    void acceptedChangeIsAStagedRow() {
        var change = new RowChange(planC, List.of(planA), surface(FILE_C, FILE_D));

        var result = apply.apply(List.of(change), view, origin);

        var applied = assertInstanceOf(Applied.class, result, "the change should be applied");
        var row = queue.read(planC).orElseThrow();
        assertAll(
                () -> assertEquals(List.of(planC), applied.planIds(), "the result should name the changed row"),
                () -> assertEquals(Status.STAGED, row.status(), "the changed row should stay staged"),
                () -> assertEquals(List.of(planA), row.prerequisites(), "the row should hold the new prerequisite"),
                () -> assertEquals(surface(FILE_C, FILE_D), row.declaredSurface(),
                        "the row should hold the new surface"),
                () -> assertEquals(origin, row.origin(), "the row should record the chat's origin"),
                () -> assertEquals(AT, row.updatedAt(), "the row should be written at the clock's instant"),
                () -> assertEquals(STAGED_AT, row.stagedAt(), "the row should keep its staging instant"));
    }

    @Test
    @DisplayName("a change that breaks the surface disjointness is refused with its finding and writes nothing")
    void overlappingSurfaceIsRefused() {
        var before = queue.list().rows();
        var change = new RowChange(planC, List.of(), surface(FILE_C, FILE_A));

        var result = apply.apply(List.of(change), view, origin);

        var refused = assertInstanceOf(Refused.class, result, "the overlap should be refused");
        assertAll(
                // The cause is the contract: the closed refusal of the staging check.
                () -> assertEquals("surface_overlap", refused.findings().getFirst().cause(),
                        "the finding should be the surface overlap"),
                () -> assertTrue(refused.finding().contains(planC), "the finding should name the changed row"),
                () -> assertEquals(before, queue.list().rows(), "a refused change should write no row"));
    }

    @Test
    @DisplayName("a change that makes a dependency cycle is refused with its finding and writes nothing")
    void dependencyCycleIsRefused() {
        var before = queue.list().rows();
        var change = new RowChange(planA, List.of(planB), surface(FILE_A));

        var result = apply.apply(List.of(change), view, origin);

        var refused = assertInstanceOf(Refused.class, result, "the cycle should be refused");
        assertAll(
                // The cause is the contract: the closed finding of the cycle check.
                () -> assertEquals("prerequisite_cycle", refused.findings().getFirst().cause(),
                        "the finding should be the dependency cycle"),
                () -> assertEquals(before, queue.list().rows(), "a refused change should write no row"));
    }

    @Test
    @DisplayName("a change that takes the order from two unchanged rows of one surface is refused and writes nothing")
    void overlapOfTwoUnchangedRowsIsRefused() {
        queue.replace(changed(planC, List.of(planA), FILE_C));
        queue.replace(changed(planB, List.of(planC), FILE_A));
        var before = queue.list().rows();

        var result = apply.apply(List.of(new RowChange(planC, List.of(), surface(FILE_C))), view, origin);

        var refused = assertInstanceOf(Refused.class, result, "the unordered overlap should be refused");
        assertAll(
                // The cause is the contract: the closed refusal of the staging check.
                () -> assertEquals("surface_overlap", refused.findings().getFirst().cause(),
                        "the finding should be the surface overlap"),
                () -> assertTrue(refused.finding().contains(planA) && refused.finding().contains(planB),
                        "the finding should name the two unchanged rows"),
                () -> assertEquals(before, queue.list().rows(), "a refused change should write no row"));
    }

    @Test
    @DisplayName("a change of an epic with a row that cannot be read is refused with the row's file")
    void unreadableRowRefusesTheChange() throws Exception {
        try (var files = Files.walk(base)) {
            var file = files.filter(path -> path.getFileName().toString().contains(planB)
                    && path.getFileName().toString().endsWith(".json")).findFirst().orElseThrow();
            Files.writeString(file, Generators.letterStrings(5, 30).next());
        }
        var before = queue.list().rows();

        var result = apply.apply(List.of(new RowChange(planC, List.of(planA), surface(FILE_C, FILE_D))), view, origin);

        var refused = assertInstanceOf(Refused.class, result, "an incomplete queue should refuse");
        assertAll(
                // The cause is the contract: the finding the review commit reports for the same condition.
                () -> assertEquals("unreadable_queue_row", refused.findings().getFirst().cause(),
                        "the finding should be the unreadable row"),
                () -> assertTrue(refused.finding().contains(planB), "the finding should name the row's file"),
                () -> assertEquals(before, queue.list().rows(), "a refused change should write no row"));
    }

    @ParameterizedTest
    @EnumSource(value = Status.class, names = "STAGED", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("the row of a plan that is not staged is never changed")
    void rowThatIsNotStagedIsNotChanged(Status status) {
        var running = queue.read(planC).orElseThrow().withStatus(status, STAGED_AT);
        queue.replace(running);
        var before = queue.list().rows();
        var change = new RowChange(planC, List.of(planA), surface(FILE_C, FILE_D));

        var result = apply.apply(List.of(change), view, origin);

        var refused = assertInstanceOf(Refused.class, result, "a row that is not staged should be refused");
        assertAll(
                () -> assertEquals(EpicChatApply.NOT_STAGED, refused.findings().getFirst().cause(),
                        "the finding should say the row is not staged"),
                () -> assertEquals(before, queue.list().rows(), "the row of the plan should be untouched"));
    }

    @Test
    @DisplayName("a change of several rows is refused as a whole when one of them is not staged")
    void oneRunningRowRefusesTheWholeChange() {
        queue.replace(queue.read(planB).orElseThrow().withStatus(Status.RUNNING, STAGED_AT));
        var before = queue.list().rows();

        var result = apply.apply(List.of(new RowChange(planC, List.of(planA), surface(FILE_C, FILE_D)),
                new RowChange(planB, List.of(), surface(FILE_B))), view, origin);

        assertAll(
                () -> assertInstanceOf(Refused.class, result, "the whole change should be refused"),
                () -> assertEquals(before, queue.list().rows(), "no row of the change should be written"));
    }

    @Test
    @DisplayName("a change that names no row, a row twice, an unknown plan or a malformed prerequisite is refused")
    void malformedChangeIsRefused() {
        var unknown = "plan-x-" + Generators.integers(1_000, 999_999).next();
        var twice = new RowChange(planC, List.of(), surface(FILE_C));

        assertAll(
                () -> assertEquals(EpicChatApply.INVALID_CHANGE, cause(apply.apply(List.of(), view, origin)),
                        "a change without a row should be refused"),
                () -> assertEquals(EpicChatApply.INVALID_CHANGE,
                        cause(apply.apply(List.of(twice, twice), view, origin)),
                        "a row named twice should be refused"),
                () -> assertEquals(EpicChatApply.UNKNOWN_PLAN,
                        cause(apply.apply(List.of(new RowChange(unknown, List.of(), surface(FILE_D))), view, origin)),
                        "an unknown plan should be refused"),
                // The prerequisite is the contract's counter-example: no plan id has a blank or a capital.
                () -> assertEquals(EpicChatApply.INVALID_CHANGE,
                        cause(apply.apply(List.of(new RowChange(planC, List.of("Not A Plan"), surface(FILE_C))), view,
                                origin)),
                        "a malformed prerequisite should be refused"));
    }

    @Test
    @DisplayName("a refusal carries at least one finding")
    void refusalWithoutAFindingIsNoRefusal() {
        List<DecompositionChecks.Finding> none = List.of();

        assertThrows(IllegalArgumentException.class, () -> new Refused(none),
                "a refusal without a finding should be refused");
    }

    private EpicQueueRow changed(String planId, List<String> prerequisites, String path) {
        var position = queue.read(planId).orElseThrow().position();
        return row(planId, position, Status.STAGED, prerequisites, path);
    }

    private static String cause(EpicChatApply.Result result) {
        return assertInstanceOf(Refused.class, result, "the change should be refused").findings().getFirst().cause();
    }

    private static DeclaredSurface surface(String... paths) {
        return new DeclaredSurface(List.of(paths), List.of());
    }

    private static EpicQueueRow row(String planId, int position, Status status, List<String> prerequisites,
            String path) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(planId).ordinal("PLAN-" + planId)
                .position(position).workstreamId(null).status(status).prerequisites(prerequisites)
                .declaredSurface(surface(path)).specSection(planId).doneWhen(DONE_WHEN).stagedAt(STAGED_AT)
                .updatedAt(STAGED_AT).build();
    }
}
