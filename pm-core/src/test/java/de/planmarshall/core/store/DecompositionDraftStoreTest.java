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
import java.io.UncheckedIOException;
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

import de.planmarshall.core.config.SettingsConflict;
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

    private static DecompositionDraft atRevision(DecompositionDraft draft, long revision) {
        return draft.toBuilder().revision(revision).build();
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

        var written = store.write(draft, 0L);

        var restarted = new DecompositionDraftStore(scope, locks, auditSink, CLOCK);
        assertAll("the restart",
                () -> assertEquals(1L, written.revision(), "the first write takes revision one"),
                () -> assertEquals(Optional.of(written), restarted.read(), "the restarted store reads the draft back"),
                () -> assertTrue(Files.exists(file()), "the draft file exists after the write"),
                () -> assertTrue(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("decomposition.json"),
                        "the epic scope digest sidecar covers the draft"));
    }

    @Test
    @DisplayName("the current revision is the stored one, or zero with the last issued revision after deletion")
    void currentRevisionTracksTheStoredAndDurableRevision() {
        assertEquals(0L, store.currentRevision(), "an absent draft has revision zero");
        var written = store.write(draft(), 0L);
        var whileStored = store.currentRevision();
        assertTrue(store.delete(), "the draft is deleted after the commit");
        var afterDelete = store.currentRevision();
        var lastIssued = store.lastIssuedRevision();

        assertAll("the current revision",
                () -> assertEquals(written.revision(), whileStored, "a stored draft reports its own revision"),
                () -> assertEquals(0L, afterDelete, "an absent draft names revision zero for a write"),
                () -> assertEquals(written.revision(), lastIssued, "the last issued revision survives the deletion"));
    }

    @Test
    @DisplayName("the committed marker matches only a committed deletion of the draft's exact content")
    void committedMatchesOnlyTheDeletedDraft() {
        var first = store.write(draft(), 0L);
        var beforeDelete = store.committedMatches(first);
        assertTrue(store.deleteCommitted(), "the committed deletion writes the marker");
        var other = first.toBuilder().instruction("different content").build();
        assertAll("the committed marker",
                () -> assertFalse(beforeDelete, "no marker exists while the draft lives"),
                () -> assertTrue(store.committedMatches(first), "the marker matches the committed deleted draft"),
                () -> assertFalse(store.committedMatches(atRevision(first, 0L)),
                        "another revision does not match the marker"),
                () -> assertFalse(store.committedMatches(other),
                        "different content at the same revision does not match"));
    }

    @Test
    @DisplayName("a discarded draft never matches the committed marker")
    void discardedDraftNeverMatchesTheCommittedMarker() {
        var first = store.write(draft(), 0L);
        assertTrue(store.delete(), "the discarded draft is deleted");

        assertFalse(store.committedMatches(first), "a discard leaves no commit mark");
    }

    @Test
    @DisplayName("an unreadable committed marker is refused")
    void unreadableCommittedMarkerIsRefused() throws Exception {
        Files.createDirectories(scope.pathBase().resolve("decomposition-committed"));

        var refusal = assertThrows(UncheckedIOException.class, () -> store.committedMatches(draft()),
                "a directory marker is refused as unreadable");

        assertTrue(refusal.getMessage().contains("committed decomposition draft marker"),
                "the refusal names the committed marker");
    }

    @Test
    @DisplayName("the revision counter refuses negative, malformed, unreadable and overflowing values")
    void revisionCounterRefusesInvalidValues() throws Exception {
        var counter = scope.pathBase().resolve("decomposition-revision");
        Files.writeString(counter, "-1");
        var negative = assertThrows(StoreRefusal.class, store::lastIssuedRevision, "a negative counter is refused");
        Files.writeString(counter, "not-a-number");
        var malformed = assertThrows(StoreRefusal.class, store::lastIssuedRevision, "a malformed counter is refused");
        Files.writeString(counter, Long.toString(Long.MAX_VALUE));
        var overflow = assertThrows(IllegalArgumentException.class, () -> store.write(draft(), 0L),
                "a revision beyond the maximum is refused");
        var staleAtMax = assertThrows(SettingsConflict.class, () -> store.write(draft(), 1L),
                "a stale write is refused conflict at the revision bound");
        Files.delete(counter);
        Files.createDirectories(counter);
        var unreadable = assertThrows(UncheckedIOException.class, store::lastIssuedRevision,
                "a directory counter is refused as unreadable");

        assertAll("invalid revision counters",
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, negative.outcome(),
                        "the negative counter is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, malformed.outcome(),
                        "the malformed counter is unreadable"),
                () -> assertTrue(overflow.getMessage().contains("cannot advance"),
                        "the overflow refusal names the revision bound"),
                () -> assertEquals(1L, staleAtMax.expectedRevision(),
                        "the stale conflict names the named revision"),
                () -> assertEquals(Long.MAX_VALUE, staleAtMax.currentRevision(),
                        "the stale conflict names the last revision"),
                () -> assertTrue(staleAtMax.currentValue().isEmpty(),
                        "the stale conflict carries no current draft"),
                () -> assertTrue(unreadable.getMessage().contains("revision counter"),
                        "the unreadable counter is named"));
    }

    @Test
    @DisplayName("a negative draft revision is refused")
    void negativeRevisionIsRefused() {
        var draft = draft();
        var refusal = assertThrows(IllegalArgumentException.class, () -> atRevision(draft, -1L),
                "a negative revision is refused");

        assertTrue(refusal.getMessage().contains("negative"), "the refusal names the negative revision");
    }

    @Test
    @DisplayName("a draft rewrite replaces the previous draft")
    void rewriteReplaces() {
        var draft = draft();
        var written = store.write(draft, 0L);
        var again = DecompositionDraft.builder()
                .formatVersion(written.formatVersion()).revision(written.revision()).run(Run.AGAIN)
                .instruction(Generators.letterStrings(5, 30).next())
                .intent(written.intent()).rows(written.rows()).sections(written.sections())
                .workstreams(written.workstreams()).dropped(written.dropped())
                .operatorDropped(written.operatorDropped())
                .updatedAt(written.updatedAt().plusSeconds(Generators.longs(1, 1_000).next())).build();

        var rewritten = store.write(again, written.revision());

        assertAll("the rewrite",
                () -> assertEquals(2L, rewritten.revision(), "the second write raises the revision"),
                () -> assertEquals(Optional.of(rewritten), store.read(), "the rewritten draft is the one read"));
    }

    @Test
    @DisplayName("two writes from the same revision leave the first and refuse the second as conflict")
    void staleWriteIsRefusedAsConflict() {
        var first = draft();
        var written = store.write(first, 0L);
        var stale = DecompositionDraft.builder()
                .formatVersion(first.formatVersion()).revision(first.revision()).run(Run.AGAIN)
                .instruction(Generators.letterStrings(5, 30).next())
                .intent(first.intent()).rows(first.rows()).sections(first.sections())
                .workstreams(first.workstreams()).dropped(first.dropped())
                .operatorDropped(first.operatorDropped()).updatedAt(first.updatedAt()).build();

        var conflict = assertThrows(SettingsConflict.class, () -> store.write(stale, 0L),
                "the stale write is refused conflict");

        assertAll("the conflict",
                () -> assertEquals(SettingsConflict.ERROR_CODE, conflict.code(), "the refusal code is conflict"),
                () -> assertEquals(0L, conflict.expectedRevision(), "the conflict names the stale revision"),
                () -> assertEquals(1L, conflict.currentRevision(), "the conflict names the current revision"),
                () -> assertEquals(Optional.of(written), store.read(), "the first draft stays unchanged"));
    }

    @Test
    @DisplayName("a write while no draft exists names zero, and a stale act is refused as a conflict")
    void aNewDraftAfterACommitNeverReusesARevision() {
        var old = store.write(draft(), 0L);
        assertTrue(store.delete(), "the first draft is deleted");
        var stale = assertThrows(SettingsConflict.class, () -> store.write(draft(), old.revision()),
                "an act of a client open over the deleted draft is refused");
        var fresh = store.write(draft(), 0L);
        var staleAfter = assertThrows(SettingsConflict.class, () -> store.write(draft(), old.revision()),
                "a stale act of the old draft is refused");

        assertAll("the fresh draft",
                () -> assertEquals(1L, stale.expectedRevision(), "the stale act names the deleted revision"),
                () -> assertEquals(1L, stale.currentRevision(), "the conflict names the last revision"),
                () -> assertTrue(stale.currentValue().isEmpty(), "the conflict carries no draft"),
                () -> assertEquals(2L, fresh.revision(), "the new draft continues after the old revision"),
                () -> assertEquals(1L, staleAfter.expectedRevision(), "the stale act names the old revision"),
                () -> assertEquals(2L, staleAfter.currentRevision(), "the conflict names the new revision"));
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

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.write(withHidden, 0L),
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

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.write(withHidden, 0L),
                "a hidden character in a surface is refused");

        assertAll("the surface hidden-character refusal",
                () -> assertTrue(refusal.getMessage().contains("hidden"), "the refusal names the hidden character"),
                () -> assertFalse(Files.exists(file()), "nothing is written to the draft file"));
    }

    @Test
    @DisplayName("the draft is gone after the ledger write")
    void deleteRemovesTheDraft() {
        store.write(draft(), 0L);

        var existed = store.delete();

        assertAll("the deletion",
                () -> assertTrue(existed, "the deletion reports the draft existed"),
                () -> assertEquals(Optional.empty(), store.read(), "the draft reads absent after deletion"),
                () -> assertFalse(Files.exists(file()), "the draft file is gone"),
                () -> assertFalse(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("decomposition.json"),
                        "the digest sidecar no longer covers the draft"),
                () -> assertFalse(store.delete(), "a second deletion finds nothing"));
    }

    @Test
    @DisplayName("delete recovers a pending journal before reporting absent")
    void deleteRecoversAPendingJournal() throws Exception {
        store.write(draft(), 0L);
        writePendingDeleteJournal();

        var existed = store.delete();

        assertAll("the recovered delete",
                () -> assertFalse(existed, "the recovered delete reports no remaining draft"),
                () -> assertFalse(Files.exists(scope.journalFile()), "the pending journal is recovered"),
                () -> assertFalse(Files.exists(file()), "the decomposition draft stays deleted"),
                () -> assertFalse(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("decomposition.json"),
                        "the sidecar drops the deleted draft digest"));
    }

    @Test
    @DisplayName("delete refuses while the journal remains open after an audit refusal")
    void deleteRefusesWhileTheJournalRemainsOpenAfterAuditRefusal() throws Exception {
        store.write(draft(), 0L);
        writePendingDeleteJournal();
        var refusing = new DecompositionDraftStore(scope, locks, AuditSinkDoubles.refusing(), CLOCK);

        var refusal = assertThrows(StoreRefusal.class, refusing::delete,
                "an open journal after recovery is refused");

        assertAll("the refused delete",
                () -> assertTrue(refusal.getMessage().contains("journal"), "the refusal names the open journal"),
                () -> assertFalse(Files.exists(file()), "the applied draft deletion stays applied"),
                () -> assertTrue(Files.exists(scope.journalFile()), "the journal stays open after refusal"),
                () -> assertFalse(store.delete(), "the retry closes the journal and is absent"),
                () -> assertFalse(Files.exists(scope.journalFile()), "the journal closes on retry"));
    }

    @Test
    @DisplayName("deleting a draft that cannot be read as a file is refused")
    void deleteRefusesAnUnreadableDraft() throws Exception {
        Files.createDirectories(file());

        var refusal = assertThrows(UncheckedIOException.class, store::delete,
                "a directory draft cannot be read for deletion");

        assertTrue(refusal.getMessage().contains("cannot be read for deletion"),
                "the refusal names the unreadable draft");
    }

    private void writePendingDeleteJournal() throws IOException {
        var journal = TransactionJournal.builder()
                .transactionId(TransactionId.generate(CLOCK))
                .scopeType(scope.type())
                .scopeId(epicId)
                .createdAt(BASE_TIME)
                .targets(List.of(TransactionJournal.Target.delete("decomposition.json")))
                .owedEvents(List.of())
                .build();
        Files.write(scope.journalFile(), journal.write());
    }
}
