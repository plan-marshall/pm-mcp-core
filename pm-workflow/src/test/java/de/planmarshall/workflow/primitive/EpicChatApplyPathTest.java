/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.chat.EpicChatApply;
import de.planmarshall.workflow.epic.WorkspaceView;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@code chat.apply} for a chat about an epic (PM-WF-24): the accepted change, carried as JSON, is read into staged
 * rows and applied through the epic's checks; a change that is no change of the stated shape, and one the checks
 * refuse, is refused with its finding and writes nothing.
 */
@EnableGeneratorController
@DisplayName("chat.apply for an epic")
class EpicChatApplyPathTest {

    private static final Instant STAGED_AT = Instant.ofEpochSecond(Generators.longs(0, 1_000_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(STAGED_AT.plusSeconds(Generators.longs(1, 100_000L).next()),
            ZoneOffset.UTC);
    // The paths are fixture paths of the workspace view the surfaces resolve against.
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String FILE_C = "pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java";

    @TempDir
    Path base;

    private EpicQueueStore queue;
    private ChatApplyPrimitive primitive;
    private EpicChatApplyPath.Epics epics;
    private ChatOrigin origin;
    private String epicId;
    private String planA;
    private String planB;

    @BeforeEach
    void stageTwoRows() throws IOException {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        var projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        var ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        var epicLock = LockKey.epic(base, projectId, epicId);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        queue = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        planA = "plan-a-" + suffix;
        planB = "plan-b-" + suffix;
        queue.create(position -> row(planA, position, FILE_A));
        queue.create(position -> row(planB, position, FILE_B));
        origin = CoreGenerators.chatOrigins().next();
        epics = createMock(EpicChatApplyPath.Epics.class);
        expect(epics.path(epicId)).andReturn(new EpicChatApply(ledgerDirectory,
                JournalScope.epic(base, projectId, epicId), locks, CLOCK)).anyTimes();
        expect(epics.view(epicId)).andReturn(new WorkspaceView(Set.of(FILE_A, FILE_B, FILE_C),
                Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"), Set.of(".marshall/local"))).anyTimes();
        replay(epics);
        primitive = new ChatApplyPrimitive(new ChatApplyPaths(Map.of(ChatRecord.SubjectKind.EPIC, new EpicChatApplyPath(epics))));
    }

    private static EpicQueueRow row(String planId, int position, String path) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(planId).ordinal("PLAN-" + planId)
                .position(position).workstreamId(null).status(Status.STAGED).prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(path), List.of())).specSection(planId)
                .doneWhen(Generators.letterStrings(10, 50).next()).stagedAt(STAGED_AT).updatedAt(STAGED_AT).build();
    }

    private PrimitiveResult<ChatApplyPrimitive.Outcome> apply(ChatSubject subject, String change) {
        return primitive.execute(null, ChatApplyPrimitive.Params.builder().subject(subject)
                .proposalId(CoreGenerators.lowerCaseWords(2, 8).next()).change(change).origin(origin).build());
    }

    // The member names are the contract: the change's wire form, the members of the queue row.
    private static String change(String planId, String prerequisite, String path) {
        return """
                {"rows": [{"plan_id": "%s", "prerequisites": ["%s"],
                  "declared_surface": {"paths": ["%s"], "modules": []}}]}""".formatted(planId, prerequisite, path);
    }

    @Test
    @DisplayName("an accepted change reaches the staged row through the primitive, with the chat's origin")
    void acceptedChangeIsAppliedThroughThePrimitive() {
        var executed = apply(new ChatSubject.Epic(epicId), change(planB, planA, FILE_C));

        verify(epics);
        var row = queue.read(planB).orElseThrow();
        assertAll(
                () -> assertEquals(ChatApplyPrimitive.Outcome.APPLIED, executed.outcome(), "the change is applied"),
                () -> assertEquals(List.of(planA), row.prerequisites(), "the row should hold the new prerequisite"),
                () -> assertEquals(new DeclaredSurface(List.of(FILE_C), List.of()), row.declaredSurface(),
                        "the row should hold the new surface"),
                () -> assertEquals(Status.STAGED, row.status(), "the changed row should stay staged"),
                () -> assertEquals(origin, row.origin(), "the row should record the chat's origin"));
    }

    @Test
    @DisplayName("a change the epic's checks refuse is refused by the primitive with the finding, and writes nothing")
    void refusedByTheChecksIsRefusedWithTheFinding() {
        var before = queue.list().rows();

        // The member names are the contract; the row waits for no plan, so it may not share planA's file.
        var overlapping = """
                {"rows": [{"plan_id": "%s", "prerequisites": [],
                  "declared_surface": {"paths": ["%s"], "modules": []}}]}""".formatted(planB, FILE_A);

        var executed = apply(new ChatSubject.Epic(epicId), overlapping);

        var finding = String.valueOf(executed.updatedFacts().get(ChatApplyPrimitive.FINDING_FACT));
        assertAll(
                () -> assertEquals(ChatApplyPrimitive.Outcome.REFUSED, executed.outcome(), "the change is refused"),
                // The cause is the contract: the closed refusal of the staging check.
                () -> assertTrue(finding.startsWith("surface_overlap " + planB), "the finding names cause and row"),
                () -> assertEquals(before, queue.list().rows(), "a refused change should write no row"));
    }

    static Stream<Arguments> malformed() {
        // Each text is a wire form the reading refuses; the member names are the contract.
        return Stream.of(
                Arguments.of("text that is no JSON", "not json"),
                Arguments.of("an array", "[]"),
                Arguments.of("no rows member", "{}"),
                Arguments.of("an unknown member", "{\"rows\": [], \"note\": \"x\"}"),
                Arguments.of("no row", "{\"rows\": []}"),
                Arguments.of("a row without its surface", "{\"rows\": [{\"plan_id\": \"p\", \"prerequisites\": []}]}"),
                Arguments.of("a row with an unknown member", "{\"rows\": [{\"plan_id\": \"p\", \"prerequisites\": [],"
                        + " \"declared_surface\": {\"paths\": [], \"modules\": []}, \"status\": \"running\"}]}"),
                Arguments.of("a surface with an empty path", "{\"rows\": [{\"plan_id\": \"p\", \"prerequisites\": [],"
                        + " \"declared_surface\": {\"paths\": [\"\"], \"modules\": []}}]}"),
                Arguments.of("text after the object", "{\"rows\": []} {}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformed")
    @DisplayName("a change that has not the stated shape is refused as an invalid change and writes nothing")
    void malformedChangeIsRefused(String description, String change) {
        var before = queue.list().rows();

        var executed = apply(new ChatSubject.Epic(epicId), change);

        var finding = executed.updatedFacts().get(ChatApplyPrimitive.FINDING_FACT);
        assertAll(
                () -> assertEquals(ChatApplyPrimitive.Outcome.REFUSED, executed.outcome(), "the change is refused"),
                () -> assertNotNull(finding, "the refusal should carry its finding"),
                () -> assertTrue(String.valueOf(finding).startsWith(EpicChatApply.INVALID_CHANGE),
                        "the finding should be the invalid change"),
                () -> assertEquals(before, queue.list().rows(), "a refused change should write no row"));
    }

    @Test
    @DisplayName("a subject that is no epic has no path here")
    void anotherSubjectHasNoPath() {
        var result = new EpicChatApplyPath(epics).apply(new ChatSubject.Plan(planA),
                CoreGenerators.lowerCaseWords(2, 8).next(), change(planB, planA, FILE_C), origin);

        assertEquals(ChatApplyPrimitive.ApplyResult.refused(ChatApplyPaths.NO_APPLY_PATH), result,
                "a plan's change should find no path here");
    }
}
