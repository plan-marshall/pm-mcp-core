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

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The decomposition draft store holds {@code epics/<epic_id>/decomposition.json} of the machine store through the epic
 * scope transaction and its digest sidecar: a round trip, survival across a simulated restart, an unreadable file
 * refused, a hidden character refused, and deletion with the ledger write.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Decomposition draft store")
class DecompositionDraftStoreTest {

    private static final Instant BASE_TIME = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(BASE_TIME, ZoneOffset.UTC);

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private JournalScope scope;
    private RecordingLockManager locks;
    private AuditSink auditSink;
    private DecompositionDraftStore store;

    @BeforeEach
    void createStore() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        scope = JournalScope.epic(base, project, epicId);
        Files.createDirectories(scope.pathBase());
        locks = new RecordingLockManager();
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        store = new DecompositionDraftStore(scope, locks, auditSink, CLOCK);
    }

    private static DecompositionDraft draft() {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        var path = "pm-core/src/main/java/de/planmarshall/core/store/"
                + CoreGenerators.lowerCaseWords(3, 12).next() + ".java";
        var claim = CoreGenerators.lowerCaseWords(3, 12).next();
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(Run.FIRST)
                .instruction(null)
                .intent(CoreGenerators.epicIntents().next())
                .rows(List.of(Row.builder()
                        .planId("plan-" + suffix)
                        .workstreamId("ws-" + suffix)
                        .prerequisites(List.of())
                        .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(path), List.of()))
                        .specSection("plan-" + suffix)
                        .doneWhen(Generators.letterStrings(10, 60).next())
                        .origin(CoreGenerators.chatOrigins().next())
                        .build()))
                // The Claim Labels heading and bullet syntax is contract data.
                .sections(Map.of("plan-" + suffix, "### Claim Labels\n\n- OBSERVED: " + claim))
                .workstreams(List.of(new Workstream("ws-" + suffix, Generators.letterStrings(5, 30).next(), 1)))
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(BASE_TIME)
                .build();
    }

    /** The file derived from the machine store layout of the specification, never from the store under test. */
    private Path file() {
        return scope.pathBase().resolve("decomposition.json");
    }

    @Test
    @DisplayName("a draft round-trips and survives a simulated restart")
    void roundTripsAndSurvivesARestart() {
        var draft = draft();
        assertEquals(Optional.empty(), store.read(), "an absent draft reads as empty");
        assertEquals(file().toAbsolutePath().normalize(), store.store(), "the store names the draft's file");

        store.write(draft);

        var restarted = new DecompositionDraftStore(scope, locks, auditSink, CLOCK);
        assertAll("the restart",
                () -> assertEquals(Optional.of(draft), restarted.read(), "the restarted store reads the draft back"),
                () -> assertTrue(Files.exists(file()), "the draft file exists after the write"),
                () -> assertTrue(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("decomposition.json"),
                        "the epic scope digest sidecar covers the draft"));
    }

    @Test
    @DisplayName("a draft rewrite replaces the previous draft")
    void rewriteReplaces() {
        var draft = draft();
        store.write(draft);
        var again = DecompositionDraft.builder()
                .formatVersion(draft.formatVersion()).run(Run.AGAIN)
                .instruction(Generators.letterStrings(5, 30).next())
                .intent(draft.intent()).rows(draft.rows()).sections(draft.sections())
                .workstreams(draft.workstreams()).dropped(draft.dropped())
                .operatorDropped(draft.operatorDropped())
                .updatedAt(draft.updatedAt().plusSeconds(Generators.longs(1, 1_000).next())).build();

        store.write(again);

        assertEquals(Optional.of(again), store.read(), "the rewritten draft is the one read");
    }

    @Test
    @DisplayName("an unreadable draft is refused, never read as empty")
    void unreadableDraftIsRefused() throws Exception {
        Files.writeString(file(), "{}", StandardCharsets.UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.read(), "an unreadable draft is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the refusal names unreadable content");
    }

    @Test
    @DisplayName("a hidden character in the draft is refused and nothing is written")
    void hiddenCharacterIsRefused() {
        var draft = draft();
        var withHidden = DecompositionDraft.builder()
                .formatVersion(draft.formatVersion()).run(draft.run()).instruction("bad \u200B text")
                .intent(draft.intent()).rows(draft.rows()).sections(draft.sections())
                .workstreams(draft.workstreams()).dropped(draft.dropped())
                .operatorDropped(draft.operatorDropped()).updatedAt(draft.updatedAt()).build();

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.write(withHidden),
                "a hidden character is refused");

        assertAll("the hidden-character refusal",
                () -> assertTrue(refusal.getMessage().contains("hidden"), "the refusal names the hidden character"),
                () -> assertFalse(Files.exists(file()), "nothing is written to the draft file"));
    }

    @Test
    @DisplayName("a hidden character in a declared surface is refused and nothing is written")
    void hiddenCharacterInSurfaceIsRefused() {
        var draft = draft();
        var row = draft.rows().getFirst();
        var withHidden = DecompositionDraft.builder()
                .formatVersion(draft.formatVersion()).run(draft.run()).instruction(draft.instruction())
                .intent(draft.intent()).rows(List.of(Row.builder().planId(row.planId()).replaces(row.replaces())
                .workstreamId(row.workstreamId()).prerequisites(row.prerequisites())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(
                        List.of("pm-core/a\u200Bb.java"), List.of()))
                .specSection(row.specSection()).doneWhen(row.doneWhen())
                .editedByOperator(row.editedByOperator()).origin(row.origin()).build()))
                .sections(draft.sections()).workstreams(draft.workstreams()).dropped(draft.dropped())
                .operatorDropped(draft.operatorDropped()).updatedAt(draft.updatedAt()).build();

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.write(withHidden),
                "a hidden character in a surface is refused");

        assertAll("the surface hidden-character refusal",
                () -> assertTrue(refusal.getMessage().contains("hidden"), "the refusal names the hidden character"),
                () -> assertFalse(Files.exists(file()), "nothing is written to the draft file"));
    }

    @Test
    @DisplayName("the draft is gone after the ledger write")
    void deleteRemovesTheDraft() {
        store.write(draft());

        var existed = store.delete();

        assertAll("the deletion",
                () -> assertTrue(existed, "the deletion reports the draft existed"),
                () -> assertEquals(Optional.empty(), store.read(), "the draft reads absent after deletion"),
                () -> assertFalse(Files.exists(file()), "the draft file is gone"),
                () -> assertFalse(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("decomposition.json"),
                        "the digest sidecar no longer covers the draft"),
                () -> assertFalse(store.delete(), "a second deletion finds nothing"));
    }
}
